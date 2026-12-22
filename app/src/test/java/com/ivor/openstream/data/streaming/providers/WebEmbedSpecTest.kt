package com.ivor.openstream.data.streaming.providers

import com.ivor.openstream.domain.model.MediaIdentity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WebEmbedSpecTest {

    @Test
    fun `renders movie and tv url templates safely`() {
        val spec = WebEmbedSpec(
            id = "clove",
            name = "Clove",
            movieUrl = "https://vidsrc.me/embed/movie?tmdb={tmdbId}",
            tvUrl = "https://vidsrc.me/embed/tv?tmdb={tmdbId}&season={season}&episode={episode}",
            priority = 20,
            isFallback = true
        )
        val movie = MediaIdentity(tmdbId = 550, tmdbType = "movie", title = "Fight Club")
        val episode = MediaIdentity(tmdbId = 1399, tmdbType = "tv", title = "Show", season = 2, episode = 5)

        assertEquals("https://vidsrc.me/embed/movie?tmdb=550", spec.embedUrl(movie))
        assertEquals("https://vidsrc.me/embed/tv?tmdb=1399&season=2&episode=5", spec.embedUrl(episode))
    }

    @Test
    fun `rejects non-https templates and missing imdb ids`() {
        val insecure = WebEmbedSpec(
            id = "bad",
            name = "Bad",
            movieUrl = "http://example.com/{tmdbId}",
            tvUrl = null,
            priority = 1,
            isFallback = true
        )
        val imdbOnly = WebEmbedSpec(
            id = "imdb",
            name = "Imdb",
            movieUrl = "https://example.com/movie/{imdbId}",
            tvUrl = null,
            priority = 1,
            isFallback = true
        )
        val noImdb = MediaIdentity(tmdbId = 550, tmdbType = "movie", title = "Movie", imdbId = null)
        val withImdb = noImdb.copy(imdbId = "tt0137523")

        assertNull(insecure.embedUrl(noImdb))
        assertNull(imdbOnly.embedUrl(noImdb))
        assertEquals("https://example.com/movie/tt0137523", imdbOnly.embedUrl(withImdb))
    }
}
