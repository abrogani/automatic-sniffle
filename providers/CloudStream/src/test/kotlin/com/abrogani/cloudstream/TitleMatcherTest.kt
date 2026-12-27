package com.abrogani.cloudstream

import com.abrogani.cloudstream.feature.TitleMatcher
import com.abrogani.cloudstream.feature.WantedTitle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TitleMatcherTest {
    private fun movie(title: String, year: Int?) = WantedTitle(title, year, null)
    private fun show(title: String, year: Int?, season: Int = 1) = WantedTitle(title, year, season)

    @Test
    fun `matches ignoring case, accents, punctuation and tags`() {
        listOf(
            movie("Amélie", 2001) to "AMELIE",
            movie("Spider-Man: No Way Home", 2021) to "Spider Man No Way Home (2021) [Hindi]",
            movie("Fast & Furious", 2009) to "Fast and Furious",
            movie("Ocean's Eleven", 2001) to "Oceans Eleven",
            movie("Inception", 2010) to "Inception 2010 BluRay Hindi Dubbed 1080p",
            movie("Inception", 2010) to "Inception [HI] (2010)",
        ).forEach { (wanted, name) ->
            val match = TitleMatcher.match(wanted, name, null)
            assertNotNull(name, match)
            assertFalse(name, match!!.needsProof)
        }
    }

    @Test
    fun `cleans plugin titles without touching real ones`() {
        mapOf(
            "Amélie" to "Amélie",
            "Ocean's Eleven (2001)" to "Ocean's Eleven",
            "Blade Runner 2049" to "Blade Runner 2049",
            "[REC]" to "[REC]",
            "도깨비" to "도깨비",
            "Solo Leveling: 2nd Season" to "Solo Leveling",
            "Apollo 13" to "Apollo 13",
            "Dark S2 Dubbed" to "Dark",
        ).forEach { (title, name) -> assertEquals(name, TitleMatcher.clean(title).name) }
        assertEquals(2, TitleMatcher.clean("Dark S2 Dubbed").season)
    }

    @Test
    fun `titles that contain a year still match`() {
        assertNotNull(TitleMatcher.match(movie("Wonder Woman 1984", 2020), "Wonder Woman 1984", null))
        assertNotNull(TitleMatcher.match(movie("Wonder Woman 1984", 2020), "Wonder Woman 1984 (2020)", null))
        assertNotNull(TitleMatcher.match(movie("Blade Runner 2049", 2017), "Blade Runner 2049", 2017))
        assertNotNull(TitleMatcher.match(movie("2012", 2009), "2012", 2009))
        assertNotNull(TitleMatcher.match(movie("1917", 2019), "1917 (2019)", null))
    }

    @Test
    fun `a different year is a different title`() {
        assertNull(TitleMatcher.match(movie("Dune", 2021), "Dune", 1984))
        assertNull(TitleMatcher.match(movie("Dune", 2021), "Dune (1984)", null))
        assertNotNull(TitleMatcher.match(movie("Dune", 2021), "Dune", 2020))
    }

    @Test
    fun `spin offs are not accepted without proof`() {
        val squidGame = show("Squid Game", 2021)
        assertNull(TitleMatcher.match(squidGame, "Squid Game: The Challenge", 2023))
        assertTrue(TitleMatcher.match(squidGame, "Squid Game: The Challenge", null)!!.needsProof)
        assertNull(TitleMatcher.match(squidGame, "The Squid", 2021))
    }

    @Test
    fun `season pages match their own season and ignore the season's year`() {
        val wanted = show("Stranger Things", 2016, season = 2)
        listOf("Stranger Things Season 2", "Stranger Things S2", "Stranger Things 2nd Season", "Stranger Things Season 02 Hindi Dubbed")
            .forEach { assertEquals(it, 2, TitleMatcher.match(wanted, it, 2017)?.season) }
        assertNull(TitleMatcher.match(wanted, "Stranger Things Season 3", 2019))
        assertNotNull(TitleMatcher.match(wanted, "Stranger Things", 2016))
    }

    @Test
    fun `an exact year outranks an unknown year`() {
        val wanted = movie("Inception", 2010)
        val known = TitleMatcher.match(wanted, "Inception", 2010)!!
        val unknown = TitleMatcher.match(wanted, "Inception", null)!!
        assertTrue(known.score > unknown.score)
    }

    @Test
    fun `non latin titles survive`() {
        assertNotNull(TitleMatcher.match(movie("기생충", 2019), "기생충 (2019)", null))
        assertNull(TitleMatcher.match(movie("기생충", 2019), "괴물", 2019))
    }
}
