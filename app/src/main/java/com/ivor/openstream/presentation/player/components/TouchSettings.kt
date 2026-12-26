@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.ivor.openstream.presentation.player.components

import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.ClosedCaptionDisabled
import androidx.compose.material.icons.filled.CropFree
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SlowMotionVideo
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.VideoLibrary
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ivor.openstream.R
import com.ivor.openstream.data.playback.VolumeBooster
import com.ivor.openstream.data.remote.model.EpisodeDto
import com.ivor.openstream.data.settings.CaptionEdge
import com.ivor.openstream.data.settings.CaptionFont
import com.ivor.openstream.data.settings.CaptionPlacement
import com.ivor.openstream.data.settings.CaptionStyleSettings
import com.ivor.openstream.data.settings.CaptionTextColor
import com.ivor.openstream.data.settings.VideoShaderPreset
import com.ivor.openstream.presentation.components.ExpressiveMotion
import com.ivor.openstream.presentation.components.squish
import com.ivor.openstream.presentation.player.ServersState
import com.ivor.openstream.presentation.player.session.SleepTimer
import io.github.ivorisnoob.smoothmotion.media3.describe
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

/**
 * Playback settings on a phone or tablet. The first page is a board of tiles that says how
 * everything stands, with whatever was changed from normal lit up; each opens a page made for that
 * one thing. A TV has its own list, in `PlayerSettingsSheet.kt`.
 */
@Composable
internal fun TouchSettings(
    initialPage: PlayerSettingsPage,
    model: PlayerSettingsModel,
    actions: PlayerSettingsActions,
    onClose: (() -> Unit)?,
    onDismiss: () -> Unit,
    listModifier: Modifier
) {
    var page by remember(initialPage) { mutableStateOf(initialPage) }
    val sourceFilter = rememberSourceFilter()
    // Picking a source switches the stream, so the panel gets out of the way.
    val sourceActions = remember(actions, onDismiss) {
        SourcesPageActions(
            onSelect = { server ->
                actions.sources.onSelect(server)
                onDismiss()
            },
            onRetry = actions.sources.onRetry,
            onDownload = actions.sources.onDownload
        )
    }
    val goHome = { page = PlayerSettingsPage.MAIN }
    // How subtitles look is reached from the subtitles.
    val goBack = { page = if (page == PlayerSettingsPage.CAPTIONS) PlayerSettingsPage.SUBTITLES else PlayerSettingsPage.MAIN }
    BackHandler(enabled = page != PlayerSettingsPage.MAIN, onBack = goBack)

    TouchPanelHeader(
        title = stringResource(page.titleRes),
        subtitle = if (page == PlayerSettingsPage.SOURCES) sourcesStatus(model.serversState) else null,
        onBack = goBack.takeIf { page != PlayerSettingsPage.MAIN },
        onClose = onClose
    ) { if (page == PlayerSettingsPage.SOURCES) SourcesRefreshAction(model.serversState, actions.sources.onRetry) }

    val fade = ExpressiveMotion.finiteEffectsSpec()
    AnimatedContent(
        targetState = page,
        transitionSpec = { (fadeIn(fade) + scaleIn(fade, initialScale = 0.94f)) togetherWith fadeOut(fade) using SizeTransform(clip = false) },
        label = "Settings page",
        modifier = listModifier
    ) { current ->
        when (current) {
            PlayerSettingsPage.MAIN -> BoardPage(model, actions, onOpen = { page = it })
            PlayerSettingsPage.SOURCES -> TouchSourcesPage(model.serversState, sourceFilter, sourceActions)
            PlayerSettingsPage.AUDIO -> LanguagePage(model, actions, sourceActions, onDone = goHome)
            PlayerSettingsPage.VOLUME_BOOST -> VolumePage(model, actions)
            PlayerSettingsPage.QUALITY -> QualityPage(model, actions, onDone = goHome, onOpenSources = { page = PlayerSettingsPage.SOURCES })
            PlayerSettingsPage.SPEED -> SpeedPage(model, actions)
            PlayerSettingsPage.SHADERS -> LazyColumn(contentPadding = PagePadding) { shadersPage(model, actions) }
            PlayerSettingsPage.SUBTITLES -> SubtitlesPage(model, actions, onOpenLook = { page = PlayerSettingsPage.CAPTIONS })
            PlayerSettingsPage.CAPTIONS -> SubtitleLookPage(model.captionSettings, actions.onCaptionSettingsChange)
            PlayerSettingsPage.SLEEP -> SleepPage(model, actions)
            PlayerSettingsPage.EPISODES -> EpisodesPage(model) { episode ->
                actions.onEpisodeSelected(episode)
                onDismiss()
            }
        }
    }
}

internal val PagePadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp)

