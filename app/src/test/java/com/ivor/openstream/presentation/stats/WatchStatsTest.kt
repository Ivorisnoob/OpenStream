package com.ivor.openstream.presentation.stats

import com.ivor.openstream.domain.model.WatchProgress
import org.junit.Assert.assertEquals
import org.junit.Test

class WatchStatsTest {
    private fun episode(id: Int, season: Int, number: Int, position: Long, completed: Boolean) = WatchProgress(
        tmdbId = id, mediaType = "tv", season = season, episode = number, title = "Show $id",
        positionMs = position, durationMs = 100L, completed = completed, updatedAt = number.toLong()
    )

    @Test
    fun `finished rows count in full and queued rows not at all`() {
        val titles = WatchStats.titles(
            listOf(
                episode(1, 1, 1, position = 90, completed = true),
                episode(1, 1, 2, position = 30, completed = false),
                episode(1, 1, 3, position = 0, completed = false),
                episode(2, 1, 1, position = 0, completed = false)
            )
        )
        assertEquals(listOf(1 to 130L), titles.map { it.tmdbId to it.watchedMs })
    }

    @Test
    fun `specials do not finish a show and neither does one with more to come`() {
        val titles = WatchStats.titles(
            listOf(
                episode(1, 0, 1, 90, true), episode(1, 1, 1, 90, true),
                episode(2, 1, 1, 90, true), episode(2, 1, 2, 90, true),
                episode(3, 1, 1, 90, true), episode(3, 1, 2, 90, true)
            )
        )
        val facts = mapOf(
            "tv:1" to TitleFacts(emptyList(), airedEpisodes = 2, moreToCome = false),
            "tv:2" to TitleFacts(emptyList(), airedEpisodes = 2, moreToCome = true),
            "tv:3" to TitleFacts(emptyList(), airedEpisodes = 2, moreToCome = false)
        )
        assertEquals(1, WatchStats.finishedShows(titles, facts))
    }

    @Test
    fun `a title counts towards each of its genres`() {
        val titles = WatchStats.titles(listOf(episode(1, 1, 1, 90, true), episode(2, 1, 1, 40, false)))
        val facts = mapOf(
            "tv:1" to TitleFacts(listOf("Drama"), 1, false),
            "tv:2" to TitleFacts(listOf("Drama", "Crime"), 1, false)
        )
        assertEquals(
            listOf(GenreTime("Drama", 140), GenreTime("Crime", 40)),
            WatchStats.genres(titles, facts)
        )
    }
}
