package com.abrogani.lookmovie.api

import com.abrogani.lookmovie.dto.HomeSectionDto
import com.abrogani.lookmovie.dto.MediaDto
import com.abrogani.lookmovie.dto.PagedDto
import com.abrogani.lookmovie.extensions.path
import com.abrogani.lookmovie.extensions.toPaginatedMedia
import com.abrogani.lookmovie.extensions.toPartialMedia
import com.flixclusive.model.media.PartialMedia
import com.flixclusive.model.media.common.MediaType
import com.flixclusive.model.media.common.PaginatedMedia
import com.flixclusive.model.provider.Catalog
import com.flixclusive.provider.capability.CatalogProviderApi
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private const val CATALOG_IMAGE = "https://i.imgur.com/JhbAqBt.png"
private const val PAGE_SIZE = 30
private const val FEATURED_SECTION = "featured_movies"
private const val FEATURED_TTL_NANOS = 10L * 60 * 1_000_000_000

internal class LookMovieCatalogApi(
    private val client: LookMovieClient,
    private val providerId: String,
) : CatalogProviderApi {
    private val featuredLock = Mutex()
    private var featured: List<PartialMedia> = emptyList()
    private var featuredAt = 0L

    override suspend fun getCatalogs(): List<Catalog> = listOf(
        catalog(name = "Latest Movies", url = "$BASE_URL/movies", canPaginate = true),
        catalog(name = "What's hot", url = BASE_URL, canPaginate = false),
        catalog(name = "Latest Shows", url = "$BASE_URL/shows", canPaginate = true),
    )

    private fun catalog(name: String, url: String, canPaginate: Boolean) = Catalog(
        name = name,
        url = url,
        canPaginate = canPaginate,
        image = CATALOG_IMAGE,
        providerId = providerId
    )

    override suspend fun getCatalogItems(
        catalog: Catalog,
        page: Int
    ): PaginatedMedia<PartialMedia> {
        val url = catalog.url.trimEnd('/')

        return when {
            url == BASE_URL -> PaginatedMedia(page = page, hasNextPage = false, results = getFeatured())
            url.endsWith("/shows") -> getLatest(MediaType.SHOW, page)
            else -> getLatest(MediaType.MOVIE, page)
        }
    }

    private suspend fun getLatest(type: MediaType, page: Int): PaginatedMedia<PartialMedia> =
        client.get<PagedDto<MediaDto>>(
            "${type.path}/index",
            "page" to "$page",
            "per-page" to "$PAGE_SIZE",
            "sort" to "-date_added",
        ).toPaginatedMedia(page, providerId, type)

    /** The home response is about 1 MB, so its featured section is kept for a while. */
    private suspend fun getFeatured(): List<PartialMedia> = featuredLock.withLock {
        if (featured.isEmpty() || System.nanoTime() - featuredAt > FEATURED_TTL_NANOS) {
            featured = client.get<List<HomeSectionDto>>("home")
                .firstOrNull { it.code == FEATURED_SECTION }
                ?.items.orEmpty()
                .mapNotNull { it.toPartialMedia(providerId, MediaType.MOVIE) }
                .distinctBy { it.id }
            featuredAt = System.nanoTime()
        }

        featured
    }
}
