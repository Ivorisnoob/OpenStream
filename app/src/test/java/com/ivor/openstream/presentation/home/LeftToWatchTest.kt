package com.ivor.openstream.presentation.home

import com.ivor.openstream.domain.model.WatchProgress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LeftToWatchTest {
    private val min = 60_000L
    private val show = ShowFacts(mapOf(1 to 10, 2 to 8, 3 to 6), lastSeason = 3, lastEpisode = 6, episodeMinutes = 45, ended = true)

    private fun at(season: Int, episode: Int, position: Long = 0, duration: Long = 0) =
        WatchProgress(tmdbId = 1, mediaType = "tv", season = season, episode = episode, title = "Show", positionMs = position * min, durationMs = duration * min)

    @Test
    fun `counts to the last episode that is out, across seasons`() {
        assertEquals(3, leftToWatch(at(3, 4), emptyList(), show).episodes)
        assertEquals(2 + 8 + 6, leftToWatch(at(1, 9), emptyList(), show).episodes)
        assertNull(leftToWatch(at(0, 1), emptyList(), show).episodes)
        // Season 3 carries on at episode 19: the sizes of the seasons say nothing then.
        assertNull(leftToWatch(at(2, 8), emptyList(), show.copy(lastEpisode = 24)).episodes)
    }

    @Test
    fun `an episode not begun is as long as the last one seen`() {
        val left = leftToWatch(at(3, 5), listOf(at(3, 4, 50, 50)), show)
        assertEquals(50, left.minutes)
        assertEquals(100, left.total)
        assertEquals(45, leftToWatch(at(3, 5), emptyList(), show).minutes)
    }

    @Test
    fun `says how many episodes fit, never more than there are`() {
        val left = leftToWatch(at(3, 4, position = 30, duration = 45), emptyList(), show)
        assertEquals(0, left.episodesIn(10))
        assertEquals(1, left.episodesIn(40))
        assertEquals(2, left.episodesIn(60))
        assertEquals(3, left.episodesIn(600))
    }

    @Test
    fun `the finish line shows only near the end`() {
        fun line(item: WatchProgress, facts: ShowFacts = show) = leftToWatch(item, emptyList(), facts).finishLine()
        assertEquals(FinishLine.LAST_EPISODE, line(at(3, 6)))
        assertEquals(FinishLine.ONE_SITTING, line(at(3, 4)))
        assertEquals(FinishLine.FEW_LEFT, line(at(3, 4), show.copy(episodeMinutes = 90)))
        assertEquals(FinishLine.CAUGHT_UP, line(at(3, 5), show.copy(ended = false)))
        assertNull(line(at(2, 1)))
    }
}
