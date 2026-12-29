package com.ivor.openstream.data.streaming.anime

import com.ivor.openstream.data.streaming.BROWSER_USER_AGENT
import com.ivor.openstream.data.streaming.providers.WebEmbedResolver
import com.ivor.openstream.domain.model.HLS_MIME_TYPE
import com.ivor.openstream.domain.model.StreamAudio
import com.ivor.openstream.domain.model.StreamQuality
import com.ivor.openstream.domain.model.StreamSubtitle
import com.ivor.openstream.domain.model.VideoServer
import kotlin.jvm.Volatile
import kotlinx.coroutines.CancellationException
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
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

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
 * The addresses AniPM answers on, tried in order when the catalog's one is blocked or down.
 * Each was seen serving the API on 2026-12-29.
 */
private val ANIPM_FALLBACK_BASES = listOf(
    "https://anipm.pk",
    "https://ani.vg",
    "https://ani.pm"
)

private const val ANIPM_SNIFF_TIMEOUT_MS = 12_000L

/**
 * AniPM default server (direct Settlar embed session resolution with WebView sniff fallback),
 * failing over across AniPM's own addresses.
 */
class AnipmDefaultProvider(
    spec: AnimeSiteSpec,
    mapper: AnimeEpisodeMapper,
    private val client: OkHttpClient,
    private val json: Json,
    private val webEmbed: WebEmbedResolver
) : AnimeSiteProvider(spec, mapper) {

    override val isFallback: Boolean = true

    @Volatile
    private var activeBase: String = base

    private val settlar by lazy {
        AnipmSettlarResolver(
            client = client,
            json = json,
            webEmbed = webEmbed,
            providerId = id,
            providerName = spec.name,
            displayPrefix = "AniPM Default"
        )
    }

    override suspend fun streams(ref: AnimeEpisodeRef): List<VideoServer> =
        settlar.resolveChannels(
            preferredBase = activeBase,
            configuredBase = base,
            onWorkingBase = { activeBase = it },
            ref = ref
        )
}

