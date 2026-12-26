package com.ivor.openstream.presentation.home

import com.ivor.openstream.data.remote.model.AnimeDetailsDto
import com.ivor.openstream.domain.model.WatchProgress

/** What TMDB knows about a show that says how far it is to the end. */
internal data class ShowFacts(
    /** Episodes in each season, by season number. */
    val seasons: Map<Int, Int>,
    /** The newest episode that is out. */
    val lastSeason: Int,
    val lastEpisode: Int,
    val episodeMinutes: Int?,
    /** No more episodes will come, so reaching the last one finishes the show. */
    val ended: Boolean
)

internal fun AnimeDetailsDto.showFacts(): ShowFacts? {
    val last = lastEpisodeToAir ?: return null
    return ShowFacts(
        seasons = seasons.orEmpty().filter { it.seasonNumber > 0 }.associate { it.seasonNumber to it.episodeCount },
        lastSeason = last.seasonNumber,
        lastEpisode = last.episodeNumber,
        episodeMinutes = lengthInMinutes(),
        ended = nextEpisodeToAir == null && (status == "Ended" || status == "Canceled")
    )
}

/** A film's length, or one episode's. TMDB leaves the show's own figure out more often than not. */
internal fun AnimeDetailsDto.lengthInMinutes(): Int? =
    (typicalRuntime?.takeIf { it > 0 } ?: lastEpisodeToAir?.runtime)?.takeIf { it > 0 }

/** How much is left of something in Continue Watching. Null means it is not known. */
data class LeftToWatch(
    /** Minutes left of this film or episode. */
    val minutes: Int?,
    /** Length of one episode. */
    val episodeMinutes: Int? = null,
    /** Episodes still to see that are out, this one included. */
    val episodes: Int? = null,
    val ended: Boolean = false
) {
    /** Minutes until everything that is out has been seen. */
    val total: Int?
        get() {
            val first = minutes ?: return null
            val others = (episodes ?: return null) - 1
            return if (others == 0) first else first + others * (episodeMinutes ?: return null)
        }

    /** How many episodes can be seen in [time] minutes, or null when that is not known. */
    fun episodesIn(time: Int): Int? {
        val first = minutes ?: return null
        val left = episodes ?: return null
        if (first > time) return 0
        if (left == 1) return 1
        return (1 + (time - first) / (episodeMinutes ?: return null)).coerceAtMost(left)
    }
}

/** [others] is everything saved for the same title: an episode not begun is as long as the last one seen. */
internal fun leftToWatch(item: WatchProgress, others: List<WatchProgress>, facts: ShowFacts?): LeftToWatch {
    val length = item.durationMs.takeIf { it > 0 }
        ?: others.filter { !item.isMovie && it.durationMs > 0 }.maxByOrNull { it.updatedAt }?.durationMs
        ?: facts?.episodeMinutes?.let { it * MINUTE_MS }
    val minutes = length?.let { minutesIn(it - item.positionMs) }
    if (item.isMovie) return LeftToWatch(minutes)
    return LeftToWatch(
        minutes = minutes,
        episodeMinutes = length?.let(::minutesIn),
        episodes = facts?.episodesFrom(item.season, item.episode),
        ended = facts?.ended == true
    )
}

/** Null for specials, and for shows whose seasons are numbered in a way that does not add up. */
private fun ShowFacts.episodesFrom(season: Int, episode: Int): Int? {
    if (season <= 0 || season > lastSeason) return null
    if (season == lastSeason) return (lastEpisode - episode + 1).takeIf { it > 0 }
    val here = seasons[season]?.let { it - episode + 1 }?.takeIf { it > 0 } ?: return null
    val between = (season + 1 until lastSeason).sumOf { seasons[it] ?: return null }
    // Some shows go on counting from one season to the next.
    if (lastEpisode > (seasons[lastSeason] ?: return null)) return null
    return here + between + lastEpisode
}

/** Near the end of a show, what is left of it. */
internal enum class FinishLine { LAST_EPISODE, ONE_SITTING, FEW_LEFT, CAUGHT_UP }

internal fun LeftToWatch.finishLine(): FinishLine? {
    val left = episodes ?: return null
    val sitting = total?.let { it <= ONE_SITTING_MINUTES } == true
    return when {
        !sitting && left > FEW_EPISODES -> null
        !ended -> FinishLine.CAUGHT_UP
        left == 1 -> FinishLine.LAST_EPISODE
        sitting -> FinishLine.ONE_SITTING
        else -> FinishLine.FEW_LEFT
    }
}

private fun minutesIn(ms: Long): Int = ((ms + MINUTE_MS - 1) / MINUTE_MS).toInt().coerceAtLeast(1)

private const val MINUTE_MS = 60_000L
private const val ONE_SITTING_MINUTES = 180
private const val FEW_EPISODES = 3
