package com.abrogani.cloudstream

import android.content.Context
import android.util.Log
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.abrogani.cloudstream.repo.PluginFiles
import com.abrogani.cloudstream.repo.PluginStore
import com.abrogani.cloudstream.repo.PluginStore.UpdateResult
import com.abrogani.cloudstream.repo.RemotePlugin
import com.abrogani.cloudstream.repo.Repo
import com.abrogani.cloudstream.repo.RepoClient
import com.abrogani.cloudstream.runtime.LoadedPlugin
import com.abrogani.cloudstream.runtime.PluginHost
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class PluginStoreTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val context = mockk<Context>(relaxed = true)
    private val job = Job()
    private val web = ConcurrentHashMap<String, ByteArray>()
    private val running = ConcurrentHashMap<String, LoadedPlugin>()
    private var onReload: suspend (String) -> Unit = {}
    private lateinit var directory: File
    private lateinit var store: PluginStore

    @Before
    fun setUp() {
        mockkStatic(Log::class)
        every { Log.e(any(), any()) } returns 0
        every { Log.w(any(), any<String>()) } returns 0
        directory = folder.newFolder("plugins")
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val body = web[chain.request().url.toString()]
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                .code(if (body == null) 404 else 200).message("")
                .body((body ?: ByteArray(0)).toResponseBody()).build()
        }.build()
        val host = mockk<PluginHost>()
        every { host.get(any()) } answers { running[firstArg()] }
        coEvery { host.load(any(), any()) } coAnswers { start(secondArg()) }
        coEvery { host.reload(any(), any()) } coAnswers { onReload(secondArg()); start(secondArg()) }
        coEvery { host.unload(any()) } coAnswers { running.remove(firstArg<String>()); Unit }

        val settings = PreferenceDataStoreFactory.create(scope = CoroutineScope(Dispatchers.IO + job)) {
            File(folder.root, "test.preferences_pb")
        }
        store = PluginStore(settings, RepoClient(client), PluginFiles(client, directory), host)
    }

    @After
    fun tearDown() {
        job.cancel()
        unmockkStatic(Log::class)
    }

    private fun start(key: String) = mockk<LoadedPlugin>().also { running[key] = it }

    private fun publish(name: String, version: Int, repo: String = "one", hashed: Boolean = false): RemotePlugin {
        val url = "https://$repo/$name.cs3"
        val bytes = ByteArrayOutputStream().also { out ->
            ZipOutputStream(out).use {
                it.putNextEntry(ZipEntry("manifest.json"))
                it.write("""{"pluginClassName":"a.B","version":$version,"name":"$name"}""".toByteArray())
            }
        }.toByteArray()
        web[url] = bytes
        val hash = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        return RemotePlugin(url, name, version, fileHash = "sha256-$hash".takeIf { hashed })
    }

    private fun list(vararg plugins: RemotePlugin, repo: String = "one") {
        web["https://$repo/repo.json"] = plugins.joinToString(",", "[", "]") {
            """{"url":"${it.url}","internalName":"${it.internalName}","version":${it.version}""" +
                (it.fileHash?.let { hash -> ""","fileHash":"$hash"""" } ?: "") + "}"
        }.toByteArray()
    }

    private suspend fun addRepo(vararg plugins: RemotePlugin, repo: String = "one"): Repo {
        list(*plugins, repo = repo)
        return store.addRepo("https://$repo/repo.json")
    }

    private suspend fun failure(block: suspend () -> Unit): String {
        try {
            block()
        } catch (e: Exception) {
            return e.message.orEmpty()
        }
        fail("Should have failed")
        return ""
    }

    private fun files() = directory.walk().filter { it.isFile }.map { it.name }.toList()

    private fun test(block: suspend CoroutineScope.() -> Unit) = runBlocking { withTimeout(20_000) { block() } }

    @Test
    fun `removing a repo removes only its own plugins`() = test {
        val a = publish("A", 1)
        val b = publish("B", 1, repo = "two")
        val first = addRepo(a)
        val second = addRepo(b, repo = "two")
        store.install(context, first, a)
        store.install(context, second, b)

        store.removeRepo(first)

        assertEquals(listOf("B"), store.plugins().map { it.name })
        assertEquals(listOf(second), store.repos())
        assertEquals(1, running.size)
        assertTrue(files().single().startsWith("B-"))
    }

    @Test
    fun `removing a repo during an install leaves nothing behind`() = test {
        val a = publish("A", 1)
        val repo = addRepo(a)
        val started = CompletableDeferred<Unit>()
        val proceed = CompletableDeferred<Unit>()
        onReload = { started.complete(Unit); proceed.await() }

        val install = async { store.install(context, repo, a) }
        started.await()
        val removal = launch { store.removeRepo(repo) }
        yield()
        proceed.complete(Unit)
        install.await()
        removal.join()

        assertTrue(store.plugins().isEmpty() && store.repos().isEmpty() && running.isEmpty() && files().isEmpty())
        assertTrue(failure { store.install(context, repo, a) }.contains("was removed"))
    }

    @Test
    fun `a cancelled install leaves nothing behind`() = test {
        val a = publish("A", 1)
        val repo = addRepo(a)
        val started = CompletableDeferred<Unit>()
        onReload = { running[it] = mockk(); started.complete(Unit); CompletableDeferred<Unit>().await() }

        val install = launch { store.install(context, repo, a) }
        started.await()
        install.cancelAndJoin()

        assertTrue(store.plugins().isEmpty() && running.isEmpty() && files().isEmpty())
    }

    @Test
    fun `an update never brings back a removed plugin`() = test {
        val a = publish("A", 1)
        val repo = addRepo(a)
        store.install(context, repo, a)
        val stale = store.plugins().single()
        store.remove(stale.key)

        assertEquals(UpdateResult.Skipped, store.update(context, stale, publish("A", 2)))
        assertTrue(running.isEmpty() && files().isEmpty())
    }

    @Test
    fun `a broken update goes back to the old version, even when that file is gone`() = test {
        val a = publish("A", 1)
        val repo = addRepo(a)
        store.install(context, repo, a)
        val plugin = store.plugins().single()
        onReload = { if (files().any { name -> name.endsWith(".previous") }) error("broken") }

        assertEquals(UpdateResult.RolledBack, store.update(context, plugin, publish("A", 2)))
        assertEquals(1, store.plugins().single().version)
        assertEquals(2, store.plugins().single().badVersion)

        directory.listFiles()!!.forEach { it.delete() }
        onReload = { error("broken") }
        assertEquals(UpdateResult.RolledBack, store.update(context, plugin, publish("A", 3)))
    }

    @Test
    fun `updating a plugin that is off tests it and keeps it off`() = test {
        val a = publish("A", 1)
        val repo = addRepo(a)
        store.install(context, repo, a)
        val key = store.plugins().single().key
        store.setEnabled(key, false)

        assertEquals(UpdateResult.Updated, store.update(context, store.plugins().single(), publish("A", 2)))
        assertFalse(store.plugins().single().enabled)
        assertTrue(running.isEmpty())
    }

    @Test
    fun `plugins keep working when their repo is gone`() = test {
        val a = publish("A", 1)
        val repo = addRepo(a)
        store.install(context, repo, a)
        web.clear()

        assertNull("Unreachable repos must not count as checked", store.updateAll(context))
        assertEquals(1, store.loadEnabled(context).size)
    }

    @Test
    fun `a lost file is downloaded again, using the newer version if the old one was replaced`() = test {
        val a = publish("A", 1, hashed = true)
        val repo = addRepo(a)
        store.install(context, repo, a)
        val key = store.plugins().single().key
        list(publish("A", 2, hashed = true))
        running.clear()
        directory.listFiles()!!.forEach { it.delete() }

        store.load(context, key)

        assertEquals(2, store.plugins().single().version)
        assertEquals(listOf("$key.cs3"), files())
    }

    @Test
    fun `turning a plugin off while it loads keeps it off`() = test {
        val a = publish("A", 1)
        store.install(context, addRepo(a), a)
        val key = store.plugins().single().key
        onReload = { store.setEnabled(key, false) }

        store.reload(context, key)

        assertTrue(running.isEmpty())
    }

    @Test
    fun `the same repo or plugin is not added twice`() = test {
        val a = publish("A", 1)
        val repo = addRepo(a, repo = "raw.x/u/r/builds")
        list(a, repo = "raw.x/u/r/refs/heads/builds")
        assertTrue(failure { store.addRepo("https://raw.x/u/r/refs/heads/builds/repo.json") }.contains("already added"))

        val mirror = addRepo(a, repo = "two")
        store.install(context, repo, a)
        store.install(context, repo, a)
        assertTrue(failure { store.install(context, mirror, a) }.contains("already installed"))
        assertEquals(1, store.plugins().size)
    }

    @Test
    fun `saved titles find their plugin after it moved to another repo`() = test {
        val a = publish("A", 1)
        store.install(context, addRepo(a), a)

        assertEquals("A", store.resolve(PluginFiles.keyOf("https://old/repo.json", "A")).name)
        assertTrue(failure { store.resolve("Gone-12345678") }.startsWith("Gone isn't installed"))
    }

    @Test
    fun `leftover files are deleted and installed ones kept`() = test {
        val a = publish("A", 1)
        store.install(context, addRepo(a), a)
        val key = store.plugins().single().key
        File(directory, "oat").mkdirs()
        listOf("Old-1.cs3", "Old-1.tmp", "$key.cs3.previous", "oat/Old-1.cs3.prof").forEach { File(directory, it).writeText("x") }

        store.deleteLeftovers()

        assertEquals(setOf("$key.cs3", "$key.cs3.previous"), files().toSet())
    }

    @Test
    fun `names in other scripts get their own keys`() {
        val repo = "https://one/repo.json"
        assertEquals(2, setOf(PluginFiles.keyOf(repo, "影视"), PluginFiles.keyOf(repo, "动漫")).size)
        assertEquals(2, setOf(PluginFiles.keyOf(repo, "A B"), PluginFiles.keyOf(repo, "A_B")).size)
    }
}
