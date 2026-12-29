package com.ivor.openstream.presentation.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ivor.openstream.data.remote.model.AnimeDto
import com.ivor.openstream.data.repository.HiddenTitlesRepository
import com.ivor.openstream.domain.model.WatchProgress
import com.ivor.openstream.domain.repository.AnimeRepository
import com.ivor.openstream.domain.repository.WatchProgressRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import javax.inject.Inject

/** A title and its length: the film's, or one episode's. Null until that has been looked up. */
data class TimedPick(val item: AnimeDto, val minutes: Int?) {
    /** Until its length is known, a title is taken to last as long as the time it was [found] for. */
    fun fits(time: Int, found: Int): Boolean = (minutes ?: found) <= time
}

data class TimedPicks(
    /** The time these were looked up for; the screen may have moved on since. */
    val time: Int = 0,
    /** Whether only anime was looked up. */
    val anime: Boolean = false,
    val loading: Boolean = true,
    val failed: Boolean = false,
    /** The lengths have been looked up as well, so nothing more will come or go. */
    val settled: Boolean = false,
    val picks: List<TimedPick> = emptyList()
)

/**
 * Finds films and series that fit the time someone has. Films and series show as soon as each has
 * been answered; the lengths are read afterwards, so nobody waits for them.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class TimeToSpareViewModel @Inject constructor(
    private val repository: AnimeRepository,
    private val progress: WatchProgressRepository,
    private val hidden: HiddenTitlesRepository
) : ViewModel() {
    private data class Ask(val time: Int, val anime: Boolean, val attempt: Int)

    private val ask = MutableStateFlow<Ask?>(null)

    /** Lengths already looked up, by title. */
    private val lengths = HashMap<String, Int>()

    /** What was last found, with and without the limit to anime, for the next search to start from. */
    private val kept = HashMap<Boolean, TimedPicks>()

    /** Whether the last search was for anime; null before the first. */
    private var lastKind: Boolean? = null

    val picks: StateFlow<TimedPicks> = ask.filterNotNull()
        .flatMapLatest { find(it.time, it.anime) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TimedPicks())

    private val _startedAnime = MutableStateFlow(emptySet<String>())

    /** Which of the titles already begun are anime, by key, as far as has been looked up. */
    val startedAnime: StateFlow<Set<String>> = _startedAnime.asStateFlow()

    /** Titles in Continue Watching whose kind is known; progress itself does not say what is anime. */
    private val askedStarted = HashSet<String>()

    fun look(minutes: Int, anime: Boolean) {
        val now = ask.value
        if (now?.time != minutes || now.anime != anime) ask.value = Ask(minutes, anime, 0)
    }

    /** Finds out which of [started] are anime. Ends once all have been asked; one that failed is asked again next time. */
    suspend fun findStartedAnime(started: List<WatchProgress>) = coroutineScope {
        val gate = Semaphore(PARALLEL_LOOKUPS)
        started.filter { it.key !in askedStarted }.forEach { item ->
            launch {
                val details = gate.withPermit { repository.getShortDetails(item.tmdbId, item.mediaType) }.getOrNull()
                ensureActive()
                if (details != null) {
                    askedStarted += item.key
                    if (details.isAnime) _startedAnime.update { it + item.key }
                }
            }
        }
    }

    fun retry() {
        ask.value = ask.value?.let { it.copy(attempt = it.attempt + 1) }
    }

    /** Everything here runs on the main thread, one step at a time; only the requests are elsewhere. */
    private fun find(time: Int, anime: Boolean): Flow<TimedPicks> = channelFlow {
        val sameKind = lastKind == anime
        lastKind = anime
        val last = kept[anime]
        // Going back to the other choice shows what was there.
        if (!sameKind && last != null && last.time == time && last.settled && !last.failed) {
            send(last)
            return@channelFlow
        }
        val before = last?.picks.orEmpty().filter { it.fits(time, last!!.time) }
        val found = arrayOfNulls<List<AnimeDto>>(KINDS.size)
        var waiting = KINDS.size
        var failed = false
        var settled = false
        suspend fun show() {
            val picks = KINDS.flatMapIndexed { index, kind ->
                // What still fits stays on screen until its own shelf has been answered.
                found[index]?.map { TimedPick(it, lengths[it.titleKey]) }?.filter { it.fits(time, time) }
                    ?: before.filter { it.item.kind == kind }
            }
            val now = TimedPicks(time, anime, loading = waiting > 0, failed = failed, settled = settled, picks = picks)
            kept[anime] = now
            send(now)
        }

        show()
        // The dial passes many values on its way to the one meant.
        if (sameKind) delay(SETTLE_MS)
        // Seen films, and shows already begun, which have their own place on the screen.
        val known = progress.allProgress().first().mapTo(HashSet()) { "${it.mediaType}:${it.tmdbId}" }
        val skipped = hidden.hiddenKeys.first()
        val gate = Semaphore(PARALLEL_LOOKUPS)
        coroutineScope { KINDS.forEachIndexed { index, kind ->
            launch {
                val answer = repository.discoverByLength(kind, if (kind == "movie") movieLengths(time, anime) else episodeLengths(time, anime), anime).getOrNull()
                // A cancelled look-up comes back empty as well.
                ensureActive()
                val titles = answer.orEmpty()
                    .filter { it.isOut() && it.titleKey !in known && HiddenTitlesRepository.key(it.kind, it.id) !in skipped }
                    .take(PICKS_EACH)
                if (answer == null) failed = true
                found[index] = titles
                waiting--
                show()
                titles.filter { it.titleKey !in lengths }.forEach { title ->
                    launch {
                        val minutes = gate.withPermit { repository.getShortDetails(title.id, title.kind) }.getOrNull()?.lengthInMinutes()
                        ensureActive()
                        if (minutes != null) {
                            lengths[title.titleKey] = minutes
                            show()
                        }
                    }
                }
            }
        } }
        settled = true
        show()
    }

    private companion object {
        val KINDS = listOf("movie", "tv")
        const val SETTLE_MS = 300L
        const val PICKS_EACH = 12
        const val PARALLEL_LOOKUPS = 6

        /** A film that fills the time, not one that leaves most of it over. Hardly any anime film lasts over two hours. */
        fun movieLengths(time: Int, anime: Boolean) = (time - 35).coerceIn(5, if (anime) 85 else time)..time

        /** An anime episode lasts about 24 minutes, however much time there is. */
        fun episodeLengths(time: Int, anime: Boolean) = (time - 20).coerceIn(5, if (anime) 20 else 40)..time.coerceAtMost(70)
    }
}
