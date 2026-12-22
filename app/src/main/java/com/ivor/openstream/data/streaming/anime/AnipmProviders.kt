package com.ivor.openstream.data.streaming.anime

import com.ivor.openstream.data.streaming.providers.WebEmbedResolver
import com.ivor.openstream.domain.model.HLS_MIME_TYPE
import com.ivor.openstream.domain.model.StreamAudio
import com.ivor.openstream.domain.model.StreamQuality
import com.ivor.openstream.domain.model.StreamSubtitle
import com.ivor.openstream.domain.model.VideoServer
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import kotlin.jvm.Volatile

/**
 * AniPM (anipm.pk) beta server.
 *
 * ani.pm's own API names the show and the episode list; the media itself is a plain HLS master on
 * beta.cno.to with every audio and subtitle rendition inside it, served without auth, Referer or
 * Origin. An episode is `E0001`-style zero padded.
 *
 * The folder is usually `{anilistId}-{slug}` taken from the watch path, but not always: some
 * titles are stored under a shortened slug (e.g. `/watch/my-awkward-senpai-185575` lives in
 * `185575-awkward-senpai`). When the derived folder does not answer with a playlist, the
 * authoritative `lib.folder` from the CDN's `library.json` is tried instead. That file is large,
 * so it is fetched only on a miss and cached in memory for [LIBRARY_TTL_MS].
 *
 * Undocumented behaviour relied on: `beta-server` answers `{available, origin, path, episodes}`;
 * `library.json` answers `{titles:[{id, lib:{folder}}]}`; segments live on a different host
 * (beamcube.top) under misleading extensions but are served as video/mp4.
 */
class AnipmBetaProvider(
    spec: AnimeSiteSpec,
    mapper: AnimeEpisodeMapper,
    private val client: OkHttpClient,
    private val json: Json
) : AnimeSiteProvider(spec, mapper) {

    private val libraryClient by lazy {
        client.newBuilder().callTimeout(LIBRARY_TIMEOUT_MS, TimeUnit.MILLISECONDS).build()
    }

    override suspend fun streams(ref: AnimeEpisodeRef): List<VideoServer> {
        val meta = meta(ref.anilistId) ?: return emptyList()
        if (ref.episode !in meta.episodes) return emptyList()
        val episode = ref.episode.toString().padStart(4, '0')

        fun serverFor(folder: String): VideoServer? {
            val master = "${meta.origin}/hls/$folder/E$episode/master.m3u8"
            val playlist = runCatching { client.fetch(master) }.getOrNull() ?: return null
            if (!playlist.trimStart('\uFEFF', ' ', '\t', '\r', '\n').startsWith("#EXTM3U")) return null
            return VideoServer(
                id = "$id-${ref.anilistId}-${ref.episode}",
                providerId = id,
                providerName = spec.name,
                name = "AniPM Beta · ${StreamAudio.MULTI.label}",
                url = master,
                quality = bestPlaylistQuality(playlist),
                audio = StreamAudio.MULTI,
                mimeType = HLS_MIME_TYPE
            )
        }

        serverFor(meta.folder)?.let { return listOf(it) }
        val actual = libraryFolder(meta.origin, ref.anilistId)
            ?.takeIf { it != meta.folder } ?: return emptyList()
        return listOfNotNull(serverFor(actual))
    }

    private fun meta(anilistId: Int): BetaMeta? = runCatching {
        val root = json.parseToJsonElement(
            client.fetch(
                "$base/api/anime/beta-server/$anilistId",
                mapOf("Accept" to "application/json", "Referer" to "$base/")
            )
        ).jsonObject
        if (root["available"]?.jsonPrimitive?.booleanOrNull != true) return null
        val origin = root["origin"]?.jsonPrimitive?.contentOrNull
            ?.trimEnd('/')?.takeIf { it.startsWith("https://") } ?: return null
        val folder = anipmBetaFolder(root["path"]?.jsonPrimitive?.contentOrNull, anilistId) ?: return null
        val episodes = (root["episodes"] as? JsonArray)
            ?.mapNotNull { it.jsonPrimitive.intOrNull }
            ?.toSet()
            .orEmpty()
        BetaMeta(origin, folder, episodes)
    }.getOrNull()

    /** The CDN's own folder list is the authority when the watch-path slug is misleading. */
    @Synchronized
    private fun libraryFolder(origin: String, anilistId: Int): String? {
        val cached = libraryRaw
        if (cached != null && System.currentTimeMillis() - libraryFetchedAt < LIBRARY_TTL_MS) {
            return anipmLibraryFolder(cached, anilistId)
        }
        val fresh = runCatching { libraryClient.fetch("$origin/library.json") }.getOrNull()
            ?: return cached?.let { anipmLibraryFolder(it, anilistId) }
        libraryRaw = fresh
        libraryFetchedAt = System.currentTimeMillis()
        return anipmLibraryFolder(fresh, anilistId)
    }

    private data class BetaMeta(val origin: String, val folder: String, val episodes: Set<Int>)

    private companion object {
        const val LIBRARY_TTL_MS = 30 * 60 * 1000L
        const val LIBRARY_TIMEOUT_MS = 15_000L

        @Volatile
        var libraryRaw: String? = null

        @Volatile
        var libraryFetchedAt: Long = 0L
    }
}

