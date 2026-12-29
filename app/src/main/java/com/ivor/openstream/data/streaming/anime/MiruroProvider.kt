package com.ivor.openstream.data.streaming.anime

import com.ivor.openstream.data.streaming.BROWSER_USER_AGENT
import com.ivor.openstream.domain.model.HLS_MIME_TYPE
import com.ivor.openstream.domain.model.SkipSegment
import com.ivor.openstream.domain.model.SkipType
import com.ivor.openstream.domain.model.StreamAudio
import com.ivor.openstream.domain.model.StreamSubtitle
import com.ivor.openstream.domain.model.VideoServer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/**
 * Miruro-compatible JSON API (e.g. `https://api.hiyori.tv`).
 *
 * Looks up episodes directly by AniList id (`GET /episodes/{anilistId}`), then fetches watch
 * sources per provider/channel (`GET /watch/{provider}/{anilistId}/{sub|dub}/{slug}`).
 *
 * - `sun` (Icarus) returns 1080p multi-audio HLS playlists plus soft ASS subtitles (including
 *   Japanese) served with disguised image extensions; those subtitle files require the vault
 *   referer (`https://ultracloud.cc/`) rather than the playlist referer.
 * - `hop` (KickAssAnime) returns direct HLS playlists with WebVTT subtitles.
 * - `bee` exposes `megaplay` embed fallbacks extracted through [MegaplayExtractor].
 */
class MiruroProvider(
    spec: AnimeSiteSpec,
    mapper: AnimeEpisodeMapper,
    private val client: OkHttpClient,
    private val json: Json,
    private val megaplay: MegaplayExtractor
) : AnimeSiteProvider(spec, mapper) {

    private val apiClient by lazy {
        client.newBuilder().callTimeout(API_TIMEOUT_MS, TimeUnit.MILLISECONDS).build()
    }

    private val probeClient by lazy {
        client.newBuilder().callTimeout(PROBE_TIMEOUT_MS, TimeUnit.MILLISECONDS).build()
    }

    override suspend fun streams(ref: AnimeEpisodeRef): List<VideoServer> {
        val episodesRaw = runCatching {
            apiClient.fetch(
                url = "$base/episodes/${ref.anilistId}",
                headers = mapOf("Accept" to "application/json", "User-Agent" to BROWSER_USER_AGENT)
            )
        }.getOrNull() ?: return emptyList()

        val links = parseMiruroEpisodeLinks(episodesRaw, ref.episode, json)
        if (links.isEmpty()) return emptyList()

        return coroutineScope {
            links.map { link ->
                async {
                    try {
                        resolveLink(ref, link)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        emptyList()
                    }
                }
            }.awaitAll().flatten()
        }
    }

    private suspend fun resolveLink(ref: AnimeEpisodeRef, link: MiruroEpisodeLink): List<VideoServer> {
        val watchUrl = "$base/${link.watchPath.trimStart('/')}"
        val watchRaw = runCatching {
            apiClient.fetch(
                url = watchUrl,
                headers = mapOf("Accept" to "application/json", "User-Agent" to BROWSER_USER_AGENT)
            )
        }.getOrNull() ?: return emptyList()

        val payload = parseMiruroWatchPayload(watchRaw, json) ?: return emptyList()
        val results = mutableListOf<VideoServer>()
        val seenUrls = HashSet<String>()
        var hlsAdded = 0

        for (stream in payload.streams) {
            if (!seenUrls.add(stream.url)) continue
            if (stream.isHls) {
                if (hlsAdded >= MAX_HLS_PER_CHANNEL) continue
                val headers = buildOriginHeaders(stream.referer)
                val playlist = runCatching { probeClient.fetch(stream.url, headers) }.getOrNull() ?: continue
                if (!playlist.trimStart('\uFEFF', ' ', '\t', '\r', '\n').startsWith("#EXTM3U")) continue
                val subtitles = payload.subtitles.map { sub ->
                    StreamSubtitle(
                        url = sub.url,
                        label = sub.label,
                        language = sub.language,
                        headers = miruroSubtitleHeaders(sub.url, stream.referer, payload.vaultReferer)
                    )
                }
                val label = miruroDisplayName(link.providerKey, stream.server, hlsAdded, link.audio)
                results += VideoServer(
                    id = "$id-${link.providerKey}-${link.channel}-${ref.anilistId}-${ref.episode}-$hlsAdded",
                    providerId = id,
                    providerName = spec.name,
                    name = label,
                    url = stream.url,
                    quality = bestPlaylistQuality(playlist),
                    audio = link.audio,
                    headers = headers,
                    subtitles = subtitles,
                    audioLanguage = if (link.audio == StreamAudio.DUB) "English" else "Japanese",
                    mimeType = HLS_MIME_TYPE,
                    skipSegments = payload.skipSegments
                )
                hlsAdded++
            } else if (stream.isEmbed && "megaplay" in stream.url.lowercase()) {
                val embedRef = stream.referer?.takeIf { it.startsWith("https://") } ?: "$base/"
                val label = miruroDisplayName(link.providerKey, stream.server, 0, link.audio)
                val extracted = runCatching {
                    megaplay.extract(stream.url, embedRef, id, spec.name, label, link.audio)
                }.getOrDefault(emptyList())
                if (extracted.isNotEmpty()) {
                    results += extracted.map { it.copy(skipSegments = payload.skipSegments) }
                    break
                }
            }
        }
        return results
    }

    private companion object {
        const val API_TIMEOUT_MS = 12_000L
        const val PROBE_TIMEOUT_MS = 6_000L
        const val MAX_HLS_PER_CHANNEL = 2
    }
}

