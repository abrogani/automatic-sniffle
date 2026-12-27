package com.abrogani.cloudstream

import com.abrogani.cloudstream.feature.CloudStreamCrossMatchApi
import com.abrogani.cloudstream.feature.CloudStreamSearchApi
import com.abrogani.cloudstream.feature.MediaFinder
import com.abrogani.cloudstream.feature.TitleMatcher
import com.abrogani.cloudstream.util.EpisodeData
import com.abrogani.cloudstream.util.MediaRef
import com.abrogani.cloudstream.util.movieData
import com.abrogani.cloudstream.util.numberedEpisodes
import com.abrogani.cloudstream.util.toReleaseDate
import com.abrogani.cloudstream.util.toShow
import com.abrogani.cloudstream.util.toYear
import com.flixclusive.model.media.Movie
import com.flixclusive.model.media.Show
import com.flixclusive.model.media.common.Genre
import com.flixclusive.model.media.common.MediaIdSource
import com.flixclusive.model.media.common.tv.Episode
import com.flixclusive.model.media.common.tv.Season
import com.lagradost.cloudstream3.DubStatus
import com.lagradost.cloudstream3.LoadResponse
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.TvType
import com.lagradost.cloudstream3.addEpisodes
import com.lagradost.cloudstream3.newAnimeLoadResponse
import com.lagradost.cloudstream3.newEpisode
import com.lagradost.cloudstream3.newMovieLoadResponse
import com.lagradost.cloudstream3.newTvSeriesLoadResponse
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MappingTest {
    private val api = object : MainAPI() {
        override var name = "Test"
        override var mainUrl = "https://example.com"
    }
    private val ref = MediaRef("plugin", "Test", "https://example.com/a?b=1&c={\"x\":\"é\"}")

    private fun episode(data: String, season: Int?, number: Int?) = api.newEpisode(data) {
        this.data = data
        this.season = season
        this.episode = number
    }

    @Test
    fun `media ids round trip and are url safe`() {
        val id = ref.encode()
        assertEquals(ref, MediaRef.decode(id))
        assertTrue(id, Regex("[A-Za-z0-9_-]+").matches(id))
        listOf("tt1375666", "27205", "cs3-", "cs3-@@@", "cs3match-x-1").forEach { assertNull(it, MediaRef.decode(it)) }
    }

    @Test
    fun `episode data round trips`() {
        val data = listOf("https://a/sub", "{\"id\":[1,2]}")
        assertEquals(data, EpisodeData.decode(EpisodeData.encode(data)))
        assertEquals(listOf("not encoded"), EpisodeData.decode("not encoded"))
    }

    @Test
    fun `fills missing seasons and episode numbers`() = runTest {
        val response = api.newTvSeriesLoadResponse(
            "Show", "u", TvType.TvSeries, listOf(episode("a", null, null), episode("b", null, null), episode("c", 2, 1)),
        )
        val numbers = response.numberedEpisodes()!!.map { it.season to it.number }
        assertEquals(listOf(1 to 1, 1 to 2, 2 to 1), numbers)
    }

    @Test
    fun `keeps sub and dub of an episode together`() = runTest {
        val response = api.newAnimeLoadResponse("Anime", "u", TvType.Anime) {
            addEpisodes(DubStatus.Dubbed, listOf(episode("dub1", null, 1)))
            addEpisodes(DubStatus.Subbed, listOf(episode("sub1", null, 1), episode("sub2", null, 2)))
        }
        val show = response.toShow(ref, "provider", response.numberedEpisodes()!!)

        assertEquals(2, show.totalEpisodes)
        assertEquals(listOf("sub1", "dub1"), EpisodeData.decode(show.getEpisode(1, 1)!!.id))
    }

    @Test
    fun `a series with one episode can play as a movie`() = runTest {
        val single = api.newTvSeriesLoadResponse("Film", "u", TvType.Movie, listOf(episode("only", 1, 1)))
        val many = api.newTvSeriesLoadResponse("Show", "u", TvType.TvSeries, listOf(episode("a", 1, 1), episode("b", 1, 2)))
        assertEquals(listOf("only"), single.movieData())
        assertNull(many.movieData())
    }

    @Test
    fun `years round trip`() {
        assertEquals(2021, 2021.toReleaseDate()!!.toYear())
        assertNull(0.toReleaseDate())
    }

    @Test
    fun `cross match keeps every episode reachable`() {
        val request = CloudStreamCrossMatchApi.toRequest(
            show(Season.Partial("s1", 1, true, 3), Season.Partial("s2", 2, true, 0)), "cs3",
        ) as Show

        assertEquals("cs3", request.providerId)
        assertNull(MediaRef.decode(request.id))
        assertNotNull(request.getEpisode(1, 3))
        assertNull(request.getEpisode(1, 4))
        assertNotNull(request.getEpisode(2, 24))
    }

    @Test
    fun `fallback searches for the plain title and the right season`() {
        val season = Season.Full("s1", 1, true, episodes = listOf(Episode("e3", 3, 1, true)))
        val source = Show(id = "x", title = "True Beauty Season 2 [Hindi]", providerId = "p", posterImage = null,
            releaseDate = 2021.toReleaseDate(), seasons = listOf(season), totalEpisodes = 1, totalSeasons = 1)
        val (media, episode) = CloudStreamCrossMatchApi.toFallback(source, season.episodes.first(), "p")
        assertEquals("True Beauty", media.title)
        assertNull(media.releaseDate)
        assertEquals(2 to 3, episode!!.season to episode.number)

        val movie = Movie(id = "m", title = "Jawan (2023) [Hindi]", providerId = "p", posterImage = null)
        val (wanted, none) = CloudStreamCrossMatchApi.toFallback(movie, null, "p")
        assertEquals("Jawan", wanted.title)
        assertEquals(2023, wanted.releaseDate?.toYear())
        assertNull(none)
    }

    @Test
    fun `finds episodes by season, season page and absolute number`() = runTest {
        val media = show(full(1, 12), full(2, 12))
        val wanted = Episode("e", 3, 2, true)
        val flat = (1..24).map { episode("e$it", null, it) }
        val anime = api.newAnimeLoadResponse("Anime", "u", TvType.Anime) { addEpisodes(DubStatus.Subbed, flat) }
        val series = api.newTvSeriesLoadResponse("Show", "u", TvType.TvSeries, flat)
        val seasons = api.newTvSeriesLoadResponse("Show", "u", TvType.TvSeries, flat + episode("s2e3", 2, 3))

        assertEquals(listOf("e15"), MediaFinder.data(anime, media, wanted, null))
        assertEquals(listOf("e3"), MediaFinder.data(series, media, wanted, 2))
        assertEquals(listOf("s2e3"), MediaFinder.data(seasons, media, wanted, null))
        assertNull(MediaFinder.data(series, media, wanted, null))
    }

    @Test
    fun `a matching id proves a title and a wrong one needs title and year to agree`() = runTest {
        LoadResponse.simklIdPrefix = "simkl"
        val media = show(full(1, 1))
        val exact = TitleMatcher.Match(70, null, needsProof = false)
        val loose = TitleMatcher.Match(30, null, needsProof = true)

        suspend fun response(year: Int?, imdb: String? = null) =
            api.newMovieLoadResponse("Show", "u", TvType.Movie, "d") {
                this.year = year
                imdb?.let { with(LoadResponse.Companion) { addImdbId(it) } }
            }

        assertTrue(MediaFinder.accepts(response(null), media, exact))
        assertFalse(MediaFinder.accepts(response(1990), media, exact))
        assertFalse(MediaFinder.accepts(response(null), media, loose))
        assertTrue(MediaFinder.accepts(response(2020), media, loose))
        assertTrue(MediaFinder.accepts(response(1990, "tt1"), media, loose))
        assertTrue(MediaFinder.accepts(response(2020, "tt2"), media, exact))
        assertFalse(MediaFinder.accepts(response(null, "tt2"), media, exact))
        assertFalse(MediaFinder.accepts(response(2020, "tt2"), media, loose))
    }

    @Test
    fun `asks drama plugins for movies and anime plugins only for animated ones`() {
        fun plugin(type: TvType) = object : MainAPI() {
            override val supportedTypes = setOf(type)
        }
        fun movie(genre: String) = Movie(
            id = "1", title = "Film", providerId = "tmdb", posterImage = null, genres = listOf(Genre(genre)),
        )

        assertTrue(MediaFinder.supports(plugin(TvType.AsianDrama), movie("Drama"), null))
        assertFalse(MediaFinder.supports(plugin(TvType.Anime), movie("Drama"), null))
        assertTrue(MediaFinder.supports(plugin(TvType.Anime), movie("Animation"), null))
        assertFalse(MediaFinder.supports(plugin(TvType.Live), movie("Drama"), null))
    }

    @Test
    fun `search results alternate between plugins`() {
        assertEquals(listOf(1, 4, 2, 5, 3), CloudStreamSearchApi.interleave(listOf(listOf(1, 2, 3), listOf(4, 5), emptyList())))
    }

    private fun full(number: Int, count: Int) = Season.Full(
        id = "s$number", number = number, isReleased = true,
        episodes = (1..count).map { Episode("$number-$it", it, number, true) },
    )

    private fun show(vararg seasons: Season) = Show(
        id = "1", title = "Show", providerId = "tmdb", posterImage = null,
        externalIds = mapOf(MediaIdSource.IMDB to "tt1"),
        releaseDate = 2020.toReleaseDate(),
        seasons = seasons.toList(), totalEpisodes = 24, totalSeasons = seasons.size,
    )
}
