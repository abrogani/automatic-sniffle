package com.abrogani.lookmovie.api

import com.abrogani.lookmovie.dto.ApiErrorDto
import com.abrogani.lookmovie.extensions.fromJson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException

internal const val HTTP_CAPTCHA_REQUIRED = 428
internal const val HTTP_LIMIT_REACHED = 429

internal class LookMovieApiException(val code: Int, message: String) : IOException(message)

internal class LookMovieClient(private val client: OkHttpClient) {
    suspend inline fun <reified T> get(path: String, vararg params: Pair<String, String>): T =
        fromJson(execute(getRequest(path, *params)))

    fun getRequest(path: String, vararg params: Pair<String, String>): Request {
        val url = "$API_URL/v2/$path".toHttpUrl().newBuilder()
            .apply { params.forEach { (name, value) -> addQueryParameter(name, value) } }
            .build()

        return Request.Builder().url(url).header("Accept", "application/json").build()
    }

    /** Returns the body of a successful response, or throws [LookMovieApiException]. */
    suspend fun execute(request: Request): String = withContext(Dispatchers.IO) {
        client.newCall(request).execute().use { response ->
            val body = response.body.string()
            if (!response.isSuccessful) {
                throw LookMovieApiException(response.code, errorMessage(response.code, body))
            }
            body
        }
    }

    private fun errorMessage(code: Int, body: String): String = when (code) {
        HTTP_CAPTCHA_REQUIRED -> "LookMovie requires a captcha to be solved"
        HTTP_LIMIT_REACHED -> {
            val limit = runCatching { fromJson<ApiErrorDto?>(body)?.limit }.getOrNull()
            if (limit != null) {
                "LookMovie's free daily limit ($limit) has been reached"
            } else {
                "LookMovie is limiting requests, try again later"
            }
        }
        else -> "LookMovie responded with HTTP $code"
    }
}
