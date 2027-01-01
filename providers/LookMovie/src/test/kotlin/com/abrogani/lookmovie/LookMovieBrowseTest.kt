package com.abrogani.lookmovie

import com.abrogani.lookmovie.api.LookMovieCatalogApi
import com.abrogani.lookmovie.api.LookMovieMetadataApi
import com.abrogani.lookmovie.api.LookMovieSearchApi
import com.flixclusive.model.media.PartialMedia
import com.flixclusive.model.media.common.MediaIdSource
import com.flixclusive.model.media.common.MediaType
import com.flixclusive.model.media.common.tv.Season
import com.flixclusive.provider.filter.Filter
import com.flixclusive.provider.filter.FilterList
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
        val sort = api.filters.flatten().filterIsInstance<Filter.Sort<*>>().single()

        api.search("it", 1)
        api.search("it", 1, FilterList())
        sort.options.indices.forEach { index ->
            listOf(false, true).forEach { ascending ->
                sort.state = Filter.Sort.Selection(index, ascending)
                api.search("it", 1, api.filters)
            }
        }

        expectThat(sort.options.map { it.toString() })
            .containsExactly("IMDb Rating", "Year", "Title", "Best Match")
        expectThat(site.requests.map { it.url.queryParameter("sort") }).containsExactly(
            "-rating", "-rating", "-rating", "rating", "-year", "year", "-title", "title", null, null
        )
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

    @Test
    fun `protocol relative images are given a scheme`() = runTest {
        site.answer(
            "/v2/movies/index",
            """{"items":[{
                "slug":"a","title":"A",
                "poster":{"w500":"//lmscript.xyz/images/p/w500/a.webp"},
                "backdrop":{"w1280":"//lmscript.xyz/images/b/w1280/a.webp"}
            },{
                "slug":"b","title":"B",
                "poster":{"w500":"https://lmscript.xyz/images/p/w500/b.webp"}
            }],"_meta":{"currentPage":1,"pageCount":1}}"""
        )
        val api = LookMovieCatalogApi(site.client, PROVIDER_ID)

        val (first, second) = api.getCatalogItems(api.getCatalogs().first(), 1).results

        expectThat(first) {
            get { posterImage }.isEqualTo("https://lmscript.xyz/images/p/w500/a.webp")
            get { backdropImage }.isEqualTo("https://lmscript.xyz/images/b/w1280/a.webp")
        }
        expectThat(second.posterImage).isEqualTo("https://lmscript.xyz/images/p/w500/b.webp")
    }

    @Test
    fun `protocol relative cast photos and episode stills are given a scheme`() = runTest {
        site.answer(
            "/v2/shows/view",
            """{"slug":"a","title":"A",
                "cast":[{"full_name":"C","photo":{"w185":"//lmscript.xyz/images/f/w185/c.webp"}}],
                "episodes":[
                    {"id":1,"season":1,"episode":1,"still_path":"//lmscript.xyz/images/s/e.webp"},
                    {"id":2,"season":1,"episode":2,"still_path":"https://lmscript.xyz/images/s/f.webp"},
                    {"id":3,"season":1,"episode":3,"still_path":"/g.webp"}
                ]}"""
        )

        val show = LookMovieMetadataApi(site.client, PROVIDER_ID).getShow(partial(MediaType.SHOW, "a"))

        expectThat(show.casts.single().profileImage).isEqualTo("https://lmscript.xyz/images/f/w185/c.webp")
        expectThat((show.seasons.single() as Season.Full).episodes.map { it.image }).containsExactly(
            "https://lmscript.xyz/images/s/e.webp",
            "https://lmscript.xyz/images/s/f.webp",
            null,
        )
    }
}
