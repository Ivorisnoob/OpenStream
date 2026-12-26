@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)

package com.ivor.openstream.presentation.welcome

import android.content.Context
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ivor.openstream.R
import com.ivor.openstream.data.images.ProfilePhotos
import com.ivor.openstream.data.repository.ProfileRepository
import com.ivor.openstream.data.settings.AppSettings
import com.ivor.openstream.data.settings.AppSettingsStore
import com.ivor.openstream.data.settings.ThemeMode
import com.ivor.openstream.domain.model.Profile
import com.ivor.openstream.domain.model.ProfilePicture
import com.ivor.openstream.domain.model.StreamFace
import com.ivor.openstream.presentation.components.ExpressiveMotion
import com.ivor.openstream.presentation.components.SeedTheme
import com.ivor.openstream.presentation.profiles.FaceMaker
import com.ivor.openstream.presentation.profiles.LivePicture
import com.ivor.openstream.presentation.profiles.PhotoButtons
import com.ivor.openstream.presentation.profiles.ProfileAvatarBadge
import com.ivor.openstream.presentation.profiles.colors
import com.ivor.openstream.presentation.profiles.rememberFaceLife
import com.ivor.openstream.ui.theme.artworkColorScheme
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

@HiltViewModel
class WelcomeViewModel @Inject constructor(
    @ApplicationContext context: Context,
    private val profiles: ProfileRepository,
    private val photos: ProfilePhotos,
    private val settings: AppSettingsStore
) : ViewModel() {
    /**
     * A file of its own, left out of the phone's backups: a restored "seen" would hide the welcome
     * from someone who has only just installed the app.
     */
    private val preferences = context.getSharedPreferences("welcome", Context.MODE_PRIVATE)
    private val _show = MutableStateFlow(!preferences.getBoolean(KEY_SEEN, false))
    val show: StateFlow<Boolean> = _show.asStateFlow()

    /** Whoever this phone starts out with; null until it has loaded. */
    val profile: StateFlow<Profile?> = profiles.activeProfile
    val appSettings: StateFlow<AppSettings> = settings.settings
    val hasKidsLock: StateFlow<Boolean> = settings.hasKidsLock

    fun setTheme(mode: ThemeMode) = settings.update { it.copy(themeMode = mode) }

    /** Copies a picked photo into the app; its name, or null when it can't be opened. */
    suspend fun addPhoto(source: Uri): String? = photos.add(source)

    /** Keeps the name and picture made here. A blank name leaves the one there was. */
    fun save(name: String, avatar: String) {
        preferences.edit().putBoolean(KEY_SEEN, true).apply()
        val current = profile.value ?: return
        val newName = name.trim().ifEmpty { current.name }
        if (newName == current.name && avatar == current.avatar) return
        viewModelScope.launch { profiles.update(current.id, newName, avatar, current.isKids) }
    }

    fun dismiss() {
        _show.value = false
        preferences.edit().putBoolean(KEY_SEEN, true).apply()
    }

    private companion object {
        const val KEY_SEEN = "seen"
    }
}

private enum class Step { HELLO, YOU, LOOK, HEY }

/**
 * Seen once by everyone, whether the app is new or was updated: hello, then who they are, then how
 * the app should look and what to expect of it. All of it can be skipped, and changed in Settings.
 *
 * @param waiting something else comes first, such as choosing who is watching. It is shown after.
 */
@Composable
fun WelcomeScreen(waiting: Boolean, viewModel: WelcomeViewModel = hiltViewModel()) {
    val show by viewModel.show.collectAsState()
    val profile by viewModel.profile.collectAsState()
    val fade = ExpressiveMotion.finiteEffectsSpec()
    AnimatedVisibility(show && !waiting, enter = fadeIn(fade), exit = fadeOut(fade) + scaleOut(fade, targetScale = 1.08f)) {
        val start = profile
        // Covers Home from the first frame, also while the profile is still loading.
        if (start == null) Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background))
        // Starts over with the right name and face if somebody else was picked.
        else key(start.id) { WelcomePages(start, viewModel) }
    }
}

