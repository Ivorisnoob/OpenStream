package com.ivor.openstream.presentation.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.ivor.openstream.R
import com.ivor.openstream.data.images.TmdbImages
import com.ivor.openstream.data.remote.model.AnimeDto
import com.ivor.openstream.data.repository.TitleArt
import com.ivor.openstream.domain.model.Profile
import com.ivor.openstream.domain.model.WatchProgress
import com.ivor.openstream.presentation.components.ArtworkTheme
import com.ivor.openstream.presentation.components.MeltingArtwork
import com.ivor.openstream.presentation.components.TitleLogo
import com.ivor.openstream.presentation.components.TitlePreview
import com.ivor.openstream.presentation.components.TitlePreviews
import com.ivor.openstream.presentation.components.floating
import com.ivor.openstream.presentation.components.onArtwork
import com.ivor.openstream.presentation.components.rememberTilt
import com.ivor.openstream.presentation.components.overSharedArtwork
import com.ivor.openstream.presentation.components.rememberSharedArtwork
import com.ivor.openstream.presentation.components.sharedArtwork
import com.ivor.openstream.presentation.profiles.ProfileSwitchButton
import java.time.LocalDate
import kotlin.math.abs

internal val AnimeDto.kind: String get() = if (isMovie) "movie" else "tv"
internal val AnimeDto.titleKey: String get() = "$kind:$id"

/** How tall the opening artwork is: most of a phone, less of a tablet or a phone on its side. */
internal val heroHeight: Dp
    @Composable get() {
        val config = LocalConfiguration.current
        val height = config.screenHeightDp.dp
        return if (config.screenWidthDp < 600) minOf(height * 0.76f, config.screenWidthDp.dp * 1.62f) else (height * 0.7f).coerceIn(340.dp, 620.dp)
    }

/**
 * The top of Home: one title at a time, edge to edge, in its own lettering. Swiping changes the
 * title; the page behind takes on its colours (see HomeScreen).
 */
@Composable
internal fun HomeHero(
    items: List<AnimeDto>,
    art: Map<String, TitleArt>,
    pager: PagerState,
    progress: List<WatchProgress>,
    scrolled: () -> Float,
    onOpen: (AnimeDto) -> Unit,
    onPlay: (AnimeDto, WatchProgress?) -> Unit
) {
    val wide = LocalConfiguration.current.screenWidthDp >= 600
    Box(Modifier.fillMaxWidth().height(heroHeight)) {
        HorizontalPager(state = pager, key = { items[it].titleKey }, modifier = Modifier.fillMaxSize()) { page ->
            val item = items[page]
            ArtworkTheme(item.posterPath) {
                HeroPage(
                    item = item,
                    art = art[item.titleKey],
                    wide = wide,
                    drift = { (pager.currentPage - page) + pager.currentPageOffsetFraction },
                    scrolled = scrolled,
                    resume = progress.firstOrNull { it.mediaType == item.kind && it.tmdbId == item.id },
                    onOpen = {
                        TitlePreviews.remember(item.kind, item.id, TitlePreview(item.name, item.posterPath, item.backdropPath, "hero/${item.titleKey}"))
                        onOpen(item)
                    },
                    onPlay = { onPlay(item, it) }
                )
            }
        }
        PageMarks(pager, items.size, Modifier.align(Alignment.BottomCenter).padding(bottom = 10.dp))
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun HeroPage(
    item: AnimeDto,
    art: TitleArt?,
    wide: Boolean,
    drift: () -> Float,
    scrolled: () -> Float,
    resume: WatchProgress?,
    onOpen: () -> Unit,
    onPlay: (WatchProgress?) -> Unit
) {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val tilt = rememberTilt()
    val artwork = rememberSharedArtwork("hero/${item.titleKey}")
    // Posters carry the title already, so a clean one is used under the logo as soon as it is known.
    val picture = if (wide) item.backdropPath ?: item.posterPath else art?.cleanPosterPath ?: item.posterPath
    Box(
        Modifier
            .fillMaxSize()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClickLabel = stringResource(R.string.misc_open_title, item.name),
                onClick = onOpen
            )
    ) {
        MeltingArtwork(
            modifier = Modifier.fillMaxSize().sharedArtwork(artwork, RectangleShape),
            meltFrom = if (wide) 0.35f else 0.5f
        ) {
            AsyncImage(
                model = TmdbImages.url(if (wide) "w1280" else "w780", picture),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                alignment = Alignment.TopCenter,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        // The picture lags behind the swipe and the scroll, which gives it depth.
                        translationX = drift() * size.width * 0.22f * if (rtl) -1f else 1f
                        translationY = scrolled() * 0.35f
                    }
                    .floating(tilt)
            )
        }
        Column(
            horizontalAlignment = if (wide) Alignment.Start else Alignment.CenterHorizontally,
            modifier = Modifier
                .align(if (wide) Alignment.BottomStart else Alignment.BottomCenter)
                .padding(start = 20.dp, end = 20.dp, bottom = 34.dp)
                .widthIn(max = if (wide) 480.dp else 420.dp)
                .overSharedArtwork(artwork)
                // Only the page in the middle keeps its words; they leave ahead of the picture.
                .graphicsLayer { alpha = (1f - abs(drift()) * 2.2f).coerceIn(0f, 1f) }
        ) {
            TitleLogo(name = item.name, art = art, centered = !wide)
            HeroFacts(item, Modifier.padding(top = 14.dp))
            if (wide && !item.overview.isNullOrBlank()) {
                Text(
                    text = item.overview,
                    style = MaterialTheme.typography.bodyLarge,
                    color = onArtwork.copy(alpha = 0.85f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 10.dp)
                )
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(top = 18.dp)
            ) {
                val buttonHeight = 56.dp
                if (item.isOut()) {
                    Button(
                        onClick = { onPlay(resume) },
                        shapes = ButtonDefaults.shapesFor(buttonHeight),
                        contentPadding = ButtonDefaults.contentPaddingFor(buttonHeight, hasStartIcon = true),
                        modifier = Modifier.heightIn(min = buttonHeight).widthIn(min = 148.dp)
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(24.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            stringResource(if (resume != null) R.string.hero_keep_watching else R.string.details_play),
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1
                        )
                    }
                }
                FilledTonalButton(
                    onClick = onOpen,
                    shapes = ButtonDefaults.shapesFor(buttonHeight),
                    contentPadding = ButtonDefaults.contentPaddingFor(buttonHeight, hasStartIcon = true),
                    modifier = Modifier.heightIn(min = buttonHeight)
                ) {
                    Icon(Icons.Outlined.Info, contentDescription = null, modifier = Modifier.size(24.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.hero_about), style = MaterialTheme.typography.titleMedium, maxLines = 1)
                }
            }
        }
    }
}

