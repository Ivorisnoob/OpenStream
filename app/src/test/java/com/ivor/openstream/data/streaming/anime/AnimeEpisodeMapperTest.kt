package com.ivor.openstream.data.streaming.anime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AnimeEpisodeMapperTest {

    @Test
    fun `parses PlexAniBridge mappings and resolves Bleach S02E20 to TYBW The Separation ep 7`() {
        val sampleJson = """
            {
              "269": {
                "tmdb_show_id": 30984,
                "tmdb_mappings": { "s1": "e1-e366" }
              },
              "116674": {
                "tmdb_show_id": 30984,
                "tmdb_mappings": { "s2": "e1-e13" }
              },
              "159322": {
                "tmdb_show_id": 30984,
                "tmdb_mappings": { "s2": "e14-e26" }
              },
              "169755": {
                "tmdb_show_id": 30984,
                "tmdb_mappings": { "s2": "e27-e40" }
              }
            }
        """.trimIndent()

        val index = AnimeEpisodeMapper.parsePlexAniBridgeIndex(sampleJson)
        val bleachEntries = index[30984].orEmpty()
        assertEquals(4, bleachEntries.size)

        fun resolve(season: Int, episode: Int): Pair<Int, Int>? {
            val key = "s$season"
            for (entry in bleachEntries) {
                val expr = entry.tmdbMappings[key] ?: continue
                val mapped = AnimeEpisodeMapper.resolvePlexAniBridgeEpisode(expr, episode) ?: continue
                return entry.anilistId to mapped
            }
            return null
        }

        assertEquals(269 to 220, resolve(1, 220))
        assertEquals(116674 to 1, resolve(2, 1))
        assertEquals(116674 to 13, resolve(2, 13))
        assertEquals(159322 to 1, resolve(2, 14))
        assertEquals(159322 to 7, resolve(2, 20))
        assertEquals(169755 to 1, resolve(2, 27))
    }

    @Test
    fun `resolves open-ended, multi-segment, and ratio PlexAniBridge expressions`() {
        assertEquals(1, AnimeEpisodeMapper.resolvePlexAniBridgeEpisode("e1089-", 1089))
        assertEquals(12, AnimeEpisodeMapper.resolvePlexAniBridgeEpisode("e1089-", 1100))
        assertNull(AnimeEpisodeMapper.resolvePlexAniBridgeEpisode("e1089-", 1088))

        // e14-e15 -> 1, 2; e17 -> 3; e19 -> 4
        assertEquals(1, AnimeEpisodeMapper.resolvePlexAniBridgeEpisode("e14-e15,e17,e19", 14))
        assertEquals(2, AnimeEpisodeMapper.resolvePlexAniBridgeEpisode("e14-e15,e17,e19", 15))
        assertNull(AnimeEpisodeMapper.resolvePlexAniBridgeEpisode("e14-e15,e17,e19", 16))
        assertEquals(3, AnimeEpisodeMapper.resolvePlexAniBridgeEpisode("e14-e15,e17,e19", 17))
        assertEquals(4, AnimeEpisodeMapper.resolvePlexAniBridgeEpisode("e14-e15,e17,e19", 19))

        // Ratio |2: 2 TMDB episodes per 1 AniList episode
        assertEquals(1, AnimeEpisodeMapper.resolvePlexAniBridgeEpisode("e1-e4|2", 1))
        assertEquals(1, AnimeEpisodeMapper.resolvePlexAniBridgeEpisode("e1-e4|2", 2))
        assertEquals(2, AnimeEpisodeMapper.resolvePlexAniBridgeEpisode("e1-e4|2", 3))
    }
}
