package com.ivor.openstream.presentation.player

import com.ivor.openstream.data.streaming.StreamProbe
import com.ivor.openstream.presentation.player.session.PlaybackHandoff
import com.ivor.openstream.presentation.player.session.StreamConnection
import com.ivor.openstream.data.streaming.ProbeVerdict
import com.ivor.openstream.data.streaming.DeadStreamLinks
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.sync.withPermit
import com.ivor.openstream.data.local.entity.LOCAL_MEDIA_TYPE
import com.ivor.openstream.data.local.entity.LocalMediaEntity
import com.ivor.openstream.data.repository.LocalMediaRepository

import android.content.Context
import android.net.Uri
import com.ivor.openstream.data.playback.ExternalPlayer
import com.ivor.openstream.data.playback.ExternalPlayerRequest
import com.ivor.openstream.data.playback.ExternalSubtitle
import com.ivor.openstream.R
import com.ivor.openstream.data.local.entity.CustomListItemEntity
import com.ivor.openstream.data.local.dao.CustomListSummary
import com.ivor.openstream.data.repository.CustomListRepository
import android.content.SharedPreferences
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ivor.openstream.data.local.entity.DownloadEntity
import com.ivor.openstream.domain.repository.SubtitleRepository
import com.ivor.openstream.data.remote.TmdbApi
import com.ivor.openstream.data.images.ArtworkPrefetcher
import com.ivor.openstream.data.images.TmdbImages
import com.ivor.openstream.data.playback.StreamDataGuard
import com.ivor.openstream.data.remote.model.AnimeDetailsDto
import com.ivor.openstream.data.remote.model.EpisodeDto
import com.ivor.openstream.data.remote.model.SubtitleDto
import com.ivor.openstream.data.remote.model.toAnimeDto
import com.ivor.openstream.data.streaming.ServerChoice
import com.ivor.openstream.domain.model.DownloadTarget
import com.ivor.openstream.domain.model.MediaIdentity
import com.ivor.openstream.domain.model.VideoServer
import com.ivor.openstream.domain.model.WatchProgress
import com.ivor.openstream.domain.repository.AnimeRepository
import com.ivor.openstream.domain.repository.DownloadRepository
import com.ivor.openstream.domain.repository.StreamingRepository
import com.ivor.openstream.domain.repository.WatchProgressRepository
import com.ivor.openstream.domain.repository.WatchLaterRepository
import com.ivor.openstream.data.local.entity.WatchLaterEntity
import kotlinx.coroutines.flow.map
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.LocalDate
import androidx.media3.common.PlaybackException
import androidx.media3.exoplayer.ExoPlayer
import com.ivor.openstream.presentation.player.session.NowPlaying
import com.ivor.openstream.presentation.player.session.PlaybackSession
import io.github.ivorisnoob.smoothmotion.media3.SmoothMotion
import com.ivor.openstream.data.settings.AppSettings
import com.ivor.openstream.domain.model.SkipSegment
import com.ivor.openstream.data.repository.SkipTimesRepository
import com.ivor.openstream.data.settings.AppSettingsStore
import com.ivor.openstream.data.settings.VideoShaderCustomization
import com.ivor.openstream.data.subtitles.SavedSubtitleRepository
import com.ivor.openstream.data.subtitles.SubtitleFetcher
import com.ivor.openstream.presentation.player.session.SleepTimer
import com.ivor.openstream.presentation.player.session.CastAudioOption
import com.ivor.openstream.presentation.player.session.CastError
import com.ivor.openstream.presentation.player.session.CastStatus
import com.ivor.openstream.presentation.player.session.CastSubtitleOption
import com.ivor.openstream.presentation.player.session.CastStreamOptions
import com.ivor.openstream.presentation.player.session.CastSubtitles
import com.ivor.openstream.presentation.player.components.SUBTITLES_OFF
import com.ivor.openstream.data.settings.CaptionStyleSettings
import com.ivor.openstream.data.settings.PlayerPreferences
import androidx.media3.common.Player
import androidx.mediarouter.media.MediaRouteSelector
import javax.inject.Inject

private const val MAX_AUTOMATIC_FAILOVERS = 3
/** How many of the next episode's links are checked ahead of time; each costs a request or three. */
private const val WARM_PROBED_SERVERS = 3
private const val STREAM_REFRESH_AGE_MS = 6 * 60 * 60 * 1_000L
/** Episode stills preloaded behind the player, so the Up Next card and panel have them ready. */
private const val UP_NEXT_PRELOAD_EPISODES = 3

/** The episode playback continues with, possibly the first episode of the next season. */
data class NextEpisodeTarget(
    val season: Int,
    val episode: Int,
    val title: String?,
    val stillPath: String?
)

sealed interface ServersState {
    data object Idle : ServersState

    data class Resolving(
        val servers: List<VideoServer>,
        val activeId: String?,
        val completedProviders: Int,
        val totalProviders: Int,
        val failedProviders: List<String>
    ) : ServersState

    data class Ready(
        val servers: List<VideoServer>,
        val activeId: String?,
        val failedProviders: List<String>
    ) : ServersState

    data class Empty(val failedProviders: List<String>) : ServersState
}