@Composable
internal fun TouchPanelHeader(
    title: String,
    subtitle: String?,
    onBack: (() -> Unit)?,
    onClose: (() -> Unit)?,
    actions: @Composable RowScope.() -> Unit = {}
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 12.dp, bottom = 12.dp)
    ) {
        if (onBack != null) FilledTonalIconButton(onClick = onBack, shapes = IconButtonDefaults.shapes(), modifier = Modifier.padding(end = 8.dp).size(48.dp)) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.cd_back))
        }
        Column(Modifier.weight(1f).padding(start = if (onBack == null) 8.dp else 0.dp)) {
            Text(
                title,
                style = if (onBack == null) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Black,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.semantics { heading() }
            )
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        actions()
        if (onClose != null) FilledTonalIconButton(onClick = onClose, shapes = IconButtonDefaults.shapes(), modifier = Modifier.size(48.dp)) {
            Icon(Icons.Default.Close, contentDescription = stringResource(R.string.action_close))
        }
    }
}

@Composable
private fun ScrollingPage(spacing: Int = 8, content: @Composable ColumnScope.() -> Unit) {
    Column(
        verticalArrangement = Arrangement.spacedBy(spacing.dp),
        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(PagePadding),
        content = content
    )
}

// region The board

private class Tile(
    val icon: ImageVector,
    val label: String,
    val value: String,
    /** Changed from normal, or on. */
    val lit: Boolean = false,
    /** Takes a row of its own. */
    val wide: Boolean = false,
    /** Flips right here; null opens something. */
    val switch: Boolean? = null,
    val enabled: Boolean = true,
    val busy: Boolean = false,
    val onClick: () -> Unit
)

