package com.abrogani.cloudstream

import com.abrogani.cloudstream.feature.LinkCollector
import com.abrogani.cloudstream.feature.LinkTask
import com.flixclusive.model.provider.link.MediaLink
import com.flixclusive.model.provider.link.Stream
import com.flixclusive.model.provider.link.Subtitle
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LinkCollectorTest {
    private fun stream(url: String) = Stream(name = url, url = url)

    private suspend fun TestScope.collect(vararg tasks: LinkTask): Pair<List<String>, LinkCollector.Result> {
        val links = mutableListOf<MediaLink>()
        val result = LinkCollector(backgroundScope).collect(tasks.toList()) { links += it }
        return links.map { it.url } to result
    }

    @Test
    fun `returns as soon as everything is done`() = runTest {
        val (links, _) = collect({ emit -> delay(2_000); emit(stream("a")) }, { delay(5_000) })
        assertEquals(listOf("a"), links)
        assertEquals(5_000, currentTime)
    }

    @Test
    fun `waits only a while after the first stream`() = runTest {
        val (links, _) = collect(
            { emit -> delay(10_000); emit(stream("a")) },
            { emit -> delay(20_000); emit(stream("b")) },
            { emit -> delay(40_000); emit(stream("late")) },
        )
        assertEquals(listOf("a", "b"), links)
        assertEquals(25_000, currentTime)
    }

    @Test
    fun `subtitles alone do not end the search`() = runTest {
        val (links, _) = collect(
            { emit -> emit(Subtitle(language = "en", url = "sub")) },
            { emit -> delay(30_000); emit(stream("a")) },
        )
        assertEquals(listOf("sub", "a"), links)
    }

    @Test
    fun `gives up after the overall limit`() = runTest {
        collect({ awaitCancellation() })
        assertEquals(60_000, currentTime)
    }

    @Test
    fun `one failing plugin does not affect the others`() = runTest {
        val (links, result) = collect(
            { throw NoSuchMethodError("missing") },
            { emit -> delay(1_000); emit(stream("a")); emit(stream("a")) },
        )
        assertEquals(listOf("a"), links)
        assertEquals(1, result.failures.size)
    }

    private suspend fun TestScope.withFallback(first: LinkTask, vararg others: LinkTask): Pair<List<String>, Int> {
        val links = mutableListOf<MediaLink>()
        var asked = 0
        LinkCollector(backgroundScope).collect(first, { asked++; others.toList() }) { links += it }
        return links.map { it.url } to asked
    }

    @Test
    fun `other plugins are asked only when the first has no stream`() = runTest {
        val other: LinkTask = { emit -> emit(stream("other")) }

        assertEquals(listOf("own") to 0, withFallback({ emit -> emit(stream("own")) }, other))
        assertEquals(listOf("other") to 1, withFallback({ }, other))
        assertEquals(listOf("other") to 1, withFallback({ throw IllegalStateException("plugin removed") }, other))
        assertEquals(
            listOf("sub", "other") to 1,
            withFallback({ emit -> emit(Subtitle(language = "en", url = "sub")) }, other),
        )
    }

    @Test
    fun `no tasks finishes at once`() = runTest {
        val (links, _) = collect()
        assertEquals(emptyList<String>(), links)
        assertEquals(0, currentTime)
    }

    @Test
    fun `runs six at a time`() = runTest {
        collect(*Array(12) { { _: (MediaLink) -> Unit -> delay(1_000) } })
        assertEquals(2_000, currentTime)
    }
}
