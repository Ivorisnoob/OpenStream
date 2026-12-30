package com.ivor.openstream.data.streaming.providers

import com.ivor.openstream.data.repository.stremioSubtitles
import com.ivor.openstream.domain.model.MediaIdentity
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.CopyOnWriteArrayList

class StremioAddonTest {
    private val json = Json { ignoreUnknownKeys = true }
    private val server = MockWebServer()
    private val asked = CopyOnWriteArrayList<String>()
    private val answers = HashMap<String, MockResponse>()
    private val movie = MediaIdentity(tmdbId = 10378, tmdbType = "movie", title = "Big Buck Bunny", imdbId = "tt1254207")

    @Before
    fun start() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                asked += request.path.orEmpty()
                return answers[request.path] ?: MockResponse().setResponseCode(404)
            }
        }
        server.start()
    }

    @After
    fun stop() = server.shutdown()

    private fun obj(raw: String) = json.parseToJsonElement(raw) as JsonObject

    private fun provider(path: String, checksOwnLinks: Boolean) = StremioAddonProvider(
        id = "a", displayName = "A", priority = 0, isFallback = false,
        baseUrl = server.url(path).toString().trimEnd('/'),
        client = OkHttpClient(), json = json, checksOwnLinks = checksOwnLinks,
        episodeInOwnSeason = { null }
    )

    private fun oneStream(path: String) =
        MockResponse().setBody("""{"streams":[{"name":"A 1080p","url":"${server.url(path)}"}]}""")

    @Test
    fun `links on a configured add-on's own server are listed without opening them`() = runBlocking {
        answers["/key/manifest.json"] = MockResponse().setBody("""{"resources":["stream"],"idPrefixes":["tt"]}""")
        answers["/key/stream/movie/tt1254207.json"] = oneStream("/key/resolve/1")

        val found = provider("/key", checksOwnLinks = false).resolve(movie).getOrThrow()

        assertEquals(1, found.size)
        assertFalse(asked.any { "resolve" in it })
    }

    @Test
    fun `a dead link of a catalog add-on is left out`() = runBlocking {
        answers["/manifest.json"] = MockResponse().setBody("""{"resources":["stream"]}""")
        answers["/stream/movie/tt1254207.json"] = oneStream("/resolve/1")

        assertTrue(provider("/", checksOwnLinks = true).resolve(movie).getOrThrow().isEmpty())
        assertTrue("/resolve/1" in asked)
    }

    @Test
    fun `a manifest that failed once is read again`() = runBlocking {
        answers["/manifest.json"] = MockResponse().setResponseCode(500)
        val provider = provider("/", checksOwnLinks = false)
        provider.resolve(movie)
        answers["/manifest.json"] = MockResponse().setBody("""{"resources":["subtitles"]}""")
        asked.clear()

        provider.resolve(movie)

        // Now it is known to have no streams, so it isn't asked for any.
        assertEquals(listOf("/manifest.json"), asked.toList())
    }

    @Test
    fun `settings in a query go along with every request`() {
        answers["/stream/movie/tt1.json?token=x"] = MockResponse().setBody("""{"streams":[]}""")
        val addon = StremioAddonClient(server.url("/").toString().trimEnd('/') + "?token=x", "A", OkHttpClient(), json)

        assertEquals(setOf("streams"), addon.ask("stream", "movie", "tt1")?.keys)
    }

    @Test
    fun `a resource can narrow its own types and ids`() {
        val manifest = StremioManifest(
            obj("""{"types":["movie","series"],"idPrefixes":["tt"],"resources":["subtitles",{"name":"stream","types":["series"],"idPrefixes":["tmdb:"]}]}""")
        )
        val episode = MediaIdentity(tmdbId = 7, tmdbType = "tv", title = "Show", season = 2, episode = 3, imdbId = "tt9")

        assertFalse(manifest.serves("stream", "movie"))
        assertTrue(manifest.serves("stream", "series"))
        assertTrue(manifest.serves("subtitles", "movie"))
        assertFalse(manifest.serves("catalog", "movie"))
        assertEquals(listOf("tmdb:7:2:3"), manifest.videoIds("stream", episode))
        assertEquals(listOf("tt9:2:3"), manifest.videoIds("subtitles", episode))
    }

    @Test
    fun `an add-on can't set transfer headers or send broken ones`() {
        val headers = stremioRequestHeaders(
            obj("""{"Referer":"https://b/","user-agent":"X","Range":"bytes=0-1","Host":"c","Bad\nName":"d","Cookie":"a\r\nb: c","n":3}""")
        )

        assertEquals(mapOf("Referer" to "https://b/", "user-agent" to "X"), headers)
        assertEquals(setOf("User-Agent"), stremioRequestHeaders(null).keys)
    }

    @Test
    fun `size comes from any line, then from the hint`() {
        fun size(detail: List<String>, bytes: Long? = null) =
            StremioStreamLabels.Parts(listOf("A"), detail, filename = null, sizeBytes = bytes).size

        assertEquals("1.51 GB", size(listOf("Film.2160p.x265", "89 people, 1.51 GB")))
        assertEquals("2.50 GB", size(listOf("Film"), bytes = 2_500_000_000))
        assertNull(size(listOf("Film")))
    }

    @Test
    fun `subtitles keep their language and skip what can't be used`() {
        val subtitles = stremioSubtitles(
            obj(
                """{"subtitles":[
                    {"id":"1","url":"https://s/1","lang":"eng","movieReleaseName":"Tom &amp; Ann"},
                    {"id":"2","url":"https://s/2","lang":"pob"},
                    {"id":"3","url":"file:///data/x.srt","lang":"eng"},
                    {"id":"4","url":"https://s/4"},
                    null
                ]}"""
            ),
            "Subs"
        )

        assertEquals(listOf("en", "pb"), subtitles.map { it.language })
        assertEquals("Tom & Ann", subtitles.first().release)
        assertTrue(subtitles.all { it.source == "Subs" && it.loadOnDemand })
    }
}
