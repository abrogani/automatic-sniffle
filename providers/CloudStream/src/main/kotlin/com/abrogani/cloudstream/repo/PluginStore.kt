package com.abrogani.cloudstream.repo

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import com.abrogani.cloudstream.runtime.LoadedPlugin
import com.abrogani.cloudstream.runtime.PluginHost
import com.flixclusive.core.util.log.errorLog
import com.flixclusive.core.util.log.warnLog
import com.flixclusive.provider.extensions.getObject
import com.flixclusive.provider.extensions.getObjectAsFlow
import com.flixclusive.provider.extensions.setObject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal class PluginStore(
    private val settings: DataStore<Preferences>,
    private val repos: RepoClient,
    private val files: PluginFiles,
    val host: PluginHost,
) {
    enum class UpdateResult { Updated, RolledBack, Skipped }

    private val stateLock = Mutex()
    private val installLock = Mutex()
    private val _errors = MutableStateFlow<Map<String, String>>(emptyMap())

    val errors: StateFlow<Map<String, String>> = _errors
    val repoFlow: Flow<List<Repo>> = settings.getObjectAsFlow<List<Repo>>(REPOS_KEY).map { it.orEmpty() }
    val pluginFlow: Flow<List<InstalledPlugin>> =
        settings.getObjectAsFlow<List<InstalledPlugin>>(PLUGINS_KEY).map { it.orEmpty() }

    suspend fun plugins(): List<InstalledPlugin> =
        settings.getObject<List<InstalledPlugin>>(PLUGINS_KEY).orEmpty()

    suspend fun repos(): List<Repo> = settings.getObject<List<Repo>>(REPOS_KEY).orEmpty()

    suspend fun listing(url: String): RepoClient.Listing = repos.fetch(url)

    suspend fun addRepo(input: String): Repo {
        val repo = repos.fetch(input).repo
        stateLock.withLock {
            val current = repos()
            require(current.none { RepoUrl.isSame(it.url, repo.url) }) { "${repo.name} is already added" }
            settings.setObject(REPOS_KEY, current + repo)
        }
        return repo
    }

    suspend fun removeRepo(repo: Repo) = installLock.withLock {
        withContext(NonCancellable) {
            val keys = plugins().filter { it.repoUrl == repo.url }.map { it.key }.toSet()
            keys.forEach { discard(it) }
            editPlugins { list -> list.filterNot { it.key in keys } }
            stateLock.withLock {
                settings.setObject(REPOS_KEY, repos().filterNot { it.url == repo.url })
            }
        }
    }

    suspend fun install(context: Context, repo: Repo, remote: RemotePlugin) = installLock.withLock {
        check(repos().any { it.url == repo.url }) { "${repo.name} was removed" }

        val key = PluginFiles.keyOf(repo.url, remote.internalName)
        val installed = plugins()
        if (installed.any { it.key == key }) return@withLock
        check(installed.none { it.remote.url == remote.url }) { "it's already installed from another repository" }

        try {
            files.install(key, remote)
            host.reload(context, key)
            setError(key, null)
            editPlugins { it + InstalledPlugin(key = key, repoUrl = repo.url, remote = remote) }
        } catch (e: Throwable) {
            withContext(NonCancellable) { if (find(key) == null) discard(key) }
            throw e
        }
    }

    suspend fun update(context: Context, plugin: InstalledPlugin, remote: RemotePlugin): UpdateResult =
        installLock.withLock {
            val current = find(plugin.key) ?: return@withLock UpdateResult.Skipped
            if (remote.version <= current.version) return@withLock UpdateResult.Skipped

            files.install(current.key, remote)
            withContext(NonCancellable) { verifyUpdate(context, current, remote) }
        }

    private suspend fun verifyUpdate(context: Context, plugin: InstalledPlugin, remote: RemotePlugin): UpdateResult {
        try {
            host.reload(context, plugin.key)
            edit(plugin.key) { it.copy(remote = remote, badVersion = null) }
            setError(plugin.key, null)
            unloadIfOff(plugin.key)
            return UpdateResult.Updated
        } catch (e: Throwable) {
            errorLog(e)
        }

        host.unload(plugin.key)
        files.restorePrevious(plugin.key)
        edit(plugin.key) { it.copy(badVersion = remote.version) }
        reload(context, plugin.key)
        return UpdateResult.RolledBack
    }

    suspend fun updateAll(context: Context): Int? {
        val installed = plugins()
        val known = repos().filter { repo -> installed.any { it.repoUrl == repo.url } }
        var reached = known.isEmpty()

        val updated = known.sumOf { repo ->
            val remotes = try {
                listing(repo.url).plugins.associateBy { it.internalName }
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                warnLog("[CloudStream] Could not check ${repo.name} for updates: $e")
                return@sumOf 0
            }
            reached = true

            installed.filter { it.repoUrl == repo.url }.count { plugin ->
                val remote = remotes[plugin.remote.internalName] ?: return@count false
                if (!shouldUpdate(plugin, remote)) return@count false

                try {
                    update(context, plugin, remote) == UpdateResult.Updated
                } catch (e: Throwable) {
                    if (e is CancellationException) throw e
                    warnLog("[CloudStream] Could not update ${plugin.name}: $e")
                    false
                }
            }
        }

        return updated.takeIf { reached }
    }

    suspend fun remove(key: String) = installLock.withLock {
        withContext(NonCancellable) {
            editPlugins { list -> list.filterNot { it.key == key } }
            discard(key)
        }
    }

    suspend fun deleteLeftovers() = installLock.withLock {
        files.deleteExcept(plugins().map { it.key }.toSet())
    }

    suspend fun reload(context: Context, key: String) {
        if (find(key)?.enabled != true) return host.unload(key)

        try {
            host.reload(context, key)
            setError(key, null)
            unloadIfOff(key)
        } catch (e: Throwable) {
            if (e is CancellationException) throw e
            errorLog(e)
            setError(key, "Could not be loaded: ${e.message}")
        }
    }

    suspend fun resolve(key: String): InstalledPlugin {
        val all = plugins()
        val name = key.substringBeforeLast('-')

        return all.firstOrNull { it.key == key }
            ?: all.firstOrNull { it.enabled && it.key.substringBeforeLast('-') == name }
            ?: throw IllegalStateException("$name isn't installed any more. Install it again to open this.")
    }

    suspend fun setEnabled(key: String, enabled: Boolean) {
        edit(key) { it.copy(enabled = enabled) }
        if (!enabled) host.unload(key)
    }

    suspend fun setShowOnHome(key: String, show: Boolean) = edit(key) { it.copy(showOnHome = show) }

    suspend fun load(context: Context, key: String): LoadedPlugin {
        val plugin = find(key)
            ?: throw IllegalStateException("This plugin is no longer installed")
        check(plugin.enabled) { "${plugin.name} is turned off" }

        return load(context, plugin)
    }

    suspend fun loadEnabled(
        context: Context,
        filter: (InstalledPlugin) -> Boolean = { true },
    ): List<Pair<InstalledPlugin, LoadedPlugin>> =
        plugins().filter { it.enabled && filter(it) }.mapNotNull { plugin ->
            loadOrNull(context, plugin)?.let { plugin to it }
        }

    fun setError(key: String, message: String?) = _errors.update {
        if (message == null) it - key else it + (key to message)
    }

    private suspend fun loadOrNull(context: Context, plugin: InstalledPlugin): LoadedPlugin? = try {
        load(context, plugin)
    } catch (e: Throwable) {
        if (e is CancellationException) throw e
        warnLog("[CloudStream] ${plugin.name} could not be loaded: $e")
        setError(plugin.key, "Could not be loaded: ${e.message}")
        null
    }

    private suspend fun load(context: Context, plugin: InstalledPlugin): LoadedPlugin {
        host.get(plugin.key)?.let { return it }

        if (files.current(plugin.key) == null) installLock.withLock { restoreFile(plugin.key) }

        val loaded = host.load(context, plugin.key)
        check(!unloadIfOff(plugin.key)) { "${plugin.name} was turned off or removed" }
        return loaded
    }

    private suspend fun restoreFile(key: String) {
        if (files.current(key) != null) return
        val plugin = find(key) ?: throw IllegalStateException("This plugin is no longer installed")

        val failure = attempt { files.install(key, plugin.remote) } ?: return
        val replaced = attempt {
            val latest = listing(plugin.repoUrl).plugins.first { it.internalName == plugin.remote.internalName }
            files.install(key, latest)
            edit(key) { it.copy(remote = latest) }
        }
        if (replaced != null && !files.restorePrevious(key)) throw failure
    }

    private suspend fun attempt(block: suspend () -> Unit): Throwable? = try {
        block()
        null
    } catch (e: Throwable) {
        if (e is CancellationException) throw e
        e
    }

    private suspend fun unloadIfOff(key: String): Boolean {
        if (find(key)?.enabled == true) return false

        host.unload(key)
        return true
    }

    private suspend fun discard(key: String) {
        host.unload(key)
        files.delete(key)
        setError(key, null)
    }

    private suspend fun find(key: String): InstalledPlugin? = plugins().firstOrNull { it.key == key }

    private suspend fun edit(key: String, block: (InstalledPlugin) -> InstalledPlugin) =
        editPlugins { list -> list.map { if (it.key == key) block(it) else it } }

    private suspend fun editPlugins(block: (List<InstalledPlugin>) -> List<InstalledPlugin>) =
        stateLock.withLock { settings.setObject(PLUGINS_KEY, block(plugins())) }

    companion object {
        private const val REPOS_KEY = "repos"
        private const val PLUGINS_KEY = "plugins"

        fun shouldUpdate(plugin: InstalledPlugin, remote: RemotePlugin): Boolean =
            !remote.isDown && remote.version > plugin.version && remote.version != plugin.badVersion
    }
}
