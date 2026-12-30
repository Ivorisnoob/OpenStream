package com.ivor.openstream.data.remote.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

@Serializable
data class SubtitleDto(
    @SerialName("id") val id: String,
    @SerialName("url") val url: String,
    @SerialName("display") val display: String? = null,
    @SerialName("language") val language: String? = null,
    @SerialName("isHearingImpaired") val isHearingImpaired: Boolean = false,
    @SerialName("source") val source: String? = null,
    @SerialName("release") val release: String? = null,
    @SerialName("origin") val origin: String? = null,
    /** What the file's own host asks for, when it differs from the stream's. */
    @Transient val headers: Map<String, String> = emptyMap(),
    /** Fetched and unwrapped by the app when picked, rather than handed to the player as it is. */
    @Transient val loadOnDemand: Boolean = false
)