@Composable
private fun WelcomePages(start: Profile, viewModel: WelcomeViewModel) {
    var step by rememberSaveable { mutableStateOf(Step.HELLO) }
    var name by rememberSaveable { mutableStateOf(start.name.takeUnless { it == ProfileRepository.DEFAULT_NAME }.orEmpty()) }
    var avatar by rememberSaveable { mutableStateOf(start.avatar) }
    val picture = remember(avatar) { ProfilePicture.decode(avatar) }
    val settings by viewModel.appSettings.collectAsState()
    val hasKidsLock by viewModel.hasKidsLock.collectAsState()
    // A locked kids profile can't be changed without the PIN, here or anywhere else.
    val steps = if (hasKidsLock && start.isKids) Step.entries - Step.YOU else Step.entries
    val at = steps.indexOf(step)
    val still = ExpressiveMotion.reducedMotion()
    val haptics = LocalHapticFeedback.current
    val focus = LocalFocusManager.current
    val fade = ExpressiveMotion.finiteEffectsSpec()

    fun go(to: Step) {
        focus.clearFocus()
        haptics.performHapticFeedback(if (to == Step.HEY) HapticFeedbackType.Confirm else HapticFeedbackType.SegmentTick)
        step = to
    }
    BackHandler(enabled = step == Step.YOU || step == Step.LOOK) { go(steps[at - 1]) }
    LaunchedEffect(step) {
        if (step != Step.HEY) return@LaunchedEffect
        viewModel.save(name, avatar)
        // Long enough to read a name, short enough not to be waited for.
        if (!still) delay(1_100)
        viewModel.dismiss()
    }

    // The whole welcome takes on the colour of the face being made.
    SeedTheme(picture.face.colors.accent) {
        val colors = MaterialTheme.colorScheme
        val filled = step == Step.HELLO || step == Step.HEY
        val page by animateColorAsState(if (filled) colors.primaryContainer else colors.background, ExpressiveMotion.effectsSpec(), label = "Page")
        Surface(
            color = page,
            contentColor = if (filled) colors.onPrimaryContainer else colors.onBackground,
            // Nothing behind it takes a touch.
            modifier = Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { focus.clearFocus() } }
        ) {
            BoxWithConstraints {
                val wide = maxWidth > maxHeight
                // On its side, a phone with its keyboard up has room for the name and nothing else.
                val short = maxHeight < 480.dp
                val cramped = short && WindowInsets.isImeVisible
                Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
                    if (step != Step.HEY && !cramped) TopRow(at, steps.size - 1, short, onSkip = viewModel::dismiss)
                    AnimatedContent(
                        targetState = step,
                        transitionSpec = { (fadeIn(fade) + scaleIn(fade, initialScale = 0.92f)) togetherWith fadeOut(fade) },
                        contentAlignment = Alignment.Center,
                        label = "Welcome page",
                        modifier = Modifier.weight(1f).fillMaxWidth()
                    ) { shown ->
                        when (shown) {
                            Step.HELLO -> Spread(wide, art = { Cast() }) {
                                Title(stringResource(R.string.welcome_title), big = true)
                                Line(stringResource(R.string.home_onboarding_title))
                            }
                            Step.YOU -> Spread(wide, art = { LivePicture(picture) }, titleFirst = { Title(stringResource(R.string.welcome_who)) }) {
                                PhotoButtons(picture, viewModel::addPhoto, onChange = { avatar = it.encode() })
                                OutlinedTextField(
                                    value = name,
                                    onValueChange = { name = it.take(24) },
                                    label = { Text(stringResource(R.string.welcome_name)) },
                                    singleLine = true,
                                    shape = RoundedCornerShape(24.dp),
                                    textStyle = MaterialTheme.typography.titleLarge,
                                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
                                    keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
                                    modifier = Modifier.fillMaxWidth()
                                )
                                FaceMaker(picture, onChange = { avatar = it.encode() }, Modifier.padding(top = 16.dp))
                            }
                            Step.LOOK -> Spread(
                                wide,
                                art = { Looks(settings.themeMode, picture, if (short) 340.dp else 480.dp, viewModel::setTheme) },
                                titleFirst = { Title(stringResource(R.string.welcome_look)) }
                            ) { GoodToKnow() }
                            Step.HEY -> Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                                modifier = Modifier.fillMaxSize().padding(24.dp)
                            ) {
                                ProfileAvatarBadge(avatar, size = 200.dp)
                                Title(if (name.isBlank()) stringResource(R.string.welcome_title) else stringResource(R.string.pf_hey, name.trim()), big = true)
                                Line(stringResource(R.string.pf_thanks))
                            }
                        }
                    }
                    if (step != Step.HEY && !cramped) BottomRow(
                        label = stringResource(
                            when (step) {
                                Step.HELLO -> R.string.welcome_start
                                Step.YOU -> R.string.welcome_thats_me
                                else -> R.string.welcome_watch
                            }
                        ),
                        short = short,
                        onBack = if (step == Step.HELLO) null else ({ go(steps[at - 1]) }),
                        onNext = { go(steps[at + 1]) }
                    )
                }
            }
        }
    }
}

