package com.abrogani.cloudstream.util

import com.lagradost.cloudstream3.AnimeLoadResponse
import com.lagradost.cloudstream3.DubStatus
import com.lagradost.cloudstream3.Episode
import com.lagradost.cloudstream3.LiveStreamLoadResponse
import com.lagradost.cloudstream3.LoadResponse
import com.lagradost.cloudstream3.MovieLoadResponse
import com.lagradost.cloudstream3.TorrentLoadResponse
import com.lagradost.cloudstream3.TvSeriesLoadResponse

internal class NumberedEpisode(
    val season: Int,
    val number: Int,
    val source: Episode,
    val data: List<String>,
)

internal fun LoadResponse.numberedEpisodes(): List<NumberedEpisode>? {
    val lists = when (this) {
        is TvSeriesLoadResponse -> listOf(episodes)
        is AnimeLoadResponse -> listOf(DubStatus.Subbed, DubStatus.None, DubStatus.Dubbed)
            .mapNotNull { episodes[it] }
        else -> return null
    }

    return lists.flatMap(::number)
        .groupBy { it.season to it.number }
        .map { (key, same) ->
            NumberedEpisode(
                season = key.first,
                number = key.second,
                source = same.first().source,
                data = same.flatMap { it.data }.distinct(),
            )
        }
        .sortedWith(compareBy({ it.season }, { it.number }))
}

internal fun LoadResponse.movieData(): List<String>? = when (this) {
    is MovieLoadResponse -> listOf(dataUrl)
    is LiveStreamLoadResponse -> listOf(dataUrl)
    is TorrentLoadResponse -> listOfNotNull(magnet ?: torrent)
    else -> numberedEpisodes()?.singleOrNull()?.data
}

private fun number(episodes: List<Episode>): List<NumberedEpisode> =
    episodes.groupBy { it.season ?: 1 }.flatMap { (season, list) ->
        var last = 0
        list.map { episode ->
            val number = episode.episode ?: (last + 1)
            last = number
            NumberedEpisode(season, number, episode, listOf(episode.data))
        }
    }
