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

/** The site's own sort options for a search. Best Match is what the API does without a sort. */
private enum class SortOption(val label: String, val value: String?) {
    TopImdb("Top IMDb", "-rating"),
    BestMatch("Best Match", null),
    NewestFirst("Newest First", "-year"),
    OldestFirst("Oldest First", "year"),
    TitleAscending("A-Z", "title"),
    TitleDescending("Z-A", "-title"),
    BottomImdb("Bottom IMDb", "rating"),
}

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
            Filter.Select(
                name = SORT_FILTER_NAME,
                options = SortOption.entries.map { it.label },
                state = SortOption.TopImdb.ordinal
            )
        )
    )

    override suspend fun search(
        query: String,
        page: Int,
        filters: FilterList,
    ): PaginatedMedia<PartialMedia> {
        val type = if (filters.selected(TYPE_FILTER_NAME) == TYPE_SHOWS_INDEX) MediaType.SHOW else MediaType.MOVIE
        val sort = filters.selected(SORT_FILTER_NAME)?.let(SortOption.entries::getOrNull) ?: SortOption.TopImdb

        return find(query, type, page, sort = sort.value).toPaginatedMedia(page, providerId, type)
    }

    private fun FilterList.selected(name: String): Int? = flatten()
        .filterIsInstance<Filter.Select<*>>()
        .firstOrNull { it.name == name }
        ?.state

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
