package com.ivor.openstream.data.streaming.anime

import com.ivor.openstream.data.streaming.BROWSER_USER_AGENT
import com.ivor.openstream.domain.model.HLS_MIME_TYPE
import com.ivor.openstream.domain.model.MediaIdentity
import com.ivor.openstream.domain.model.StreamAudio
import com.ivor.openstream.domain.model.VideoServer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * AnimeSalt (`animesalt.cx`) provider backed by `ravok.buzz` FirePlayer HLS.
 *
 * Returns 240p-1080p multi-audio master playlists carrying Hindi, Tamil, Telugu, English, and
 * Japanese audio tracks inside one stream. Overrides [resolve] so TMDB season/episode numbering
 * matches AnimeSalt's `/{slug}-{season}x{episode}/` URLs.
 */
class AnimeSaltProvider(
    spec: AnimeSiteSpec,
    private val episodeMapper: AnimeEpisodeMapper,
    private val client: OkHttpClient,
    private val json: Json
) : AnimeSiteProvider(spec, episodeMapper) {

    private val apiClient by lazy {
        client.newBuilder().callTimeout(API_TIMEOUT_MS, TimeUnit.MILLISECONDS).build()
    }

    override suspend fun resolve(identity: MediaIdentity): Result<List<VideoServer>> = try {
        val ref = episodeMapper.map(identity) ?: return Result.success(emptyList())
        val searchTitles = (ref.titles + identity.title).distinct().filter { it.isNotBlank() }
        val server = withContext(Dispatchers.IO) {
            resolveAnimeSalt(identity, searchTitles)
        }
        Result.success(listOfNotNull(server))
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }

    override suspend fun streams(ref: AnimeEpisodeRef): List<VideoServer> = emptyList()

    private fun resolveAnimeSalt(identity: MediaIdentity, titles: List<String>): VideoServer? {
        val isMovie = identity.tmdbType == "movie"
        val showUrl = findShowUrl(titles, isMovie) ?: return null
        val slug = showUrl.trimEnd('/').substringAfterLast('/')
        val pageUrl = if (isMovie) {
            showUrl
        } else {
            "$base/episode/$slug-${identity.season}x${identity.episode}/"
        }
        val pageHtml = runCatching {
            apiClient.fetch(pageUrl, mapOf("Referer" to "$base/"))
        }.getOrNull() ?: return null

        val ravokUrl = parseAnimeSaltRavokEmbed(pageHtml) ?: return null
        val ravokHash = ravokUrl.substringBefore('?').trimEnd('/').substringAfterLast('/')
            .takeIf { it.isNotBlank() } ?: return null
        val ravokOrigin = ravokUrl.toHttpUrlOrNull()?.let { "${it.scheme}://${it.host}" } ?: return null

        val form = "hash=$ravokHash&r=${"$base/".urlEncoded()}"
            .toRequestBody("application/x-www-form-urlencoded; charset=UTF-8".toMediaType())
        val request = Request.Builder()
            .url("$ravokOrigin/player/index.php?data=$ravokHash&do=getVideo")
            .header("User-Agent", BROWSER_USER_AGENT)
            .header("Referer", ravokUrl)
            .header("X-Requested-With", "XMLHttpRequest")
            .post(form)
            .build()
        val videoRaw = runCatching {
            apiClient.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}")
                resp.body?.string().orEmpty()
            }
        }.getOrNull() ?: return null

        val videoObj = runCatching { json.parseToJsonElement(videoRaw) as? JsonObject }.getOrNull() ?: return null
        if (videoObj.boolValue("hls") == false) return null
        val masterUrl = (videoObj.textValue("videoSource") ?: videoObj.textValue("securedLink"))
            ?.takeIf { it.startsWith("https://") } ?: return null

        val headers = mapOf(
            "User-Agent" to BROWSER_USER_AGENT,
            "Referer" to "$ravokOrigin/",
            "Origin" to ravokOrigin
        )
        val playlist = runCatching { apiClient.fetch(masterUrl, headers) }.getOrNull() ?: return null
        if (!playlist.trimStart('\uFEFF', ' ', '\t', '\r', '\n').startsWith("#EXTM3U")) return null

        val hasHindi = Regex("""(?i)LANGUAGE="hin"|NAME="Hindi"""").containsMatchIn(playlist)
        val label = if (hasHindi) "AnimeSalt · Multi (Hindi/EN/JP)" else "AnimeSalt · Multi"
        return VideoServer(
            id = "$id-${identity.tmdbId}-${identity.season}-${identity.episode}",
            providerId = id,
            providerName = spec.name,
            name = label,
            url = masterUrl,
            quality = bestPlaylistQuality(playlist),
            audio = StreamAudio.UNKNOWN,
            headers = headers,
            audioLanguage = if (hasHindi) "Multi (Hindi, EN, JP)" else "Multi",
            mimeType = HLS_MIME_TYPE
        )
    }

    private fun findShowUrl(titles: List<String>, isMovie: Boolean): String? {
        for (query in titles.take(3)) {
            val html = runCatching {
                apiClient.fetch("$base/?s=${query.urlEncoded()}", mapOf("Referer" to "$base/"))
            }.getOrNull() ?: continue
            parseAnimeSaltSearchUrl(html, base, titles, isMovie)?.let { return it }
        }
        return null
    }

    private companion object {
        const val API_TIMEOUT_MS = 12_000L
    }
}

