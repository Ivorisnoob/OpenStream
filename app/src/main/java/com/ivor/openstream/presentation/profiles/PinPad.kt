package com.ivor.openstream.presentation.profiles

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.keyframes
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.utf16CodePoint
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ivor.openstream.R
import com.ivor.openstream.data.settings.ProfilePin
import com.ivor.openstream.presentation.components.ExpressiveMotion
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** What became of a PIN. */
internal sealed interface PinAnswer {
    data object Accepted : PinAnswer

    /** @param reason said under the dots; null for the usual "Wrong PIN". */
    class Refused(val reason: String?) : PinAnswer
    class Locked(val seconds: Long) : PinAnswer
}

/**
 * Asks for a PIN with big round keys, beside each other on a wide, short window. A wrong one shakes
 * its head; too many count down until the keys work again. A real keyboard works too.
 *
 * @param onColor it sits on the profile's own colour rather than on a sheet.
 */
@Composable
internal fun PinPad(
    title: String,
    /** Whose PIN it is. Their face looks away while it is typed. */
    avatar: String?,
    onColor: Boolean,
    check: suspend (String) -> PinAnswer,
    onAccepted: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
    /** Help for who can't remember it; null where there is none to give. */
    onForgot: (() -> Unit)? = null
) {
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val still = ExpressiveMotion.reducedMotion()
    val wrong = stringResource(R.string.pin_wrong)
    var pin by remember { mutableStateOf("") }
    var problem by remember { mutableStateOf<String?>(null) }
    var lockedFor by remember { mutableLongStateOf(0L) }
    var checking by remember { mutableStateOf(false) }
    val shake = remember { Animatable(0f) }
    val locked = lockedFor > 0
    val ready = !locked && !checking && ProfilePin.isValidPin(pin)

    LaunchedEffect(lockedFor) {
        if (lockedFor > 0) {
            delay(1_000)
            lockedFor -= 1
        }
    }

    fun type(digit: Char) {
        if (locked || checking || pin.length >= ProfilePin.MAX_LENGTH) return
        haptics.performHapticFeedback(HapticFeedbackType.KeyboardTap)
        pin += digit
        problem = null
    }

    fun erase(all: Boolean = false) {
        if (locked || checking || pin.isEmpty()) return
        haptics.performHapticFeedback(if (all) HapticFeedbackType.LongPress else HapticFeedbackType.KeyboardTap)
        pin = if (all) "" else pin.dropLast(1)
        problem = null
    }

    fun submit() {
        if (!ready) return
        checking = true
        scope.launch {
            val answer = check(pin)
            if (answer != PinAnswer.Accepted) pin = ""
            checking = false
            when (answer) {
                PinAnswer.Accepted -> {
                    haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                    onAccepted()
                }
                is PinAnswer.Refused -> {
                    problem = answer.reason ?: wrong
                    haptics.performHapticFeedback(HapticFeedbackType.Reject)
                    if (!still) shake.animateTo(0f, keyframes {
                        durationMillis = 380
                        -14f at 50
                        12f at 120
                        -8f at 190
                        5f at 260
                    })
                }
                is PinAnswer.Locked -> {
                    problem = null
                    lockedFor = answer.seconds
                    haptics.performHapticFeedback(HapticFeedbackType.Reject)
                }
            }
        }
    }

    val keyboard = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { keyboard.requestFocus() } }
    val scheme = MaterialTheme.colorScheme
    val ink = if (onColor) scheme.onPrimaryContainer else scheme.onSurface
    val keyColor = if (onColor) scheme.surface.copy(alpha = 0.5f) else scheme.surfaceContainerHighest

    BoxWithConstraints(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .focusRequester(keyboard)
            .onKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
                val typed = event.utf16CodePoint.toChar()
                when {
                    typed in '0'..'9' -> type(typed)
                    event.key == Key.Backspace -> erase()
                    event.key == Key.Enter || event.key == Key.NumPadEnter -> submit()
                    else -> return@onKeyEvent false
                }
                true
            }
            .focusable()
    ) {
        val beside = maxWidth > maxHeight && maxHeight < 560.dp
        val face = when {
            avatar == null -> 0.dp
            beside -> 84.dp
            maxHeight < 640.dp -> 72.dp
            else -> 112.dp
        }
        // What the face and the words above the keys need is taken off first.
        val key = if (beside) ((maxHeight - 30.dp) / 4).coerceIn(48.dp, 76.dp) else ((maxHeight - face - 262.dp) / 4).coerceIn(52.dp, 84.dp)

        val words: @Composable () -> Unit = {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.widthIn(max = 340.dp)) {
                if (avatar != null) ProfileAvatarBadge(
                    avatar = avatar,
                    size = face,
                    mood = when {
                        locked -> FaceMood.Dizzy
                        problem != null -> FaceMood.Startled
                        pin.isNotEmpty() -> FaceMood.EyesShut
                        else -> null
                    }
                )
                Text(
                    title,
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Black,
                    color = ink,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 8.dp).semantics { heading() }
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(top = 20.dp).height(22.dp).graphicsLayer { translationX = shake.value.dp.toPx() }
                ) {
                    // The shortest PIN's worth of places, and one more for each digit past it.
                    repeat(maxOf(ProfilePin.MIN_LENGTH, pin.length)) { place -> PinDot(place < pin.length, ink) }
                }
                Text(
                    text = if (locked) stringResource(R.string.pin_locked_seconds, lockedFor) else problem ?: stringResource(R.string.pin_hint_digits),
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = if (locked || problem != null) FontWeight.Bold else FontWeight.Normal,
                    color = if (locked || problem != null) scheme.error else ink.copy(alpha = 0.8f),
                    textAlign = TextAlign.Center,
                    // Announced when it goes wrong, not at every second of the countdown.
                    modifier = Modifier.padding(top = 12.dp).heightIn(min = 28.dp)
                        .semantics { if (!locked) liveRegion = LiveRegionMode.Polite }
                )
            }
        }
        val keys: @Composable () -> Unit = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.alpha(if (locked) 0.4f else 1f)) {
                listOf("123", "456", "789").forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        row.forEach { digit -> PinKey(digit.toString(), key, keyColor, ink, !locked, onClick = { type(digit) }) }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    PinKey(
                        stringResource(R.string.pin_backspace), key, Color.Transparent, ink, !locked && pin.isNotEmpty(),
                        icon = Icons.AutoMirrored.Filled.Backspace,
                        onLongClick = { erase(all = true) },
                        onLongClickLabel = stringResource(R.string.pin_clear),
                        onClick = { erase() }
                    )
                    PinKey("0", key, keyColor, ink, !locked, onClick = { type('0') })
                    PinKey(stringResource(R.string.pin_submit), key, scheme.primary, scheme.onPrimary, ready, icon = Icons.Default.Check, onClick = ::submit)
                }
            }
        }
        val cancel: @Composable () -> Unit = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = onCancel, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.action_cancel), color = ink, style = MaterialTheme.typography.titleSmall)
                }
                if (onForgot != null) TextButton(onClick = onForgot, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.pin_forgot), color = ink, style = MaterialTheme.typography.titleSmall)
                }
            }
        }

        if (beside) Row(verticalAlignment = Alignment.CenterVertically) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                words()
                cancel()
            }
            Spacer(Modifier.width(48.dp))
            keys()
        } else Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.verticalScroll(rememberScrollState())) {
            words()
            Spacer(Modifier.height(16.dp))
            keys()
            cancel()
        }
    }
}

