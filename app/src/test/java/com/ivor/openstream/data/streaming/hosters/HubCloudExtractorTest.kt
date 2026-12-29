package com.ivor.openstream.data.streaming.hosters

import com.ivor.openstream.domain.model.StreamQuality
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

class HubCloudExtractorTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `parseHubCloudButtons extracts direct workers link and skips blocked links`() {
        val html = """
            <div class="card-header">[[ moviesdrives.com ]] Inception.2010.1080p.BluRay.Hindi-English.mkv</div>
            <i id="size">2.41 GB</i>
            <a href="https://tinyurl.com/Unblock-Ban-Site" class="btn">Tutorial</a>
            <a href="https://example.workers.dev/abc/Inception.mkv" class="btn">Download File [2.41 GB]</a>
            <a href="https://pixeldrain.dev/u/XyZ123" class="btn">PixelServer</a>
            <a href="https://t.me/channel" class="btn">Telegram</a>
        """.trimIndent()

        val links = HubCloudExtractor.parseHubCloudButtons(html)
        assertEquals(2, links.size)
        assertEquals("ZipDisk", links[0].label)
        assertEquals(StreamQuality.Q1080, links[0].quality)
        assertEquals("2.41 GB", links[0].sizeLabel)
        assertEquals("HubCloud - Pixeldrain", links[1].label)
    }

    @Test
    fun `findHubCloudNextUrl prefers hubcloud php link and falls back to var url`() {
        val html = """
            <a id="download" href="https://gamerxyt.com/hubcloud.php?host=hubcloud&id=abc">Download</a>
            <script>var url = 'https://other.example/step2';</script>
        """.trimIndent()

        assertEquals(
            "https://gamerxyt.com/hubcloud.php?host=hubcloud&id=abc",
            HubCloudExtractor.findHubCloudNextUrl(html, "https://hubcloud.mov/drive/abc")
        )
    }

    @Test
    fun `decodeRedirectPayload decodes double base64 rot13 base64 json`() {
        val target = "https://hubcloud.mov/drive/test123"
        val encodedTarget = b64(target)
        val payloadJson = """{"o":"$encodedTarget"}"""
        val wrapped = b64(b64(HubCloudExtractor.rot13(b64(payloadJson))))
        val html = """<script>s('o','$wrapped');</script>"""

        assertEquals(target, HubCloudExtractor.decodeRedirectPayload(html, json))
    }

    @Test
    fun `normalizePixeldrain converts u link to api download url`() {
        val normalized = HubCloudExtractor.normalizePixeldrain("https://pixeldrain.dev/u/AbCdEf12")
        assertNotNull(normalized)
        assertEquals("https://pixeldrain.dev/api/file/AbCdEf12?download", normalized?.url)
    }

    @Test
    fun `detectAudioLanguage identifies dual audio and single language`() {
        assertEquals("Hindi / English", HubCloudExtractor.detectAudioLanguage("Inception [Hindi & English] 1080p"))
        assertEquals("Hindi", HubCloudExtractor.detectAudioLanguage("Movie 2026 Hindi WEB-DL"))
        assertNull(HubCloudExtractor.detectAudioLanguage("Movie 2026 1080p BluRay"))
        assertTrue(HubCloudExtractor.isDirectMediaUrl("https://cdn.example/file.mkv?token=1"))
    }

    @Test
    fun `isNonPlayableContentType rejects html and zip archives`() {
        assertTrue(HubCloudExtractor.isNonPlayableContentType("text/html; charset=UTF-8"))
        assertTrue(HubCloudExtractor.isNonPlayableContentType("application/x-zip"))
        assertTrue(HubCloudExtractor.isNonPlayableContentType("application/zip"))
        assertEquals(false, HubCloudExtractor.isNonPlayableContentType("video/x-matroska"))
        assertEquals(false, HubCloudExtractor.isNonPlayableContentType("application/octet-stream"))
    }

    @Test
    fun `findHubCloudNextUrl decodes vcloud double base64 and hubcloud box token`() {
        val target = "https://vcloud.my/abc123?token=XYZ"
        val doubleEncoded = b64(b64(target))
        val vcloudHtml = """<script>var url = atob(atob('$doubleEncoded'));</script>"""
        assertEquals(target, HubCloudExtractor.findHubCloudNextUrl(vcloudHtml, "https://vcloud.my/abc123"))

        val boxHtml = """<a href="https://hubcloud.mov/box/3y9utcxhd7n2czz?t=a86faa005f91c04b">Continue</a>"""
        assertEquals(
            "https://hubcloud.mov/box/3y9utcxhd7n2czz?t=a86faa005f91c04b",
            HubCloudExtractor.findHubCloudNextUrl(boxHtml, "https://hubcloud.mov/box/3y9utcxhd7n2czz")
        )
    }

    @Test
    fun `parseHubCloudButtons unescapes html entities and falls back to title header`() {
        val html = """
            <title>Harry.Potter.S01E01.1080p.WEB-DL.HIN-ENG.mkv</title>
            <a href="https://acct.r2.cloudflarestorage.com/box/file?a=1&amp;b=2">Download [FSLv2 Server]</a>
        """.trimIndent()
        val links = HubCloudExtractor.parseHubCloudButtons(html)
        assertEquals(1, links.size)
        assertEquals("HubCloud - FSLv2", links[0].label)
        assertEquals("https://acct.r2.cloudflarestorage.com/box/file?a=1&b=2", links[0].url)
        assertEquals(StreamQuality.Q1080, links[0].quality)
        assertEquals("Harry.Potter.S01E01.1080p.WEB-DL.HIN-ENG.mkv", links[0].fileName)
    }

    private fun b64(value: String): String =
        Base64.getEncoder().encodeToString(value.toByteArray(Charsets.UTF_8))
}
