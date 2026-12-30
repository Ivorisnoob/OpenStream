package com.ivor.openstream.data.streaming.providers

import android.util.Log
import com.ivor.openstream.data.streaming.StreamProvider
import com.ivor.openstream.data.subtitles.SavedSubtitleRepository
import com.ivor.openstream.domain.model.MediaIdentity
import com.ivor.openstream.domain.model.StreamQuality
import com.ivor.openstream.domain.model.StreamSubtitle
import com.ivor.openstream.domain.model.VideoServer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReferenceArray

/**
 * The streams of a Stremio add-on (see [StremioAddonClient]):
 * `{base}/stream/{movie|series}/{id}.json` lists them, where `id` is an IMDb id
 * (`tt0133093`, or `tt0903747:1:1` for an episode) or, when the add-on accepts them, `tmdb:` ids.
 *
 * Only streams with a direct `url` can play here. Torrent (`infoHash`), YouTube and external-link
 * streams are skipped: there is no torrent engine or debrid account behind them. Configured add-ons
 * keep their settings in the base URL, so they work as pasted.
 *
 * Some add-ons answer with other episodes when they can't find the one asked for, so a file whose
 * own name says it is a different episode is dropped (see [fileNameFitsEpisode]).
 */
class StremioAddonProvider(
    override val id: String,
    override val displayName: String,
    override val priority: Int,
    override val isFallback: Boolean,
    baseUrl: String,
    private val client: OkHttpClient,
    json: Json,
    /**
     * Whether links on the add-on's own server are tried before they are listed. Opening one makes
     * the add-on go and fetch the file, on the viewer's own account when it is set up with one, so
     * that is only done for add-ons in the official catalog, which are known to need no account.
     */
    private val checksOwnLinks: Boolean,
    /** The episode's number within its real season, for anime whose seasons TMDB counts as one. */
    private val episodeInOwnSeason: suspend (MediaIdentity) -> Int?
) : StreamProvider {
    override val isEnabled: Boolean = true

    private val addon = StremioAddonClient(baseUrl, displayName, client, json)

    override suspend fun resolve(identity: MediaIdentity): Result<List<VideoServer>> = withContext(Dispatchers.IO) {
        try {
            val manifest = addon.manifest()
            if (!manifest.serves(RESOURCE, identity.stremioType)) return@withContext Result.success(emptyList())

            // The add-on's preferred id scheme first; the next only when the first finds nothing.
            for (videoId in manifest.videoIds(RESOURCE, identity)) {
                val servers = fetchStreams(videoId, identity)
                if (servers.isNotEmpty()) return@withContext Result.success(servers)
            }
            Result.success(emptyList())
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.w(TAG, "$displayName: ${error.message}")
            Result.failure(error)
        }
    }

    private suspend fun fetchStreams(videoId: String, identity: MediaIdentity): List<VideoServer> {
        val streams = addon.ask(RESOURCE, identity.stremioType, videoId)?.get("streams") as? JsonArray ?: return emptyList()

        // Add-ons often list one release several times, once per file host; keep one entry each.
        val releases = LinkedHashMap<String, MutableList<Candidate>>()
        streams.forEach { element ->
            val candidate = (element as? JsonObject)?.let { toCandidate(it, identity.title) } ?: return@forEach
            releases.getOrPut(candidate.releaseKey) { mutableListOf() } += candidate
        }
        val seenIds = HashSet<String>()
        val labelCounts = HashMap<String, Int>()
        return firstPlayableMirrors(releases.values.take(MAX_STREAMS), identity).map { server ->
            // Two releases with the same label still need different ids, and names to tell them apart.
            var serverId = server.id
            var suffix = 2
            while (!seenIds.add(serverId)) serverId = "${server.id}-${suffix++}"
            val repeat = labelCounts.merge(server.name, 1) { old, added -> old + added } ?: 1
            server.copy(id = serverId, name = if (repeat > 1) "${server.name} ($repeat)" else server.name)
        }
    }

    /**
     * For each release, the first mirror that answers like a video of this episode. Add-ons hand out links that are
     * already dead (expired signed URLs, hosts asking for a captcha, redirects to a 404); listing
     * those made the player fail over through them one by one. Releases are checked in parallel
     * within [VERIFY_BUDGET_MS]; whatever hasn't answered by then is left out.
     */
    private suspend fun firstPlayableMirrors(
        releases: List<List<Candidate>>,
        identity: MediaIdentity
    ): List<VideoServer> = coroutineScope {
        val playable = AtomicReferenceArray<VideoServer?>(releases.size)
        val gate = Semaphore(VERIFY_PARALLELISM)
        withTimeoutOrNull(VERIFY_BUDGET_MS) {
            releases.mapIndexed { index, mirrors ->
                launch(Dispatchers.IO) {
                    gate.withPermit {
                        playable.set(index, mirrors.firstOrNull { isPlayableEpisode(it, identity) }?.server)
                    }
                }
            }.joinAll()
        }
        List(releases.size) { playable.get(it) }.filterNotNull()
    }

    private suspend fun isPlayableEpisode(candidate: Candidate, identity: MediaIdentity): Boolean {
        if (!fits(candidate.fileName, identity)) return false
        // The player tries the one it picks, and moves on when that one is dead.
        if (!checksOwnLinks && addon.hosts(candidate.server.url)) return true
        val answer = probe(candidate.server) ?: return false
        return fits(answer.fileName, identity)
    }

    private suspend fun fits(fileName: String?, identity: MediaIdentity): Boolean =
        fileName == null || identity.tmdbType == "movie" ||
            fileNameFitsEpisode(fileName, identity.season, identity.episode) {
                try {
                    episodeInOwnSeason(identity)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    null
                }
            }

    /** What a link that plays said about itself. */
    private class ProbeAnswer(val fileName: String?)

    /** A 16-byte range request: null unless it answers with video bytes or an HLS playlist. */
    private fun probe(server: VideoServer): ProbeAnswer? = runCatching {
        val request = Request.Builder()
            .url(server.url)
            .apply { server.headers.forEach { (name, value) -> header(name, value) } }
            .header("Range", "bytes=0-15")
            .build()
        probeClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return@use null
            val head = ByteArray(16)
            val read = response.body?.byteStream()?.read(head) ?: -1
            if (read <= 0) return@use null
            val start = String(head, 0, read, Charsets.ISO_8859_1).trimStart()
            val plays = when {
                server.isHls -> start.startsWith("#EXTM3U")
                // HTML/XML error pages and JSON error bodies.
                start.startsWith("<") || start.startsWith("{") -> false
                else -> true
            }
            if (plays) ProbeAnswer(dispositionFileName(response.header("Content-Disposition"))) else null
        }
    }.getOrNull()

    private val probeClient: OkHttpClient by lazy {
        client.newBuilder()
            .callTimeout(PROBE_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            .build()
    }

    /** A stream as a server, plus the key that groups its mirrors on other hosts. */
    private class Candidate(val server: VideoServer, val releaseKey: String, val fileName: String?)

    private fun toCandidate(stream: JsonObject, title: String): Candidate? {
        val url = stream.address("url")
        if (url == null || !(url.startsWith("https://") || url.startsWith("http://"))) return null

        val hints = stream["behaviorHints"] as? JsonObject
        val filename = hints?.text("filename")
        val parts = StremioStreamLabels.Parts(
            nameLines = stream.text("name").nonBlankLines(),
            detailLines = (stream.text("title") ?: stream.text("description")).nonBlankLines(),
            filename = filename,
            sizeBytes = (hints?.get("videoSize") as? JsonPrimitive)?.longOrNull
        )
        val label = StremioStreamLabels.label(parts, title, fallback = displayName).take(MAX_LABEL_LENGTH)
        val releaseKey = parts.releaseKey.takeIf { it.length > 1 } ?: url
        val requestHeaders = stremioRequestHeaders((hints?.get("proxyHeaders") as? JsonObject)?.get("request") as? JsonObject)

        val subtitles = (stream["subtitles"] as? JsonArray).orEmpty().mapNotNull { element ->
            val subtitle = element as? JsonObject ?: return@mapNotNull null
            val subtitleUrl = subtitle.address("url")?.takeIf { it.startsWith("http") } ?: return@mapNotNull null
            val rawLanguage = subtitle.text("lang")
            val language = SavedSubtitleRepository.normalizeLanguage(rawLanguage)
            StreamSubtitle(
                url = subtitleUrl,
                label = language?.let { SavedSubtitleRepository.languageName(it) } ?: rawLanguage ?: "Subtitles",
                language = language
            )
        }

        val searchable = listOfNotNull(stream.text("name"), stream.text("title"), stream.text("description"), filename)
            .joinToString(" ")
        val server = VideoServer(
            id = "$id-" + Integer.toHexString(releaseKey.hashCode()),
            providerId = id,
            providerName = displayName,
            name = label,
            url = url,
            quality = qualityOf(searchable),
            headers = requestHeaders,
            subtitles = subtitles
        )
        return Candidate(server, releaseKey, filename)
    }

    /**
     * An explicit resolution ("1080p") wins over words like "4K" that add-ons also use in their
     * own names ("4KHDHub 1080p" is a 1080p stream).
     */
    private fun qualityOf(text: String): StreamQuality {
        val height = Regex("(?i)(?:^|\\D)(2160|1440|1080|720|480|360)p").find(text)?.groupValues?.get(1)
        return when {
            height != null -> StreamQuality.parse("${height}p")
            Regex("(?i)\\b(4k|uhd)\\b").containsMatchIn(text) -> StreamQuality.Q2160
            else -> StreamQuality.UNKNOWN
        }
    }

    private fun String?.nonBlankLines(): List<String> =
        this?.split('\n')?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty()

    private companion object {
        const val TAG = "StremioAddon"
        const val RESOURCE = "stream"
        const val MAX_STREAMS = 30
        const val MAX_LABEL_LENGTH = 110
        const val VERIFY_PARALLELISM = 8
        const val VERIFY_BUDGET_MS = 8_000L
        const val PROBE_TIMEOUT_MS = 4_000L
    }
}
