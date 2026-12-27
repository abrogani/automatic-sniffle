package com.abrogani.cloudstream.util

import com.flixclusive.model.media.Movie
import com.flixclusive.model.media.PartialMedia
import com.flixclusive.model.media.Show
import com.flixclusive.model.media.common.Cast
import com.flixclusive.model.media.common.Genre
import com.flixclusive.model.media.common.MediaIdSource
import com.flixclusive.model.media.common.MediaType
import com.flixclusive.model.media.common.tv.Episode
import com.flixclusive.model.media.common.tv.Season
import com.flixclusive.model.provider.link.Flag
import com.flixclusive.model.provider.link.Stream
import com.flixclusive.model.provider.link.Subtitle
import com.lagradost.cloudstream3.ActorData
import com.lagradost.cloudstream3.AnimeSearchResponse
import com.lagradost.cloudstream3.EpisodeResponse
import com.lagradost.cloudstream3.LiveSearchResponse
import com.lagradost.cloudstream3.LoadResponse
import com.lagradost.cloudstream3.LoadResponse.Companion.getAniListId
import com.lagradost.cloudstream3.LoadResponse.Companion.getImdbId
import com.lagradost.cloudstream3.LoadResponse.Companion.getKitsuId
import com.lagradost.cloudstream3.LoadResponse.Companion.getTMDbId
import com.lagradost.cloudstream3.MovieSearchResponse
import com.lagradost.cloudstream3.Score
import com.lagradost.cloudstream3.SearchResponse
import com.lagradost.cloudstream3.SubtitleFile
import com.lagradost.cloudstream3.TorrentSearchResponse
import com.lagradost.cloudstream3.TvSeriesSearchResponse
import com.lagradost.cloudstream3.TvType
import com.lagradost.cloudstream3.isMovieType
import com.lagradost.cloudstream3.utils.DrmExtractorLink
import com.lagradost.cloudstream3.utils.ExtractorLink
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

internal const val DATA_PROPERTY = "cs3_data"

internal val SearchResponse.year: Int?
    get() = when (this) {
        is MovieSearchResponse -> year
        is TvSeriesSearchResponse -> year
        is AnimeSearchResponse -> year
        else -> null
    }

internal val SearchResponse.mediaType: MediaType
    get() = when {
        this is LiveSearchResponse || this is TorrentSearchResponse -> MediaType.MOVIE
        type?.isMovieType() == true || type in SINGLE_TYPES -> MediaType.MOVIE
        type != null -> MediaType.SHOW
        this is MovieSearchResponse -> MediaType.MOVIE
        else -> MediaType.SHOW
    }

internal fun SearchResponse.toPartialMedia(
    plugin: String,
    api: String,
    providerId: String,
    knownType: MediaType? = null,
) = PartialMedia(
    type = knownType ?: mediaType,
    id = MediaRef(plugin, api, url).encode(),
    title = name,
    providerId = providerId,
    posterImage = posterUrl?.takeIf { it.isNotBlank() },
    adult = type == TvType.NSFW,
    releaseDate = year?.toReleaseDate(),
    rating = score.toRating(),
)

internal fun LoadResponse.toMovie(
    ref: MediaRef,
    providerId: String,
    data: List<String>,
) = Movie(
    id = ref.encode(),
    title = name,
    providerId = providerId,
    posterImage = posterUrl,
    adult = type == TvType.NSFW,
    externalIds = externalIds(),
    customProperties = mapOf(DATA_PROPERTY to EpisodeData.encode(data)),
    recommendations = mapRecommendations(ref, providerId),
    casts = mapCasts(),
    genres = mapGenres(),
    homePage = homePage(),
    backdropImage = backgroundPosterUrl,
    logoImage = logoUrl,
    releaseDate = year?.toReleaseDate(),
    rating = score.toRating(),
    runtime = duration,
    overview = plot,
    certification = contentRating,
)

