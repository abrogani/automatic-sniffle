package com.abrogani.cs3.feature

import com.abrogani.cs3.util.DATA_PROPERTY
import com.abrogani.cs3.util.EpisodeData
import com.abrogani.cs3.util.MediaRef
import com.abrogani.cs3.util.movieData
import com.abrogani.cs3.util.toStream
import com.abrogani.cs3.util.toSubtitle
import com.flixclusive.core.util.log.infoLog
import com.flixclusive.core.util.log.warnLog
import com.flixclusive.model.media.MediaMetadata
import com.flixclusive.model.media.common.tv.Episode
import com.flixclusive.model.provider.link.MediaLink
import com.flixclusive.model.provider.link.Stream
import com.flixclusive.provider.capability.MediaLinkProviderApi
import com.flixclusive.provider.capability.MediaLinkType
import kotlinx.coroutines.CancellationException

internal class Cs3MediaLinkApi(
    private val caller: PluginCaller,
    private val metadata: Cs3MetadataApi,
    private val collector: LinkCollector,
) : MediaLinkProviderApi {
    private val finder = MediaFinder()

    override val supportedLinkTypes = setOf(MediaLinkType.STREAMS, MediaLinkType.SUBTITLES)

    override suspend fun getLinks(
        media: MediaMetadata,
        episode: Episode?,
        onLinkFound: (MediaLink) -> Unit,
    ) {
        val ref = MediaRef.decode(media.id)
        val tasks = if (ref != null) listOf(own(ref, media, episode)) else crossMatched(media, episode)

        val result = collector.collect(tasks, onLinkFound)
        infoLog("[Cs3] ${media.title}: ${result.links} links, ${result.failures.size} of ${tasks.size} lookups failed")
        result.failures.forEach { warnLog("[Cs3] ${it.message}") }

        if (ref != null && result.links == 0) result.failures.firstOrNull()?.let { throw it }
    }

    private suspend fun own(ref: MediaRef, media: MediaMetadata, episode: Episode?): LinkTask {
        val target = caller.api(ref)

        return { emit ->
            val data = episode?.let { EpisodeData.decode(it.id) }
                ?: media.customProperties[DATA_PROPERTY]?.let(EpisodeData::decode)
                ?: metadata.load(ref).movieData().orEmpty()

            caller.call(target, OWN_TIMEOUT_MS) { loadLinks(target, data, emit) }
        }
    }

    private suspend fun crossMatched(media: MediaMetadata, episode: Episode?): List<LinkTask> =
        caller.apis()
            .filter { MediaFinder.supports(it.api, media, episode) }
            .map { target ->
                { emit ->
                    caller.call(target, OWN_TIMEOUT_MS) {
                        loadLinks(target, finder.find(target, media, episode), emit)
                    }
                }
            }

    private suspend fun loadLinks(target: PluginApi, data: List<String>, emit: (MediaLink) -> Unit) {
        var failure: Throwable? = null
        val usable = data.filterNot { it.isBlank() || it in EMPTY_DATA }

        for (item in usable) {
            if (item.startsWith("magnet:")) {
                emit(Stream(name = "${target.api.name}: Magnet", url = item))
                continue
            }

            try {
                target.api.loadLinks(
                    data = item,
                    isCasting = false,
                    subtitleCallback = { subtitle -> subtitle.toSubtitle()?.let(emit) },
                    callback = { link -> link.toStream(target.api.name)?.let(emit) },
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                failure = e
            }
        }

        failure?.let { throw it }
    }

    private companion object {
        const val OWN_TIMEOUT_MS = 60_000L
        val EMPTY_DATA = setOf("[]", "{}", "about:blank")
    }
}
