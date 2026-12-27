package com.abrogani.lookmovie

import com.abrogani.lookmovie.api.LookMovieCatalogApi
import com.abrogani.lookmovie.api.LookMovieMetadataApi
import com.abrogani.lookmovie.api.LookMovieSearchApi
import com.flixclusive.model.media.PartialMedia
import com.flixclusive.model.media.common.MediaIdSource
import com.flixclusive.model.media.common.MediaType
import com.flixclusive.model.media.common.tv.Season
import com.flixclusive.provider.filter.Filter
import kotlinx.coroutines.test.runTest
import org.junit.Test
import strikt.api.expectThat
import strikt.assertions.containsExactly
import strikt.assertions.hasSize
import strikt.assertions.isEqualTo
import strikt.assertions.isFalse
import strikt.assertions.isNotNull
import strikt.assertions.isNull
import strikt.assertions.isTrue

class LookMovieBrowseTest {
    private val site = FakeLookMovie()

    private fun partial(type: MediaType, id: String) =
        PartialMedia(type = type, id = id, title = "Fallback", providerId = PROVIDER_ID, posterImage = null)

    @Test
    fun `latest movies are mapped and paged`() = runTest {
        site.answer("/v2/movies/index", fixture("movies_index.json"))
        val api = LookMovieCatalogApi(site.client, PROVIDER_ID)

        val page = api.getCatalogItems(api.getCatalogs().first(), 2)

        expectThat(page.results).hasSize(3)
        expectThat(page.hasNextPage).isTrue()
        expectThat(page.results.first()) {
            get { type }.isEqualTo(MediaType.MOVIE)
            get { posterImage }.isNull() // the API sends [] when there is no poster
            get { releaseDate }.isNotNull() // falls back to the year
        }
        expectThat(site.requests.single().url.queryParameter("page")).isEqualTo("2")
    }

    @Test
    fun `the last page has no next page`() = runTest {
        site.answer("/v2/shows/index", """{"items":[],"_meta":{"currentPage":4,"pageCount":4}}""")
        val api = LookMovieCatalogApi(site.client, PROVIDER_ID)

        val page = api.getCatalogItems(api.getCatalogs().first { it.name == "Latest Shows" }, 4)

        expectThat(page.hasNextPage).isFalse()
    }

    @Test
    fun `featured items are requested once`() = runTest {
        site.answer("/v2/home", fixture("home.json"))
        val api = LookMovieCatalogApi(site.client, PROVIDER_ID)
        val hot = api.getCatalogs()[1]

        repeat(2) { expectThat(api.getCatalogItems(hot, 1).results).hasSize(2) }

        expectThat(site.requests).hasSize(1)
    }

    @Test
    fun `collections mix movies and shows`() = runTest {
        site.answer(
            "/v2/collection/view",
            """{"title":"Western","items":[
                {"slug":"a","title":"A","resource_type":"movie"},
                {"slug":"b","title":"B","resource_type":"show"}
            ],"_meta":{"currentPage":2,"pageCount":3}}"""
        )
        val api = LookMovieCatalogApi(site.client, PROVIDER_ID)

        val page = api.getCatalogItems(api.getCatalogs().first { it.name == "Western" }, 2)

        expectThat(page.results.map { it.type }).containsExactly(MediaType.MOVIE, MediaType.SHOW)
        expectThat(page.hasNextPage).isTrue()
        expectThat(site.requests.single().url) {
            get { queryParameter("id") }.isEqualTo("33")
            get { queryParameter("page") }.isEqualTo("2")
        }
    }

    @Test
    fun `catalog urls are unique`() = runTest {
        val urls = LookMovieCatalogApi(site.client, PROVIDER_ID).getCatalogs().map { it.url }

        expectThat(urls.distinct()).hasSize(urls.size)
    }

    @Test
    fun `searches are sorted by top imdb unless changed`() = runTest {
        site.answer("/v2/movies/search", """{"items":[],"_meta":{"pageCount":0}}""")
        val api = LookMovieSearchApi(site.client, PROVIDER_ID)
        val sort = api.filters.flatten().filterIsInstance<Filter.Select<*>>().first { it.name == "Sort by" }

        api.search("it", 1)
        api.search("it", 1, api.filters)
        sort.options.indices.forEach {
            sort.state = it
            api.search("it", 1, api.filters)
        }

        expectThat(sort.options.first()).isEqualTo("Top IMDb")
        expectThat(site.requests.map { it.url.queryParameter("sort") })
            .containsExactly("-rating", "-rating", "-rating", null, "-year", "year", "title", "-title", "rating")
    }

    @Test
    fun `the type filter searches shows`() = runTest {
        site.answer("/v2/shows/search", fixture("shows_search_office.json"))
        val api = LookMovieSearchApi(site.client, PROVIDER_ID)
        (api.filters.flatten().first() as Filter.Select<*>).state = 1

        val result = api.search("the office", 1, api.filters).results.first()

        expectThat(result) {
            get { type }.isEqualTo(MediaType.SHOW)
            get { id }.isEqualTo("0386676-the-office-2005")
            get { externalIds[MediaIdSource.IMDB] }.isEqualTo("tt0386676")
            get { homePage }.isEqualTo("https://www.lookmovie2.to/shows/view/0386676-the-office-2005")
        }
    }

    @Test
    fun `movie details are mapped`() = runTest {
        site.answer("/v2/movies/view", fixture("movie_view.json"))

        val movie = LookMovieMetadataApi(site.client, PROVIDER_ID)
            .getMovie(partial(MediaType.MOVIE, "1375666-inception-2010"))

        expectThat(movie) {
            get { title }.isEqualTo("Inception")
            get { runtime }.isEqualTo(148)
            get { certification }.isEqualTo("FullHD")
            get { rating }.isEqualTo(8.8)
            get { externalIds[MediaIdSource.IMDB] }.isEqualTo("tt1375666")
            get { casts.first().name }.isEqualTo("Leonardo DiCaprio")
            get { casts.first().character }.isEqualTo("Dom Cobb")
            get { recommendations }.hasSize(2)
            get { genres.map { it.name } }.containsExactly("Action", "Science Fiction", "Adventure")
        }
    }

    @Test
    fun `flat episodes are grouped into ordered seasons`() = runTest {
        site.answer("/v2/shows/view", fixture("show_view.json"))

        val show = LookMovieMetadataApi(site.client, PROVIDER_ID)
            .getShow(partial(MediaType.SHOW, "0903747-breaking-bad-2008"))

        expectThat(show.seasons.map { it.number }).containsExactly(1, 2)
        expectThat((show.seasons.first() as Season.Full).episodes.map { it.number }).containsExactly(1, 2, 3)
        expectThat(show.totalEpisodes).isEqualTo(6)
        expectThat(show.certification).isEqualTo("FullHD")
        expectThat(show.getEpisode(2, 1)?.id?.toLongOrNull()).isNotNull()
        expectThat(site.requests).hasSize(1)
    }
}
