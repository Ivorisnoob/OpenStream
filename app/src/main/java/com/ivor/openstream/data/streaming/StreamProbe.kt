package com.ivor.openstream.data.streaming

import com.ivor.openstream.domain.model.VideoServer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton

/**
 * Whether a source can actually be played right now. Kept as an interface so the prefetch cache
 * and its tests can ask the question without real HTTP.
 */
/** What a probe learned about a link; see [StreamProbe.verdict]. */
enum class ProbeVerdict { PLAYABLE, DEAD, UNKNOWN }

fun interface StreamAvailabilityProbe {
    suspend fun isPlayable(server: VideoServer): Boolean
}

/**
 * Answers one question about a source: will the player actually be able to read video from it?
 *
 * A search only proves that a provider produced a URL, not that the URL still serves media. Dead
 * hosts answer with 403/404, an HTML error or login page, an empty body, or a playlist whose
 * segments are gone. Playback only finds that out after the player screen has opened, and the
 * recovery is another search, which is exactly the flash-of-nothing this probe prevents for
 * prefetched episodes.
 *
 * The probe reads a prefix, never a whole file: the first bytes of a progressive stream, the
 * manifest of an HLS/DASH stream and the first segment (or the first variant's first segment) of
 * a playlist. It sends the same headers playback will send and follows redirects, so a source
 * that only works with its Referer still passes. Blocking network calls run on [Dispatchers.IO]
 * with a short call timeout of their own; [isPlayable] never throws.
 */
