package com.ivor.openstream.data.subtitles

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SpriteSubtitleFilterTest {

    @Test
    fun detectsSpriteAndThumbnailTracksByUriIdOrLabel() {
        assertTrue(isSpriteSubtitleTrack(uriOrPath = "https://cdn.example.com/thumbs/sprite-001.vtt"))
        assertTrue(isSpriteSubtitleTrack(uriOrPath = "https://cdn.example.com/vtt/Thumbnails.vtt"))
        assertTrue(isSpriteSubtitleTrack(id = "sprite-track-0"))
        assertTrue(isSpriteSubtitleTrack(label = "Storyboard Thumbnails"))
        assertFalse(isSpriteSubtitleTrack(uriOrPath = "https://cdn.example.com/subs/en.vtt", id = "sub_en", label = "English"))
    }

    @Test
    fun detectsStoryboardXywhCuesAndVttContent() {
        val storyboardVtt = """
            WEBVTT

            00:00:00.000 --> 00:00:05.000
            thumbs/sprite-001.jpg#xywh=480,540,160,90

            00:00:05.000 --> 00:00:10.000
            thumbs/sprite-001.jpg#xywh=640,540,160,90
        """.trimIndent()

        assertTrue(isSpriteStoryboardCue("thumbs/sprite-001.jpg#xywh=480,540,160,90"))
        assertTrue(isSpriteStoryboardVtt(storyboardVtt))
        assertEquals(emptyList<SubtitleCue>(), parseSubtitles(storyboardVtt))
    }

    @Test
    fun legitimateVttSrtAndAssTracksParseNormally() {
        val legitimateVtt = """
            WEBVTT

            00:00:01.000 --> 00:00:03.500
            Hello, world!
        """.trimIndent()

        val legitimateSrt = """
            1
            00:00:01,000 --> 00:00:03,500
            Hello from SRT!
        """.trimIndent()

        val legitimateAss = """
            [Script Info]
            Title: Test

            [Events]
            Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text
            Dialogue: 0,0:00:01.00,0:00:03.50,Default,,0,0,0,,{\i1}Hello from ASS!{\i0}
        """.trimIndent()

        assertFalse(isSpriteStoryboardVtt(legitimateVtt))
        assertEquals(listOf(SubtitleCue(1000L, 3500L, "Hello, world!")), parseSubtitles(legitimateVtt))
        assertEquals(listOf(SubtitleCue(1000L, 3500L, "Hello from SRT!")), parseSubtitles(legitimateSrt))
        assertEquals(listOf(SubtitleCue(1000L, 3500L, "Hello from ASS!")), parseSubtitles(legitimateAss))
    }
}
