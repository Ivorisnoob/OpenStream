package com.ivor.openstream.data.streaming.anime

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class AnimeSaltProviderTest {
    @Test
    fun `parseAnimeSaltSearchUrl matches series and movie cards accurately`() {
        val html = """
            <article class="post">
              <h2 class="entry-title">Frieren: Beyond Journey&#039;s End</h2>
              <a href="https://animesalt.cx/series/frieren-beyond-journeys-end/">Watch</a>
            </article>
            <article class="post">
              <h2 class="entry-title">Your Name</h2>
              <a href="https://animesalt.cx/movies/your-name/">Watch</a>
            </article>
        """.trimIndent()
        assertEquals(
            "https://animesalt.cx/series/frieren-beyond-journeys-end/",
            parseAnimeSaltSearchUrl(html, "https://animesalt.cx", listOf("Frieren: Beyond Journey's End"), isMovie = false)
        )
        assertEquals(
            "https://animesalt.cx/movies/your-name/",
            parseAnimeSaltSearchUrl(html, "https://animesalt.cx", listOf("Your Name"), isMovie = true)
        )
        assertEquals(
            "https://ravok.buzz/video/4c123434",
            parseAnimeSaltRavokEmbed("""<iframe src="https://ravok.buzz/video/4c123434"></iframe>""")
        )
    }
}
