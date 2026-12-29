@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.ivor.openstream.presentation.profiles

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ChildCare
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ivor.openstream.R
import com.ivor.openstream.domain.model.Profile
import com.ivor.openstream.presentation.components.CenteredListBox
import com.ivor.openstream.presentation.components.ExpressiveMotion
import com.ivor.openstream.presentation.components.LibraryHeader
import com.ivor.openstream.presentation.components.squish
import com.ivor.openstream.ui.theme.ExpressiveShapes
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
internal fun KidsLabel() {
    Surface(shape = ExpressiveShapes.small, color = MaterialTheme.colorScheme.tertiaryContainer) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)) {
            Icon(Icons.Default.ChildCare, contentDescription = null, modifier = Modifier.size(14.dp))
            Text(stringResource(R.string.pf_kids), style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(start = 4.dp))
        }
    }
}

/**
 * The active profile's avatar in the Home top bar. Tap switches profile; on a kids profile it
 * takes a [KIDS_HOLD_MS] hold instead (a ring fills while holding), so children stay in.
 */
@Composable
fun ProfileSwitchButton(
    profile: Profile?,
    onSwitch: () -> Unit,
    onKidsTap: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    var holding by remember { mutableStateOf(false) }
    // The fill tracks the finger, so its duration stays tied to the hold even with
    // reduced motion; only the release snap goes instant.
    val reducedHold = ExpressiveMotion.reducedMotion()
    val progress by animateFloatAsState(
        targetValue = if (holding) 1f else 0f,
        animationSpec = if (reducedHold && !holding) snap() else tween(if (holding) KIDS_HOLD_MS.toInt() else 150),
        label = "kidsHold"
    )
    val isKids = profile?.isKids == true
    val label = when {
        profile == null -> stringResource(R.string.st_profiles)
        isKids -> stringResource(R.string.pf_kids_tile_desc, profile.name)
        else -> stringResource(R.string.pf_profile_tile_desc, profile.name)
    }
    val exitKidsLabel = stringResource(R.string.pf_exit_kids)
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(48.dp)
            .clip(ExpressiveShapes.extraLarge)
            .semantics {
                contentDescription = label
                if (isKids) onLongClick(exitKidsLabel) { onSwitch(); true }
            }
            .then(
                if (isKids) {
                    Modifier.pointerInput(Unit) {
                        awaitEachGesture {
                            awaitFirstDown()
                            holding = true
                            var job: Job? = null
                            job = scope.launch {
                                delay(KIDS_HOLD_MS)
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                holding = false
                                onSwitch()
                            }
                            val up = waitForUpOrCancellation()
                            if (job.isActive) {
                                job.cancel()
                                holding = false
                                if (up != null) onKidsTap()
                            }
                        }
                    }
                } else {
                    Modifier.clickable(role = Role.Button, onClick = onSwitch)
                }
            )
    ) {
        if (progress > 0f) {
            CircularProgressIndicator(progress = { progress }, modifier = Modifier.size(44.dp), strokeWidth = 3.dp)
        }
        ProfileAvatarBadge(profile?.avatar.orEmpty(), size = SmallAvatar)
    }
}

