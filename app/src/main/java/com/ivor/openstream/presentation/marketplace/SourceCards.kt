@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.ivor.openstream.presentation.marketplace

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material.icons.filled.Update
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.times
import coil3.compose.AsyncImage
import com.ivor.openstream.R
import com.ivor.openstream.data.settings.SourceSearchMode
import com.ivor.openstream.domain.model.ExtensionManifest
import com.ivor.openstream.domain.model.ExtensionRepo
import com.ivor.openstream.domain.model.ExtensionStatus
import com.ivor.openstream.domain.model.MarketplaceExtension
import com.ivor.openstream.presentation.components.ConnectedChoiceGroup
import com.ivor.openstream.presentation.components.SeedTheme
import com.ivor.openstream.presentation.components.rememberRowCarry
import com.ivor.openstream.presentation.components.squish
import kotlin.math.roundToInt

// What the Sources pages are made of.

// region A source

/** It has stopped working for everybody, and its collection says so. */
internal val MarketplaceExtension.isGone: Boolean get() = manifest.status == ExtensionStatus.DOWN

/** Each source has a colour and a shape of its own, always the same, so it is known at a glance. */
internal fun sourceSeed(key: String): Color = Color.hsv(((key.hashCode() * 47L) and 0x7fffffff) % 360f, 0.7f, 0.9f)

private val FaceShapes = listOf(
    MaterialShapes.Cookie9Sided, MaterialShapes.Cookie4Sided, MaterialShapes.Clover8Leaf,
    MaterialShapes.Cookie7Sided, MaterialShapes.Sunny, MaterialShapes.Cookie12Sided
)

