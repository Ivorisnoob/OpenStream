package com.ivor.openstream.presentation.details

import android.content.Intent
import androidx.compose.animation.core.animate
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import coil3.compose.AsyncImage
import com.ivor.openstream.R
import com.ivor.openstream.data.images.TmdbImages
import com.ivor.openstream.data.local.entity.DownloadEntity
import com.ivor.openstream.data.remote.model.AiringEpisodeDto
import com.ivor.openstream.data.remote.model.AnimeDetailsDto
import com.ivor.openstream.data.remote.model.AnimeDto
import com.ivor.openstream.data.remote.model.CastDto
import com.ivor.openstream.data.remote.model.EpisodeDto
import com.ivor.openstream.data.remote.model.VideoDto
import com.ivor.openstream.data.remote.model.distinctTitles
import com.ivor.openstream.data.remote.model.listKey
import com.ivor.openstream.domain.model.BrowseGenre
import com.ivor.openstream.domain.model.DownloadStatus
import com.ivor.openstream.domain.model.WatchProgress
import com.ivor.openstream.presentation.components.ArtworkTheme
import com.ivor.openstream.presentation.components.overSharedArtwork
import com.ivor.openstream.presentation.components.rememberSharedArtwork
import com.ivor.openstream.presentation.components.LibraryEmptyState
import com.ivor.openstream.presentation.components.PosterCard
import com.ivor.openstream.presentation.components.ShareTint
import com.ivor.openstream.presentation.components.ShelfHeader
import com.ivor.openstream.presentation.components.SkeletonBox
import com.ivor.openstream.presentation.components.TitlePreviews
import com.ivor.openstream.presentation.components.bottomContentPadding
import com.ivor.openstream.presentation.components.squish
import com.ivor.openstream.presentation.lists.AddToListSheet
import com.ivor.openstream.ui.theme.ArtworkBehindStatusBar
import com.ivor.openstream.ui.theme.LocalAmoledBlack
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun DetailsScreen(
    mediaType: String,
    onBackClick: () -> Unit,
    onPlayClick: (season: Int, episode: Int) -> Unit,
    onOpenDownloads: () -> Unit = {},
    onOpenTitle: (id: Int, mediaType: String) -> Unit = { _, _ -> },
    onOpenPerson: (personId: Int) -> Unit = {},
    onOpenGenre: (BrowseGenre) -> Unit = {},
    viewModel: DetailsViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsState()
    val isSaved by viewModel.isWatchLater.collectAsState()
    val episodeDownloads by viewModel.episodeDownloads.collectAsState()
    val episodeProgress by viewModel.episodeProgress.collectAsState()
    val resumeTarget by viewModel.resumeTarget.collectAsState()
    val titleWatched by viewModel.titleWatched.collectAsState()
    val titleWatchedBusy by viewModel.titleWatchedBusy.collectAsState()
    val lists by viewModel.lists.collectAsState()
    val memberOf by viewModel.memberOf.collectAsState()
    val remindable by viewModel.remindable.collectAsState()
    val reminderSet by viewModel.reminderSet.collectAsState()
    val rating by viewModel.rating.collectAsState()
    var showListSheet by remember { mutableStateOf(false) }
    var confirmUnwatched by remember { mutableStateOf(false) }
    var openTrailer by remember { mutableStateOf<VideoDto?>(null) }
    val playTrailer: (VideoDto) -> Unit = { video ->
        viewModel.pauseForTrailer()
        openTrailer = video
    }
    openTrailer?.let { video -> TrailerPlayerDialog(video, onDismiss = { openTrailer = null }) }
    val downloadOptions by viewModel.downloadOptions.collectAsState()
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(Unit) {
        viewModel.messages.collect { snackbar.showSnackbar(it) }
    }
    val latestEpisode by viewModel.latestEpisode.collectAsState()
    var showAllEpisodes by rememberSaveable { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val titleArt by viewModel.titleArt.collectAsState()
    // What the tapped card knew: enough for a first frame while the rest is on its way.
    val preview = remember { TitlePreviews.find(mediaType, viewModel.animeId) }
    val origin by rememberSaveable { mutableStateOf(preview?.origin) }
    val artwork = rememberSharedArtwork(origin)
    // Hidden over the artwork, solid once the title in it has scrolled away.
    val barShown: () -> Float = {
        val hero = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == "hero" }
        when {
            listState.layoutInfo.totalItemsCount == 0 -> 0f
            hero == null -> 1f
            else -> ((-hero.offset / hero.size.toFloat() - 0.62f) / 0.18f).coerceIn(0f, 1f)
        }
    }
    val overArtwork by remember { derivedStateOf { barShown() < 0.5f } }
    val pullToClose = rememberPullToClose(onClose = onBackClick)
    val context = LocalContext.current
    val share: () -> Unit = {
        (uiState as? DetailsUiState.Success)?.details?.let { details ->
            val send = Intent(Intent.ACTION_SEND)
                .setType("text/plain")
                .putExtra(Intent.EXTRA_TEXT, "${details.name}\nhttps://www.themoviedb.org/$mediaType/${details.id}")
            context.startActivity(Intent.createChooser(send, context.getString(R.string.share_title, details.name)))
        }
    }

    val loaded = uiState as? DetailsUiState.Success
    val details = loaded?.details
    val name = details?.name ?: preview?.title
    val poster = details?.posterPath ?: preview?.posterPath
    val backdrop = details?.backdropPath ?: preview?.backdropPath
    val isMovie = mediaType == "movie"
    ArtworkBehindStatusBar(name != null && overArtwork)

    ArtworkTheme(poster ?: backdrop) {
        val background = MaterialTheme.colorScheme.background
        val glow = lerp(background, MaterialTheme.colorScheme.primaryContainer, if (LocalAmoledBlack.current) 0.28f else 0.55f)
        val heroHeight = detailsHeroHeight
        val wash: DrawScope.() -> Unit = {
            // The poster's colour, strongest behind the title and gone by the episodes.
            val hero = heroHeight.toPx()
            val end = hero + 560.dp.toPx()
            val top = when (listState.firstVisibleItemIndex) {
                0 -> -listState.firstVisibleItemScrollOffset.toFloat()
                else -> listState.layoutInfo.visibleItemsInfo.firstOrNull()?.let { it.offset - end * 0.75f } ?: -end
            }
            if (top + end > 0f) {
                drawRect(Brush.verticalGradient(0f to glow, hero / end to glow, 1f to glow.copy(alpha = 0f), startY = top, endY = top + end))
            }
        }
        ShareTint(wash)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .nestedScroll(pullToClose.connection)
                .graphicsLayer {
                    // The page follows a pull past the top, shrinking a little, before it closes.
                    translationY = pullToClose.distance
                    val scale = 1f - (pullToClose.distance / 2400f).coerceIn(0f, 0.08f)
                    scaleX = scale
                    scaleY = scale
                    shape = RoundedCornerShape((pullToClose.distance / 6f).coerceAtMost(40f).dp)
                    clip = pullToClose.distance > 0f
                }
                .background(background)
                .drawBehind(wash)
        ) {
            val state = uiState
            if (name == null) {
                if (state is DetailsUiState.Error) DetailsError(viewModel::loadDetails, Modifier.align(Alignment.Center)) else DetailsSkeleton()
            } else {
                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val wide = maxWidth >= WIDE_MIN_WIDTH
                    val episodeColumns = if (maxWidth >= TWO_COLUMN_EPISODES_MIN_WIDTH) 2 else 1
                    val trailers = details?.videos?.results.orEmpty()
                        .filter { it.site == "YouTube" && (it.type == "Trailer" || it.type == "Teaser") }
                    val activeDownloads = episodeDownloads.values.count { DownloadStatus.isActive(it.status) }
                    val main: @Composable (AnimeDetailsDto, Modifier) -> Unit = { loadedDetails, mainModifier ->
                        // What Download stands for: the film, or the season on screen.
                        val toDownload = if (isMovie) {
                            listOf(loadedDetails.asMovieEpisode())
                        } else {
                            loaded?.selectedSeasonDetails?.episodes?.filter { it.isReleased() }.orEmpty()
                        }
                        val seasonNumber = loaded?.selectedSeasonDetails?.seasonNumber
                        val movieDone = isMovie && episodeDownloads[1 to 1]?.status == DownloadStatus.COMPLETED
                        Column(mainModifier) {
                            BigPlayButton(
                                isMovie = isMovie,
                                resume = resumeTarget,
                                onPlay = {
                                    val resume = resumeTarget
                                    if (resume != null) onPlayClick(resume.season, resume.episode) else onPlayClick(loadedDetails.firstPlayableSeason(), 1)
                                }
                            )
                            ActionRow(
                                saved = isSaved || memberOf.isNotEmpty(),
                                onSave = { showListSheet = true },
                                download = DownloadAction(
                                    label = when {
                                        activeDownloads > 0 -> stringResource(R.string.action_downloading)
                                        movieDone -> stringResource(R.string.cd_downloaded)
                                        isMovie || seasonNumber == null || seasonNumber == 0 -> stringResource(R.string.action_download)
                                        else -> stringResource(R.string.action_download_season_n, seasonNumber)
                                    },
                                    busy = activeDownloads > 0,
                                    done = movieDone,
                                    onClick = {
                                        if (activeDownloads > 0) onOpenDownloads() else if (toDownload.isNotEmpty()) viewModel.downloadEpisodes(toDownload)
                                    },
                                    onLongClick = { if (toDownload.isNotEmpty()) viewModel.openDownloadOptions(toDownload) }
                                ),
                                watched = titleWatched,
                                watchedBusy = titleWatchedBusy,
                                onToggleWatched = { if (titleWatched) confirmUnwatched = true else viewModel.setTitleWatched(true) },
                                onTrailer = trailers.firstOrNull()?.let { video -> { playTrailer(video) } },
                                modifier = Modifier.padding(top = 18.dp)
                            )
                            // Long-press is invisible, and a film has no other way to the list of sources.
                            if (isMovie && activeDownloads == 0 && !movieDone) {
                                Text(
                                    text = stringResource(R.string.details_hold_download),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.fillMaxWidth().padding(top = 10.dp)
                                )
                            }
                        }
                    }
                    val about: @Composable (AnimeDetailsDto, Modifier) -> Unit = { loadedDetails, aboutModifier ->
                        Column(aboutModifier) {
                            if (loadedDetails.overview.isNotBlank()) Overview(loadedDetails.overview)
                            TitleLinks(loadedDetails, onOpenGenre, onOpenPerson, Modifier.padding(top = 8.dp))
                        }
                    }

                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = bottomContentPadding)
                    ) {
                        item(key = "hero") {
                            DetailsHero(
                                name = name,
                                posterPath = poster,
                                backdropPath = backdrop,
                                art = titleArt,
                                details = details,
                                isMovie = isMovie,
                                artwork = artwork,
                                toCard = origin?.startsWith("hero/") == false,
                                wide = wide,
                                scrolled = { if (listState.firstVisibleItemIndex == 0) listState.firstVisibleItemScrollOffset.toFloat() else 0f }
                            )
                        }
                        when {
                            state is DetailsUiState.Error -> item(key = "error") { DetailsError(viewModel::loadDetails) }
                            loaded == null || details == null -> item(key = "loading") { DetailsBodySkeleton() }
                            else -> {
                                if (wide) {
                                    item(key = "main") {
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(32.dp),
                                            modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 8.dp)
                                        ) {
                                            main(details, Modifier.weight(1f))
                                            about(details, Modifier.weight(1f))
                                        }
                                    }
                                } else {
                                    item(key = "main") { main(details, Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp)) }
                                    item(key = "about") { about(details, Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp)) }
                                }
                                val next = details.nextEpisodeToAir?.takeIf { !isMovie && it.airDate != null }
                                if (next != null || remindable || reminderSet) {
                                    item(key = "next-airing") {
                                        ComingUpCard(
                                            title = stringResource(if (next != null) R.string.next_episode_coming else if (isMovie) R.string.movie_coming else R.string.series_coming),
                                            detail = if (next != null) {
                                                stringResource(R.string.next_episode_when, friendlyDate(next.airDate.orEmpty()), next.seasonNumber, next.episodeNumber)
                                            } else {
                                                details.date.takeIf { it.isNotBlank() }?.let { friendlyDate(it) } ?: stringResource(R.string.no_date_yet)
                                            },
                                            showBell = remindable || reminderSet,
                                            bellOn = reminderSet,
                                            onBell = viewModel::toggleReminder,
                                            modifier = Modifier.widthIn(max = 720.dp).padding(start = 16.dp, end = 16.dp, top = 20.dp)
                                        )
                                    }
                                }
                                if (!isMovie && !details.seasons.isNullOrEmpty()) {
                                    episodeItems(
                                        state = loaded,
                                        columns = episodeColumns,
                                        nextUp = resumeTarget?.let { it.season to it.episode },
                                        progress = episodeProgress,
                                        downloads = episodeDownloads,
                                        latest = latestEpisode,
                                        onShowAll = { showAllEpisodes = true },
                                        viewModel = viewModel,
                                        onPlay = onPlayClick
                                    )
                                }
                                item(key = "rating") {
                                    RatingCard(rating, viewModel::rate, Modifier.widthIn(max = 720.dp).padding(start = 16.dp, end = 16.dp, top = 28.dp))
                                }
                                if (details.cast.isNotEmpty()) {
                                    item(key = "cast") {
                                        ShelfHeader(stringResource(R.string.cast_title))
                                        CastRail(details.cast.take(20), onOpenPerson)
                                    }
                                }
                                if (trailers.isNotEmpty()) {
                                    item(key = "trailers") {
                                        ShelfHeader(stringResource(R.string.trailers_title))
                                        TrailerRail(trailers, onPlay = playTrailer)
                                    }
                                }
                                val recommendations = details.recommendations?.results.orEmpty().filter { it.posterPath != null }
                                if (recommendations.isNotEmpty()) {
                                    item(key = "more-like-this") {
                                        ShelfHeader(stringResource(R.string.details_more_like_this))
                                        RecommendationRail(recommendations, mediaType, "more-of-${viewModel.animeId}", onOpenTitle)
                                    }
                                }
                                item(key = "info") {
                                    ShelfHeader(stringResource(R.string.details_good_to_know))
                                    // A readable row length on tablets instead of label and value a screen apart.
                                    Box(Modifier.widthIn(max = 720.dp)) { InfoList(details, isMovie) }
                                }
                            }
                        }
                    }
                }
            }

            DetailsTopBar(
                title = name.orEmpty(),
                shown = if (name == null) { { 0f } } else barShown,
                onBack = onBackClick,
                onShare = share.takeIf { details != null },
                modifier = Modifier.overSharedArtwork(artwork)
            )

            SnackbarHost(
                hostState = snackbar,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(16.dp)
            )
        }
    }

    val loadedTitle = (uiState as? DetailsUiState.Success)?.details?.name
    if (showListSheet && loadedTitle != null) {
        AddToListSheet(
            titleName = loadedTitle,
            lists = lists,
            memberOf = memberOf,
            isInWatchLater = isSaved,
            onToggleWatchLater = viewModel::toggleWatchLater,
            onToggleList = viewModel::setInList,
            onCreateList = viewModel::createListWithTitle,
            onDismiss = { showListSheet = false }
        )
    }
    if (confirmUnwatched && loadedTitle != null) {
        AlertDialog(
            onDismissRequest = { confirmUnwatched = false },
            title = { Text(stringResource(R.string.details_mark_unwatched_confirm, loadedTitle)) },
            text = { Text(stringResource(R.string.pf_clear_profile_history)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmUnwatched = false
                    viewModel.setTitleWatched(false)
                }) { Text(stringResource(R.string.action_mark_unwatched)) }
            },
            dismissButton = { TextButton(onClick = { confirmUnwatched = false }) { Text(stringResource(R.string.action_cancel)) } }
        )
    }
    if (showAllEpisodes && loaded != null) {
        // The page's own colours: a sheet is drawn outside it.
        ArtworkTheme(poster ?: backdrop) {
            AllEpisodesSheet(
                state = loaded,
                nextUp = resumeTarget?.let { it.season to it.episode },
                progress = episodeProgress,
                downloads = episodeDownloads,
                viewModel = viewModel,
                onPlay = { season, episode ->
                    showAllEpisodes = false
                    onPlayClick(season, episode)
                },
                onDismiss = { showAllEpisodes = false }
            )
        }
    }
    downloadOptions?.let { options ->
        DownloadOptionsSheet(
            state = options,
            onDismiss = viewModel::closeDownloadOptions,
            onDownload = viewModel::downloadFromServer,
            onRetry = viewModel::retryDownloadOptions
        )
    }
}