/** How far along it is, and a way out. */
@Composable
private fun TopRow(at: Int, count: Int, short: Boolean, onSkip: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().heightIn(min = if (short) 48.dp else 56.dp).padding(start = 24.dp, end = 12.dp)) {
        val label = stringResource(R.string.welcome_step, at + 1, count)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.clearAndSetSemantics { contentDescription = label }) {
            repeat(count) { index ->
                val width by animateDpAsState(if (index == at) 32.dp else 10.dp, ExpressiveMotion.spatialSpec(), label = "Step")
                Box(Modifier.size(width.coerceAtLeast(0.dp), 10.dp).background(LocalContentColor.current.copy(alpha = if (index <= at) 1f else 0.25f), CircleShape))
            }
        }
        Spacer(Modifier.weight(1f))
        if (at < count - 1) TextButton(
            onClick = onSkip,
            colors = ButtonDefaults.textButtonColors(contentColor = LocalContentColor.current),
            modifier = Modifier.heightIn(min = 48.dp)
        ) { Text(stringResource(R.string.welcome_skip), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold) }
    }
}

@Composable
private fun BottomRow(label: String, short: Boolean, onBack: (() -> Unit)?, onNext: () -> Unit) {
    Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = if (short) 4.dp else 12.dp)) {
        val height = if (short) 52.dp else 64.dp
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.widthIn(max = 560.dp)) {
            if (onBack != null) FilledTonalIconButton(onClick = onBack, shapes = IconButtonDefaults.shapes(), modifier = Modifier.size(height)) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.cd_back))
            }
            Button(onClick = onNext, shapes = ButtonDefaults.shapes(), modifier = Modifier.weight(1f).heightIn(min = height)) {
                Text(label, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black)
            }
        }
    }
}

/** A picture and what goes with it: under each other, or side by side when there is more width than height. */
@Composable
private fun Spread(
    wide: Boolean,
    art: @Composable () -> Unit,
    titleFirst: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    if (wide) Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(24.dp, Alignment.CenterHorizontally),
        modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp)
    ) {
        Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) { art() }
        Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.widthIn(max = 520.dp).verticalScroll(rememberScrollState())) {
                titleFirst?.invoke()
                content()
            }
        }
    } else Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.widthIn(max = 608.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 8.dp)
        ) {
            titleFirst?.invoke()
            art()
            content()
        }
    }
}

@Composable
private fun Title(text: String, big: Boolean = false) {
    Text(
        text,
        style = if (big) MaterialTheme.typography.displayLarge else MaterialTheme.typography.displaySmall,
        fontWeight = FontWeight.Black,
        textAlign = TextAlign.Center,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(vertical = 8.dp).semantics { heading() }
    )
}

@Composable
private fun Line(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium, color = LocalContentColor.current.copy(alpha = 0.8f), textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 8.dp))
}

/** The faces that gather round the app's own mark, in the order they turn up. */
private val Company = listOf(0, 7, 3, 9, 10, 5, 11).map { StreamFace.Characters[it] }

@Composable
private fun Cast() {
    val still = ExpressiveMotion.reducedMotion()
    val arrive = remember { Animatable(if (still) 1f else 0f) }
    LaunchedEffect(Unit) { arrive.animateTo(1f, spring(dampingRatio = 0.6f, stiffness = 90f)) }
    BoxWithConstraints(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        val size = min(min(maxWidth, maxHeight), 380.dp)
        // Only for looks, so it is quiet to a screen reader.
        Box(Modifier.size(size).clearAndSetSemantics { }, contentAlignment = Alignment.Center) {
            AppMark(size * 0.38f, Modifier.graphicsLayer {
                val scale = 0.5f + 0.5f * arrive.value
                scaleX = scale
                scaleY = scale
            })
            Company.forEachIndexed { index, face ->
                CastMember(face, index, size, turn = { arrive.value })
            }
        }
    }
}

/** One of the company. It swings in along the ring, pops up in its turn, and minds being poked. */
@Composable
private fun CastMember(face: StreamFace, index: Int, room: Dp, turn: () -> Float) {
    val still = ExpressiveMotion.reducedMotion()
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val life = rememberFaceLife()
    val pop = remember { Animatable(if (still) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (still) return@LaunchedEffect
        delay(200L + index * 90L)
        pop.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = 260f))
    }
    val radius = room * 0.375f
    ProfileAvatarBadge(
        avatar = remember(face) { ProfilePicture(face).encode() },
        size = room * 0.25f,
        life = life,
        modifier = Modifier
            .offset {
                val angle = (index * 2f / Company.size - 0.5f - 0.5f * (1f - turn())) * PI.toFloat()
                IntOffset((cos(angle) * radius.toPx()).toInt(), (sin(angle) * radius.toPx()).toInt())
            }
            .graphicsLayer {
                scaleX = pop.value
                scaleY = pop.value
            }
            .clickable(interactionSource = null, indication = null) {
                haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                life.poke(scope, still)
            }
    )
}

