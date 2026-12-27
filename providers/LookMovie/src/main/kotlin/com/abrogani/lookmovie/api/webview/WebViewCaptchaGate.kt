package com.abrogani.lookmovie.api.webview

import android.content.Context
import android.webkit.CookieManager
import android.webkit.WebSettings
import com.abrogani.lookmovie.api.BASE_URL
import com.flixclusive.core.util.coroutines.FlxDispatchers.Companion.withMainContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.minutes

private val SOLVE_TIMEOUT = 2.minutes

internal class WebViewCaptchaGate(private val context: Context) : CaptchaGate {
    private var webView: CaptchaWebView? = null

    override val userAgent: String by lazy { WebSettings.getDefaultUserAgent(context) }

    override fun cookies(): String? =
        CookieManager.getInstance().getCookie(BASE_URL)?.takeIf { it.isNotBlank() }

    override suspend fun solve(pageUrl: String): Boolean = try {
        withTimeoutOrNull(SOLVE_TIMEOUT) {
            withMainContext {
                CaptchaWebView(context, userAgent)
                    .also { webView = it }
                    .awaitPass(pageUrl, ::cookies)
            }
            true
        } ?: false
    } finally {
        destroy()
    }

    override suspend fun destroy() {
        val current = webView ?: return
        webView = null
        withMainContext { current.destroy() }
    }
}
