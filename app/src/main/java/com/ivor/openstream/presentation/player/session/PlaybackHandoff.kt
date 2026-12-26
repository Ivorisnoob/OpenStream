package com.ivor.openstream.presentation.player.session

import android.util.Log
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import com.ivor.openstream.data.streaming.DeadStreamLinks
import com.ivor.openstream.data.streaming.ServerChoice
import com.ivor.openstream.data.streaming.ProbeVerdict
import com.ivor.openstream.data.streaming.StreamProbe
import com.ivor.openstream.domain.model.MediaIdentity
import com.ivor.openstream.domain.model.VideoServer
import com.ivor.openstream.domain.repository.StreamingRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import javax.inject.Singleton

/**
 * An episode whose player screen closed before anything played, while its sources are still
 * being found (or tried) in the background. The mini player shows it as a "Finding a source"
 * card until a stream starts, or as "No source found" when none would.
 */
data class PendingPlayback(
    /** What will play: title, artwork and resume point. Its stream fields are filled on start. */
    val item: NowPlaying,
    /** Sources answered so far and how many were asked, while the search runs. */
    val checked: Int = 0,
    val total: Int = 0,
    val failed: Boolean = false
)

/**
 * Carries a source search past the player screen.
 *
 * The player screen owns the search while it is up; its view model dies when the screen closes,
 * and with it the search. Closing the player before anything played (Back while it says
 * "Finding a source", or a source that was still opening) used to mean nothing ever played. The
 * screen now hands what it has to [takeOver] as it goes, and this singleton finishes the job on
 * the app's scope: it keeps the search running, checks each link with [StreamProbe] before
 * starting it, starts the first that plays on the shared player through
 * [PlaybackSession.playFromSearch], and moves to the next if that stream fails, up to
 * [MAX_ATTEMPTS] times. The mini player takes it from there.
 *
 * Opening the player screen again ([cancel]) hands control back; if a stream had started by
 * then, the screen continues it like any stream already in the mini player.
 */
