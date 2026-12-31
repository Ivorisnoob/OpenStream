package com.ivor.openstream.data.streaming.providers

import com.ivor.openstream.domain.model.MediaIdentity
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VegaMoviesProviderTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `parseSearchDocs extracts title permalink and imdb id`() {
        val raw = """
            {
              "found": 2,
              "hits": [
                {
                  "document": {
                    "post_title": "Download Inception (2010) Dual Audio {Hindi-English} 1080p",
                    "permalink": "/inception-2010-hindi-dubbed-full-hd/",
                    "imdb_id": ""
                  }
                },
                {
                  "document": {
                    "post_title": "Download Avengers: Endgame (2019) BluRay Dual Audio",
                    "permalink": "/download-avengers-endgame-2019/",
                    "imdb_id": "tt4154796"
                  }
                }
              ]
            }
        """.trimIndent()

        val docs = VegaMoviesProvider.parseSearchDocs(raw, json)
        assertEquals(2, docs.size)
        assertEquals("/inception-2010-hindi-dubbed-full-hd/", docs[0].permalink)
        assertEquals("tt4154796", docs[1].imdbId)
    }

    @Test
    fun `pickBestMatch prefers main movie over encore and 3d sharing same imdb id`() {
        val docs = listOf(
            VegaMoviesProvider.SearchDoc(
                "Download Avengers Endgame : Encore (2026) iMAX WEB-DL",
                "/encore/",
                "tt4154796"
            ),
            VegaMoviesProvider.SearchDoc(
                "Download Avengers: Endgame (2019) BluRay Dual Audio",
                "/main/",
                "tt4154796"
            ),
            VegaMoviesProvider.SearchDoc(
                "Download Avengers - Endgame (2019) 3D Movie",
                "/3d/",
                "tt4154796"
            )
        )
        val identity = MediaIdentity(
            tmdbId = 299534,
            tmdbType = "movie",
            title = "Avengers: Endgame",
            year = 2019,
            imdbId = "tt4154796"
        )
        val picked = VegaMoviesProvider.pickBestMatch(docs, identity, isTv = false)
        assertNotNull(picked)
        assertEquals("/main/", picked?.permalink)
    }

    @Test
    fun `extractTvNexDriveLinks selects matching season and skips batch zip`() {
        val html = """
            <main>
              <h3>Season 2 [Hindi (ORG) Multi] 1080p WEB-DL</h3>
              <a href="https://nexdrive.beer/s2ep/">Episode Links</a>
              <a href="https://nexdrive.beer/s2zip/">Batch/Zip [18GB]</a>
              <h3>Season 1 [Hindi (ORG) Multi-Audio] 1080p WEB-DL</h3>
              <a href="https://nexdrive.beer/s1ep/">Episode Links</a>
              <a href="https://nexdrive.beer/s1zip/">Batch/Zip [12GB]</a>
            </main>
        """.trimIndent()

        val links = VegaMoviesProvider.extractTvNexDriveLinks(html, "https://vegamoviez.im/show/", season = 1)
        assertEquals(listOf("https://nexdrive.beer/s1ep/"), links)
    }

    @Test
    fun `findEpisodeHostLinks matches padded episode numbers and prioritizes hubcloud then vcloud`() {
        val html = """
            <h4>-:Episodes: 1:-</h4>
            <a href="https://vcloud.my/ep1">V-Cloud</a>
            <a href="https://hubcloud.mov/box/ep1">HubCloud-Direct</a>
            <a href="https://fastdl.beer/embed?download=abc">G-Direct</a>
            <h4>-:Episodes: 02:-</h4>
            <a href="https://vcloud.my/ep2">V-Cloud</a>
            <a href="https://new26.gdtot.dad/file/123">G-Drive</a>
        """.trimIndent()

        val ep1 = VegaMoviesProvider.findEpisodeHostLinks(html, "https://nexdrive.beer/show/", episode = 1)
        assertEquals(listOf("https://hubcloud.mov/box/ep1", "https://vcloud.my/ep1"), ep1)

        val ep2 = VegaMoviesProvider.findEpisodeHostLinks(html, "https://nexdrive.beer/show/", episode = 2)
        assertEquals(listOf("https://vcloud.my/ep2"), ep2)
    }

    @Test
    fun `matchesSeason handles ranges and single season formats`() {
        assertTrue(VegaMoviesProvider.matchesSeason("Solo Leveling (Season 1 – 2)", 1))
        assertTrue(VegaMoviesProvider.matchesSeason("Solo Leveling (Season 1 – 2)", 2))
        assertTrue(VegaMoviesProvider.matchesSeason("Harry Potter S01 1080p", 1))
        assertEquals(false, VegaMoviesProvider.matchesSeason("Stranger Things Season 5", 1))
    }

    @Test
    fun `extractTvNexDriveLinks returns empty instead of wrong season when requested season is missing`() {
        val html = """
            <main>
              <h3>Season 1 [Hindi] 1080p WEB-DL</h3>
              <a href="https://nexdrive.beer/s1ep/">Episode Links</a>
              <h3>Season 2 [Hindi] 1080p WEB-DL</h3>
              <a href="https://nexdrive.beer/s2ep/">Episode Links</a>
            </main>
        """.trimIndent()

        val links = VegaMoviesProvider.extractTvNexDriveLinks(html, "https://vegamoviez.im/show/", season = 3)
        assertTrue(links.isEmpty())
    }

    @Test
    fun `pickBestMatch uses word boundaries so short titles do not match unrelated movies`() {
        val docs = listOf(
            VegaMoviesProvider.SearchDoc("Download Gravity (2013) 1080p", "/gravity/", null),
            VegaMoviesProvider.SearchDoc("Download It (2017) Dual Audio 1080p", "/it/", null)
        )
        val identity = MediaIdentity(tmdbId = 346364, tmdbType = "movie", title = "It", year = 2017)
        assertEquals("/it/", VegaMoviesProvider.pickBestMatch(docs, identity, isTv = false)?.permalink)

        val onlyGravity = listOf(
            VegaMoviesProvider.SearchDoc("Download Gravity (2013) 1080p", "/gravity/", null)
        )
        assertEquals(null, VegaMoviesProvider.pickBestMatch(onlyGravity, identity, isTv = false))
    }

    @Test
    fun `pickBestMatch allows s2 suffix without spin-off penalty`() {
        val docs = listOf(
            VegaMoviesProvider.SearchDoc("Download Solo Leveling: ReAwakening (2024)", "/reawakening/", null),
            VegaMoviesProvider.SearchDoc("Download Solo Leveling S02 1080p", "/s2/", null)
        )
        val identity = MediaIdentity(tmdbId = 127532, tmdbType = "tv", title = "Solo Leveling", season = 2)
        assertEquals("/s2/", VegaMoviesProvider.pickBestMatch(docs, identity, isTv = true)?.permalink)
    }
}