// region Episodes

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
private fun LazyListScope.episodeItems(
    state: DetailsUiState.Success,
    columns: Int,
    nextUp: Pair<Int, Int>?,
    progress: Map<Pair<Int, Int>, WatchProgress>,
    downloads: Map<Pair<Int, Int>, DownloadEntity>,
    latest: AiringEpisodeDto?,
    onShowAll: () -> Unit,
    viewModel: DetailsViewModel,
    onPlay: (season: Int, episode: Int) -> Unit
) {
    val details = state.details
    val seasons = details.orderedSeasons().map { it.seasonNumber }
    val selected = state.failedSeason ?: state.selectedSeasonDetails?.seasonNumber
    // Swiping sideways across the episode list moves to the next or previous season.
    val swipe: @Composable () -> Modifier = {
        Modifier.seasonSwipe(
            onPrevious = {
                val index = seasons.indexOf(selected)
                if (index > 0) viewModel.loadSeason(seasons[index - 1])
            },
            onNext = {
                val index = seasons.indexOf(selected)
                if (index in 0 until seasons.lastIndex) viewModel.loadSeason(seasons[index + 1])
            }
        )
    }
    item(key = "episodes-header") {
        val long = (state.selectedSeasonDetails?.episodes?.size ?: 0) > LONG_SEASON
        ShelfHeader(stringResource(R.string.details_episodes), onMore = onShowAll.takeIf { long && state.failedSeason == null })
        val newest = latest?.takeIf {
            val key = it.seasonNumber to it.episodeNumber
            // In a short first season it is plainly in the list below.
            (seasons.size > 1 || it.episodeNumber > 12) && key != nextUp && progress[key]?.completed != true
        }
        if (newest != null) {
            NewestEpisodeCard(
                newest,
                onPlay = { onPlay(newest.seasonNumber, newest.episodeNumber) },
                modifier = Modifier.widthIn(max = 752.dp).padding(start = 16.dp, end = 16.dp, bottom = 12.dp)
            )
        }
        SeasonPicker(details, selected, viewModel::loadSeason)
    }
    if (state.isLoadingEpisodes || (state.selectedSeasonDetails == null && state.failedSeason == null)) {
        items(4, key = { "episode-loading:$it" }) {
            SkeletonBox(
                Modifier.padding(horizontal = 16.dp, vertical = 5.dp).fillMaxWidth().height(if (it == 0) 260.dp else 98.dp).then(swipe()),
                shape = RoundedCornerShape(28.dp)
            )
        }
        return
    }
    val failed = state.failedSeason
    if (failed != null) {
        item(key = "episodes-failed") {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp, horizontal = 24.dp).then(swipe())
            ) {
                Text(
                    stringResource(R.string.episodes_failed_body),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                FilledTonalButton(onClick = { viewModel.loadSeason(failed) }, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.action_try_again)) }
            }
        }
        return
    }
    val episodes = state.selectedSeasonDetails?.episodes.orEmpty()
    val released = episodes.filter { it.isReleased() }
    fun seen(episode: EpisodeDto) = progress[episode.seasonNumber to episode.episodeNumber]?.completed == true
    if (released.isNotEmpty()) {
        item(key = "season-watched") {
            val watched = released.count(::seen)
            SeasonProgress(watched, released.size, onToggleAll = { viewModel.setSeasonWatched(released, watched < released.size) })
        }
    }
    val featured = nextEpisode(released, nextUp, ::seen)
    // Hundreds of episodes would bury the cast and everything else below them.
    val long = episodes.size > LONG_SEASON
    val shown = if (long) episodeWindow(episodes, featured, if (columns == 1) 4 else 6) { it.isReleased() } else episodes
    val card: @Composable (EpisodeDto, Modifier) -> Unit = { episode, modifier ->
        EpisodeCard(
            episode = episode,
            progress = progress[episode.seasonNumber to episode.episodeNumber],
            download = downloads[episode.seasonNumber to episode.episodeNumber],
            featured = columns == 1 && episode.id == featured?.id,
            onPlay = { onPlay(episode.seasonNumber, episode.episodeNumber) },
            onDownload = { viewModel.downloadEpisodes(listOf(episode)) },
            onDownloadLongPress = { viewModel.openDownloadOptions(listOf(episode)) },
            onSetWatched = { viewModel.setWatched(episode, it) },
            modifier = modifier
        )
    }
    if (columns <= 1) {
        items(shown, key = { "episode:${it.id}" }) { episode ->
            Box(Modifier.animateItem().padding(horizontal = 16.dp, vertical = 5.dp).then(swipe())) { card(episode, Modifier.widthIn(max = 720.dp)) }
        }
    } else {
        // Wide screens: episode cards side by side instead of stretched rows.
        items(shown.chunked(columns), key = { "episodes:${it.first().id}" }) { row ->
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 5.dp).then(swipe())
            ) {
                row.forEach { card(it, Modifier.weight(1f)) }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
    if (long) {
        item(key = "all-episodes") {
            FilledTonalButton(
                onClick = onShowAll,
                shapes = ButtonDefaults.shapesFor(64.dp),
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp).widthIn(max = 720.dp).fillMaxWidth().heightIn(min = 64.dp)
            ) {
                Text(stringResource(R.string.episodes_all, episodes.size), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
        }
    }
}

/** Seasons with episodes, specials last: the order the picker and the season swipe share. */
internal fun AnimeDetailsDto.orderedSeasons() = seasons.orEmpty()
    .filter { it.episodeCount > 0 }
    .sortedBy { if (it.seasonNumber == 0) Int.MAX_VALUE else it.seasonNumber }

/** A decided horizontal swipe (a fifth of the width) calls [onPrevious] (right) or [onNext] (left). */
@Composable
private fun Modifier.seasonSwipe(onPrevious: () -> Unit, onNext: () -> Unit): Modifier {
    val latestPrevious by rememberUpdatedState(onPrevious)
    val latestNext by rememberUpdatedState(onNext)
    val haptics = LocalHapticFeedback.current
    return pointerInput(Unit) {
        var travel = 0f
        detectHorizontalDragGestures(
            onDragStart = { travel = 0f },
            onDragEnd = {
                val threshold = size.width / 5f
                when {
                    travel < -threshold -> { haptics.performHapticFeedback(HapticFeedbackType.GestureEnd); latestNext() }
                    travel > threshold -> { haptics.performHapticFeedback(HapticFeedbackType.GestureEnd); latestPrevious() }
                }
            }
        ) { change, amount ->
            change.consume()
            travel += amount
        }
    }
}

/** Pulling the page down past its top closes it, the way a sheet would. */
private class PullToClose(
    private val thresholdPx: Float,
    private val onClose: () -> Unit
) {
    var distance by mutableFloatStateOf(0f)
        private set
    private var closing = false

    val connection = object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
            // Scrolling back up first takes back the pull.
            if (available.y < 0f && distance > 0f) {
                val used = maxOf(available.y, -distance)
                distance += used
                return Offset(0f, used)
            }
            return Offset.Zero
        }

        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
            // Whatever the list couldn't scroll (it's at the top) becomes the pull, with resistance.
            if (source == NestedScrollSource.UserInput && available.y > 0f && !closing) {
                distance += available.y * 0.5f
                return Offset(0f, available.y)
            }
            return Offset.Zero
        }

        override suspend fun onPreFling(available: Velocity): Velocity {
            if (distance <= 0f) return Velocity.Zero
            if (distance > thresholdPx || (available.y > 2_000f && distance > thresholdPx / 3f)) {
                closing = true
                onClose()
            } else {
                animate(distance, 0f) { value, _ -> distance = value }
            }
            return available
        }
    }
}

