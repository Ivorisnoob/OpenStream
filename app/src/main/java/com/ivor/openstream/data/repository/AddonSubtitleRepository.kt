package com.ivor.openstream.data.repository

import android.util.Log
import com.ivor.openstream.data.remote.model.SubtitleDto
import com.ivor.openstream.data.streaming.IdMappingService
import com.ivor.openstream.data.streaming.isRemoteMediaUrl
import com.ivor.openstream.data.streaming.providers.StremioAddonClient
import com.ivor.openstream.data.streaming.providers.address
import com.ivor.openstream.data.streaming.providers.stremioType
import com.ivor.openstream.data.streaming.providers.text
import com.ivor.openstream.data.subtitles.SavedSubtitleRepository
import com.ivor.openstream.domain.model.ExtensionEngineType
import com.ivor.openstream.domain.model.MarketplaceExtension
import com.ivor.openstream.domain.model.MediaIdentity
import com.ivor.openstream.domain.repository.ExtensionRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import okhttp3.OkHttpClient
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton

/**
 * Subtitles from the Stremio add-ons the viewer has turned on: those whose manifest lists the
 * `subtitles` resource, asked at `{base}/subtitles/{movie|series}/{id}.json`. One answer holds every
 * language, so the last title's is kept for a while and asking for another language costs nothing.
 */
@Singleton
class AddonSubtitleRepository @Inject constructor(
    private val extensions: ExtensionRepository,
    private val idMappingService: IdMappingService,
    @Named("StreamingClient") streamingClient: OkHttpClient,
    private val json: Json
) {
    /** The other subtitle sites are waited for together with these, so a slow add-on gets less time. */
    private val client = streamingClient.newBuilder().callTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS).build()
    private val addons = ConcurrentHashMap<String, StremioAddonClient>()

    private class Answer(val key: String, val at: Long, val subtitles: List<SubtitleDto>)

    @Volatile
    private var lastAnswer: Answer? = null

    suspend fun search(identity: MediaIdentity): List<SubtitleDto> =
        all(identity).fewOfEach(MAX_PER_LANGUAGE)

    suspend fun searchLanguage(identity: MediaIdentity, language: String): List<SubtitleDto> =
        all(identity).filter { it.language == language }.fewOfEach(MAX_PER_LANGUAGE_ASKED)

    /** Per add-on, so a large one doesn't crowd out the rest. */
    private fun List<SubtitleDto>.fewOfEach(max: Int): List<SubtitleDto> =
        groupBy { it.source to it.display }.flatMap { (_, same) -> same.take(max) }

    private suspend fun all(identity: MediaIdentity): List<SubtitleDto> = withContext(Dispatchers.IO) {
        val active = extensions.activeExtensions()
            .filter { it.manifest.engine.type == ExtensionEngineType.STREMIO && it.manifest.engine.servesSubtitles }
        if (active.isEmpty()) return@withContext emptyList()

        val key = active.joinToString("|", prefix = "${identity.cacheKey}|") { it.key }
        lastAnswer?.takeIf { it.key == key && System.currentTimeMillis() - it.at in 0 until KEEP_MS }
            ?.let { return@withContext it.subtitles }

        val known = idMappingService.enrich(identity)
        val answers = coroutineScope { active.map { async { ask(it, known) } }.awaitAll() }
        val subtitles = answers.filterNotNull().flatten().distinctBy { it.url }
        // Not while one of them failed: it may answer the next time.
        if (null !in answers) lastAnswer = Answer(key, System.currentTimeMillis(), subtitles)
        subtitles
    }

    /** One add-on's subtitles, or null when it could not be asked. */
    private fun ask(extension: MarketplaceExtension, identity: MediaIdentity): List<SubtitleDto>? {
        val name = extension.manifest.name
        return try {
            val addon = addons.getOrPut(extension.manifest.engine.endpoint) {
                StremioAddonClient(extension.manifest.engine.endpoint, name, client, json)
            }
            val manifest = addon.manifest()
            if (!manifest.serves(RESOURCE, identity.stremioType)) return emptyList()
            manifest.videoIds(RESOURCE, identity).firstNotNullOfOrNull { videoId ->
                addon.ask(RESOURCE, identity.stremioType, videoId)
                    ?.let { stremioSubtitles(it, name) }
                    ?.takeIf { it.isNotEmpty() }
            }.orEmpty()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.w(TAG, "$name: ${error.message}")
            null
        }
    }

    private companion object {
        const val TAG = "AddonSubtitles"
        const val RESOURCE = "subtitles"
        const val TIMEOUT_SECONDS = 8L
        const val KEEP_MS = 10 * 60_000L
        const val MAX_PER_LANGUAGE = 3
        const val MAX_PER_LANGUAGE_ASKED = 12
    }
}

/**
 * The usable entries of a `subtitles` answer. The protocol gives `id`, `url` and `lang`; the release
 * names are extras that OpenSubtitles' add-on sends. Entries without a language are left out.
 */
internal fun stremioSubtitles(answer: JsonObject, addonName: String): List<SubtitleDto> =
    (answer["subtitles"] as? JsonArray).orEmpty().mapNotNull { element ->
        val subtitle = element as? JsonObject ?: return@mapNotNull null
        val url = subtitle.address("url")?.takeIf { it.isRemoteMediaUrl() } ?: return@mapNotNull null
        val said = subtitle.text("lang")?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
        val language = OPEN_SUBTITLES_CODES[said.lowercase(Locale.ROOT)] ?: SavedSubtitleRepository.normalizeLanguage(said)
        SubtitleDto(
            id = "addon_" + Integer.toHexString(url.hashCode()),
            url = url,
            display = language?.let { SavedSubtitleRepository.languageName(it) } ?: said,
            language = language,
            source = addonName,
            release = (subtitle.text("movieReleaseName") ?: subtitle.text("subtitleFileName"))?.trim()?.takeIf { it.isNotEmpty() },
            // Their addresses rarely say what kind of file it is, and some are gzipped.
            loadOnDemand = true
        )
    }

/** OpenSubtitles' own codes, which many add-ons use, as the ones the rest of the app knows. */
private val OPEN_SUBTITLES_CODES = mapOf(
    "pob" to "pb", "pb" to "pb", "pt-br" to "pb", "zht" to "zt", "zt" to "zt", "zhe" to "ze", "ze" to "ze"
)
