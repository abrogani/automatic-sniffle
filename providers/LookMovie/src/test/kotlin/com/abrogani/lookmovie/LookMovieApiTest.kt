package com.abrogani.lookmovie

import com.abrogani.lookmovie.api.LookMovieCatalogApi
import com.abrogani.lookmovie.api.LookMovieClient
import com.abrogani.lookmovie.api.LookMovieMediaLinkApi
import com.abrogani.lookmovie.api.LookMovieMetadataApi
import com.abrogani.lookmovie.api.LookMoviePlayRegistrar
import com.abrogani.lookmovie.api.LookMovieSearchApi
import com.flixclusive.model.media.common.MediaIdSource
import com.flixclusive.model.media.common.MediaType
import com.flixclusive.model.provider.link.MediaLink
import com.flixclusive.model.provider.link.Stream
import com.flixclusive.provider.filter.Filter
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import org.junit.Test
import strikt.api.expectThat
import strikt.assertions.isEqualTo
import strikt.assertions.isGreaterThan
import strikt.assertions.isNotEmpty

/** Hits the live site, so it's kept to about one request per capability. */
class LookMovieApiTest {
    private val client = LookMovieClient(OkHttpClient())
    private val searchApi = LookMovieSearchApi(client, PROVIDER_ID)
    private val metadataApi = LookMovieMetadataApi(client, PROVIDER_ID)

    @Test
    fun `catalogs return items`() = runTest {
        val api = LookMovieCatalogApi(client, PROVIDER_ID)

        api.getCatalogs().forEach { expectThat(api.getCatalogItems(it, 1).results).isNotEmpty() }
    }

    @Test
    fun `a searched movie can be opened`() = runTest {
        val result = searchApi.search("Parasite", 1).results.first { it.externalIds[MediaIdSource.IMDB] == "tt6751668" }

        expectThat(metadataApi.getMovie(result).title).isEqualTo("Parasite")
    }

    @Test
    fun `a searched show has playable episodes`() = runTest {
        (searchApi.filters.flatten().first() as Filter.Select<*>).state = 1
        val result = searchApi.search("Breaking Bad", 1, searchApi.filters).results.first()
        val show = metadataApi.getShow(result)

        expectThat(result.type).isEqualTo(MediaType.SHOW)
        expectThat(show.totalEpisodes).isGreaterThan(60)

        val links = mutableListOf<MediaLink>()
        LookMovieMediaLinkApi(client, metadataApi, LookMoviePlayRegistrar(client, FakeCaptchaGate(solves = false)))
            .getLinks(show, show.getEpisode(1, 1)) { links += it }

        expectThat(links.filterIsInstance<Stream>()).isNotEmpty()
    }
}
