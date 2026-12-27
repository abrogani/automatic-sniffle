package com.abrogani.cs3

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.abrogani.cs3.repo.PluginFiles
import com.abrogani.cs3.repo.PluginStore
import com.abrogani.cs3.repo.RepoClient
import com.abrogani.cs3.runtime.PluginHost
import com.abrogani.cs3.settings.ManagerScreen
import com.flixclusive.provider.FlixclusiveProvider
import com.flixclusive.provider.ProviderPlugin
import com.flixclusive.provider.extensions.getBoolAsFlow
import com.flixclusive.provider.extensions.setBool
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.io.File

@FlixclusiveProvider
class Cs3 : ProviderPlugin() {
    private val scope by lazy { CoroutineScope(SupervisorJob() + Dispatchers.IO) }

    @Volatile
    private var store: PluginStore? = null

    @Composable
    override fun SettingsScreen() {
        val context = LocalContext.current
        val autoUpdate by remember { settings.getBoolAsFlow(AUTO_UPDATE_KEY, true) }
            .collectAsState(initial = true)

        ManagerScreen(
            store = remember { store(context) },
            providerScope = scope,
            autoUpdate = autoUpdate,
            onAutoUpdateChange = { scope.launch { settings.setBool(AUTO_UPDATE_KEY, it) } },
        )
    }

    override suspend fun onUnload(context: Context) {
        scope.cancel()
        store?.host?.unloadAll()
        store = null
    }

    private fun store(context: Context): PluginStore = store ?: synchronized(this) {
        store ?: run {
            val client = OkHttpClient()
            val files = PluginFiles(client, File(context.applicationContext.filesDir, "cs3"))
            PluginStore(settings, RepoClient(client), files, PluginHost(files)).also { store = it }
        }
    }

    private companion object {
        const val AUTO_UPDATE_KEY = "auto_update"
    }
}