private class AnipmSettlarResolver(
    private val client: OkHttpClient,
    private val json: Json,
    private val webEmbed: WebEmbedResolver,
    private val providerId: String,
    private val providerName: String,
    private val displayPrefix: String
) {
    suspend fun resolveChannels(
        preferredBase: String,
        configuredBase: String,
        onWorkingBase: (String) -> Unit,
        ref: AnimeEpisodeRef
    ): List<VideoServer> = coroutineScope {
        listOf(StreamAudio.SUB to "sub", StreamAudio.DUB to "dub").map { (audio, channel) ->
            async {
                try {
                    resolveChannel(
                        preferredBase = preferredBase,
                        configuredBase = configuredBase,
                        onWorkingBase = onWorkingBase,
                        ref = ref,
                        audio = audio,
                        channel = channel
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    null
                }
            }
        }.awaitAll().filterNotNull()
    }

    private suspend fun resolveChannel(
        preferredBase: String,
        configuredBase: String,
        onWorkingBase: (String) -> Unit,
        ref: AnimeEpisodeRef,
        audio: StreamAudio,
        channel: String
    ): VideoServer? {
        val (workingBase, bootstrap) = bootstrap(preferredBase, configuredBase, onWorkingBase, ref, channel)
            ?: return null
        bootstrap.direct?.let { found ->
            return VideoServer(
                id = "$providerId-${ref.anilistId}-${ref.episode}-$channel",
                providerId = providerId,
                providerName = providerName,
                name = "$displayPrefix · ${audio.label}",
                url = found.url,
                quality = found.quality,
                audio = audio,
                headers = found.headers,
                subtitles = found.subtitles,
                audioLanguage = if (audio == StreamAudio.DUB) "English" else "Japanese",
                mimeType = HLS_MIME_TYPE
            )
        }
        val embedUrl = session(workingBase, bootstrap.selection, ref, channel) ?: return null
        return resolveFromEmbedUrl(
            siteReferer = "$workingBase/",
            embedUrl = embedUrl,
            ref = ref,
            audio = audio,
            channel = channel
        )
    }

    suspend fun resolveFromEmbedUrl(
        siteReferer: String,
        embedUrl: String,
        ref: AnimeEpisodeRef,
        audio: StreamAudio,
        channel: String
    ): VideoServer? {
        resolveDirectEmbedSession(embedUrl, ref, audio, channel)?.let { return it }
        return sniffAnipmEmbedServer(
            webEmbed = webEmbed,
            providerId = providerId,
            providerName = providerName,
            displayPrefix = displayPrefix,
            referer = siteReferer,
            ref = ref,
            audio = audio,
            channel = channel,
            embedUrl = embedUrl
        )
    }

    private fun resolveDirectEmbedSession(
        embedUrl: String,
        ref: AnimeEpisodeRef,
        audio: StreamAudio,
        channel: String
    ): VideoServer? {
        val (embedOrigin, token) = extractSettlarToken(embedUrl) ?: return null
        val sessionUrl = "$embedOrigin/api/embed/session?t=${URLEncoder.encode(token, "UTF-8")}"
        val raw = runCatching {
            client.fetch(
                sessionUrl,
                mapOf(
                    "Accept" to "application/json",
                    "Referer" to embedUrl,
                    "Origin" to embedOrigin,
                    "User-Agent" to BROWSER_USER_AGENT
                )
            )
        }.getOrNull() ?: return null
        val payload = parseSettlarEmbedSession(raw, json) ?: return null
        val playbackHeaders = mapOf(
            "Referer" to "$embedOrigin/",
            "Origin" to embedOrigin,
            "User-Agent" to BROWSER_USER_AGENT
        )
        val isHls = payload.kind.equals("hls", ignoreCase = true) ||
            payload.source.substringBefore('?').endsWith(".m3u8", ignoreCase = true)
        val quality = if (isHls) {
            val playlist = runCatching { client.fetch(payload.source, playbackHeaders) }.getOrNull() ?: return null
            if (!playlist.trimStart('\uFEFF', ' ', '\t', '\r', '\n').startsWith("#EXTM3U")) return null
            bestPlaylistQuality(playlist)
        } else {
            StreamQuality.HD
        }
        val subtitles = payload.subtitles.map { sub ->
            StreamSubtitle(
                url = sub.url,
                label = sub.label,
                language = sub.language,
                headers = playbackHeaders
            )
        }
        return VideoServer(
            id = "$providerId-${ref.anilistId}-${ref.episode}-$channel",
            providerId = providerId,
            providerName = providerName,
            name = "$displayPrefix · ${audio.label}",
            url = payload.source,
            quality = quality,
            audio = audio,
            headers = playbackHeaders,
            subtitles = subtitles,
            audioLanguage = if (audio == StreamAudio.DUB) "English" else "Japanese",
            mimeType = if (isHls) HLS_MIME_TYPE else null
        )
    }

    private fun bootstrap(
        preferredBase: String,
        configuredBase: String,
        onWorkingBase: (String) -> Unit,
        ref: AnimeEpisodeRef,
        channel: String
    ): Pair<String, Bootstrap>? {
        for (candidateBase in anipmCandidateBases(preferredBase, configuredBase)) {
            val url = "$candidateBase/api/anime/playback-bootstrap/anilist/${ref.anilistId}" +
                "?ep=${ref.episode}&lang=$channel&core=0&backup=1"
            val raw = runCatching { client.fetch(url, anipmJsonHeaders(candidateBase)) }.getOrNull() ?: continue
            val root = runCatching { json.parseToJsonElement(raw) as? JsonObject }.getOrNull() ?: continue
            onWorkingBase(candidateBase)
            val availability = (root["availability"] as? JsonObject)
                ?.get(channel)?.jsonPrimitive?.booleanOrNull
            if (availability == false) return null
            val selection = root["settlarSelection"]?.jsonPrimitive?.contentOrNull
                ?.takeIf { it.isNotBlank() } ?: return null
            return candidateBase to Bootstrap(
                selection = selection,
                direct = backup(candidateBase, root["backupEmbed"] as? JsonObject)
            )
        }
        return null
    }

    private fun backup(originBase: String, node: JsonObject?): Found? {
        if (node?.get("available")?.jsonPrimitive?.booleanOrNull != true) return null
        val master = node["master"]?.jsonPrimitive?.contentOrNull
            ?.takeIf { it.startsWith("https://") } ?: return null
        val headers = mapOf("Referer" to "$originBase/", "Origin" to originBase)
        val playlist = runCatching { client.fetch(master, headers) }.getOrNull() ?: return null
        if (!playlist.trimStart('\uFEFF', ' ', '\t', '\r', '\n').startsWith("#EXTM3U")) return null
        return Found(master, bestPlaylistQuality(playlist), headers)
    }

    private fun session(originBase: String, selection: String, ref: AnimeEpisodeRef, channel: String): String? =
        runCatching {
            val query = "selection=${URLEncoder.encode(selection, "UTF-8")}" +
                "&provider=anipm&ep=${ref.episode}&channel=$channel&telemetry=0"
            val root = json.parseToJsonElement(
                client.fetch("$originBase/api/anime/settlar/session?$query", anipmJsonHeaders(originBase))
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
}

internal data class SettlarSubtitlePayload(
    val url: String,
    val label: String,
    val language: String?
)

internal data class SettlarSessionPayload(
    val source: String,
    val kind: String,
    val subtitles: List<SettlarSubtitlePayload>
)

private fun anipmJsonHeaders(originBase: String) = mapOf(
    "Accept" to "application/json",
    "Referer" to "$originBase/",
    "User-Agent" to BROWSER_USER_AGENT
)

/** Extracts `(embedOrigin, token)` from a Settlar embed URL such as `https://embed.settlar.io/embed/v1?t=...`. */
internal fun extractSettlarToken(embedUrl: String): Pair<String, String>? {
    val parsed = embedUrl.toHttpUrlOrNull() ?: return null
    if (parsed.scheme != "https") return null
    val token = parsed.queryParameter("t")?.takeIf { it.isNotBlank() } ?: return null
    val portSuffix = if (parsed.port != 443) ":${parsed.port}" else ""
    return "https://${parsed.host}$portSuffix" to token
}

/** Parses `/api/embed/session` JSON into its playable stream URL, stream kind, and subtitles. */
internal fun parseSettlarEmbedSession(raw: String, json: Json = Json): SettlarSessionPayload? = runCatching {
    val root = json.parseToJsonElement(raw) as? JsonObject ?: return@runCatching null
    val source = root["source"]?.jsonPrimitive?.contentOrNull
        ?.takeIf { it.startsWith("https://") }
        ?: return@runCatching null
    val kind = root["kind"]?.jsonPrimitive?.contentOrNull.orEmpty()
    val subtitles = (root["subtitles"] as? JsonArray).orEmpty().mapIndexedNotNull { index, item ->
        val obj = item as? JsonObject ?: return@mapIndexedNotNull null
        val subUrl = obj["url"]?.jsonPrimitive?.contentOrNull?.takeIf { it.startsWith("https://") }
            ?: obj["vttUrl"]?.jsonPrimitive?.contentOrNull?.takeIf { it.startsWith("https://") }
            ?: obj["assUrl"]?.jsonPrimitive?.contentOrNull?.takeIf { it.startsWith("https://") }
            ?: return@mapIndexedNotNull null
        val lang = obj["srclang"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
        val label = obj["label"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
            ?: lang?.uppercase()
            ?: "Subtitle ${index + 1}"
        SettlarSubtitlePayload(url = subUrl, label = label, language = lang)
    }
    SettlarSessionPayload(source = source, kind = kind, subtitles = subtitles)
}.getOrNull()

internal fun anipmCandidateBases(preferred: String, configured: String): List<String> =
    (listOf(preferred, configured) + ANIPM_FALLBACK_BASES)
        .map { it.trimEnd('/') }
        .filter { it.startsWith("https://") }
        .distinct()

private suspend fun sniffAnipmEmbedServer(
    webEmbed: WebEmbedResolver,
    providerId: String,
    providerName: String,
    displayPrefix: String,
    referer: String,
    ref: AnimeEpisodeRef,
    audio: StreamAudio,
    channel: String,
    embedUrl: String
): VideoServer? {
    val sniffed = webEmbed.sniffDirect(
        id = "$providerId-$channel",
        name = providerName,
        providerName = providerName,
        embedUrl = embedUrl,
        referer = referer,
        timeoutMs = ANIPM_SNIFF_TIMEOUT_MS
    )
    // A sniffed playlist is the stream; a bare .mp4 is only used when there is no playlist.
    val stream = sniffed.firstOrNull { it.isHls } ?: sniffed.firstOrNull() ?: return null
    val isHls = stream.isHls ||
        stream.url.substringBefore('?').endsWith(".m3u8", ignoreCase = true) ||
        stream.url.contains("/v1/object/", ignoreCase = true)
    return VideoServer(
        id = "$providerId-${ref.anilistId}-${ref.episode}-$channel",
        providerId = providerId,
        providerName = providerName,
        name = "$displayPrefix · ${audio.label}",
        url = stream.url,
        quality = stream.quality,
        audio = audio,
        headers = stream.headers,
        subtitles = stream.subtitles,
        audioLanguage = if (audio == StreamAudio.DUB) "English" else "Japanese",
        mimeType = if (isHls) HLS_MIME_TYPE else null
    )
}
