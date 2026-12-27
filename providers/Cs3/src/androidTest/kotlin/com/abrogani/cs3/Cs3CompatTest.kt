package com.abrogani.streamplay

import android.content.Context
import android.content.res.AssetManager
import android.content.res.Resources
import android.util.Log
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.abrogani.streamplay.loader.Cs3PluginLoader
import com.lagradost.cloudstream3.APIHolder
import com.lagradost.cloudstream3.AnimeLoadResponse
import com.lagradost.cloudstream3.Episode
import com.lagradost.cloudstream3.LiveStreamLoadResponse
import com.lagradost.cloudstream3.LoadResponse
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.MainPageRequest
import com.lagradost.cloudstream3.MovieLoadResponse
import com.lagradost.cloudstream3.SearchResponse
import com.lagradost.cloudstream3.TorrentLoadResponse
import com.lagradost.cloudstream3.TvSeriesLoadResponse
import com.lagradost.cloudstream3.TvType
import com.lagradost.cloudstream3.app
import com.lagradost.cloudstream3.plugins.BasePlugin
import com.lagradost.cloudstream3.plugins.Plugin
import com.lagradost.cloudstream3.utils.ExtractorLink
import dalvik.system.DexClassLoader
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.Collections
import java.util.UUID
import java.util.concurrent.TimeUnit
import java.util.zip.ZipFile

@RunWith(AndroidJUnit4::class)
class Cs3CompatTest {
    private class Target(val title: String, val year: Int, val kind: Kind)

    private enum class Kind { Movie, Series, Anime }

    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val args = InstrumentationRegistry.getArguments()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val dir = File(context.filesDir, "compat").apply { mkdirs() }
    private val results = File(dir, "results.jsonl")
    private val started = File(dir, "started.txt")
    private val http = OkHttpClient.Builder()
        .callTimeout(20, TimeUnit.SECONDS)
        .build()

    private val targets = listOf(
        Target("Inception", 2010, Kind.Movie),
        Target("Jawan", 2023, Kind.Movie),
        Target("Breaking Bad", 2008, Kind.Series),
        Target("Squid Game", 2021, Kind.Series),
        Target("One Piece", 1999, Kind.Anime),
        Target("Solo Leveling", 2024, Kind.Anime),
    )

    @Test
    fun compat() = runBlocking {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            Log.e(TAG, "UNCAUGHT on ${thread.name}", error)
            if (thread.name == "main") previous?.uncaughtException(thread, error)
        }

        val settings = PreferenceDataStoreFactory.create {
            File(context.cacheDir, "compat-${UUID.randomUUID()}.preferences_pb")
        }
        Cs3PluginLoader(OkHttpClient(), settings).load(context)

        Class.forName("com.lagradost.api.ContextHelper_androidKt")
            .getMethod("setContext", Any::class.java)
            .invoke(null, context)

