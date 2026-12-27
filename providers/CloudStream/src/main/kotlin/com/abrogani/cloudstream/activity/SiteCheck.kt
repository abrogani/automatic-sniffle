package com.abrogani.cloudstream.activity

import com.abrogani.cloudstream.runtime.LoadedPlugin
import com.flixclusive.core.util.coroutines.FlxDispatchers.Companion.withIOContext
import com.flixclusive.core.util.log.errorLog
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.MainPageRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout

internal object SiteCheck {
    private const val TIMEOUT_MS = 180_000L
    private const val QUERY = "love"

    suspend fun run(plugin: LoadedPlugin): String {
        val apis = plugin.apis
        if (apis.isEmpty()) return "This plugin has no sites to check"

        return apis.map { api -> "${api.name}: ${check(api)}" }.joinToString("\n")
    }

    private suspend fun check(api: MainAPI): String = try {
        val found = withIOContext { withTimeout(TIMEOUT_MS) { home(api) || search(api) } }
        if (found) "working" else "reachable, but it returned nothing"
    } catch (_: TimeoutCancellationException) {
        "took too long to answer"
    } catch (e: CancellationException) {
        throw e
    } catch (e: Throwable) {
        errorLog(e)
        e.message ?: e.javaClass.simpleName
    }

    private suspend fun home(api: MainAPI): Boolean {
        if (!api.hasMainPage) return false
        val page = api.mainPage.firstOrNull() ?: return false

        return api.getMainPage(1, MainPageRequest(page.name, page.data, page.horizontalImages))
            ?.items.orEmpty()
            .any { it.list.isNotEmpty() }
    }

    private suspend fun search(api: MainAPI): Boolean =
        api.search(QUERY, 1)?.items.orEmpty().isNotEmpty()
}
