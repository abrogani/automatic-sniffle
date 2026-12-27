package com.abrogani.cs3.feature

import com.abrogani.cs3.repo.InstalledPlugin
import com.abrogani.cs3.util.MediaRef
import com.abrogani.cs3.util.toPartialMedia
import com.flixclusive.core.util.coroutines.mapAsync
import com.flixclusive.core.util.log.warnLog
import com.flixclusive.model.media.PartialMedia
import com.flixclusive.model.media.common.PaginatedMedia
import com.flixclusive.provider.capability.SearchProviderApi
import com.flixclusive.provider.filter.Filter
import com.flixclusive.provider.filter.FilterGroup
import com.flixclusive.provider.filter.FilterList
import kotlinx.coroutines.CancellationException

internal class Cs3SearchApi(
    private val caller: PluginCaller,
    private val types: KnownTypes,
    private val providerId: String,
) : SearchProviderApi {
    private class Option(val key: String?, private val name: String) {
        override fun toString() = name
    }

    private class PluginFilter(options: List<Option>) : Filter.Select<Option>("Plugin", options)

    private class Page(
        val target: PluginApi,
        val items: List<PartialMedia>,
        val hasNext: Boolean,
        val failure: Throwable?,
    )

    @Volatile
    override var filters: FilterList = FilterList()
        private set

    @Volatile
    private var options: List<String> = emptyList()

    @Volatile
    private var more: Pair<String, Set<String>>? = null

    fun setPlugins(plugins: List<InstalledPlugin>) {
        val enabled = plugins.filter { it.enabled }
        val keys = enabled.map { it.key }
        if (keys == options) return

        options = keys
        filters = if (enabled.size < 2) {
            FilterList()
        } else {
            val all = listOf(Option(null, "All")) + enabled.map { Option(it.key, it.name) }
            FilterList(FilterGroup("Plugins", PluginFilter(all)))
        }
    }

    override suspend fun search(query: String, page: Int, filters: FilterList): PaginatedMedia<PartialMedia> {
        val only = filters.flatten().filterIsInstance<PluginFilter>().firstOrNull()
            ?.let { it.options.getOrNull(it.state)?.key }
        val token = "$only|$query"
        val remaining = more?.takeIf { page > 1 && it.first == token }?.second

        val targets = caller.apis { only == null || it.key == only }
            .filter { remaining == null || it.id in remaining }
        val pages = targets.mapAsync { search(it, query, page) }

        val failures = pages.mapNotNull { it.failure }
        if (page == 1 && pages.isNotEmpty() && failures.size == pages.size) throw failures.first()

        more = token to pages.filter { it.hasNext }.map { it.target.id }.toSet()

        return PaginatedMedia(
            page = page,
            results = interleave(pages.map { it.items }).distinctBy { it.id },
            hasNextPage = pages.any { it.hasNext },
        )
    }

    private suspend fun search(target: PluginApi, query: String, page: Int): Page = try {
        val response = caller.call(target, TIMEOUT_MS) { it.search(query, page) }
        val items = response?.items.orEmpty().map { item ->
            val known = types[MediaRef(target.plugin.key, target.api.name, item.url)]
            item.toPartialMedia(target.plugin.key, target.api.name, providerId, known)
        }

        Page(target, items, response?.hasNext == true && items.isNotEmpty(), null)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Throwable) {
        warnLog("[Cs3] Search failed: ${e.message}")
        Page(target, emptyList(), false, e)
    }

    private val PluginApi.id: String get() = "${plugin.key}|${api.name}"

    companion object {
        private const val TIMEOUT_MS = 15_000L

        fun <T> interleave(lists: List<List<T>>): List<T> {
            val longest = lists.maxOfOrNull { it.size } ?: 0
            return (0 until longest).flatMap { index -> lists.mapNotNull { it.getOrNull(index) } }
        }
    }
}
