package com.ivor.openstream.data.repository

import com.ivor.openstream.data.streaming.IdMappingService
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenSubtitlesRankingTest {

    @Test
    fun `isExactSeasonEpisodeMatch matches SxxExx and NxNN without false positives`() {
        assertTrue(OpenSubtitlesRepository.isExactSeasonEpisodeMatch("Bleach.S02E20.1080p.WEB.H264", 2, 20))
        assertTrue(OpenSubtitlesRepository.isExactSeasonEpisodeMatch("[SubsPlease] Bleach - S2E20 (1080p)", 2, 20))
        assertTrue(OpenSubtitlesRepository.isExactSeasonEpisodeMatch("Bleach 2x20 [720p]", 2, 20))

        assertFalse(OpenSubtitlesRepository.isExactSeasonEpisodeMatch("[Judas] Bleach - 220", 2, 20))
        assertFalse(OpenSubtitlesRepository.isExactSeasonEpisodeMatch("Bleach.S02E201.1080p", 2, 20))
        assertFalse(OpenSubtitlesRepository.isExactSeasonEpisodeMatch("Bleach.S01E20.1080p", 2, 20))
    }

    @Test
    fun `boosts exact SxxExx matches above higher-download absolute files when season greater than 1`() {
        val repo = OpenSubtitlesRepository(
            idMappingService = IdMappingService(
                tmdbApi = java.lang.reflect.Proxy.newProxyInstance(
                    com.ivor.openstream.data.remote.TmdbApi::class.java.classLoader,
                    arrayOf(com.ivor.openstream.data.remote.TmdbApi::class.java)
                ) { _, _, _ -> null } as com.ivor.openstream.data.remote.TmdbApi,
                mappingDao = java.lang.reflect.Proxy.newProxyInstance(
                    com.ivor.openstream.data.local.dao.IdMappingDao::class.java.classLoader,
                    arrayOf(com.ivor.openstream.data.local.dao.IdMappingDao::class.java)
                ) { _, _, _ -> null } as com.ivor.openstream.data.local.dao.IdMappingDao
            ),
            client = OkHttpClient(),
            json = Json { ignoreUnknownKeys = true }
        )

        val candidates = listOf(
            OpenSubtitlesRepository.OpenSubtitle(
                fileId = "1",
                url = "https://example.com/1.srt.gz",
                format = "srt",
                languageName = "English",
                languageCode = "en",
                hearingImpaired = false,
                downloads = 5000,
                release = "[Judas] Bleach - 220"
            ),
            OpenSubtitlesRepository.OpenSubtitle(
                fileId = "2",
                url = "https://example.com/2.srt.gz",
                format = "srt",
                languageName = "English",
                languageCode = "en",
                hearingImpaired = false,
                downloads = 50,
                release = "Bleach.TYBW.S02E20.1080p.WEB"
            )
        )

        val rankedSeason2 = with(repo) { candidates.toDtos(maxPerLanguage = 3, season = 2, episode = 20) }
        assertEquals("os_2", rankedSeason2.first().id)

        val rankedSeason1 = with(repo) { candidates.toDtos(maxPerLanguage = 3, season = 1, episode = 20) }
        assertEquals("os_1", rankedSeason1.first().id)
    }
}
