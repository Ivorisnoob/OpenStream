package com.ivor.openstream.presentation.home

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.contentColorFor
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.SingletonImageLoader
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import com.ivor.openstream.R
import com.ivor.openstream.data.images.TmdbImages
import com.ivor.openstream.data.remote.model.AnimeDto
import com.ivor.openstream.presentation.components.ArtworkTheme
import com.ivor.openstream.presentation.components.ConnectedChoiceGroup
import com.ivor.openstream.presentation.components.ExpressiveMotion
import com.ivor.openstream.presentation.components.ShareTint
import com.ivor.openstream.presentation.components.glossy
import com.ivor.openstream.presentation.components.isCompactWidth
import com.ivor.openstream.presentation.components.rememberTilt
import com.ivor.openstream.presentation.components.rememberBackPeek
import com.ivor.openstream.presentation.components.squish
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull

/** Help on Home for choosing: let the app pick, or say how much time there is. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ChooseForMe(onPick: () -> Unit, onTime: () -> Unit, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    // Two halves of one shape: side by side where there is room, else one on top of the other.
    val big = 36.dp
    val small = 10.dp
    val pick: @Composable (Modifier, Shape) -> Unit = { space, shape ->
        HelpCard(Icons.Default.Casino, MaterialShapes.Cookie7Sided.toShape(), R.string.pick_title, R.string.pick_body, shape, colors.tertiaryContainer, colors.tertiary, onPick, space)
    }
    val time: @Composable (Modifier, Shape) -> Unit = { space, shape ->
        HelpCard(Icons.Default.Timer, MaterialShapes.Cookie4Sided.toShape(), R.string.time_title, R.string.time_body, shape, colors.secondaryContainer, colors.secondary, onTime, space)
    }
    if (isCompactWidth) {
        Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            pick(Modifier, RoundedCornerShape(big, big, small, small))
            time(Modifier, RoundedCornerShape(small, small, big, big))
        }
    } else {
        Row(modifier, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            pick(Modifier.weight(1f), RoundedCornerShape(topStart = big, bottomStart = big, topEnd = small, bottomEnd = small))
            time(Modifier.weight(1f), RoundedCornerShape(topStart = small, bottomStart = small, topEnd = big, bottomEnd = big))
        }
    }
}

@Composable
private fun HelpCard(
    icon: ImageVector,
    badge: Shape,
    @StringRes title: Int,
    @StringRes body: Int,
    shape: Shape,
    container: Color,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier
) {
    val interaction = remember { MutableInteractionSource() }
    Surface(
        onClick = onClick,
        interactionSource = interaction,
        shape = shape,
        color = container,
        contentColor = contentColorFor(container),
        modifier = modifier.fillMaxWidth().squish(interaction, 0.97f)
    ) {
        Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
            Surface(shape = badge, color = accent, contentColor = contentColorFor(accent), modifier = Modifier.size(60.dp)) {
                Box(contentAlignment = Alignment.Center) { Icon(icon, contentDescription = null, modifier = Modifier.size(28.dp)) }
            }
            Column(Modifier.weight(1f).padding(start = 16.dp)) {
                Text(stringResource(title), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold)
                Text(stringResource(body), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

private enum class PickKind { ANYTHING, MOVIE, SERIES }

/** A card in the pile. [id] tells apart two cards with the same title, and says which way each one leans. */
private data class DeckCard(val id: Int, val item: AnimeDto)

/**
 * Deals posters off a pile, quickly and then slower, until one is left on top, then offers to play it.
 * [favourites] are titles that match the viewer's taste; they go into the pile three times.
 * [clearance] is kept free at the foot of the screen for whatever is playing there.
 */
