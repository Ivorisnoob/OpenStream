package com.ivor.openstream.presentation.profiles

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.ivor.openstream.R
import com.ivor.openstream.domain.model.Profile
import com.ivor.openstream.domain.model.ProfilePicture
import com.ivor.openstream.presentation.components.ExpressiveMotion
import com.ivor.openstream.presentation.components.SeedTheme

private enum class PinStep { ASK, FORGOT, NEW_PIN, SAME_PIN }

/**
 * Asks for [profile]'s PIN on a sheet, and helps when it is forgotten. There is no account to send a
 * reset to, so the phone's own screen lock says who may choose a new one.
 *
 * @param forgotten starts at the help, for a page that has already asked.
 * @param onOpened the PIN was right, or a new one has been saved.
 * @param onNewProfile offers a fresh profile as the other way in; null leaves it out.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PinSheet(
    profile: Profile,
    viewModel: ProfilesViewModel,
    forgotten: Boolean,
    onOpened: () -> Unit,
    onDismiss: () -> Unit,
    onNewProfile: (() -> Unit)? = null
) {
    var step by remember { mutableStateOf(if (forgotten) PinStep.FORGOT else PinStep.ASK) }
    var firstPin by remember { mutableStateOf("") }
    val mismatch = stringResource(R.string.pin_mismatch)
    val fade = ExpressiveMotion.finiteEffectsSpec()
    fun back() {
        if (forgotten) onDismiss() else step = PinStep.ASK
    }

    SeedTheme(ProfilePicture.decode(profile.avatar).face.colors.accent) {
        ModalBottomSheet(
            onDismissRequest = onDismiss,
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ) {
            AnimatedContent(step, transitionSpec = { fadeIn(fade) togetherWith fadeOut(fade) }, label = "PIN step") { shown ->
                if (shown == PinStep.FORGOT) {
                    ForgotPin(profile, onVerified = { step = PinStep.NEW_PIN }, onNewProfile = onNewProfile)
                } else Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.fillMaxWidth().heightIn(max = 640.dp).navigationBarsPadding().padding(horizontal = 24.dp, vertical = 8.dp)
                ) {
                    PinPad(
                        title = when (shown) {
                            PinStep.NEW_PIN -> stringResource(R.string.pin_enter_new)
                            PinStep.SAME_PIN -> stringResource(R.string.pin_confirm)
                            else -> stringResource(R.string.pin_for_name, profile.name)
                        },
                        avatar = profile.avatar,
                        onColor = false,
                        check = { pin ->
                            when (shown) {
                                PinStep.NEW_PIN -> {
                                    firstPin = pin
                                    PinAnswer.Accepted
                                }
                                PinStep.SAME_PIN -> if (pin == firstPin) PinAnswer.Accepted else PinAnswer.Refused(mismatch)
                                else -> viewModel.checkPin(profile, pin).toAnswer()
                            }
                        },
                        onAccepted = {
                            when (shown) {
                                PinStep.NEW_PIN -> step = PinStep.SAME_PIN
                                PinStep.SAME_PIN -> {
                                    viewModel.setPin(profile.id, firstPin)
                                    onOpened()
                                }
                                else -> onOpened()
                            }
                        },
                        onCancel = { if (shown == PinStep.ASK) onDismiss() else back() },
                        onForgot = if (shown == PinStep.ASK) { { step = PinStep.FORGOT } } else null
                    )
                }
            }
        }
    }
}

@Composable
private fun ForgotPin(profile: Profile, onVerified: () -> Unit, onNewProfile: (() -> Unit)?) {
    val context = LocalContext.current
    val keyguard = remember { context.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager }
    var hasScreenLock by remember { mutableStateOf(keyguard.isDeviceSecure) }
    // They may be coming back from setting one up.
    LifecycleResumeEffect(keyguard) {
        hasScreenLock = keyguard.isDeviceSecure
        onPauseOrDispose { }
    }
    val confirm = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) onVerified()
    }
    val lockTitle = stringResource(R.string.pin_forgot_lock_title, profile.name)
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(start = 24.dp, end = 24.dp, bottom = 24.dp)
    ) {
        ProfileAvatarBadge(profile.avatar, size = 96.dp, modifier = Modifier.align(Alignment.CenterHorizontally))
        Text(
            stringResource(R.string.pin_forgot),
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Black,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp).semantics { heading() }
        )
        WayIn(
            icon = { Icon(Icons.Default.Lock, contentDescription = null) },
            title = stringResource(R.string.pin_forgot_reset),
            detail = stringResource(if (hasScreenLock) R.string.pin_forgot_reset_hint else R.string.pin_forgot_no_lock)
        ) {
            // Deprecated for BiometricPrompt, which needs another screen of our own on older phones. This
            // one is the system's on every version, and takes a fingerprint or face where they are set up.
            @Suppress("DEPRECATION")
            val ask = keyguard.createConfirmDeviceCredentialIntent(lockTitle, null)
            runCatching { if (ask != null) confirm.launch(ask) else context.startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS)) }
        }
        if (onNewProfile != null) WayIn(
            icon = { Icon(Icons.Default.Add, contentDescription = null) },
            title = stringResource(R.string.pin_forgot_new_profile),
            detail = stringResource(R.string.pin_forgot_new_profile_hint, profile.name),
            onClick = onNewProfile
        )
    }
}

@Composable
private fun WayIn(icon: @Composable () -> Unit, title: String, detail: String, onClick: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainerHighest, shape = RoundedCornerShape(28.dp), modifier = Modifier.fillMaxWidth()) {
        EditorRow(icon, title, detail, Modifier.clickable(role = Role.Button, onClick = onClick)) {}
    }
}

internal fun ProfilesViewModel.PinCheck.toAnswer(): PinAnswer = when (this) {
    ProfilesViewModel.PinCheck.Ok -> PinAnswer.Accepted
    ProfilesViewModel.PinCheck.Wrong -> PinAnswer.Refused(null)
    is ProfilesViewModel.PinCheck.Locked -> PinAnswer.Locked(secondsLeft)
}
