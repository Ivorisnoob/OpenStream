package com.ivor.openstream.presentation.details

import android.os.SystemClock
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Done
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.NotificationsNone
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Theaters
import androidx.compose.material.icons.filled.ThumbDown
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconToggleButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ivor.openstream.R
import com.ivor.openstream.data.local.entity.TitleRatingEntity
import com.ivor.openstream.domain.model.WatchProgress
import com.ivor.openstream.presentation.components.ExpressiveMotion
import com.ivor.openstream.presentation.components.squish
import kotlin.math.cos
import kotlin.math.sin

/** The one thing most people came for, sized to match: it says what will play and how much is left. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun BigPlayButton(isMovie: Boolean, resume: WatchProgress?, onPlay: () -> Unit, modifier: Modifier = Modifier) {
    val haptics = LocalHapticFeedback.current
    val started = resume != null && resume.fraction > 0f
    val label = when {
        resume == null && isMovie -> stringResource(R.string.details_play)
        resume == null -> stringResource(R.string.action_start_watching)
        resume.isUpNext && !isMovie -> stringResource(R.string.play_next_up)
        else -> stringResource(R.string.hero_keep_watching)
    }
    val minutesLeft = resume?.let { ((it.durationMs - it.positionMs) / 60_000L).coerceAtLeast(1L) }
    val detail = when {
        resume == null -> null
        isMovie -> if (started) stringResource(R.string.details_minutes_left, minutesLeft ?: 1L) else null
        started && !resume.isUpNext -> stringResource(R.string.episode_in_words, resume.season, resume.episode) +
            "  ·  " + stringResource(R.string.details_minutes_left, minutesLeft ?: 1L)
        else -> stringResource(R.string.episode_in_words, resume.season, resume.episode)
    }
    Button(
        onClick = {
            haptics.performHapticFeedback(HapticFeedbackType.Confirm)
            onPlay()
        },
        shapes = ButtonDefaults.shapesFor(88.dp),
        contentPadding = PaddingValues(horizontal = 28.dp, vertical = 14.dp),
        modifier = modifier.fillMaxWidth().heightIn(min = 80.dp)
    ) {
        Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(40.dp))
        Column(Modifier.padding(start = 12.dp).weight(1f, fill = started)) {
            Text(label, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (detail != null) Text(detail, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (started) {
                LinearWavyProgressIndicator(
                    progress = { resume?.fraction ?: 0f },
                    color = LocalContentColor.current,
                    trackColor = LocalContentColor.current.copy(alpha = 0.28f),
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 2.dp)
                )
            }
        }
    }
}

internal data class DownloadAction(
    val label: String,
    val busy: Boolean,
    val done: Boolean,
    val onClick: () -> Unit,
    val onLongClick: () -> Unit
)

/** Save, download, watched and trailer: always these four, always with their names. */
@Composable
internal fun ActionRow(
    saved: Boolean,
    onSave: () -> Unit,
    download: DownloadAction,
    watched: Boolean,
    watchedBusy: Boolean,
    onToggleWatched: () -> Unit,
    onTrailer: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.Top) {
        ActionButton(
            icon = if (saved) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
            label = stringResource(if (saved) R.string.cd_saved else R.string.action_save),
            on = saved,
            onClick = onSave
        )
        ActionButton(
            icon = if (download.done) Icons.Default.DownloadDone else Icons.Default.Download,
            label = download.label,
            on = download.done,
            busy = download.busy,
            onClick = download.onClick,
            onLongClick = download.onLongClick.takeIf { !download.busy },
            longClickLabel = stringResource(R.string.dl_choose_source)
        )
        ActionButton(
            icon = if (watched) Icons.Default.DoneAll else Icons.Default.Done,
            label = stringResource(if (watched) R.string.details_watched else R.string.action_seen_it),
            on = watched,
            busy = watchedBusy,
            onClick = onToggleWatched
        )
        if (onTrailer != null) {
            ActionButton(icon = Icons.Default.Theaters, label = stringResource(R.string.details_trailer), on = false, onClick = onTrailer)
        }
    }
}

/** A round button with its name below. Turning it on squares its corners and sets off a small burst. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun RowScope.ActionButton(
    icon: ImageVector,
    label: String,
    on: Boolean,
    onClick: () -> Unit,
    busy: Boolean = false,
    enabled: Boolean = true,
    /** Says what a tap does where the name is a state, such as "Downloaded". */
    clickLabel: String? = null,
    onLongClick: (() -> Unit)? = null,
    longClickLabel: String? = null
) {
    val haptics = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val corner by animateDpAsState(if (on || pressed) 20.dp else 30.dp, ExpressiveMotion.spatialSpec(), label = "Action corner")
    val container by animateColorAsState(
        if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondaryContainer,
        ExpressiveMotion.effectsSpec(),
        label = "Action colour"
    )
    val content = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSecondaryContainer
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .weight(1f)
            .combinedClickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClickLabel = clickLabel,
                onLongClickLabel = longClickLabel,
                onLongClick = onLongClick?.let {
                    {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        it()
                    }
                },
                onClick = onClick
            )
            .semantics(mergeDescendants = true) { selected = on }
            .alpha(if (enabled) 1f else 0.4f)
            .padding(vertical = 4.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(corner.coerceAtLeast(0.dp)),
            color = container,
            contentColor = content,
            modifier = Modifier.burst(on, MaterialTheme.colorScheme.primary).squish(interaction, 0.9f).size(60.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                if (busy) LoadingIndicator(color = content, modifier = Modifier.size(36.dp)) else Icon(icon, contentDescription = null, modifier = Modifier.size(26.dp))
            }
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 8.dp, start = 2.dp, end = 2.dp)
        )
    }
}

