package com.abrogani.cloudstream

import com.abrogani.cloudstream.repo.InstalledPlugin
import com.abrogani.cloudstream.repo.PluginFiles
import com.abrogani.cloudstream.repo.PluginStore
import com.abrogani.cloudstream.repo.RemotePlugin
import com.abrogani.cloudstream.repo.RepoClient
import com.abrogani.cloudstream.repo.RepoUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RepoTest {
    @Test
    fun `normalizes every supported link form`() {
        val expected = "https://example.com/repo.json"
        listOf(
            " https://example.com/repo.json ",
            "cloudstreamrepo://example.com/repo.json",
            "cloudstreamrepo://https://example.com/repo.json",
            "https://cs.repo/?example.com/repo.json",
            "https://cs.repo/?https://example.com/repo.json",
        ).forEach { assertEquals(it, expected, RepoUrl.normalize(it)) }
    }

    @Test
    fun `rejects insecure links`() {
        assertNull(RepoUrl.normalize("http://example.com/repo.json"))
        assertNull(RepoUrl.normalize("cloudstreamrepo://http://example.com/repo.json"))
        assertNull(RepoUrl.shortlink("http://example.com/repo.json"))
    }

    @Test
    fun `recognizes short codes`() {
        assertEquals("https://cutt.ly/phisher", RepoUrl.shortlink("phisher"))
        assertEquals("https://py.md/phisher", RepoUrl.shortlink("!phisher"))
        assertTrue(RepoUrl.isDeadShortlink("https://cutt.ly/404"))
        assertFalse(RepoUrl.isDeadShortlink("https://example.com/repo.json"))
    }

    @Test
    fun `parses plugins and skips broken entries`() {
        val plugins = RepoClient.parsePlugins(
            """
            [
              {"url":"https://a/1.cs3","internalName":"A","name":"Aa","version":1,"status":1,"tvTypes":["Movie, TvSeries","Anime"],"unknown":5},
              {"url":"https://a/2.cs3","internalName":"A","name":"Aa","version":2,"status":0},
              {"url":"http://a/3.cs3","internalName":"Insecure","version":1},
              {"internalName":"NoUrl","version":1},
              {"url":"https://a/4.cs3","internalName":"Minimal","version":3,"language":null}
            ]
            """
        )

        assertEquals(listOf("A", "Minimal"), plugins.map { it.internalName })
        assertEquals(2, plugins[0].version)
        assertTrue(plugins[0].isDown)
        assertEquals("Minimal", plugins[1].name)
    }

    @Test
    fun `splits joined types`() {
        val plugin = remote(1).copy(tvTypes = listOf("Movie, TvSeries", "Anime"))
        assertEquals(listOf("Movie", "TvSeries", "Anime"), plugin.types)
    }

    @Test
    fun `plugin keys are safe file names and differ per repo`() {
        val key = PluginFiles.keyOf("https://a", "../../etc/pass wd")
        assertTrue(key, Regex("[A-Za-z0-9_-]+").matches(key))
        assertNotEquals(PluginFiles.keyOf("https://a", "X"), PluginFiles.keyOf("https://b", "X"))
    }

    @Test
    fun `updates only to newer working versions that did not fail before`() {
        val installed = InstalledPlugin(key = "k", repoUrl = "r", remote = remote(5))
        assertTrue(PluginStore.shouldUpdate(installed, remote(6)))
        assertFalse(PluginStore.shouldUpdate(installed, remote(5)))
        assertFalse(PluginStore.shouldUpdate(installed, remote(6).copy(status = 0)))
        assertFalse(PluginStore.shouldUpdate(installed.copy(badVersion = 6), remote(6)))
        assertTrue(PluginStore.shouldUpdate(installed.copy(badVersion = 6), remote(7)))
    }

    private fun remote(version: Int) =
        RemotePlugin(url = "https://a/x.cs3", internalName = "X", version = version)
}
