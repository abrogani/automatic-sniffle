package com.abrogani.lookmovie.extensions

import com.abrogani.lookmovie.api.BASE_URL
import com.abrogani.lookmovie.dto.CastDto
import com.abrogani.lookmovie.dto.MediaDto
import com.flixclusive.model.media.Movie
import com.flixclusive.model.media.PartialMedia
import com.flixclusive.model.media.common.Cast
import com.flixclusive.model.media.common.Genre
import com.flixclusive.model.media.common.MediaIdSource
import com.flixclusive.model.media.common.MediaType

private const val SHOW_RESOURCE_TYPE = "show"

internal val MediaType.path: String
    get() = if (isShow) "shows" else "movies"

internal fun MediaDto.mediaType(default: MediaType): MediaType = when (resourceType) {
    null -> default
    SHOW_RESOURCE_TYPE -> MediaType.SHOW
    else -> MediaType.MOVIE
}

/** Returns null for entries that can't be opened (no slug or title). */
internal fun MediaDto.toPartialMedia(providerId: String, defaultType: MediaType): PartialMedia? {
    val slug = slug.orNullIfBlank() ?: return null
    val title = title.orNullIfBlank() ?: return null
    val type = mediaType(defaultType)

    return PartialMedia(
        type = type,
        id = slug,
        title = title,
        providerId = providerId,
        posterImage = poster.pick("w500", "w400", "w300"),
        backdropImage = backdrop.pick("w1280", "w780"),
        externalIds = externalIds(),
        genres = genreList(),
        homePage = "$BASE_URL/${type.path}/view/$slug",
        releaseDate = releaseMillis(),
        rating = imdbRating,
        language = originalLang.orNullIfBlank(),
        overview = description.orNullIfBlank(),
    )
}

internal fun MediaDto.toMovie(id: String, fallbackTitle: String, providerId: String): Movie = Movie(
    id = id,
    title = title.orNullIfBlank() ?: fallbackTitle,
    providerId = providerId,
    posterImage = poster.pick("w750", "w500", "w400"),
    backdropImage = backdrop.pick("w1280", "w780"),
    homePage = "$BASE_URL/movies/view/$id",
    externalIds = externalIds(),
    genres = genreList(),
    releaseDate = releaseMillis(),
    rating = imdbRating,
    runtime = duration?.takeIf { it > 0 },
    language = originalLang.orNullIfBlank(),
    overview = description.orNullIfBlank(),
    tagLine = tagline.orNullIfBlank(),
    certification = certificationOrQuality(),
    casts = castList(),
    recommendations = relatedList(providerId, MediaType.MOVIE),
)

internal fun MediaDto.releaseMillis(): Long? =
    (releaseDate ?: firstAirDate).toDateMillis() ?: year?.takeIf { it > 0 }?.toReleaseDate()

/** The API has no certifications, so the quality (e.g. FullHD) takes its place. */
internal fun MediaDto.certificationOrQuality(): String? = qualityLabel.orNullIfBlank()

internal fun MediaDto.externalIds(): Map<MediaIdSource, String> =
    imdbId.orNullIfBlank()?.let { mapOf(MediaIdSource.IMDB to it) }.orEmpty()

internal fun MediaDto.genreList(): List<Genre> =
    genres.orEmpty().mapNotNull { genre -> genre.title.orNullIfBlank()?.let { Genre(name = it) } }

internal fun MediaDto.castList(): List<Cast> = cast.orEmpty().mapNotNull { it.toCast() }

internal fun MediaDto.relatedList(providerId: String, type: MediaType): List<PartialMedia> =
    related.orEmpty().mapNotNull { it.toPartialMedia(providerId, type) }

private fun CastDto.toCast(): Cast? = fullName.orNullIfBlank()?.let {
    Cast(name = it, character = hero.orNullIfBlank(), profileImage = photo.pick("w185", "w90"))
}

/** The first non-blank image among [sizes], or whichever one exists. */
private fun Map<String, String?>?.pick(vararg sizes: String): String? {
    if (this == null) return null
    val image = sizes.firstNotNullOfOrNull { this[it].orNullIfBlank() }
        ?: values.firstNotNullOfOrNull { it.orNullIfBlank() }
    return image?.withScheme()
}