@Composable
private fun BoardPage(model: PlayerSettingsModel, actions: PlayerSettingsActions, onOpen: (PlayerSettingsPage) -> Unit) {
    val tiles = boardTiles(model, actions, onOpen)
    // Two to a row; one left without a neighbour takes the whole row.
    val rows = buildList {
        var waiting: Tile? = null
        tiles.forEach { tile ->
            val left = waiting
            when {
                tile.wide -> {
                    left?.let { add(listOf(it)) }
                    waiting = null
                    add(listOf(tile))
                }
                left != null -> {
                    add(listOf(left, tile))
                    waiting = null
                }
                else -> waiting = tile
            }
        }
        waiting?.let { add(listOf(it)) }
    }
    ScrollingPage {
        rows.forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { tile -> BoardTile(tile, flat = row.size == 1, Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun boardTiles(model: PlayerSettingsModel, actions: PlayerSettingsActions, onOpen: (PlayerSettingsPage) -> Unit): List<Tile> = buildList {
    val off = stringResource(R.string.misc_off)
    val on = stringResource(R.string.misc_on)
    val subtitle = model.selectedSubtitle?.takeUnless { it.isDisabled }
    add(
        Tile(
            if (subtitle != null) Icons.Default.ClosedCaption else Icons.Default.ClosedCaptionDisabled,
            stringResource(R.string.sheet_subtitles),
            subtitle?.label ?: if (model.subtitleOptions.isEmpty()) stringResource(R.string.misc_none_available) else off,
            lit = subtitle != null,
            busy = subtitle != null && model.subtitleLoadingState == SubtitleLoadingState.LOADING
        ) { onOpen(PlayerSettingsPage.SUBTITLES) }
    )
    val audio = model.audioOptions.firstOrNull { it.isSelected }
    val language = stringResource(R.string.sheet_audio)
    add(
        Tile(
            Icons.Default.RecordVoiceOver,
            audio?.kind(model.originalLanguage)?.let { "$language · ${stringResource(it.labelRes)}" } ?: language,
            audio?.label ?: stringResource(R.string.sheet_default),
            enabled = model.audioOptions.size > 1 || model.serversState.otherLanguageServers().isNotEmpty()
        ) { onOpen(PlayerSettingsPage.AUDIO) }
    )
    val quality = stringResource(R.string.sheet_quality)
    val picked = model.selectedQuality?.takeUnless { it.isAuto }
    add(
        Tile(
            Icons.Default.HighQuality,
            if (picked == null && model.activeVideoHeight > 0) stringResource(R.string.quality_active_now, quality, model.activeVideoHeight) else quality,
            picked?.label ?: stringResource(R.string.sheet_auto),
            lit = picked != null
        ) { onOpen(PlayerSettingsPage.QUALITY) }
    )
    add(
        Tile(
            Icons.Default.Speed,
            stringResource(R.string.sheet_speed),
            if (model.currentSpeed == 1f) stringResource(R.string.speed_normal) else "${formatSpeed(model.currentSpeed)}×",
            lit = model.currentSpeed != 1f
        ) { onOpen(PlayerSettingsPage.SPEED) }
    )
    val looking = model.serversState is ServersState.Resolving
    add(
        Tile(
            Icons.Default.Dns,
            stringResource(R.string.sheet_source),
            model.sourceLabel ?: stringResource(if (looking) R.string.sheet_searching else R.string.sheet_offline_source),
            wide = true,
            enabled = model.canChangeSource,
            busy = looking
        ) { onOpen(PlayerSettingsPage.SOURCES) }
    )
    if (model.episodes.isNotEmpty()) add(
        Tile(
            Icons.Default.VideoLibrary,
            stringResource(R.string.details_episodes),
            stringResource(R.string.misc_episode_number, model.currentEpisode),
            wide = true
        ) { onOpen(PlayerSettingsPage.EPISODES) }
    )
    add(
        Tile(
            Icons.AutoMirrored.Filled.VolumeUp,
            stringResource(R.string.sheet_volume_boost),
            if (model.volumeBoostPercent == 100) off else "${model.volumeBoostPercent}%",
            lit = model.volumeBoostPercent != 100
        ) { onOpen(PlayerSettingsPage.VOLUME_BOOST) }
    )
    val timer = model.sleepTimer
    add(
        Tile(
            Icons.Default.Bedtime,
            stringResource(R.string.sheet_sleep_timer),
            when (timer) {
                null -> off
                is SleepTimer.EndOfEpisode -> stringResource(if (model.episodes.isEmpty()) R.string.set_sleep_end else R.string.player_end_of_episode)
                is SleepTimer.After -> timer.remainingLabel()
            },
            lit = timer != null
        ) { onOpen(PlayerSettingsPage.SLEEP) }
    )
    val looks = model.videoShaders
    val look = looks.activePreset.takeIf { looks.masterEnabled && it != VideoShaderPreset.NONE }
    val adjusted = looks.masterEnabled && !looks.isPictureNeutral
    add(
        Tile(
            Icons.Default.Palette,
            stringResource(R.string.vpc_shaders),
            look?.let { stringResource(it.titleRes) } ?: if (adjusted) stringResource(R.string.vpc_shaders_adjusted) else off,
            lit = look != null || adjusted
        ) { onOpen(PlayerSettingsPage.SHADERS) }
    )
    // Only where the GPU can run it: elsewhere the switch would read "on" and do nothing.
    model.smoothMotion?.takeIf { it.isSupported }?.let { smooth ->
        add(
            Tile(
                Icons.Default.SlowMotionVideo,
                stringResource(R.string.st_smooth_motion),
                if (smooth.enabled) smooth.status.value.describe() else off,
                lit = smooth.enabled,
                switch = smooth.enabled
            ) { actions.onSmoothMotionToggle?.invoke(!smooth.enabled) }
        )
    }
    if (model.zoomToFillAvailable) add(
        Tile(
            Icons.Default.CropFree,
            stringResource(R.string.vp_zoom_to_fill),
            if (model.zoomToFill) on else off,
            lit = model.zoomToFill,
            switch = model.zoomToFill
        ) { actions.onZoomToFillChange(!model.zoomToFill) }
    )
    actions.onOpenExternalPlayer?.let { open ->
        add(Tile(Icons.AutoMirrored.Filled.OpenInNew, stringResource(R.string.sheet_external_player), stringResource(R.string.action_open_external_player), wide = true, onClick = open))
    }
}

/** @param flat alone in its row: laid out sideways, to stay short. */
@Composable
private fun BoardTile(tile: Tile, flat: Boolean, modifier: Modifier) {
    val haptics = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val colors = MaterialTheme.colorScheme
    val corner by animateDpAsState(if (tile.lit) 36.dp else 24.dp, ExpressiveMotion.spatialSpec(), label = "Tile corner")
    val shape = RoundedCornerShape(corner.coerceAtLeast(0.dp))
    val color = if (tile.lit) colors.primaryContainer else colors.surfaceContainerHighest
    val content = (if (tile.lit) colors.onPrimaryContainer else colors.onSurface).copy(alpha = if (tile.enabled) 1f else 0.45f)
    val place = modifier.squish(interaction, 0.97f)

    val icon: @Composable () -> Unit = {
        if (tile.busy) LoadingIndicator(color = content, modifier = Modifier.size(28.dp))
        else Icon(tile.icon, contentDescription = null, modifier = Modifier.size(28.dp))
    }
    val words: @Composable (Modifier) -> Unit = { words ->
        Column(words) {
            Text(tile.value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(tile.label, style = MaterialTheme.typography.bodyMedium, color = content.copy(alpha = content.alpha * 0.78f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
    val inside: @Composable () -> Unit = {
        if (flat) Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp)) {
            icon()
            words(Modifier.weight(1f).padding(start = 16.dp))
            tile.switch?.let { Switch(checked = it, onCheckedChange = null, modifier = Modifier.padding(start = 12.dp)) }
        } else Column(Modifier.padding(horizontal = 18.dp, vertical = 16.dp)) {
            Row(Modifier.fillMaxWidth().heightIn(min = 32.dp), verticalAlignment = Alignment.CenterVertically) {
                icon()
                Spacer(Modifier.weight(1f))
                tile.switch?.let { Switch(checked = it, onCheckedChange = null) }
            }
            words(Modifier.padding(top = 14.dp))
        }
    }
    if (tile.switch != null) Surface(
        checked = tile.switch,
        onCheckedChange = {
            haptics.performHapticFeedback(if (it) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff)
            tile.onClick()
        },
        modifier = place, enabled = tile.enabled, shape = shape, color = color, contentColor = content, interactionSource = interaction, content = inside
    ) else Surface(
        onClick = tile.onClick,
        modifier = place, enabled = tile.enabled, shape = shape, color = color, contentColor = content, interactionSource = interaction, content = inside
    )
}

// endregion

// region Shared pieces

/** One answer out of several. The chosen one is filled and fully rounded, so it stands out of its group. */
@Composable
internal fun ChoiceCard(
    title: String,
    selected: Boolean,
    first: Boolean,
    last: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    detail: String? = null,
    /** For those who want to know; small. */
    finePrint: String? = null,
    tag: String? = null,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null
) {
    val colors = MaterialTheme.colorScheme
    val big by animateDpAsState(if (selected) 30.dp else 24.dp, ExpressiveMotion.spatialSpec(), label = "Outer corner")
    val small by animateDpAsState(if (selected) 30.dp else 6.dp, ExpressiveMotion.spatialSpec(), label = "Inner corner")
    val top = (if (first) big else small).coerceAtLeast(0.dp)
    val bottom = (if (last) big else small).coerceAtLeast(0.dp)
    val isSelected = selected
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(top, top, bottom, bottom),
        color = if (selected) colors.primaryContainer else colors.surfaceContainerHighest,
        contentColor = if (selected) colors.onPrimaryContainer else colors.onSurface,
        modifier = modifier.fillMaxWidth().semantics { this.selected = isSelected }
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.heightIn(min = 64.dp).padding(horizontal = if (leading == null) 20.dp else 12.dp, vertical = 10.dp)
        ) {
            leading?.invoke()
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = if (selected) FontWeight.Black else FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (tag != null) Text(
                        tag,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = colors.onTertiaryContainer,
                        maxLines = 1,
                        modifier = Modifier.background(colors.tertiaryContainer, CircleShape).padding(horizontal = 10.dp, vertical = 3.dp)
                    )
                }
                if (!detail.isNullOrBlank()) Text(detail, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (!finePrint.isNullOrBlank()) Text(finePrint, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (trailing != null) trailing()
            else if (selected) Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(26.dp))
        }
    }
}

@Composable
internal fun PageHeading(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier.padding(start = 8.dp, top = 12.dp, bottom = 6.dp).semantics { heading() }
    )
}

/** Something to say on a page that has little to show, and maybe a way on. */
@Composable
internal fun PageNote(title: String, body: String, modifier: Modifier = Modifier, action: String? = null, onAction: () -> Unit = {}) {
    Surface(
        color = MaterialTheme.colorScheme.tertiaryContainer,
        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
        shape = RoundedCornerShape(28.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(20.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Black)
            Text(body, style = MaterialTheme.typography.bodyMedium)
            if (action != null) FilledTonalButton(onClick = onAction, shapes = ButtonDefaults.shapes(), modifier = Modifier.padding(top = 12.dp).heightIn(min = 48.dp)) { Text(action) }
        }
    }
}

/** A value with a few stops, said in big letters, moved by a slider or one stop at a time. */
@Composable
private fun <T> Dial(
    stops: List<T>,
    current: Int,
    normal: Int,
    label: @Composable (T) -> String,
    caption: String,
    onPick: (T) -> Unit
) {
    val haptics = LocalHapticFeedback.current
    val fade = ExpressiveMotion.finiteEffectsSpec()
    fun go(index: Int) {
        val target = index.coerceIn(stops.indices)
        if (target == current) return
        haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
        onPick(stops[target])
    }
    val spoken = label(stops[current])
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
        AnimatedContent(current, transitionSpec = { (fadeIn(fade) + scaleIn(fade, initialScale = 0.8f)) togetherWith fadeOut(fade) }, label = "Value") { shown ->
            Text(
                label(stops[shown]),
                style = MaterialTheme.typography.displayLarge,
                fontWeight = FontWeight.Black,
                color = MaterialTheme.colorScheme.primary,
                textAlign = TextAlign.Center,
                maxLines = 1
            )
        }
        Text(
            caption,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 16.dp)
        )
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(top = 20.dp)) {
            FilledTonalIconButton(onClick = { go(current - 1) }, enabled = current > 0, shapes = IconButtonDefaults.shapes(), modifier = Modifier.size(56.dp)) {
                Icon(Icons.Default.Remove, contentDescription = stringResource(R.string.set_less))
            }
            Slider(
                value = current.toFloat(),
                onValueChange = { go(it.roundToInt()) },
                valueRange = 0f..stops.lastIndex.toFloat(),
                steps = (stops.size - 2).coerceAtLeast(0),
                modifier = Modifier.weight(1f).padding(horizontal = 12.dp).semantics { stateDescription = spoken }
            )
            FilledTonalIconButton(onClick = { go(current + 1) }, enabled = current < stops.lastIndex, shapes = IconButtonDefaults.shapes(), modifier = Modifier.size(56.dp)) {
                Icon(Icons.Default.Add, contentDescription = stringResource(R.string.set_more))
            }
        }
        FilledTonalButton(onClick = { go(normal) }, enabled = current != normal, shapes = ButtonDefaults.shapes(), modifier = Modifier.padding(top = 12.dp).heightIn(min = 48.dp)) {
            Text(stringResource(R.string.set_back_to_normal))
        }
    }
}

// endregion

@Composable
private fun SpeedPage(model: PlayerSettingsModel, actions: PlayerSettingsActions) = ScrollingPage {
    val speed = model.currentSpeed
    Dial(
        stops = SPEED_OPTIONS,
        current = SPEED_OPTIONS.indices.minBy { abs(SPEED_OPTIONS[it] - speed) },
        normal = SPEED_OPTIONS.indexOf(1f),
        label = { "${formatSpeed(it)}×" },
        caption = if (speed == 1f) stringResource(R.string.set_speed_normal) else stringResource(R.string.set_speed_hour, (60f / speed).roundToInt()),
        onPick = actions.onSpeedSelected
    )
}

@Composable
private fun VolumePage(model: PlayerSettingsModel, actions: PlayerSettingsActions) = ScrollingPage {
    val stops = VolumeBooster.BOOST_PRESETS
    Dial(
        stops = stops,
        current = stops.indices.minBy { abs(stops[it] - model.volumeBoostPercent) },
        normal = stops.indexOf(100),
        label = { "$it%" },
        caption = stringResource(R.string.sheet_volume_boost_desc),
        onPick = actions.onVolumeBoostChange
    )
}

@Composable
private fun QualityPage(model: PlayerSettingsModel, actions: PlayerSettingsActions, onDone: () -> Unit, onOpenSources: () -> Unit) = ScrollingPage(spacing = 2) {
    val options = model.qualityOptions
    val real = options.count { !it.isAuto }
    if (real == 0) PageNote(stringResource(R.string.player_waiting_tracks), stringResource(R.string.player_quality_once_started), Modifier.padding(bottom = 8.dp))
    options.forEachIndexed { index, option ->
        ChoiceCard(
            title = option.label,
            selected = if (option.isAuto) model.selectedQuality?.isAuto != false else model.selectedQuality?.label == option.label,
            first = index == 0,
            last = index == options.lastIndex,
            detail = when {
                !option.isAuto -> listOfNotNull(qualityWord(option.height)?.let { stringResource(it) }, dataPerHour(option.bitrate)?.let { stringResource(R.string.set_data_hour, it) }).joinToString(" · ")
                model.activeVideoHeight > 0 -> stringResource(R.string.quality_active_now, stringResource(R.string.player_adapts_connection), model.activeVideoHeight)
                else -> stringResource(R.string.player_adapts_connection)
            },
            finePrint = if (option.isAuto) null else listOfNotNull(
                "${option.width} × ${option.height}".takeIf { option.width > 0 && option.height > 0 },
                option.codec?.let(::codecName)
            ).joinToString(" · "),
            onClick = {
                actions.onQualitySelected(option)
                onDone()
            }
        )
    }
    if (real == 1) PageNote(
        stringResource(R.string.player_fixed_quality),
        stringResource(R.string.player_pick_resolution),
        Modifier.padding(top = 12.dp),
        action = if (model.canChangeSource) stringResource(R.string.sheet_sources) else null,
        onAction = onOpenSources
    )
}

private fun qualityWord(height: Int): Int? = when {
    height <= 0 -> null
    height >= 2000 -> R.string.set_quality_4k
    height >= 1300 -> R.string.set_quality_qhd
    height >= 900 -> R.string.set_quality_fhd
    height >= 650 -> R.string.set_quality_hd
    height >= 400 -> R.string.set_quality_sd
    else -> R.string.set_quality_low
}

/** What an hour of a stream at [bitrate] bits a second uses, or null when that isn't known. */
internal fun dataPerHour(bitrate: Int): String? {
    if (bitrate <= 0) return null
    val megabytes = bitrate / 8.0 * 3_600 / 1_000_000
    return if (megabytes >= 950) String.format(Locale.US, "%.1f GB", megabytes / 1_000) else "${(megabytes / 10).roundToInt().coerceAtLeast(1) * 10} MB"
}

@Composable
private fun LanguagePage(model: PlayerSettingsModel, actions: PlayerSettingsActions, sources: SourcesPageActions, onDone: () -> Unit) = ScrollingPage(spacing = 2) {
    val haptics = LocalHapticFeedback.current
    val options = model.audioOptions
    // Dubs usually come from a separate route rather than as a track in the same stream.
    val others = model.serversState.otherLanguageServers()
    if (options.isNotEmpty() && others.isNotEmpty()) PageHeading(stringResource(R.string.set_audio_here))
    options.forEachIndexed { index, option ->
        ChoiceCard(
            title = option.label,
            selected = option.isSelected,
            first = index == 0,
            last = index == options.lastIndex,
            detail = option.detail,
            tag = option.kind(model.originalLanguage)?.let { stringResource(it.labelRes) },
            onClick = {
                actions.onAudioSelected(option)
                onDone()
            }
        )
    }
    if (others.isNotEmpty()) {
        PageHeading(stringResource(R.string.audio_from_other))
        others.forEachIndexed { index, server ->
            ChoiceCard(
                title = server.audioLanguage.orEmpty(),
                selected = false,
                first = index == 0,
                last = index == others.lastIndex,
                detail = stringResource(R.string.audio_from_server, server.name),
                tag = stringResource(if (server.audioLanguage.equals(model.originalLanguageName(), ignoreCase = true)) R.string.player_original else R.string.player_dub),
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                    sources.onSelect(server)
                }
            )
        }
    }
    Text(
        stringResource(R.string.player_remember_choice),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 8.dp, vertical = 12.dp)
    )
}

