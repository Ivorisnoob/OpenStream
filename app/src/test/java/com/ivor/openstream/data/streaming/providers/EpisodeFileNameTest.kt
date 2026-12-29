package com.ivor.openstream.data.streaming.providers

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EpisodeFileNameTest {
    private fun fits(name: String, season: Int, episode: Int, ownNumber: Int? = null) =
        runBlocking { fileNameFitsEpisode(name, season, episode) { ownNumber } }

    @Test
    fun `another episode is refused`() {
        val name = "Movies4u.Vip.The Apothecary Diaries-S01E19-1080p-[HIN-ENG-JAP].mkv"
        assertFalse(fits(name, 1, 60, ownNumber = 12))
        assertTrue(fits(name, 1, 19))
        assertFalse(fits("Jujutsu.Kaisen.S03E02.One.More.Time.720p.mkv", 1, 30, ownNumber = 6))
        assertFalse(fits("Breaking.Bad.S02E07.1080p.mkv", 3, 7 + 1))
    }

    @Test
    fun `a file numbered by its real season is kept`() {
        assertTrue(fits("Solo_Leveling_S02E06_Dont_Look_Down_on_My_Guys_1080p.mp4", 1, 18, ownNumber = 6))
        assertTrue(fits("One Piece S01E900 1080p.mkv", 21, 900))
    }

    @Test
    fun `names that say nothing or cover the episode are kept`() {
        assertTrue(fits("EP 7 DUB.mp4", 3, 7))
        assertTrue(fits("Dangal.2016.1080p.mkv", 1, 1))
        assertTrue(fits("Show.S01E01-E03.1080p.mkv", 1, 2))
        assertTrue(fits("Show S01E01E02.mkv", 1, 2))
    }

    @Test
    fun `file name is read from the header`() {
        assertEquals("A Show-S01E19.mkv", dispositionFileName("attachment; filename=\"A Show-S01E19.mkv\""))
        assertEquals("A.Show.S03E02.mkv", dispositionFileName("attachment; filename=A.Show.S03E02.mkv"))
        assertEquals("A Show S01E02.mkv", dispositionFileName("attachment; filename=\"x.mkv\"; filename*=UTF-8''A%20Show%20S01E02.mkv"))
        assertEquals(null, dispositionFileName("inline"))
    }
}
