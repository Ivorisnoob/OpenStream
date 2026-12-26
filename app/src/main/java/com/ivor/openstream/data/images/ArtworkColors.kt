@file:Suppress("RestrictedApi")

package com.ivor.openstream.data.images

import android.content.Context
import android.graphics.Bitmap
import androidx.collection.LruCache
import androidx.core.graphics.ColorUtils
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.size.Size
import coil3.toBitmap
import com.google.android.material.color.utilities.QuantizerCelebi
import com.google.android.material.color.utilities.Score
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The one colour that stands for a poster, found once and remembered on disk, so a title opens in
 * its own colours straight away the next time.
 */
object ArtworkColors {
    private const val PREFS = "artwork_colors"
    private const val MAX_STORED = 1_500
    private const val SAMPLE_PX = 72

    /** Stored when a picture has no colour worth using, such as a black and white poster. */
    private const val NO_COLOR = 0

    private val memory = LruCache<String, Int>(400)
    private val darkLogos = LruCache<String, Boolean>(100)

    /** The colour if it is already known, without touching the network. Null when unknown or colourless. */
    fun known(context: Context, path: String?): Int? {
        if (path.isNullOrBlank()) return null
        memory[path]?.let { return it.takeIf { color -> color != NO_COLOR } }
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (!prefs.contains(path)) return null
        return prefs.getInt(path, NO_COLOR).also { memory.put(path, it) }.takeIf { it != NO_COLOR }
    }

    /** The colour of the TMDB picture at [path], worked out if needed. */
    suspend fun find(context: Context, path: String?): Int? {
        if (path.isNullOrBlank()) return null
        known(context, path)?.let { return it }
        if (memory[path] == NO_COLOR) return null
        return withContext(Dispatchers.Default) {
            val bitmap = load(context, "https://image.tmdb.org/t/p/w154$path", SAMPLE_PX) ?: return@withContext null
            val color = dominant(bitmap)
            memory.put(path, color)
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            // Starting over now and then is simpler than tracking age, and the colours come back.
            if (prefs.all.size >= MAX_STORED) prefs.edit().clear().apply()
            prefs.edit().putInt(path, color).apply()
            color.takeIf { it != NO_COLOR }
        }
    }

    /** Whether a title logo is too dark to read over darkened artwork and should be drawn in white. */
    suspend fun isDarkLogo(context: Context, url: String): Boolean {
        darkLogos[url]?.let { return it }
        return withContext(Dispatchers.Default) {
            val bitmap = load(context, url, SAMPLE_PX * 2) ?: return@withContext false
            val pixels = bitmap.pixels()
            var solid = 0
            var bright = 0.0
            for (pixel in pixels) {
                if (pixel ushr 24 < 128) continue
                solid++
                bright += ColorUtils.calculateLuminance(pixel or (0xFF shl 24))
            }
            val dark = solid > 0 && bright / solid < 0.12
            darkLogos.put(url, dark)
            dark
        }
    }

    private fun dominant(bitmap: Bitmap): Int {
        val pixels = bitmap.pixels().filter { it ushr 24 == 0xFF }.toIntArray()
        if (pixels.isEmpty()) return NO_COLOR
        return Score.score(QuantizerCelebi.quantize(pixels, 96), 1, NO_COLOR, true).firstOrNull() ?: NO_COLOR
    }

    private fun Bitmap.pixels(): IntArray = IntArray(width * height).also { getPixels(it, 0, width, 0, 0, width, height) }

    private suspend fun load(context: Context, url: String, px: Int): Bitmap? = try {
        val result = SingletonImageLoader.get(context).execute(
            ImageRequest.Builder(context).data(url).size(Size(px, px)).allowHardware(false).build()
        )
        (result as? SuccessResult)?.image?.toBitmap()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Throwable) {
        null
    }
}
