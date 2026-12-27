package com.abrogani.cloudstream.feature

import com.flixclusive.model.provider.link.MediaLink
import com.flixclusive.model.provider.link.Stream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.CopyOnWriteArrayList

internal typealias LinkTask = suspend (emit: (MediaLink) -> Unit) -> Unit

internal class LinkCollector(
    private val scope: CoroutineScope,
    private val overallMs: Long = 60_000L,
    private val graceMs: Long = 15_000L,
    private val parallelism: Int = 6,
) {
    class Result(val links: Int, val streams: Int, val failures: List<Throwable>)

    suspend fun collect(
        first: LinkTask,
        fallback: suspend () -> List<LinkTask>,
        onLinkFound: (MediaLink) -> Unit,
    ): Result {
        val own = collect(listOf(first), onLinkFound)
        if (own.streams > 0) return own

        val others = collect(fallback(), onLinkFound)
        return Result(own.links + others.links, others.streams, own.failures + others.failures)
    }

    suspend fun collect(tasks: List<LinkTask>, onLinkFound: (MediaLink) -> Unit): Result {
        val lock = Any()
        val seen = HashSet<String>()
        var streams = 0
        var closed = false
        val firstStream = CompletableDeferred<Unit>()
        val failures = CopyOnWriteArrayList<Throwable>()
        val slots = Semaphore(parallelism)

        val emit: (MediaLink) -> Unit = { link ->
            synchronized(lock) {
                if (!closed && seen.add(link.url)) {
                    onLinkFound(link)
                    if (link is Stream) {
                        streams++
                        firstStream.complete(Unit)
                    }
                }
            }
        }

        val jobs = tasks.map { task ->
            scope.launch {
                slots.withPermit {
                    try {
                        task(emit)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Throwable) {
                        failures += e
                    }
                }
            }
        }

        try {
            withTimeoutOrNull(overallMs) {
                coroutineScope {
                    val all = async { jobs.joinAll() }
                    select {
                        all.onAwait { }
                        firstStream.onAwait { }
                    }
                    withTimeoutOrNull(graceMs) { all.await() }
                    coroutineContext.cancelChildren()
                }
            }
        } finally {
            synchronized(lock) { closed = true }
            jobs.forEach { it.cancel() }
        }

        return Result(seen.size, streams, failures)
    }
}
