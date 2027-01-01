package com.abrogani.lookmovie

import com.abrogani.lookmovie.api.LookMovieApiException
import com.abrogani.lookmovie.api.LookMovieMediaLinkApi
import com.abrogani.lookmovie.api.LookMovieMetadataApi
import com.abrogani.lookmovie.api.LookMoviePlayRegistrar
import com.flixclusive.model.media.PartialMedia
import com.flixclusive.model.media.common.MediaType
import com.flixclusive.model.media.common.tv.Episode
import com.flixclusive.model.provider.link.Flag
import com.flixclusive.model.provider.link.MediaLink
import com.flixclusive.model.provider.link.Stream
import com.flixclusive.model.provider.link.Subtitle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertThrows
import org.junit.Test
import strikt.api.expectThat
import strikt.assertions.contains
import strikt.assertions.containsExactly
import strikt.assertions.hasSize
import strikt.assertions.isEqualTo
import strikt.assertions.isNotNull
import strikt.assertions.isNull

private const val WATCH = "/api/gw/watch"
private const val MOVIE = "/v2/movies/view"
private const val EPISODE = "/v2/episodes/view"

class LookMovieLinksTest {
    private val site = FakeLookMovie()

    private fun media(type: MediaType) =
        PartialMedia(type = type, id = "the-slug", title = "Title", providerId = PROVIDER_ID, posterImage = null)

    private suspend fun links(
        type: MediaType = MediaType.MOVIE,
        episode: Episode? = null,
        gate: FakeCaptchaGate = FakeCaptchaGate(),
    ): List<MediaLink> = buildList {
        LookMovieMediaLinkApi(
            client = site.client,
            metadataApi = LookMovieMetadataApi(site.client, PROVIDER_ID),
            registrar = LookMoviePlayRegistrar(site.client, gate),
        ).getLinks(media(type), episode) { add(it) }
    }

    @Test
    fun `the play is registered before one links request`() = runTest {
        site.answer(WATCH, """{"ok":true}""").answer(MOVIE, fixture("movie_links.json"))

        val links = links()

        expectThat(site.paths()).containsExactly(WATCH, MOVIE)
        expectThat(site.requests.first().method).isEqualTo("POST")
        // The blank 2160p stream and the subtitle without a url are dropped
        expectThat(links.filterIsInstance<Stream>().map { it.name }).containsExactly("1080p", "720p", "480p")
        expectThat(links.filterIsInstance<Subtitle>()).hasSize(2)
    }

    @Test
    fun `streams expire at the time found in their url`() = runTest {
        site.answer(WATCH, "{}").answer(
            MOVIE,
            """{"streams":{"720p":"https://a.b/x/tok/1798394352/s/i.m3u8","480p":"https://a.b/i.m3u8"},"subtitles":[]}""",
        )

        val streams = links().filterIsInstance<Stream>()

        expectThat(streams[0].flags.orEmpty().filterIsInstance<Flag.Expires>().single().expiresOn)
            .isEqualTo(1798394352000L)
        expectThat(streams[1].flags).isNull()
    }

    @Test
    fun `links work with and without a scheme`() = runTest {
        site.answer(WATCH, "{}").answer(
            MOVIE,
            """{"streams":{"720p":"//a.b/hd.m3u8","480p":"https://a.b/sd.m3u8"},"subtitles":[
                {"language":"English","url":"//a.b/en.vtt"},
                {"language":"French","url":"https://a.b/fr.vtt"}
            ]}""",
        )

        expectThat(links().map { it.url }).containsExactly(
            "https://a.b/en.vtt",
            "https://a.b/fr.vtt",
            "https://a.b/hd.m3u8",
            "https://a.b/sd.m3u8",
        )
    }

    @Test
    fun `a captcha is solved once and its cookie is sent`() = runTest {
        site.answer(WATCH, """{"captcha_required":true}""", 428)
            .answer(WATCH, """{"ok":true}""")
            .answer(MOVIE, fixture("movie_links.json"))
        val gate = FakeCaptchaGate()

        links(gate = gate)

        expectThat(gate.solveCount).isEqualTo(1)
        expectThat(site.paths()).containsExactly(WATCH, WATCH, MOVIE)
        expectThat(site.requests[0].header("Cookie")).isNull()
        expectThat(site.requests[1].header("Cookie")).isEqualTo("pass=1")
        expectThat(site.requests[1].header("User-Agent")).isEqualTo("test-agent")
    }

    @Test
    fun `an unsolved captcha stops before requesting links`() {
        site.answer(WATCH, """{"captcha_required":true}""", 428)

        assertThrows(LookMovieApiException::class.java) {
            runTest { links(gate = FakeCaptchaGate(solves = false)) }
        }
        expectThat(site.paths()).containsExactly(WATCH)
    }

    @Test
    fun `the daily limit is reported and never retried`() {
        site.answer(WATCH, """{"limit_reached":true,"limit":5}""", 429)

        val error = assertThrows(LookMovieApiException::class.java) { runTest { links() } }

        expectThat(error.message).isNotNull().contains("daily limit (5)")
        expectThat(site.paths()).containsExactly(WATCH)
    }

    @Test
    fun `a broken play counter does not block playback`() = runTest {
        site.answer(WATCH, "oops", 502).answer(MOVIE, fixture("movie_links.json"))

        expectThat(links().filterIsInstance<Stream>()).hasSize(3)
    }

    @Test
    fun `empty streams fail with a clear message`() {
        site.answer(WATCH, "{}").answer(MOVIE, """{"streams":[],"subtitles":[]}""")

        val error = assertThrows(IllegalStateException::class.java) { runTest { links() } }

        expectThat(error.message).isNotNull().contains("no streams")
    }

    @Test
    fun `episodes are requested by id`() = runTest {
        site.answer(WATCH, "{}").answer(EPISODE, fixture("movie_links.json"))

        links(MediaType.SHOW, Episode(id = "26382", number = 15, season = 5, isReleased = true))

        expectThat(site.paths()).containsExactly(WATCH, EPISODE)
        expectThat(site.requests.map { it.url.queryParameter("slug") ?: it.url.queryParameter("id") })
            .containsExactly("26382", "26382")
    }

    @Test
    fun `an episode without a numeric id is looked up by its number`() = runTest {
        site.answer("/v2/shows/view", fixture("show_view.json"))
            .answer(WATCH, "{}")
            .answer(EPISODE, fixture("movie_links.json"))

        links(MediaType.SHOW, Episode(id = "s1e2", number = 2, season = 1, isReleased = true))

        expectThat(site.requests.last().url.queryParameter("id")?.toLongOrNull()).isNotNull()
    }
}
