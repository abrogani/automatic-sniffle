package com.abrogani.lookmovie.api

import com.abrogani.lookmovie.dto.EpisodeDto
import com.abrogani.lookmovie.dto.MediaDto
import com.abrogani.lookmovie.extensions.castList
import com.abrogani.lookmovie.extensions.certificationOrQuality
import com.abrogani.lookmovie.extensions.externalIds
import com.abrogani.lookmovie.extensions.genreList
import com.abrogani.lookmovie.extensions.orNullIfBlank
import com.abrogani.lookmovie.extensions.relatedList
import com.abrogani.lookmovie.extensions.releaseMillis
import com.abrogani.lookmovie.extensions.toDateMillis
import com.abrogani.lookmovie.extensions.toMovie
import com.abrogani.lookmovie.extensions.toPartialMedia
import com.abrogani.lookmovie.extensions.withScheme
import com.flixclusive.model.media.Movie
import com.flixclusive.model.media.PartialMedia
import com.flixclusive.model.media.Show
import com.flixclusive.model.media.common.MediaType
import com.flixclusive.model.media.common.tv.Episode
import com.flixclusive.model.media.common.tv.Season
import com.flixclusive.provider.capability.MediaMetadataProviderApi

internal class LookMovieMetadataApi(
    private val client: LookMovieClient,
    private val providerId: String,
) : MediaMetadataProviderApi {
    override suspend fun getMovie(media: PartialMedia): Movie =
        client.get<MediaDto>("movies/view", "slug" to media.id, "expand" to "related,cast")
            .toMovie(id = media.id, fallbackTitle = media.title, providerId = providerId)

    override suspend fun getShow(media: PartialMedia): Show {
        val slug = media.id
        val dto = client.get<MediaDto>("shows/view", "slug" to slug, "expand" to "related,cast,episodes")
        val summary = dto.toPartialMedia(providerId, MediaType.SHOW) ?: media
        val seasons = dto.episodes.orEmpty().toSeasons(slug)

        return Show(
            id = slug,
            title = summary.title,
            providerId = providerId,
            posterImage = summary.posterImage,
            backdropImage = summary.backdropImage,
            homePage = "$BASE_URL/shows/view/$slug",
            externalIds = dto.externalIds(),
            genres = dto.genreList(),
            releaseDate = dto.releaseMillis(),
            rating = dto.imdbRating,
            language = summary.language,
            overview = summary.overview,
            tagLine = dto.tagline.orNullIfBlank(),
            certification = dto.certificationOrQuality(),
            casts = dto.castList(),
            recommendations = dto.relatedList(providerId, MediaType.SHOW),
            seasons = seasons,
            totalSeasons = seasons.size,
            totalEpisodes = seasons.sumOf { it.episodeCount },
        )
    }

    // Seasons are already fetched entirely by [getShow]
    override suspend fun getSeason(show: Show, season: Season.Partial): Season.Full? = null

    private fun List<EpisodeDto>.toSeasons(slug: String): List<Season.Full> {
        val now = System.currentTimeMillis()

        return mapNotNull { it.toEpisode(now) }
            .distinctBy { it.season to it.number }
            .groupBy { it.season }
            .toSortedMap()
            .map { (number, episodes) ->
                Season.Full(
                    id = "$slug-s$number",
                    number = number,
                    isReleased = episodes.any { it.isReleased },
                    title = "Season $number",
                    releaseDate = episodes.mapNotNull { it.releaseDate }.minOrNull(),
                    episodes = episodes.sortedBy { it.number },
                )
            }
    }

    private fun EpisodeDto.toEpisode(now: Long): Episode? {
        val releaseDate = airDate.toDateMillis()

        return Episode(
            id = (id ?: return null).toString(),
            number = episode ?: return null,
            season = season ?: return null,
            isReleased = releaseDate == null || releaseDate <= now,
            title = title.orNullIfBlank(),
            overview = description.orNullIfBlank(),
            releaseDate = releaseDate,
            image = stillPath.orNullIfBlank()?.withScheme()?.takeIf { it.startsWith("http") },
        )
    }
}