internal data class MiruroEpisodeLink(
    val providerKey: String,
    val audio: StreamAudio,
    val channel: String,
    val watchPath: String
)

internal data class MiruroStreamEntry(
    val url: String,
    val type: String,
    val server: String,
    val referer: String?,
    val priority: Int
) {
    val isHls: Boolean
        get() = type.equals("hls", ignoreCase = true) ||
            url.substringBefore('?').endsWith(".m3u8", ignoreCase = true)

    val isEmbed: Boolean
        get() = type.equals("embed", ignoreCase = true)
}

internal data class MiruroSubtitleEntry(
    val url: String,
    val label: String,
    val language: String?
)

internal data class MiruroWatchPayload(
    val streams: List<MiruroStreamEntry>,
    val subtitles: List<MiruroSubtitleEntry>,
    val skipSegments: List<SkipSegment>,
    val vaultReferer: String?
)

private val MIRURO_PROVIDER_ORDER = listOf("sun", "hop", "bee")
private val DISGUISED_SUBTITLE_EXTENSIONS = setOf("jpeg", "jpg", "png", "gif", "webp")
private const val DEFAULT_VAULT_REFERER = "https://ultracloud.cc/"

internal fun parseMiruroEpisodeLinks(
    raw: String,
    episode: Int,
    json: Json
): List<MiruroEpisodeLink> {
    val root = runCatching { json.parseToJsonElement(raw) as? JsonObject }.getOrNull() ?: return emptyList()
    val providers = root["providers"] as? JsonObject ?: return emptyList()
    val orderedKeys = (MIRURO_PROVIDER_ORDER.filter { it in providers.keys } +
        providers.keys.filterNot { it in MIRURO_PROVIDER_ORDER })

    return buildList {
        for (providerKey in orderedKeys) {
            val episodesObj = (providers[providerKey] as? JsonObject)?.get("episodes") as? JsonObject ?: continue
            for ((audio, channel) in listOf(StreamAudio.SUB to "sub", StreamAudio.DUB to "dub")) {
                val list = episodesObj[channel] as? JsonArray ?: continue
                val match = list.filterIsInstance<JsonObject>().firstOrNull { entry ->
                    entry.intValue("number") == episode ||
                        entry.doubleValue("number") == episode.toDouble()
                } ?: continue
                val watchPath = match.textValue("id")?.takeIf { it.isNotBlank() } ?: continue
                add(MiruroEpisodeLink(providerKey, audio, channel, watchPath))
            }
        }
    }
}