// region Subtitles

@Composable
private fun SubtitlesPage(model: PlayerSettingsModel, actions: PlayerSettingsActions, onOpenLook: () -> Unit) {
    val active = model.selectedSubtitle?.takeUnless { it.isDisabled }
    // The one in use comes first when the page opens, and nothing moves while it is open.
    val sorted = remember(model.subtitleOptions) {
        model.subtitleOptions.filter { !it.isDisabled }.sortedWith(
            compareByDescending<SubtitleOption> { it == active }
                .thenByDescending { it.label.contains("English", ignoreCase = true) }
                .thenBy { it.label }
        )
    }
    var query by remember { mutableStateOf("") }
    val shown = if (query.isBlank()) sorted else sorted.filter { it.label.contains(query, ignoreCase = true) }
    val entries: List<SubtitleOption?> = listOf<SubtitleOption?>(null).takeIf { query.isBlank() }.orEmpty() + shown
    LazyColumn(contentPadding = PagePadding, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        // Only files are timed by the app; tracks inside the video are drawn by the player.
        if (active?.url != null) item(key = "sync") { TimingCard(model.subtitleOffsetMs, actions.onSubtitleOffsetChange, Modifier.padding(bottom = 6.dp)) }
        item(key = "look") { LookCard(model.captionSettings, onOpenLook, Modifier.padding(bottom = 6.dp)) }
        if (sorted.isEmpty()) {
            item(key = "none") { PageNote(stringResource(R.string.set_no_subtitles), stringResource(R.string.set_no_subtitles_hint)) }
            return@LazyColumn
        }
        if (sorted.size > 8) item(key = "search") {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text(stringResource(R.string.dl_search_languages)) },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                singleLine = true,
                shape = CircleShape,
                modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp)
            )
        }
        itemsIndexed(entries) { index, option ->
            val selected = option == active
            ChoiceCard(
                title = option?.label ?: stringResource(R.string.misc_off),
                selected = selected,
                first = index == 0,
                last = index == entries.lastIndex,
                detail = option?.subLabel,
                onClick = { actions.onSubtitleSelected(option) },
                trailing = when (model.subtitleLoadingState.takeIf { selected && option != null }) {
                    SubtitleLoadingState.LOADING -> {
                        { LoadingIndicator(modifier = Modifier.size(28.dp)) }
                    }
                    SubtitleLoadingState.ERROR -> {
                        { Icon(Icons.Default.Error, contentDescription = stringResource(R.string.cd_could_not_load), tint = MaterialTheme.colorScheme.error) }
                    }
                    else -> null
                }
            )
        }
        if (shown.isEmpty() && query.isNotBlank()) item(key = "no-match") {
            Text(stringResource(R.string.dl_no_language_match, query), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(16.dp))
        }
    }
}

