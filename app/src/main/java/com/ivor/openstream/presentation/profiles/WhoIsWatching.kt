@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.ivor.openstream.presentation.profiles

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ivor.openstream.R
import com.ivor.openstream.domain.model.Profile
import com.ivor.openstream.domain.model.ProfilePicture
import com.ivor.openstream.presentation.components.rememberBackPeek
import com.ivor.openstream.presentation.components.ExpressiveMotion
import com.ivor.openstream.presentation.components.SeedTheme
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.hypot
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** What the shape that has grown over the picker is for. It always grows out of [from]. */
private sealed interface Gate {
    val from: Profile

    /** On the way in. */
    class Open(override val from: Profile) : Gate

    /** [from] asks for its own PIN; [then] is where they were going besides into it. */
    class OwnPin(override val from: Profile, val then: () -> Unit = {}) : Gate

    /** Leaving the kids profile [from] asks for the parents' PIN; [then] is where they were going. */
    class KidsLock(override val from: Profile, val then: () -> Unit) : Gate
}

/**
 * "Who's watching?": everyone as a big shape in their own colour. The one that is tapped grows until
 * it covers the screen, and either fades into Home or, if it is locked, becomes the PIN page.
 *
 * @param locked the active profile's PIN has not been entered yet; once it has, it isn't asked again.
 * @param onBack leaves without choosing; null when someone has to be chosen first.
 */