@Composable
private fun PinDot(filled: Boolean, color: Color) {
    val size by animateDpAsState(if (filled) 20.dp else 12.dp, ExpressiveMotion.spatialSpec(), label = "Dot")
    Box(
        Modifier
            .size(size.coerceAtLeast(0.dp))
            .background(if (filled) color else color.copy(alpha = 0.28f), CircleShape)
    )
}

@Composable
private fun PinKey(
    label: String,
    size: Dp,
    color: Color,
    ink: Color,
    enabled: Boolean,
    onClick: () -> Unit,
    icon: ImageVector? = null,
    onLongClick: (() -> Unit)? = null,
    onLongClickLabel: String? = null
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val corner by animateDpAsState(if (pressed) size * 0.26f else size / 2, ExpressiveMotion.spatialSpec(), label = "Key corner")
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(corner.coerceAtLeast(0.dp)))
            .background(color.copy(alpha = if (enabled || icon == null) color.alpha else color.alpha * 0.35f))
            .combinedClickable(
                interactionSource = interaction,
                indication = androidx.compose.material3.ripple(),
                enabled = enabled,
                role = Role.Button,
                onLongClick = onLongClick,
                onLongClickLabel = onLongClickLabel,
                onClick = onClick
            )
            .then(if (icon != null) Modifier.semantics { contentDescription = label } else Modifier)
    ) {
        if (icon != null) Icon(icon, contentDescription = null, tint = if (enabled) ink else ink.copy(alpha = 0.4f), modifier = Modifier.size(28.dp))
        else Text(label, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = ink)
    }
}
