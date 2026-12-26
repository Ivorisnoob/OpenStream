package com.ivor.openstream.presentation.search

import android.content.Context
import android.content.SharedPreferences
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ivor.openstream.R
import com.ivor.openstream.data.remote.model.AnimeDto
import com.ivor.openstream.data.settings.AppSettingsStore
import com.ivor.openstream.domain.matching.SpellingGuess
import com.ivor.openstream.domain.model.AnimeCatalog
import com.ivor.openstream.domain.model.BrowseGenre
import com.ivor.openstream.domain.model.GenreShelf
import com.ivor.openstream.domain.model.shelves
import com.ivor.openstream.domain.repository.AnimeRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import javax.inject.Inject

enum class SearchFilter(val label: String, @StringRes val labelRes: Int) {
    ALL("All", R.string.search_filter_all),
    MOVIES("Movies", R.string.search_filter_movies),
    SERIES("Series", R.string.search_filter_series),
    ANIME("Anime", R.string.search_filter_anime)
}

enum class SortOption(val label: String, @StringRes val labelRes: Int, val apiValue: String) {
    BEST_MATCH("Best match", R.string.search_sort_best, "relevance"),
    POPULAR("Popular", R.string.search_sort_popular, "popularity.desc"),
    TOP_RATED("Top rated", R.string.search_sort_rated, "vote_average.desc"),
    NEWEST("Newest", R.string.search_sort_newest, "first_air_date.desc")
}

enum class YearRange(val label: String, @StringRes val labelRes: Int?, val years: IntRange?) {
    ANY("Any", R.string.st_any, null),
    Y2020S("2020s", null, 2020..2029),
    Y2010S("2010s", null, 2010..2019),
    Y2000S("2000s", null, 2000..2009),
    Y1990S("1990s", null, 1990..1999),
    OLDER("Older", R.string.search_year_older, 0..1989)
}

enum class MinRating(val label: String, @StringRes val labelRes: Int?, val minimum: Double) {
    ANY("Any", R.string.st_any, 0.0),
    SIX("6+", null, 6.0),
    SEVEN("7+", null, 7.0),
    EIGHT("8+", null, 8.0)
}

/** Original languages offered as filters, as TMDB's ISO 639-1 codes. */
val FILTER_LANGUAGES = listOf(
    "en" to "English",
    "ja" to "Japanese",
    "ko" to "Korean",
    "hi" to "Hindi",
    "zh" to "Chinese",
    "es" to "Spanish",
    "fr" to "French",
    "ta" to "Tamil",
    "te" to "Telugu",
    "de" to "German"
)

/**
 * Year, rating and language. TMDB's search endpoints can't filter on these, so they apply to the
 * results on the device (and more pages are fetched when they leave too few).
 */
data class ResultFilters(
    val year: YearRange = YearRange.ANY,
    val minRating: MinRating = MinRating.ANY,
    val language: String? = null
) {
    val activeCount: Int
        get() = listOf(year != YearRange.ANY, minRating != MinRating.ANY, language != null).count { it }

    fun matches(item: AnimeDto): Boolean {
        year.years?.let { range ->
            val itemYear = item.date.take(4).toIntOrNull() ?: return false
            if (itemYear !in range) return false
        }
        if (minRating != MinRating.ANY && (item.voteAverage ?: 0.0) < minRating.minimum) return false
        if (language != null && !item.originalLanguage.equals(language, ignoreCase = true)) return false
        return true
    }
}

/** A title someone opened from a search, and what they had typed to find it. */
@Serializable
data class OpenedTitle(
    val id: Int,
    val mediaType: String,
    val name: String,
    val posterPath: String? = null,
    val backdropPath: String? = null,
    val query: String = ""
)

/** What someone may have meant by a [query] that found nothing. [sure] is worth asking about by name. */
data class SearchGuess(val query: String, val sure: AnimeDto? = null, val titles: List<AnimeDto> = emptyList())

