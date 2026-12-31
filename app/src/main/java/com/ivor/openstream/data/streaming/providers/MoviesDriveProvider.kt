package com.ivor.openstream.data.streaming.providers

import com.ivor.openstream.data.streaming.BROWSER_USER_AGENT
import com.ivor.openstream.data.streaming.StreamProvider
import com.ivor.openstream.data.streaming.hosters.HubCloudExtractor
import com.ivor.openstream.data.streaming.hosters.HubCloudLink
import com.ivor.openstream.domain.model.MediaIdentity
import com.ivor.openstream.domain.model.StreamAudio
import com.ivor.openstream.domain.model.VideoServer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.Locale

/**
 * MoviesDrive provider backed by its JSON search endpoint (`/search.php`) and
 * [HubCloudExtractor] for direct HTTP MKV/MP4 links.
 */
class MoviesDriveProvider(
    override val id: String,
    override val displayName: String,
    override val priority: Int,
    private val baseUrl: String,
    private val client: OkHttpClient,
    private val json: Json,
    private val hubCloud: HubCloudExtractor
) : StreamProvider {
    override val isEnabled: Boolean = true

    override suspend fun resolve(identity: MediaIdentity): Result<List<VideoServer>> =
        withContext(Dispatchers.IO) {
            try {
                val origin = baseUrl.trimEnd('/')
                val isTv = identity.tmdbType.equals("tv", ignoreCase = true)

                val match = searchBestMatch(origin, identity, isTv)
                    ?: return@withContext Result.success(emptyList())

                val pageUrl = HubCloudExtractor.resolveRelative(origin, match.permalink)
                    ?: return@withContext Result.success(emptyList())
                val pageHtml = fetch(pageUrl, origin) ?: return@withContext Result.success(emptyList())

                val hosterPages = if (isTv) {
                    extractTvHosterLinks(pageHtml, pageUrl, identity.season, identity.episode)
                } else {
                    extractMovieHosterLinks(pageHtml, pageUrl)
                }

                val servers = mutableListOf<VideoServer>()
                for (hosterUrl in hosterPages.distinct().take(MAX_HOSTER_PAGES)) {
                    val intermediateLinks = resolveMdrivePage(hosterUrl, pageUrl)
                    val qualityLinks = mutableListOf<HubCloudLink>()
                    for (link in intermediateLinks.take(MAX_LINKS_PER_PAGE)) {
                        // Prefer HubCloud first; only call gdflix/only-apis fallback if HubCloud returned nothing.
                        val isFallbackHost = FALLBACK_HOST_REGEX.containsMatchIn(link)
                        if (isFallbackHost && qualityLinks.isNotEmpty()) continue
                        qualityLinks += hubCloud.extractAny(link, hosterUrl)
                    }
                    for (item in qualityLinks.distinctBy { it.url }) {
                        val labelParts = buildList {
                            add(item.label)
                            item.sizeLabel?.let(::add)
                        }
                        val audioLang = HubCloudExtractor.detectAudioLanguage(
                            listOfNotNull(item.fileName, match.title).joinToString(" ")
                        )
                        val audioType = when (audioLang) {
                            "Hindi", "Hindi / English", "Multi" -> StreamAudio.DUB
                            else -> StreamAudio.UNKNOWN
                        }
                        servers += VideoServer(
                            id = "$id:${identity.cacheKey}:${servers.size}:${item.url.hashCode()}",
                            providerId = id,
                            providerName = displayName,
                            name = "$displayName ${labelParts.joinToString(" · ")}",
                            url = item.url,
                            quality = item.quality,
                            audio = audioType,
                            audioLanguage = audioLang,
                            headers = mapOf("User-Agent" to BROWSER_USER_AGENT),
                            isDownloadable = true
                        )
                    }
                }

                Result.success(servers.distinctBy { it.url })
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Result.failure(error)
            }
        }

    private fun searchBestMatch(origin: String, identity: MediaIdentity, isTv: Boolean): SearchDoc? {
        val queries = buildList {
            if (!isTv && !identity.imdbId.isNullOrBlank()) {
                add(identity.imdbId)
            }
            if (identity.title.isNotBlank()) {
                add(identity.title)
            }
        }
        for (query in queries) {
            val url = "$origin/search.php".toHttpUrlOrNull()?.newBuilder()
                ?.addQueryParameter("q", query)
                ?.addQueryParameter("page", "1")
                ?.build()
                ?.toString() ?: continue
            val body = fetch(url, origin) ?: continue
            val docs = parseSearchDocs(body, json)
            pickBestMatch(docs, identity, isTv)?.let { return it }
        }
        return null
    }

    private fun extractTvHosterLinks(pageHtml: String, pageUrl: String, season: Int, episode: Int): List<String> {
        val seasonPages = findSeasonLinks(pageHtml, pageUrl, season)
        val links = mutableListOf<String>()
        for (seasonUrl in seasonPages.take(MAX_HOSTER_PAGES)) {
            val epHtml = fetch(seasonUrl, pageUrl) ?: continue
            links += findEpisodeLinks(epHtml, seasonUrl, season, episode)
        }
        return links
    }

    private fun resolveMdrivePage(url: String, referer: String): List<String> {
        if (HOSTER_REGEX.containsMatchIn(url) &&
            (url.contains("/drive/", ignoreCase = true) || url.contains("/file/", ignoreCase = true))
        ) {
            return listOf(url)
        }
        val html = fetch(url, referer) ?: return emptyList()
        return ANCHOR_HREF_REGEX.findAll(html)
            .map { it.groupValues[1].trim() }
            .filter { HOSTER_REGEX.containsMatchIn(it) && !it.contains("/wp-content/", ignoreCase = true) }
            .filter { !it.endsWith(".png", ignoreCase = true) && !it.endsWith(".jpg", ignoreCase = true) }
            .mapNotNull { HubCloudExtractor.resolveRelative(url, it) }
            .distinct()
            .sortedBy { if (FALLBACK_HOST_REGEX.containsMatchIn(it)) 1 else 0 }
            .toList()
    }

    private fun fetch(url: String, referer: String?): String? = try {
        val builder = Request.Builder()
            .url(url)
            .header("User-Agent", BROWSER_USER_AGENT)
            .header("Accept", "text/html,application/json;q=0.9,*/*;q=0.8")
        if (!referer.isNullOrBlank()) {
            builder.header("Referer", referer)
        }
        client.newCall(builder.build()).execute().use { response ->
            if (!response.isSuccessful) null else response.body.string()
        }
    } catch (_: IOException) {
        null
    }

    internal data class SearchDoc(
        val title: String,
        val permalink: String,
        val imdbId: String?
    )

    companion object {
        private const val MAX_HOSTER_PAGES = 4
        private const val MAX_LINKS_PER_PAGE = 2
        private val HOSTER_REGEX = Regex("""hubcloud|gdflix|gdlink|hubdrive|only-apis""", RegexOption.IGNORE_CASE)
        private val FALLBACK_HOST_REGEX = Regex("""gdflix|gdlink|only-apis""", RegexOption.IGNORE_CASE)
        private val ANCHOR_HREF_REGEX = Regex("""<a[^>]+href=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
        private val H5_ANCHOR_REGEX = Regex(
            """<h5[^>]*>.*?<a[^>]+href=["']([^"']+)["'][^>]*>.*?</h5>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        )
        private val H5_ELEMENT_REGEX = Regex(
            """<h5[^>]*>(.*?)</h5>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        )
        private val SEASON_RANGE_REGEX = Regex("""season\s*(\d+)\s*[-–to]+\s*(\d+)""", RegexOption.IGNORE_CASE)

        internal fun parseSearchDocs(body: String, json: Json): List<SearchDoc> = runCatching {
            val root = json.parseToJsonElement(body).jsonObject
            val hits = root["hits"]?.jsonArray ?: return emptyList()
            hits.mapNotNull { hit ->
                val doc = hit.jsonObject["document"]?.jsonObject ?: return@mapNotNull null
                val title = doc["post_title"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                val permalink = doc["permalink"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                val imdbId = doc["imdb_id"]?.jsonPrimitive?.contentOrNull
                SearchDoc(title = title, permalink = permalink, imdbId = imdbId)
            }
        }.getOrDefault(emptyList())

        internal fun pickBestMatch(docs: List<SearchDoc>, identity: MediaIdentity, isTv: Boolean): SearchDoc? {
            if (docs.isEmpty()) return null
            val normTarget = normalize(identity.title)

            if (!isTv && !identity.imdbId.isNullOrBlank()) {
                docs.firstOrNull { it.imdbId.equals(identity.imdbId, ignoreCase = true) }?.let { return it }
            }

            if (isTv) {
                val matching = docs.filter { doc ->
                    val normTitle = normalize(doc.title)
                    val titleMatches = normTarget.isNotEmpty() && normTitle.contains(normTarget)
                    titleMatches && matchesSeason(doc.title, identity.season)
                }
                return matching.minByOrNull { tvMatchRank(it.title, normTarget) }
            }

            return docs.firstOrNull { doc ->
                val normTitle = normalize(doc.title)
                normTarget.isNotEmpty() && normTitle.contains(normTarget) &&
                    (identity.year == null || doc.title.contains(identity.year.toString()))
            } ?: docs.firstOrNull { doc ->
                normTarget.isNotEmpty() && normalize(doc.title).contains(normTarget)
            }
        }

        private fun tvMatchRank(title: String, normTarget: String): Int {
            val stripped = title
                .replace(Regex("""^(?:download\s+)?(?:\[\d+\+\]\s*)?""", RegexOption.IGNORE_CASE), "")
                .trim()
            val basePart = stripped
                .substringBefore("(")
                .replace(Regex("""\bseason\s*\d+.*$""", RegexOption.IGNORE_CASE), "")
                .replace(Regex("""\bs\d+\b.*$""", RegexOption.IGNORE_CASE), "")
                .trim()
            val normBase = normalize(basePart)
            val titleRank = when {
                normBase == normTarget -> 0
                normBase.startsWith(normTarget) && !basePart.contains(":") -> 1
                normBase.startsWith(normTarget) -> 2
                else -> 3
            }
            val lower = title.lowercase(Locale.ROOT)
            val hasBroadAudio = lower.contains("dual audio") || lower.contains("multi") ||
                lower.contains("hindi") || lower.contains("english")
            val isRegionalOnly = !hasBroadAudio &&
                (lower.contains("telugu") || lower.contains("tamil") ||
                    lower.contains("malayalam") || lower.contains("kannada"))
            val watchOnlinePenalty = if (lower.contains("watch online") || isRegionalOnly) 1 else 0
            return titleRank * 2 + watchOnlinePenalty
        }

        internal fun matchesSeason(title: String, season: Int): Boolean {
            val padded = season.toString().padStart(2, '0')
            SEASON_RANGE_REGEX.find(title)?.let { match ->
                val start = match.groupValues[1].toIntOrNull()
                val end = match.groupValues[2].toIntOrNull()
                if (start != null && end != null && season in start..end) return true
            }
            val patterns = listOf(
                Regex("""\bseason\s*0?$season\b""", RegexOption.IGNORE_CASE),
                Regex("""\bs0?$season\b""", RegexOption.IGNORE_CASE),
                Regex("""\bseason\s*$padded\b""", RegexOption.IGNORE_CASE)
            )
            return patterns.any { it.containsMatchIn(title) }
        }

        internal fun extractMovieHosterLinks(pageHtml: String, pageUrl: String): List<String> =
            H5_ANCHOR_REGEX.findAll(pageHtml)
                .mapNotNull { HubCloudExtractor.resolveRelative(pageUrl, it.groupValues[1]) }
                .filterNot(::isUnsupportedHosterUrl)
                .distinct()
                .toList()

        internal fun findSeasonLinks(pageHtml: String, pageUrl: String, season: Int): List<String> =
            collectSectionLinks(
                html = pageHtml,
                baseUrl = pageUrl,
                skipZipLinks = true,
                matchesHeading = { heading -> matchesSeason(heading, season) }
            )

        internal fun findEpisodeLinks(epHtml: String, seasonUrl: String, season: Int, episode: Int): List<String> {
            val epRegex = Regex(
                """\b(?:ep|episode|e)\s*0?$episode\b|s0?$season\s*e0?$episode\b""",
                RegexOption.IGNORE_CASE
            )
            return collectSectionLinks(
                html = epHtml,
                baseUrl = seasonUrl,
                skipZipLinks = false,
                matchesHeading = { heading -> epRegex.containsMatchIn(heading) }
            )
        }

        private fun collectSectionLinks(
            html: String,
            baseUrl: String,
            skipZipLinks: Boolean,
            matchesHeading: (String) -> Boolean
        ): List<String> {
            val h5s = H5_ELEMENT_REGEX.findAll(html).toList()
            val links = mutableListOf<String>()
            var collecting = false

            for (match in h5s) {
                val inner = match.groupValues[1]
                val anchorMatches = ANCHOR_HREF_REGEX.findAll(inner).toList()
                val heading = HubCloudExtractor.stripHtml(inner)

                if (anchorMatches.isEmpty()) {
                    // Heading-only <h5> starts/stops collection.
                    collecting = matchesHeading(heading)
                } else if (collecting || matchesHeading(heading)) {
                    for (anchor in anchorMatches) {
                        val resolved = HubCloudExtractor.resolveRelative(baseUrl, anchor.groupValues[1]) ?: continue
                        if (isUnsupportedHosterUrl(resolved)) continue
                        if (skipZipLinks && heading.contains("zip", ignoreCase = true)) continue
                        links += resolved
                    }
                }
            }
            return links.distinct()
        }

        private fun isUnsupportedHosterUrl(url: String): Boolean =
            url.contains("playdrive.", ignoreCase = true) ||
                url.contains("search-recover.php", ignoreCase = true)

        private fun normalize(value: String): String =
            value.lowercase(Locale.ROOT).replace(Regex("""[^a-z0-9]"""), "")
    }
}
