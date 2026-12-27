package com.abrogani.cloudstream

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.abrogani.cloudstream.TestEnvironment.Companion.streams
import com.abrogani.cloudstream.repo.RemotePlugin
import com.abrogani.cloudstream.repo.Repo
import com.flixclusive.model.media.PartialMedia
import com.flixclusive.model.provider.link.MediaLink
import com.flixclusive.model.provider.link.Stream
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.Collections
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class CloudStreamCompatTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val arguments = InstrumentationRegistry.getArguments()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val results = File(context.filesDir, "compat.jsonl")
    private val http = OkHttpClient.Builder().callTimeout(20, TimeUnit.SECONDS).build()

    private val targets = listOf(
        TestEnvironment.INCEPTION, TestEnvironment.JAWAN, TestEnvironment.BREAKING_BAD,
        TestEnvironment.SQUID_GAME, TestEnvironment.ONE_PIECE, TestEnvironment.SOLO_LEVELING,
    )

    @Test
    fun compat() = runBlocking {
        val names = arguments.getString("names")
        assumeTrue("Pass -e names all, or a comma separated list", names != null)

        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            Log.e(TAG, "UNCAUGHT on ${thread.name}", error)
        }

        val store = TestEnvironment(context, name = "index").store
        val repo = store.addRepo(TestEnvironment.REPO)
        val done = if (results.exists()) results.readLines().map { JSONObject(it).getString("plugin") } else emptyList()
        val plugins = store.listing(repo.url).plugins
            .filter { names == "all" || it.internalName in names!!.split(",") }
            .filter { it.internalName !in done }

        val gate = Semaphore(PARALLEL)
        plugins.map { plugin ->
            scope.async {
                gate.withPermit {
                    val report = JSONObject().put("plugin", plugin.internalName)
                    runCatching { check(repo, plugin, report) }.onFailure { report.put("fatal", describe(it)) }
                    synchronized(results) { results.appendText("$report\n") }
                    Log.i(TAG, "DONE $report")
                }
            }
        }.awaitAll()
        Log.i(TAG, "ALL DONE")
        Unit
    }

    private suspend fun check(repo: Repo, plugin: RemotePlugin, report: JSONObject) {
        val environment = TestEnvironment(context, name = plugin.internalName)
        environment.store.install(context, repo, plugin)
        val loaded = environment.store.loadEnabled(context).single().second
        report.put("apis", JSONArray(loaded.apis.map { it.name })).put("settings", loaded.openSettings != null)

        try {
            val own = JSONObject().also { report.put("own", it) }
            runCatching { own(environment, own) }.onFailure { own.put("error", describe(it)) }

            val matched = JSONArray().also { report.put("matched", it) }
            var working = 0
            for (target in targets) {
                if (working >= 2) break
                val item = JSONObject().put("target", target.label).also(matched::put)
                val begin = System.currentTimeMillis()
                runCatching { environment.crossMatched(target) }
                    .onSuccess { links(it, item) }
                    .onFailure { item.put("error", describe(it)) }
                item.put("ms", System.currentTimeMillis() - begin)
                if (item.optInt("streams") > 0) working++
            }
            environment.store.errors.value.values.firstOrNull()?.let { report.put("lastError", it) }
        } finally {
            environment.store.host.unloadAll()
            environment.directory.deleteRecursively()
        }
    }

    private suspend fun own(environment: TestEnvironment, report: JSONObject) {
        val catalogs = environment.catalog.getCatalogs()
        report.put("catalogs", catalogs.size)

        var items = emptyList<PartialMedia>()
        for (catalog in catalogs.take(3)) {
            runCatching { items = environment.catalog.getCatalogItems(catalog).results }
                .onFailure { report.put("catalogError", describe(it)) }
            if (items.isNotEmpty()) break
        }
        report.put("items", items.size)

        for (item in items.take(2)) {
            runCatching {
                val media = if (item.isMovie) environment.metadata.getMovie(item) else environment.metadata.getShow(item)
                report.put("type", media.type.name)
                val episode = (media as? com.flixclusive.model.media.Show)?.seasons?.firstNotNullOfOrNull { season ->
                    (season as com.flixclusive.model.media.common.tv.Season.Full).episodes.firstOrNull()
                }
                val found = Collections.synchronizedList(mutableListOf<MediaLink>())
                environment.links.getLinks(media, episode) { found += it }
                links(synchronized(found) { found.toList() }, report)
            }.onFailure { report.put("itemError", describe(it)) }
            if (report.optInt("streams") > 0) break
        }
    }

    private fun links(links: List<MediaLink>, report: JSONObject) {
        val streams = links.streams()
        report.put("streams", streams.size)
        report.put("subtitles", links.size - streams.size)
        report.put("magnets", streams.count { it.url.startsWith("magnet:") })
        report.put("probes", JSONArray(streams.filter { it.url.startsWith("http") }.take(3).map(::probe)))
    }

    private fun probe(link: Stream): String = runCatching {
        val request = Request.Builder().url(link.url).apply {
            link.customHeaders.orEmpty().forEach { (key, value) -> header(key, value) }
            header("Range", "bytes=0-1023")
        }.build()
        http.newCall(request).execute().use { "${it.code} ${it.header("Content-Type")}" }
    }.getOrElse { it.javaClass.simpleName }

    private fun describe(error: Throwable): String {
        val root = generateSequence(error) { it.cause }.take(10).last()
        return "${root.javaClass.name}: ${root.message?.take(200)}"
    }

    private companion object {
        const val TAG = "CloudStreamCompat"
        const val PARALLEL = 10
    }
}