private val ANIMESALT_ARTICLE_REGEX = Regex("""<article\b[^>]*>(.*?)</article>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
private val ANIMESALT_TITLE_REGEX = Regex("""<h2[^>]*class="[^"]*entry-title[^"]*"[^>]*>(.*?)</h2>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
private val ANIMESALT_HREF_REGEX = Regex("""href="(https?://[^"]+/(?:series|movies)/[^"]+)"""")
private val ANIMESALT_RAVOK_REGEX = Regex("""(?:src|data-src)="(https://ravok\.buzz/video/[a-f0-9]+[^"]*)"""")

internal fun parseAnimeSaltSearchUrl(
    html: String,
    base: String,
    targetTitles: List<String>,
    isMovie: Boolean
): String? {
    val pathSegment = if (isMovie) "/movies/" else "/series/"
    val candidates = ANIMESALT_ARTICLE_REGEX.findAll(html).mapNotNull { match ->
        val card = match.groupValues[1]
        val href = ANIMESALT_HREF_REGEX.find(card)?.groupValues?.get(1) ?: return@mapNotNull null
        if (pathSegment !in href || !href.startsWith(base)) return@mapNotNull null
        val titleRaw = ANIMESALT_TITLE_REGEX.find(card)?.groupValues?.get(1)
            ?.replace(Regex("<[^>]+>"), "")
            ?.let(::decodeHtml)
            ?.trim()
            .orEmpty()
        if (titleRaw.isEmpty()) return@mapNotNull null
        href to animeTitleScore(titleRaw, targetTitles)
    }.toList()
    val best = candidates.maxByOrNull { it.second } ?: return null
    return best.first.takeIf { best.second >= 40 }
}

internal fun parseAnimeSaltRavokEmbed(html: String): String? =
    ANIMESALT_RAVOK_REGEX.find(html)?.groupValues?.get(1)

/** How well a site's title matches one of [targets]: 100 is the same words, under 40 is not a match. */
internal fun animeTitleScore(candidate: String, targets: List<String>): Int {
    val c = normalizeAnimeTitle(candidate)
    if (c.isEmpty()) return 0
    return targets.maxOfOrNull { target ->
        val t = normalizeAnimeTitle(target)
        when {
            t.isEmpty() -> 0
            c == t -> 100
            c.startsWith("$t ") -> 70
            t.startsWith("$c ") -> 60
            else -> {
                val cTokens = c.split(' ').filter { it.isNotEmpty() }.toSet()
                val tTokens = t.split(' ').filter { it.isNotEmpty() }.toSet()
                if (cTokens.isEmpty() || tTokens.isEmpty()) 0
                else {
                    val overlap = cTokens.intersect(tTokens).size
                    (overlap * 80) / maxOf(cTokens.size, tTokens.size)
                }
            }
        }
    } ?: 0
}

private fun normalizeAnimeTitle(value: String): String =
    value.lowercase(Locale.ROOT)
        .replace(Regex("[^a-z0-9]+"), " ")
        .trim()

private fun JsonObject.textValue(key: String): String? =
    (get(key) as? JsonPrimitive)?.contentOrNull

private fun JsonObject.boolValue(key: String): Boolean? =
    (get(key) as? JsonPrimitive)?.booleanOrNull