@Composable
private fun rememberPullToClose(onClose: () -> Unit): PullToClose {
    val latestClose by rememberUpdatedState(onClose)
    val thresholdPx = with(LocalDensity.current) { 140.dp.toPx() }
    return remember(thresholdPx) { PullToClose(thresholdPx) { latestClose() } }
}

// endregion

// region Rails & info

/** Portraits in a run of different shapes, so a row of faces doesn't read as a row of buttons. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun CastRail(cast: List<CastDto>, onOpenPerson: (Int) -> Unit) {
    val shapes = listOf(
        MaterialShapes.Cookie9Sided.toShape(),
        MaterialShapes.Circle.toShape(),
        MaterialShapes.Cookie6Sided.toShape(),
        MaterialShapes.Square.toShape(),
        MaterialShapes.Cookie12Sided.toShape(),
        MaterialShapes.Gem.toShape()
    )
    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        itemsIndexed(cast, key = { _, person -> person.id }) { index, person ->
            val interaction = remember { MutableInteractionSource() }
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .width(112.dp)
                    .squish(interaction)
                    .clickable(interaction, indication = null, onClickLabel = stringResource(R.string.misc_open_title, person.name)) { onOpenPerson(person.id) }
                    .semantics(mergeDescendants = true) {}
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(104.dp).clip(shapes[index % shapes.size]).background(MaterialTheme.colorScheme.secondaryContainer)
                ) {
                    if (person.profilePath == null) {
                        Text(
                            person.name.split(' ').mapNotNull { it.firstOrNull()?.uppercase() }.take(2).joinToString(""),
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Black,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                    AsyncImage(
                        model = TmdbImages.url("w185", person.profilePath),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        // Faces sit in the upper part of a portrait.
                        alignment = Alignment.TopCenter,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                Text(
                    person.name,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 8.dp)
                )
                person.role?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun TrailerRail(trailers: List<VideoDto>, onPlay: (VideoDto) -> Unit) {
    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        items(trailers, key = { it.id }) { video ->
            val interaction = remember { MutableInteractionSource() }
            Column(
                Modifier
                    .width(264.dp)
                    .squish(interaction)
                    .clickable(interaction, indication = null, onClickLabel = stringResource(R.string.trailer_play, video.name)) { onPlay(video) }
            ) {
                Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(28.dp)).background(MaterialTheme.colorScheme.surfaceContainerHighest)) {
                    AsyncImage(
                        model = "https://img.youtube.com/vi/${video.key}/hqdefault.jpg",
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    Surface(
                        shape = MaterialShapes.Cookie9Sided.toShape(),
                        color = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.align(Alignment.Center).size(56.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) { Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(30.dp)) }
                    }
                }
                Text(
                    video.name,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 8.dp, start = 8.dp, end = 8.dp)
                )
            }
        }
    }
}

@Composable
private fun RecommendationRail(items: List<AnimeDto>, defaultMediaType: String, row: String, onOpen: (Int, String) -> Unit) {
    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        items(items.distinctTitles(defaultMediaType), key = { it.listKey(defaultMediaType) }) { item ->
            val type = item.mediaType?.takeIf { it == "movie" || it == "tv" } ?: defaultMediaType
            PosterCard(
                mediaType = type,
                id = item.id,
                title = item.name,
                posterPath = item.posterPath,
                backdropPath = item.backdropPath,
                row = row,
                onOpen = { onOpen(item.id, type) },
                modifier = Modifier.width(132.dp)
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun InfoList(details: AnimeDetailsDto, isMovie: Boolean) {
    val uriHandler = LocalUriHandler.current
    val statusLabel = stringResource(R.string.st_status)
    val firstAiredLabel = stringResource(R.string.details_first_aired)
    val originalTitleLabel = stringResource(R.string.details_original_title)
    val languageLabel = stringResource(R.string.details_language)
    val rows = buildList {
        // A film that is out needs no status; the date says it.
        if (!isMovie) details.friendlyStatus()?.let { add(statusLabel to it) }
        details.date.takeIf { it.isNotBlank() }?.let {
            add((if (isMovie) stringResource(R.string.info_released) else firstAiredLabel) to formatDate(it, "d MMMM yyyy"))
        }
        details.nativeTitle?.let { add(originalTitleLabel to it) }
        details.originalLanguage?.let { code ->
            val name = Locale.forLanguageTag(code).getDisplayLanguage(Locale.getDefault()).ifBlank { code }
            add(languageLabel to name)
        }
        details.networks?.takeIf { it.isNotEmpty() }?.let { add(stringResource(R.string.info_network) to it.joinToString { n -> n.name }) }
        details.productionCompanies?.takeIf { it.isNotEmpty() }?.let {
            add(stringResource(R.string.info_studios) to it.take(3).joinToString { c -> c.name })
        }
    }
    Column(
        modifier = Modifier.padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)
    ) {
        rows.forEachIndexed { index, (label, value) ->
            // Read-only rows: the non-clickable item. A disabled clickable one renders its text greyed out.
            SegmentedListItem(
                shapes = ListItemDefaults.segmentedShapes(index = index, count = rows.size + if (details.homepage.isNullOrBlank()) 0 else 1),
                colors = ListItemDefaults.segmentedColors(),
                supportingContent = { Text(value) }
            ) {
                Text(label, fontWeight = FontWeight.SemiBold)
            }
        }
        details.homepage?.takeIf { it.isNotBlank() }?.let { homepage ->
            SegmentedListItem(
                onClick = { uriHandler.openUri(homepage) },
                shapes = ListItemDefaults.segmentedShapes(index = rows.size, count = rows.size + 1),
                colors = ListItemDefaults.segmentedColors(),
                trailingContent = { Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null) }
            ) {
                Text(stringResource(R.string.details_official_website), fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun DetailsError(onRetry: () -> Unit, modifier: Modifier = Modifier) {
    LibraryEmptyState(
        icon = Icons.Default.CloudOff,
        title = stringResource(R.string.details_error_title),
        body = stringResource(R.string.details_error_body),
        modifier = modifier,
        action = {
            Button(onClick = onRetry, shapes = ButtonDefaults.shapes(), modifier = Modifier.heightIn(min = 56.dp)) {
                Text(stringResource(R.string.action_try_again), style = MaterialTheme.typography.titleMedium)
            }
        }
    )
}

// endregion

// region Helpers

private fun AnimeDetailsDto.firstPlayableSeason(): Int =
    seasons?.filter { it.seasonNumber > 0 && it.episodeCount > 0 }?.minByOrNull { it.seasonNumber }?.seasonNumber
        ?: seasons?.firstOrNull()?.seasonNumber
        ?: 1

/** Movies download through the same path as episodes, as season 1 episode 1. */
private fun AnimeDetailsDto.asMovieEpisode() = EpisodeDto(
    id = id,
    name = name,
    overview = overview,
    voteAverage = voteAverage,
    voteCount = voteCount ?: 0,
    airDate = date,
    episodeNumber = 1,
    seasonNumber = 1,
    stillPath = backdropPath,
    productionCode = "",
    runtime = runtime,
    showId = id
)

