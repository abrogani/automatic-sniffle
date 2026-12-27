package com.abrogani.cloudstream.feature

import com.abrogani.cloudstream.repo.PluginStore
import com.abrogani.cloudstream.util.toReleaseDate
import com.flixclusive.model.media.MediaMetadata
import com.flixclusive.model.media.Movie
import com.flixclusive.model.media.Show
import com.flixclusive.model.media.common.MediaIdSource
import com.flixclusive.model.media.common.MediaType
import com.flixclusive.model.media.common.tv.Episode
import com.flixclusive.model.media.common.tv.Season
import com.flixclusive.provider.capability.CrossMatchProviderApi

internal class CloudStreamCrossMatchApi(
    private val store: PluginStore,
    private val providerId: String,
) : CrossMatchProviderApi {
    override suspend fun getById(
        mediaType: MediaType,
        sourceIds: Map<MediaIdSource, String>,
    ): MediaMetadata? = null

    override suspend fun getByFuzzy(media: MediaMetadata): MediaMetadata? {
        if (store.plugins().none { it.enabled }) return null

        return toRequest(media, providerId)
    }

    companion object {
        private const val PREFIX = "cs3match-"
        private const val UNKNOWN_EPISODE_COUNT = 200

        fun toRequest(media: MediaMetadata, providerId: String): MediaMetadata {
            val id = PREFIX + media.providerId + "-" + media.id
            if (media !is Show) {
                return Movie(
                    id = id,
                    title = media.title,
                    providerId = providerId,
                    posterImage = media.posterImage,
                    adult = media.adult,
                    externalIds = media.externalIds,
                    genres = media.genres,
                    language = media.language,
                    releaseDate = media.releaseDate,
                )
            }

            return Show(
                id = id,
                title = media.title,
                providerId = providerId,
                posterImage = media.posterImage,
                adult = media.adult,
                externalIds = media.externalIds,
                genres = media.genres,
                language = media.language,
                releaseDate = media.releaseDate,
                seasons = media.seasons.map { it.fill() },
                totalEpisodes = media.totalEpisodes,
                totalSeasons = media.totalSeasons,
            )
        }

        fun toFallback(media: MediaMetadata, episode: Episode?, providerId: String): Pair<MediaMetadata, Episode?> {
            val clean = TitleMatcher.clean(media.title)
            val season = clean.season?.takeIf { episode?.season == 1 && it > 1 }
            val year = if (season == null) media.releaseDate ?: clean.year?.toReleaseDate() else null
            val request = when (val filled = toRequest(media, providerId)) {
                is Movie -> filled.copy(title = clean.name, releaseDate = year)
                is Show -> filled.copy(title = clean.name, releaseDate = year)
                else -> filled
            }

            return request to if (season == null) episode else episode?.copy(season = season)
        }

        private fun Season.fill(): Season.Full {
            if (this is Season.Full) return this

            val count = episodeCount.takeIf { it > 0 } ?: UNKNOWN_EPISODE_COUNT
            return Season.Full(
                id = id,
                number = number,
                isReleased = isReleased,
                title = title,
                episodes = (1..count).map { Episode(id = "$id-$it", number = it, season = number, isReleased = true) },
            )
        }
    }
}