@Composable
fun WhoIsWatchingScreen(
    profiles: List<Profile>,
    activeId: Long?,
    locked: Boolean,
    viewModel: ProfilesViewModel,
    onSelect: (Profile) -> Unit,
    onManage: () -> Unit,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null
) {
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val still = ExpressiveMotion.reducedMotion()
    val latestSelect by rememberUpdatedState(onSelect)

    // Kids lock: leaving a kids profile for one without its own PIN, or managing profiles, first
    // asks for the parental PIN set in Settings. A profile's own PIN already keeps a child out.
    val hasKidsLock by viewModel.hasKidsLock.collectAsState()
    val active = profiles.firstOrNull { it.id == activeId }
    val kidsLocked = hasKidsLock && active?.isKids == true

    var gate by remember { mutableStateOf<Gate?>(null) }
    val grow = remember { Animatable(0f) }
    val growSpec = if (still) snap<Float>() else tween(460, easing = FastOutSlowInEasing)
    var root by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val faces = remember { mutableStateMapOf<Long, Rect>() }

    fun open(next: Gate) {
        if (gate != null) return
        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
        gate = next
        scope.launch {
            grow.animateTo(1f, growSpec)
            if (next is Gate.Open) {
                // Long enough to read a name, short enough not to be waited for.
                if (!still) delay(160)
                latestSelect(next.from)
            }
        }
    }

    fun close() {
        scope.launch {
            grow.animateTo(0f, growSpec)
            gate = null
        }
    }

    // Help with a forgotten PIN, and the new profile it can lead to.
    var forgot by remember { mutableStateOf(false) }
    var adding by remember { mutableStateOf(false) }

    /** Past the PIN page. */
    fun enter(passed: Gate) {
        if (passed is Gate.KidsLock) passed.then() else onSelect(passed.from)
        if (passed is Gate.OwnPin) passed.then()
    }

    fun guarded(action: () -> Unit, otherwise: () -> Unit) {
        if (kidsLocked) open(Gate.KidsLock(active, action)) else otherwise()
    }

    // Nobody to choose between, so it starts at the PIN.
    LaunchedEffect(profiles.size) {
        val only = profiles.singleOrNull()
        if (locked && only?.hasPin == true && gate == null) {
            gate = Gate.OwnPin(only)
            grow.snapTo(1f)
        }
    }

    val peek = rememberBackPeek(enabled = gate == null && onBack != null) { onBack?.invoke() }

    val background = MaterialTheme.colorScheme.background
    val glow = avatarColors((active ?: profiles.firstOrNull())?.avatar).first
    Box(
        modifier
            .fillMaxSize()
            .then(peek)
            .background(background)
            .background(Brush.verticalGradient(0f to glow.copy(alpha = 0.55f), 0.6f to glow.copy(alpha = 0f)))
            // Nothing behind the picker takes a touch that misses a face.
            .pointerInput(Unit) { detectTapGestures { } }
            .onGloballyPositioned { root = it }
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 16.dp)
        ) {
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                val short = maxHeight < 420.dp
                val titleRoom = if (short) 64.dp else 128.dp
                val layout = remember(profiles.size, maxWidth, maxHeight) { faceLayout(profiles.size, maxWidth, maxHeight - titleRoom) }
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                ) {
                    Text(
                        text = stringResource(R.string.pf_who_watching),
                        style = if (short) MaterialTheme.typography.headlineLarge else MaterialTheme.typography.displayMedium,
                        fontWeight = FontWeight.Black,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .padding(top = if (short) 12.dp else 40.dp, bottom = if (short) 8.dp else 24.dp)
                            .semantics { heading() }
                    )
                    // Fills what the title leaves, so few profiles sit in the middle of it.
                    Column(
                        verticalArrangement = Arrangement.SpaceEvenly,
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.heightIn(min = this@BoxWithConstraints.maxHeight - titleRoom)
                    ) {
                        profiles.withIndex().chunked(layout.columns).forEach { row ->
                            Row(horizontalArrangement = Arrangement.spacedBy(FaceGap)) {
                                row.forEach { (index, profile) ->
                                    FaceTile(
                                        profile = profile,
                                        size = layout.size,
                                        selected = profile.id == activeId,
                                        // Its picture is on its way to the middle.
                                        away = (gate as? Gate.Open)?.from?.id == profile.id,
                                        order = index,
                                        onPlaced = { face -> root?.takeIf { it.isAttached }?.let { faces[profile.id] = it.localBoundingBoxOf(face) } },
                                        onClick = {
                                            when {
                                                profile.hasPin && (locked || profile.id != activeId) -> open(Gate.OwnPin(profile))
                                                profile.isKids || profile.id == activeId -> open(Gate.Open(profile))
                                                else -> guarded(action = { onSelect(profile) }) { open(Gate.Open(profile)) }
                                            }
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
            FilledTonalButton(
                onClick = {
                    guarded(action = onManage) {
                        if (locked && active != null) open(Gate.OwnPin(active, then = onManage)) else onManage()
                    }
                },
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier.padding(top = 8.dp, bottom = 20.dp).heightIn(min = 52.dp)
            ) {
                Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.st_manage_profiles), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            }
        }

        gate?.let { current ->
            val picture = remember(current) { ProfilePicture.decode(current.from.avatar) }
            SeedTheme(picture.face.colors.accent) {
                val colors = MaterialTheme.colorScheme
                GrowingShape(picture, colors.primaryContainer, faces[current.from.id], { grow.value }, Modifier.fillMaxSize())
                if (current is Gate.Open) Welcome(current.from, faces[current.from.id], { grow.value }, colors.onPrimaryContainer)
                else PinPage(
                    gate = current,
                    shown = grow.targetValue == 1f,
                    check = { pin ->
                        (if (current is Gate.KidsLock) viewModel.checkKidsLock(pin) else viewModel.checkPin(current.from, pin)).toAnswer()
                    },
                    // The colour already covers the screen, so it goes straight in.
                    onAccepted = { enter(current) },
                    onForgot = if (current is Gate.OwnPin) { { forgot = true } } else null,
                    onBackProgress = { held -> if (!still) scope.launch { grow.snapTo(1f - 0.45f * held) } },
                    onBackCancelled = { scope.launch { grow.animateTo(1f, growSpec) } },
                    onClose = ::close
                )
            }
            if (forgot) PinSheet(
                profile = current.from,
                viewModel = viewModel,
                forgotten = true,
                onOpened = {
                    forgot = false
                    enter(current)
                },
                onDismiss = { forgot = false },
                // A new profile would be a way out of a kids one, so the parents' PIN goes first there.
                onNewProfile = if (kidsLocked) null else {
                    {
                        forgot = false
                        adding = true
                    }
                }
            )
        }
        if (adding) ProfileEditorSheet(
            initial = null,
            onPickPhoto = viewModel::addPhoto,
            onSave = { name, avatar, kids ->
                adding = false
                viewModel.create(name, avatar, kids) { latestSelect(it) }
            },
            onDismiss = { adding = false }
        )
    }
}

private val FaceGap = 16.dp

/** Name and labels under a face. */
private val FaceLabelRoom = 92.dp

private class FaceLayout(val columns: Int, val size: Dp)

/** The arrangement that makes the faces as big as they can be; past that, the page scrolls. */
private fun faceLayout(count: Int, width: Dp, height: Dp): FaceLayout {
    val most = ((width + FaceGap) / (112.dp + FaceGap)).toInt().coerceIn(1, count.coerceAtLeast(1))
    return (1..most).map { columns ->
        val rows = (count + columns - 1) / columns
        val across = (width - FaceGap * (columns - 1)) / columns
        FaceLayout(columns, minOf(across, height / rows.coerceAtLeast(1) - FaceLabelRoom).coerceIn(112.dp, 232.dp))
    }.maxBy { it.size.value }
}

@Composable
private fun FaceTile(
    profile: Profile,
    size: Dp,
    selected: Boolean,
    away: Boolean,
    /** Its place in line, so they arrive one after another. */
    order: Int,
    onPlaced: (LayoutCoordinates) -> Unit,
    onClick: () -> Unit
) {
    val still = ExpressiveMotion.reducedMotion()
    val arrive = remember { Animatable(if (still) 1f else 0f) }
    LaunchedEffect(Unit) {
        delay(order * 70L)
        arrive.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = 260f))
    }
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val press by animateFloatAsState(if (pressed) 1f else 0f, ExpressiveMotion.spatialSpec(), label = "Face press")
    // Whoever watched last sways a little, as if it already knows.
    val sway = if (selected && !still) {
        rememberInfiniteTransition(label = "Sway").animateFloat(-5f, 5f, infiniteRepeatable(tween(2_200), RepeatMode.Reverse), label = "Sway")
    } else null
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .width(size)
            .clickable(
                interactionSource = interaction,
                // The shape itself answers the finger.
                indication = null,
                role = Role.Button,
                onClickLabel = stringResource(R.string.pf_watch_as, profile.name),
                onClick = onClick
            )
            .padding(bottom = 8.dp)
    ) {
        ProfileAvatarBadge(
            avatar = profile.avatar,
            size = size,
            modifier = Modifier
                .onGloballyPositioned(onPlaced)
                .graphicsLayer {
                    val scale = (arrive.value * (1f - 0.08f * press)).coerceAtLeast(0f)
                    scaleX = scale
                    scaleY = scale
                    alpha = if (away) 0f else 1f
                    rotationZ = (sway?.value ?: 0f) + 8f * press - 50f * (1f - arrive.value)
                }
        )
        Text(
            text = profile.name,
            style = if (size >= 160.dp) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.titleLarge,
            fontWeight = if (selected) FontWeight.Black else FontWeight.Bold,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 10.dp).graphicsLayer { alpha = arrive.value.coerceIn(0f, 1f) }
        )
        if (profile.isKids || profile.hasPin) Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(top = 4.dp).graphicsLayer { alpha = arrive.value.coerceIn(0f, 1f) }
        ) {
            if (profile.isKids) KidsLabel()
            if (profile.hasPin) Icon(
                Icons.Default.Lock,
                contentDescription = stringResource(R.string.pin_on),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

/** Someone's shape on its way from their picture to covering everything, turning from their colour to the page's. */
@Composable
private fun GrowingShape(picture: ProfilePicture, page: Color, from: Rect?, progress: () -> Float, modifier: Modifier) {
    val shape = picture.face.polygon.toShape()
    val fill = picture.face.colors.fill
    val photo = rememberPhoto(picture) != null
    Box(
        modifier
            .pointerInput(Unit) { detectTapGestures { } }
            .drawBehind {
                val t = progress()
                if (t <= 0f) return@drawBehind
                val middle = Offset(size.width / 2, size.height / 2)
                val picked = from ?: Rect(middle, 0f)
                // A face leaves room for its ears; a photo fills its shape.
                val start = if (photo) picked else Rect(
                    Offset(picked.left + picked.width * BODY_LEFT, picked.top + picked.height * BODY_TOP),
                    Size(picked.width * BODY, picked.height * BODY)
                )
                // Twice the diagonal, and more for a heart: even its notch ends up off screen.
                val across = start.width + (hypot(size.width, size.height) * 2.6f - start.width) * t
                val at = lerp(start.center, middle, t)
                rotate(70f * t, at) {
                    translate(at.x - across / 2, at.y - across / 2) {
                        drawOutline(shape.createOutline(Size(across, across), layoutDirection, this), lerp(fill, page, (t * 1.6f).coerceAtMost(1f)))
                    }
                }
            }
    )
}

/** Their picture travels to the middle while their colour fills the screen, and is greeted there. */
@Composable
private fun Welcome(profile: Profile, from: Rect?, progress: () -> Float, color: Color) {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(140)
        shown = true
    }
    val fade = ExpressiveMotion.finiteEffectsSpec()
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val middle = Offset(constraints.maxWidth / 2f, constraints.maxHeight / 2f - with(LocalDensity.current) { 40.dp.toPx() })
        ProfileAvatarBadge(
            avatar = profile.avatar,
            size = 200.dp,
            life = null,
            modifier = Modifier.offset(y = (-40).dp).graphicsLayer {
                val t = progress()
                val start = from ?: return@graphicsLayer
                val scale = start.width / size.width + (1f - start.width / size.width) * t
                scaleX = scale
                scaleY = scale
                translationX = (start.center.x - middle.x) * (1f - t)
                translationY = (start.center.y - middle.y) * (1f - t)
            }
        )
        AnimatedVisibility(shown, enter = fadeIn(fade) + scaleIn(fade, initialScale = 0.8f), exit = fadeOut(fade), modifier = Modifier.offset(y = 110.dp)) {
            Text(
                stringResource(R.string.pf_hey, profile.name),
                style = MaterialTheme.typography.displaySmall,
                fontWeight = FontWeight.Black,
                color = color,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 24.dp)
            )
        }
    }
}

