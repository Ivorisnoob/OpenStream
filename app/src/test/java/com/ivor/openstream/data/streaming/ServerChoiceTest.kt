package com.ivor.openstream.data.streaming

import com.ivor.openstream.domain.model.StreamAudio
import com.ivor.openstream.domain.model.StreamQuality
import com.ivor.openstream.domain.model.VideoServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ServerChoiceTest {
    private val englishDub = server("dub", StreamAudio.DUB, "English")

    @Test
    fun aFailedDubIsReplacedByTheSameDubBeforeBetterRankedOnes() {
        val servers = listOf(
            server("sub", StreamAudio.SUB),
            server("hindi", StreamAudio.DUB, "Hindi"),
            server("multi", StreamAudio.MULTI),
            server("english", StreamAudio.DUB, "english", StreamQuality.Q720)
        )
        assertEquals("english", standIn(englishDub, servers))
        assertEquals("multi", standIn(englishDub, servers.dropLast(1)))
        assertEquals("sub", standIn(englishDub, servers.take(2)))
    }

    @Test
    fun aDeadLinkIsTheLastResortEvenInTheSameLanguage() {
        val servers = listOf(server("english", StreamAudio.DUB, "English"), server("sub", StreamAudio.SUB))
        assertEquals("sub", ServerChoice.standIn(englishDub, servers) { it.id == "english" }?.id)
    }

    @Test
    fun rawAndSubtitledStreamsSpeakTheSameAndUnlabelledOnesKeepTheirOrder() {
        val sub = server("playing", StreamAudio.SUB)
        assertEquals("raw", standIn(sub, listOf(englishDub, server("raw", StreamAudio.RAW))))
        val plain = server("playing", StreamAudio.UNKNOWN)
        assertEquals("a", standIn(plain, listOf(server("a", StreamAudio.UNKNOWN), server("b", StreamAudio.UNKNOWN))))
    }

    @Test
    fun lighterIsTheNextQualityDownInTheSameLanguage() {
        val servers = listOf(
            englishDub,
            server("sub720", StreamAudio.SUB, null, StreamQuality.Q720),
            server("unknown", StreamAudio.DUB, "English", StreamQuality.UNKNOWN),
            server("dub360", StreamAudio.DUB, "English", StreamQuality.Q360),
            server("dub480", StreamAudio.DUB, "English", StreamQuality.Q480)
        )
        assertEquals("dub480", ServerChoice.lighter(englishDub, servers)?.id)
        assertNull(ServerChoice.lighter(englishDub, servers.take(3)))
    }

    private fun standIn(wanted: VideoServer, servers: List<VideoServer>) =
        ServerChoice.standIn(wanted, servers) { false }?.id

    private fun server(
        id: String,
        audio: StreamAudio,
        language: String? = null,
        quality: StreamQuality = StreamQuality.Q1080
    ) = VideoServer(
        id = id, providerId = "p", providerName = "P", name = id, url = "https://example.com/$id.m3u8",
        quality = quality, audio = audio, audioLanguage = language
    )
}