/** For subtitles that don't match the voices. */
@Composable
private fun TimingCard(offsetMs: Long, onChange: (Long) -> Unit, modifier: Modifier) {
    val haptics = LocalHapticFeedback.current
    fun move(to: Long) {
        haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
        onChange(to)
    }
    Surface(shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.surfaceContainerHighest, modifier = modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 4.dp)) {
                Text(stringResource(R.string.sheet_sync_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Text(
                    when {
                        offsetMs == 0L -> stringResource(R.string.player_in_time)
                        offsetMs > 0L -> stringResource(R.string.sync_later, formatOffset(offsetMs))
                        else -> stringResource(R.string.sync_earlier, formatOffset(-offsetMs))
                    },
                    style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                    fontWeight = FontWeight.Black,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 12.dp)) {
                FilledTonalButton(onClick = { move(offsetMs - SUBTITLE_OFFSET_STEP_MS) }, shapes = ButtonDefaults.shapes(), modifier = Modifier.weight(1f).heightIn(min = 52.dp)) {
                    Text(stringResource(R.string.set_sooner), maxLines = 1)
                }
                FilledTonalButton(onClick = { move(offsetMs + SUBTITLE_OFFSET_STEP_MS) }, shapes = ButtonDefaults.shapes(), modifier = Modifier.weight(1f).heightIn(min = 52.dp)) {
                    Text(stringResource(R.string.set_later), maxLines = 1)
                }
            }
            if (offsetMs != 0L) FilledTonalButton(onClick = { move(0L) }, shapes = ButtonDefaults.shapes(), modifier = Modifier.fillMaxWidth().padding(top = 4.dp).heightIn(min = 48.dp)) {
                Text(stringResource(R.string.action_reset))
            }
        }
    }
}

