package com.ivor.openstream.data.streaming.providers

private val EPISODE_TAG =
    Regex("""(?<![A-Za-z0-9])S(\d{1,2})[\s._-]*EP?(\d{1,4})(?:[\s._-]*EP?(\d{1,4}))?(?!\d)""", RegexOption.IGNORE_CASE)

/**
 * Whether a video file's name fits the episode asked for. A name without an "S01E02" tag says
 * nothing, so it passes; one tagged with another episode of the same season is the wrong file.
 *
 * TMDB counts some anime's seasons as one, so a file tagged with another season can be right:
 * Solo Leveling 1x18 is "S02E06". That is accepted only when the tag's episode is the requested
 * number itself or [episodeInOwnSeason], the episode's number within its real season.
 */
internal suspend fun fileNameFitsEpisode(
    fileName: String,
    season: Int,
    episode: Int,
    episodeInOwnSeason: suspend () -> Int?
): Boolean {
    val tags = EPISODE_TAG.findAll(fileName).map { match ->
        val first = match.groupValues[2].toInt()
        val last = match.groupValues[3].toIntOrNull() ?: first
        match.groupValues[1].toInt() to first..maxOf(first, last)
    }.toList()
    if (tags.isEmpty() || tags.any { (tagSeason, episodes) -> tagSeason == season && episode in episodes }) return true
    val otherSeasons = tags.filter { (tagSeason, _) -> tagSeason != season }.map { it.second }
    if (otherSeasons.isEmpty()) return false
    if (otherSeasons.any { episode in it }) return true
    val ownNumber = episodeInOwnSeason() ?: return false
    return otherSeasons.any { ownNumber in it }
}

private val EXTENDED_NAME = Regex("""filename\*\s*=\s*[\w-]*'[^']*'([^;]+)""", RegexOption.IGNORE_CASE)
private val PLAIN_NAME = Regex("""filename\s*=\s*(?:"([^"]*)"|([^;]+))""", RegexOption.IGNORE_CASE)

/** The file name in a `Content-Disposition` header, still percent-encoded when the server sent it so. */
internal fun dispositionFileName(header: String?): String? {
    if (header == null) return null
    val name = EXTENDED_NAME.find(header)?.groupValues?.get(1)?.replace("%20", " ")
        ?: PLAIN_NAME.find(header)?.let { it.groupValues[1].ifEmpty { it.groupValues[2] } }
    return name?.trim()?.takeIf { it.isNotEmpty() }
}
