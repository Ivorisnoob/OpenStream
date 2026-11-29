package com.ivor.openstream.data.streaming

import com.ivor.openstream.domain.model.VideoServer

/**
 * Whether a URL a source handed back may be loaded as a stream or subtitle: http or https with a
 * host. LAN and private addresses are allowed on purpose (a Stremio add-on or a CDN can live on
 * the viewer's own network).
 *
 * Every other scheme is refused. The player, the download manager and the cast proxy all read
 * through Media3's DefaultDataSource, which also opens `file:`, `content:`, `asset:` and `data:`
 * URIs; a source that answered with `file:///data/data/...` would otherwise have the app read its
 * own private files, and casting would serve them to the network. Downloads and imported files
 * never pass through here: they are opened by the app, not offered by a source.
 */
fun String.isRemoteMediaUrl(): Boolean {
    val trimmed = trim()
    val schemeEnd = trimmed.indexOf("://")
    if (schemeEnd <= 0) return false
    val scheme = trimmed.substring(0, schemeEnd).lowercase()
    if (scheme != "http" && scheme != "https") return false
    val authority = trimmed.substring(schemeEnd + 3)
        .substringBefore('/')
        .substringBefore('?')
        .substringBefore('#')
        .substringAfterLast('@')
    val host = if (authority.startsWith('[')) authority.substringAfter('[').substringBefore(']') else authority.substringBefore(':')
    return host.isNotBlank()
}

/**
 * [servers] with anything a source must not hand to the player taken out: servers whose stream
 * URL is not [isRemoteMediaUrl], and subtitles on such a URL (the server itself stays).
 */
internal fun List<VideoServer>.withRemoteUrlsOnly(): List<VideoServer> = mapNotNull { server ->
    if (!server.url.isRemoteMediaUrl()) return@mapNotNull null
    if (server.subtitles.all { it.url.isRemoteMediaUrl() }) server
    else server.copy(subtitles = server.subtitles.filter { it.url.isRemoteMediaUrl() })
}
