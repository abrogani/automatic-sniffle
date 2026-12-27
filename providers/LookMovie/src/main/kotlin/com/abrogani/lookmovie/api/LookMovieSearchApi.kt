package com.abrogani.lookmovie.api

import com.abrogani.lookmovie.dto.MediaDto
import com.abrogani.lookmovie.dto.PagedDto
import com.abrogani.lookmovie.extensions.path
import com.abrogani.lookmovie.extensions.toPaginatedMedia
import com.flixclusive.model.media.PartialMedia
import com.flixclusive.model.media.common.MediaType
import com.flixclusive.model.media.common.PaginatedMedia
import com.flixclusive.provider.capability.SearchProviderApi
import com.flixclusive.provider.filter.Filter
import com.flixclusive.provider.filter.FilterGroup
import com.flixclusive.provider.filter.FilterList

private const val TYPE_FILTER_NAME = "Type"
private const val TYPE_MOVIES_INDEX = 0
private const val TYPE_SHOWS_INDEX = 1
private const val PAGE_SIZE = 30

internal class LookMovieSearchApi(
    private val client: LookMovieClient,
    private val providerId: String,
) : SearchProviderApi {
    override val filters: FilterList = FilterList(
        FilterGroup(
            name = TYPE_FILTER_NAME,
            Filter.Select(
                name = TYPE_FILTER_NAME,
                options = listOf("Movies", "Shows"),
                state = TYPE_MOVIES_INDEX
            )
        )
    )

    override suspend fun search(
        query: String,
        page: Int,
        filters: FilterList,
    ): PaginatedMedia<PartialMedia> {
        val selectedType = filters
            .flatten()
            .filterIsInstance<Filter.Select<*>>()
            .firstOrNull { it.name == TYPE_FILTER_NAME }
            ?.state
            ?: TYPE_MOVIES_INDEX

        val type = if (selectedType == TYPE_SHOWS_INDEX) MediaType.SHOW else MediaType.MOVIE

        return find(query, type, page).toPaginatedMedia(page, providerId, type)
    }

    suspend fun find(
        query: String,
        type: MediaType,
        page: Int = 1,
        pageSize: Int = PAGE_SIZE,
    ): PagedDto<MediaDto> = client.get(
        "${type.path}/search",
        "q" to query.trim(),
        "page" to "$page",
        "per-page" to "$pageSize",
    )
}
