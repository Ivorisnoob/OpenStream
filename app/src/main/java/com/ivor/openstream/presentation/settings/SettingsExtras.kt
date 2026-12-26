package com.ivor.openstream.presentation.settings

import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.widthIn
import com.ivor.openstream.presentation.player.components.CaptionText
import com.ivor.openstream.presentation.player.components.captionEdgePadding
import com.ivor.openstream.data.settings.CaptionPlacement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.SdCard
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ivor.openstream.R
import com.ivor.openstream.data.downloads.DownloadStorage
import com.ivor.openstream.data.settings.CaptionStyleSettings
import com.ivor.openstream.data.settings.PlayerPreferences
import com.ivor.openstream.data.subtitles.SavedSubtitleRepository
import java.util.Locale

// Rows and dialogs for the settings that need more than a switch or a choice.

// region Captions

/**
 * What subtitles will look like, over a stand-in for a video frame: the scene behind them is drawn
 * dark like a film still, so the size, plate and colour read as they will in the player.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun CaptionPreviewRow(
    style: CaptionStyleSettings,
    index: Int,
    count: Int,
    modifier: Modifier = Modifier,
    highlight: Float = 0f
) {
    val sample = stringResource(R.string.st_caption_preview)
    Surface(
        shape = ListItemDefaults.segmentedShapes(index = index, count = count).shape,
        color = rowContainerColor(highlight),
        modifier = modifier.fillMaxWidth()
    ) {
        // A 16:9 frame as wide as the row would fill a phone held sideways; keep it under about
        // half the window's height and centre it instead.
        val windowHeight = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() }
        val maxPreviewWidth = (windowHeight * 0.45f) * (16f / 9f)
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Box(
            modifier = Modifier
                .padding(12.dp)
                .widthIn(max = maxPreviewWidth)
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .background(
                    // A video frame is dark whatever the theme, which is what captions are read over.
                    Brush.verticalGradient(listOf(Color(0xFF2B3A4A), Color(0xFF101418))),
                    RoundedCornerShape(16.dp)
                )
                .clearAndSetSemantics { contentDescription = sample },
            contentAlignment = Alignment.BottomCenter
        ) {
            // The position setting moves captions by a share of the picture's height, as in the player.
            val atTop = style.placement == CaptionPlacement.TOP
            BoxWithConstraints(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = if (atTop) Alignment.TopCenter else Alignment.BottomCenter
            ) {
                // Starts where the phone player does, above the seek bar, so lowering shows here too.
                val gap = captionEdgePadding(base = maxHeight * 0.25f, height = maxHeight, offset = style.verticalOffset)
                CaptionText(
                    text = sample,
                    style = style,
                    fontSize = style.textSizeSp.sp,
                    modifier = Modifier.padding(
                        start = 16.dp,
                        end = 16.dp,
                        top = if (atTop) gap else 0.dp,
                        bottom = if (atTop) 0.dp else gap
                    )
                )
            }
        }
        }
    }
}

/** A row with a slider under its title and the current value at the end. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun SliderRow(
    index: Int,
    count: Int,
    icon: ImageVector,
    title: String,
    valueLabel: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    steps: Int,
    onChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    highlight: Float = 0f
) {
    Surface(
        shape = ListItemDefaults.segmentedShapes(index = index, count = count).shape,
        color = rowContainerColor(highlight),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                RowIcon(icon)
                Text(
                    title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                Text(valueLabel, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            }
            Slider(
                value = value,
                onValueChange = onChange,
                valueRange = range,
                steps = steps,
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics { contentDescription = title }
            )
        }
    }
}

// endregion

// region Languages

/** The language's own name in the app's language, such as "Spanish" or "Japanese". */
internal fun languageName(code: String): String =
    Locale.forLanguageTag(code).getDisplayName(Locale.getDefault())
        .replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.getDefault()) else it.toString() }
        .ifBlank { code }

/**
 * Picks the subtitle or audio language every video starts with. Null lets each video decide; for
 * subtitles [allowOff] adds "Off", which keeps them off.
 */
@Composable
internal fun LanguagePickerSheet(
    title: String,
    current: String?,
    allowOff: Boolean,
    onSelect: (String?) -> Unit,
    onDismiss: () -> Unit
) {
    val auto = stringResource(R.string.st_lang_auto)
    val off = stringResource(R.string.misc_off)
    val codes = remember(current) {
        val common = SavedSubtitleRepository.COMMON_LANGUAGES
        val extra = listOfNotNull(current?.takeIf { it != PlayerPreferences.SUBTITLES_OFF && it !in common })
        common + extra
    }
    val options: List<Pair<String?, String>> = buildList {
        add(null to auto)
        if (allowOff) add(PlayerPreferences.SUBTITLES_OFF to off)
        codes.forEach { add(it to languageName(it)) }
    }
    PickerSheet(title, options, current, onSelect, onDismiss)
}

// endregion

// region Storage

/**
 * Where downloads live. Picking another volume asks first, then moves everything with a progress
 * bar; the app restarts when the move is done, and the dialog cannot be closed while it runs.
 */
