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
private const val SORT_FILTER_NAME = "Sort by"
private const val PAGE_SIZE = 30

/** [key] is null for the API's own order, which has no direction. */
private enum class SortOption(val label: String, val key: String?) {
    Rating("IMDb Rating", "rating"),
    Year("Year", "year"),
    Title("Title", "title"),
    BestMatch("Best Match", null);

    override fun toString() = label
}

private val DEFAULT_SORT = Filter.Sort.Selection(index = SortOption.Rating.ordinal, ascending = false)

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
        ),
        FilterGroup(
            name = SORT_FILTER_NAME,
            Filter.Sort(
                name = SORT_FILTER_NAME,
                options = SortOption.entries,
                state = DEFAULT_SORT
            )
        )
    )

    override suspend fun search(
        query: String,
        page: Int,
        filters: FilterList,
    ): PaginatedMedia<PartialMedia> {
        val allFilters = filters.flatten()
        val selectedType = allFilters
            .filterIsInstance<Filter.Select<*>>()
            .firstOrNull { it.name == TYPE_FILTER_NAME }
            ?.state
        val selectedSort = allFilters
            .filterIsInstance<Filter.Sort<*>>()
            .firstOrNull { it.name == SORT_FILTER_NAME }
            ?.state
            ?: DEFAULT_SORT

        val type = if (selectedType == TYPE_SHOWS_INDEX) MediaType.SHOW else MediaType.MOVIE

        return find(query, type, page, sort = selectedSort.toSortParam()).toPaginatedMedia(page, providerId, type)
    }

    private fun Filter.Sort.Selection.toSortParam(): String? =
        SortOption.entries.getOrNull(index)?.key?.let { if (ascending) it else "-$it" }

    /** Results are ordered by best match unless a [sort] is given. */
    suspend fun find(
        query: String,
        type: MediaType,
        page: Int = 1,
        pageSize: Int = PAGE_SIZE,
        sort: String? = null,
    ): PagedDto<MediaDto> = client.get(
        "${type.path}/search",
        "q" to query.trim(),
        "page" to "$page",
        "per-page" to "$pageSize",
        *listOfNotNull(sort?.let { "sort" to it }).toTypedArray(),
    )
}