internal fun LoadResponse.toShow(
    ref: MediaRef,
    providerId: String,
    episodes: List<NumberedEpisode>,
): Show {
    val names = (this as? EpisodeResponse)?.seasonNames.orEmpty().associate { it.season to it.name }
    val seasons = episodes.groupBy { it.season }.map { (number, list) ->
        Season.Full(
            id = "${ref.encode()}-$number",
            number = number,
            isReleased = list.any { it.source.isReleased },
            title = names[number]?.takeIf { it.isNotBlank() },
            episodes = list.map { it.toEpisode() },
        )
    }

    return Show(
        id = ref.encode(),
        title = name,
        providerId = providerId,
        posterImage = posterUrl,
        adult = type == TvType.NSFW,
        externalIds = externalIds(),
        recommendations = mapRecommendations(ref, providerId),
        genres = mapGenres(),
        casts = mapCasts(),
        homePage = homePage(),
        backdropImage = backgroundPosterUrl,
        logoImage = logoUrl,
        releaseDate = year?.toReleaseDate(),
        rating = score.toRating(),
        runtime = duration,
        overview = plot,
        certification = contentRating,
        seasons = seasons,
        totalEpisodes = episodes.size,
        totalSeasons = seasons.size,
    )
}

internal fun LoadResponse.externalIds(): Map<MediaIdSource, String> = buildMap {
    fun add(source: MediaIdSource, id: String?) {
        if (!id.isNullOrBlank() && id != "null" && id != "0") put(source, id)
    }

    add(MediaIdSource.IMDB, getImdbId())
    add(MediaIdSource.TMDB, getTMDbId())
    add(MediaIdSource.ANILIST, getAniListId())
    add(MediaIdSource.KITSU, getKitsuId())
}

internal fun ExtractorLink.toStream(api: String): Stream? {
    if (this is DrmExtractorLink || url.isBlank()) return null

    val resolution = "${quality}p".takeIf { quality in 144..4320 && !name.contains(quality.toString()) }

    return Stream(
        name = listOfNotNull("$api: ${name.ifBlank { source }}", resolution).joinToString(" "),
        url = url,
        flags = getAllHeaders().takeIf { it.isNotEmpty() }?.let { setOf(Flag.RequiresAuth(it)) },
    )
}

internal fun SubtitleFile.toSubtitle(): Subtitle? {
    if (url.isBlank()) return null

    return Subtitle(
        language = lang,
        url = url,
        flags = headers?.takeIf { it.isNotEmpty() }?.let { setOf(Flag.RequiresAuth(it)) },
    )
}

internal fun Int.toReleaseDate(): Long? = takeIf { it in 1870..2200 }
    ?.let { LocalDate.of(it, 1, 1).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli() }

internal fun Long.toYear(): Int = Instant.ofEpochMilli(this).atZone(ZoneOffset.UTC).year

private val SINGLE_TYPES = setOf(TvType.NSFW, TvType.Music, TvType.Audio)

private val com.lagradost.cloudstream3.Episode.isReleased: Boolean
    get() = date.let { it == null || it <= System.currentTimeMillis() }

private fun NumberedEpisode.toEpisode() = Episode(
    id = EpisodeData.encode(data),
    number = number,
    season = season,
    isReleased = source.isReleased,
    title = source.name?.takeIf { it.isNotBlank() },
    overview = source.description,
    runtime = source.runTime,
    releaseDate = source.date,
    image = source.posterUrl,
    rating = source.score.toRating(),
)

private fun LoadResponse.mapRecommendations(ref: MediaRef, providerId: String) =
    recommendations.orEmpty().map { it.toPartialMedia(ref.plugin, ref.api, providerId) }

private fun LoadResponse.mapGenres() = tags.orEmpty().filter { it.isNotBlank() }.map { Genre(name = it) }

private fun LoadResponse.mapCasts() = actors.orEmpty().map { it.toCast() }

private fun LoadResponse.homePage() = url.takeIf { it.startsWith("http") }

private fun ActorData.toCast() = Cast(
    name = actor.name,
    character = roleString,
    profileImage = actor.image,
)

private fun Score?.toRating(): Double? = this?.toDouble(10)?.takeIf { it > 0 }
