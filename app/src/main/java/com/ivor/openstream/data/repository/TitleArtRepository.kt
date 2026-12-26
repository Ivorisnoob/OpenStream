package com.ivor.openstream.data.repository

import androidx.collection.LruCache
import com.ivor.openstream.data.remote.TmdbApi
import com.ivor.openstream.data.remote.model.ImageDto
import com.ivor.openstream.data.remote.model.TitleImagesDto
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException

/** The pictures a full-screen page is built from: the title's own lettering and a poster without any. */
data class TitleArt(
    val logoPath: String? = null,
    val logoAspect: Float = 1f,
    /** A poster with no words on it, so the logo can sit on top. */
    val cleanPosterPath: String? = null
)

@Singleton
class TitleArtRepository @Inject constructor(private val api: TmdbApi) {

    private val cache = LruCache<String, TitleArt>(120)

    /** Null when TMDB could not be asked; a title without artwork gets an empty [TitleArt]. */
    suspend fun find(mediaType: String, id: Int, originalLanguage: String? = null): TitleArt? {
        val language = Locale.getDefault().language
        val key = "$mediaType:$id:$language"
        cache[key]?.let { return it }
        return try {
            val languages = listOfNotNull(language, "en", originalLanguage, "null").distinct()
            val images = api.getImages(mediaType, id, languages.joinToString(","))
            images.pick(languages).also { cache.put(key, it) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
    }
}

/** The best logo in the first of [languages] that has one, and the best poster without words. */
internal fun TitleImagesDto.pick(languages: List<String>): TitleArt {
    // Vector logos cannot be drawn by the image loader; TMDB nearly always has a PNG as well.
    val drawable = logos.filter { it.filePath.endsWith(".png", ignoreCase = true) && it.aspectRatio > 0f }
    val logo = languages.firstNotNullOfOrNull { code ->
        drawable.filter { (it.language ?: "null") == code }.maxByOrNull(ImageDto::voteAverage)
    }
    return TitleArt(
        logoPath = logo?.filePath,
        logoAspect = logo?.aspectRatio ?: 1f,
        cleanPosterPath = posters.filter { it.language == null }.maxByOrNull(ImageDto::voteAverage)?.filePath
    )
}