/** Its own picture where it has one, otherwise its first letter. */
@Composable
internal fun SourceFace(manifest: ExtensionManifest, size: Dp, modifier: Modifier = Modifier) = SeedTheme(sourceSeed(manifest.key)) {
    var pictured by remember(manifest.iconUrl) { mutableStateOf(false) }
    Surface(
        shape = FaceShapes[(manifest.key.hashCode() and 0x7fffffff) % FaceShapes.size].toShape(),
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        modifier = modifier.size(size)
    ) {
        Box(contentAlignment = Alignment.Center) {
            if (!pictured) Text(
                manifest.name.take(1).uppercase(),
                style = if (size >= 72.dp) MaterialTheme.typography.displaySmall else MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Black
            )
            if (manifest.iconUrl != null) AsyncImage(
                model = manifest.iconUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                onSuccess = { pictured = true },
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

/** Words a person would use for what a collection tags its sources with. */
internal enum class SourceKind(@StringRes val labelRes: Int, vararg val tags: String) {
    MOVIES(R.string.store_kind_movies, "movies", "movie", "films"),
    SHOWS(R.string.store_kind_shows, "series", "tv", "shows"),
    ANIME(R.string.store_kind_anime, "anime"),
    DRAMA(R.string.store_kind_drama, "asian-drama", "kdrama", "k-drama"),
    SUBTITLES(R.string.player_subtitles, "subtitles"),
    DUBBED(R.string.store_kind_dub, "dub", "dual-audio", "multi-audio"),
    SUBBED(R.string.store_kind_sub, "sub"),
    SHARP(R.string.store_kind_4k, "4k", "uhd");

    fun of(manifest: ExtensionManifest): Boolean = tags.any { it in manifest.tags }
}

/** "Movies, Shows · Portuguese": what it has, and its language when that is a particular one. */
@Composable
internal fun kindsLine(manifest: ExtensionManifest): String {
    val kinds = SourceKind.entries.filter { it <= SourceKind.SUBTITLES && it.of(manifest) }.map { stringResource(it.labelRes) }
    val language = manifest.language.takeUnless { it.equals("Multi", ignoreCase = true) } ?: stringResource(R.string.store_many_languages)
    return listOf(kinds.joinToString(", "), language).filter { it.isNotEmpty() }.joinToString(" · ")
}

/** One of yours: how it is doing, whether it is used, and a handle to carry it by. */
@Composable
internal fun SourceRow(
    extension: MarketplaceExtension,
    index: Int,
    count: Int,
    onOpen: () -> Unit,
    onEnabledChange: (Boolean) -> Unit,
    onMove: (Int) -> Unit
) {
    val manifest = extension.manifest
    val colors = MaterialTheme.colorScheme
    val carry = rememberRowCarry(extension.key, index, count, ListItemDefaults.SegmentedGap, onMove)
    val up = stringResource(R.string.cd_move_up, manifest.name)
    val down = stringResource(R.string.cd_move_down, manifest.name)
    val bad = extension.isGone || !manifest.isSupported
    Surface(
        shape = if (carry.held) RoundedCornerShape(24.dp) else ListItemDefaults.segmentedShapes(index = index, count = count).shape,
        color = if (carry.held) colors.primaryContainer else colors.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth().then(carry.row)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 76.dp)
                    .clickable(onClick = onOpen)
                    .semantics {
                        customActions = buildList {
                            if (index > 0) add(CustomAccessibilityAction(up) { onMove(-1); true })
                            if (index < count - 1) add(CustomAccessibilityAction(down) { onMove(1); true })
                        }
                    }
                    .padding(start = 14.dp, top = 10.dp, bottom = 10.dp)
            ) {
                SourceFace(manifest, 48.dp, Modifier.alpha(if (extension.isActive && !bad) 1f else 0.5f))
                Column(Modifier.weight(1f)) {
                    Text(manifest.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Black, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        sourceStanding(extension),
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (bad) colors.error else colors.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Switch(
                checked = extension.isEnabled,
                onCheckedChange = onEnabledChange,
                enabled = manifest.isSupported,
                modifier = Modifier.padding(start = 10.dp).semantics { contentDescription = manifest.name }
            )
            if (count > 1) Box(contentAlignment = Alignment.Center, modifier = Modifier.size(52.dp, 76.dp).then(carry.handle)) {
                Icon(Icons.Default.DragHandle, contentDescription = null, tint = colors.onSurfaceVariant)
            } else Box(Modifier.width(16.dp))
        }
    }
}

/** The one thing most worth knowing about a source that is in use. */
@Composable
private fun sourceStanding(extension: MarketplaceExtension): String {
    val rate = extension.usage.successRate
    return when {
        !extension.manifest.isSupported -> stringResource(R.string.st_needs_newer_app)
        extension.isGone -> stringResource(R.string.store_gone)
        !extension.isEnabled -> stringResource(R.string.store_off)
        rate != null -> stringResource(R.string.store_worked, (rate * 100).roundToInt())
        extension.manifest.isFallback -> stringResource(R.string.store_backup)
        else -> kindsLine(extension.manifest)
    }
}

/** One that could be added. */
@Composable
internal fun SourceCard(extension: MarketplaceExtension, onOpen: () -> Unit, onAdd: () -> Unit, modifier: Modifier = Modifier) {
    val manifest = extension.manifest
    val interaction = remember { MutableInteractionSource() }
    Surface(
        onClick = onOpen,
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        interactionSource = interaction,
        modifier = modifier.fillMaxWidth().squish(interaction, 0.98f)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                SourceFace(manifest, 56.dp, Modifier.alpha(if (extension.isGone) 0.5f else 1f))
                Column(Modifier.weight(1f)) {
                    Text(manifest.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(kindsLine(manifest), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                when {
                    extension.isInstalled -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Icon(Icons.Default.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                        Text(stringResource(R.string.store_added), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    }
                    manifest.isSupported && !extension.isGone -> Button(onClick = onAdd, shapes = ButtonDefaults.shapes(), modifier = Modifier.heightIn(min = 48.dp)) {
                        Text(stringResource(R.string.store_add), fontWeight = FontWeight.Bold)
                    }
                }
            }
            val trouble = when {
                !manifest.isSupported -> stringResource(R.string.st_needs_newer_app)
                manifest.status == ExtensionStatus.SLOW -> stringResource(R.string.store_slow)
                else -> null
            }
            if (manifest.description.isNotBlank()) Text(manifest.description, style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
            if (trouble != null) Text(trouble, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.tertiary)
        }
    }
}

// endregion

// region Your sources at a glance

/** How many there are to play from, and how they are asked. */
@Composable
internal fun LineupCard(ready: List<MarketplaceExtension>, choice: Boolean, mode: SourceSearchMode, onModeChange: (SourceSearchMode) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(shape = RoundedCornerShape(36.dp), color = colors.primaryContainer, contentColor = colors.onPrimaryContainer, modifier = Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.padding(20.dp)) {
            if (ready.isNotEmpty()) FaceStack(ready.map { it.manifest })
            Column {
                Text(
                    if (ready.isEmpty()) stringResource(R.string.store_none_on) else pluralStringResource(R.plurals.store_ready, ready.size, ready.size),
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Black
                )
                Text(
                    stringResource(
                        when {
                            ready.isEmpty() -> R.string.store_none_on_body
                            ready.size == 1 -> R.string.store_ready_one_body
                            mode == SourceSearchMode.ALL_AT_ONCE -> R.string.store_all_body
                            else -> R.string.store_order_body
                        }
                    ),
                    style = MaterialTheme.typography.bodyLarge
                )
            }
            if (choice) {
                val labels = SourceSearchMode.entries.associateWith { stringResource(it.labelRes) }
                ConnectedChoiceGroup(options = SourceSearchMode.entries, selected = mode, label = { labels.getValue(it) }, onSelect = onModeChange)
            }
        }
    }
}

/** The first few faces, each a little over the one before. */
@Composable
private fun FaceStack(sources: List<ExtensionManifest>) {
    val shown = sources.take(if (sources.size > 6) 5 else 6)
    val more = sources.size - shown.size
    val step = 40.dp
    Box(Modifier.width(56.dp + (shown.size - if (more > 0) 0 else 1) * step)) {
        shown.forEachIndexed { index, manifest -> SourceFace(manifest, 56.dp, Modifier.padding(start = index * step).size(56.dp)) }
        if (more > 0) Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier.padding(start = shown.size * step).size(56.dp)
        ) {
            Box(contentAlignment = Alignment.Center) { Text(stringResource(R.string.store_more_count, more), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Black) }
        }
    }
}

/** Something about your sources that one tap puts right. */
@Composable
internal fun FixCard(title: String, body: String, action: String, attention: Boolean, onAction: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = if (attention) colors.tertiaryContainer else colors.surfaceContainerHighest,
        contentColor = if (attention) colors.onTertiaryContainer else colors.onSurface,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(18.dp)) {
            Column {
                Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black)
                Text(body, style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
            if (attention) Button(
                onClick = onAction,
                colors = ButtonDefaults.buttonColors(containerColor = colors.tertiary, contentColor = colors.onTertiary),
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Icon(Icons.Default.Update, contentDescription = null, modifier = Modifier.padding(end = 8.dp).size(20.dp))
                Text(action, fontWeight = FontWeight.Bold)
            } else FilledTonalButton(onClick = onAction, shapes = ButtonDefaults.shapes(), modifier = Modifier.heightIn(min = 48.dp)) {
                Text(action, fontWeight = FontWeight.Bold)
            }
        }
    }
}

// endregion

/** A collection: whose sources these are and when they were last looked through. */
@Composable
internal fun CollectionCard(repo: ExtensionRepo, working: Int, index: Int, count: Int, onRemove: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val icon: ImageVector = if (repo.isBuiltIn) Icons.Default.Storefront else Icons.Default.Public
    Surface(
        shape = ListItemDefaults.segmentedShapes(index = index, count = count).shape,
        color = colors.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.padding(start = 14.dp, end = 8.dp, top = 14.dp, bottom = 14.dp)) {
            SeedTheme(sourceSeed(repo.id)) {
                Surface(shape = MaterialShapes.Cookie9Sided.toShape(), color = MaterialTheme.colorScheme.primaryContainer, contentColor = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(52.dp)) {
                    Box(contentAlignment = Alignment.Center) { Icon(icon, contentDescription = null) }
                }
            }
            Column(Modifier.weight(1f).fillMaxHeight()) {
                Text(repo.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Black, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(
                    if (repo.error != null) repo.error
                    else listOf(pluralStringResource(R.plurals.store_working, working, working), lastSyncLabel(repo.lastSyncedAt)).joinToString(" · "),
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (repo.error != null) colors.error else colors.onSurfaceVariant
                )
                if (!repo.isBuiltIn) Text(repo.url.substringAfter("://"), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (!repo.isBuiltIn) TextButton(onClick = onRemove, shapes = ButtonDefaults.shapes(), modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.action_remove), fontWeight = FontWeight.Bold)
            }
        }
    }
}
