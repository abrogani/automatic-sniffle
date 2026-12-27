package com.abrogani.lookmovie

import com.abrogani.lookmovie.api.LookMovieCrossMatchApi
import com.abrogani.lookmovie.api.LookMovieMetadataApi
import com.abrogani.lookmovie.api.LookMovieSearchApi
import com.abrogani.lookmovie.extensions.toReleaseDate
import com.flixclusive.model.media.Movie
import com.flixclusive.model.media.PartialMedia
import com.flixclusive.model.media.Show
import com.flixclusive.model.media.common.MediaIdSource
import com.flixclusive.model.media.common.MediaType
import kotlinx.coroutines.test.runTest
import org.junit.Test
import strikt.api.expectThat
import strikt.assertions.containsExactly
import strikt.assertions.hasSize
import strikt.assertions.isA
import strikt.assertions.isEmpty
import strikt.assertions.isEqualTo
import strikt.assertions.isNull

private const val MOVIES = "/v2/movies/search"
private const val SHOWS = "/v2/shows/search"

class LookMovieCrossMatchTest {
    private val site = FakeLookMovie()
    private val api = LookMovieCrossMatchApi(
        searchApi = LookMovieSearchApi(site.client, PROVIDER_ID),
        metadataApi = LookMovieMetadataApi(site.client, PROVIDER_ID),
        providerId = PROVIDER_ID,
    )

    private fun source(title: String, year: Int?, imdbId: String? = null, type: MediaType = MediaType.MOVIE) =
        PartialMedia(
            type = type,
            id = "123",
            title = title,
            providerId = "other",
            posterImage = null,
            releaseDate = year?.toReleaseDate(),
            externalIds = imdbId?.let { mapOf(MediaIdSource.IMDB to it) }.orEmpty(),
        )

    private fun results(vararg items: Triple<String, Int, String?>) = items.joinToString(
        prefix = """{"items":[""",
        postfix = """],"_meta":{"pageCount":9}}""",
    ) { (title, year, imdb) ->
        """{"slug":"$imdb-$year","title":"$title","year":$year,"imdb_id":${imdb?.let { "\"$it\"" }}}"""
    }

    @Test
    fun `an exact imdb id wins over a better title and year`() = runTest {
        site.answer(MOVIES, results(Triple("It", 2017, "tt1"), Triple("It: Chapter One", 2018, "tt2")))

        expectThat(api.getByFuzzy(source("It", 2017, "tt2"))?.id).isEqualTo("tt2-2018")
    }

    @Test
    fun `a movie costs one request, even when repeated`() = runTest {
        site.answer(MOVIES, results(Triple("It", 2017, "tt1")))

        repeat(3) { expectThat(api.getByFuzzy(source("It", 2017, "tt1"))).isA<Movie>() }

        expectThat(site.requests).hasSize(1)
        expectThat(site.requests.single().url.queryParameter("sort")).isNull() // best match
    }

    @Test
    fun `a show costs two requests and picks the right remake`() = runTest {
        site.answer(SHOWS, fixture("shows_search_office.json"))
            .answer("/v2/shows/view", fixture("show_view.json"))

        repeat(2) {
            expectThat(api.getByFuzzy(source("The Office", 2005, "tt0290978", MediaType.SHOW)))
                .isA<Show>().get { id }.isEqualTo("0290978-the-office-2001")
        }

        expectThat(site.paths()).containsExactly(SHOWS, "/v2/shows/view")
    }

    @Test
    fun `a candidate with a different imdb id is rejected`() = runTest {
        site.answer(MOVIES, results(Triple("It", 2017, "tt1")))

        expectThat(api.getByFuzzy(source("It", 2017, "tt9"))).isNull()
    }

    @Test
    fun `without an id the title and year must both match`() = runTest {
        site.answer(MOVIES, results(Triple("Amélie", 2001, "tt1"), Triple("Amelie", 2025, "tt2")))

        expectThat(api.getByFuzzy(source("AMELIE!", 2001))?.id).isEqualTo("tt1-2001")
        expectThat(api.getByFuzzy(source("Amelie", 1999))).isNull()
        expectThat(api.getByFuzzy(source("Amelie", null))).isNull()
    }

    @Test
    fun `a candidate without an id can match by title and year`() = runTest {
        site.answer(MOVIES, results(Triple("It", 2017, null)))

        expectThat(api.getByFuzzy(source("It", 2017, "tt1"))?.title).isEqualTo("It")
    }

    @Test
    fun `an ambiguous title is not guessed`() = runTest {
        site.answer(MOVIES, results(Triple("Home", 2015, "tt1"), Triple("Home", 2015, "tt2")))

        expectThat(api.getByFuzzy(source("Home", 2015))).isNull()
    }

    @Test
    fun `misses are remembered`() = runTest {
        site.answer(MOVIES, results())

        repeat(3) { expectThat(api.getByFuzzy(source("Nope", 2022, "tt1"))).isNull() }

        expectThat(site.requests).hasSize(1)
    }

    @Test
    fun `failed requests are not remembered`() = runTest {
        site.answer(MOVIES, "oops", 502).answer(MOVIES, results(Triple("It", 2017, "tt1")))

        expectThat(runCatching { api.getByFuzzy(source("It", 2017, "tt1")) }.isFailure).isEqualTo(true)
        expectThat(api.getByFuzzy(source("It", 2017, "tt1"))?.title).isEqualTo("It")
    }

    @Test
    fun `ids alone never cause a request`() = runTest {
        expectThat(api.getById(MediaType.MOVIE, mapOf(MediaIdSource.IMDB to "tt1"))).isNull()
        expectThat(site.requests).isEmpty()
    }
}