        app.baseClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                try {
                    chain.proceed(chain.request())
                } catch (e: IOException) {
                    throw e
                } catch (e: Throwable) {
                    throw IOException(e)
                }
            }
            .addNetworkInterceptor { chain ->
                val url = chain.request().url
                if (!url.isHttps) Log.i(TAG, "CLEARTEXT ${url.host}")
                chain.proceed(chain.request())
            }
            .build()

        val only = args.getString("names")?.split(",")?.toSet()
        val done = if (started.exists()) started.readLines().toSet() else emptySet()
        val index = JSONArray(fetch(INDEX))
        val entries = (0 until index.length()).map { index.getJSONObject(it) }
            .filter { only == null || it.getString("internalName") in only }
            .filter { it.getString("internalName") !in done }

        val gate = Semaphore(PARALLEL)
        entries.map { entry ->
            scope.async {
                gate.withPermit {
                    val name = entry.getString("internalName")
                    append(started, name)
                    val report = JSONObject().put("plugin", name)
                    try {
                        check(entry, report)
                    } catch (e: Throwable) {
                        report.put("fatal", describe(e))
                    }
                    append(results, report.toString())
                    Log.i(TAG, "DONE $name")
                }
            }
        }.awaitAll()
        Log.i(TAG, "ALL DONE")
        Unit
    }

    private suspend fun check(entry: JSONObject, report: JSONObject) {
        val name = entry.getString("internalName")
        report.put("language", entry.optString("language"))
        report.put("types", entry.optJSONArray("tvTypes"))

        val file = download(entry)
        val manifest = ZipFile(file).use { zip ->
            JSONObject(zip.getInputStream(zip.getEntry("manifest.json")).bufferedReader().readText())
        }
        val classLoader = DexClassLoader(file.absolutePath, null, null, javaClass.classLoader)

        val load = step(report, "pluginLoad", 30) {
            val plugin = Class.forName(manifest.getString("pluginClassName"), true, classLoader)
                .getDeclaredConstructor()
                .newInstance() as BasePlugin
            plugin.filename = file.absolutePath
            if (plugin is Plugin) {
                if (manifest.optBoolean("requiresResources")) plugin.resources = resources(file)
                plugin.load(context)
                report.put("hasSettings", plugin.openSettings != null)
            } else {
                report.put("basePluginOnly", true)
                plugin.load()
            }
        }
        val apis = APIHolder.allProviders.toList().filter { it.javaClass.classLoader === classLoader }
        report.put("apis", JSONArray(apis.map { it.name }))
        if (load == null && apis.isEmpty()) return

        val apiReports = JSONArray()
        report.put("apiReports", apiReports)
        apis.take(MAX_APIS).forEach { api ->
            val item = JSONObject().put("api", api.name).put("url", api.mainUrl)
            apiReports.put(item)
            item.put("browse", browse(api))
            item.put("match", match(api))
        }
        Log.i(TAG, "$name $report")
    }

    private suspend fun browse(api: MainAPI): JSONObject {
        val report = JSONObject()
        if (!api.hasMainPage) return report.put("skipped", "no main page")

        val items = mutableListOf<SearchResponse>()
        for (page in api.mainPage.take(3)) {
            val home = step(report, "home", 30) {
                api.getMainPage(1, MainPageRequest(page.name, page.data, page.horizontalImages))
            }
            items += home?.items.orEmpty().flatMap { it.list }
            if (items.isNotEmpty()) break
        }
        report.put("items", items.size)

        for (item in items.take(2)) {
            report.put("title", item.name)
            val media = step(report, "load", 30) { api.load(item.url) } ?: continue
            report.put("mediaType", media.javaClass.simpleName)
            val data = firstData(media) ?: continue
            links(api, data, report)
            if (report.optInt("links") > 0) break
        }
        return report
    }

    private suspend fun match(api: MainAPI): JSONArray {
        val types = api.supportedTypes
        val kinds = buildSet {
            if (TvType.Movie in types) add(Kind.Movie)
            if (TvType.TvSeries in types || TvType.AsianDrama in types) add(Kind.Series)
            if (TvType.Anime in types || TvType.AnimeMovie in types) add(Kind.Anime)
        }
        val reports = JSONArray()
        for (target in targets.filter { it.kind in kinds }.take(4)) {
            val report = JSONObject().put("target", target.title)
            reports.put(report)

            val found = step(report, "search", 30) { api.search(target.title, 1) }?.items.orEmpty()
            report.put("results", found.size)
            report.put("sample", JSONArray(found.take(3).map { it.name }))

            val exact = found.firstOrNull { normalize(it.name) == normalize(target.title) }
            val pick = exact ?: found.firstOrNull { normalize(it.name).startsWith(normalize(target.title) + " ") } ?: continue
            report.put("matched", if (exact != null) "exact" else "loose").put("picked", pick.name)

            val media = step(report, "load", 30) { api.load(pick.url) } ?: continue
            report.put("year", media.year ?: JSONObject.NULL)
            report.put("yearOk", media.year?.let { kotlin.math.abs(it - target.year) <= 1 } ?: JSONObject.NULL)
            report.put("ids", JSONObject(media.syncData as Map<*, *>))
            report.put("mediaType", media.javaClass.simpleName)

            val data = when (target.kind) {
                Kind.Movie -> firstData(media)
                else -> episodes(media).let { list ->
                    list.firstOrNull { (it.season ?: 1) == 1 && it.episode == 1 }?.data
                        ?.also { report.put("episodeFound", true) }
                }
            }
            if (data == null) {
                report.put("noData", true)
                continue
            }
            links(api, data, report)
            if (report.optInt("links") > 0 && reports.length() >= 2) break
        }
        return reports
    }

    private suspend fun links(api: MainAPI, data: String, report: JSONObject) {
        val links = Collections.synchronizedList(mutableListOf<ExtractorLink>())
        val subtitles = Collections.synchronizedList(mutableListOf<String>())
        step(report, "loadLinks", 60) {
            api.loadLinks(data, false, { subtitles.add(it.lang) }, { links.add(it) })
        }
        val snapshot = synchronized(links) { links.toList() }
        report.put("links", snapshot.size)
        report.put("subtitles", subtitles.size)
        report.put("linkTypes", JSONArray(snapshot.map { it.type.name }.distinct()))
        report.put("linkClasses", JSONArray(snapshot.map { it.javaClass.simpleName }.distinct()))
        report.put("cleartextLinks", snapshot.count { it.url.startsWith("http://") })
        val direct = snapshot.filter { it.url.startsWith("http") }.take(3)
        report.put("probes", JSONArray(direct.map { probe(it) }))
    }

    private suspend fun probe(link: ExtractorLink): String = runCatching {
        withTimeout(25_000) {
            scope.async {
                val request = Request.Builder().url(link.url).apply {
                    link.getAllHeaders().forEach { (key, value) -> header(key, value) }
                    header("Range", "bytes=0-1023")
                }.build()
                http.newCall(request).execute().use { "${it.code} ${it.header("Content-Type")}" }
            }.await()
        }
    }.getOrElse { it.javaClass.simpleName }

    private fun episodes(media: LoadResponse): List<Episode> = when (media) {
        is TvSeriesLoadResponse -> media.episodes
        is AnimeLoadResponse -> media.episodes.values.flatten()
        else -> emptyList()
    }

    private fun firstData(media: LoadResponse): String? = when (media) {
        is MovieLoadResponse -> media.dataUrl
        is LiveStreamLoadResponse -> media.dataUrl
        is TorrentLoadResponse -> media.magnet ?: media.torrent
        else -> episodes(media).firstOrNull()?.data
    }

    private suspend fun <T> step(report: JSONObject, name: String, seconds: Long, block: suspend () -> T): T? {
        val begin = System.currentTimeMillis()
        return try {
            withTimeout(seconds * 1000) { scope.async { block() }.await() }
                .also { report.put(name, if (it == null) "null" else "ok") }
        } catch (e: Throwable) {
            report.put(name, describe(e))
            null
        } finally {
            report.put("${name}Ms", System.currentTimeMillis() - begin)
        }
    }

    private fun describe(e: Throwable): String {
        val root = generateSequence(e) { it.cause }.take(10).last()
        val at = root.stackTrace.firstOrNull()?.toString().orEmpty()
        return "${root.javaClass.name}: ${root.message?.take(200)} @ $at"
    }

    private fun normalize(title: String) = title.lowercase()
        .replace(Regex("[^\\p{L}\\p{N}]+"), " ")
        .trim()

    private fun fetch(url: String): String =
        http.newCall(Request.Builder().url(url).build()).execute().use { it.body.string() }

    private fun download(entry: JSONObject): File {
        val bytes = http.newCall(Request.Builder().url(entry.getString("url")).build()).execute()
            .use { it.body.bytes() }
        val hash = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        check("sha256-$hash" == entry.getString("fileHash")) { "hash mismatch" }

        return File(dir, "${entry.getString("internalName")}.cs3").apply {
            setWritable(true)
            delete()
            writeBytes(bytes)
            setReadOnly()
        }
    }

    @Suppress("DEPRECATION")
    private fun resources(file: File): Resources {
        val assets = AssetManager::class.java.getDeclaredConstructor().newInstance()
        AssetManager::class.java.getMethod("addAssetPath", String::class.java).invoke(assets, file.absolutePath)
        return Resources(assets, context.resources.displayMetrics, context.resources.configuration)
    }

    private fun append(file: File, line: String) = synchronized(this) { file.appendText(line + "\n") }

    private companion object {
        const val TAG = "Cs3Compat"
        const val INDEX = "https://raw.githubusercontent.com/phisher98/cloudstream-extensions-phisher/builds/plugins.json"
        const val PARALLEL = 10
        const val MAX_APIS = 3
    }
}