/** The launcher icon's two layers, so this is the real mark rather than a lookalike. */
@Composable
private fun AppMark(size: Dp, modifier: Modifier = Modifier) {
    Box(modifier.size(size).clip(MaterialShapes.Cookie9Sided.toShape())) {
        Image(painterResource(R.drawable.ic_launcher_background), contentDescription = null, modifier = Modifier.fillMaxSize())
        Image(painterResource(R.drawable.ic_launcher_foreground), contentDescription = null, modifier = Modifier.fillMaxSize())
    }
}

/** Light, dark or whatever the phone does, each shown as a tiny page. Picking one changes everything at once. */
@Composable
private fun Looks(chosen: ThemeMode, picture: ProfilePicture, maxWidth: Dp, onPick: (ThemeMode) -> Unit) {
    val haptics = LocalHapticFeedback.current
    val seed = picture.face.colors.accent
    val light = remember(seed) { artworkColorScheme(seed, dark = false) }
    val dark = remember(seed) { artworkColorScheme(seed, dark = true) }
    val colors = MaterialTheme.colorScheme
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.widthIn(max = maxWidth).fillMaxWidth().padding(vertical = 12.dp).selectableGroup()) {
        listOf(ThemeMode.LIGHT, ThemeMode.DARK, ThemeMode.SYSTEM).forEach { mode ->
            val picked = mode == chosen
            val corner by animateDpAsState(if (picked) 36.dp else 24.dp, ExpressiveMotion.spatialSpec(), label = "Look corner")
            Surface(
                selected = picked,
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                    onPick(mode)
                },
                shape = RoundedCornerShape(corner.coerceAtLeast(0.dp)),
                color = if (picked) colors.primary else colors.surfaceContainerHighest,
                contentColor = if (picked) colors.onPrimary else colors.onSurface,
                modifier = Modifier.weight(1f)
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(8.dp)) {
                    val inner = RoundedCornerShape((corner - 8.dp).coerceAtLeast(0.dp))
                    Box(Modifier.fillMaxWidth().aspectRatio(0.72f).clip(inner)) {
                        TinyPage(if (mode == ThemeMode.DARK) dark else light)
                        if (mode == ThemeMode.SYSTEM) TinyPage(dark, Modifier.clip(LowerHalf))
                    }
                    Text(
                        stringResource(
                            when (mode) {
                                ThemeMode.LIGHT -> R.string.st_theme_light
                                ThemeMode.DARK -> R.string.st_theme_dark
                                ThemeMode.SYSTEM -> R.string.welcome_like_phone
                            }
                        ),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        modifier = Modifier.padding(vertical = 10.dp)
                    )
                }
            }
        }
    }
}

/** Everything under the line from the top right corner to the bottom left. */
private val LowerHalf: Shape = GenericShape { size, _ ->
    moveTo(size.width, 0f)
    lineTo(size.width, size.height)
    lineTo(0f, size.height)
    close()
}

@Composable
private fun TinyPage(scheme: ColorScheme, modifier: Modifier = Modifier) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = modifier.fillMaxSize().background(scheme.background).padding(8.dp)) {
        Box(Modifier.fillMaxWidth().weight(1.5f).background(scheme.primaryContainer, RoundedCornerShape(12.dp)))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.weight(1f)) {
            listOf(scheme.tertiaryContainer, scheme.surfaceContainerHighest, scheme.secondaryContainer).forEach {
                Box(Modifier.weight(1f).fillMaxHeight().background(it, RoundedCornerShape(6.dp)))
            }
        }
        Box(Modifier.align(Alignment.CenterHorizontally).fillMaxWidth(0.7f).height(8.dp).background(scheme.primary, CircleShape))
    }
}

/** What to expect, before the first search disappoints. */
@Composable
private fun GoodToKnow() {
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.tertiaryContainer,
        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(16.dp)) {
            // Asleep in the cinema.
            ProfileAvatarBadge(remember { ProfilePicture(StreamFace.Characters.last()).encode() }, size = 72.dp, life = null)
            Column(Modifier.padding(start = 14.dp)) {
                Text(stringResource(R.string.player_not_everything), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Black)
                Text(stringResource(R.string.we_sources_changing), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 2.dp))
            }
        }
    }
}