/** "Movie · Comedy · 2026", in words a person would use. */
@Composable
private fun HeroFacts(item: AnimeDto, modifier: Modifier = Modifier) {
    val kind = stringResource(if (item.isMovie) R.string.details_movie else R.string.kind_series)
    val genres = item.genreIds.orEmpty().filter { it != 16 }.take(2).mapNotNull { genreName(it) }
    val year = item.date.take(4).takeIf { it.length == 4 }
    Text(
        text = (listOf(kind) + genres + listOfNotNull(year)).joinToString("  ·  "),
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.SemiBold,
        color = onArtwork.copy(alpha = 0.88f),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
    )
}

/** Dots for the titles, the current one stretched. Drawn, not laid out, so it follows the finger. */
@Composable
private fun PageMarks(pager: PagerState, count: Int, modifier: Modifier = Modifier) {
    val color = onArtwork
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Box(
        modifier
            .size(width = (count * 12 + 18).dp, height = 6.dp)
            .clearAndSetSemantics { }
            .drawBehind {
                val dot = 6.dp.toPx()
                val gap = 6.dp.toPx()
                val at = pager.currentPage + pager.currentPageOffsetFraction
                var x = 0f
                repeat(count) { index ->
                    val near = (1f - abs(at - index)).coerceIn(0f, 1f)
                    val width = dot + 18.dp.toPx() * near
                    drawRoundRect(
                        color.copy(alpha = 0.35f + 0.65f * near),
                        topLeft = Offset(if (rtl) size.width - x - width else x, 0f),
                        size = Size(width, dot),
                        cornerRadius = CornerRadius(dot / 2f)
                    )
                    x += width + gap
                }
            }
    )
}

/** The app's name and the way to Settings and other profiles, floating over the artwork. */
@Composable
internal fun HomeTopBar(
    profile: Profile?,
    onSettingsClick: () -> Unit,
    onSwitchProfile: () -> Unit,
    onKidsTap: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(start = 20.dp, end = 12.dp, top = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = stringResource(R.string.app_name),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Black,
            color = Color.White,
            modifier = Modifier.weight(1f)
        )
        // A kids profile keeps Settings out of reach; leaving takes a hold on the avatar.
        if (profile?.isKids != true) {
            IconButton(
                onClick = onSettingsClick,
                colors = IconButtonDefaults.iconButtonColors(contentColor = Color.White),
                modifier = Modifier.clip(CircleShape).background(Color.Black.copy(alpha = 0.22f))
            ) {
                Icon(Icons.Default.Settings, contentDescription = stringResource(R.string.cd_settings))
            }
        }
        ProfileSwitchButton(profile = profile, onSwitch = onSwitchProfile, onKidsTap = onKidsTap)
    }
}

/** Whether it can have been released by now; an unknown date counts as out. */
internal fun AnimeDto.isOut(): Boolean {
    val out = date.takeIf { it.isNotBlank() } ?: return true
    return runCatching { !LocalDate.parse(out).isAfter(LocalDate.now()) }.getOrDefault(true)
}
