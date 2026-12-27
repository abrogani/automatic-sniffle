package com.abrogani.cloudstream

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.abrogani.cloudstream.feature.CloudStreamCatalogApi
import com.abrogani.cloudstream.feature.CloudStreamCrossMatchApi
import com.abrogani.cloudstream.feature.CloudStreamMediaLinkApi
import com.abrogani.cloudstream.feature.CloudStreamMetadataApi
import com.abrogani.cloudstream.feature.CloudStreamSearchApi
import com.abrogani.cloudstream.feature.LinkCollector
import com.abrogani.cloudstream.feature.PluginCaller
import com.abrogani.cloudstream.feature.TypeResolver
import com.abrogani.cloudstream.repo.PluginFiles
import com.abrogani.cloudstream.repo.PluginStore
import com.abrogani.cloudstream.repo.RepoClient
import com.abrogani.cloudstream.runtime.PluginHost
import com.abrogani.cloudstream.settings.ManagerScreen
import com.abrogani.cloudstream.settings.theme.CloudStreamFonts
import com.flixclusive.core.util.log.infoLog
import com.flixclusive.provider.FlixclusiveProvider
import com.flixclusive.provider.ProviderPlugin
import com.flixclusive.provider.capability.CatalogProviderApi
import com.flixclusive.provider.capability.CrossMatchProviderApi
import com.flixclusive.provider.capability.MediaLinkProviderApi
import com.flixclusive.provider.capability.MediaMetadataProviderApi
import com.flixclusive.provider.capability.SearchProviderApi
import com.flixclusive.provider.extensions.getBool
import com.flixclusive.provider.extensions.getBoolAsFlow
import com.flixclusive.provider.extensions.getLong
import com.flixclusive.provider.extensions.setBool
import com.flixclusive.provider.extensions.setLong
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.io.File

@FlixclusiveProvider
class CloudStream : ProviderPlugin() {
    private val scope by lazy { CoroutineScope(SupervisorJob() + Dispatchers.IO) }

    @Volatile
    private var parts: Parts? = null

    override suspend fun getCatalogApi(context: Context): CatalogProviderApi = parts(context).catalog

    override suspend fun getSearchApi(context: Context): SearchProviderApi {
        val parts = parts(context)
        parts.search.setPlugins(parts.store.plugins())
        return parts.search
    }

    override suspend fun getMetadataApi(context: Context): MediaMetadataProviderApi = parts(context).metadata

    override suspend fun getCrossMatchApi(context: Context): CrossMatchProviderApi = parts(context).crossMatch

    override suspend fun getMediaLinkApi(context: Context): MediaLinkProviderApi = parts(context).links

    @Composable
    override fun SettingsScreen() {
        val context = LocalContext.current
        CloudStreamFonts.load(resources?.assets)
        val autoUpdate by remember { settings.getBoolAsFlow(AUTO_UPDATE_KEY, true) }
            .collectAsState(initial = true)
        val noteDismissed by remember { settings.getBoolAsFlow(NOTE_DISMISSED_KEY, false) }
            .collectAsState(initial = true)

        ManagerScreen(
            store = remember { parts(context).store },
            providerScope = scope,
            autoUpdate = autoUpdate,
            onAutoUpdateChange = { scope.launch { settings.setBool(AUTO_UPDATE_KEY, it) } },
            showNote = !noteDismissed,
            onDismissNote = { scope.launch { settings.setBool(NOTE_DISMISSED_KEY, true) } },
        )
    }

    override suspend fun onUnload(context: Context) {
        scope.cancel()
        parts?.store?.host?.unloadAll()
        parts = null
    }

    private fun parts(context: Context): Parts = parts ?: synchronized(this) {
        parts ?: Parts(context.applicationContext).also {
            parts = it
            scope.launch {
                it.store.deleteLeftovers()
                autoUpdate(context.applicationContext, it.store)
            }
        }
    }

    private suspend fun autoUpdate(context: Context, store: PluginStore) {
        if (!settings.getBool(AUTO_UPDATE_KEY, true)) return
        val now = System.currentTimeMillis()
        if (now - settings.getLong(LAST_UPDATE_KEY, 0L) < UPDATE_INTERVAL_MS) return

        val updated = store.updateAll(context) ?: return
        settings.setLong(LAST_UPDATE_KEY, now)
        if (updated > 0) infoLog("[CloudStream] Updated $updated plugins")
    }

    private inner class Parts(context: Context) {
        private val client = OkHttpClient()
        private val files = PluginFiles(client, File(context.filesDir, "cloudstream/$id"))
        val store = PluginStore(settings, RepoClient(client), files, PluginHost(files))
        private val caller = PluginCaller(context, store, scope)
        private val types = TypeResolver(settings, caller)
        val catalog = CloudStreamCatalogApi(caller, types, id)
        val search = CloudStreamSearchApi(caller, types, id)
        val metadata = CloudStreamMetadataApi(caller, types, id)
        val crossMatch = CloudStreamCrossMatchApi(store, id)
        val links = CloudStreamMediaLinkApi(caller, metadata, LinkCollector(scope))
    }

    private companion object {
        const val AUTO_UPDATE_KEY = "auto_update"
        const val NOTE_DISMISSED_KEY = "breakage_note_dismissed"
        const val LAST_UPDATE_KEY = "last_update_check"
        const val UPDATE_INTERVAL_MS = 12 * 60 * 60 * 1000L
    }
}
