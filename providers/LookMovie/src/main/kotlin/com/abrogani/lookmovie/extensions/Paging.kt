package com.abrogani.lookmovie.extensions

import com.abrogani.lookmovie.dto.MediaDto
import com.abrogani.lookmovie.dto.PagedDto
import com.flixclusive.model.media.PartialMedia
import com.flixclusive.model.media.common.MediaType
import com.flixclusive.model.media.common.PaginatedMedia

internal fun PagedDto<MediaDto>.toPaginatedMedia(
    page: Int,
    providerId: String,
    type: MediaType,
): PaginatedMedia<PartialMedia> {
    val pageCount = meta?.pageCount ?: 0

    return PaginatedMedia(
        page = page,
        results = items.orEmpty().mapNotNull { it.toPartialMedia(providerId, type) }.distinctBy { it.id },
        hasNextPage = page < pageCount,
        totalPages = pageCount,
    )
}
