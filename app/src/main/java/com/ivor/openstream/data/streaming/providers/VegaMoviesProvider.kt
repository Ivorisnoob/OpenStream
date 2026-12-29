package com.ivor.openstream.data.streaming.providers

import com.ivor.openstream.data.streaming.BROWSER_USER_AGENT
import com.ivor.openstream.data.streaming.StreamProvider
import com.ivor.openstream.data.streaming.hosters.HubCloudExtractor
import com.ivor.openstream.domain.model.MediaIdentity
import com.ivor.openstream.domain.model.StreamAudio
import com.ivor.openstream.domain.model.VideoServer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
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
 * VegaMovies provider backed by `/search.php`, `nexdrive` intermediate pages,
 * and [HubCloudExtractor] (V-Cloud / HubCloud / HubCloud Box / Pixeldrain).
 */
class VegaMoviesProvider(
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

                val nexPages = if (isTv) {
                    extractTvNexDriveLinks(pageHtml, pageUrl, identity.season)
                } else {
                    extractMovieNexDriveLinks(pageHtml, pageUrl)
                }

                // Resolve quality pages in parallel so we finish well inside the 25s provider timeout.
                val perPageServers = coroutineScope {
                    nexPages.distinct().take(MAX_NEXDRIVE_PAGES).map { nexUrl ->
                        async(Dispatchers.IO) {
                            val intermediateLinks = resolveNexDrivePage(nexUrl, pageUrl, isTv, identity.episode)
                            val found = mutableListOf<VideoServer>()
                            for (link in intermediateLinks.take(MAX_LINKS_PER_PAGE)) {
                                // Skip secondary hosters (e.g., vcloud) when a primary hubcloud link already succeeded.
                                val isSecondary = link.contains("vcloud", ignoreCase = true) ||
                                    link.contains("gdflix", ignoreCase = true)
                                if (isSecondary && found.isNotEmpty()) continue
                                val extracted = hubCloud.extractAny(link, nexUrl)
                                for (item in extracted.distinctBy { it.url }) {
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
                                    found += VideoServer(
                                        id = "$id:${identity.cacheKey}:${item.url.hashCode()}",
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
                            found
                        }
                    }.awaitAll()
                }

                val servers = perPageServers.flatten().distinctBy { it.url }
                Result.success(servers)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Result.failure(error)
            }
        }

    private fun searchBestMatch(origin: String, identity: MediaIdentity, isTv: Boolean): SearchDoc? {
        val queries = buildList {
            if (identity.title.isNotBlank()) add(identity.title)
            if (!isTv && !identity.imdbId.isNullOrBlank()) add(identity.imdbId)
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

    private fun resolveNexDrivePage(
        url: String,
        referer: String,
        isTv: Boolean,
        episode: Int
    ): List<String> {
        if (SUPPORTED_HOST_REGEX.containsMatchIn(url)) return listOf(url)
        val html = fetch(url, referer) ?: return emptyList()
        return if (isTv) {
            findEpisodeHostLinks(html, url, episode)
        } else {
            findMovieHostLinks(html, url)
        }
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
        val imdbId: String? = null
    )

    companion object {
        private const val MAX_NEXDRIVE_PAGES = 4
        private const val MAX_LINKS_PER_PAGE = 4

        private val MAIN_REGEX = Regex(
            """<main[^>]*>(.*?)</main>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        )
        private val SECTION_HEADING_REGEX = Regex(
            """<(h[35])[^>]*>(.*?)</\1>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        )
        private val H4_REGEX = Regex(
            """<h4[^>]*>(.*?)</h4>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        )
        private val ANCHOR_REGEX = Regex(
            """<a[^>]+href=["']([^"']+)["'][^>]*>(.*?)</a>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        )
        private val EPISODE_HEADER_REGEX = Regex("""episodes?\s*:?\s*0*(\d+)""", RegexOption.IGNORE_CASE)
        private val ANY_SEASON_REGEX = Regex(
            """(?:season\s*0*\d+|\bs0*\d+\b)""",
            RegexOption.IGNORE_CASE
        )
        private val SEASON_RANGE_REGEX = Regex(
            """season\s*0*(\d+)\s*[-–—]+\s*0*(\d+)""",
            RegexOption.IGNORE_CASE
        )
        private val SINGLE_SEASON_REGEX = Regex(
            """(?:season\s*0*(\d+)|\bs0*(\d+)\b)""",
            RegexOption.IGNORE_CASE
        )
        private val AFTER_TITLE_ALLOWED_REGEX = Regex(
            """^(?:season|s\d+|20\d{2}|19\d{2})\b""",
            RegexOption.IGNORE_CASE
        )
        private val WORD_3D_REGEX = Regex("""\b3d\b""", RegexOption.IGNORE_CASE)
        private val QUALITY_REGEX = Regex("""\b(2160p|4k|1080p|720p|480p)\b""", RegexOption.IGNORE_CASE)
        private val SUPPORTED_HOST_REGEX = Regex(
            """https?://[^/]*(?:vcloud|hubcloud|hubdrive|gdflix|pixeldrain)[^/]*""",
            RegexOption.IGNORE_CASE
        )
        private val NEXDRIVE_REGEX = Regex("""nexdrive""", RegexOption.IGNORE_CASE)
        private val NON_ALNUM_REGEX = Regex("""[^a-z0-9]+""")

        internal fun parseSearchDocs(rawJson: String, json: Json): List<SearchDoc> = runCatching {
            val root = json.parseToJsonElement(rawJson).jsonObject
            val hits = root["hits"]?.jsonArray ?: return emptyList()
            hits.mapNotNull { entry ->
                val doc = entry.jsonObject["document"]?.jsonObject ?: return@mapNotNull null
                val title = doc["post_title"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                val permalink = doc["permalink"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                val imdbId = doc["imdb_id"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotBlank() }
                if (title.isBlank() || permalink.isBlank()) null else SearchDoc(title, permalink, imdbId)
            }
        }.getOrDefault(emptyList())

        internal fun pickBestMatch(
            docs: List<SearchDoc>,
            identity: MediaIdentity,
            isTv: Boolean
        ): SearchDoc? {
            if (docs.isEmpty()) return null
            val targetTitle = normalize(identity.title)
            val targetImdb = identity.imdbId?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotBlank() }
            val targetYear = identity.year

            return docs
                .mapNotNull { doc ->
                    val score = scoreMatch(doc, targetTitle, targetImdb, targetYear, isTv, identity.season)
                    if (score == null) null else doc to score
                }
                .minByOrNull { it.second }
                ?.first
        }

        private fun scoreMatch(
            doc: SearchDoc,
            targetTitle: String,
            targetImdb: String?,
            targetYear: Int?,
            isTv: Boolean,
            season: Int
        ): Int? {
            val normTitle = normalize(doc.title)
            val lower = doc.title.lowercase(Locale.ROOT)
            val imdbMatches = targetImdb != null && doc.imdbId?.lowercase(Locale.ROOT) == targetImdb
            val titleMatches = targetTitle.isNotBlank() && " $normTitle ".contains(" $targetTitle ")

            if (!imdbMatches && !titleMatches) return null

            var penalty = 0
            if (!imdbMatches) penalty += 100
            if (!titleMatches) penalty += 40
            if (WORD_3D_REGEX.containsMatchIn(doc.title)) penalty += 30
            if (lower.contains("documentary") || lower.contains("making of")) penalty += 50
            if (lower.contains("encore") || lower.contains("extended")) penalty += 15
            if (lower.contains("collection")) penalty += 40
            if (lower.contains("watch online") && !lower.contains("dual audio")) penalty += 10

            if (!isTv && targetYear != null) {
                if (doc.title.contains("($targetYear)") || doc.title.contains(" $targetYear ")) {
                    penalty -= 10
                }
            }
            if (isTv) {
                if (!matchesSeason(doc.title, season)) penalty += 60
                // Penalize spin-offs such as "Stranger Things: Tales from '85" when searching "Stranger Things".
                if (titleMatches) {
                    val afterTitle = " $normTitle ".substringAfter(" $targetTitle ", "").trim()
                    if (afterTitle.isNotEmpty() && !AFTER_TITLE_ALLOWED_REGEX.containsMatchIn(afterTitle)) {
                        penalty += 25
                    }
                }
            }
            return penalty
        }

        internal fun extractMovieNexDriveLinks(html: String, baseUrl: String): List<String> {
            val body = MAIN_REGEX.find(html)?.groupValues?.get(1) ?: html
            return collectSectionLinks(body, baseUrl) { heading ->
                val lower = heading.lowercase(Locale.ROOT)
                !lower.contains("zip") && !lower.contains("batch") && QUALITY_REGEX.containsMatchIn(lower)
            }
                .distinctBy { it.second }
                .sortedBy { qualityRank(it.first) }
                .map { it.second }
        }

        internal fun extractTvNexDriveLinks(html: String, baseUrl: String, season: Int): List<String> {
            val body = MAIN_REGEX.find(html)?.groupValues?.get(1) ?: html
            val allQualityLinks = collectSectionLinks(body, baseUrl) { heading ->
                val lower = heading.lowercase(Locale.ROOT)
                !lower.contains("zip") && !lower.contains("batch") && QUALITY_REGEX.containsMatchIn(lower)
            }
            val matching = allQualityLinks.filter { matchesSeason(it.first, season) }
            val hasAnySeasonHeading = allQualityLinks.any { ANY_SEASON_REGEX.containsMatchIn(it.first) }
            val chosen = when {
                matching.isNotEmpty() -> matching
                // Only fall back when headings omit season numbers altogether; never return a wrong season.
                !hasAnySeasonHeading -> allQualityLinks
                else -> emptyList()
            }
            return chosen
                .distinctBy { it.second }
                .sortedBy { qualityRank(it.first) }
                .map { it.second }
        }

        private fun collectSectionLinks(
            body: String,
            baseUrl: String,
            includeHeading: (String) -> Boolean
        ): List<Pair<String, String>> {
            val headings = SECTION_HEADING_REGEX.findAll(body).toList()
            if (headings.isEmpty()) return emptyList()
            val results = mutableListOf<Pair<String, String>>()
            for (i in headings.indices) {
                val headingText = HubCloudExtractor.stripHtml(headings[i].groupValues[2])
                if (!includeHeading(headingText)) continue
                val start = headings[i].range.last + 1
                val end = if (i + 1 < headings.size) headings[i + 1].range.first else body.length
                val slice = body.substring(start, end)
                for (anchor in ANCHOR_REGEX.findAll(slice)) {
                    val href = anchor.groupValues[1].trim().replace("&amp;", "&")
                    val text = HubCloudExtractor.stripHtml(anchor.groupValues[2]).lowercase(Locale.ROOT)
                    if (text.contains("zip") || text.contains("batch")) continue
                    if (NEXDRIVE_REGEX.containsMatchIn(href) || SUPPORTED_HOST_REGEX.containsMatchIn(href)) {
                        HubCloudExtractor.resolveRelative(baseUrl, href)?.let { results += headingText to it }
                    }
                }
            }
            return results
        }

        internal fun findMovieHostLinks(html: String, baseUrl: String): List<String> =
            extractSupportedHosts(html, baseUrl)

        internal fun findEpisodeHostLinks(html: String, baseUrl: String, episode: Int): List<String> {
            val headers = H4_REGEX.findAll(html).toList()
            for (i in headers.indices) {
                val headerText = HubCloudExtractor.stripHtml(headers[i].groupValues[1])
                val match = EPISODE_HEADER_REGEX.find(headerText) ?: continue
                val epNum = match.groupValues[1].toIntOrNull() ?: continue
                if (epNum != episode) continue
                val start = headers[i].range.last + 1
                val end = if (i + 1 < headers.size) headers[i + 1].range.first else html.length
                val links = extractSupportedHosts(html.substring(start, end), baseUrl)
                if (links.isNotEmpty()) return links
            }
            return emptyList()
        }

        private fun extractSupportedHosts(html: String, baseUrl: String): List<String> =
            ANCHOR_REGEX.findAll(html)
                .map { it.groupValues[1].trim().replace("&amp;", "&") }
                .filter { SUPPORTED_HOST_REGEX.containsMatchIn(it) }
                .mapNotNull { HubCloudExtractor.resolveRelative(baseUrl, it) }
                .distinct()
                .sortedBy { hostPriority(it) }
                .toList()

        private fun hostPriority(url: String): Int {
            val lower = url.lowercase(Locale.ROOT)
            return when {
                lower.contains("hubcloud") -> 0
                lower.contains("vcloud") -> 1
                lower.contains("hubdrive") -> 2
                lower.contains("pixeldrain") -> 3
                else -> 4
            }
        }

        private fun qualityRank(heading: String): Int = when {
            heading.contains("1080") -> 0
            heading.contains("720") -> 1
            heading.contains("2160") || heading.contains("4k", ignoreCase = true) -> 2
            else -> 3
        }

        internal fun matchesSeason(text: String, targetSeason: Int): Boolean {
            val range = SEASON_RANGE_REGEX.find(text)
            if (range != null) {
                val start = range.groupValues[1].toIntOrNull()
                val end = range.groupValues[2].toIntOrNull()
                if (start != null && end != null && targetSeason in start..end) return true
            }
            for (match in SINGLE_SEASON_REGEX.findAll(text)) {
                val num = (match.groupValues[1].ifEmpty { match.groupValues[2] }).toIntOrNull()
                if (num == targetSeason) return true
            }
            return false
        }

        private fun normalize(text: String): String =
            text.lowercase(Locale.ROOT)
                .replace(NON_ALNUM_REGEX, " ")
                .trim()
    }
}
