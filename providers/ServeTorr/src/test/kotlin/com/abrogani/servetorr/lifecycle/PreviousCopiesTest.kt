package com.abrogani.servetorr.lifecycle

import android.content.Context
import android.content.ContextWrapper
import com.flixclusive.core.util.log.LogRule
import com.flixclusive.model.provider.ProviderManifest
import com.flixclusive.provider.ProviderPlugin
import com.google.gson.Gson
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import strikt.api.expectThat
import strikt.assertions.containsExactly
import strikt.assertions.isEmpty
import strikt.assertions.isEqualTo
import strikt.assertions.isFalse
import strikt.assertions.isNull
import strikt.assertions.isSameInstanceAs
import strikt.assertions.isTrue

class PreviousCopiesTest {
    @get:Rule
    val logRule = LogRule()

    private class Copy(private val onUnloaded: suspend () -> Unit = {}) : ProviderPlugin() {
        var unloads = 0

        override suspend fun onUnload(context: Context) {
            unloads++
            onUnloaded()
        }
    }

    private class OtherProvider : ProviderPlugin()

    private val properties = HashMap<Any, Any>()
    private val context: Context = ContextWrapper(null)

    @Test
    fun `finds the copy a same-id update is about to replace`() {
        val old = Copy()

        expectThat(PreviousCopies.claim(Copy(), listOf(OtherProvider(), old), properties)).containsExactly(old)
    }

    @Test
    fun `finds a copy the host already dropped from its registry`() {
        val old = Copy()
        PreviousCopies.claim(old, emptyList(), properties)

        expectThat(PreviousCopies.claim(Copy(), emptyList(), properties)).containsExactly(old)
    }

    @Test
    fun `lists a copy found both ways once`() {
        val old = Copy()
        PreviousCopies.claim(old, emptyList(), properties)

        expectThat(PreviousCopies.claim(Copy(), listOf(old), properties)).containsExactly(old)
    }

    @Test
    fun `finds nothing on a first load or without a registry`() {
        expectThat(PreviousCopies.claim(Copy(), listOf(OtherProvider()), properties)).isEmpty()
        properties.clear()
        expectThat(PreviousCopies.claim(Copy(), null, properties)).isEmpty()
    }

    @Test
    fun `a released copy isn't unloaded again`() {
        val old = Copy()
        PreviousCopies.claim(old, emptyList(), properties)
        PreviousCopies.release(old, properties)

        expectThat(properties.values.firstOrNull()).isNull()
        expectThat(PreviousCopies.claim(Copy(), emptyList(), properties)).isEmpty()
    }

    @Test
    fun `releasing the old copy keeps the new one claimed`() {
        val old = Copy()
        val new = Copy()
        PreviousCopies.claim(old, emptyList(), properties)
        PreviousCopies.claim(new, emptyList(), properties)
        PreviousCopies.release(old, properties)

        expectThat(properties.values.single()).isSameInstanceAs(new)
    }

    @Test
    fun `only a copy with the same provider id is replaced`() {
        val release = Copy().withId("servetorr")
        val debug = Copy().withId("servetorr-debug")

        expectThat(PreviousCopies.isReplacedBy(release, Copy().withId("servetorr"))).isTrue()
        expectThat(PreviousCopies.isReplacedBy(debug, Copy().withId("servetorr"))).isFalse()
        expectThat(PreviousCopies.isReplacedBy(Copy(), Copy().withId("servetorr"))).isTrue()
    }

    private fun Copy.withId(id: String) = apply {
        manifest = Gson().fromJson("""{"id":"$id"}""", ProviderManifest::class.java)
    }

    @Test
    fun `a failing or hanging copy doesn't stop the others from unloading`() = runBlocking<Unit> {
        val failing = Copy { throw NoSuchMethodError("old host api") }
        val hanging = Copy { awaitCancellation() }
        val healthy = Copy()

        PreviousCopies.unload(listOf(failing, hanging, healthy), context, timeoutMillis = 50)

        expectThat(listOf(failing, hanging, healthy).map { it.unloads }).isEqualTo(listOf(1, 1, 1))
    }
}
