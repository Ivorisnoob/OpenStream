package com.ivor.openstream.presentation.stats

import com.ivor.openstream.domain.model.WatchProgress

/** A title and how long it was watched, summed over its episodes. */
data class TitleTime(
    val mediaType: String,
    val tmdbId: Int,
    val title: String,
    val posterPath: String?,
    val watchedMs: Long,
    /** Finished episodes outside the specials; 0 for movies. */
    val finishedEpisodes: Int
) {
    val key: String get() = "$mediaType:$tmdbId"
}

data class GenreTime(val name: String, val watchedMs: Long)

/** What TMDB adds to a title: its genres, and what it takes to have finished a show. */
data class TitleFacts(
    val genres: List<String>,
    /** Regular episodes aired so far. */
    val airedEpisodes: Int,
    val moreToCome: Boolean
)

/**
 * Watch stats worked out from saved progress. There is one row per episode or movie, so watching
 * something again does not count twice, and clearing the history clears the stats.
 */
object WatchStats {
    /** Progress stops being saved at 90%, so a finished row counts for its whole length. */
    fun watchedMs(row: WatchProgress): Long =
        if (row.completed) maxOf(row.durationMs, row.positionMs) else row.positionMs

    /** Every title with watched time, longest first. */
    fun titles(rows: List<WatchProgress>): List<TitleTime> = rows
        .filterNot { it.isUpNext }
        .groupBy { it.mediaType to it.tmdbId }
        .map { (key, entries) ->
            val latest = entries.maxBy { it.updatedAt }
            TitleTime(
                mediaType = key.first,
                tmdbId = key.second,
                title = latest.title,
                posterPath = latest.posterPath,
                watchedMs = entries.sumOf(::watchedMs),
                finishedEpisodes = entries.count { !it.isMovie && it.completed && it.season > 0 }
            )
        }
        .sortedByDescending { it.watchedMs }

    /** Time per genre, longest first. A title counts in full towards each of its genres. */
    fun genres(titles: List<TitleTime>, facts: Map<String, TitleFacts>): List<GenreTime> = titles
        .flatMap { title -> facts[title.key]?.genres.orEmpty().distinct().map { it to title.watchedMs } }
        .groupBy({ it.first }, { it.second })
        .map { (name, times) -> GenreTime(name, times.sum()) }
        .filter { it.watchedMs > 0 }
        .sortedByDescending { it.watchedMs }

    /** Shows with every regular episode watched and no further episode announced. */
    fun finishedShows(titles: List<TitleTime>, facts: Map<String, TitleFacts>): Int = titles.count { title ->
        val show = facts[title.key]
        title.mediaType == "tv" && show != null && !show.moreToCome &&
            show.airedEpisodes > 0 && title.finishedEpisodes >= show.airedEpisodes
    }
}
