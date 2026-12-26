package com.ivor.openstream.presentation.player.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CaptionReplayTest {
    private fun track(label: String, language: String?, index: Int = 0) =
        SubtitleOption(label = label, trackIndex = index, groupIndex = 0, url = if (index == -1) "https://example.com/$label" else null, language = language)

    @Test
    fun `picks the words being said, from the video itself when it can`() {
        val signs = track("English (Signs)", "en")
        val file = track("English file", "en", index = -1)
        val own = track("English", "eng")
        val hindi = track("Hindi", "hi")
        val all = listOf(signs, file, own, hindi)

        assertEquals(own, captionForReplay(all, preferred = null, spoken = "en"))
        assertEquals(hindi, captionForReplay(all, preferred = SUBTITLES_OFF, spoken = "hi"))
        assertEquals(hindi, captionForReplay(all, preferred = "hi", spoken = "en"))
        assertEquals(own, captionForReplay(all, preferred = null, spoken = "fr"))
        assertEquals(file, captionForReplay(listOf(signs, file), preferred = null, spoken = "en"))
        assertNull(captionForReplay(listOf(hindi), preferred = null, spoken = "en"))
    }

    @Test
    fun `ends back where it was asked, or after a jump elsewhere`() {
        val replay = CaptionReplay(track("English", "en"), untilMs = 600_000)
        assertFalse(replay.isOver(588_500))
        assertFalse(replay.isOver(560_000))
        assertTrue(replay.isOver(600_000))
        assertTrue(replay.isOver(0))
    }
}
