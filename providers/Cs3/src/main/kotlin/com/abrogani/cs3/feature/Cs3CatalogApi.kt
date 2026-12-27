package com.abrogani.cs3.feature

import com.abrogani.cs3.util.MediaRef
import com.abrogani.cs3.util.toPartialMedia
import com.flixclusive.model.media.PartialMedia
import com.flixclusive.model.media.common.PaginatedMedia
import com.flixclusive.model.provider.Catalog
import com.flixclusive.provider.capability.CatalogProviderApi
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.MainPageData
import com.lagradost.cloudstream3.MainPageRequest
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.util.concurrent.ConcurrentHashMap

internal class Cs3CatalogApi(
    private val caller: PluginCaller,
    private val types: KnownTypes,
    private val providerId: String,
) : CatalogProviderApi {
    private val sequential = ConcurrentHashMap<MainAPI, Mutex>()

    override suspend fun getCatalogs(): List<Catalog> =
        caller.apis { it.showOnHome }
            .filter { it.api.hasMainPage }
            .flatMap { target ->
                val rows = runCatching { target.api.mainPage }.getOrDefault(emptyList())
                rows.map { it.toCatalog(target) }
            }
            .distinctBy { it.url }

    override suspend fun getCatalogItems(catalog: Catalog, page: Int): PaginatedMedia<PartialMedia> {
        val row = Json.decodeFromString(Row.serializer(), catalog.url)
        val target = caller.api(row.plugin, row.api)
        val request = MainPageRequest(row.name, row.data, row.horizontal)

        val response = caller.call(target, target.api.getMainPageTimeoutMs ?: TIMEOUT_MS) { api ->
            if (!api.sequentialMainPage) return@call api.getMainPage(page, request)

            sequential.getOrPut(api) { Mutex() }.withLock {
                val pause = if (page == 1) api.sequentialMainPageDelay else api.sequentialMainPageScrollDelay
                delay(pause)
                api.getMainPage(page, request)
            }
        }

        val items = response?.items.orEmpty().flatMap { it.list }.map { item ->
            val known = types[MediaRef(row.plugin, target.api.name, item.url)]
            item.toPartialMedia(row.plugin, target.api.name, providerId, known)
        }

        return PaginatedMedia(
            page = page,
            results = items.distinctBy { it.id },
            hasNextPage = response?.hasNext == true && items.isNotEmpty(),
        )
    }

    private fun MainPageData.toCatalog(target: PluginApi) = Catalog(
        name = if (name.isBlank()) target.api.name else "${target.api.name}: $name",
        url = Json.encodeToString(
            Row.serializer(),
            Row(target.plugin.key, target.api.name, name, data, horizontalImages),
        ),
        providerId = providerId,
        canPaginate = true,
        image = target.plugin.remote.iconUrl?.replace("%size%", "128"),
    )

    @Serializable
    private data class Row(
        val plugin: String,
        val api: String,
        val name: String,
        val data: String,
        val horizontal: Boolean,
    )

    private companion object {
        const val TIMEOUT_MS = 60_000L
    }
}
