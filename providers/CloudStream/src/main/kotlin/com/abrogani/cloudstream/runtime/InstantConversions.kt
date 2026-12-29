// Called only from the bundled kotlinx-datetime, which the build points here.
@file:Suppress("unused")

package com.abrogani.cloudstream.runtime

import kotlin.time.Instant
import java.time.Instant as JavaInstant

internal fun toKotlinInstant(instant: JavaInstant): Instant =
    Instant.fromEpochSeconds(instant.epochSecond, instant.nano)

internal fun toJavaInstant(instant: Instant): JavaInstant =
    JavaInstant.ofEpochSecond(instant.epochSeconds, instant.nanosecondsOfSecond.toLong())
