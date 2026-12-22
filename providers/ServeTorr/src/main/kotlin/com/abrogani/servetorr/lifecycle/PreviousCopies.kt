package com.abrogani.servetorr.lifecycle

import android.content.Context
import com.flixclusive.core.util.log.infoLog
import com.flixclusive.core.util.log.warnLog
import com.flixclusive.provider.ProviderPlugin
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull

internal object PreviousCopies {
    private const val LIVE_COPY_PROPERTY = "abrogani.servetorr.liveCopy"
    private const val UNLOAD_TIMEOUT_MILLIS = 5_000L

    fun claim(
        self: ProviderPlugin,
        registered: Collection<ProviderPlugin>?,
        properties: MutableMap<Any, Any> = System.getProperties(),
    ): List<ProviderPlugin> {
        val live = properties.put(LIVE_COPY_PROPERTY, self) as? ProviderPlugin
        val copies = mutableListOf<ProviderPlugin>()
        for (plugin in registered.orEmpty() + listOfNotNull(live)) {
            if (plugin === self || plugin.javaClass.name != self.javaClass.name) continue
            if (copies.none { it === plugin }) copies += plugin
        }
        return copies
    }

    fun release(self: ProviderPlugin, properties: MutableMap<Any, Any> = System.getProperties()) {
        if (properties[LIVE_COPY_PROPERTY] === self) properties.remove(LIVE_COPY_PROPERTY)
    }

    fun isReplacedBy(previous: ProviderPlugin, self: ProviderPlugin): Boolean {
        val previousId = idOf(previous) ?: return true
        return previousId == idOf(self)
    }

    private fun idOf(plugin: ProviderPlugin): String? = runCatching { plugin.manifest.id }.getOrNull()

    suspend fun unload(
        copies: List<ProviderPlugin>,
        context: Context,
        timeoutMillis: Long = UNLOAD_TIMEOUT_MILLIS,
    ) {
        for (copy in copies) {
            try {
                val done = withTimeoutOrNull(timeoutMillis) {
                    copy.onUnload(context)
                    true
                }
                if (done == true) {
                    infoLog("[ServeTorr] Unloaded the previous copy of the provider")
                } else {
                    warnLog("[ServeTorr] The previous copy of the provider took too long to unload")
                }
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                warnLog("[ServeTorr] Could not unload the previous copy of the provider: $e")
            }
        }
    }
}
