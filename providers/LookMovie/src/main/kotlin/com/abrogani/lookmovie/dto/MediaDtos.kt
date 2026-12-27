package com.abrogani.lookmovie.dto

import com.google.gson.annotations.SerializedName

// Gson bypasses Kotlin defaults, so anything the API may omit is nullable.

internal data class PagedDto<T>(
    val items: List<T>?,
    @SerializedName("_meta")
    val meta: PageMetaDto?,
)

internal data class PageMetaDto(
    val currentPage: Int?,
    val pageCount: Int?,
)

/** A movie or a show. The expandable fields are only present when requested through `expand`. */
internal data class MediaDto(
    val slug: String?,
    val title: String?,
    val description: String?,
    val year: Int?,
    val duration: Int?,
    val tagline: String?,
    val poster: Map<String, String?>?,
    val backdrop: Map<String, String?>?,
    val genres: List<GenreDto>?,
    @SerializedName("imdb_id")
    val imdbId: String?,
    @SerializedName("imdb_rating")
    val imdbRating: Double?,
    @SerializedName("original_lang")
    val originalLang: String?,
    @SerializedName("release_date")
    val releaseDate: String?,
    @SerializedName("first_air_date")
    val firstAirDate: String?,
    @SerializedName("resource_type")
    val resourceType: String?,
    @SerializedName("quality_label")
    val qualityLabel: String?,
    val related: List<MediaDto>?,
    val cast: List<CastDto>?,
    val episodes: List<EpisodeDto>?,
)

internal data class GenreDto(val title: String?)

internal data class CastDto(
    @SerializedName("full_name")
    val fullName: String?,
    val hero: String?,
    val photo: Map<String, String?>?,
)

internal data class EpisodeDto(
    val id: Long?,
    val season: Int?,
    val episode: Int?,
    val title: String?,
    val description: String?,
    @SerializedName("air_date")
    val airDate: String?,
    @SerializedName("still_path")
    val stillPath: String?,
)

internal data class HomeSectionDto(
    val code: String?,
    val items: List<MediaDto>?,
)