@Composable
internal fun StorageLocationDialog(
    volumes: List<DownloadStorage.Volume>,
    currentRoot: String,
    downloadsBytes: Long,
    moveProgress: Float?,
    onMove: (DownloadStorage.Volume) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var picked by remember { mutableStateOf(volumes.firstOrNull { it.root.absolutePath == currentRoot }) }
    val moving = moveProgress != null
    AlertDialog(
        onDismissRequest = { if (!moving) onDismiss() },
        title = { Text(stringResource(if (moving) R.string.st_storage_moving else R.string.st_storage_location)) },
        text = {
            if (moving) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    LinearProgressIndicator(progress = { moveProgress ?: 0f }, modifier = Modifier.fillMaxWidth())
                    Text(
                        stringResource(R.string.st_storage_moving_body, (((moveProgress ?: 0f) * 100).toInt())),
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            } else {
                Column(Modifier.selectableGroup()) {
                    volumes.forEachIndexed { index, volume ->
                        Box(Modifier.padding(top = if (index == 0) 0.dp else ListItemDefaults.SegmentedGap)) {
                            RadioRow(
                                index = index,
                                count = volumes.size,
                                icon = if (volume.removable) Icons.Default.SdCard else Icons.Default.Smartphone,
                                title = stringResource(if (volume.removable) R.string.st_storage_sd else R.string.st_storage_internal),
                                supporting = stringResource(
                                    R.string.st_storage_free,
                                    Formatter.formatShortFileSize(context, volume.freeBytes),
                                    Formatter.formatShortFileSize(context, volume.totalBytes)
                                ),
                                selected = picked == volume,
                                onClick = { picked = volume }
                            )
                        }
                    }
                    if (volumes.none { it.removable }) {
                        Text(
                            stringResource(R.string.st_storage_none),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 12.dp)
                        )
                    }
                    val target = picked
                    if (target != null && target.root.absolutePath != currentRoot) {
                        Text(
                            stringResource(
                                R.string.st_storage_move_body,
                                Formatter.formatShortFileSize(context, downloadsBytes)
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(top = 16.dp)
                        )
                    }
                }
            }
        },
        confirmButton = {
            val target = picked
            if (!moving) {
                TextButton(
                    onClick = { target?.let(onMove) },
                    enabled = target != null && target.root.absolutePath != currentRoot
                ) { Text(stringResource(R.string.st_storage_move)) }
            }
        },
        dismissButton = {
            if (!moving) TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        }
    )
}

// endregion

// region Licences

private data class Library(val name: String, val author: String, val license: String?, val url: String)

private val LIBRARIES = listOf(
    Library("Jetpack Compose and Material 3", "Google", "Apache License 2.0", "https://developer.android.com/jetpack/compose"),
    Library("AndroidX (Activity, Core, Lifecycle, Navigation, Room)", "Google", "Apache License 2.0", "https://github.com/androidx/androidx"),
    Library("Media3 and ExoPlayer", "Google", "Apache License 2.0", "https://github.com/androidx/media"),
    Library("Anime4K (the Anime4K Restore and Denoise looks)", "bloc97", "MIT License", "https://github.com/bloc97/Anime4K"),
    Library("Compose for TV", "Google", "Apache License 2.0", "https://developer.android.com/jetpack/androidx/releases/tv"),
    Library("Material Components for Android", "Google", "Apache License 2.0", "https://github.com/material-components/material-components-android"),
    Library("Dagger and Hilt", "Google", "Apache License 2.0", "https://github.com/google/dagger"),
    Library("Kotlin", "JetBrains", "Apache License 2.0", "https://github.com/JetBrains/kotlin"),
    Library("kotlinx.coroutines", "JetBrains", "Apache License 2.0", "https://github.com/Kotlin/kotlinx.coroutines"),
    Library("kotlinx.serialization", "JetBrains", "Apache License 2.0", "https://github.com/Kotlin/kotlinx.serialization"),
    Library("OkHttp", "Square", "Apache License 2.0", "https://github.com/square/okhttp"),
    Library("Retrofit", "Square", "Apache License 2.0", "https://github.com/square/retrofit"),
    Library("Coil", "Coil Contributors", "Apache License 2.0", "https://github.com/coil-kt/coil"),
    Library("Material Motion for Compose", "fornewid", "Apache License 2.0", "https://github.com/fornewid/material-motion-compose"),
    Library("SmoothMotion", "Ivor", null, "https://github.com/Ivorisnoob/smoothmotion-android")
)

/** OpenStream's own licence, the libraries it is built with, and the TMDB notice. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun LicensesSheet(onDismiss: () -> Unit) {
    val uriHandler = LocalUriHandler.current
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp)
        ) {
            item(key = "title") {
                Text(
                    stringResource(R.string.st_licenses),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .padding(start = 8.dp, bottom = 8.dp)
                        .semantics { heading() }
                )
                Text(
                    stringResource(R.string.st_license_app),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 8.dp, end = 8.dp, bottom = 16.dp)
                )
            }
            itemsIndexed(LIBRARIES, key = { _, library -> library.name }) { index, library ->
                Box(Modifier.padding(top = if (index == 0) 0.dp else ListItemDefaults.SegmentedGap)) {
                    SegmentedListItem(
                        onClick = { runCatching { uriHandler.openUri(library.url) } },
                        shapes = ListItemDefaults.segmentedShapes(index = index, count = LIBRARIES.size),
                        colors = ListItemDefaults.segmentedColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                        supportingContent = {
                            Text(listOfNotNull(library.author, library.license ?: stringResource(R.string.st_license_see_project)).joinToString(" · "))
                        },
                        trailingContent = {
                            Icon(
                                Icons.AutoMirrored.Filled.OpenInNew,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    ) {
                        Text(library.name, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            item(key = "tmdb") {
                Column {
                    Spacer(Modifier.height(16.dp))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Text(
                        stringResource(R.string.st_license_tmdb),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(8.dp)
                    )
                }
            }
        }
    }
}

// endregion
