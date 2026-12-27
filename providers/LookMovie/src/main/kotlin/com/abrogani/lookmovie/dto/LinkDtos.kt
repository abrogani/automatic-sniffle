package com.abrogani.lookmovie.dto

import com.google.gson.annotations.SerializedName

internal data class LinksDto(
    /** quality -> playlist url */
    val streams: Map<String, String?>?,
    val subtitles: List<SubtitleDto>?,
)

internal data class SubtitleDto(
    val language: String?,
    @SerializedName("iso_code")
    val isoCode: String?,
    val url: String?,
)

/** Body of the 428 and 429 responses. */
internal data class ApiErrorDto(
    @SerializedName("captcha_required")
    val captchaRequired: Boolean?,
    @SerializedName("limit_reached")
    val limitReached: Boolean?,
    val limit: Int?,
)