internal fun EpisodeDto.isReleased(): Boolean {
    val date = airDate?.takeIf { it.isNotBlank() } ?: return true
    return runCatching { !LocalDate.parse(date).isAfter(LocalDate.now()) }.getOrDefault(true)
}

internal fun formatDate(isoDate: String, pattern: String): String =
    runCatching { LocalDate.parse(isoDate).format(DateTimeFormatter.ofPattern(pattern, Locale.getDefault())) }
        .getOrDefault(isoDate)

/** "Today", "Tomorrow", "Friday", then the date. */
@Composable
internal fun friendlyDate(isoDate: String): String {
    val date = runCatching { LocalDate.parse(isoDate) }.getOrNull() ?: return isoDate
    return when (ChronoUnit.DAYS.between(LocalDate.now(), date)) {
        0L -> stringResource(R.string.hi_today)
        1L -> stringResource(R.string.day_tomorrow)
        in 2L..6L -> date.format(DateTimeFormatter.ofPattern("EEEE", Locale.getDefault()))
        else -> date.format(DateTimeFormatter.ofPattern(if (date.year == LocalDate.now().year) "d MMMM" else "d MMMM yyyy", Locale.getDefault()))
    }
}

@Composable
internal fun formatRuntime(minutes: Int): String =
    if (minutes >= 60) stringResource(R.string.misc_duration_hm, minutes / 60, minutes % 60)
    else stringResource(R.string.misc_duration_m, minutes)

