package com.abrogani.lookmovie.extensions

import java.time.LocalDate
import java.time.ZoneOffset

private const val ISO_DATE_LENGTH = 10

/** Some titles only have a release year, so pin it to January 1st (UTC). */
internal fun Int.toReleaseDate(): Long = LocalDate.of(this, 1, 1).toMillis()

/** Parses the date of `2010-07-15` and `2010-07-15 00:00:00`. Returns null when it isn't one. */
internal fun String?.toDateMillis(): Long? =
    this?.take(ISO_DATE_LENGTH)?.let { runCatching { LocalDate.parse(it).toMillis() }.getOrNull() }

internal fun String?.orNullIfBlank(): String? = this?.trim()?.takeIf { it.isNotEmpty() }

private fun LocalDate.toMillis(): Long = atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