internal fun parseMiruroWatchPayload(raw: String, json: Json): MiruroWatchPayload? {
    val root = runCatching { json.parseToJsonElement(raw) as? JsonObject }.getOrNull() ?: return null
    val streams = (root["streams"] as? JsonArray).orEmpty().mapNotNull { element ->
        val obj = element as? JsonObject ?: return@mapNotNull null
        if (obj.boolValue("isActive") == false) return@mapNotNull null
        val url = obj.textValue("url")?.trim()?.takeIf { it.startsWith("https://") } ?: return@mapNotNull null
        val type = obj.textValue("type")?.trim().orEmpty()
        val server = obj.textValue("server")?.trim().orEmpty().ifEmpty { "Server" }
        val referer = obj.textValue("referer")?.trim()?.takeIf { it.startsWith("https://") }
        val priority = obj.intValue("priority") ?: 99
        MiruroStreamEntry(url, type, server, referer, priority)
    }.sortedBy { it.priority }

    if (streams.isEmpty()) return null

    val vaultReferer = streams.firstNotNullOfOrNull { entry ->
        entry.referer?.takeIf { it.contains("ultracloud", ignoreCase = true) }
    }

    val subtitles = (root["subtitles"] as? JsonArray).orEmpty().mapNotNull { element ->
        val obj = element as? JsonObject ?: return@mapNotNull null
        val url = obj.textValue("file")?.trim()?.takeIf { it.startsWith("https://") } ?: return@mapNotNull null
        val label = obj.textValue("label")?.trim().orEmpty().ifEmpty { "Subtitles" }
        val rawLang = obj.textValue("language")?.trim()?.takeIf { it.isNotEmpty() }
        val normalizedLang = when {
            rawLang.equals("ch", ignoreCase = true) -> "zh"
            rawLang.equals("in", ignoreCase = true) -> "id"
            !rawLang.isNullOrBlank() -> rawLang.lowercase()
            else -> languageCode(label)
        }
        MiruroSubtitleEntry(url, label, normalizedLang)
    }

    val skipSegments = listOfNotNull(
        parseSkipSegment(root["intro"] as? JsonObject, SkipType.INTRO),
        parseSkipSegment(root["outro"] as? JsonObject, SkipType.CREDITS)
    )

    return MiruroWatchPayload(streams, subtitles, skipSegments, vaultReferer)
}

internal fun miruroSubtitleHeaders(
    subtitleUrl: String,
    streamReferer: String?,
    vaultReferer: String?
): Map<String, String> {
    val ext = subtitleUrl.substringBefore('?').substringBefore('#').substringAfterLast('.', "").lowercase()
    val effectiveReferer = when {
        ext in DISGUISED_SUBTITLE_EXTENSIONS -> vaultReferer ?: DEFAULT_VAULT_REFERER
        else -> streamReferer ?: vaultReferer
    }
    return buildOriginHeaders(effectiveReferer)
}

private fun buildOriginHeaders(referer: String?): Map<String, String> = buildMap {
    put("User-Agent", BROWSER_USER_AGENT)
    val clean = referer?.takeIf { it.startsWith("https://") } ?: return@buildMap
    put("Referer", if (clean.endsWith("/")) clean else "$clean/")
    clean.toHttpUrlOrNull()?.let { url ->
        put("Origin", "${url.scheme}://${url.host}")
    }
}

private fun miruroDisplayName(
    providerKey: String,
    server: String,
    index: Int,
    audio: StreamAudio
): String {
    val label = when (providerKey.lowercase()) {
        "sun" -> if (index == 0) "Icarus" else "Icarus Backup"
        "hop" -> if (index == 0) "KickAssAnime" else "KickAssAnime Backup"
        "bee" -> server.ifBlank { "Megaplay" }
        else -> server.ifBlank { providerKey.replaceFirstChar { it.uppercaseChar() } }
    }
    return "$label · ${audio.label}"
}

private fun parseSkipSegment(obj: JsonObject?, type: SkipType): SkipSegment? {
    obj ?: return null
    val start = obj.doubleValue("start") ?: return null
    val end = obj.doubleValue("end") ?: return null
    return SkipSegment(type, (start * 1000).toLong(), (end * 1000).toLong())
        .takeIf { it.endMs > it.startMs }
}

private fun JsonObject.textValue(key: String): String? =
    (get(key) as? JsonPrimitive)?.contentOrNull

private fun JsonObject.intValue(key: String): Int? =
    (get(key) as? JsonPrimitive)?.intOrNull

private fun JsonObject.doubleValue(key: String): Double? =
    (get(key) as? JsonPrimitive)?.doubleOrNull

private fun JsonObject.boolValue(key: String): Boolean? =
    (get(key) as? JsonPrimitive)?.booleanOrNull
