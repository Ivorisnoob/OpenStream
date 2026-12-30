package com.ivor.openstream.data.streaming.providers

import com.ivor.openstream.data.streaming.BROWSER_USER_AGENT
import com.ivor.openstream.domain.model.MediaIdentity
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.Locale

/**
 * One Stremio add-on, spoken over its public HTTP protocol
 * (https://github.com/Stremio/stremio-addon-sdk/blob/master/docs/protocol.md):
 * `{base}/manifest.json` says what it serves, and `{base}/{resource}/{type}/{id}.json` answers for
 * one title. A configured add-on keeps its settings in [baseUrl], as path segments or a query, so
 * every request is built from it whole.
 *
 * The calls block; make them on an I/O dispatcher.
 */
internal class StremioAddonClient(
    private val baseUrl: String,
    private val displayName: String,
    private val client: OkHttpClient,
    private val json: Json
) {
    private val base: HttpUrl? = baseUrl.toHttpUrlOrNull()

    /** Kept once it has been read: add-ons rarely change what they serve while the app runs. */
    @Volatile
    private var knownManifest: StremioManifest? = null

    /**
     * What the add-on says it serves. When it can't be read this time, the answer assumes the usual
     * add-on (every type, IMDb ids) and is not kept, so one bad moment doesn't last until a restart.
     */
    fun manifest(): StremioManifest {
        knownManifest?.let { return it }
        val root = runCatching { get("manifest.json") }.getOrNull() ?: return StremioManifest.UNKNOWN
        return StremioManifest(root).also { knownManifest = it }
    }

    /** The answer for one title, or null when the add-on has nothing for it. */
    fun ask(resource: String, type: String, videoId: String): JsonObject? = get(resource, type, "$videoId.json")

    /** Whether [url] is on the add-on's own server, which then works out the real link when it is opened. */
    fun hosts(url: String): Boolean = base != null && url.toHttpUrlOrNull()?.host == base.host

    private fun get(vararg path: String): JsonObject? {
        val url = base?.newBuilder()?.apply { path.forEach(::addPathSegment) }?.build()
            ?: throw IOException("Bad add-on address")
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", BROWSER_USER_AGENT)
            .header("Accept", "application/json")
            .build()
        val body = client.newCall(request).execute().use { response ->
            when {
                response.isSuccessful -> response.body?.string()
                // Many add-ons answer 404 for titles they don't have.
                response.code == 404 -> null
                else -> throw IOException("$displayName returned HTTP ${response.code}")
            }
        }
        return body?.let { json.parseToJsonElement(it) as? JsonObject }
    }
}

/** What an add-on's manifest says it serves. Anything it leaves out counts as "no limit". */
internal class StremioManifest(root: JsonObject) {
    private val resources: Map<String, JsonObject?> = (root["resources"] as? JsonArray).orEmpty()
        .mapNotNull { resource ->
            // Either its name, or an object that narrows types and id prefixes for itself.
            when (resource) {
                is JsonPrimitive -> resource.contentOrNull?.let { it to null }
                is JsonObject -> resource.text("name")?.let { it to resource }
                else -> null
            }
        }
        .toMap()
    private val types = root["types"]
    private val idPrefixes = root["idPrefixes"]

    fun serves(resource: String, type: String): Boolean {
        if (resources.isNotEmpty() && resource !in resources) return false
        val served = (resources[resource]?.get("types") ?: types).strings()
        return served.isEmpty() || type in served
    }

    /**
     * The ids to ask [resource] with, the preferred kind first. An add-on that names no prefixes is
     * asked by IMDb id, as in Stremio itself.
     */
    fun videoIds(resource: String, identity: MediaIdentity): List<String> {
        val prefixes = (resources[resource]?.get("idPrefixes") ?: idPrefixes).strings()
        val suffix = if (identity.tmdbType == "movie") "" else ":${identity.season}:${identity.episode}"
        val imdb = identity.imdbId?.takeIf { it.startsWith("tt") }
        val takesImdb = prefixes.isEmpty() || prefixes.any { it.startsWith("tt") || it == "imdb" }
        val takesTmdb = prefixes.any { it.startsWith("tmdb") }
        return buildList {
            if (imdb != null && takesImdb) add(imdb + suffix)
            if (takesTmdb) add("tmdb:${identity.tmdbId}$suffix")
        }
    }

    companion object {
        /** An add-on whose manifest could not be read. */
        val UNKNOWN = StremioManifest(JsonObject(emptyMap()))
    }
}

/** Stremio's word for what [this] is. */
internal val MediaIdentity.stremioType: String get() = if (tmdbType == "movie") "movie" else "series"

/** The text at [key]. Some add-ons write for a web page, so its escapes are undone. */
internal fun JsonObject.text(key: String): String? =
    (get(key) as? JsonPrimitive)?.contentOrNull?.let { raw ->
        if ('&' !in raw) raw
        else raw.replace("&apos;", "'").replace("&#39;", "'").replace("&quot;", "\"")
            .replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&")
    }

/** An address at [key], exactly as given. */
internal fun JsonObject.address(key: String): String? = (get(key) as? JsonPrimitive)?.contentOrNull?.trim()

private fun JsonElement?.strings(): List<String> =
    (this as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.trim() }.filter { it.isNotEmpty() }

/**
 * The request headers an add-on asks for (`behaviorHints.proxyHeaders.request`), without what it has
 * no say in: headers that govern the transfer itself, which the player sets, and names or values
 * that are not plain text, which OkHttp would throw on. Our User-Agent stands unless it names one.
 */
internal fun stremioRequestHeaders(asked: JsonObject?): Map<String, String> {
    val headers = sortedMapOf<String, String>(String.CASE_INSENSITIVE_ORDER)
    asked?.forEach { (name, element) ->
        val value = (element as? JsonPrimitive)?.takeIf { it.isString }?.content?.trim() ?: return@forEach
        val isPlain = HEADER_NAME.matches(name) && value.isNotEmpty() && value.length <= MAX_HEADER_LENGTH && value.all { it in ' '..'~' }
        if (isPlain && name.lowercase(Locale.ROOT) !in TRANSFER_HEADERS && headers.size < MAX_HEADERS) headers[name] = value
    }
    if ("User-Agent" !in headers) headers["User-Agent"] = BROWSER_USER_AGENT
    return LinkedHashMap(headers)
}

private val HEADER_NAME = Regex("[A-Za-z0-9_-]{1,64}")
private const val MAX_HEADERS = 16
private const val MAX_HEADER_LENGTH = 2048
private val TRANSFER_HEADERS = setOf(
    "host", "connection", "content-length", "content-type", "transfer-encoding", "range", "if-range",
    "accept-encoding", "upgrade", "te", "trailer", "expect", "keep-alive"
)
