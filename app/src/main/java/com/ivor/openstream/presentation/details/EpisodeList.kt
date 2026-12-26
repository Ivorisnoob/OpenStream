package com.ivor.openstream.presentation.details

import com.ivor.openstream.data.remote.model.EpisodeDto

/** Seasons longer than this show a few episodes on the page and the rest in [AllEpisodesSheet]. */
internal const val LONG_SEASON = 15

/**
 * The episode to offer next: the one part way through, or the one after the last one seen, or the
 * first not seen. Someone who joined a long show at episode 300 is not sent back to the first.
 */
internal fun nextEpisode(released: List<EpisodeDto>, nextUp: Pair<Int, Int>?, seen: (EpisodeDto) -> Boolean): EpisodeDto? =
    released.firstOrNull { (it.seasonNumber to it.episodeNumber) == nextUp }
        ?: released.indexOfLast(seen).takeIf { it >= 0 }?.let { released.getOrNull(it + 1) }
        ?: released.firstOrNull { !seen(it) }

/** Where the newest episode that is out sits, or -1 before the first one. A season can list months of coming ones. */
internal fun newestOut(episodes: List<EpisodeDto>, isOut: (EpisodeDto) -> Boolean): Int =
    episodes.indexOfFirst { !isOut(it) }.let { if (it < 0) episodes.lastIndex else it - 1 }

/**
 * [size] episodes starting with [next]. It never runs further than the first one still to come, so
 * someone who is caught up sees the latest episodes and the one they are waiting for.
 */
internal fun episodeWindow(episodes: List<EpisodeDto>, next: EpisodeDto?, size: Int, isOut: (EpisodeDto) -> Boolean): List<EpisodeDto> {
    val end = (newestOut(episodes, isOut) + 2).coerceAtMost(episodes.size)
    val lastStart = (end - size).coerceAtLeast(0)
    val at = episodes.indexOfFirst { it.id == next?.id }
    val start = if (at < 0) lastStart else at.coerceAtMost(lastStart)
    return episodes.drop(start).take(size)
}

/** Finds episodes by number or name. The exact number comes first, so "34" is not buried under 340 to 349. */
internal fun findEpisodes(episodes: List<EpisodeDto>, query: String): List<EpisodeDto> {
    val wanted = query.trim()
    if (wanted.isEmpty()) return episodes
    val number = wanted.toIntOrNull()?.toString()
    return episodes
        .mapNotNull { episode ->
            val own = episode.episodeNumber.toString()
            val rank = when {
                own == number -> 0
                number != null && own.startsWith(number) -> 1
                episode.name.contains(wanted, ignoreCase = true) -> 2
                else -> return@mapNotNull null
            }
            rank to episode
        }
        .sortedBy { it.first }
        .map { it.second }
}