@Composable
private fun LookCard(style: CaptionStyleSettings, onClick: () -> Unit, modifier: Modifier) {
    Surface(onClick = onClick, shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.surfaceContainerHighest, modifier = modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(10.dp)) {
            Box(Modifier.size(96.dp, 60.dp).clip(RoundedCornerShape(20.dp)).background(scene()), contentAlignment = Alignment.Center) {
                CaptionText(text = "Aa", style = style, fontSize = 20.sp)
            }
            Text(stringResource(R.string.sheet_caption_style), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 16.dp))
        }
    }
}

/** Something with light and dark in it to judge a subtitle on. */
@Composable
private fun scene(): Brush = Brush.linearGradient(listOf(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.tertiaryContainer, MaterialTheme.colorScheme.scrim))

@Composable
private fun SubtitleLookPage(settings: CaptionStyleSettings, onChange: (CaptionStyleSettings) -> Unit) = Column {
    // Stays in sight while the choices scroll under it.
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp).fillMaxWidth().height(124.dp).clip(RoundedCornerShape(28.dp)).background(scene()).padding(12.dp)
    ) { CaptionText(text = stringResource(R.string.pf_where_going), style = settings, fontSize = settings.textSizeSp.sp) }
    ScrollingPage(spacing = 4) {
        LabeledSlider(
            label = stringResource(R.string.sheet_text_size),
            valueLabel = "${(settings.textSizeSp / CaptionStyleSettings.DEFAULT_TEXT_SIZE_SP * 100).roundToInt()}%",
            value = settings.textSizeSp,
            range = CaptionStyleSettings.MIN_TEXT_SIZE_SP..CaptionStyleSettings.MAX_TEXT_SIZE_SP,
            onChange = { onChange(settings.copy(textSizeSp = it)) }
        )
        PageHeading(stringResource(R.string.sheet_caption_color))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(horizontal = 8.dp).selectableGroup()) {
            CaptionTextColor.entries.forEach { option ->
                val chosen = option == settings.textColor
                val name = stringResource(option.labelRes)
                val ring = if (chosen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(56.dp)
                        .clip(CircleShape)
                        .selectable(chosen, role = Role.RadioButton) { onChange(settings.copy(textColor = option)) }
                        .border(if (chosen) 4.dp else 1.dp, ring, CircleShape)
                        .padding(8.dp)
                        .background(Color(option.argb), CircleShape)
                        .semantics { contentDescription = name }
                ) { if (chosen) Icon(Icons.Default.Check, contentDescription = null, tint = MaterialTheme.colorScheme.scrim) }
            }
        }
        Segments(stringResource(R.string.caption_font), CaptionFont.entries, settings.font, { stringResource(it.labelRes) }, family = {
            when (it) {
                CaptionFont.DEFAULT -> FontFamily.Default
                CaptionFont.SERIF -> FontFamily.Serif
                CaptionFont.MONOSPACE -> FontFamily.Monospace
            }
        }) { onChange(settings.copy(font = it)) }
        Segments(stringResource(R.string.caption_weight), listOf(false, true), settings.bold, { stringResource(if (it) R.string.caption_weight_bold else R.string.caption_weight_regular) }) {
            onChange(settings.copy(bold = it))
        }
        Segments(stringResource(R.string.caption_edge), CaptionEdge.entries, settings.edge, { stringResource(it.labelRes) }) { onChange(settings.copy(edge = it)) }
        Segments(stringResource(R.string.caption_placement), CaptionPlacement.entries, settings.placement, { stringResource(it.labelRes) }) { onChange(settings.copy(placement = it)) }
        Spacer(Modifier.height(8.dp))
        LabeledSlider(
            label = stringResource(R.string.sheet_background),
            valueLabel = "${(settings.backgroundOpacity * 100).roundToInt()}%",
            value = settings.backgroundOpacity,
            range = 0f..1f,
            onChange = { onChange(settings.copy(backgroundOpacity = it)) }
        )
        LabeledSlider(
            label = stringResource(R.string.sheet_caption_position),
            valueLabel = captionPositionLabel(settings.verticalOffset, settings.placement),
            value = settings.verticalOffset,
            range = CaptionStyleSettings.MIN_VERTICAL_OFFSET..CaptionStyleSettings.MAX_VERTICAL_OFFSET,
            steps = CaptionStyleSettings.VERTICAL_OFFSET_STEPS,
            onChange = { onChange(settings.copy(verticalOffset = it)) }
        )
        FilledTonalButton(
            onClick = { onChange(CaptionStyleSettings()) },
            enabled = settings != CaptionStyleSettings(),
            shapes = ButtonDefaults.shapes(),
            modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 8.dp).heightIn(min = 48.dp)
        ) { Text(stringResource(R.string.set_back_to_normal)) }
    }
}

