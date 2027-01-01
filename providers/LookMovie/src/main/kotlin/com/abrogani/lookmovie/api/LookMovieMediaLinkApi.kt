package com.abrogani.lookmovie.api

import com.abrogani.lookmovie.dto.LinksDto
import com.abrogani.lookmovie.extensions.orNullIfBlank
import com.abrogani.lookmovie.extensions.streamExpiryMillis
import com.abrogani.lookmovie.extensions.withScheme
import com.flixclusive.model.media.MediaMetadata
import com.flixclusive.model.media.PartialMedia
import com.flixclusive.model.media.common.tv.Episode
import com.flixclusive.model.provider.link.Flag
import com.flixclusive.model.provider.link.MediaLink
import com.flixclusive.model.provider.link.Stream
import com.flixclusive.model.provider.link.Subtitle
import com.flixclusive.provider.capability.MediaLinkProviderApi
import com.flixclusive.provider.capability.MediaLinkType

private const val LINKS_EXPAND = "streams,subtitles"

internal class LookMovieMediaLinkApi(
    private val client: LookMovieClient,
    private val metadataApi: LookMovieMetadataApi,
    private val registrar: LookMoviePlayRegistrar,
) : MediaLinkProviderApi {
    override val supportedLinkTypes = setOf(MediaLinkType.STREAMS, MediaLinkType.SUBTITLES)

    override suspend fun getLinks(
        media: MediaMetadata,
        episode: Episode?,
        onLinkFound: (MediaLink) -> Unit
    ) {
        val links = if (media.isShow) {
            getEpisodeLinks(media, requireNotNull(episode) { "Episode is required for TV shows" })
        } else {
            getMovieLinks(media.id)
        }

        emit(links, onLinkFound)
    }

    suspend fun destroy() = registrar.destroy()

    private suspend fun getMovieLinks(slug: String): LinksDto {
        registrar.register(key = slug, type = "movie", playPageUrl = "$BASE_URL/movies/play/$slug")
        return client.get("movies/view", "slug" to slug, "expand" to LINKS_EXPAND)
    }

    private suspend fun getEpisodeLinks(show: MediaMetadata, episode: Episode): LinksDto {
        val id = episode.id.takeIf { it.toLongOrNull() != null } ?: findEpisodeId(show, episode)

        registrar.register(
            key = id,
            type = "episode",
            playPageUrl = "$BASE_URL/shows/play/${show.id}?s=${episode.season}&e=${episode.number}",
        )
        return client.get("episodes/view", "id" to id, "expand" to LINKS_EXPAND)
    }

    private suspend fun findEpisodeId(show: MediaMetadata, episode: Episode): String {
        val partial = PartialMedia(
            type = show.type,
            id = show.id,
            title = show.title,
            providerId = show.providerId,
            posterImage = show.posterImage,
        )

        return metadataApi.getShow(partial).getEpisode(episode.season, episode.number)?.id
            ?: throw IllegalStateException("S${episode.season}E${episode.number} is not on LookMovie")
    }

    private fun emit(links: LinksDto, onLinkFound: (MediaLink) -> Unit) {
        links.subtitles.orEmpty().forEach { subtitle ->
            val url = subtitle.url.orNullIfBlank()?.withScheme() ?: return@forEach
            val language = subtitle.language.orNullIfBlank() ?: subtitle.isoCode.orNullIfBlank() ?: return@forEach

            onLinkFound(Subtitle(language = language, url = url))
        }

        val streams = links.streams.orEmpty()
            .mapNotNull { (quality, url) -> url.orNullIfBlank()?.let { quality to it.withScheme() } }
            .sortedByDescending { (quality, _) -> quality.filter(Char::isDigit).toIntOrNull() ?: 0 }

        check(streams.isNotEmpty()) { "LookMovie has no streams for this title yet" }

        streams.forEach { (quality, url) ->
            onLinkFound(
                Stream(
                    name = quality,
                    url = url,
                    flags = url.streamExpiryMillis()?.let { setOf(Flag.Expires(expiresOn = it)) },
                )
            )
        }
    }
}
