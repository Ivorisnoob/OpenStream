package com.ivor.openstream.data.images

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.roundToInt

/**
 * Photos people picked for their profiles: small square copies in the app's own storage. They never
 * leave the device, not even in a backup, and the original can be moved or deleted.
 */
@Singleton
class ProfilePhotos @Inject constructor(@ApplicationContext private val context: Context) {

    /** Copies a picked photo in and returns its name, or null when it can't be read. */
    suspend fun add(source: Uri): String? = withContext(Dispatchers.IO) {
        try {
            val decoded = decode(source) ?: return@withContext null
            val side = minOf(decoded.width, decoded.height)
            val square = Bitmap.createBitmap(decoded, (decoded.width - side) / 2, (decoded.height - side) / 2, side, side)
            val small = if (side > SIZE) Bitmap.createScaledBitmap(square, SIZE, SIZE, true) else square
            // A new name each time, so no image cache can show the one before.
            val name = "${UUID.randomUUID()}.jpg"
            val target = file(context, name).apply { parentFile?.mkdirs() }
            target.outputStream().use { small.compress(Bitmap.CompressFormat.JPEG, 90, it) }
            name
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("ProfilePhotos", "Could not use that photo", e)
            null
        }
    }

    /** Deletes every photo no profile uses: replaced ones, and ones picked but never saved. */
    suspend fun keepOnly(names: Set<String>) = withContext(Dispatchers.IO) {
        folder(context).listFiles()?.forEach { if (it.name !in names) it.delete() }
        Unit
    }

    /**
     * The picture, scaled down and the right way up. Phones often store a portrait photo on its
     * side with a note saying how to turn it, and `BitmapFactory` ignores the note.
     */
    private fun decode(source: Uri): Bitmap? {
        val resolver = context.contentResolver
        fun shrink(width: Int, height: Int) = SIZE.toFloat() / minOf(width, height)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            return ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, source)) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val by = shrink(info.size.width, info.size.height)
                if (by < 1f) decoder.setTargetSize(
                    (info.size.width * by).roundToInt().coerceAtLeast(1),
                    (info.size.height * by).roundToInt().coerceAtLeast(1)
                )
            }
        }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(source)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val by = shrink(bounds.outWidth, bounds.outHeight)
        var sample = 1
        while (by * sample * 2 <= 1f) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        val decoded = resolver.openInputStream(source)?.use { BitmapFactory.decodeStream(it, null, options) } ?: return null
        val degrees = runCatching {
            resolver.openInputStream(source)?.use {
                when (ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                    else -> 0f
                }
            }
        }.getOrNull() ?: 0f
        if (degrees == 0f) return decoded
        return Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, Matrix().apply { postRotate(degrees) }, true)
    }

    companion object {
        private const val SIZE = 512

        private fun folder(context: Context) = File(context.noBackupFilesDir, "profile_photos")

        fun file(context: Context, name: String) = File(folder(context), name)
    }
}