/** Settings → Profiles: add, rename, change avatar, mark as kids, delete (confirmed). */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ManageProfilesScreen(
    viewModel: ProfilesViewModel,
    onBackClick: () -> Unit
) {
    val profiles by viewModel.profiles.collectAsState()
    val active by viewModel.activeProfile.collectAsState()
    var editing by remember { mutableStateOf<Profile?>(null) }
    // Someone else's locked profile, whose PIN comes before its settings.
    var asking by remember { mutableStateOf<Profile?>(null) }
    var adding by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<Profile?>(null) }
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(Unit) { viewModel.messages.collect { snackbar.showSnackbar(it) } }

    Box(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        CenteredListBox(Modifier.fillMaxSize(), minGutter = 0.dp, maxContentWidth = 720.dp) { gutter ->
            LazyColumn(contentPadding = PaddingValues(start = gutter, end = gutter, bottom = 120.dp)) {
                item(key = "header") {
                    LibraryHeader(
                        title = stringResource(R.string.st_profiles),
                        subtitle = stringResource(R.string.st_profiles_each),
                        onBackClick = onBackClick
                    )
                }
                items(profiles, key = { it.id }) { profile ->
                    ProfileCard(
                        profile = profile,
                        active = profile.id == active?.id,
                        onClick = { if (profile.hasPin && profile.id != active?.id) asking = profile else editing = profile },
                        modifier = Modifier.animateItem().padding(horizontal = 16.dp, vertical = 5.dp)
                    )
                }
                item(key = "add") {
                    AddProfileCard(onClick = { adding = true }, modifier = Modifier.animateItem().padding(horizontal = 16.dp, vertical = 5.dp))
                }
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(16.dp))
    }

    if (adding) {
        ProfileEditorSheet(
            initial = null,
            onPickPhoto = viewModel::addPhoto,
            onSave = { name, avatar, kids ->
                adding = false
                viewModel.create(name, avatar, kids)
            },
            onDismiss = { adding = false }
        )
    }
    asking?.let { profile ->
        PinSheet(
            profile = profile,
            viewModel = viewModel,
            forgotten = false,
            onOpened = {
                asking = null
                editing = profile
            },
            onDismiss = { asking = null }
        )
    }
    editing?.let { profile ->
        ProfileEditorSheet(
            initial = profile,
            onPickPhoto = viewModel::addPhoto,
            onSave = { name, avatar, kids ->
                editing = null
                viewModel.update(profile.id, name, avatar, kids)
            },
            onDismiss = { editing = null },
            onSavePin = { pin -> viewModel.setPin(profile.id, pin) },
            onRemovePin = { viewModel.clearPin(profile.id) },
            onDelete = if (profiles.size > 1) {
                {
                    editing = null
                    deleting = profile
                }
            } else null
        )
    }
    deleting?.let { profile ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text(stringResource(R.string.pf_delete_title, profile.name)) },
            text = { Text(stringResource(R.string.pf_delete_profile_body)) },
            confirmButton = {
                TextButton(onClick = {
                    deleting = null
                    viewModel.delete(profile)
                }) { Text(stringResource(R.string.action_delete)) }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text(stringResource(R.string.action_cancel)) } }
        )
    }
}

/** Someone's card in their own colour. All of it opens the editor. */
@Composable
private fun ProfileCard(profile: Profile, active: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val (container, content) = avatarColors(profile.avatar)
    val interaction = remember { MutableInteractionSource() }
    Surface(
        onClick = onClick,
        interactionSource = interaction,
        shape = RoundedCornerShape(36.dp),
        color = container.copy(alpha = 0.45f).compositeOver(MaterialTheme.colorScheme.background),
        contentColor = MaterialTheme.colorScheme.onSurface,
        modifier = modifier.fillMaxWidth().squish(interaction, 0.98f)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(16.dp)) {
            ProfileAvatarBadge(profile.avatar, size = 84.dp)
            Column(Modifier.weight(1f).padding(horizontal = 16.dp)) {
                Text(profile.name, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Black, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    listOfNotNull(
                        stringResource(R.string.er_watching_now).takeIf { active },
                        stringResource(R.string.pf_kids_rated).takeIf { profile.isKids },
                        stringResource(R.string.pin_on).takeIf { profile.hasPin }
                    ).joinToString(" · ").ifEmpty { stringResource(R.string.action_tap_to_edit) },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Icon(Icons.Default.Edit, contentDescription = stringResource(R.string.pf_edit_profile, profile.name), tint = content, modifier = Modifier.padding(end = 8.dp))
        }
    }
}

@Composable
private fun AddProfileCard(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val interaction = remember { MutableInteractionSource() }
    Surface(
        onClick = onClick,
        interactionSource = interaction,
        shape = RoundedCornerShape(36.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = modifier.fillMaxWidth().squish(interaction, 0.98f)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(16.dp)) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(76.dp).clip(MaterialShapes.Cookie9Sided.toShape()).background(MaterialTheme.colorScheme.primary)
            ) { Icon(Icons.Default.Add, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(34.dp)) }
            Text(
                stringResource(R.string.st_add_profile),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Black,
                modifier = Modifier.padding(start = 16.dp)
            )
        }
    }
}

/** How long a kids profile's avatar must be held to leave it. */
const val KIDS_HOLD_MS = 1_500L