@Composable
internal fun PickForMe(
    pool: List<AnimeDto>,
    favourites: List<AnimeDto>,
    clearance: Dp,
    onPlay: (AnimeDto) -> Unit,
    onOpen: (AnimeDto) -> Unit,
    onClose: () -> Unit
) {
    val peek = rememberBackPeek(onBack = onClose)
    val haptics = LocalHapticFeedback.current
    val context = LocalContext.current
    val still = ExpressiveMotion.reducedMotion()
    var kind by rememberSaveable { mutableStateOf(PickKind.ANYTHING) }
    var round by rememberSaveable { mutableIntStateOf(0) }
    // Kept by key: a rotation must not swap the title that was just picked.
    var pickedKey by rememberSaveable { mutableStateOf<String?>(null) }
    val seen = remember { mutableSetOf<String>() }
    val deck = remember(pool, favourites, kind) {
        (pool + favourites + favourites).filter {
            it.posterPath != null && it.isOut() && when (kind) {
                PickKind.ANYTHING -> true
                PickKind.MOVIE -> it.isMovie
                PickKind.SERIES -> !it.isMovie
            }
        }
    }
    var pile by remember { mutableStateOf<List<DeckCard>>(emptyList()) }
    var picked by remember { mutableStateOf<AnimeDto?>(null) }
    // The page keeps the last pick's colours while the next one is being dealt.
    var mood by remember { mutableStateOf<String?>(null) }
    val deal = remember { Animatable(0f) }
    val pop = remember { Animatable(1f) }

    LaunchedEffect(round, kind) {
        if (deck.isEmpty()) return@LaunchedEffect
        val before = deck.firstOrNull { it.titleKey == pickedKey }
        picked = null
        deal.snapTo(0f)
        val fresh = deck.filter { it.titleKey !in seen }.ifEmpty { seen.clear(); deck }
        val choice = before ?: fresh.random()
        val others = deck.distinctBy { it.titleKey }.filter { it.titleKey != choice.titleKey }.shuffled().take(FACES)
        var id = pile.lastOrNull()?.id ?: 0
        fun under(count: Int) = List(count) { others.getOrNull(it) }.filterNotNull()
        if (still || before != null) {
            pile = (listOf(choice) + under(2)).map { DeckCard(++id, it) }
        } else {
            // Only posters that have arrived are dealt, so a card never comes up blank.
            val loader = SingletonImageLoader.get(context)
            val ready = coroutineScope {
                (others + choice).map { item ->
                    async {
                        val request = ImageRequest.Builder(context).data(TmdbImages.url("w500", item.posterPath)).build()
                        item.takeIf { withTimeoutOrNull(LOAD_LIMIT_MS) { loader.execute(request) } is SuccessResult }
                    }
                }.awaitAll().filterNotNull().filter { it.titleKey != choice.titleKey }
            }
            val run = if (ready.size < 2) emptyList() else List(DEALS) { ready[it % ready.size] }
            val order = run + choice + (if (ready.size < 2) under(2) else List(2) { ready[(DEALS + it) % ready.size] })
            val cards = order.map { DeckCard(++id, it) }
            pile = cards.take(PILE)
            // Quick at first, then slower and slower, like a wheel running out.
            repeat(run.size) { step ->
                haptics.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
                deal.animateTo(1f, tween(110 + step * step * 5, easing = FastOutSlowInEasing))
                pile = cards.drop(step + 1).take(PILE)
                deal.snapTo(0f)
            }
        }
        picked = choice
        pickedKey = choice.titleKey
        mood = choice.posterPath
        seen += choice.titleKey
        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
        if (!still && before == null) {
            pop.snapTo(0.9f)
            pop.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = 380f))
        }
    }

    fun again() {
        pickedKey = null
        round++
    }

    ArtworkTheme(mood) {
        val top = MaterialTheme.colorScheme.primaryContainer
        val foot = MaterialTheme.colorScheme.background
        val paint: DrawScope.() -> Unit = {
            drawRect(foot)
            drawRect(Brush.verticalGradient(0f to lerp(foot, top, 0.7f), 0.75f to foot))
        }
        ShareTint(paint)
        BoxWithConstraints(
            Modifier
                .fillMaxSize()
                .then(peek)
                .drawBehind(paint)
                // The page underneath must not feel these touches.
                .pointerInput(Unit) { detectTapGestures { } }
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(bottom = clearance)
        ) {
            val wide = maxWidth >= 600.dp
            Column(Modifier.fillMaxSize()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 8.dp, bottom = 8.dp)
                ) {
                    Text(
                        stringResource(R.string.pick_title),
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Black,
                        modifier = Modifier.weight(1f).semantics { heading() }
                    )
                    CloseButton(onClose)
                }
                val choose: @Composable (Modifier) -> Unit = { modifier ->
                    KindChoice(kind, onSelect = { if (it != kind) { pickedKey = null; kind = it } }, modifier = modifier)
                }
                if (deck.isEmpty()) {
                    choose(Modifier.padding(horizontal = 16.dp).widthIn(max = 480.dp))
                    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Text(stringResource(R.string.pick_empty), style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center, modifier = Modifier.padding(32.dp))
                    }
                } else if (wide) {
                    Row(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                        Deck(pile, picked != null, { deal.value }, { pop.value }, Modifier.weight(1f).fillMaxHeight().padding(24.dp))
                        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(start = 12.dp, end = 12.dp, bottom = 24.dp).widthIn(max = 460.dp)) {
                            choose(Modifier.padding(bottom = 28.dp))
                            PickWords(picked, centered = false)
                            PickButtons(picked, onPlay, onOpen, ::again, Modifier.padding(top = 24.dp))
                        }
                    }
                } else {
                    choose(Modifier.padding(horizontal = 16.dp))
                    Deck(pile, picked != null, { deal.value }, { pop.value }, Modifier.weight(1f).fillMaxWidth().padding(horizontal = 40.dp, vertical = 28.dp))
                    PickWords(picked, centered = true, modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp))
                    PickButtons(picked, onPlay, onOpen, ::again, Modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 16.dp))
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun CloseButton(onClose: () -> Unit) {
    FilledTonalIconButton(onClick = onClose, shapes = IconButtonDefaults.shapes(), modifier = Modifier.size(48.dp)) {
        Icon(Icons.Default.Close, contentDescription = stringResource(R.string.cd_close))
    }
}