data class SearchUiState(
    val query: String = "",
    val genre: BrowseGenre? = null,
    val recent: List<String> = emptyList(),
    val opened: List<OpenedTitle> = emptyList(),
    val trending: List<AnimeDto> = emptyList(),
    val results: List<AnimeDto> = emptyList(),
    val filter: SearchFilter = SearchFilter.ALL,
    val sort: SortOption = SortOption.BEST_MATCH,
    val filters: ResultFilters = ResultFilters(),
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val endReached: Boolean = false,
    val error: String? = null,
    /** What [results] are the answer to; it trails behind [query] while someone types. */
    val answered: String? = null,
    /** The title a genre's page opens with. It stays when the titles below are sorted another way. */
    val cover: AnimeDto? = null
) {
    /** Searches that never led to a title. The others are remembered by the title's poster. */
    val recentWords: List<String> get() = recent.filter { words -> opened.none { it.query.equals(words, ignoreCase = true) } }

    /** Nothing typed and no genre picked: show recent searches, trending and genres. */
    val isBrowsing: Boolean get() = query.isBlank() && genre == null

    /** Results after the client-side filters (anime, year, rating and language aren't TMDB search filters). */
    val visibleResults: List<AnimeDto>
        get() = results.filter { item ->
            val typeMatches = when (filter) {
                SearchFilter.ALL -> true
                SearchFilter.MOVIES -> item.isMovie
                SearchFilter.SERIES -> !item.isMovie
                SearchFilter.ANIME -> item.isAnime()
            }
            typeMatches && filters.matches(item)
        }
}