/** A few short answers side by side, as one shape. */
@Composable
private fun <T> Segments(
    title: String,
    options: List<T>,
    chosen: T,
    label: @Composable (T) -> String,
    family: (T) -> FontFamily? = { null },
    onPick: (T) -> Unit
) {
    val haptics = LocalHapticFeedback.current
    val colors = MaterialTheme.colorScheme
    PageHeading(title)
    Row(horizontalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.fillMaxWidth().selectableGroup()) {
        options.forEachIndexed { index, option ->
            val picked = option == chosen
            val inner by animateDpAsState(if (picked) 26.dp else 6.dp, ExpressiveMotion.spatialSpec(), label = "Segment")
            val start = if (index == 0) 26.dp else inner.coerceAtLeast(0.dp)
            val end = if (index == options.lastIndex) 26.dp else inner.coerceAtLeast(0.dp)
            Surface(
                selected = picked,
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                    onPick(option)
                },
                shape = RoundedCornerShape(topStart = start, bottomStart = start, topEnd = end, bottomEnd = end),
                color = if (picked) colors.primary else colors.surfaceContainerHighest,
                contentColor = if (picked) colors.onPrimary else colors.onSurface,
                modifier = Modifier.weight(1f).heightIn(min = 52.dp)
            ) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp)) {
                    Text(label(option), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, fontFamily = family(option), textAlign = TextAlign.Center, maxLines = 2)
                }
            }
        }
    }
}

