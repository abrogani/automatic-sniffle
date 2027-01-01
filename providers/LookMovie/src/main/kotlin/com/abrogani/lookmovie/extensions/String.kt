package com.abrogani.lookmovie.extensions

import java.text.Normalizer
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

private const val ISO_DATE_LENGTH = 10
private val COMBINING_MARKS = Regex("\\p{Mn}+")
private val NON_ALPHANUMERIC = Regex("[^\\p{L}\\p{N}]+")

/** Some titles only have a release year, so pin it to January 1st (UTC). */
internal fun Int.toReleaseDate(): Long = LocalDate.of(this, 1, 1).toMillis()

/** Parses the date of `2010-07-15` and `2010-07-15 00:00:00`. Returns null when it isn't one. */
internal fun String?.toDateMillis(): Long? =
    this?.take(ISO_DATE_LENGTH)?.let { runCatching { LocalDate.parse(it).toMillis() }.getOrNull() }

internal fun String?.orNullIfBlank(): String? = this?.trim()?.takeIf { it.isNotEmpty() }

internal fun String.withScheme(): String = if (startsWith("//")) "https:$this" else this

internal fun Long.toYear(): Int = Instant.ofEpochMilli(this).atZone(ZoneOffset.UTC).year

/** Ignores case, accents and punctuation. */
internal fun String.normalizedTitle(): String =
    Normalizer.normalize(this, Normalizer.Form.NFD)
        .replace(COMBINING_MARKS, "")
        .lowercase()
        .replace(NON_ALPHANUMERIC, " ")
        .trim()

private fun LocalDate.toMillis(): Long = atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
