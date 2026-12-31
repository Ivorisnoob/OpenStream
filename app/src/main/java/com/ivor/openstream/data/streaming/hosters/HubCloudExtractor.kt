package com.ivor.openstream.data.streaming.hosters

import com.ivor.openstream.data.streaming.BROWSER_USER_AGENT
import com.ivor.openstream.domain.model.StreamQuality
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.Base64
import java.util.Locale
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton

/** A direct playable file link extracted from HubCloud / HubDrive / Hblinks / Pixeldrain. */
data class HubCloudLink(
    val label: String,
    val url: String,
    val quality: StreamQuality,
    val fileName: String? = null,
    val sizeLabel: String? = null
)

/**
 * Shared extractor for HubCloud-family DDL hosts used by MoviesDrive.
 *
 * All parsing helpers are internal pure functions so they can be unit-tested on the JVM
 * without Android stubs or network access.
 */
@Singleton
class HubCloudExtractor @Inject constructor(
    @Named("StreamingClient") private val client: OkHttpClient,
    private val json: Json
) {
    private val noRedirectClient: OkHttpClient by lazy {
        client.newBuilder().followRedirects(false).build()
    }
    /**
     * Resolves any HubCloud, HubDrive, Hblinks, Pixeldrain, or base64/ROT13 redirector URL
     * into direct HTTP file links.
     */
    suspend fun extractAny(url: String, referer: String? = null, depth: Int = 0): List<HubCloudLink> =
        withContext(Dispatchers.IO) {
            if (depth > 3 || url.isBlank()) return@withContext emptyList()
            val host = url.toHttpUrlOrNull()?.host?.lowercase(Locale.ROOT) ?: return@withContext emptyList()

            when {
                host.contains("pixeldrain") -> listOfNotNull(normalizePixeldrain(url))
                host.contains("hubcloud") || host.contains("vcloud") -> extractHubCloud(url, referer)
                host.contains("hubdrive") -> extractHubDrive(url, referer, depth)
                host.contains("gdflix") || host.contains("only-apis") -> extractGdFlix(url, referer, depth)
                host.contains("hblinks") || host.contains("hubstream.dad") -> extractHblinks(url, referer, depth)
                isDirectMediaUrl(url) -> listOf(
                    HubCloudLink(
                        label = "Direct",
                        url = url,
                        quality = parseQuality(url)
                    )
                )
                else -> {
                    val resolved = resolveRedirectUrl(url, referer) ?: return@withContext emptyList()
                    if (resolved == url) return@withContext emptyList()
                    extractAny(resolved, url, depth + 1)
                }
            }
        }

    suspend fun extractHubCloud(url: String, referer: String? = null): List<HubCloudLink> =
        withContext(Dispatchers.IO) {
            var currentUrl = url
            var pageHtml = fetch(currentUrl, referer) ?: return@withContext emptyList()

            if (!currentUrl.contains("hubcloud.php", ignoreCase = true) &&
                !currentUrl.contains("?token=", ignoreCase = true) &&
                !currentUrl.contains("?t=", ignoreCase = true)
            ) {
                val nextUrl = findHubCloudNextUrl(pageHtml, currentUrl)
                if (nextUrl != null) {
                    val secondHtml = fetch(nextUrl, currentUrl)
                    if (secondHtml != null) {
                        currentUrl = nextUrl
                        pageHtml = secondHtml
                    }
                }
            }

            val candidates = parseHubCloudButtons(pageHtml)
            buildList {
                for (candidate in candidates) {
                    when {
                        candidate.label == "HubCloud - Pixeldrain" -> {
                            normalizePixeldrain(candidate.url)?.let { normalized ->
                                val sanitized = sanitizeUrl(normalized.url)
                                if (isRangeAccessible(sanitized, currentUrl)) {
                                    add(
                                        normalized.copy(
                                            url = sanitized,
                                            quality = candidate.quality,
                                            fileName = candidate.fileName,
                                            sizeLabel = candidate.sizeLabel
                                        )
                                    )
                                }
                            }
                        }
                        candidate.url.contains("link=", ignoreCase = true) -> {
                            val unwrapped = unwrapLinkParam(candidate.url) ?: candidate.url
                            if (unwrapped.startsWith("http") && !unwrapped.contains("fuckingfast.", ignoreCase = true)) {
                                val sanitized = sanitizeUrl(unwrapped)
                                if (isRangeAccessible(sanitized, currentUrl)) {
                                    add(candidate.copy(url = sanitized))
                                }
                            }
                        }
                        candidate.label == "HubCloud - BuzzServer" -> {
                            // fuckingfast.net is gated by a Cloudflare challenge and self-redirects on /download.
                            if (candidate.url.contains("fuckingfast.", ignoreCase = true)) continue
                            resolveBuzzServer(candidate.url)?.let { direct ->
                                val sanitized = sanitizeUrl(direct)
                                if (isRangeAccessible(sanitized, candidate.url)) {
                                    add(candidate.copy(url = sanitized))
                                }
                            }
                        }
                        candidate.label == "HubCloud - 10Gbps" || candidate.label == "HubCloud - Direct" -> {
                            val resolved = followRedirectOnce(candidate.url, currentUrl)
                            val finalUrl = resolved?.let { unwrapLinkParam(it) ?: it } ?: candidate.url
                            if (finalUrl.startsWith("http")) {
                                val sanitized = sanitizeUrl(finalUrl)
                                if (isRangeAccessible(sanitized, currentUrl)) {
                                    add(candidate.copy(url = sanitized))
                                }
                            }
                        }
                        else -> {
                            val sanitized = sanitizeUrl(candidate.url)
                            if (isRangeAccessible(sanitized, currentUrl)) {
                                add(candidate.copy(url = sanitized))
                            }
                        }
                    }
                }
            }.distinctBy { it.url }
                .sortedBy { labelPriority(it.label) }
        }

    private suspend fun extractGdFlix(url: String, referer: String?, depth: Int): List<HubCloudLink> {
        val html = fetch(url, referer) ?: return emptyList()
        val links = ANCHOR_REGEX.findAll(html)
            .map { it.groupValues[1].trim() }
            .filter { it.startsWith("http") || it.startsWith("/") }
            .mapNotNull { resolveRelative(url, it) }
            .filter { href ->
                val h = href.lowercase(Locale.ROOT)
                h.contains("pixeldrain") || h.contains("hubcloud") || h.contains("hubdrive")
            }
            .distinct()
            .take(6)
            .toList()
        val results = mutableListOf<HubCloudLink>()
        for (href in links) {
            results += extractAny(href, url, depth + 1)
        }
        return results.distinctBy { it.url }
            .sortedBy { labelPriority(it.label) }
    }

    private suspend fun extractHubDrive(url: String, referer: String?, depth: Int): List<HubCloudLink> {
        val html = fetch(url, referer) ?: return emptyList()
        val inner = findAnchorHref(html) { href, text ->
            text.contains("hubcloud", ignoreCase = true) ||
                href.contains("hubcloud.", ignoreCase = true) ||
                href.contains("hubcloud/", ignoreCase = true)
        } ?: return emptyList()
        val absolute = resolveRelative(url, inner) ?: return emptyList()
        return extractAny(absolute, url, depth + 1)
    }

    private suspend fun extractHblinks(url: String, referer: String?, depth: Int): List<HubCloudLink> {
        val html = fetch(url, referer) ?: return emptyList()
        val hrefs = ANCHOR_REGEX.findAll(html)
            .map { it.groupValues[1] }
            .filter { it.startsWith("http") || it.startsWith("/") }
            .mapNotNull { resolveRelative(url, it) }
            .filter { href ->
                val h = href.lowercase(Locale.ROOT)
                h.contains("hubcloud") || h.contains("hubdrive") || h.contains("hblinks") ||
                    h.contains("pixeldrain") || isDirectMediaUrl(h)
            }
            .distinct()
            .take(8)
            .toList()

        val results = mutableListOf<HubCloudLink>()
        for (href in hrefs) {
            results += extractAny(href, url, depth + 1)
        }
        return results.distinctBy { it.url }
    }

    private fun resolveRedirectUrl(url: String, referer: String?): String? {
        val html = fetch(url, referer) ?: return null
        decodeRedirectPayload(html, json)?.let { return it }
        val jsRedirect = WINDOW_LOCATION_REGEX.find(html)?.groupValues?.get(1)
        if (!jsRedirect.isNullOrBlank()) {
            val resolved = resolveRelative(url, jsRedirect)
            if (resolved != null && resolved != url) return resolved
        }
        return null
    }

    private fun resolveBuzzServer(url: String): String? = runCatching {
        val base = url.toHttpUrlOrNull() ?: return null
        val dlUrl = if (url.endsWith("/download")) url else "${url.trimEnd('/')}/download"
        val request = Request.Builder()
            .url(dlUrl)
            .header("User-Agent", BROWSER_USER_AGENT)
            .header("Referer", url)
            .header("HX-Request", "true")
            .build()
        noRedirectClient.newCall(request).execute().use { response ->
            val target = response.header("hx-redirect")
                ?: response.header("location")?.let { resolveRelative("${base.scheme}://${base.host}", it) }
            target?.takeIf {
                it.startsWith("http", ignoreCase = true) &&
                    it.trimEnd('/') != url.trimEnd('/')
            }
        }
    }.getOrNull()

    private fun followRedirectOnce(url: String, referer: String): String? = runCatching {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", BROWSER_USER_AGENT)
            .header("Referer", referer)
            .build()
        noRedirectClient.newCall(request).execute().use { response ->
            response.header("location")?.let { resolveRelative(url, it) }
        }
    }.getOrNull()

    private fun isRangeAccessible(url: String, referer: String): Boolean = try {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", BROWSER_USER_AGENT)
            .header("Referer", referer)
            .header("Range", "bytes=0-0")
            .build()
        client.newCall(request).execute().use { response ->
            if (response.code !in 200..206) return false
            val contentType = response.header("Content-Type").orEmpty()
            !isNonPlayableContentType(contentType)
        }
    } catch (_: IOException) {
        false
    }

    private fun fetch(url: String, referer: String?): String? = try {
        val builder = Request.Builder()
            .url(url)
            .header("User-Agent", BROWSER_USER_AGENT)
            .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
        if (!referer.isNullOrBlank()) {
            builder.header("Referer", referer)
        }
        client.newCall(builder.build()).execute().use { response ->
            if (!response.isSuccessful) null else response.body.string()
        }
    } catch (_: IOException) {
        null
    }

    companion object {
        private val ANCHOR_REGEX = Regex(
            """<a[^>]+href=["']([^"']+)["'][^>]*>(.*?)</a>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        )
        private val TAG_REGEX = Regex("""<[^>]+>""")
        private val CARD_HEADER_REGEX = Regex(
            """<div[^>]*class=["'][^"']*card-header[^"']*["'][^>]*>(.*?)</div>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        )
        private val SIZE_REGEX = Regex(
            """<i[^>]*id=["']size["'][^>]*>(.*?)</i>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        )
        private val VAR_URL_REGEX = Regex("""var\s+url\s*=\s*['"]([^'"]+)['"]""", RegexOption.IGNORE_CASE)
        private val VAR_URL_ATOB2_REGEX = Regex(
            """var\s+url\s*=\s*atob\s*\(\s*atob\s*\(\s*['"]([A-Za-z0-9+/=]+)['"]\s*\)\s*\)""",
            RegexOption.IGNORE_CASE
        )
        private val TITLE_REGEX = Regex(
            """<title[^>]*>(.*?)</title>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        )
        private val DOWNLOAD_ID_REGEX = Regex(
            """<a[^>]*id=["']download["'][^>]*href=["']([^"']+)["']""",
            RegexOption.IGNORE_CASE
        )
        private val VAR_PXL_REGEX = Regex("""var\s+pxl\s*=\s*['"]([^'"]+)['"]""", RegexOption.IGNORE_CASE)
        private val REDIRECT_CALL_REGEX = Regex(
            """s\s*\(\s*['"]o['"]\s*,\s*['"]([A-Za-z0-9+/=]+)['"]|ck\s*\(\s*['"]_wp_http_\d+['"]\s*,\s*['"]([^'"]+)['"]"""
        )
        private val REDIRECT_SIMPLE_REGEX = Regex("""'o','([A-Za-z0-9+/=]+)'""")
        private val WINDOW_LOCATION_REGEX = Regex("""window\.location\.href\s*=\s*['"]([^'"]+)['"]""")
        private val BLOCKED_PARTS = listOf("tinyurl", "telegram", "t.me/", "/tg", "google.com", "one.one.one.one", "snvhost.com")

        internal fun findHubCloudNextUrl(html: String, baseUrl: String): String? {
            val rawUrl = findAnchorHref(html) { href, _ -> href.contains("hubcloud.php", ignoreCase = true) }
                // hubcloud.mov/box/<id> links to its button page via a ?t=<hex> query token.
                ?: findAnchorHref(html) { href, _ ->
                    href.contains("/box/", ignoreCase = true) && href.contains("?t=", ignoreCase = true)
                }
                ?: DOWNLOAD_ID_REGEX.find(html)?.groupValues?.get(1)?.takeIf { it.isNotBlank() }
                // vcloud.my wraps its step-2 ?token= URL inside double Base64: var url = atob(atob('...'));
                ?: VAR_URL_ATOB2_REGEX.find(html)?.groupValues?.get(1)?.let { encoded ->
                    runCatching { decodeBase64(decodeBase64(encoded)).trim() }
                        .getOrNull()
                        ?.takeIf { it.startsWith("http", ignoreCase = true) }
                }
                ?: VAR_URL_REGEX.find(html)?.groupValues?.get(1)
            return rawUrl?.let { resolveRelative(baseUrl, it.replace("&amp;", "&")) }
        }

        internal fun parseHubCloudButtons(html: String): List<HubCloudLink> {
            val header = CARD_HEADER_REGEX.find(html)?.groupValues?.get(1)
                ?.let(::stripHtml)
                ?.takeIf { it.isNotBlank() }
                ?: TITLE_REGEX.find(html)?.groupValues?.get(1)
                    ?.let(::stripHtml)
                    ?.takeIf { it.isNotBlank() }
            val sizeLabel = SIZE_REGEX.find(html)?.groupValues?.get(1)
                ?.let(::stripHtml)
                ?.takeIf { it.isNotBlank() }
            val quality = parseQuality(header.orEmpty())
            val pxl = VAR_PXL_REGEX.find(html)?.groupValues?.get(1)

            return buildList {
                for (match in ANCHOR_REGEX.findAll(html)) {
                    var href = match.groupValues[1].trim().replace("&amp;", "&")
                    val text = stripHtml(match.groupValues[2]).lowercase(Locale.ROOT)
                    if (!href.startsWith("http")) continue
                    if (BLOCKED_PARTS.any { href.contains(it, ignoreCase = true) }) continue
                    if (href.contains("negn6f")) {
                        if (pxl.isNullOrBlank()) continue
                        href = pxl
                    }

                    val label = when {
                        text.contains("fslv2") -> "HubCloud - FSLv2"
                        text.contains("fsl") -> "HubCloud - FSL"
                        text.contains("pixeldra") || href.contains("pixeldrain", ignoreCase = true) -> "HubCloud - Pixeldrain"
                        text.contains("buzzserver") || text.contains("buzz server") || text.contains("fuckingfast") -> "HubCloud - BuzzServer"
                        text.contains("s3 server") -> "HubCloud - S3"
                        text.contains("mega server") -> "HubCloud - Mega"
                        href.contains("r2.dev", ignoreCase = true) -> "Direct R2"
                        href.contains("workers.dev", ignoreCase = true) -> "ZipDisk"
                        text.contains("10gbps") -> "HubCloud - 10Gbps"
                        text.contains("instant download") || text.contains("download file") -> "HubCloud - Direct"
                        else -> continue
                    }
                    add(
                        HubCloudLink(
                            label = label,
                            url = href,
                            quality = quality,
                            fileName = header,
                            sizeLabel = sizeLabel
                        )
                    )
                }
            }
        }

        internal fun decodeRedirectPayload(html: String, json: Json): String? {
            val combined = REDIRECT_CALL_REGEX.findAll(html)
                .joinToString("") { it.groupValues[1].ifEmpty { it.groupValues[2] } }
                .ifEmpty { REDIRECT_SIMPLE_REGEX.find(html)?.groupValues?.get(1).orEmpty() }
            if (combined.isBlank()) return null

            return runCatching {
                val step1 = decodeBase64(combined)
                val step2 = decodeBase64(step1)
                val step3 = rot13(step2)
                val step4 = decodeBase64(step3)
                val obj = json.parseToJsonElement(step4).jsonObject
                val encoded = obj["o"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                    ?: return null
                decodeBase64(encoded).trim().takeIf { it.startsWith("http") }
            }.getOrNull()
        }

        internal fun rot13(value: String): String = buildString(value.length) {
            for (ch in value) {
                append(
                    when (ch) {
                        in 'a'..'m', in 'A'..'M' -> ch + 13
                        in 'n'..'z', in 'N'..'Z' -> ch - 13
                        else -> ch
                    }
                )
            }
        }

        internal fun decodeBase64(value: String): String {
            val cleaned = value.trim()
            return String(Base64.getMimeDecoder().decode(cleaned), Charsets.UTF_8)
        }

        internal fun normalizePixeldrain(url: String): HubCloudLink? {
            val match = Regex("""/(?:file|u)/([A-Za-z0-9]+)""").find(url) ?: return null
            val fileId = match.groupValues[1]
            val parsed = url.toHttpUrlOrNull() ?: return null
            return HubCloudLink(
                label = "Pixeldrain",
                url = "${parsed.scheme}://${parsed.host}/api/file/$fileId?download",
                quality = StreamQuality.UNKNOWN
            )
        }

        internal fun unwrapLinkParam(url: String): String? {
            val idx = url.indexOf("link=")
            if (idx < 0) return null
            return url.substring(idx + 5).takeIf { it.startsWith("http") }
        }

        internal fun parseQuality(text: String): StreamQuality {
            val parsed = StreamQuality.parse(text)
            if (parsed != StreamQuality.UNKNOWN) return parsed
            return if (text.contains("uhd", ignoreCase = true)) StreamQuality.Q2160 else StreamQuality.Q1080
        }

        internal fun isDirectMediaUrl(url: String): Boolean {
            val path = url.substringBefore('?').lowercase(Locale.ROOT)
            return path.endsWith(".m3u8") || path.endsWith(".mpd") || path.endsWith(".mp4") || path.endsWith(".mkv")
        }

        internal fun detectAudioLanguage(text: String): String? = when {
            text.contains("dual audio", ignoreCase = true) ||
                (text.contains("hindi", ignoreCase = true) && text.contains("english", ignoreCase = true)) -> "Hindi / English"
            text.contains("multi audio", ignoreCase = true) || text.contains("multi-audio", ignoreCase = true) -> "Multi"
            text.contains("hindi", ignoreCase = true) -> "Hindi"
            text.contains("english", ignoreCase = true) -> "English"
            else -> null
        }

        private fun findAnchorHref(html: String, predicate: (href: String, text: String) -> Boolean): String? {
            for (match in ANCHOR_REGEX.findAll(html)) {
                val href = match.groupValues[1].trim()
                val text = stripHtml(match.groupValues[2])
                if (predicate(href, text)) return href
            }
            return null
        }

        internal fun isNonPlayableContentType(contentType: String): Boolean {
            val lower = contentType.lowercase(Locale.ROOT)
            return lower.contains("text/html") ||
                lower.contains("application/zip") ||
                lower.contains("application/x-zip")
        }

        internal fun sanitizeUrl(url: String): String =
            url.trim()
                .replace(" ", "%20")
                .replace("[", "%5B")
                .replace("]", "%5D")

        internal fun labelPriority(label: String): Int = when (label) {
            "HubCloud - FSLv2" -> 0
            "HubCloud - FSL" -> 1
            "HubCloud - Pixeldrain", "Pixeldrain" -> 2
            "Direct R2" -> 3
            "HubCloud - Direct", "HubCloud - 10Gbps" -> 4
            "HubCloud - BuzzServer" -> 5
            "ZipDisk" -> 6
            else -> 7
        }

        internal fun resolveRelative(baseUrl: String, target: String): String? {
            val trimmed = target.trim()
            if (trimmed.isEmpty()) return null
            if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) return trimmed
            val base = baseUrl.toHttpUrlOrNull() ?: return null
            return base.resolve(trimmed)?.toString()
        }

        internal fun stripHtml(raw: String): String =
            raw.replace(TAG_REGEX, " ")
                .replace("&nbsp;", " ")
                .replace("&amp;", "&")
                .replace(Regex("""\s+"""), " ")
                .trim()
    }
}