/** Throws a ring of dots outwards when [on] becomes true, and only then: not when the page opens. */
@Composable
internal fun Modifier.burst(on: Boolean, color: Color): Modifier {
    if (ExpressiveMotion.reducedMotion()) return this
    val flight = remember { Animatable(1f) }
    val haptics = LocalHapticFeedback.current
    val opened = remember { SystemClock.uptimeMillis() }
    var was by remember { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(on) {
        val before = was
        was = on
        // What was saved earlier is read from disk just after the page appears; that is not a tap.
        val justOpened = SystemClock.uptimeMillis() - opened < 1_000L
        if (before == null || !on || justOpened) return@LaunchedEffect
        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
        flight.snapTo(0f)
        flight.animateTo(1f, spring(dampingRatio = 1f, stiffness = 90f))
    }
    return drawBehind {
        val t = flight.value
        if (t >= 0.995f) return@drawBehind
        repeat(BURST_DOTS) { index ->
            val angle = (index * 2 * Math.PI / BURST_DOTS).toFloat()
            val reach = size.minDimension * (0.45f + 0.5f * t) * if (index % 2 == 0) 1f else 0.86f
            drawCircle(
                color = color.copy(alpha = (1f - t) * 0.9f),
                radius = (if (index % 2 == 0) 4.dp else 2.5.dp).toPx() * (1f - 0.6f * t),
                center = center + Offset(cos(angle), sin(angle)) * reach
            )
        }
    }
}

private const val BURST_DOTS = 12

/** What comes next and when, with the bell right beside it. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ComingUpCard(title: String, detail: String, showBell: Boolean, bellOn: Boolean, onBell: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        shape = RoundedCornerShape(32.dp),
        color = MaterialTheme.colorScheme.tertiaryContainer,
        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
        modifier = modifier.fillMaxWidth()
    ) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Surface(shape = MaterialShapes.Cookie7Sided.toShape(), color = MaterialTheme.colorScheme.tertiary, contentColor = MaterialTheme.colorScheme.onTertiary, modifier = Modifier.size(52.dp)) {
                Box(contentAlignment = Alignment.Center) { Icon(Icons.Default.Event, contentDescription = null) }
            }
            Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold)
                Text(detail, style = MaterialTheme.typography.bodyMedium)
            }
            if (showBell) {
                FilledTonalIconToggleButton(
                    checked = bellOn,
                    onCheckedChange = { onBell() },
                    shapes = IconButtonDefaults.toggleableShapes(),
                    colors = IconButtonDefaults.filledTonalIconToggleButtonColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        checkedContainerColor = MaterialTheme.colorScheme.tertiary,
                        checkedContentColor = MaterialTheme.colorScheme.onTertiary
                    ),
                    modifier = Modifier.size(52.dp).burst(bellOn, MaterialTheme.colorScheme.tertiary)
                ) {
                    Icon(
                        if (bellOn) Icons.Default.NotificationsActive else Icons.Default.NotificationsNone,
                        contentDescription = stringResource(if (bellOn) R.string.remind_on else R.string.remind_me)
                    )
                }
            }
        }
    }
}

/** Thumbs up or down. Likes are what "You might love these" on Home is made from, so it says so. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun RatingCard(rating: Int?, onRate: (Int) -> Unit, modifier: Modifier = Modifier) {
    val liked = rating == TitleRatingEntity.LIKE
    val disliked = rating == TitleRatingEntity.DISLIKE
    Surface(shape = RoundedCornerShape(32.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = modifier.fillMaxWidth()) {
        Row(Modifier.padding(start = 22.dp, end = 14.dp, top = 14.dp, bottom = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                Text(stringResource(R.string.rate_question), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold)
                Text(
                    stringResource(if (liked) R.string.rate_liked else if (disliked) R.string.rate_disliked else R.string.rate_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilledTonalIconToggleButton(
                    checked = disliked,
                    onCheckedChange = { onRate(TitleRatingEntity.DISLIKE) },
                    shapes = IconButtonDefaults.toggleableShapes(),
                    modifier = Modifier.size(52.dp)
                ) { Icon(Icons.Default.ThumbDown, contentDescription = stringResource(R.string.cd_dislike)) }
                FilledTonalIconToggleButton(
                    checked = liked,
                    onCheckedChange = { onRate(TitleRatingEntity.LIKE) },
                    shapes = IconButtonDefaults.toggleableShapes(),
                    modifier = Modifier.size(52.dp).burst(liked, MaterialTheme.colorScheme.primary)
                ) { Icon(Icons.Default.ThumbUp, contentDescription = stringResource(R.string.cd_like)) }
            }
        }
    }
}
