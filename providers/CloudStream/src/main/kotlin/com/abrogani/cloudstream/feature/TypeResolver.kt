package com.abrogani.cloudstream.feature

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import com.abrogani.cloudstream.util.MediaRef
import com.abrogani.cloudstream.util.mediaType
import com.abrogani.cloudstream.util.movieData
import com.flixclusive.core.util.coroutines.mapAsync
import com.flixclusive.core.util.log.infoLog
import com.flixclusive.model.media.common.MediaType
import com.flixclusive.provider.extensions.getObject
import com.flixclusive.provider.extensions.setObject
import com.lagradost.cloudstream3.LiveSearchResponse
import com.lagradost.cloudstream3.SearchResponse
import com.lagradost.cloudstream3.TorrentSearchResponse
import com.lagradost.cloudstream3.TvType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.ConcurrentHashMap

internal class TypeResolver(
    private val settings: DataStore<Preferences>,
    private val caller: PluginCaller,
) {
    private val known = ConcurrentHashMap<MediaRef, MediaType>()
    private val attempted = ConcurrentHashMap.newKeySet<String>()
    private val probes = ConcurrentHashMap<String, Mutex>()
    private val settingsLock = Mutex()

    suspend fun resolve(target: PluginApi, items: List<SearchResponse>): (SearchResponse) -> MediaType {
        val claimed = items.filter(::isClaimedMovie)
        val mislabels = claimed.isNotEmpty() && MediaFinder.supportsShows(target.api) && mislabels(target, claimed)

        return { item ->
            known[target.ref(item.url)]
                ?: MediaType.SHOW.takeIf { mislabels && isClaimedMovie(item) }
                ?: item.mediaType
        }
    }

    suspend fun learn(target: PluginApi, url: String, type: MediaType) {
        known[target.ref(url)] = type
        if (type == MediaType.SHOW) save(target.id, true)
    }

    private suspend fun mislabels(target: PluginApi, items: List<SearchResponse>): Boolean =
        probes.getOrPut(target.id) { Mutex() }.withLock {
            verdicts()[target.id]?.let { return@withLock it }
            if (!attempted.add(target.id)) return@withLock false

            val found = items.take(SAMPLE).mapAsync { probe(target, it) }.filterNotNull()
            if (found.isEmpty()) return@withLock false

            val verdict = MediaType.SHOW in found
            if (verdict) infoLog("[CloudStream] ${target.api.name} lists series as movies")
            save(target.id, verdict)
            verdict
        }

    private suspend fun probe(target: PluginApi, item: SearchResponse): MediaType? = try {
        caller.call(target, PROBE_TIMEOUT_MS, report = false) { it.load(item.url) }?.let { response ->
            val type = if (response.movieData() == null) MediaType.SHOW else MediaType.MOVIE
            known[target.ref(item.url)] = type
            type
        }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Throwable) {
        null
    }

    private suspend fun verdicts(): Map<String, Boolean> =
        settings.getObject<Map<String, Boolean>>(KEY).orEmpty()

    private suspend fun save(id: String, verdict: Boolean) = settingsLock.withLock {
        val current = verdicts()
        if (current[id] == verdict) return@withLock

        val (plugin, version) = id.split("|")
        val outdated = current.keys.filter { it.startsWith("$plugin|") && !it.startsWith("$plugin|$version|") }
        settings.setObject(KEY, current - outdated.toSet() + (id to verdict))
    }

    private fun isClaimedMovie(item: SearchResponse): Boolean =
        item.mediaType == MediaType.MOVIE &&
            item !is LiveSearchResponse &&
            item !is TorrentSearchResponse &&
            (item.type == null || item.type == TvType.Movie || item.type == TvType.AnimeMovie)

    private val PluginApi.id: String get() = "${plugin.key}|${plugin.version}|${api.name}"

    private fun PluginApi.ref(url: String) = MediaRef(plugin.key, api.name, url)

    private companion object {
        const val KEY = "mislabels"
        const val SAMPLE = 3
        const val PROBE_TIMEOUT_MS = 8_000L
    }
}