@HiltViewModel
class PlayerViewModel @Inject constructor(
    private val tmdbApi: TmdbApi,
    private val subtitleRepository: SubtitleRepository,
    private val animeRepository: AnimeRepository,
    private val streamingRepository: StreamingRepository,
    private val downloadRepository: DownloadRepository,
    private val watchProgressRepository: WatchProgressRepository,
    private val watchLaterRepository: WatchLaterRepository,
    private val listRepository: CustomListRepository,
    private val sharedPreferences: SharedPreferences,
    private val playerPreferences: PlayerPreferences,
    private val json: Json,
    private val playbackSession: PlaybackSession,
    private val appSettingsStore: AppSettingsStore,
    private val skipTimesRepository: SkipTimesRepository,    private val subtitleFetcher: SubtitleFetcher,
    private val savedSubtitleRepository: SavedSubtitleRepository,
    private val artworkPrefetcher: ArtworkPrefetcher,
    @ApplicationContext private val context: Context,
    private val streamDataGuard: StreamDataGuard,
    private val localMediaRepository: LocalMediaRepository,
    private val streamProbe: StreamProbe,
    private val deadLinks: DeadStreamLinks,
    private val handoff: PlaybackHandoff
) : ViewModel() {
    /** A sideloaded subtitle's text, downloaded and unwrapped by the data layer. */
    suspend fun loadSubtitleText(url: String, headers: Map<String, String>, language: String?): String =
        subtitleFetcher.fetchText(url, headers, language)

    /** Intro/recap/credits times for the current anime episode; empty when unknown. */
    private val _skipSegments = MutableStateFlow<List<SkipSegment>>(emptyList())
    val skipSegments: StateFlow<List<SkipSegment>> = _skipSegments.asStateFlow()

    /** Seek step, default speed and auto-play from Settings. */
    val appSettings: StateFlow<AppSettings> = appSettingsStore.settings

    /** The app-wide player; the screen attaches to it rather than owning one. */
    val player: ExoPlayer get() = playbackSession.player

    /** Changes when [player] is replaced; the video view is keyed on it. */
    val nativeHdr = playbackSession.nativeHdr

    val playerGeneration: StateFlow<Int> = playbackSession.playerGeneration

    /** Whether the stream is being reconnected, or the phone has no network to reconnect with. */
    val connection: StateFlow<StreamConnection> = playbackSession.connection
    val smoothMotion: SmoothMotion? get() = playbackSession.smoothMotion

    fun setSmoothMotionEnabled(enabled: Boolean) = appSettingsStore.setSmoothMotionEnabled(enabled)
    fun setSmoothMotionMaxFps(maxFps: Int) = appSettingsStore.setSmoothMotionMaxFps(maxFps)
    fun setVolumeBoostPercent(percent: Int) = appSettingsStore.setVolumeBoostPercent(percent)

    /** The look the video picture is drawn in, as the player's effect graph is reading it. */
    val videoShaders: StateFlow<VideoShaderCustomization> = playbackSession.videoShaders

    /** A slider mid-drag: on the picture at once, stored when the finger lifts. */
    fun previewVideoShaders(settings: VideoShaderCustomization) =
        playbackSession.previewVideoShaders(settings)

    /**
     * Stores a look chosen in the player and puts it on the picture now. A player built while
     * shaders were off has no shader stage, so it is swapped for one that has, at the same spot.
     */
    fun setVideoShaders(settings: VideoShaderCustomization) {
        playbackSession.setVideoShaders(settings)
        // Not for "no look": swapping the player would reload the stream to show nothing new.
        if (settings.isEffectActive) playbackSession.addShaderStageNow()
    }

    /** True while the controls' quick toggle has the look off the picture, for comparison. */
    val videoShaderHidden: StateFlow<Boolean> = playbackSession.videoShaderHidden

    fun setVideoShaderHidden(hidden: Boolean) = playbackSession.setVideoShaderHidden(hidden)

    /**
     * Pauses playback and hands the playing stream to another player app (VLC, mpv, MX Player,
     * Just Player, Nova) through the system chooser. Only for streams: a download lives in this
     * app's cache, which other apps can't read. Returns false when nothing could be handed over.
     */
    fun openInExternalPlayer(context: Context): Boolean {
        val server = activeServer.value ?: return false
        val details = _mediaDetails.value
        val episode = _currentEpisode.value
        val title = when {
            details != null && episode != null && _mediaType.value != "movie" ->
                "${details.name} S${episode.seasonNumber}E${episode.episodeNumber}"
            else -> details?.name?.takeIf { it.isNotBlank() } ?: server.name
        }
        // The stream's own subtitles first; other apps can only open plain files on the web.
        val candidates = server.subtitles.map { it.url to it.label } +
            remoteSubtitles.value.map { it.url to (it.display ?: it.language ?: "Subtitle") }
        val subtitles = candidates
            .distinctBy { it.first }
            .filter { (url, _) -> ExternalPlayer.canOpenSubtitle(url) }
            .map { (url, name) -> ExternalSubtitle(uri = Uri.parse(url), name = name) }
        val request = ExternalPlayerRequest(
            mediaUri = Uri.parse(server.url),
            mimeType = if (server.isHls) "application/x-mpegURL" else "video/*",
            title = title,
            positionMs = player.currentPosition.coerceAtLeast(0L),
            headers = server.headers,
            subtitles = subtitles
        )
        val launched = ExternalPlayer.launch(context, request, context.getString(R.string.sheet_external_player))
        if (launched) player.pause()
        return launched
    }

    fun applyRequestHeaders(headers: Map<String, String>, streamUrl: String) =
        playbackSession.setRequestHeaders(headers, streamUrl)

    val sleepTimer: StateFlow<SleepTimer?> = playbackSession.sleepTimer

    /** Network guard state, so playback can warn and cap for metered connections. */
    fun shouldWarnBeforeStreaming(): Boolean = streamDataGuard.shouldWarn()

    fun markDataWarningAnswered() = streamDataGuard.markAsked()

    /** Applies a one-off quality cap for this playback, e.g. after the user chose to save data. */
    fun capVideoHeight(height: Int) = playbackSession.setSessionHeightCap(height)

    /** Turns the metered-stream prompt off for good, from the player's data warning. */
    fun setWarnBeforeMeteredStream(enabled: Boolean) = appSettingsStore.setWarnBeforeMeteredStream(enabled)

    fun setSleepTimer(timer: SleepTimer?) = playbackSession.setSleepTimer(timer)

    fun consumeEndedBySleepTimer(): Boolean = playbackSession.consumeEndedBySleepTimer()

    val castStatus: StateFlow<CastStatus> = playbackSession.castStatus
    val castError: StateFlow<CastError?> = playbackSession.castError
    val castLoading: StateFlow<Boolean> = playbackSession.castLoading
    val castSubtitles: StateFlow<CastSubtitles> = playbackSession.castSubtitles
    val castStreamOptions: StateFlow<CastStreamOptions> = playbackSession.castStreamOptions

    /** Plays on the TV while casting. */
    val castPlayer: Player? get() = playbackSession.castPlayer

    val castRouteSelector: MediaRouteSelector? get() = playbackSession.castRouteSelector

    fun stopCasting() = playbackSession.stopCasting()

    fun retryCast() = playbackSession.retryCast()

    /** Keeps the TV's subtitle list in step with what this screen found. */
    fun setCastSubtitleCandidates(subtitles: List<SubtitleDto>, preferredLanguage: String?) =
        playbackSession.setSubtitleCandidates(subtitles, preferredLanguage)

    /** Subtitle picked on the casting screen: shown on the TV and remembered like in the player. */
    fun selectCastSubtitle(option: CastSubtitleOption?) {
        playbackSession.selectCastSubtitle(option?.id)
        when {
            option == null -> setPreferredSubtitleLanguage(SUBTITLES_OFF)
            option.language != null -> setPreferredSubtitleLanguage(option.language)
        }
    }

    /** Quality picked on the casting screen (0 for automatic). */
    fun selectCastQuality(height: Int) = playbackSession.selectCastQuality(height)

    /** Audio picked on the casting screen: played on the TV and remembered like in the player. */
    fun selectCastAudio(option: CastAudioOption) {
        playbackSession.selectCastAudio(option.id)
        option.language?.let(::setPreferredAudioLanguage)
    }

    private val _mediaUri = MutableStateFlow<Pair<String, String?>?>(null)

    /** The screen reports what it handed to the player (stream URL, plus the download id offline). */
    fun onMediaLoaded(mediaUri: String, downloadId: String?) {
        _mediaUri.value = mediaUri to downloadId
    }

    /** A stream still playing from the mini player that this screen should continue, not reload. */
    private var adoptedServer: VideoServer? = null
    private var userChosenServerId: String? = null

    /** Set once the current stream has played; from then on a late answer never swaps servers. */
    private var playbackStarted = false


    // Kept in PlayerPreferences, shared with Settings, so a change made there shows here at once.
    val captionSettings: StateFlow<CaptionStyleSettings> = playerPreferences.captionStyle

    /** Audio language the user last picked (for example `en` for dubs); applied to new streams. */
    val preferredAudioLanguage: StateFlow<String?> = playerPreferences.audioLanguage

    fun setPreferredAudioLanguage(language: String?) = playerPreferences.setAudioLanguage(language)

    /**
     * Subtitle language the user last picked, [SUBTITLES_OFF] if they turned subtitles off, or
     * null if they never chose; applied to every new stream.
     */
    val preferredSubtitleLanguage: StateFlow<String?> = playerPreferences.subtitleLanguage

    fun setPreferredSubtitleLanguage(language: String) = playerPreferences.setSubtitleLanguage(language)

    private val _nextEpisodes = MutableStateFlow<List<EpisodeDto>>(emptyList())
    val nextEpisodes = _nextEpisodes.asStateFlow()

    /** Every episode of the season being watched, for the episode list under the player. */
    private val _seasonEpisodes = MutableStateFlow<List<EpisodeDto>>(emptyList())
    val seasonEpisodes: StateFlow<List<EpisodeDto>> = _seasonEpisodes.asStateFlow()

    /** (mediaType, tmdbId) of the title on screen; drives the per-title flows below. */
    private val _title = MutableStateFlow<Pair<String, Int>?>(null)

    @OptIn(ExperimentalCoroutinesApi::class)
    val episodeProgress: StateFlow<Map<Pair<Int, Int>, WatchProgress>> = _title
        .flatMapLatest { title ->
            title?.let { (type, id) ->
                watchProgressRepository.progressForTitle(type, id)
                    .map { rows -> rows.associateBy { it.season to it.episode } }
            } ?: flowOf(emptyMap())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    @OptIn(ExperimentalCoroutinesApi::class)
    val isSaved: StateFlow<Boolean> = _title
        .flatMapLatest { title -> title?.let { watchLaterRepository.isWatchLater(it.second) } ?: flowOf(false) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    fun toggleSaved() {
        val details = _mediaDetails.value ?: return
        viewModelScope.launch {
            if (isSaved.value) {
                watchLaterRepository.removeFromWatchLaterById(details.id)
            } else {
                watchLaterRepository.addToWatchLater(
                    WatchLaterEntity(
                        id = details.id,
                        title = details.name,
                        posterPath = details.posterPath,
                        mediaType = _mediaType.value,
                        voteAverage = details.voteAverage
                    )
                )
            }
        }
    }

    /** The user's lists, for the "Save to" sheet. */
    val lists: StateFlow<List<CustomListSummary>> = listRepository.summaries()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Lists the playing title is in. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val memberOf: StateFlow<Set<Long>> = _title
        .flatMapLatest { title -> title?.let { (type, id) -> listRepository.listIdsFor(type, id) } ?: flowOf(emptySet()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    fun setInList(listId: Long, add: Boolean) {
        val details = _mediaDetails.value ?: return
        viewModelScope.launch {
            if (add) listRepository.add(details.asListItem(listId)) else listRepository.remove(listId, _mediaType.value, details.id)
        }
    }

    /** Makes a list (or finds one with that name) and puts the playing title in it. */
    fun createListWithTitle(name: String) {
        val details = _mediaDetails.value ?: return
        if (name.isBlank()) return
        viewModelScope.launch {
            val listId = listRepository.create(name)
            listRepository.add(details.asListItem(listId))
        }
    }

    private fun AnimeDetailsDto.asListItem(listId: Long) = CustomListItemEntity(
        listId = listId,
        tmdbId = id,
        mediaType = _mediaType.value,
        title = name,
        posterPath = posterPath,
        voteAverage = voteAverage
    )

    private val _isLoadingEpisodes = MutableStateFlow(false)
    val isLoadingEpisodes = _isLoadingEpisodes.asStateFlow()

    private val _onlineSubtitles = MutableStateFlow<List<SubtitleDto>>(emptyList())

    /** Saved on the device for this episode, and the ids of the online entries they were saved from. */
    private val _savedSubtitles = MutableStateFlow<Pair<List<SubtitleDto>, Set<String>>>(emptyList<SubtitleDto>() to emptySet())

    /** Saved subtitles first (they work offline), then what the subtitle sites have. */
    val remoteSubtitles: StateFlow<List<SubtitleDto>> = combine(_savedSubtitles, _onlineSubtitles) { (saved, savedFrom), online ->
        saved + online.filterNot { it.id in savedFrom }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val _mediaDetails = MutableStateFlow<AnimeDetailsDto?>(null)
    val mediaDetails = _mediaDetails.asStateFlow()

    private val _currentEpisode = MutableStateFlow<EpisodeDto?>(null)
    val currentEpisode = _currentEpisode.asStateFlow()

    private val _serversState = MutableStateFlow<ServersState>(ServersState.Idle)
    val serversState: StateFlow<ServersState> = _serversState.asStateFlow()

    private val _activeServer = MutableStateFlow<VideoServer?>(null)
    val activeServer: StateFlow<VideoServer?> = _activeServer.asStateFlow()

    private val _playerEvents = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val playerEvents = _playerEvents.asSharedFlow()

    /** Null until the saved position is known, so playback never starts at 0 by mistake. */
    private val _startPositionMs = MutableStateFlow<Long?>(null)
    val startPositionMs: StateFlow<Long?> = _startPositionMs.asStateFlow()

    private val _nextEpisode = MutableStateFlow<NextEpisodeTarget?>(null)
    val nextEpisode: StateFlow<NextEpisodeTarget?> = _nextEpisode.asStateFlow()

    private val _mediaType = MutableStateFlow("tv")
    private var currentSeason = 1
    private var currentEpisodeNumber = 1
    private var currentIdentity: MediaIdentity? = null
    private var loadJob: Job? = null
    private var resolutionJob: Job? = null
    private val failedServerIds = linkedSetOf<String>()
    private var automaticFailovers = 0
    /** What was playing before servers began to fail: its stand-ins should speak the same. */
    private var audioToKeep: VideoServer? = null
    /** The server [checkFirstPick] last checked, so one pick is probed once. */
    private var probedFirstPickId: String? = null
    private var backupSourcesSearched = false

    @OptIn(ExperimentalCoroutinesApi::class)
    val currentDownload: StateFlow<DownloadEntity?> = combine(
        _mediaDetails,
        _currentEpisode,
        _mediaType
    ) { details, episode, type ->
        Triple(details, episode, type)
    }.flatMapLatest { (details, episode, type) ->
        if (details == null || (type == "tv" && episode == null)) {
            flowOf(null)
        } else {
            downloadRepository.getDownloadByContent(
                tmdbId = details.id,
                season = if (type == "movie") 1 else episode?.seasonNumber ?: 1,
                episode = if (type == "movie") 1 else episode?.episodeNumber ?: 1,
                mediaType = type
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun updateCaptionSettings(settings: CaptionStyleSettings) = playerPreferences.setCaptionStyle(settings)

    suspend fun getLocalMedia(id: Long): LocalMediaEntity? =
        localMediaRepository.getLocalMediaById(id)

    fun loadLocalMedia(id: Long) {
        loadJob?.cancel()
        resolutionJob?.cancel()
        handoff.cancel()
        stopOtherTitle(LOCAL_MEDIA_TYPE, id.toInt(), season = 1, episode = 1)
        _mediaType.value = LOCAL_MEDIA_TYPE
        currentSeason = 1
        currentEpisodeNumber = 1
        viewModelScope.launch {
            val item = localMediaRepository.getLocalMediaById(id) ?: return@launch
            _mediaDetails.value = AnimeDetailsDto(
                id = item.id.toInt(),
                movieTitle = item.displayName,
                overview = "",
                posterPath = null,
                backdropPath = null,
                voteAverage = 0.0
            )
            onMediaLoaded(item.uri, null)
        }
    }

    suspend fun getPlaybackUri(downloadId: String): String? =
        downloadRepository.getPlaybackUri(downloadId)

    suspend fun getPlaybackMimeType(downloadId: String): String? =
        downloadRepository.getPlaybackMimeType(downloadId)

    fun removeDownload(downloadId: String) {
        viewModelScope.launch { downloadRepository.removeDownload(downloadId) }
    }

    fun downloadVideo(server: VideoServer) {
        viewModelScope.launch {
            val details = _mediaDetails.value ?: return@launch
            val currentServer = if (System.currentTimeMillis() - server.resolvedAt > STREAM_REFRESH_AGE_MS) {
                streamingRepository.refreshServer(server).getOrElse {
                    _playerEvents.tryEmit(context.getString(R.string.player_server_expired))
                    return@launch
                }
            } else {
                server
            }
            val episode = _currentEpisode.value
            val isMovie = _mediaType.value == "movie"
            runCatching {
                downloadRepository.download(
                    server = currentServer,
                    target = DownloadTarget(
                        tmdbId = details.id,
                        mediaType = _mediaType.value,
                        season = currentSeason,
                        episode = currentEpisodeNumber,
                        showTitle = details.name,
                        episodeTitle = episode?.name.takeUnless { isMovie },
                        posterPath = details.posterPath,
                        stillPath = episode?.stillPath ?: details.backdropPath,
                        year = details.date.take(4).toIntOrNull()
                    )
                )
            }.onSuccess {
                _playerEvents.tryEmit(context.getString(R.string.er_download_started))
            }.onFailure {
                _playerEvents.tryEmit(it.message ?: context.getString(R.string.dl_could_not_start))
            }
        }
    }

    // Declared after every state flow it reads, so they are initialised when this runs.
    init {
        handoff.screenOpened()
        viewModelScope.launch {
            combine(_mediaDetails, _currentEpisode, _nextEpisode, _activeServer, _mediaUri) { details, episode, next, server, media ->
                if (details == null || media == null) return@combine null
                NowPlaying(
                    mediaType = _mediaType.value,
                    tmdbId = details.id,
                    season = currentSeason,
                    episode = currentEpisodeNumber,
                    downloadId = media.second,
                    mediaUri = media.first,
                    title = details.name,
                    episodeTitle = episode?.name.takeUnless { _mediaType.value == "movie" },
                    posterPath = details.posterPath,
                    backdropPath = details.backdropPath,
                    stillPath = episode?.stillPath,
                    next = next,
                    server = server,
                    startPositionMs = _startPositionMs.value ?: 0L
                )
            }.collect { nowPlaying -> nowPlaying?.let(playbackSession::update) }
        }
    }

    /**
     * Opening something other than what is playing: stop the old title now (its progress is
     * saved) instead of letting its audio run on until the new one finds a source. The same
     * episode reopened from the mini player is left alone so it carries on where it is.
     */
    private fun stopOtherTitle(mediaType: String, tmdbId: Int, season: Int, episode: Int) {
        val playing = playbackSession.nowPlaying.value ?: return
        if (playing.matches(mediaType, tmdbId, season, episode)) return
        playbackSession.stop(keepSleepTimer = true)
    }

    fun loadSeasonDetails(
        mediaType: String,
        tmdbId: Int,
        seasonNumber: Int,
        currentEpisodeNumber: Int,
        resolveStreams: Boolean = true
    ) {
        loadJob?.cancel()
        resolutionJob?.cancel()
        _mediaType.value = mediaType
        currentSeason = seasonNumber
        this.currentEpisodeNumber = currentEpisodeNumber
        currentIdentity = null
        _mediaUri.value = null
        _startPositionMs.value = null
        _nextEpisode.value = null
        _mediaDetails.value = null
        _currentEpisode.value = null
        _onlineSubtitles.value = emptyList()
        _savedSubtitles.value = emptyList<SubtitleDto>() to emptySet()
        _skipSegments.value = emptyList()
        _nextEpisodes.value = emptyList()
        _seasonEpisodes.value = emptyList()
        _title.value = mediaType to tmdbId
        _serversState.value = ServersState.Idle
        _activeServer.value = null
        failedServerIds.clear()
        probedFirstPickId = null
        automaticFailovers = 0
        backupSourcesSearched = false
        switchedFrom = null
        audioToKeep = null

        // This screen owns the search again; a stream the handoff already started is continued
        // below like any other in the mini player.
        handoff.cancel()
        val continuing = playbackSession.nowPlaying.value
            ?.takeIf { it.matches(mediaType, tmdbId, seasonNumber, currentEpisodeNumber) }
        if (continuing == null) stopOtherTitle(mediaType, tmdbId, seasonNumber, currentEpisodeNumber)
        adoptedServer = continuing?.server?.takeIf { continuing.downloadId == null }
        userChosenServerId = adoptedServer?.id
        playbackStarted = adoptedServer != null
        adoptedServer?.let { _activeServer.value = it }

        loadJob = viewModelScope.launch {
            launch {
                _startPositionMs.value = if (continuing != null) {
                    playbackSession.currentPositionMs()
                } else {
                    watchProgressRepository.get(mediaType, tmdbId, seasonNumber, currentEpisodeNumber)
                        ?.resumePositionMs ?: 0L
                }
            }

            launch {
                // The richer lookup brings recommendations for the "More like this" row.
                val detailsResult = animeRepository.getMediaDetails(tmdbId, mediaType)
                detailsResult.onSuccess { details ->
                    _mediaDetails.value = details
                    animeRepository.addToWatchHistory(details.toAnimeDto(mediaType))
                    val identity = MediaIdentity(
                        tmdbId = tmdbId,
                        tmdbType = mediaType,
                        title = details.name,
                        season = seasonNumber,
                        episode = currentEpisodeNumber,
                        year = details.date.take(4).toIntOrNull()
                    )
                    currentIdentity = identity
                    if (resolveStreams) startResolution(identity)
                    if (details.isAnime()) {
                        launch { loadSkipSegments(details, mediaType, seasonNumber, currentEpisodeNumber) }
                    }
                }.onFailure {
                    if (resolveStreams) _serversState.value = ServersState.Empty(emptyList())
                }
            }

            launch {
                if (mediaType == "movie") {
                    _nextEpisodes.value = emptyList()
                    _currentEpisode.value = null
                    return@launch
                }
                _isLoadingEpisodes.value = true
                var nextTarget: NextEpisodeTarget? = null
                runCatching { tmdbApi.getSeasonDetails(tmdbId, seasonNumber) }
                    .onSuccess { seasonDetails ->
                        _seasonEpisodes.value = seasonDetails.episodes
                        _currentEpisode.value = seasonDetails.episodes
                            .find { it.episodeNumber == currentEpisodeNumber }
                        _nextEpisodes.value = seasonDetails.episodes
                            .filter { it.episodeNumber > currentEpisodeNumber }
                        nextTarget = findNextEpisode(
                            tmdbId = tmdbId,
                            seasonNumber = seasonNumber,
                            remaining = _nextEpisodes.value
                        )
                    }
                _isLoadingEpisodes.value = false
                val target = nextTarget
                if (target != null) {
                    _nextEpisode.value = target
                    // After the list is shown: offline, the next season's request only times out.
                    warmUpNext(target, seasonNumber, tmdbId)
                }
            }

            launch {
                savedSubtitleRepository.observe(mediaType, tmdbId, seasonNumber, currentEpisodeNumber).collect { saved ->
                    _savedSubtitles.value = saved.map {
                        savedSubtitleRepository.toSubtitleDto(mediaType, tmdbId, seasonNumber, currentEpisodeNumber, it)
                    } to saved.mapNotNullTo(HashSet()) { it.originId }
                }
            }

            launch {
                _onlineSubtitles.value = subtitleRepository.search(
                    MediaIdentity(
                        tmdbId = tmdbId,
                        tmdbType = mediaType,
                        title = "",
                        season = seasonNumber,
                        episode = currentEpisodeNumber
                    )
                )
            }
        }
    }

    private suspend fun loadSkipSegments(details: AnimeDetailsDto, mediaType: String, season: Int, episode: Int) {
        val isMovie = mediaType == "movie"
        // Later seasons are separate AniSkip/MAL entries, told apart by the year they started.
        val seasonYear = if (isMovie || season <= 1) {
            null
        } else {
            details.seasons?.firstOrNull { it.seasonNumber == season }?.airDate?.take(4)?.toIntOrNull()
        }
        val identity = MediaIdentity(
            tmdbId = details.id,
            tmdbType = mediaType,
            title = details.name,
            season = season,
            episode = episode
        )
        _skipSegments.value = skipTimesRepository.segmentsFor(identity, seasonYear)
    }

    private suspend fun findNextEpisode(
        tmdbId: Int,
        seasonNumber: Int,
        remaining: List<EpisodeDto>
    ): NextEpisodeTarget? {
        remaining.firstOrNull { isReleased(it.airDate) }?.let { episode ->
            return NextEpisodeTarget(seasonNumber, episode.episodeNumber, episode.name, episode.stillPath)
        }
        // The season is over (or the rest is unreleased): continue with the next real season.
        val seasons = _mediaDetails.value?.seasons
            ?: animeRepository.getAnimeDetails(tmdbId).getOrNull()?.seasons
            ?: return null
        val nextSeason = seasons
            .filter { it.seasonNumber > seasonNumber && it.episodeCount > 0 }
            .minByOrNull { it.seasonNumber }
            ?: return null
        if (!isReleased(nextSeason.airDate)) return null
        return NextEpisodeTarget(nextSeason.seasonNumber, 1, null, null)
    }

    private fun isReleased(airDate: String?): Boolean {
        if (airDate.isNullOrBlank()) return true
        return runCatching { !LocalDate.parse(airDate).isAfter(LocalDate.now()) }.getOrDefault(true)
    }

    /**
     * Pre-warms what Up Next will need the moment it counts down, while this episode still plays.
     * The stills of the episodes ahead go into Coil's disk cache in the background, and when the
     * target is in the next season ([findNextEpisode] hands that back without a name or still),
     * that season's page is fetched now so the switch lands on a complete card.
     */
    suspend fun warmNextEpisode(mediaType: String, id: Int, season: Int, episode: Int, next: NextEpisodeTarget) {
        while (true) {
            val identity = currentIdentity
            val playing = playbackSession.nowPlaying.value
            if (identity != null && playing?.matches(mediaType, id, season, episode) == true &&
                identity.tmdbId == id && identity.season == season && identity.episode == episode
            ) {
                val active = playbackSession.activePlayer
                val matchesItem = if (playbackSession.castStatus.value.isCasting) {
                    active.currentMediaItem?.mediaId == playing.key
                } else {
                    active.currentMediaItem?.localConfiguration?.uri == Uri.parse(playing.mediaUri)
                }
                val duration = active.duration
                if (matchesItem && active.isPlaying && duration > 0L &&
                    duration - active.currentPosition in 0L..300_000L
                ) {
                    // Use the same bounded, provider-aware cache as foreground resolution.
                    var found = emptyList<VideoServer>()
                    streamingRepository.resolveServers(
                        identity.copy(season = next.season, episode = next.episode),
                        includeFallbacks = false,
                        preferLastWorking = true
                    ).catch { error -> android.util.Log.w("PlayerViewModel", "Next episode lookup failed", error) }
                        .collect { progress -> found = progress.servers }
                    // A search proves a source produced a link, not that the link serves video.
                    // Check the ones the next episode would open on, now, while there is time,
                    // so the open after this one skips a dead link instead of failing on it.
                    checkLinks(found.take(WARM_PROBED_SERVERS))
                    return
                }
            }
            delay(2_000)
        }
    }

    /** Probes [servers], two at a time, and remembers the ones that answered dead. */
    private suspend fun checkLinks(servers: List<VideoServer>) = coroutineScope {
        val gate = kotlinx.coroutines.sync.Semaphore(2)
        servers.filterNot { deadLinks.isDead(it.url) }.map { server ->
            launch {
                gate.withPermit {
                    if (streamProbe.verdict(server) == ProbeVerdict.DEAD) deadLinks.markDead(server.url)
                }
            }
        }.joinAll()
    }

    /**
     * The first automatic pick for this load, checked while the player opens it. A link that
     * answers dead is skipped quietly, before ExoPlayer spends its own timeouts and retries on it
     * and the viewer sees "could not play, trying the next one". A slow answer changes nothing,
     * and nothing happens once playback has started or for a source the viewer picked.
     */
    private fun checkFirstPick(server: VideoServer) {
        if (server.id == probedFirstPickId) return
        probedFirstPickId = server.id
        // Server ids repeat between episodes; the answer only counts for the load that asked.
        val askedFor = currentIdentity
        viewModelScope.launch {
            if (streamProbe.verdict(server) != ProbeVerdict.DEAD) return@launch
            deadLinks.markDead(server.url)
            if (currentIdentity !== askedFor || playbackStarted || userChosenServerId != null ||
                _activeServer.value?.id != server.id
            ) return@launch
            failedServerIds += server.id
            val next = availableServers().firstOrNull { it.id !in failedServerIds }
            _activeServer.value = next
            setActiveId(next?.id)
            next?.let(::checkFirstPick)
        }
    }

    private suspend fun warmUpNext(target: NextEpisodeTarget, seasonNumber: Int, tmdbId: Int) {
        artworkPrefetcher.prefetch(
            _nextEpisodes.value.take(UP_NEXT_PRELOAD_EPISODES).map { TmdbImages.url("w300", it.stillPath) }
        )
        if (target.season == seasonNumber) return
        val first = runCatching { tmdbApi.getSeasonDetails(tmdbId, target.season) }
            .getOrNull()?.episodes?.firstOrNull { it.episodeNumber == target.episode } ?: return
        // A newer episode load owns the card by now; this fill-in is for the one that asked.
        if (_nextEpisode.value !== target) return
        _nextEpisode.value = target.copy(title = first.name, stillPath = first.stillPath)
        artworkPrefetcher.prefetch(listOf(TmdbImages.url("w300", first.stillPath)))
    }

    /** The stream the user switched away from; restored if their pick refuses to play. */
    private var switchedFrom: VideoServer? = null

    fun selectServer(serverId: String) {
        val server = availableServers().firstOrNull { it.id == serverId } ?: return
        userChosenServerId = serverId
        switchedFrom = _activeServer.value?.takeIf { it.id != serverId }
        failedServerIds.remove(serverId)
        audioToKeep = null
        automaticFailovers = 0
        _activeServer.value = server
        setActiveId(serverId)
        // Remembered as working only once it plays (onPlaybackReady).
        currentIdentity?.let { streamingRepository.rememberServer(it, server) }
    }

    /** A server that asks less of a slow connection than the one playing, in the same language. */
    fun lighterServer(): VideoServer? = _activeServer.value?.let { current ->
        ServerChoice.lighter(
            current,
            availableServers().filterNot { it.id in failedServerIds || deadLinks.isDead(it.url) }
        )
    }

    fun onPlaybackReady() {
        playbackStarted = true
        val identity = currentIdentity ?: return
        val server = _activeServer.value ?: return
        streamingRepository.rememberServer(identity, server)
        streamingRepository.rememberWorkingSource(identity, server)
    }

    fun onPlaybackError(error: PlaybackException? = null) {
        // A connection drop mid-episode: the session is reconnecting to this same stream.
        if (playbackSession.isRecoveringFromNetworkDrop) return
        val failed = _activeServer.value ?: return
        failedServerIds += failed.id
        deadLinks.markDead(failed.url)
        // Its links may have expired: the next open of this episode searches the sources again.
        currentIdentity?.let(streamingRepository::forgetResolvedServers)
        // A source the user picked by hand (often a dub) failed: go back to what was playing rather
        // than jumping to an arbitrary server. Some dub hosts lock links to Vidking's own servers.
        val previous = switchedFrom?.takeIf { it.id !in failedServerIds }
        switchedFrom = null
        if (previous != null) {
            _activeServer.value = previous
            setActiveId(previous.id)
            currentIdentity?.let { streamingRepository.rememberServer(it, previous) }
            val label = failed.audioLanguage?.let { "${failed.name} ($it)" } ?: failed.name
            _playerEvents.tryEmit(context.getString(R.string.details_failed_devices, label, previous.name))
            return
        }
        // Some sources only serve H.265, which older hardware cannot decode. Say so before failing
        // over, instead of leaving the user with a silent black screen.
        if (error != null && error.isUnsupportedVideoFormat()) {
            _playerEvents.tryEmit(context.getString(R.string.player_error_codec))
        }
        val wanted = audioToKeep ?: failed.also { audioToKeep = it }
        val next = ServerChoice.standIn(
            wanted,
            availableServers().filterNot { it.id in failedServerIds },
            isDead = { deadLinks.isDead(it.url) }
        )
        if (next != null && automaticFailovers < MAX_AUTOMATIC_FAILOVERS) {
            automaticFailovers++
            _activeServer.value = next
            setActiveId(next.id)
            _playerEvents.tryEmit(
                if (ServerChoice.audioFit(wanted, next) == ServerChoice.OTHER_AUDIO) {
                    context.getString(R.string.player_failed_other_language, next.name)
                } else {
                    context.getString(R.string.details_failed_trying_next, failed.name, next.name)
                }
            )
        } else if (!backupSourcesSearched && currentIdentity != null) {
            // Every direct link failed to play: widen the search to the backup sources once.
            backupSourcesSearched = true
            automaticFailovers = 0
            _activeServer.value = null
            _playerEvents.tryEmit(context.getString(R.string.details_failed_searching_backup, failed.name))
            startResolution(currentIdentity!!, includeFallbacks = true)
        } else {
            _activeServer.value = null
            setActiveId(null)
            _playerEvents.tryEmit(context.getString(R.string.player_no_healthy_action))
        }
    }

    fun retryResolution() {
        val identity = currentIdentity ?: return
        failedServerIds.clear()
        automaticFailovers = 0
        backupSourcesSearched = true
        _activeServer.value = null
        startResolution(identity, includeFallbacks = true)
    }

    private fun startResolution(identity: MediaIdentity, includeFallbacks: Boolean = false) {
        resolutionJob?.cancel()
        resolutionJob = viewModelScope.launch {
            // The automatic search asks the source that played this title last time first; a
            // widened search ("Find more", failover) goes to everything.
            streamingRepository.resolveServers(
                identity,
                includeFallbacks,
                preferLastWorking = !includeFallbacks
            ).catch { error ->
                // The search itself broke, as opposed to sources finding nothing. Say so through
                // the same state, so the screen offers a retry instead of spinning or crashing.
                android.util.Log.w("PlayerViewModel", "Source search failed", error)
                _serversState.value = ServersState.Empty(emptyList())
            }.collect { progress ->
                // The server the user picked (or last picked for this episode) wins when it shows
                // up, but only before playback starts: switching later would restart the video.
                val rememberedId = currentIdentity?.let { streamingRepository.getRememberedServerId(it) }
                val targetServerId = (userChosenServerId ?: rememberedId).takeUnless { playbackStarted }
                // Keep the stream the mini player is already playing at the top of the list.
                val candidates = adoptedServer?.let { adopted ->
                    listOf(adopted) + progress.servers.filterNot { it.id == adopted.id }
                } ?: progress.servers
                // Links that answered dead lately go last: still there if nothing else plays.
                val healthyServers = candidates.filterNot { it.id in failedServerIds }
                    .sortedWith(
                        compareBy(
                            { it.id != adoptedServer?.id && deadLinks.isDead(it.url) },
                            { server -> audioToKeep?.let { ServerChoice.audioFit(it, server) } ?: 0 }
                        )
                    )
                val active = healthyServers.firstOrNull { it.id == targetServerId }
                    ?: _activeServer.value?.takeIf { current -> healthyServers.any { it.id == current.id } }
                    ?: healthyServers.firstOrNull()
                _activeServer.value = active
                if (active != null && !playbackStarted && targetServerId == null && active.id != adoptedServer?.id) {
                    checkFirstPick(active)
                }

                _serversState.value = when {
                    progress.isComplete && healthyServers.isEmpty() ->
                        ServersState.Empty(progress.failedProviders)
                    progress.isComplete ->
                        ServersState.Ready(healthyServers, active?.id, progress.failedProviders)
                    else ->
                        ServersState.Resolving(
                            servers = healthyServers,
                            activeId = active?.id,
                            completedProviders = progress.completedProviders,
                            totalProviders = progress.totalProviders,
                            failedProviders = progress.failedProviders
                        )
                }
            }
        }
    }

    /**
     * The screen is going away. If this episode has not started playing, its search would die
     * with this view model and nothing would ever play; PlaybackHandoff carries it on instead,
     * from what was found so far, and the mini player shows it as "Finding a source".
     */
    override fun onCleared() {
        super.onCleared()
        // Another player screen is up (Next episode opens before this one closes): it owns playback.
        if (!handoff.screenClosed()) return
        val identity = currentIdentity ?: return
        val details = _mediaDetails.value ?: return
        if (playbackStarted || _mediaType.value == LOCAL_MEDIA_TYPE) return
        val searching = _serversState.value is ServersState.Resolving || _serversState.value is ServersState.Ready
        if (!searching) return
        val playing = playbackSession.nowPlaying.value
            ?.takeIf { it.matches(_mediaType.value, identity.tmdbId, currentSeason, currentEpisodeNumber) }
        // A download plays from the phone and never needed a search.
        if (playing?.downloadId != null) return
        val item = playing ?: NowPlaying(
            mediaType = _mediaType.value,
            tmdbId = details.id,
            season = currentSeason,
            episode = currentEpisodeNumber,
            downloadId = null,
            mediaUri = "",
            title = details.name,
            episodeTitle = _currentEpisode.value?.name.takeUnless { _mediaType.value == "movie" },
            posterPath = details.posterPath,
            backdropPath = details.backdropPath,
            stillPath = _currentEpisode.value?.stillPath,
            next = _nextEpisode.value,
            server = null,
            startPositionMs = _startPositionMs.value ?: 0L
        )
        handoff.takeOver(
            item = item,
            identity = identity,
            known = availableServers().filterNot { it.id in failedServerIds },
            failed = failedServerIds.toSet(),
            loading = playing?.server
        )
    }

    private fun availableServers(): List<VideoServer> = when (val state = _serversState.value) {
        is ServersState.Resolving -> state.servers
        is ServersState.Ready -> state.servers
        else -> emptyList()
    }

    private fun setActiveId(activeId: String?) {
        _serversState.value = when (val state = _serversState.value) {
            is ServersState.Resolving -> state.copy(activeId = activeId)
            is ServersState.Ready -> state.copy(activeId = activeId)
            else -> state
        }
    }
}

/** Japanese animation: the titles AniSkip can have times for. */
private fun AnimeDetailsDto.isAnime(): Boolean =
    genres.orEmpty().any { it.id == 16 } && originalLanguage.equals("ja", ignoreCase = true)

/** True for errors that mean the device cannot play the video the source handed over. */
private fun PlaybackException.isUnsupportedVideoFormat(): Boolean = when (errorCode) {
    PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
    PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
    PlaybackException.ERROR_CODE_DECODING_FAILED -> true
    else -> false
}
