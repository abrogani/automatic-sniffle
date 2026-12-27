package com.abrogani.cloudstream.settings

import android.content.Context
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.abrogani.cloudstream.activity.ActivityBorrower
import com.abrogani.cloudstream.activity.PluginActivity
import com.abrogani.cloudstream.repo.InstalledPlugin
import com.abrogani.cloudstream.repo.PluginStore
import com.abrogani.cloudstream.repo.RemotePlugin
import com.abrogani.cloudstream.repo.Repo
import com.abrogani.cloudstream.repo.RepoClient
import com.flixclusive.core.util.android.showToast
import com.flixclusive.core.util.log.errorLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

@Stable
internal class ManagerState(
    private val context: Context,
    private val store: PluginStore,
    private val scope: CoroutineScope,
    private val providerScope: CoroutineScope,
) {
    val listings = mutableStateMapOf<String, RepoClient.Listing>()
    val listingErrors = mutableStateMapOf<String, String>()
    val busy = mutableStateMapOf<String, Boolean>()
    val withSettings = mutableStateMapOf<String, Boolean>()
    var addingRepo by mutableStateOf(false)
        private set

    fun loadListings(repos: List<Repo>, onFailed: (String) -> Unit = {}) = repos
        .filter { it.url !in listings }
        .forEach { repo ->
            scope.launch {
                runCatching { store.listing(repo.url) }
                    .onSuccess {
                        listings[repo.url] = it
                        listingErrors.remove(repo.url)
                    }
                    .onFailure {
                        if (it is CancellationException) throw it
                        val message = it.message ?: "No answer"
                        listingErrors[repo.url] = message
                        onFailed(message)
                    }
            }
        }

    fun findSettings(plugins: List<InstalledPlugin>) = providerScope.launch {
        if (plugins.any { it.enabled && it.key !in withSettings }) {
            store.loadEnabled(context).forEach { (plugin, loaded) ->
                withSettings[plugin.key] = loaded.openSettings != null
            }
        }
    }

    fun retry(repo: Repo) {
        listings.remove(repo.url)
        listingErrors.remove(repo.url)
        loadListings(listOf(repo)) { context.showToast("Could not load ${repo.name}: $it") }
    }

    fun updateFor(plugin: InstalledPlugin): RemotePlugin? = listings[plugin.repoUrl]?.plugins
        ?.firstOrNull { it.internalName == plugin.remote.internalName }
        ?.takeIf { it.version > plugin.version && !it.isDown }

    fun noticeFor(plugin: InstalledPlugin, hasRepo: Boolean): String? {
        if (!hasRepo) return "Its repository was removed, so it won't get updates."

        val listing = listings[plugin.repoUrl] ?: return null
        val listed = listing.plugins.firstOrNull { it.internalName == plugin.remote.internalName }
        return when {
            listed == null && listing.isComplete -> "Its repository no longer has it, so it won't get updates."
            listed?.isDown == true -> DOWN
            else -> null
        }
    }

    fun addRepo(input: String, onAdded: () -> Unit) {
        addingRepo = true
        scope.launch {
            attempt("Could not add this repository") {
                store.addRepo(input)
                onAdded()
            }
            addingRepo = false
        }
    }

    fun removeRepo(repo: Repo) = working(repo.url, "Could not remove ${repo.name}") {
        store.removeRepo(repo)
        listings.remove(repo.url)
        listingErrors.remove(repo.url)
    }

    fun install(repo: Repo, remote: RemotePlugin) = working(remote.url, "Could not install ${remote.name}") {
        store.install(context, repo, remote)
    }

    fun update(plugin: InstalledPlugin, remote: RemotePlugin) =
        working(plugin.key, "Could not update ${plugin.name}") {
            when (store.update(context, plugin, remote)) {
                PluginStore.UpdateResult.Updated -> withSettings.remove(plugin.key)
                PluginStore.UpdateResult.Skipped -> Unit
                PluginStore.UpdateResult.RolledBack ->
                    context.showToast("The new ${plugin.name} doesn't work here, so the old one was kept")
            }
        }

    fun remove(plugin: InstalledPlugin) = working(plugin.key, "Could not remove ${plugin.name}") {
        store.remove(plugin.key)
    }

    fun setEnabled(plugin: InstalledPlugin, enabled: Boolean) = providerScope.launch {
        store.setEnabled(plugin.key, enabled)
    }

    fun setShowOnHome(plugin: InstalledPlugin, show: Boolean) = providerScope.launch {
        store.setShowOnHome(plugin.key, show)
    }

    fun open(plugin: InstalledPlugin, activityContext: Context, settings: Boolean) =
        working(plugin.key, "Could not open ${plugin.name}") {
            val loaded = store.load(context, plugin.key)
            try {
                ActivityBorrower.open(activityContext) {
                    PluginActivity(
                        title = plugin.name,
                        icon = plugin.remote.icon,
                        plugin = loaded,
                        startWithSettings = settings && loaded.openSettings != null,
                        onClosed = { reload(plugin) },
                    )
                }
            } catch (e: Throwable) {
                errorLog(e)
                context.showToast("This plugin's settings can't be opened on this version")
            }
        }

    private fun reload(plugin: InstalledPlugin) {
        providerScope.launch { store.reload(context, plugin.key) }
    }

    private fun working(key: String, failure: String, block: suspend () -> Unit) {
        if (busy[key] == true) return
        busy[key] = true
        providerScope.launch(Dispatchers.Main) {
            try {
                attempt(failure, block)
            } finally {
                busy.remove(key)
            }
        }
    }

    private suspend fun attempt(failure: String, block: suspend () -> Unit) {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            errorLog(e)
            context.showToast("$failure: ${e.message}")
        }
    }

    companion object {
        const val DOWN = "Its author marked it as down."
    }
}
