package com.ivor.openstream.data.streaming.providers

import com.ivor.openstream.domain.model.MediaIdentity
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MoviesDriveProviderTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `parseSearchDocs reads typesense json response`() {
        val body = """
            {
              "hits": [
                {
                  "document": {
                    "post_title": "Inception (2010) BluRay [Hindi & English] 4K 1080p",
                    "permalink": "/inception-2010/",
                    "imdb_id": "tt1375666"
                  }
                }
              ]
            }
        """.trimIndent()

        val docs = MoviesDriveProvider.parseSearchDocs(body, json)
        assertEquals(1, docs.size)
        assertEquals("/inception-2010/", docs[0].permalink)
        assertEquals("tt1375666", docs[0].imdbId)
    }

    @Test
    fun `pickBestMatch matches movie by imdb and tv by season range`() {
        val movieDocs = listOf(
            MoviesDriveProvider.SearchDoc("Other Movie (2010)", "/other/", "tt0000001"),
            MoviesDriveProvider.SearchDoc("Inception (2010)", "/inception-2010/", "tt1375666")
        )
        val movie = MediaIdentity(tmdbId = 27205, tmdbType = "movie", imdbId = "tt1375666", title = "Inception", year = 2010)
        assertEquals("/inception-2010/", MoviesDriveProvider.pickBestMatch(movieDocs, movie, isTv = false)?.permalink)

        val tvDocs = listOf(
            MoviesDriveProvider.SearchDoc("El Camino: A Breaking Bad Movie (2019)", "/el-camino/", null),
            MoviesDriveProvider.SearchDoc("Download Breaking Bad (Season 1 - 5) Complete", "/breaking-bad-s1-5/", null)
        )
        val tv = MediaIdentity(tmdbId = 1396, tmdbType = "tv", title = "Breaking Bad", season = 3, episode = 2)
        val matchedTv = MoviesDriveProvider.pickBestMatch(tvDocs, tv, isTv = true)
        assertNotNull(matchedTv)
        assertEquals("/breaking-bad-s1-5/", matchedTv?.permalink)
    }

    @Test
    fun `matchesSeason supports single season and ranges`() {
        assertTrue(MoviesDriveProvider.matchesSeason("Breaking Bad (Season 1 - 5) Complete", 3))
        assertTrue(MoviesDriveProvider.matchesSeason("Show S02 1080p", 2))
        assertFalse(MoviesDriveProvider.matchesSeason("Show (Season 1 - 2)", 4))
    }

    @Test
    fun `extractMovieHosterLinks finds h5 anchors`() {
        val html = """
            <h5><a href="https://mdrive.lol/archive/21123/">480p Download</a></h5>
            <h5><a href="/archive/21124/">720p Download</a></h5>
        """.trimIndent()

        val links = MoviesDriveProvider.extractMovieHosterLinks(html, "https://new8.moviesdrive.cyou/inception-2010/")
        assertEquals(
            listOf("https://mdrive.lol/archive/21123/", "https://new8.moviesdrive.cyou/archive/21124/"),
            links
        )
    }

    @Test
    fun `findSeasonLinks and findEpisodeLinks handle sibling h5 link rows`() {
        val seriesHtml = """
            <h5>Harry Potter (Season 1) WEB-DL [Hindi - English] 480p</h5>
            <h5><a href="https://mdrive.lol/archive/28422/">480p Single Episode</a></h5>
            <h5>Harry Potter (Season 2) WEB-DL 720p</h5>
            <h5><a href="https://mdrive.lol/archive/29999/">720p Single Episode</a></h5>
        """.trimIndent()
        assertEquals(
            listOf("https://mdrive.lol/archive/28422/"),
            MoviesDriveProvider.findSeasonLinks(seriesHtml, "https://new8.moviesdrive.cyou/harry-potter-season-1-2026/", 1)
        )

        val epHtml = """
            <h5>EP01 &ndash; 480p [241.27 MB]</h5>
            <h5><a href="https://hubcloud.mov/drive/eoanel3qqyya34d">HubCloud</a></h5>
            <h5><a href="https://gdflix.vip/file/Lj5SoH0kGlnOiTP">GDFliX</a></h5>
            <h5>EP02 &ndash; 480p [246.08 MB]</h5>
            <h5><a href="https://hubcloud.mov/drive/qlxdxtzdldpxito">HubCloud</a></h5>
        """.trimIndent()
        assertEquals(
            listOf("https://hubcloud.mov/drive/eoanel3qqyya34d", "https://gdflix.vip/file/Lj5SoH0kGlnOiTP"),
            MoviesDriveProvider.findEpisodeLinks(epHtml, "https://mdrive.lol/archive/28422/", 1, 1)
        )
    }

    @Test
    fun `pickBestMatch prefers dual audio series over regional watch online page`() {
        val docs = listOf(
            MoviesDriveProvider.SearchDoc("Download Fallout (Season 1) Telugu Dubbed WEBRip 1080p Watch Online", "/fallout-season-1-3/", null),
            MoviesDriveProvider.SearchDoc("Download Fallout (Season 1) Dual Audio {Hindi-English} WeB-DL 480p | 720p | 1080p", "/fallout-season-1/", null)
        )
        val tv = MediaIdentity(tmdbId = 106379, tmdbType = "tv", title = "Fallout", season = 1, episode = 1)
        assertEquals("/fallout-season-1/", MoviesDriveProvider.pickBestMatch(docs, tv, isTv = true)?.permalink)
    }

    @Test
    fun `pickBestMatch prefers main series over spinoffs and findSeasonLinks skips zip and recovery links`() {
        val docs = listOf(
            MoviesDriveProvider.SearchDoc("Stranger Things: Tales from '85 (2026) Season 1 - 2", "/tales-from-85/", null),
            MoviesDriveProvider.SearchDoc("Stranger Things (Season 1) Dual Audio", "/stranger-things-season-1/", null)
        )
        val tv = MediaIdentity(tmdbId = 66732, tmdbType = "tv", title = "Stranger Things", season = 1, episode = 1)
        assertEquals("/stranger-things-season-1/", MoviesDriveProvider.pickBestMatch(docs, tv, isTv = true)?.permalink)

        val seasonHtml = """
            <h5>Stranger Things (Season 1) 480p</h5>
            <h5><a href="https://mdrive.lol/archive/100/">480p Single Episode</a></h5>
            <h5><a href="https://mdrive.lol/archive/101/">480p Zip [1.7GB]</a></h5>
            <h5><a href="https://hubcloud.ist/drive/search-recover.php?from_ac=abc">720p Single Episode</a></h5>
            <h5><a href="https://playdrive.vip/e/xyz">WATCH ONLINE</a></h5>
            <h5><a href="https://mdrive.lol/archive/102/">1080p Single Episode</a></h5>
        """.trimIndent()
        assertEquals(
            listOf("https://mdrive.lol/archive/100/", "https://mdrive.lol/archive/102/"),
            MoviesDriveProvider.findSeasonLinks(seasonHtml, "https://new8.moviesdrive.cyou/stranger-things-season-1/", 1)
        )
    }
}