/**
 * The beta library folder for a watch path: `/watch/one-piece-21` is the title page, and the
 * media lives under `21-one-piece`. Null when the path is not this title's page.
 */
internal fun anipmBetaFolder(path: String?, anilistId: Int): String? {
    val slug = path.orEmpty().trimEnd('/').substringAfterLast('/')
    if (slug.isEmpty()) return null
    val dash = slug.lastIndexOf('-')
    if (dash <= 0) return null
    val id = slug.substring(dash + 1).toIntOrNull() ?: return null
    if (id != anilistId) return null
    val name = slug.substring(0, dash)
    if (name.isEmpty() || name.any { !it.isLetterOrDigit() && it != '-' }) return null
    return "$id-$name"
}

/**
 * The authoritative media folder from the CDN's `library.json`. Only the id and `lib.folder` are
 * used, so a future change to the surrounding metadata cannot break the lookup.
 */
internal fun anipmLibraryFolder(raw: String, anilistId: Int): String? = runCatching {
    val root = Json.parseToJsonElement(raw) as? JsonObject ?: return@runCatching null
    val titles = root["titles"] as? JsonArray ?: return@runCatching null
    for (title in titles) {
        if (title !is JsonObject) continue
        if (title["id"]?.jsonPrimitive?.intOrNull != anilistId) continue
        val folder = (title["lib"] as? JsonObject)
            ?.get("folder")?.jsonPrimitive?.contentOrNull
            ?.takeIf { it.isNotBlank() && it.none { c -> c.isWhitespace() || c == '/' || c == '\\' } }
        if (folder != null) return@runCatching folder
    }
    null
}.getOrNull()

/**
 * AniPM (anipm.pk) default server.
 *
 * The site never receives a stream for this server: it gets a signed Settlar embed URL
 * (`embed.settlar.io/embed/v1?t=...`) and frames it. Settlar answers plain HTTP clients with a
 * Cloudflare block page, so the playlist behind the embed can only be found by loading the page
 * in a hidden WebView and watching what it requests.
 *
 * This is a fallback: it is slow, needs the embed to run top-level, and may find nothing when
 * Cloudflare asks for a challenge. When AniPM's own `backupEmbed` player is enabled the stream is
 * a direct master playlist and the WebView is skipped.
 */
