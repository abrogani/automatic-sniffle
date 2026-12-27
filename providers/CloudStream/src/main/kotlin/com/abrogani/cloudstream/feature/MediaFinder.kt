package com.abrogani.cloudstream.feature

import com.abrogani.cloudstream.util.externalIds
import com.abrogani.cloudstream.util.mediaType
import com.abrogani.cloudstream.util.movieData
import com.abrogani.cloudstream.util.numberedEpisodes
import com.abrogani.cloudstream.util.toYear
import com.abrogani.cloudstream.util.year
import com.flixclusive.core.util.log.infoLog
import com.flixclusive.model.media.MediaMetadata
import com.flixclusive.model.media.Show
import com.flixclusive.model.media.common.MediaIdSource
import com.flixclusive.model.media.common.MediaType
import com.flixclusive.model.media.common.tv.Episode
import com.lagradost.cloudstream3.AnimeLoadResponse
import com.lagradost.cloudstream3.LoadResponse
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.TvType
import java.util.Collections

internal class MediaFinder {
    private class Candidate(val url: String, val match: TitleMatcher.Match, val score: Int)

    private class Found(val url: String, val season: Int?)

    private val cache: MutableMap<String, Found> = Collections.synchronizedMap(
        object : LinkedHashMap<String, Found>(64, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Found>) = size > CACHE_SIZE
        }
    )

    suspend fun find(target: PluginApi, media: MediaMetadata, episode: Episode?): List<String> {
        val api = target.api
        val key = "${target.plugin.key}|${target.plugin.version}|${api.name}|${media.id}|${episode?.season}"

        cache[key]?.let { found ->
            val response = api.load(found.url)
            if (response != null) return data(response, media, episode, found.season).orEmpty()
        }

        for (candidate in candidates(api, media, episode)) {
            val response = api.load(candidate.url) ?: continue
            if (!accepts(response, media, candidate.match)) {
                infoLog("[CloudStream] ${api.name} rejected ${response.name} (${response.year}, ids ${response.externalIds()})")
                continue
            }

            val data = data(response, media, episode, candidate.match.season)
            if (data == null) {
                infoLog("[CloudStream] ${api.name} has ${response.name}, but not the wanted episode or type")
                continue
            }
            infoLog("[CloudStream] ${api.name} matched ${media.title} to ${response.name} (${response.year})")
            cache[key] = Found(candidate.url, candidate.match.season)
            return data
        }

        return emptyList()
    }

    private suspend fun candidates(api: MainAPI, media: MediaMetadata, episode: Episode?): List<Candidate> {
        val wanted = WantedTitle(media.title, media.releaseDate?.toYear(), episode?.season)
        val wantedType = if (episode == null) MediaType.MOVIE else MediaType.SHOW

        val results = api.search(media.title, 1)?.items.orEmpty()
        infoLog("[CloudStream] ${api.name} returned ${results.size} results: ${results.take(3).map { "${it.name} (${it.year})" }}")

        return results
            .mapNotNull { item ->
                val match = TitleMatcher.match(wanted, item.name, item.year) ?: return@mapNotNull null
                Candidate(item.url, match, match.score - if (item.mediaType == wantedType) 0 else 10)
            }
            .distinctBy { it.url }
            .sortedByDescending { it.score }
            .take(MAX_CANDIDATES)
    }

    companion object {
        private const val MAX_CANDIDATES = 3
        private const val CACHE_SIZE = 200
        private val ID_SOURCES = listOf(MediaIdSource.IMDB, MediaIdSource.TMDB)
        private val MOVIE_TYPES = setOf(
            TvType.Movie, TvType.AnimeMovie, TvType.Documentary, TvType.Torrent, TvType.Video, TvType.Others,
            TvType.AsianDrama,
        )
        private val ANIME_TYPES = setOf(TvType.Anime, TvType.OVA)
        private val SHOW_TYPES = setOf(
            TvType.TvSeries, TvType.Anime, TvType.OVA, TvType.Cartoon, TvType.AsianDrama, TvType.Documentary,
            TvType.Others,
        )

        fun supports(api: MainAPI, media: MediaMetadata, episode: Episode?): Boolean {
            val wanted = when {
                episode != null -> SHOW_TYPES
                media.genres.any { it.name.contains("anim", ignoreCase = true) } -> MOVIE_TYPES + ANIME_TYPES
                else -> MOVIE_TYPES
            }
            return runCatching { api.supportedTypes.any { it in wanted } }.getOrDefault(false)
        }

        fun supportsShows(api: MainAPI): Boolean =
            runCatching { api.supportedTypes.any { it in SHOW_TYPES - TvType.Documentary - TvType.Others } }.getOrDefault(false)

        fun accepts(response: LoadResponse, media: MediaMetadata, match: TitleMatcher.Match): Boolean {
            val ids = response.externalIds()
            val comparable = ID_SOURCES.filter { it in ids && it in media.externalIds }
            if (comparable.any { ids[it] == media.externalIds[it] }) return true

            val sameYear = TitleMatcher.agrees(media.releaseDate?.toYear(), response.year)
            if (comparable.isNotEmpty()) return !match.needsProof && sameYear == true
            if (match.season != null) return true

            return if (match.needsProof) sameYear == true else sameYear != false
        }

        fun data(
            response: LoadResponse,
            media: MediaMetadata,
            episode: Episode?,
            pageSeason: Int?,
        ): List<String>? {
            if (episode == null) return response.movieData()

            val episodes = response.numberedEpisodes() ?: return null
            fun at(season: Int, number: Int) =
                episodes.firstOrNull { it.season == season && it.number == number }?.data

            at(episode.season, episode.number)?.let { return it }

            val hasOneSeason = episodes.map { it.season }.distinct().size == 1
            if (!hasOneSeason) return null
            if (pageSeason == episode.season) return at(episodes.first().season, episode.number)

            val isAnime = response is AnimeLoadResponse || response.type == TvType.Anime
            if (!isAnime || episode.season < 2 || pageSeason != null || media !is Show) return null

            val earlier = media.seasons.filter { it.number in 1 until episode.season }
            if (earlier.size != episode.season - 1) return null
            return at(1, earlier.sumOf { it.episodeCount } + episode.number)
        }
    }
}