@Composable
private fun PinPage(
    gate: Gate,
    shown: Boolean,
    check: suspend (String) -> PinAnswer,
    onAccepted: () -> Unit,
    onForgot: (() -> Unit)?,
    onBackProgress: (Float) -> Unit,
    onBackCancelled: () -> Unit,
    onClose: () -> Unit
) {
    val fade = ExpressiveMotion.finiteEffectsSpec()
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(shown) { visible = shown }
    PredictiveBackHandler(enabled = shown) { progress ->
        try {
            progress.collect { onBackProgress(it.progress) }
            onClose()
        } catch (cancelled: CancellationException) {
            onBackCancelled()
            throw cancelled
        }
    }
    AnimatedVisibility(visible, enter = fadeIn(fade) + scaleIn(fade, initialScale = 0.92f), exit = fadeOut(fade)) {
        Box(Modifier.fillMaxSize().safeDrawingPadding().padding(16.dp), contentAlignment = Alignment.Center) {
            PinPad(
                title = if (gate is Gate.KidsLock) stringResource(R.string.st_kids_lock_enter) else stringResource(R.string.pin_for_name, gate.from.name),
                avatar = gate.from.avatar,
                onColor = true,
                check = check,
                onAccepted = onAccepted,
                onCancel = onClose,
                onForgot = onForgot
            )
        }
    }
}