class AnipmDefaultProvider(
    spec: AnimeSiteSpec,
    mapper: AnimeEpisodeMapper,
    private val client: OkHttpClient,
    private val json: Json,
    private val webEmbed: WebEmbedResolver
) : AnimeSiteProvider(spec, mapper) {

    override val isFallback: Boolean = true

    private val apiHeaders get() = mapOf("Accept" to "application/json", "Referer" to "$base/")

    override suspend fun streams(ref: AnimeEpisodeRef): List<VideoServer> = coroutineScope {
        listOf(StreamAudio.SUB to "sub", StreamAudio.DUB to "dub").map { (audio, channel) ->
            async { runCatching { server(ref, audio, channel) }.getOrNull() }
        }.awaitAll().filterNotNull()
    }

    private suspend fun server(ref: AnimeEpisodeRef, audio: StreamAudio, channel: String): VideoServer? {
        val bootstrap = bootstrap(ref, channel) ?: return null
        val found = bootstrap.direct ?: run {
            val embedUrl = session(bootstrap.selection, ref, channel) ?: return null
            val sniffed = webEmbed.sniffDirect(
                id = id,
                name = spec.name,
                providerName = spec.name,
                embedUrl = embedUrl,
                referer = "$base/",
                timeoutMs = SNIFF_TIMEOUT_MS
            )
            // A sniffed playlist is the stream; a bare .mp4 is only used when there is no playlist.
            val stream = sniffed.firstOrNull { it.isHls } ?: sniffed.firstOrNull() ?: return null
            Found(stream.url, stream.quality, stream.headers, stream.subtitles)
        }
        return VideoServer(
            id = "$id-${ref.anilistId}-${ref.episode}-$channel",
            providerId = id,
            providerName = spec.name,
            name = "AniPM Default · ${audio.label}",
            url = found.url,
            quality = found.quality,
            audio = audio,
            headers = found.headers,
            subtitles = found.subtitles,
            audioLanguage = if (audio == StreamAudio.DUB) "English" else "Japanese",
            mimeType = if (found.url.substringBefore('?').endsWith(".m3u8", ignoreCase = true)) {
                HLS_MIME_TYPE
            } else {
                null
            }
        )
    }

    private fun bootstrap(ref: AnimeEpisodeRef, channel: String): Bootstrap? = runCatching {
        val url = "$base/api/anime/playback-bootstrap/anilist/${ref.anilistId}" +
            "?ep=${ref.episode}&lang=$channel&core=0&backup=1"
        val root = json.parseToJsonElement(client.fetch(url, apiHeaders)).jsonObject
        val selection = root["settlarSelection"]?.jsonPrimitive?.contentOrNull
            ?.takeIf { it.isNotBlank() } ?: return null
        Bootstrap(selection, backup(root["backupEmbed"] as? JsonObject))
    }.getOrNull()

    /**
     * AniPM's own player, when the backend enables it: `backupEmbed.master` is already a playlist
     * on embed.settlar.io. It is only used when it really answers with a playlist, because that
     * host blocks plain HTTP clients.
     */
    private fun backup(node: JsonObject?): Found? {
        if (node?.get("available")?.jsonPrimitive?.booleanOrNull != true) return null
        val master = node["master"]?.jsonPrimitive?.contentOrNull
            ?.takeIf { it.startsWith("https://") } ?: return null
        val headers = mapOf("Referer" to "$base/", "Origin" to base)
        val playlist = runCatching { client.fetch(master, headers) }.getOrNull() ?: return null
        if (!playlist.trimStart('\uFEFF', ' ', '\t', '\r', '\n').startsWith("#EXTM3U")) return null
        return Found(master, bestPlaylistQuality(playlist), headers)
    }

    private fun session(selection: String, ref: AnimeEpisodeRef, channel: String): String? = runCatching {
        val query = "selection=${URLEncoder.encode(selection, "UTF-8")}" +
            "&provider=anipm&ep=${ref.episode}&channel=$channel&telemetry=0"
        val root = json.parseToJsonElement(
            client.fetch("$base/api/anime/settlar/session?$query", apiHeaders)
        ).jsonObject
        root["embedUrl"]?.jsonPrimitive?.contentOrNull?.takeIf { it.startsWith("https://") }
    }.getOrNull()

    private data class Bootstrap(val selection: String, val direct: Found?)

    private data class Found(
        val url: String,
        val quality: StreamQuality,
        val headers: Map<String, String>,
        val subtitles: List<StreamSubtitle> = emptyList()
    )

    private companion object {
        /** Two channels are sniffed at once, so the whole answer stays inside the app's budget. */
        const val SNIFF_TIMEOUT_MS = 12_000L
    }
}