private fun AnimeDto.isAnime(): Boolean =
    16 in genreIds.orEmpty() && originalLanguage.equals("ja", ignoreCase = true)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class SearchViewModel @Inject constructor(
    private val repository: AnimeRepository,
    private val sharedPreferences: SharedPreferences,
    private val json: Json,
    private val settings: AppSettingsStore,
    @ApplicationContext private val context: Context
) : ViewModel() {

    private val _uiState = MutableStateFlow(SearchUiState(recent = loadRecent()))
    val uiState: StateFlow<SearchUiState> = _uiState.asStateFlow()

    /**
     * One current title per genre, for the tiles on the Search page. Fetched a few genres at a time,
     * and only while a screen shows them. No title stands for two genres.
     */
    val genreArt: StateFlow<Map<BrowseGenre, AnimeDto>> = flow {
        val found = LinkedHashMap<BrowseGenre, AnimeDto>()
        BrowseGenre.entries.chunked(4).forEach { few ->
            val lists = coroutineScope {
                few.map { genre -> async { genre to repository.discoverByGenre(genre, 1).getOrNull().orEmpty() } }.awaitAll()
            }
            lists.forEach { (genre, titles) ->
                titles.firstOrNull { title ->
                    title.backdropPath != null && title.posterPath != null && found.values.none { it.id == title.id }
                }?.let {
                    found[genre] = it
                    genreCovers[genre] = it.id
                }
            }
            emit(found.toMap())
        }
    }.stateIn(viewModelScope, SharingStarted.Lazily, emptyMap())

    /** The shelves of the genre being looked at. One that is missing is still on its way. */
    val shelves: StateFlow<Map<GenreShelf, List<AnimeDto>>> = _uiState.map { it.genre }.distinctUntilChanged().flatMapLatest { genre ->
        channelFlow {
            send(emptyMap())
            val found = mutableMapOf<GenreShelf, List<AnimeDto>>()
            val lock = Mutex()
            genre?.shelves.orEmpty().forEach { shelf ->
                launch {
                    val titles = repository.discoverShelf(shelf).getOrDefault(emptyList()).distinctBy { "${it.mediaType}:${it.id}" }
                    lock.withLock {
                        // Two or three titles are no shelf.
                        found[shelf] = titles.takeIf { it.size >= MIN_SHELF }.orEmpty()
                        send(found.toMap())
                    }
                }
            }
        }
    }.stateIn(viewModelScope, SharingStarted.Lazily, emptyMap())

    /** Null until there is something to say about a search that found nothing. */
    val guess: StateFlow<SearchGuess?> = _uiState
        .map { state -> state.answered?.takeIf { it == state.query.trim() && state.genre == null && state.results.isEmpty() && !state.isLoading && state.error == null } }
        .distinctUntilChanged()
        .flatMapLatest { query ->
            if (query == null) flowOf(null) else flow<SearchGuess?> {
                emit(null)
                emit(guess(query))
            }
        }
        .stateIn(viewModelScope, SharingStarted.Lazily, null)

    private suspend fun guess(query: String): SearchGuess {
        val found = coroutineScope {
            SpellingGuess.searches(query).map { async { repository.searchAnime(it, 1, "all", SortOption.BEST_MATCH.apiValue).getOrDefault(emptyList()) } }.awaitAll()
        }.flatten() + _uiState.value.trending
        val alike = found.distinctBy { "${it.mediaType}:${it.id}" }
            .map { it to SpellingGuess.likeness(query, it.name) }
            .filter { (title, likeness) -> likeness >= SpellingGuess.ALIKE && title.posterPath != null }
            // Of two that are as close, the one more people look for.
            .sortedByDescending { (title, likeness) -> likeness + ((title.popularity ?: 0.0) / 500).coerceAtMost(0.1) }
        return SearchGuess(query, alike.firstOrNull()?.takeIf { it.second >= SpellingGuess.SURE }?.first, alike.take(MAX_GUESSES).map { it.first })
    }

    private var searchJob: Job? = null
    private var page = 1
    /** Pages fetched only because filters hid most results; capped so a rare filter can't page forever. */
    private var autoLoadedPages = 0

    init {
        viewModelScope.launch {
            repository.getCatalog(AnimeCatalog.TRENDING).onSuccess { list ->
                _uiState.update { it.copy(trending = list.take(8)) }
            }
        }
    }

    init {
        // Each profile has its own, so nobody sees what another opened.
        viewModelScope.launch {
            settings.activeProfileId.collect { profile -> _uiState.update { it.copy(opened = loadOpened(profile)) } }
        }
    }

    /** Typing searches automatically after a short pause. */
    fun onQueryChange(value: String) {
        _uiState.update { it.copy(query = value, genre = null) }
        searchJob?.cancel()
        if (value.trim().length < MIN_QUERY_LENGTH) {
            _uiState.update { it.copy(results = emptyList(), isLoading = false, error = null, endReached = false) }
            return
        }
        searchJob = viewModelScope.launch {
            delay(TYPING_DEBOUNCE_MS)
            loadPage(1)
        }
    }

    /** Keyboard search, or tapping a recent search: runs now and remembers the query. */
    fun submit(value: String = _uiState.value.query) {
        val query = value.trim()
        if (query.isEmpty()) return
        _uiState.update { it.copy(query = query, genre = null) }
        rememberQuery(query)
        searchJob?.cancel()
        searchJob = viewModelScope.launch { loadPage(1) }
    }

    fun selectGenre(genre: BrowseGenre) {
        _uiState.update {
            it.copy(
                query = "",
                genre = genre,
                cover = null,
                filter = if (genre.isAnime) SearchFilter.ALL else it.filter
            )
        }
        searchJob?.cancel()
        searchJob = viewModelScope.launch { loadPage(1) }
    }

    fun clear() {
        searchJob?.cancel()
        _uiState.update {
            it.copy(query = "", genre = null, results = emptyList(), isLoading = false, error = null, endReached = false)
        }
    }

    fun onFilterSelected(filter: SearchFilter) {
        if (_uiState.value.filter == filter) return
        _uiState.update { it.copy(filter = filter) }
        // Movie/series filters narrow the TMDB request itself; anime is applied on the device.
        if (!_uiState.value.isBrowsing && _uiState.value.genre == null) retry()
    }

    fun onSortSelected(sort: SortOption) {
        if (_uiState.value.sort == sort) return
        _uiState.update { it.copy(sort = sort) }
        if (!_uiState.value.isBrowsing) retry()
    }

    fun onFiltersChange(filters: ResultFilters) {
        if (_uiState.value.filters == filters) return
        _uiState.update { it.copy(filters = filters) }
        autoLoadedPages = 0
        fillFilteredResults()
    }

    fun resetFilters() = onFiltersChange(ResultFilters())

    fun retry() {
        searchJob?.cancel()
        searchJob = viewModelScope.launch { loadPage(1) }
    }

    /** Called when the grid nears its end. */
    fun loadMore() {
        val state = _uiState.value
        if (state.isLoading || state.isLoadingMore || state.endReached || state.isBrowsing) return
        searchJob = viewModelScope.launch { loadPage(page + 1) }
    }

    private suspend fun loadPage(target: Int) {
        val state = _uiState.value
        _uiState.update {
            if (target == 1) it.copy(isLoading = true, error = null, endReached = false) else it.copy(isLoadingMore = true)
        }
        val genre = state.genre
        val result = if (genre != null) {
            repository.discoverByGenre(genre, target).map { list ->
                when (state.sort) {
                    SortOption.TOP_RATED -> list.sortedByDescending { it.voteAverage ?: 0.0 }
                    SortOption.NEWEST -> list.sortedByDescending(AnimeDto::date)
                    else -> list
                }
            }
        } else {
            val type = when (state.filter) {
                SearchFilter.MOVIES -> "movie"
                SearchFilter.SERIES -> "tv"
                else -> "all"
            }
            repository.searchAnime(state.query.trim(), target, type, state.sort.apiValue)
        }
        if (target == 1) autoLoadedPages = 0
        result.fold(
            onSuccess = { list ->
                page = target
                _uiState.update { current ->
                    val merged = if (target == 1) list else (current.results + list).distinctBy { "${it.mediaType}:${it.id}" }
                    val cover = current.cover ?: list.takeIf { genre != null }?.let { titles ->
                        // The title from the tile that was tapped, when it is among them.
                        val withPicture = titles.filter { it.backdropPath != null }
                        withPicture.firstOrNull { it.id == genreCovers[genre] } ?: withPicture.firstOrNull()
                    }
                    current.copy(
                        results = merged,
                        cover = cover,
                        answered = if (genre == null) state.query.trim() else null,
                        isLoading = false,
                        isLoadingMore = false,
                        endReached = list.isEmpty() || (target > 1 && merged.size == current.results.size)
                    )
                }
                fillFilteredResults()
            },
            onFailure = { error ->
                _uiState.update {
                    it.copy(isLoading = false, isLoadingMore = false, error = if (target == 1) error.message ?: context.getString(R.string.search_failed_short) else it.error)
                }
            }
        )
    }

    /** With filters on, keeps fetching (a few pages at most) until there's a screenful to show. */
    private fun fillFilteredResults() {
        val state = _uiState.value
        if (state.filters.activeCount == 0 || state.isBrowsing) return
        if (state.isLoading || state.isLoadingMore || state.endReached) return
        if (state.visibleResults.size >= MIN_FILTERED_RESULTS || autoLoadedPages >= MAX_AUTO_PAGES) return
        autoLoadedPages++
        searchJob = viewModelScope.launch { loadPage(page + 1) }
    }

    /** Searches for [title], which was offered in place of what was typed. */
    fun acceptGuess(title: String) {
        _uiState.update { it.copy(filter = SearchFilter.ALL) }
        submit(title)
    }

    /** Remembers a title opened from the results of a search, or opened again from the recent ones. */
    fun rememberOpened(title: AnimeDto) = rememberOpened(
        OpenedTitle(title.id, if (title.isMovie) "movie" else "tv", title.name, title.posterPath, title.backdropPath, _uiState.value.query.trim())
    )

    fun rememberOpened(title: OpenedTitle) = saveOpened(
        (listOf(title) + _uiState.value.opened.filterNot { it.id == title.id && it.mediaType == title.mediaType }).take(MAX_RECENT)
    )

    /** Forgets the title and the words that led to it, which would only come back in its place. */
    fun removeOpened(title: OpenedTitle) {
        saveOpened(_uiState.value.opened - title)
        _uiState.value.recent.firstOrNull { it.equals(title.query, ignoreCase = true) }?.let(::removeRecent)
    }

    private fun saveOpened(titles: List<OpenedTitle>) {
        _uiState.update { it.copy(opened = titles) }
        sharedPreferences.edit().putString(OPENED_KEY + settings.activeProfileId.value, json.encodeToString(titles)).apply()
    }

    private fun loadOpened(profile: Long): List<OpenedTitle> = runCatching {
        json.decodeFromString<List<OpenedTitle>>(sharedPreferences.getString(OPENED_KEY + profile, "[]") ?: "[]")
    }.getOrDefault(emptyList())

    fun removeRecent(query: String) {
        val updated = _uiState.value.recent - query
        _uiState.update { it.copy(recent = updated) }
        persistRecent(updated)
    }

    fun clearRecent() {
        saveOpened(emptyList())
        _uiState.update { it.copy(recent = emptyList()) }
        sharedPreferences.edit().remove(RECENT_KEY).apply()
    }

    private fun rememberQuery(query: String) {
        val updated = (listOf(query) + _uiState.value.recent.filterNot { it.equals(query, ignoreCase = true) }).take(MAX_RECENT)
        _uiState.update { it.copy(recent = updated) }
        persistRecent(updated)
    }

    private fun loadRecent(): List<String> = runCatching {
        json.decodeFromString<List<String>>(sharedPreferences.getString(RECENT_KEY, "[]") ?: "[]")
    }.getOrDefault(emptyList())

    private fun persistRecent(list: List<String>) {
        sharedPreferences.edit().putString(RECENT_KEY, json.encodeToString(list)).apply()
    }

    private companion object {
        const val RECENT_KEY = "search_history_list"
        const val OPENED_KEY = "search_opened_titles_"
        const val MAX_RECENT = 10
        const val MIN_SHELF = 4
        const val MAX_GUESSES = 12

        /** The title on each genre's tile, so its page can open with the same one. */
        val genreCovers = java.util.concurrent.ConcurrentHashMap<BrowseGenre, Int>()
        const val MIN_QUERY_LENGTH = 2
        const val TYPING_DEBOUNCE_MS = 400L
        const val MIN_FILTERED_RESULTS = 12
        const val MAX_AUTO_PAGES = 5
    }
}