@Singleton
class StreamProbe @Inject constructor(
    @Named("StreamingClient") client: OkHttpClient
) : StreamAvailabilityProbe {
    // Own timeouts so a dead host cannot hold a prefetch for the streaming client's 20s call
    // timeout. newBuilder keeps the shared connection pool, dispatcher and DNS.
    private val probeClient = client.newBuilder()
        .connectTimeout(CONNECT_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        .readTimeout(READ_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        .callTimeout(CALL_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        .build()

    /**
     * True when [server] served a readable stream when asked just now. False covers every failure
     * mode on purpose: the caller only needs to know whether to trust the source.
     */
    override suspend fun isPlayable(server: VideoServer): Boolean = verdict(server) == ProbeVerdict.PLAYABLE

    /**
     * Like [isPlayable], but tells a link that answered and is dead (an error status, an error
     * page, an empty body, a playlist whose segments are gone) from one that did not answer in
     * time. Only the first is grounds to skip a source: a slow host on a slow connection plays
     * fine once it answers, so a timeout or a dropped connection is [ProbeVerdict.UNKNOWN].
     */
    suspend fun verdict(server: VideoServer): ProbeVerdict = withContext(Dispatchers.IO) {
        try {
            val playable = withTimeoutOrNull(PROBE_TIMEOUT_MS) {
                when {
                    server.isHls -> probeHls(server.url, server.headers)
                    server.streamType == "DASH" -> probeDash(server.url, server.headers)
                    else -> probeDirect(server.url, server.headers)
                }
            }
            when (playable) {
                null -> ProbeVerdict.UNKNOWN
                true -> ProbeVerdict.PLAYABLE
                false -> ProbeVerdict.DEAD
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: java.io.IOException) {
            ProbeVerdict.UNKNOWN
        } catch (_: Exception) {
            ProbeVerdict.DEAD
        }
    }

    /** A progressive file, or a playlist a provider delivered without saying so. */
    private fun probeDirect(url: String, headers: Map<String, String>): Boolean {
        val head = readHead(url, headers, DIRECT_SNIFF_BYTES) ?: return false
        // Some providers hand out an .mp4-named URL that is really an HLS playlist.
        if (head.looksLikePlaylist()) return probeHls(url, headers)
        return !head.looksLikeErrorDocument()
    }

    private fun probeHls(url: String, headers: Map<String, String>): Boolean {
        val playlist = readHead(url, headers, MANIFEST_BYTES, sendRange = false) ?: return false
        val text = playlist.text
        if (!playlist.startsWithPlaylistTag()) return false
        if (isMasterPlaylist(text)) {
            val variant = firstVariant(text, url) ?: return false
            val variantPlaylist = readHead(variant, headers, MANIFEST_BYTES, sendRange = false)
                ?: return false
            val variantText = variantPlaylist.text
            if (!variantPlaylist.startsWithPlaylistTag()) return false
            return probeMediaPlaylist(variantText, variant, headers)
        }
        return probeMediaPlaylist(text, url, headers)
    }

    private fun probeMediaPlaylist(text: String, baseUrl: String, headers: Map<String, String>): Boolean {
        firstKeyUri(text, baseUrl)?.let { keyUrl ->
            val keyHead = readHead(keyUrl, headers, KEY_BYTES, sendRange = false) ?: return false
            if (keyHead.looksLikeErrorDocument()) return false
        }
        firstMapSegment(text, baseUrl)?.let { mapSeg ->
            if (!probeSegment(mapSeg, headers)) return false
        }
        val segment = firstSegment(text, baseUrl) ?: return false
        return probeSegment(segment, headers)
    }

    private fun probeDash(url: String, headers: Map<String, String>): Boolean {
        val manifest = readHead(url, headers, MANIFEST_BYTES, sendRange = false) ?: return false
        return manifest.text.contains("<MPD") ||
            manifest.contentType?.contains("dash+xml", ignoreCase = true) == true
    }

    private fun probeSegment(segment: Segment, headers: Map<String, String>): Boolean {
        val head = readHead(segment.url, headers, SEGMENT_SNIFF_BYTES, segment.range) ?: return false
        return !head.looksLikeErrorDocument()
    }

    /** A few bytes of a manifest or media file, plus what the server called it. */
    private class Head(val contentType: String?, bytes: ByteArray) {
        val text: String = bytes.toString(Charsets.UTF_8)

        fun startsWithPlaylistTag(): Boolean =
            text.trimStart('\uFEFF', ' ', '\t', '\r', '\n').startsWith("#EXTM3U")

        fun looksLikePlaylist(): Boolean = startsWithPlaylistTag()

        /**
         * HTML/JSON/XML where media should be. A playlist is checked before this is asked, and a
         * DASH manifest is XML that the caller handled, so any other XML here is an error page.
         */
        fun looksLikeErrorDocument(): Boolean {
            val type = contentType.orEmpty().lowercase()
            if ("text/html" in type || "text/plain" in type || "application/json" in type || "xml" in type) {
                return true
            }
            val head = text.trimStart('\uFEFF', ' ', '\t', '\r', '\n').lowercase()
            return head.startsWith("<!doctype") ||
                head.startsWith("<html") ||
                head.startsWith("<?xml") ||
                head.startsWith("{\"") ||
                head.startsWith("[{") ||
                head.startsWith("error") ||
                head.startsWith("not found") ||
                head.startsWith("404") ||
                head.startsWith("403") ||
                head.startsWith("forbidden") ||
                head.startsWith("access denied") ||
                head.startsWith("expired") ||
                head.startsWith("unauthorized")
        }
    }

    private class Segment(val url: String, val range: String?)

    /**
     * Reads at most [limit] bytes of [url], with [range] when a playlist asked for one. Returns
     * null unless the server answered successfully with at least one byte. Closing the response
     * stops the download, so a server that ignores Range cannot make this expensive.
     */
    private fun readHead(
        url: String,
        headers: Map<String, String>,
        limit: Int,
        range: String? = null,
        sendRange: Boolean = true
    ): Head? {
        val target = url.toHttpUrlOrNull() ?: return null
        val request = Request.Builder()
            .url(target)
            .apply {
                headers.forEach { (name, value) ->
                    // The probe's own Range and coding win: it only wants a prefix.
                    if (!name.equals("Range", true) && !name.equals("Accept-Encoding", true)) {
                        header(name, value)
                    }
                }
                // Manifests are small and read whole; a Range there only risks a 416 from a host
                // that does not serve them as files.
                if (sendRange) header("Range", range ?: "bytes=0-${limit - 1}")
                // Identity so bytes on the wire and bytes read are the same count.
                header("Accept-Encoding", "identity")
            }
            .build()
        probeClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return null
            val body = response.body ?: return null
            val input = body.byteStream()
            val buffer = ByteArray(limit)
            var total = 0
            while (total < limit) {
                val read = input.read(buffer, total, limit - total)
                if (read <= 0) break
                total += read
            }
            if (total <= 0) return null
            return Head(response.header("Content-Type"), buffer.copyOf(total))
        }
    }

    private fun isMasterPlaylist(text: String): Boolean =
        text.lineSequence().any { it.trimStart().startsWith("#EXT-X-STREAM-INF") }

    /** The first variant URI of a master playlist, resolved against it. */
    private fun firstVariant(playlist: String, baseUrl: String): String? {
        val lines = playlist.lineSequence().map { it.trim() }.toList()
        val index = lines.indexOfFirst {
            it.startsWith("#EXT-X-STREAM-INF") && !it.startsWith("#EXT-X-I-FRAME-STREAM-INF")
        }
        if (index < 0) return null
        val uri = lines.drop(index + 1).firstOrNull { it.isNotEmpty() && !it.startsWith("#") }
            ?: return null
        return resolve(baseUrl, uri)
    }

    /** The first media segment of a playlist, honouring an `#EXT-X-BYTERANGE` before it. */
    private fun firstSegment(playlist: String, baseUrl: String): Segment? {
        var range: String? = null
        for (raw in playlist.lineSequence()) {
            val line = raw.trim()
            if (line.isEmpty()) continue
            if (line.startsWith("#EXT-X-BYTERANGE:")) {
                val spec = line.substringAfter(':').trim().substringBefore(',')
                val length = spec.substringBefore('@').toLongOrNull()
                if (length != null && length > 0) {
                    val offset = spec.substringAfter('@', "").toLongOrNull() ?: 0L
                    range = "bytes=$offset-${offset + length - 1}"
                }
                continue
            }
            if (line.startsWith("#")) continue
            val url = resolve(baseUrl, line) ?: return null
            return Segment(url, range)
        }
        return null
    }

    private fun firstKeyUri(playlist: String, baseUrl: String): String? {
        for (raw in playlist.lineSequence()) {
            val line = raw.trim()
            if (!line.startsWith("#EXT-X-KEY:")) continue
            if ("METHOD=NONE" in line.uppercase()) continue
            val uri = Regex("""URI="([^"]+)"""").find(line)?.groupValues?.get(1) ?: continue
            return resolve(baseUrl, uri)
        }
        return null
    }

    private fun firstMapSegment(playlist: String, baseUrl: String): Segment? {
        for (raw in playlist.lineSequence()) {
            val line = raw.trim()
            if (!line.startsWith("#EXT-X-MAP:")) continue
            val uri = Regex("""URI="([^"]+)"""").find(line)?.groupValues?.get(1) ?: continue
            val resolved = resolve(baseUrl, uri) ?: continue
            val rangeSpec = Regex("""BYTERANGE="([^"]+)"""").find(line)?.groupValues?.get(1)
            val range = rangeSpec?.let { spec ->
                val length = spec.substringBefore('@').toLongOrNull()
                if (length != null && length > 0) {
                    val offset = spec.substringAfter('@', "").toLongOrNull() ?: 0L
                    "bytes=$offset-${offset + length - 1}"
                } else null
            }
            return Segment(resolved, range)
        }
        return null
    }

    private fun resolve(baseUrl: String, reference: String): String? =
        baseUrl.toHttpUrlOrNull()?.resolve(reference)?.toString()

    private companion object {
        const val DIRECT_SNIFF_BYTES = 32 * 1024
        const val MANIFEST_BYTES = 256 * 1024
        const val SEGMENT_SNIFF_BYTES = 4 * 1024
        const val KEY_BYTES = 4 * 1024

        const val CONNECT_TIMEOUT_MS = 6_000L
        const val READ_TIMEOUT_MS = 6_000L
        const val CALL_TIMEOUT_MS = 10_000L
        const val PROBE_TIMEOUT_MS = 12_000L
    }
}
