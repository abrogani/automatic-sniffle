package com.abrogani.cloudstream.feature

import java.text.Normalizer
import java.time.Year
import kotlin.math.abs

internal class WantedTitle(
    title: String,
    val year: Int?,
    val season: Int?,
) {
    val name: String = TitleMatcher.normalize(title)
    val isShow: Boolean get() = season != null
}

internal object TitleMatcher {
    class PluginTitle(val name: String, val year: Int?, val season: Int?)

    class Match(val score: Int, val season: Int?, val needsProof: Boolean)

    private class Parsed(
        val full: String,
        val base: String,
        val bracketYear: Int?,
        val looseYear: Int?,
        val season: Int?,
    )

    private val BRACKETS = Regex("\\[[^]]*]|\\([^)]*\\)|\\{[^}]*\\}")
    private val BRACKET_YEAR = Regex("[\\[({]\\s*((?:19|20)\\d{2})\\b[^\\])}]*[\\])}]")
    private val LOOSE_YEAR = Regex("(?<=.)\\b((?:19|20)\\d{2})\\b")
    private val MARKS = Regex("\\p{Mn}+")
    private val NOT_WORD = Regex("[^\\p{L}\\p{N}]+")
    private val SEASON = Regex("^(.+?) (?:season|series|s)\\s?0*(\\d{1,2})$|^(.+?) (\\d{1,2})(?:st|nd|rd|th) season$")
    private val SPACES = Regex("\\s+")
    private val TITLE_SEASON = Regex(
        "^(.+?)[\\s:,-]+(?:season|series|s)\\s?0*(\\d{1,2})$|^(.+?)[\\s:,-]+(\\d{1,2})(?:st|nd|rd|th) season$",
        RegexOption.IGNORE_CASE,
    )
    private val NOISE = setOf(
        "dub", "dubbed", "sub", "subbed", "uncut", "hindi", "tamil", "telugu", "english", "multi", "audio", "dual",
        "full", "movie", "online", "watch", "free", "hd", "480p", "720p", "1080p", "2160p", "4k", "bluray", "webrip",
    )

    fun normalize(title: String): String = Normalizer.normalize(title.lowercase(), Normalizer.Form.NFD)
        .replace(MARKS, "")
        .replace("&", " and ")
        .replace(Regex("['’`]"), "")
        .replace(NOT_WORD, " ")
        .trim()

    fun clean(title: String): PluginTitle {
        val plain = title.replace(BRACKETS, " ").replace(SPACES, " ").trim().ifEmpty { title.trim() }
        val words = plain.split(" ").dropLastWhile { it.lowercase() in NOISE }.joinToString(" ").ifEmpty { plain }
        val groups = TITLE_SEASON.find(words)?.groupValues

        return PluginTitle(
            name = groups?.let { it[1].ifEmpty { it[3] } }?.trimEnd(' ', ':', '-', ',') ?: words,
            year = BRACKET_YEAR.find(title)?.groupValues?.get(1)?.toInt(),
            season = groups?.let { it[2].ifEmpty { it[4] } }?.toInt(),
        )
    }

    fun match(wanted: WantedTitle, name: String, knownYear: Int?): Match? {
        val parsed = parse(name)
        val exact = parsed.full == wanted.name || parsed.base == wanted.name
        val loose = !exact && isLoose(wanted.name, parsed.base)
        if (!exact && !loose) return null

        if (wanted.isShow && parsed.season != null && parsed.season != wanted.season) return null

        val year = knownYear ?: parsed.bracketYear ?: parsed.looseYear.takeIf { parsed.full != wanted.name }
        val isSeasonPage = wanted.isShow && parsed.season != null
        val sameYear = agrees(wanted.year, year)
        if (sameYear == false && !isSeasonPage) return null

        val score = when {
            exact && sameYear == true -> 100
            exact -> 70
            sameYear == true -> 50
            else -> 30
        } + if (isSeasonPage) 15 else 0

        return Match(score, parsed.season.takeIf { wanted.isShow }, needsProof = loose)
    }

    fun agrees(wanted: Int?, actual: Int?): Boolean? {
        if (wanted == null || actual == null || actual <= 0) return null
        return abs(wanted - actual) <= 1
    }

    private fun parse(name: String): Parsed {
        val bracketYear = BRACKET_YEAR.find(name)?.groupValues?.get(1)?.toInt()
        val full = normalize(name.replace(BRACKETS, " ")).ifEmpty { normalize(name) }

        val limit = Year.now().value + 1
        val looseYear = LOOSE_YEAR.findAll(full).lastOrNull { it.groupValues[1].toInt() <= limit }
        val beforeYear = looseYear?.let { full.substring(0, it.range.first).trim() }?.takeIf { it.isNotEmpty() }
        val words = (beforeYear ?: full).split(" ").dropLastWhile { it in NOISE }
        val clean = words.joinToString(" ").ifEmpty { full }

        val groups = SEASON.find(clean)?.groupValues
        val base = groups?.let { it[1].ifEmpty { it[3] } } ?: clean
        val season = groups?.let { it[2].ifEmpty { it[4] } }?.toInt()

        return Parsed(full, base, bracketYear, looseYear?.groupValues?.get(1)?.toInt(), season)
    }

    private fun isLoose(wanted: String, name: String): Boolean {
        if (wanted.isEmpty() || name.isEmpty()) return false
        return name.startsWith("$wanted ") || (name.contains(" ") && wanted.startsWith("$name "))
    }
}
