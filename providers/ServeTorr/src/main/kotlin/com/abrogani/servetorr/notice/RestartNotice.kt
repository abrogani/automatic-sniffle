package com.abrogani.servetorr.notice

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import com.abrogani.servetorr.engine.EngineStartPolicy
import com.abrogani.servetorr.engine.EngineState
import com.flixclusive.core.util.log.warnLog
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map

internal class RestartNotice(
    private val show: (String) -> Unit,
    private val clock: () -> Long = { System.nanoTime() / 1_000_000 },
) {
    private var lastShownAt: Long? = null

    suspend fun watch(states: Flow<EngineState>) {
        states
            .map { it is EngineState.RestartRequired && it.reason == EngineStartPolicy.VERSION_CHANGED_MESSAGE }
            .distinctUntilChanged()
            .filter { it }
            .collect { notify(UPDATED) }
    }

    fun onLinkRequested() = notify(LINK_REQUESTED)

    @Synchronized
    private fun notify(message: String) {
        val now = clock()
        if (lastShownAt?.let { now - it < REPEAT_AFTER_MILLIS } == true) return
        lastShownAt = now
        show(message)
    }

    companion object {
        const val UPDATED = "ServeTorr was updated. Restart the app to play torrents."
        const val LINK_REQUESTED = "Restart the app to play torrents with ServeTorr."
        const val REPEAT_AFTER_MILLIS = 30_000L

        fun toasts(context: () -> Context) =
            RestartNotice(
                show = { message ->
                    Handler(Looper.getMainLooper()).post {
                        runCatching { Toast.makeText(context(), message, Toast.LENGTH_LONG).show() }
                            .onFailure { warnLog("[ServeTorr] Could not show the restart notice: $it") }
                    }
                },
            )
    }
}
