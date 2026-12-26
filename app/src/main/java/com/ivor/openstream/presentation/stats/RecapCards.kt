package com.ivor.openstream.presentation.stats

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.allowHardware
import com.ivor.openstream.R
import com.ivor.openstream.data.images.TmdbImages
import com.ivor.openstream.presentation.components.ArtworkTheme
import com.ivor.openstream.presentation.components.glossy
import com.ivor.openstream.presentation.components.rememberTilt
import java.io.File
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class RecapPage { TIME, FAVOURITE, GENRE, COUNTS }

/** The viewer's watching as a small set of posters to swipe through, each of which can be shared. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun RecapCards(state: StatsUiState, modifier: Modifier = Modifier) {
    val pages = buildList {
        add(RecapPage.TIME)
        if (state.topTitles.isNotEmpty()) add(RecapPage.FAVOURITE)
        if (state.genres.isNotEmpty()) add(RecapPage.GENRE)
        add(RecapPage.COUNTS)
    }
    val pager = rememberPagerState { pages.size }
    val tilt = rememberTilt()
    val layers = RecapPage.entries.associateWith { rememberGraphicsLayer() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var sharing by remember { mutableStateOf(false) }

    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        HorizontalPager(
            state = pager,
            contentPadding = PaddingValues(horizontal = 28.dp),
            pageSpacing = 10.dp,
            modifier = Modifier.fillMaxWidth()
        ) { index ->
            val page = pages.getOrNull(index) ?: return@HorizontalPager
            val layer = layers.getValue(page)
            Box(
                Modifier
                    .graphicsLayer {
                        val away = abs(pager.currentPage - index + pager.currentPageOffsetFraction).coerceAtMost(1f)
                        scaleX = 1f - 0.06f * away
                        scaleY = 1f - 0.06f * away
                    }
                    .glossy(tilt.takeIf { index == pager.currentPage }, RoundedCornerShape(48.dp))
                    .fillMaxWidth()
                    .height(420.dp)
                    // Recorded as it is drawn, so sharing sends exactly what is on screen.
                    .drawWithContent {
                        layer.record { this@drawWithContent.drawContent() }
                        drawLayer(layer)
                    }
            ) {
                when (page) {
                    RecapPage.TIME -> TimeCard(state)
                    RecapPage.FAVOURITE -> FavouriteCard(state.topTitles.first())
                    RecapPage.GENRE -> GenreCard(state.genres)
                    RecapPage.COUNTS -> CountsCard(state)
                }
            }
        }
        val chooser = stringResource(R.string.recap_share)
        FilledTonalButton(
            onClick = {
                val page = pages.getOrNull(pager.currentPage) ?: return@FilledTonalButton
                sharing = true
                scope.launch {
                    runCatching {
                        val picture = layers.getValue(page).toImageBitmap().asAndroidBitmap()
                        sharePicture(context, picture, chooser)
                    }
                    sharing = false
                }
            },
            enabled = !sharing,
            shapes = ButtonDefaults.shapes(),
            modifier = Modifier.padding(top = 16.dp).heightIn(min = 52.dp)
        ) {
            Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(20.dp))
            Text(chooser, modifier = Modifier.padding(start = 10.dp))
        }
    }
}

private suspend fun sharePicture(context: Context, picture: Bitmap, chooser: String) {
    val uri = withContext(Dispatchers.IO) {
        val file = File(File(context.cacheDir, "shared").apply { mkdirs() }, "openstream-stats.png")
        file.outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
        FileProvider.getUriForFile(context, "${context.packageName}.provider", file)
    }
    val send = Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    // The chooser reads its preview from the clip data.
    send.clipData = ClipData.newUri(context.contentResolver, chooser, uri)
    context.startActivity(Intent.createChooser(send, chooser))
}

@Composable
private fun RecapCard(color: Color, content: Color, body: @Composable BoxScope.() -> Unit) {
    Box(Modifier.fillMaxSize().clip(RoundedCornerShape(48.dp)).background(color).semantics(mergeDescendants = true) {}) {
        body()
        Text(
            stringResource(R.string.app_name),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Black,
            color = content.copy(alpha = 0.7f),
            modifier = Modifier.align(Alignment.BottomEnd).padding(28.dp).clearAndSetSemantics { }
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun TimeCard(state: StatsUiState) {
    val scheme = MaterialTheme.colorScheme
    val minutes = state.watchedMs / 60_000L
    RecapCard(scheme.primary, scheme.onPrimary) {
        Box(Modifier.align(Alignment.TopEnd).offset(x = 70.dp, y = (-60).dp).size(260.dp).clip(MaterialShapes.Sunny.toShape()).background(scheme.primaryContainer))
        Column(Modifier.align(Alignment.BottomStart).padding(28.dp).padding(bottom = 36.dp)) {
            Text(stringResource(R.string.recap_time_title), style = MaterialTheme.typography.titleLarge, color = scheme.onPrimary)
            Text(
                text = when {
                    minutes >= 48 * 60 -> stringResource(R.string.recap_days_hours, minutes / 1440, minutes % 1440 / 60)
                    minutes >= 60 -> stringResource(R.string.recap_hours, minutes / 60)
                    else -> stringResource(R.string.recap_minutes, minutes)
                },
                style = MaterialTheme.typography.displayLarge,
                fontWeight = FontWeight.Black,
                color = scheme.onPrimary
            )
            // Two hours is about what an average film takes.
            val films = minutes / 120
            if (films >= 3) {
                Text(stringResource(R.string.recap_time_films, films), style = MaterialTheme.typography.titleMedium, color = scheme.onPrimary.copy(alpha = 0.85f), modifier = Modifier.padding(top = 8.dp))
            }
        }
    }
}

@Composable
private fun FavouriteCard(title: TitleTime) {
    ArtworkTheme(title.posterPath) {
        val scheme = MaterialTheme.colorScheme
        RecapCard(scheme.primaryContainer, Color.White) {
            AsyncImage(
                // A picture kept in graphics memory can't be copied into the shared image on every phone.
                model = ImageRequest.Builder(LocalContext.current).data(TmdbImages.url("w780", title.posterPath)).allowHardware(false).build(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.3f to Color.Transparent, 1f to scheme.scrim.copy(alpha = 0.92f))))
            Column(Modifier.align(Alignment.BottomStart).padding(28.dp).padding(bottom = 36.dp)) {
                Text(stringResource(R.string.recap_favourite), style = MaterialTheme.typography.titleLarge, color = Color.White)
                Text(title.title, style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Black, color = Color.White, maxLines = 3, overflow = TextOverflow.Ellipsis)
                Text(watchedFor(title.watchedMs), style = MaterialTheme.typography.titleMedium, color = Color.White.copy(alpha = 0.85f), modifier = Modifier.padding(top = 6.dp))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun GenreCard(genres: List<GenreTime>) {
    val scheme = MaterialTheme.colorScheme
    RecapCard(scheme.tertiaryContainer, scheme.onTertiaryContainer) {
        Box(Modifier.align(Alignment.TopStart).offset(x = (-50).dp, y = (-50).dp).size(230.dp).clip(MaterialShapes.Flower.toShape()).background(scheme.tertiary))
        Column(Modifier.align(Alignment.BottomStart).padding(28.dp).padding(bottom = 36.dp)) {
            Text(stringResource(R.string.recap_genre), style = MaterialTheme.typography.titleLarge, color = scheme.onTertiaryContainer)
            Text(genres.first().name, style = MaterialTheme.typography.displayMedium, fontWeight = FontWeight.Black, color = scheme.onTertiaryContainer, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val others = genres.drop(1).take(2).map { it.name }
            if (others.size == 2) {
                Text(
                    stringResource(R.string.recap_genre_next, others[0], others[1]),
                    style = MaterialTheme.typography.titleMedium,
                    color = scheme.onTertiaryContainer.copy(alpha = 0.85f),
                    modifier = Modifier.padding(top = 8.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun CountsCard(state: StatsUiState) {
    val scheme = MaterialTheme.colorScheme
    RecapCard(scheme.secondaryContainer, scheme.onSecondaryContainer) {
        Box(Modifier.align(Alignment.CenterEnd).offset(x = 90.dp).size(280.dp).clip(MaterialShapes.Cookie12Sided.toShape()).background(scheme.surface.copy(alpha = 0.5f)))
        Column(verticalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.align(Alignment.TopStart).padding(28.dp)) {
            Count(state.episodes, stringResource(R.string.recap_episodes))
            Count(state.movies, stringResource(R.string.recap_movies))
            if (!state.loadingFacts) Count(state.finishedShows, stringResource(R.string.recap_shows))
        }
    }
}

@Composable
private fun Count(value: Int, label: String) {
    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("$value", style = MaterialTheme.typography.displayMedium, fontWeight = FontWeight.Black, color = MaterialTheme.colorScheme.onSecondaryContainer)
        Text(label, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.padding(bottom = 8.dp))
    }
}

/** "12 h 5 min" in full words where there is room for them. */
@Composable
internal fun watchedFor(ms: Long): String {
    val minutes = ms / 60_000L
    return if (minutes >= 60) stringResource(R.string.duration_hours_minutes, minutes / 60, minutes % 60) else stringResource(R.string.duration_minutes, minutes)
}
