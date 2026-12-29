package com.ivor.openstream.data.streaming.anime

import com.ivor.openstream.domain.model.StreamQuality
import org.junit.Assert.assertEquals
import org.junit.Test

class AnimeSiteParsingTest {

    @Test
    fun `megaplay payload decrypts to the stream file`() {
        // Captured from megaplay.buzz/stream/getSourcesNew (Frieren episode 1, tcdn server).
        val enc = "wdeBruh3qqn_i5wUNnyaPf4C_ZqTXgr0fSawVujYvQ83aeKbKNaav8LzVZBqxz9ib5tKkVkiKceQ9tJYbIzlNe1R5Z-l9lVHXscUFwh7yprh8JX7xVXx9rLpb5Hl_JZDgnHW2cvM0y_iKN1_TYG_RkCOsl5oxep02JtCZZw2za0"

        assertEquals(
            """{"file":"https://megap.mikora.top/bb6d2babd7797d94d8f4a8600bc9b44e/b7d51fb7e838ee9b60dcdb34b953bc07/master.m3u8"}""",
            MegaplayExtractor.decrypt(enc)
        )
    }

    @Test
    fun `packed kwik script unpacks to its playlist url`() {
        val packed = "eval(function(p,a,c,k,e,d){return p}('0 1=\\'2\\';',3,3,'const|source|https://cdn.example/stream/uwu.m3u8'.split('|'),0,{}))"

        assertEquals("const source='https://cdn.example/stream/uwu.m3u8';", PackerUnpacker.unpack(packed))
    }

    @Test
    fun `unpacked words above radix 36 use letters past z`() {
        // Radix 62: index 36 encodes as 'A', index 61 as 'Z'.
        val words = List(62) { "w$it" }.joinToString("|")
        val packed = "}('A Z 1',62,62,'$words'.split('|'),0,{}))"

        assertEquals("w36 w61 w1", PackerUnpacker.unpack(packed))
    }

    @Test
    fun `master playlist quality is its tallest rendition`() {
        val playlist = """
            #EXTM3U
            #EXT-X-STREAM-INF:BANDWIDTH=800000,RESOLUTION=1280x720
            720.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=1800112,RESOLUTION=1920x1080
            1080.m3u8
            #EXT-X-I-FRAME-STREAM-INF:BANDWIDTH=49071,RESOLUTION=640x360,URI="iframes.m3u8"
        """.trimIndent()

        assertEquals(StreamQuality.Q1080, bestPlaylistQuality(playlist))
    }

    @Test
    fun `episode data attributes are read from anikoto tags`() {
        val tag = """<a href="#" data-id="97908" data-num="1" data-mal="52991" data-ids="SUR=" class="active">"""

        assertEquals(
            mapOf("id" to "97908", "num" to "1", "mal" to "52991", "ids" to "SUR="),
            dataAttributes(tag)
        )
    }

    @Test
    fun `anipm beta folder moves the id in front of the watch slug`() {
        assertEquals("21-one-piece", anipmBetaFolder("/watch/one-piece-21", 21))
        assertEquals(
            "180136-the-exiled-heavy-knight-knows-how-to-game-the-system",
            anipmBetaFolder("/watch/the-exiled-heavy-knight-knows-how-to-game-the-system-180136", 180136)
        )
        // A nested route still resolves from its last segment.
        assertEquals("21-one-piece", anipmBetaFolder("/watch/anime/one-piece-21/", 21))
    }

    @Test
    fun `anipm beta folder is rejected when it is not this title`() {
        assertEquals(null, anipmBetaFolder("/watch/one-piece-21", 22))
        assertEquals(null, anipmBetaFolder("/watch/one-piece", 21))
        assertEquals(null, anipmBetaFolder(null, 21))
    }

    @Test
    fun `anipm library folder reads the authoritative cdn folder`() {
        val library = """
            {
              "built": "2026-11-27T09:29:04.363Z",
              "titles": [
                {"id": 21, "title": "One Piece", "lib": {"folder": "21-one-piece", "eps": [1]}},
                {"id": 185575, "title": "My Awkward Senpai", "lib": {"folder": "185575-awkward-senpai", "eps": [1, 2]}},
                {"id": 999, "title": "No folder", "lib": {"eps": [1]}}
              ]
            }
        """.trimIndent()

        assertEquals("185575-awkward-senpai", anipmLibraryFolder(library, 185575))
        assertEquals("21-one-piece", anipmLibraryFolder(library, 21))
        assertEquals(null, anipmLibraryFolder(library, 999))
        assertEquals(null, anipmLibraryFolder(library, 123456))
        assertEquals(null, anipmLibraryFolder("{}", 185575))
        assertEquals(null, anipmLibraryFolder("not json", 185575))
    }

    @Test
    fun `extractSettlarToken and parseSettlarEmbedSession handle extensionless media urls`() {
        val (origin, token) = extractSettlarToken("https://embed.settlar.io/embed/v1?t=2.abcDEF_123")!!
        assertEquals("https://embed.settlar.io", origin)
        assertEquals("2.abcDEF_123", token)
        assertEquals(null, extractSettlarToken("http://embed.settlar.io/embed/v1?t=2.abc"))

        val payloadJson = """
            {
              "sessionId": "viewer",
              "source": "https://media.settlar.io/v1/object/v2.token.sig",
              "kind": "hls",
              "subtitles": [
                {"url": "https://media.settlar.io/v1/object/v2.sub.sig", "label": "English", "srclang": "en"},
                {"vttUrl": "https://media.settlar.io/v1/object/v2.jp.sig", "label": "Japanese", "srclang": "ja"}
              ]
            }
        """.trimIndent()
        val parsed = parseSettlarEmbedSession(payloadJson)!!
        assertEquals("https://media.settlar.io/v1/object/v2.token.sig", parsed.source)
        assertEquals("hls", parsed.kind)
        assertEquals(2, parsed.subtitles.size)
        assertEquals("en", parsed.subtitles[0].language)
        assertEquals("Japanese", parsed.subtitles[1].label)
    }
}
