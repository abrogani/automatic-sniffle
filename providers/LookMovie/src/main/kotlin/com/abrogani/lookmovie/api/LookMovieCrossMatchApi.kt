package com.abrogani.lookmovie.api

import com.abrogani.lookmovie.dto.MediaDto
import com.abrogani.lookmovie.extensions.normalizedTitle
import com.abrogani.lookmovie.extensions.orNullIfBlank
import com.abrogani.lookmovie.extensions.releaseMillis
import com.abrogani.lookmovie.extensions.toMovie
import com.abrogani.lookmovie.extensions.toPartialMedia
import com.abrogani.lookmovie.extensions.toYear
import com.flixclusive.model.media.MediaMetadata
import com.flixclusive.model.media.common.MediaIdSource
import com.flixclusive.model.media.common.MediaType
import com.flixclusive.provider.capability.CrossMatchProviderApi
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private const val CANDIDATES = 50
private const val CACHE_SIZE = 50
private const val CACHE_TTL_NANOS = 10L * 60 * 1_000_000_000

/**
 * The API can't look a title up by an external id, but its search results carry IMDb ids.
 * So a single title search is made, and the id decides which result is the right one.
 */
internal class LookMovieCrossMatchApi(
    private val searchApi: LookMovieSearchApi,
    private val metadataApi: LookMovieMetadataApi,
    private val providerId: String,
) : CrossMatchProviderApi {
    private data class Key(val type: MediaType, val title: String, val year: Int?, val imdbId: String?)

    private class Entry(val match: MediaMetadata?, val createdAt: Long)

    private val lock = Mutex()
    private val cache = object : LinkedHashMap<Key, Entry>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Key, Entry>?) = size > CACHE_SIZE
    }

    /** The host calls [getByFuzzy] next, which has both the ids and the title needed to search. */
    override suspend fun getById(
        mediaType: MediaType,
        sourceIds: Map<MediaIdSource, String>,
    ): MediaMetadata? = null

    override suspend fun getByFuzzy(media: MediaMetadata): MediaMetadata? {
        val key = Key(
            type = media.type,
            title = media.title.trim().takeIf { it.isNotEmpty() } ?: return null,
            year = media.releaseDate?.toYear(),
            imdbId = media.externalIds[MediaIdSource.IMDB].orNullIfBlank(),
        )

        return lock.withLock {
            val cached = cache[key]?.takeIf { System.nanoTime() - it.createdAt < CACHE_TTL_NANOS }
            if (cached != null) return@withLock cached.match

            find(key).also { cache[key] = Entry(it, System.nanoTime()) }
        }
    }

    private suspend fun find(key: Key): MediaMetadata? {
        val candidates = searchApi.find(key.title, key.type, pageSize = CANDIDATES).items.orEmpty()
        val match = candidates.pick(key) ?: return null
        val partial = match.toPartialMedia(providerId, key.type) ?: return null

        // A movie's search result is already complete, while a show still needs its episodes
        return if (key.type.isShow) {
            metadataApi.getShow(partial)
        } else {
            match.toMovie(id = partial.id, fallbackTitle = partial.title, providerId = providerId)
        }
    }

    private fun List<MediaDto>.pick(key: Key): MediaDto? {
        if (key.imdbId != null) {
            firstOrNull { it.imdbId == key.imdbId }?.let { return it }
        }

        val year = key.year ?: return null
        val title = key.title.normalizedTitle()

        return filter { candidate ->
            val hasOtherId = key.imdbId != null && candidate.imdbId.orNullIfBlank() != null
            val candidateYear = candidate.year ?: candidate.releaseMillis()?.toYear()

            !hasOtherId && candidateYear == year && candidate.title?.normalizedTitle() == title
        }.singleOrNull()
    }
}