@Composable
private fun KindChoice(kind: PickKind, onSelect: (PickKind) -> Unit, modifier: Modifier) {
    ConnectedChoiceGroup(
        options = PickKind.entries,
        selected = kind,
        label = {
            stringResource(
                when (it) {
                    PickKind.ANYTHING -> R.string.pick_anything
                    PickKind.MOVIE -> R.string.pick_movie
                    PickKind.SERIES -> R.string.pick_series
                }
            )
        },
        onSelect = onSelect,
        modifier = modifier
    )
}

/**
 * The pile, as large as its space allows. [dealt] runs from 0 to 1 as the top card is thrown aside and
 * the ones below move up.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Deck(pile: List<DeckCard>, settled: Boolean, dealt: () -> Float, pop: () -> Float, modifier: Modifier) {
    val fan by animateFloatAsState(if (settled) 1f else 0f, ExpressiveMotion.spatialSpec(), label = "Fan")
    val tilt = rememberTilt()
    val shape = RoundedCornerShape(32.dp)
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val width = minOf(maxWidth * 0.82f, maxHeight * 0.68f, 360.dp)
        val card = Modifier.size(width, width / 0.68f)
        if (pile.isEmpty()) {
            Box(card.clip(shape).background(MaterialTheme.colorScheme.surfaceContainerHigh), contentAlignment = Alignment.Center) {
                LoadingIndicator(Modifier.size(64.dp))
            }
        }
        pile.asReversed().forEach { entry ->
            key(entry.id) {
                val place = pile.indexOf(entry)
                val side = if (entry.id % 2 == 0) 1f else -1f
                AsyncImage(
                    model = TmdbImages.url("w500", entry.item.posterPath),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = card
                        .graphicsLayer {
                            val out = dealt()
                            if (place == 0) {
                                translationX = side * out * size.width * 1.3f
                                rotationZ = side * out * 16f
                                alpha = 1f - out * out * out
                                scaleX = pop()
                                scaleY = pop()
                            } else {
                                // One card further up the pile as the top one leaves.
                                val depth = place - out
                                val scale = 1f - 0.05f * depth
                                scaleX = scale
                                scaleY = scale
                                rotationZ = side * depth.coerceAtMost(1f) * (4f + 4f * fan)
                                alpha = (PILE - depth).coerceIn(0f, 1f)
                            }
                        }
                        .then(if (place == 0 && settled) Modifier.glossy(tilt, shape) else Modifier)
                        .clip(shape)
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                )
            }
        }
    }
}

/** The name and what it is about. The room for both is kept while the cards are dealt, so nothing jumps. */
@Composable
private fun PickWords(picked: AnimeDto?, centered: Boolean, modifier: Modifier = Modifier) {
    val align = if (centered) TextAlign.Center else TextAlign.Start
    AnimatedContent(
        targetState = picked,
        transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(90)) },
        contentKey = { it?.titleKey },
        label = "Pick",
        modifier = modifier
    ) { item ->
        Column {
            Text(
                text = item?.name ?: stringResource(R.string.pick_shuffling),
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Black,
                textAlign = align,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth().semantics { if (item != null) liveRegion = LiveRegionMode.Polite }
            )
            Text(
                text = item?.overview.orEmpty(),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = align,
                minLines = 3,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PickButtons(picked: AnimeDto?, onPlay: (AnimeDto) -> Unit, onOpen: (AnimeDto) -> Unit, onAgain: () -> Unit, modifier: Modifier) {
    val ready = picked != null
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(
            onClick = { picked?.let(onPlay) },
            enabled = ready,
            shapes = ButtonDefaults.shapesFor(64.dp),
            modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp)
        ) {
            Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(30.dp))
            Text(stringResource(R.string.pick_play), style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(start = 8.dp))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(
                onClick = onAgain,
                enabled = ready,
                shapes = ButtonDefaults.shapesFor(56.dp),
                contentPadding = PaddingValues(horizontal = 16.dp),
                modifier = Modifier.weight(1.4f).heightIn(min = 56.dp)
            ) {
                Icon(Icons.Default.Casino, contentDescription = null)
                Text(stringResource(R.string.pick_again), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 8.dp))
            }
            FilledTonalButton(
                onClick = { picked?.let(onOpen) },
                enabled = ready,
                shapes = ButtonDefaults.shapesFor(56.dp),
                contentPadding = PaddingValues(horizontal = 16.dp),
                modifier = Modifier.weight(1f).heightIn(min = 56.dp)
            ) {
                Icon(Icons.Outlined.Info, contentDescription = null)
                Text(stringResource(R.string.hero_about), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 8.dp))
            }
        }
    }
}

/** Cards in view at once. */
private const val PILE = 3

/** Cards thrown aside before the pick. */
private const val DEALS = 10

/** Different posters among them. */
private const val FACES = 7
private const val LOAD_LIMIT_MS = 2_500L
