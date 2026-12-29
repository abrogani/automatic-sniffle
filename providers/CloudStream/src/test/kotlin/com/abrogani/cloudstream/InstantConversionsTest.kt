package com.abrogani.cloudstream

import com.abrogani.cloudstream.runtime.toJavaInstant
import com.abrogani.cloudstream.runtime.toKotlinInstant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import org.junit.Test
import strikt.api.expectThat
import strikt.assertions.contains
import strikt.assertions.isEqualTo
import kotlin.time.Instant

class InstantConversionsTest {
    @Test
    fun `instants survive a round trip, also before 1970`() {
        listOf("2024-05-01T10:20:30.123456789Z", "1969-12-31T23:59:59.5Z").map(Instant::parse).forEach {
            expectThat(toJavaInstant(it).toString()).isEqualTo(java.time.Instant.parse(it.toString()).toString())
            expectThat(toKotlinInstant(toJavaInstant(it))).isEqualTo(it)
        }
    }

    @Test
    fun `episode dates convert through the bundled datetime`() {
        expectThat(LocalDate(2024, 5, 1).atStartOfDayIn(TimeZone.UTC).toEpochMilliseconds())
            .isEqualTo(1714521600000)
    }

    @Test
    fun `the bundled datetime does not call the host's Instant conversions`() {
        val bytes = LocalDate::class.java.getResourceAsStream("TimeZoneKt__TimeZoneJvmKt.class")!!
            .use { it.readBytes().toString(Charsets.ISO_8859_1) }

        expectThat(bytes).not().contains("kotlin/time/jdk8/InstantConversionsJDK8Kt")
        expectThat(bytes).contains("com/abrogani/cloudstream/runtime/InstantConversionsKt")
    }
}