@Singleton
class PlaybackHandoff @Inject constructor(
    private val session: PlaybackSession,
    private val streamingRepository: StreamingRepository,
    private val probe: StreamProbe,
    private val deadLinks: DeadStreamLinks
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var job: Job? = null

    /** Player screens alive right now (main thread only). Next episode opens one before the last closes. */
    private var openScreens = 0

    fun screenOpened() { openScreens++ }

    /** True when the closing screen was the last one, so its search is the one to carry on. */
    fun screenClosed(): Boolean {
        openScreens = (openScreens - 1).coerceAtLeast(0)
        return openScreens == 0
    }

    private val _pending = MutableStateFlow<PendingPlayback?>(null)
    val pending: StateFlow<PendingPlayback?> = _pending.asStateFlow()

    /**
     * Continues [identity]'s search for [item] without a screen. [known] is what the screen
     * found, best first, minus [failed]. [loading] is the server the shared player was already
     * opening when the screen closed, if any: it is given the chance to start before anything
     * else is tried.
     */
    fun takeOver(
        item: NowPlaying,
        identity: MediaIdentity,
        known: List<VideoServer>,
        failed: Set<String>,
        loading: VideoServer?
    ) {
        job?.cancel()
        _pending.value = if (loading == null) PendingPlayback(item) else null
        job = scope.launch {
            val tried = failed.toMutableSet()
            val candidates = MutableStateFlow(known)
            val searchDone = MutableStateFlow(false)
            // The screen's search died with it. Ask again: the automatic search answers from the
            // short-lived result cache when it finished, and otherwise keeps finding servers.
            val search = launch {
                streamingRepository.resolveServers(identity, includeFallbacks = false, preferLastWorking = true)
                    .catch { error -> Log.w(TAG, "Background source search failed", error) }
                    .collect { progress ->
                        candidates.value = (candidates.value + progress.servers).distinctBy { it.id }
                        _pending.value?.let { pending ->
                            _pending.value = pending.copy(checked = progress.completedProviders, total = progress.totalProviders)
                        }
                    }
                searchDone.value = true
            }

            var attempts = 0
            var current = loading
            while (attempts < MAX_ATTEMPTS) {
                if (current == null) {
                    current = nextCandidate(candidates, searchDone, tried, wanted = loading) ?: break
                    tried += current.id
                    // A dead link is skipped before it costs a player open.
                    if (probe.verdict(current) == ProbeVerdict.DEAD) {
                        deadLinks.markDead(current.url)
                        current = null
                        continue
                    }
                    // The viewer may have left the app since. Without background playback a stream
                    // must not start behind the launcher: wait for the app to come back first.
                    if (!session.keepPlayingInBackground) awaitForeground()
                    if (!session.playFromSearch(item, current)) {
                        current = null
                        continue
                    }
                    _pending.value = null
                }
                attempts++
                when (awaitOutcome(item.key)) {
                    Outcome.PLAYING -> {
                        streamingRepository.rememberServer(identity, current)
                        streamingRepository.rememberWorkingSource(identity, current)
                        search.cancel()
                        return@launch
                    }
                    // Something else is playing now (the viewer picked another title): stand down.
                    Outcome.REPLACED -> {
                        search.cancel()
                        _pending.value = null
                        return@launch
                    }
                    Outcome.FAILED -> {
                        deadLinks.markDead(current.url)
                        tried += current.id
                        streamingRepository.forgetResolvedServers(identity)
                        current = null
                    }
                }
            }
            search.cancel()
            // Nothing played: say so on the card, which offers the player screen to try again.
            session.stop(keepSleepTimer = true)
            _pending.value = PendingPlayback(item, failed = true)
        }
    }

    private suspend fun awaitForeground() {
        val lifecycle = ProcessLifecycleOwner.get().lifecycle
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) return
        lifecycle.currentStateFlow.first { it.isAtLeast(Lifecycle.State.STARTED) }
    }

    /** The player screen is back for this or another episode: it owns playback again. */
    fun cancel() {
        job?.cancel()
        job = null
        _pending.value = null
    }

    /** The best server not yet [tried], waiting for the search when it has none yet; null when none will come. */
    private suspend fun nextCandidate(
        candidates: MutableStateFlow<List<VideoServer>>,
        searchDone: MutableStateFlow<Boolean>,
        tried: Set<String>,
        /** What was loading first; its stand-ins should speak the same. */
        wanted: VideoServer?
    ): VideoServer? {
        fun pick() = candidates.value.filterNot { it.id in tried }
            .let { left ->
                if (wanted != null) ServerChoice.standIn(wanted, left) { deadLinks.isDead(it.url) }
                else left.minByOrNull { deadLinks.isDead(it.url) }
            }
        while (true) {
            pick()?.let { return it }
            if (searchDone.value) return pick()
            // Wake on a new answer or on the search finishing.
            val seen = candidates.value.size
            race(
                { candidates.first { it.size != seen } },
                { searchDone.first { it } }
            )
        }
    }

    /** Waits for the stream now loading for [key] to play, fail, or be replaced by another item. */
    private suspend fun awaitOutcome(key: String): Outcome =
        withTimeoutOrNull(START_TIMEOUT_MS) {
            race(
                { session.isPlaying.first { it }; Outcome.PLAYING },
                { session.playbackFailures.first { it == key }; Outcome.FAILED },
                { session.nowPlaying.map { it?.key }.filter { it != key }.first(); Outcome.REPLACED }
            )
        } ?: Outcome.FAILED

    /** The first of [blocks] to finish; the others are cancelled. */
    private suspend fun <T> race(vararg blocks: suspend () -> T): T = coroutineScope {
        val racers = blocks.map { block -> async { block() } }
        select { racers.forEach { racer -> racer.onAwait { it } } }.also { racers.forEach { it.cancel() } }
    }

    private enum class Outcome { PLAYING, FAILED, REPLACED }

    private companion object {
        const val TAG = "PlaybackHandoff"
        /** Streams started before giving up; the search behind them may hold dozens of links. */
        const val MAX_ATTEMPTS = 4
        /** A stream that has neither played nor failed by now is treated as failed. */
        const val START_TIMEOUT_MS = 45_000L
    }
}
