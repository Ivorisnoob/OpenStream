package com.ivor.openstream.data.streaming

import com.ivor.openstream.domain.model.StreamQuality
import com.ivor.openstream.domain.model.VideoServer
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * The probe is what stops a prefetched episode from opening on a dead link: it must accept a
 * source that serves media and reject every way a source can look alive but play nothing.
 */
class StreamProbeTest {
    private lateinit var server: MockWebServer
    private val probe = StreamProbe(OkHttpClient())

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun isPlayable(
        url: String,
        headers: Map<String, String> = emptyMap(),
        mimeType: String? = null
    ): Boolean = runBlocking {
        probe.isPlayable(
            VideoServer(
                id = "s",
                providerId = "p",
                providerName = "Provider",
                name = "Source",
                url = url,
                quality = StreamQuality.Q1080,
                headers = headers,
                mimeType = mimeType
            )
        )
    }

    private fun text(body: String, contentType: String = "text/plain") =
        MockResponse().setResponseCode(200).setHeader("Content-Type", contentType).setBody(body)

    private fun segment(bytes: Int = 188) =
        MockResponse().setResponseCode(206).setBody(String(ByteArray(bytes) { 0x47 }))

    @Test
    fun hlsMediaPlaylistWithALiveSegmentIsPlayable() {
        server.enqueue(text("#EXTM3U\n#EXT-X-TARGETDURATION:4\n#EXTINF:4,\nseg1.ts\n#EXT-X-ENDLIST", "application/vnd.apple.mpegurl"))
        server.enqueue(segment())

        assertTrue(isPlayable(server.url("/hls/index.m3u8").toString()))

        assertEquals("/hls/index.m3u8", server.takeRequest().path)
        assertEquals("/hls/seg1.ts", server.takeRequest().path)
    }

    @Test
    fun masterPlaylistIsFollowedToItsFirstVariantAndSegment() {
        server.enqueue(
            text(
                "#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=800000,RESOLUTION=640x360\nlow/index.m3u8\n" +
                    "#EXT-X-STREAM-INF:BANDWIDTH=2400000,RESOLUTION=1920x1080\nhigh/index.m3u8",
                "application/vnd.apple.mpegurl"
            )
        )
        server.enqueue(text("#EXTM3U\n#EXTINF:4,\npart1.ts\n#EXT-X-ENDLIST", "application/vnd.apple.mpegurl"))
        server.enqueue(segment())

        assertTrue(isPlayable(server.url("/master.m3u8").toString()))

        server.takeRequest() // master
        assertEquals("/low/index.m3u8", server.takeRequest().path)
        assertEquals("/low/part1.ts", server.takeRequest().path)
    }

    @Test
    fun aPlaylistWhoseSegmentsAreGoneIsNotPlayable() {
        server.enqueue(text("#EXTM3U\n#EXT-X-TARGETDURATION:4\n#EXTINF:4,\nseg1.ts\n#EXT-X-ENDLIST", "application/vnd.apple.mpegurl"))
        server.enqueue(MockResponse().setResponseCode(404))

        assertFalse(isPlayable(server.url("/hls/index.m3u8").toString()))
    }

    @Test
    fun aPlaylistWithNoSegmentsIsNotPlayable() {
        server.enqueue(text("#EXTM3U\n#EXT-X-ENDLIST", "application/vnd.apple.mpegurl"))

        assertFalse(isPlayable(server.url("/hls/index.m3u8").toString()))
    }

    @Test
    fun anHtmlErrorPageIsNotPlayable() {
        server.enqueue(text("<!DOCTYPE html><html><body>Link expired</body></html>", "text/html"))

        assertFalse(isPlayable(server.url("/movie.mp4").toString()))
    }

    @Test
    fun aJsonErrorIsNotPlayable() {
        server.enqueue(text("{\"error\":\"token expired\"}", "application/json"))

        assertFalse(isPlayable(server.url("/movie.mp4").toString()))
    }

    @Test
    fun aMissingFileIsNotPlayable() {
        server.enqueue(MockResponse().setResponseCode(404))

        assertFalse(isPlayable(server.url("/movie.mp4").toString()))
    }

    @Test
    fun aForbiddenHostIsNotPlayable() {
        server.enqueue(MockResponse().setResponseCode(403))

        assertFalse(isPlayable(server.url("/movie.mp4").toString()))
    }

    @Test
    fun aProgressiveFileIsPlayable() {
        server.enqueue(
            MockResponse().setResponseCode(206)
                .setHeader("Content-Type", "video/mp4")
                .setBody("....ftypisom....mdat")
        )

        assertTrue(isPlayable(server.url("/movie.mp4").toString()))
    }

    @Test
    fun aDashManifestIsPlayable() {
        server.enqueue(
            MockResponse().setResponseCode(200)
                .setHeader("Content-Type", "application/dash+xml")
                .setBody("<?xml version=\"1.0\"?><MPD xmlns=\"urn:mpeg:dash:schema:mpd:2011\"></MPD>")
        )

        assertTrue(isPlayable(server.url("/manifest.mpd").toString()))
    }

    @Test
    fun playbackHeadersAreSentToTheSource() {
        server.enqueue(text("#EXTM3U\n#EXTINF:4,\nseg1.ts\n#EXT-X-ENDLIST", "application/vnd.apple.mpegurl"))
        server.enqueue(segment())

        assertTrue(
            isPlayable(
                server.url("/hls/index.m3u8").toString(),
                headers = mapOf("Referer" to "https://site.example/watch/1")
            )
        )
        assertEquals("https://site.example/watch/1", server.takeRequest().getHeader("Referer"))
    }

    @Test
    fun aHlsSegmentRequestHonoursItsByteRange() {
        server.enqueue(
            text(
                "#EXTM3U\n#EXT-X-VERSION:4\n#EXTINF:4,\n#EXT-X-BYTERANGE:1024@2048\nseg.ts\n#EXT-X-ENDLIST",
                "application/vnd.apple.mpegurl"
            )
        )
        server.enqueue(segment())

        assertTrue(isPlayable(server.url("/hls/index.m3u8").toString()))

        server.takeRequest() // playlist
        assertEquals("bytes=2048-3071", server.takeRequest().getHeader("Range"))
    }

    @Test
    fun encryptedHlsPlaylistWithDeadKeyUriIsNotPlayable() {
        server.enqueue(
            text(
                "#EXTM3U\n#EXT-X-TARGETDURATION:4\n#EXT-X-KEY:METHOD=AES-128,URI=\"key.bin\"\n#EXTINF:4,\nseg1.ts\n#EXT-X-ENDLIST",
                "application/vnd.apple.mpegurl"
            )
        )
        server.enqueue(MockResponse().setResponseCode(403))

        assertFalse(isPlayable(server.url("/hls/index.m3u8").toString()))
    }

    @Test
    fun plaintextErrorBodyIsNotPlayable() {
        server.enqueue(text("Not found", "text/plain"))

        assertFalse(isPlayable(server.url("/movie.mp4").toString()))
    }
}
