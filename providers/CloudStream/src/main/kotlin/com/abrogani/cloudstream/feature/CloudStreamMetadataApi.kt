package com.abrogani.cloudstream.feature

import com.abrogani.cloudstream.util.MediaRef
import com.abrogani.cloudstream.util.NumberedEpisode
import com.abrogani.cloudstream.util.movieData
import com.abrogani.cloudstream.util.numberedEpisodes
import com.abrogani.cloudstream.util.toMovie
import com.abrogani.cloudstream.util.toShow
import com.flixclusive.model.media.Movie
import com.flixclusive.model.media.PartialMedia
import com.flixclusive.model.media.Show
import com.flixclusive.model.media.common.MediaType
import com.flixclusive.model.media.common.tv.Season
import com.flixclusive.provider.capability.MediaMetadataProviderApi
import com.lagradost.cloudstream3.Episode
import com.lagradost.cloudstream3.LoadResponse
import com.lagradost.cloudstream3.newEpisode

internal class CloudStreamMetadataApi(
    private val caller: PluginCaller,
    private val types: TypeResolver,
    private val providerId: String,
) : MediaMetadataProviderApi {
    override suspend fun getMovie(media: PartialMedia): Movie {
        val ref = ref(media)
        val response = load(ref)
        val data = response.movieData()

        if (data == null) {
            types.learn(caller.api(ref), ref.url, MediaType.SHOW)
            throw IllegalStateException(
                "${ref.api} listed \"${media.title}\" as a movie, but it's a series. Search for it again to open it."
            )
        }

        return response.toMovie(ref, providerId, data)
    }

    override suspend fun getShow(media: PartialMedia): Show {
        val ref = ref(media)
        val target = caller.api(ref)
        val response = load(ref)
        val episodes = response.numberedEpisodes()
            ?: response.movieData().orEmpty().map { data ->
                val episode: Episode = target.api.newEpisode(data) {
                    name = response.name
                    season = 1
                    episode = 1
                }
                NumberedEpisode(1, 1, episode, listOf(data))
            }

        return response.toShow(ref, providerId, episodes)
    }

    override suspend fun getSeason(show: Show, season: Season.Partial): Season.Full? = null

    suspend fun load(ref: MediaRef): LoadResponse {
        val target = caller.api(ref)

        return caller.call(target, target.api.loadTimeoutMs ?: TIMEOUT_MS) { it.load(ref.url) }
            ?: throw IllegalStateException("${ref.api} returned nothing for this title")
    }

    private fun ref(media: PartialMedia): MediaRef = MediaRef.decode(media.id)
        ?: throw IllegalArgumentException("${media.title} doesn't belong to a CloudStream plugin")

    private companion object {
        const val TIMEOUT_MS = 60_000L
    }
}