// endregion

/** Shown when nothing is known yet, as when a link opens the app. */
@Composable
private fun DetailsSkeleton() {
    Column(Modifier.fillMaxSize()) {
        SkeletonBox(Modifier.fillMaxWidth().height(detailsHeroHeight), shape = RoundedCornerShape(bottomStart = 40.dp, bottomEnd = 40.dp))
        DetailsBodySkeleton()
    }
}

/** The Play button, the four actions and the text, in their places. */
@Composable
private fun DetailsBodySkeleton() {
    Column(Modifier.widthIn(max = 720.dp).padding(horizontal = 16.dp, vertical = 8.dp)) {
        SkeletonBox(Modifier.fillMaxWidth().height(80.dp), shape = CircleShape)
        Row(horizontalArrangement = Arrangement.SpaceEvenly, modifier = Modifier.fillMaxWidth().padding(top = 22.dp)) {
            repeat(4) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    SkeletonBox(Modifier.size(60.dp), shape = CircleShape)
                    SkeletonBox(Modifier.padding(top = 10.dp).size(width = 48.dp, height = 12.dp), shape = CircleShape)
                }
            }
        }
        repeat(4) { line ->
            SkeletonBox(Modifier.padding(top = if (line == 0) 32.dp else 12.dp).fillMaxWidth(if (line == 3) 0.55f else 1f).height(14.dp), shape = CircleShape)
        }
    }
}

/** From here Details uses the backdrop hero; below it, the phone layout. */
private val WIDE_MIN_WIDTH = 600.dp

/** Episode cards go two to a row from here. */
private val TWO_COLUMN_EPISODES_MIN_WIDTH = 900.dp
