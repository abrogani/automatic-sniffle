package com.abrogani.servetorr.notice

import com.abrogani.servetorr.engine.EngineStartPolicy
import com.abrogani.servetorr.engine.EngineState
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Test
import strikt.api.expectThat
import strikt.assertions.containsExactly
import strikt.assertions.isEmpty

class RestartNoticeTest {
    private val shown = mutableListOf<String>()
    private var now = 0L
    private val notice = RestartNotice(show = { shown += it }, clock = { now })

    private val versionChanged = EngineState.RestartRequired(EngineStartPolicy.VERSION_CHANGED_MESSAGE)

    @Test
    fun `tells the user once when an update needs a restart`() = runBlocking<Unit> {
        notice.watch(flowOf(EngineState.NotInstalled, EngineState.Installing(1, 2), versionChanged, versionChanged))

        expectThat(shown).containsExactly(RestartNotice.UPDATED)
    }

    @Test
    fun `stays quiet when no restart is needed`() = runBlocking<Unit> {
        notice.watch(flowOf(EngineState.NotInstalled, EngineState.Stopped, EngineState.Running(1), EngineState.Failed("x")))

        expectThat(shown).isEmpty()
    }

    @Test
    fun `leaves other restart reasons to the next link request`() = runBlocking<Unit> {
        notice.watch(flowOf(EngineState.RestartRequired(EngineStartPolicy.STOPPED_MESSAGE)))
        expectThat(shown).isEmpty()

        notice.onLinkRequested()
        expectThat(shown).containsExactly(RestartNotice.LINK_REQUESTED)
    }

    @Test
    fun `player retries don't stack toasts`() {
        repeat(3) { notice.onLinkRequested(); now += 5_000 }
        expectThat(shown).containsExactly(RestartNotice.LINK_REQUESTED)

        now += RestartNotice.REPEAT_AFTER_MILLIS
        notice.onLinkRequested()
        expectThat(shown).containsExactly(RestartNotice.LINK_REQUESTED, RestartNotice.LINK_REQUESTED)
    }
}
