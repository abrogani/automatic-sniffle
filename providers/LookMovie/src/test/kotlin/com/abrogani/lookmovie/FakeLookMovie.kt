package com.abrogani.lookmovie

import com.abrogani.lookmovie.api.LookMovieClient
import com.abrogani.lookmovie.api.webview.CaptchaGate
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody

internal const val PROVIDER_ID = "lookmovie"

/** Answers requests by path, without a network, and records them. */
internal class FakeLookMovie {
    val requests = mutableListOf<Request>()
    private val answers = mutableMapOf<String, ArrayDeque<Pair<Int, String>>>()

    val client = LookMovieClient(
        OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            requests += request

            val queue = checkNotNull(answers[request.url.encodedPath]) { "Unexpected request: ${request.url}" }
            val (code, body) = if (queue.size > 1) queue.removeFirst() else queue.first()

            Response.Builder()
                .request(request)
                .protocol(Protocol.HTTP_1_1)
                .code(code)
                .message("")
                .body(body.toResponseBody("application/json".toMediaType()))
                .build()
        }.build()
    )

    /** Consecutive calls for the same path are answered in order; the last answer repeats. */
    fun answer(path: String, body: String, code: Int = 200) = apply {
        answers.getOrPut(path) { ArrayDeque() }.add(code to body)
    }

    fun paths() = requests.map { it.url.encodedPath }
}

internal class FakeCaptchaGate(private val solves: Boolean = true) : CaptchaGate {
    var solveCount = 0
    private var pass: String? = null

    override val userAgent = "test-agent"
    override fun cookies() = pass
    override suspend fun destroy() = Unit
    override suspend fun solve(pageUrl: String): Boolean {
        solveCount++
        if (solves) pass = "pass=1"
        return solves
    }
}

internal fun fixture(name: String): String =
    checkNotNull(FakeLookMovie::class.java.getResource("/fixtures/$name")) { "Missing fixture: $name" }.readText()
