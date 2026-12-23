package com.ivor.openstream.presentation.stats

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ivor.openstream.domain.repository.AnimeRepository
import com.ivor.openstream.domain.repository.WatchProgressRepository
import com.ivor.openstream.presentation.details.airedEpisodeCount
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject

data class StatsUiState(
    val isLoading: Boolean = true,
    val watchedMs: Long = 0L,
    val episodes: Int = 0,
    val movies: Int = 0,
    val topTitles: List<TitleTime> = emptyList(),
    /** True while genres and finished shows still wait for TMDB. */
    val loadingFacts: Boolean = false,
    val finishedShows: Int = 0,
    val genres: List<GenreTime> = emptyList(),
    /** Some titles could not be looked up, so genres and finished shows may be short. */
    val incomplete: Boolean = false
) {
    val isEmpty: Boolean get() = topTitles.isEmpty()
}

/** Stats of the active profile. Totals come from the device; genres and finished shows from TMDB. */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class StatsViewModel @Inject constructor(
    progressRepository: WatchProgressRepository,
    private val animeRepository: AnimeRepository
) : ViewModel() {

    private val facts = ConcurrentHashMap<String, TitleFacts>()

    /** Looked up without an answer; not asked again until the screen is reopened. */
    private val failed = ConcurrentHashMap.newKeySet<String>()

    val uiState: StateFlow<StatsUiState> = progressRepository.allProgress()
        .transformLatest { rows ->
            val titles = WatchStats.titles(rows)
            val looked = titles.take(MAX_LOOKUPS)
            val base = StatsUiState(
                isLoading = false,
                watchedMs = titles.sumOf { it.watchedMs },
                episodes = rows.count { it.completed && !it.isMovie },
                movies = rows.count { it.completed && it.isMovie },
                topTitles = titles.take(TOP_TITLES)
            )
            val missing = looked.filter { !facts.containsKey(it.key) && it.key !in failed }
            if (missing.isNotEmpty()) {
                emit(base.copy(loadingFacts = true))
                load(missing)
            }
            emit(
                base.copy(
                    finishedShows = WatchStats.finishedShows(looked, facts),
                    genres = WatchStats.genres(looked, facts).take(TOP_GENRES),
                    incomplete = titles.size > looked.size || looked.any { it.key in failed }
                )
            )
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), StatsUiState())

    /** Answers come from the shared TMDB cache where it has them. */
    private suspend fun load(titles: List<TitleTime>) = coroutineScope {
        val gate = Semaphore(PARALLEL_LOOKUPS)
        titles.map { title ->
            async {
                gate.withPermit {
                    val details = animeRepository.getMediaDetails(title.tmdbId, title.mediaType).getOrNull()
                    // A cancelled lookup also comes back empty; it must not count as a failed one.
                    ensureActive()
                    if (details == null) {
                        failed += title.key
                    } else {
                        facts[title.key] = TitleFacts(
                            genres = details.genres.orEmpty().map { it.name },
                            airedEpisodes = details.airedEpisodeCount(),
                            moreToCome = details.nextEpisodeToAir != null
                        )
                    }
                }
            }
        }.awaitAll()
    }

    private companion object {
        const val TOP_TITLES = 5
        const val TOP_GENRES = 6
        const val MAX_LOOKUPS = 150
        const val PARALLEL_LOOKUPS = 4
    }
}
