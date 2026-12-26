package com.ivor.openstream.presentation.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ivor.openstream.data.remote.model.AnimeDto
import com.ivor.openstream.data.repository.HiddenTitlesRepository
import com.ivor.openstream.domain.repository.AnimeRepository
import com.ivor.openstream.domain.repository.WatchProgressRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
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
    val loading: Boolean = true,
    val failed: Boolean = false,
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
    private data class Ask(val time: Int, val attempt: Int)

    private val ask = MutableStateFlow<Ask?>(null)

    /** Lengths already looked up, by title. */
    private val lengths = HashMap<String, Int>()

    /** What is on screen, for the next time to start from. */
    private var shown = TimedPicks()

    val picks: StateFlow<TimedPicks> = ask.filterNotNull()
        .flatMapLatest { find(it.time) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TimedPicks())

    fun setTime(minutes: Int) {
        if (ask.value?.time != minutes) ask.value = Ask(minutes, 0)
    }

    fun retry() {
        ask.value = ask.value?.let { it.copy(attempt = it.attempt + 1) }
    }

    /** Everything here runs on the main thread, one step at a time; only the requests are elsewhere. */
    private fun find(time: Int): Flow<TimedPicks> = channelFlow {
        val before = shown.picks.filter { it.fits(time, shown.time) }
        val found = arrayOfNulls<List<AnimeDto>>(KINDS.size)
        var waiting = KINDS.size
        var failed = false
        suspend fun show() {
            val picks = KINDS.flatMapIndexed { index, kind ->
                // What still fits stays on screen until its own shelf has been answered.
                found[index]?.map { TimedPick(it, lengths[it.titleKey]) }?.filter { it.fits(time, time) }
                    ?: before.filter { it.item.kind == kind }
            }
            shown = TimedPicks(time, loading = waiting > 0, failed = failed, picks = picks)
            send(shown)
        }

        val first = shown.time == 0
        show()
        // The dial passes many values on its way to the one meant.
        if (!first) delay(SETTLE_MS)
        // Seen films, and shows already begun, which have their own place on the screen.
        val known = progress.allProgress().first().mapTo(HashSet()) { "${it.mediaType}:${it.tmdbId}" }
        val skipped = hidden.hiddenKeys.first()
        val gate = Semaphore(PARALLEL_LOOKUPS)
        KINDS.forEachIndexed { index, kind ->
            launch {
                val answer = repository.discoverByLength(kind, if (kind == "movie") movieLengths(time) else episodeLengths(time)).getOrNull()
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
        }
    }

    private companion object {
        val KINDS = listOf("movie", "tv")
        const val SETTLE_MS = 300L
        const val PICKS_EACH = 12
        const val PARALLEL_LOOKUPS = 6

        /** A film that fills the time, not one that leaves most of it over. */
        fun movieLengths(time: Int) = (time - 35).coerceAtLeast(5)..time

        fun episodeLengths(time: Int) = (time - 20).coerceIn(5, 40)..time.coerceAtMost(70)
    }
}
