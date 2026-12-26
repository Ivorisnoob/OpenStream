package com.ivor.openstream.presentation.details

import com.ivor.openstream.data.remote.model.EpisodeDto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EpisodeListTest {
    private val season = (1..482).map { EpisodeDto(episodeNumber = it, id = 1000 + it, name = if (it == 7) "The 34 cats" else "Story", seasonNumber = 1) }
    private fun List<EpisodeDto>.numbers() = map { it.episodeNumber }

    @Test
    fun `next is the one part way through, then the one after the last seen, then the first`() {
        assertEquals(40, nextEpisode(season, 1 to 40) { it.episodeNumber == 300 }?.episodeNumber)
        assertEquals(301, nextEpisode(season, null) { it.episodeNumber == 300 }?.episodeNumber)
        assertEquals(1, nextEpisode(season, null) { false }?.episodeNumber)
        assertEquals(1, nextEpisode(season, null) { it.episodeNumber == 482 }?.episodeNumber)
        assertNull(nextEpisode(season, null) { true })
    }

    @Test
    fun `the window starts at next and stays full at the end`() {
        assertEquals(listOf(40, 41, 42, 43), episodeWindow(season, season[39], 4) { true }.numbers())
        assertEquals(listOf(479, 480, 481, 482), episodeWindow(season, season[481], 4) { true }.numbers())
        assertEquals(listOf(479, 480, 481, 482), episodeWindow(season, null, 4) { true }.numbers())
    }

    @Test
    fun `the window stops at the first episode still to come`() {
        val out = { it: EpisodeDto -> it.episodeNumber <= 60 }
        assertEquals(listOf(58, 59, 60, 61), episodeWindow(season, null, 4, out).numbers())
        assertEquals(listOf(58, 59, 60, 61), episodeWindow(season, season[59], 4, out).numbers())
        assertEquals(listOf(1, 2, 3, 4), episodeWindow(season, null, 4) { false }.numbers())
        assertEquals(59, newestOut(season, out))
    }

    @Test
    fun `a number finds that episode first`() {
        assertEquals(listOf(34) + (340..349) + 7, findEpisodes(season, " 34 ").numbers())
        assertEquals(listOf(7), findEpisodes(season, "CATS").numbers())
        assertEquals(482, findEpisodes(season, "  ").size)
    }
}
