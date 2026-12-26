@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package com.ivor.openstream.presentation.downloads

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.util.LruCache
import android.util.Size
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.scale
import androidx.core.net.toUri
import com.ivor.openstream.R
import com.ivor.openstream.data.local.entity.LocalMediaEntity
import com.ivor.openstream.presentation.components.squish
import com.ivor.openstream.presentation.profiles.colors
import java.util.Locale
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.put

// The other half of Downloads: videos that were already on the device.

/** Finding and ordering, once there is something to find. */
@Composable
internal fun MyVideosTools(query: String, sortOrder: LocalMediaSortOrder, onQueryChange: (String) -> Unit, onSortChange: (LocalMediaSortOrder) -> Unit) {
    var sorting by remember { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 4.dp)) {
        TextField(
            value = query,
            onValueChange = onQueryChange,
            placeholder = { Text(stringResource(R.string.local_search_hint)) },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            trailingIcon = if (query.isEmpty()) null else {
                {
                    IconButton(onClick = { onQueryChange("") }, shapes = IconButtonDefaults.shapes()) {
                        Icon(Icons.Default.Close, contentDescription = stringResource(R.string.cd_clear_search))
                    }
                }
            },
            singleLine = true,
            shape = CircleShape,
            colors = TextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent
            ),
            modifier = Modifier.weight(1f)
        )
        Box {
            FilledTonalIconButton(onClick = { sorting = true }, shapes = IconButtonDefaults.shapes(), modifier = Modifier.size(56.dp)) {
                Icon(Icons.AutoMirrored.Filled.Sort, contentDescription = stringResource(R.string.cd_sort_by, stringResource(sortOrder.labelRes)))
            }
            DropdownMenu(expanded = sorting, onDismissRequest = { sorting = false }, shape = RoundedCornerShape(24.dp)) {
                LocalMediaSortOrder.entries.forEach { order ->
                    DropdownMenuItem(
                        text = { Text(stringResource(order.labelRes), fontWeight = if (order == sortOrder) FontWeight.Black else null) },
                        onClick = {
                            onSortChange(order)
                            sorting = false
                        },
                        trailingIcon = if (order == sortOrder) {
                            { Icon(Icons.Default.Check, contentDescription = null) }
                        } else null
                    )
                }
            }
        }
    }
}

/** The way to add more, sitting where the next video would. */
@Composable
internal fun AddVideosTile(adding: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val interaction = remember { MutableInteractionSource() }
    Surface(
        onClick = onClick,
        enabled = !adding,
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.tertiaryContainer,
        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
        interactionSource = interaction,
        modifier = modifier.fillMaxWidth().aspectRatio(16f / 9f).squish(interaction)
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            if (adding) LoadingIndicator(color = LocalContentColor.current, modifier = Modifier.size(40.dp))
            else Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(32.dp))
            Text(
                stringResource(if (adding) R.string.down_adding else R.string.files_add),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Black
            )
        }
    }
}

/** A video of the user's own, with a picture out of it. */
@Composable
internal fun MyVideoCard(media: LocalMediaEntity, onClick: () -> Unit, onRemove: () -> Unit, modifier: Modifier = Modifier) {
    val interaction = remember { MutableInteractionSource() }
    Column(
        modifier
            .squish(interaction)
            .clickable(interaction, indication = null, onClickLabel = stringResource(R.string.details_play), onClick = onClick)
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(24.dp)).background(MaterialTheme.colorScheme.surfaceContainerHighest)) {
            VideoPicture(media, Modifier.fillMaxSize())
            if (media.durationMs > 0) Text(
                formatDuration(media.durationMs),
                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.inverseOnSurface,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(8.dp)
                    .background(MaterialTheme.colorScheme.inverseSurface.copy(alpha = 0.85f), CircleShape)
                    .padding(horizontal = 10.dp, vertical = 3.dp)
            )
        }
        Row {
            Column(Modifier.weight(1f).padding(start = 6.dp, top = 8.dp)) {
                Text(
                    media.displayName.substringBeforeLast('.'),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(formatBytes(media.sizeBytes), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(onClick = onRemove, shapes = IconButtonDefaults.shapes(), modifier = Modifier.size(48.dp)) {
                Icon(
                    Icons.Default.Close,
                    contentDescription = stringResource(R.string.down_take_off, media.displayName),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

/** A frame of the video, read once and kept while the app runs; a play mark until then, or if it has none. */
@Composable
private fun VideoPicture(media: LocalMediaEntity, modifier: Modifier = Modifier) {
    val context = LocalContext.current.applicationContext
    var picture by remember(media.uri) { mutableStateOf(VideoPictures.known(media.uri)) }
    LaunchedEffect(media.uri) { if (picture == null) picture = VideoPictures.read(context, media.uri, media.durationMs) }
    val shown = picture
    if (shown != null) Image(shown, contentDescription = null, contentScale = ContentScale.Crop, modifier = modifier)
    else Box(modifier, contentAlignment = Alignment.Center) {
        Icon(Icons.Default.PlayArrow, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(40.dp))
    }
}

private const val PICTURE_WIDTH = 480
private const val PICTURE_HEIGHT = 270

private object VideoPictures {
    private val kept = LruCache<String, ImageBitmap>(30)

    // Decoding video is heavy: two at a time leave the list free to scroll.
    private val turns = Semaphore(2)

    fun known(uri: String): ImageBitmap? = kept.get(uri)

    suspend fun read(context: Context, uri: String, durationMs: Long): ImageBitmap? = turns.withPermit {
        withContext(Dispatchers.IO) { (thumbnail(context, uri.toUri()) ?: frame(context, uri.toUri(), durationMs))?.asImageBitmap() }
    }?.also { kept.put(uri, it) }

    private fun thumbnail(context: Context, uri: Uri): Bitmap? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || uri.scheme != "content") return null
        return runCatching { context.contentResolver.loadThumbnail(uri, Size(PICTURE_WIDTH, PICTURE_HEIGHT), null) }.getOrNull()
    }

    /** From a little way in: the first frame is often black. */
    private fun frame(context: Context, uri: Uri, durationMs: Long): Bitmap? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            retriever.frameAt(durationMs * 1000 / 10) ?: retriever.frameAt(0)
        } catch (_: Exception) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }
}

private fun MediaMetadataRetriever.frameAt(timeUs: Long): Bitmap? =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
        getScaledFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, PICTURE_WIDTH, PICTURE_HEIGHT)
    } else {
        getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)?.let { full ->
            val width = PICTURE_WIDTH.coerceAtMost(full.width)
            full.scale(width, (full.height * width / full.width).coerceAtLeast(1))
        }
    }

private fun formatDuration(durationMs: Long): String {
    val seconds = durationMs / 1000
    return if (seconds >= 3600) String.format(Locale.US, "%d:%02d:%02d", seconds / 3600, seconds % 3600 / 60, seconds % 60)
    else String.format(Locale.US, "%d:%02d", seconds / 60, seconds % 60)
}
