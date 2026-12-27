package com.abrogani.lookmovie.api

import com.abrogani.lookmovie.api.webview.CaptchaGate
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException

/** Registers a play the way the site does for logged-out visitors, which is where it enforces its limits. */
internal class LookMoviePlayRegistrar(
    private val client: LookMovieClient,
    private val gate: CaptchaGate,
) {
    private val lock = Mutex()

    /**
     * Throws if the site refuses the play. Other failures are ignored, like the site does.
     *
     * @param key a movie's slug or an episode's id
     * */
    suspend fun register(key: String, type: String, playPageUrl: String) = lock.withLock {
        try {
            client.execute(request(key, type, playPageUrl))
        } catch (e: LookMovieApiException) {
            when (e.code) {
                HTTP_LIMIT_REACHED -> throw e
                HTTP_CAPTCHA_REQUIRED -> {
                    if (!gate.solve(playPageUrl)) throw e
                    client.execute(request(key, type, playPageUrl))
                }
            }
        } catch (_: IOException) {
        }
    }

    private fun request(key: String, type: String, playPageUrl: String): Request {
        val url = "$BASE_URL/api/gw/watch".toHttpUrl().newBuilder()
            .addQueryParameter("slug", key)
            .addQueryParameter("type", type)
            .build()

        return Request.Builder()
            .url(url)
            .post(ByteArray(0).toRequestBody())
            .header("User-Agent", gate.userAgent)
            .header("Origin", BASE_URL)
            .header("Referer", playPageUrl)
            .apply { gate.cookies()?.let { header("Cookie", it) } }
            .build()
    }

    suspend fun destroy() = gate.destroy()
}
