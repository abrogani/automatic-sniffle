package com.abrogani.cloudstream.feature

import android.content.Context
import com.abrogani.cloudstream.repo.InstalledPlugin
import com.abrogani.cloudstream.repo.PluginStore
import com.abrogani.cloudstream.util.MediaRef
import com.lagradost.cloudstream3.MainAPI
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import java.io.IOException

internal class PluginApi(val plugin: InstalledPlugin, val api: MainAPI)

internal class PluginCaller(
    private val context: Context,
    private val store: PluginStore,
    private val scope: CoroutineScope,
) {
    suspend fun apis(filter: (InstalledPlugin) -> Boolean = { true }): List<PluginApi> =
        store.loadEnabled(context, filter).flatMap { (plugin, loaded) ->
            loaded.apis.map { PluginApi(plugin, it) }
        }

    suspend fun api(ref: MediaRef): PluginApi = api(ref.plugin, ref.api)

    suspend fun api(plugin: String, name: String): PluginApi {
        val installed = store.resolve(plugin)
        val loaded = store.load(context, installed.key)
        val apis = loaded.apis
        val api = apis.firstOrNull { it.name == name }
            ?: apis.singleOrNull()
            ?: throw IllegalStateException("$name is no longer part of its plugin")

        return PluginApi(installed, api)
    }

    suspend fun <T> call(target: PluginApi, timeoutMs: Long, report: Boolean = true, block: suspend (MainAPI) -> T): T {
        val work = scope.async { block(target.api) }

        try {
            val result = withTimeout(timeoutMs) { work.await() }
            if (report) store.setError(target.plugin.key, null)
            return result
        } catch (e: Throwable) {
            currentCoroutineContext().ensureActive()
            val failure = when (e) {
                is TimeoutCancellationException -> IOException("${target.api.name} took too long to answer", e)
                is CancellationException -> IOException("${target.api.name} stopped unexpectedly", e)
                else -> IOException("${target.api.name}: ${e.message ?: e.javaClass.simpleName}", e)
            }
            if (report) store.setError(target.plugin.key, describe(e, failure))
            throw failure
        } finally {
            work.cancel()
        }
    }

    private fun describe(cause: Throwable, failure: Throwable): String {
        val text = generateSequence(cause) { it.cause }.take(5).joinToString(" ") { "${it.javaClass.name} ${it.message}" }
        return when {
            LOGIN.containsMatchIn(text) -> "Needs a login: ${cause.message}"
            SITE_CHECK.containsMatchIn(text) -> "Needs a site check: ${cause.message}"
            else -> failure.message.orEmpty()
        }
    }

    private companion object {
        val LOGIN = Regex("logged in|log in|\\blogin\\b", RegexOption.IGNORE_CASE)
        val SITE_CHECK = Regex("cloudflare|captcha|turnstile|\\b403\\b", RegexOption.IGNORE_CASE)
    }
}
