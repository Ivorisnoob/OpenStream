package com.ivor.openstream.data.streaming

import android.net.Uri
import android.util.Log
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheDataSource
import com.ivor.openstream.di.PlaybackBuffer
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Bytes a stream already sent, kept on disk so going back over a watched part, or reopening the
 * episode while its links still work, reads from the phone instead of the network.
 *
 * It sits behind the read-only download cache and in front of the network, in its own evictable
 * folder (sized from the Cache size setting, see DownloadModule), so ordinary playback can never
 * push out a copy the viewer asked to keep.
 *
 * - **What is kept:** every GET for media: segments, progressive files, keys. Playlists are not:
 *   ExoPlayer asks for them with gzip allowed, and an `.m3u8`/`.mpd` must be fresh each time
 *   because a stale one can point at links that have since expired. Segments disguised as images
 *   or with no extension at all (common on anime CDNs) are kept too, which an extension allowlist
 *   missed.
 * - **How it is keyed:** a hash of the URL, the cache key and the request headers. Not per
 *   playback session, so reopening a title the search answered from its short-lived cache finds
 *   its bytes again. A provider's links are signed per answer, so a new answer is a new key and
 *   never mixes with an old one. URLs and headers never reach the disk's key index in the clear.
 * - **When it is dropped:** whatever the current stream wrote is removed if that stream fails to
 *   play (it may have been an error page served as 200), and anything untouched for a day is
 *   cleared at startup, since the links that wrote it have expired by then.
 */
@UnstableApi
@Singleton
class StreamCache @Inject constructor(
    @PlaybackBuffer private val cache: Cache
) {
    /** Keys the current item has read or written, so a failed stream can take its bytes away. */
    private val currentItemKeys: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private val maintenance = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "stream-cache").apply { isDaemon = true; priority = Thread.MIN_PRIORITY }
    }
    @Volatile private var trimmed = false

    /** The network wrapped so media bytes go through this cache; see the class comment. */
    fun wrap(network: DataSource.Factory): DataSource.Factory {
        val cached = CacheDataSource.Factory()
            .setCache(cache)
            .setUpstreamDataSourceFactory(network)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
        trimStaleOnce()
        return DataSource.Factory { Routing(network.createDataSource(), cached.createDataSource()) }
    }

    /** A new item is playing: what the last one wrote stays, but is no longer this item's. */
    fun onNewItem() = currentItemKeys.clear()

    /**
     * The current item failed as a source (not a dropped connection). Its bytes may be what
     * failed, so they go; a retry or another server fetches them fresh.
     */
    fun discardCurrentItem() {
        val keys = currentItemKeys.toList()
        currentItemKeys.clear()
        if (keys.isEmpty()) return
        maintenance.execute { keys.forEach { key -> runCatching { cache.removeResource(key) } } }
    }

    private fun trimStaleOnce() {
        if (trimmed) return
        trimmed = true
        maintenance.execute {
            val cutoff = System.currentTimeMillis() - STALE_AFTER_MS
            var removed = 0
            runCatching {
                for (key in cache.keys.toList()) {
                    val spans = cache.getCachedSpans(key)
                    if (spans.isEmpty() || spans.all { it.lastTouchTimestamp < cutoff }) {
                        cache.removeResource(key)
                        removed++
                    }
                }
            }.onFailure { Log.w(TAG, "Could not trim the stream cache: ${it.message}") }
            if (removed > 0) Log.d(TAG, "Cleared $removed stale cached streams")
        }
    }

    private inner class Routing(
        private val network: DataSource,
        private val cached: DataSource
    ) : DataSource {
        private var active: DataSource? = null

        override fun open(dataSpec: DataSpec): Long {
            if (!dataSpec.isCacheableMedia()) {
                active = network
                return network.open(dataSpec)
            }
            val key = keyOf(dataSpec)
            currentItemKeys += key
            active = cached
            return cached.open(
                dataSpec.buildUpon()
                    .setKey(key)
                    .setFlags(dataSpec.flags or DataSpec.FLAG_ALLOW_CACHE_FRAGMENTATION)
                    .build()
            )
        }

        override fun addTransferListener(transferListener: TransferListener) {
            network.addTransferListener(transferListener)
            cached.addTransferListener(transferListener)
        }

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
            checkNotNull(active).read(buffer, offset, length)

        override fun getUri(): Uri? = active?.uri
        override fun getResponseHeaders(): Map<String, List<String>> = active?.responseHeaders.orEmpty()

        override fun close() {
            val source = active
            active = null
            source?.close()
        }
    }

    private companion object {
        const val TAG = "StreamCache"
        const val STALE_AFTER_MS = 24L * 60 * 60 * 1000
        val PLAYLIST_EXTENSIONS = setOf("m3u8", "m3u", "mpd")

        fun DataSpec.isCacheableMedia(): Boolean {
            if (httpMethod != DataSpec.HTTP_METHOD_GET) return false
            // ExoPlayer allows gzip only for manifests and playlists, never for media.
            if (isFlagSet(DataSpec.FLAG_ALLOW_GZIP)) return false
            val scheme = uri.scheme?.lowercase()
            if (scheme != "http" && scheme != "https") return false
            val extension = uri.lastPathSegment?.substringAfterLast('.', "")?.lowercase()
            return extension !in PLAYLIST_EXTENSIONS
        }

        fun keyOf(spec: DataSpec): String {
            val identity = buildString {
                append(spec.uri)
                append('\u0000').append(spec.key)
                for ((name, value) in spec.httpRequestHeaders.toSortedMap(String.CASE_INSENSITIVE_ORDER)) {
                    append('\u0000').append(name.lowercase()).append('\u0000').append(value)
                }
            }
            return MessageDigest.getInstance("SHA-256").digest(identity.toByteArray())
                .joinToString("") { "%02x".format(it) }
        }
    }
}
