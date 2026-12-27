package com.abrogani.cloudstream

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.abrogani.cloudstream.TestEnvironment.Companion.streams
import com.abrogani.cloudstream.repo.PluginStore
import com.lagradost.cloudstream3.APIHolder
import com.lagradost.cloudstream3.utils.extractorApis
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(AndroidJUnit4::class)
class CloudStreamFlowTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    private val client = OkHttpClient.Builder().addInterceptor { chain ->
        val request = chain.request()
        val body = when (request.url.encodedPath) {
            "/broken.cs3" -> brokenPlugin()
            "/garbage.cs3" -> "not a plugin".toByteArray()
            else -> return@addInterceptor chain.proceed(request)
        }
        Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
            .body(body.toResponseBody("application/octet-stream".toMediaType())).build()
    }.build()

    @Test
    fun badDownloadsAreRejectedAndBrokenUpdatesRollBack() = runBlocking {
        val environment = TestEnvironment(context, client)
        val store = environment.store
        val repo = store.addRepo(TestEnvironment.REPO)
        val remote = store.listing(repo.url).plugins.first { it.internalName == "KisskhProvider" }

        listOf(
            remote.copy(fileHash = "sha256-00"),
            remote.copy(url = "https://test.invalid/garbage.cs3", fileHash = null),
            remote.copy(url = "https://test.invalid/broken.cs3", fileHash = null),
        ).forEach { bad ->
            try {
                store.install(context, repo, bad)
                fail("Installed a bad plugin: $bad")
            } catch (_: Exception) {
            }
            assertTrue(store.plugins().isEmpty())
        }

        store.install(context, repo, remote)
        val installed = store.plugins().single()
        val broken = remote.copy(url = "https://test.invalid/broken.cs3", fileHash = null, version = remote.version + 1)

        assertEquals(PluginStore.UpdateResult.RolledBack, store.update(context, installed, broken))
        val kept = store.plugins().single()
        assertEquals(remote.version, kept.version)
        assertEquals(broken.version, kept.badVersion)
        assertTrue(store.load(context, kept.key).apis.isNotEmpty())

        store.host.unloadAll()
        assertTrue(store.load(context, kept.key).apis.isNotEmpty())

        store.host.unloadAll()
        environment.directory.resolve("plugins").deleteRecursively()
        assertTrue("Missing files are downloaded again", store.load(context, kept.key).apis.isNotEmpty())
        store.host.unloadAll()
    }

    @Test
    fun pluginsWorkTogetherAndUnloadCleanly() = runBlocking {
        val environment = TestEnvironment(context)
        val store = environment.store
        val apisBefore = APIHolder.allProviders.toList().toSet()
        val extractorsBefore = extractorApis.toList().size
        val repo = store.addRepo(TestEnvironment.REPO)
        val remotes = store.listing(repo.url).plugins
        listOf("FourKHDHub", "MovieBlast", "AniKoto").forEach { name ->
            store.install(context, repo, remotes.first { it.internalName == name })
        }

        assertEquals(3, store.loadEnabled(context).size)
        assertTrue(environment.catalog.getCatalogs().isNotEmpty())
        assertTrue(environment.search.search("love").results.isNotEmpty())

        store.removeRepo(repo)
        assertTrue(store.plugins().isEmpty())
        assertEquals(apisBefore, APIHolder.allProviders.toList().toSet())
        assertEquals(extractorsBefore, extractorApis.toList().size)
        assertTrue(environment.directory.resolve("plugins").walk().none { it.isFile })
    }

    @Test
    fun crossMatchesMoviesShowsAndAnime() = runBlocking {
        val environment = TestEnvironment(context)
        val store = environment.store
        val repo = store.addRepo(TestEnvironment.REPO)
        val remotes = store.listing(repo.url).plugins
        listOf("FourKHDHub", "MovieBlast", "AniKoto", "Anilight").forEach { name ->
            store.install(context, repo, remotes.first { it.internalName == name })
        }

        listOf(TestEnvironment.INCEPTION, TestEnvironment.BREAKING_BAD, TestEnvironment.SOLO_LEVELING).forEach { target ->
            val begin = System.currentTimeMillis()
            val links = environment.crossMatched(target)
            val took = System.currentTimeMillis() - begin
            println("${target.label}: ${links.streams().size} streams in $took ms: ${links.map { it.name }.take(4)}")
            assertTrue("${target.label} found nothing", links.streams().isNotEmpty())
            assertTrue("${target.label} took $took ms", took < 65_000)
        }
        assertNotNull(store.plugins())
        store.host.unloadAll()
    }

    private fun brokenPlugin(): ByteArray = ByteArrayOutputStream().also { bytes ->
        ZipOutputStream(bytes).use { zip ->
            zip.putNextEntry(ZipEntry("manifest.json"))
            zip.write("""{"pluginClassName":"does.not.Exist","version":99}""".toByteArray())
            zip.closeEntry()
        }
    }.toByteArray()
}
