package com.ivor.openstream.data.remote.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Text and rating fields have defaults: TMDB leaves them null or out for new and obscure seasons
 * (an episode with no `production_code`, no overview yet), and with `coerceInputValues` a default
 * turns that into an empty value instead of failing the whole season. The numbers that place an
 * episode stay required; a season without them cannot be shown correctly anyway.
 */
@Serializable
data class SeasonDetailsDto(
    @SerialName("_id") val _id: String = "",
    @SerialName("air_date") val airDate: String? = null,
    @SerialName("episodes") val episodes: List<EpisodeDto> = emptyList(),
    @SerialName("name") val name: String = "",
    @SerialName("overview") val overview: String = "",
    @SerialName("id") val id: Int,
    @SerialName("poster_path") val posterPath: String? = null,
    @SerialName("season_number") val seasonNumber: Int
)

@Serializable
data class EpisodeDto(
    @SerialName("air_date") val airDate: String? = null,
    @SerialName("episode_number") val episodeNumber: Int,
    @SerialName("id") val id: Int,
    @SerialName("name") val name: String = "",
    @SerialName("overview") val overview: String = "",
    @SerialName("production_code") val productionCode: String = "",
    @SerialName("runtime") val runtime: Int? = null,
    @SerialName("season_number") val seasonNumber: Int,
    @SerialName("show_id") val showId: Int = 0,
    @SerialName("still_path") val stillPath: String? = null,
    @SerialName("vote_average") val voteAverage: Double = 0.0,
    @SerialName("vote_count") val voteCount: Int = 0
)
