package com.ivor.openstream.data.streaming.anime

import com.ivor.openstream.domain.model.SkipType
import com.ivor.openstream.domain.model.StreamAudio
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MiruroProviderTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `parseMiruroEpisodeLinks orders providers sun then hop then bee and matches episode number`() {
        val raw = """
            {
              "providers": {
                "bee": {
                  "episodes": {
                    "sub": [{"id": "watch/bee/154587/sub/anikoto-1", "number": 1}],
                    "dub": [{"id": "watch/bee/154587/dub/anikoto-1", "number": 1}]
                  }
                },
                "hop": {
                  "episodes": {
                    "sub": [{"id": "watch/hop/154587/sub/kickassanime-1", "number": 1}]
                  }
                },
                "sun": {
                  "episodes": {
                    "sub": [{"id": "watch/sun/154587/sub/icarus-1", "number": 1}, {"id": "watch/sun/154587/sub/icarus-2", "number": 2}],
                    "dub": [{"id": "watch/sun/154587/dub/icarus-1", "number": 1}]
                  }
                }
              }
            }
        """.trimIndent()

        val links = parseMiruroEpisodeLinks(raw, episode = 1, json = json)

        assertEquals(
            listOf(
                MiruroEpisodeLink("sun", StreamAudio.SUB, "sub", "watch/sun/154587/sub/icarus-1"),
                MiruroEpisodeLink("sun", StreamAudio.DUB, "dub", "watch/sun/154587/dub/icarus-1"),
                MiruroEpisodeLink("hop", StreamAudio.SUB, "sub", "watch/hop/154587/sub/kickassanime-1"),
                MiruroEpisodeLink("bee", StreamAudio.SUB, "sub", "watch/bee/154587/sub/anikoto-1"),
                MiruroEpisodeLink("bee", StreamAudio.DUB, "dub", "watch/bee/154587/dub/anikoto-1")
            ),
            links
        )
    }

    @Test
    fun `parseMiruroWatchPayload sorts by priority, drops inactive streams, and reads subtitles and skip timings`() {
        val raw = """
            {
              "streams": [
                {"url": "https://cdn.example/inactive.m3u8", "type": "hls", "server": "dead", "priority": 0, "isActive": false},
                {"url": "https://vault.example/pl.m3u8", "type": "hls", "server": "vault-7", "referer": "https://ultracloud.cc/", "priority": 3, "isActive": true},
                {"url": "https://s1.example/pl.m3u8", "type": "hls", "server": "icarus-3-1", "referer": "https://www.miruro.to/", "priority": 1, "isActive": true}
              ],
              "subtitles": [
                {"file": "https://subs.example/en.jpeg", "label": "English (United States)", "language": "en"},
                {"file": "https://subs.example/ja.jpeg", "label": "Japanese", "language": "ja"},
                {"file": "https://subs.example/zh.jpeg", "label": "Chinese", "language": "ch"},
                {"file": "https://subs.example/id.jpeg", "label": "Indonesian", "language": "in"}
              ],
              "intro": {"start": 10.5, "end": 95.0},
              "outro": {"start": 1320.0, "end": 1410.0}
            }
        """.trimIndent()

        val payload = parseMiruroWatchPayload(raw, json)
        assertNotNull(payload)
        payload!!

        assertEquals(2, payload.streams.size)
        assertEquals("icarus-3-1", payload.streams[0].server)
        assertEquals("https://ultracloud.cc/", payload.vaultReferer)

        assertEquals(listOf("en", "ja", "zh", "id"), payload.subtitles.map { it.language })
        assertEquals(2, payload.skipSegments.size)
        assertEquals(SkipType.INTRO, payload.skipSegments[0].type)
        assertEquals(10_500L, payload.skipSegments[0].startMs)
        assertEquals(95_000L, payload.skipSegments[0].endMs)
        assertEquals(SkipType.CREDITS, payload.skipSegments[1].type)
    }

    @Test
    fun `miruroSubtitleHeaders uses vault referer for disguised image subtitles and stream referer for vtt`() {
        val assHeaders = miruroSubtitleHeaders(
            subtitleUrl = "https://drift.example/a/abc123.jpeg",
            streamReferer = "https://www.miruro.to/",
            vaultReferer = "https://ultracloud.cc/"
        )
        assertEquals("https://ultracloud.cc/", assHeaders["Referer"])
        assertEquals("https://ultracloud.cc", assHeaders["Origin"])

        val vttHeaders = miruroSubtitleHeaders(
            subtitleUrl = "https://subst.krussdomi.com/sub.vtt",
            streamReferer = "https://krussdomi.com/",
            vaultReferer = null
        )
        assertEquals("https://krussdomi.com/", vttHeaders["Referer"])
        assertEquals("https://krussdomi.com", vttHeaders["Origin"])
        assertTrue(vttHeaders.containsKey("User-Agent"))
    }
}