// endregion

@Composable
private fun SleepPage(model: PlayerSettingsModel, actions: PlayerSettingsActions) = ScrollingPage {
    val haptics = LocalHapticFeedback.current
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    val timer = model.sleepTimer
    val isMovie = model.episodes.isEmpty()
    fun set(next: SleepTimer?) {
        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
        actions.onSleepTimerChange(next)
    }
    // Keeps "12 minutes left" true while the page is open.
    val tick by produceState(0) {
        while (true) {
            delay(10_000)
            value++
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(84.dp).clip(MaterialShapes.Cookie9Sided.toShape()).background(if (timer != null) colors.primary else colors.surfaceContainerHighest)
        ) { Icon(Icons.Default.Bedtime, contentDescription = null, tint = if (timer != null) colors.onPrimary else colors.onSurfaceVariant, modifier = Modifier.size(38.dp)) }
        Column(Modifier.padding(start = 16.dp)) {
            Text(
                when (timer) {
                    null -> stringResource(R.string.set_sleep_title)
                    is SleepTimer.EndOfEpisode -> stringResource(if (isMovie) R.string.set_sleep_stops_end else R.string.set_sleep_stops_episode)
                    is SleepTimer.After -> stringResource(R.string.set_sleep_stops_at, DateFormat.getTimeFormat(context).format(Date(timer.endsAtMs)))
                },
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Black
            )
            Text(
                if (timer is SleepTimer.After) androidx.compose.runtime.key(tick) { timer.remainingLabel() } else stringResource(R.string.set_sleep_body),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant
            )
        }
    }
    SLEEP_TIMER_MINUTES.map<Int, Int?> { it }.plus(null).chunked(3).forEach { row ->
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            row.forEach { minutes ->
                val chosen = if (minutes == null) timer == SleepTimer.EndOfEpisode else (timer as? SleepTimer.After)?.minutes == minutes
                val corner by animateDpAsState(if (chosen) 38.dp else 24.dp, ExpressiveMotion.spatialSpec(), label = "Time corner")
                Surface(
                    selected = chosen,
                    onClick = { set(if (minutes == null) SleepTimer.EndOfEpisode else SleepTimer.After(minutes, System.currentTimeMillis() + minutes * 60_000L)) },
                    shape = RoundedCornerShape(corner.coerceAtLeast(0.dp)),
                    color = if (chosen) colors.primaryContainer else colors.surfaceContainerHighest,
                    contentColor = if (chosen) colors.onPrimaryContainer else colors.onSurface,
                    modifier = Modifier.weight(1f).heightIn(min = 84.dp)
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center, modifier = Modifier.padding(8.dp)) {
                        if (minutes != null) {
                            Text("$minutes", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Black)
                            Text(stringResource(R.string.set_minutes), style = MaterialTheme.typography.labelMedium)
                        } else Text(
                            stringResource(if (isMovie) R.string.set_sleep_end else R.string.player_end_of_episode),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }
    }
    if (timer != null) Button(onClick = { set(null) }, shapes = ButtonDefaults.shapes(), modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
        Text(stringResource(R.string.set_sleep_off), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun EpisodesPage(model: PlayerSettingsModel, onSelect: (EpisodeDto) -> Unit) {
    // Opens at the one that is on, with the one before it in sight.
    val state = rememberLazyListState((model.episodes.indexOfFirst { it.episodeNumber == model.currentEpisode } - 1).coerceAtLeast(0))
    LazyColumn(state = state, contentPadding = PagePadding, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        itemsIndexed(model.episodes, key = { _, episode -> episode.id }) { index, episode ->
            val isCurrent = episode.episodeNumber == model.currentEpisode
            val progress = model.episodeProgress[episode.seasonNumber to episode.episodeNumber]
            ChoiceCard(
                title = "${episode.episodeNumber}. ${episode.name}",
                selected = isCurrent,
                first = index == 0,
                last = index == model.episodes.lastIndex,
                detail = when {
                    isCurrent -> stringResource(R.string.er_now_playing)
                    progress?.completed == true -> stringResource(R.string.details_watched)
                    else -> episode.runtime?.takeIf { it > 0 }?.let { stringResource(R.string.misc_runtime_min, it) }
                },
                leading = { EpisodeThumb(episode, progress) },
                onClick = { if (!isCurrent) onSelect(episode) }
            )
        }
    }
}
