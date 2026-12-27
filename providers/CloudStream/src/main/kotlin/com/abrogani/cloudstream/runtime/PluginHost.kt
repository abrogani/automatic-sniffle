package com.abrogani.cloudstream.runtime

import android.content.Context
import android.content.res.AssetManager
import android.content.res.Resources
import com.abrogani.cloudstream.repo.PluginFiles
import com.flixclusive.core.util.coroutines.FlxDispatchers.Companion.withIOContext
import com.flixclusive.core.util.log.errorLog
import com.flixclusive.core.util.log.infoLog
import com.flixclusive.core.util.log.warnLog
import com.lagradost.cloudstream3.APIHolder
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.plugins.BasePlugin
import com.lagradost.cloudstream3.plugins.Plugin
import com.lagradost.cloudstream3.utils.extractorApis
import dalvik.system.DexClassLoader
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.util.concurrent.ConcurrentHashMap

internal class LoadedPlugin(
    val key: String,
    val file: File,
    val plugin: BasePlugin,
) {
    val apis: List<MainAPI>
        get() = APIHolder.allProviders.toList().filter { it.sourcePlugin == file.absolutePath }

    val openSettings: ((Context) -> Unit)?
        get() = (plugin as? Plugin)?.openSettings
}

internal class PluginHost(private val files: PluginFiles) {
    private val mutex = Mutex()
    private val loaded = ConcurrentHashMap<String, LoadedPlugin>()

    fun get(key: String): LoadedPlugin? = loaded[key]

    suspend fun load(context: Context, key: String): LoadedPlugin {
        loaded[key]?.let { return it }

        return mutex.withLock { loadLocked(context.applicationContext ?: context, key) }
    }

    suspend fun unload(key: String) = mutex.withLock { unloadLocked(key) }

    suspend fun unloadAll() = mutex.withLock { loaded.keys.toList().forEach(::unloadLocked) }

    suspend fun reload(context: Context, key: String): LoadedPlugin = mutex.withLock {
        unloadLocked(key)
        loadLocked(context.applicationContext ?: context, key)
    }

    private suspend fun loadLocked(context: Context, key: String): LoadedPlugin {
        loaded[key]?.let { return it }

        CloudStreamRuntime.init(context)
        val file = files.current(key) ?: throw IllegalStateException("The plugin file is missing")
        val manifest = files.manifest(file)
        file.setReadOnly()

        val classLoader = DexClassLoader(file.absolutePath, null, null, PluginHost::class.java.classLoader)

        return withIOContext {
            try {
                val plugin = Class.forName(manifest.className, true, classLoader)
                    .getDeclaredConstructor()
                    .newInstance() as BasePlugin
                plugin.filename = file.absolutePath
                val result = LoadedPlugin(key, file, plugin)

                try {
                    if (plugin is Plugin) {
                        if (manifest.requiresResources) plugin.resources = resources(context, file)
                        plugin.load(context)
                    } else {
                        plugin.load()
                    }
                } catch (e: LinkageError) {
                    if (result.apis.isEmpty()) throw e
                    warnLog("[CloudStream] $key loaded with a binary incompatibility: $e")
                }

                infoLog("[CloudStream] Loaded $key v${manifest.version} (${result.apis.joinToString { it.name }})")
                loaded[key] = result
                result
            } catch (e: Throwable) {
                unregister(file)
                if (e is CancellationException) throw e
                throw PluginLoadException(e)
            }
        }
    }

    private fun unloadLocked(key: String) {
        val current = loaded.remove(key) ?: return

        runCatching { current.plugin.beforeUnload() }.onFailure { errorLog(it) }
        unregister(current.file)
    }

    private fun unregister(file: File) {
        val path = file.absolutePath
        val apis = APIHolder.allProviders.toList().filter { it.sourcePlugin == path }

        apis.forEach { runCatching { APIHolder.removePluginMapping(it) } }
        APIHolder.allProviders.removeAll(apis.toSet())
        extractorApis.removeAll(extractorApis.toList().filter { it.sourcePlugin == path }.toSet())
    }

    @Suppress("DEPRECATION", "DiscouragedPrivateApi")
    private fun resources(context: Context, file: File): Resources? = runCatching {
        val assets = AssetManager::class.java.getDeclaredConstructor().newInstance()
        AssetManager::class.java.getMethod("addAssetPath", String::class.java).invoke(assets, file.absolutePath)
        Resources(assets, context.resources.displayMetrics, context.resources.configuration)
    }.onFailure { warnLog("[CloudStream] Could not attach plugin resources: $it") }.getOrNull()
}

internal class PluginLoadException(cause: Throwable) :
    Exception(cause.message ?: cause.javaClass.simpleName, cause)
