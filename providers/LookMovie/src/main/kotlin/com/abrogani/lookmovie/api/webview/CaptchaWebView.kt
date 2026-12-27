package com.abrogani.lookmovie.api.webview

import android.annotation.SuppressLint
import android.content.Context
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import com.abrogani.lookmovie.api.BASE_URL
import com.flixclusive.core.util.webview.WebViewDriver
import kotlinx.coroutines.delay

private const val VERIFY_PATH = "/captcha/verify"
private const val POLL_INTERVAL_MILLIS = 500L

/** Shows the site's own page. The user solves the captcha there; nothing is automated. */
@SuppressLint("ViewConstructor", "SetJavaScriptEnabled")
internal class CaptchaWebView(
    private val hostContext: Context,
    userAgent: String,
) : WebViewDriver(hostContext) {
    override val name = "LookMovie Captcha"
    override val isHeadless = false

    /** The cookies as they were right before the site verified the captcha. */
    @Volatile
    private var cookiesBeforePass: String? = null

    @Volatile
    private var isVerifying = false

    init {
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.userAgentString = userAgent
    }

    /** Suspends until verifying the captcha gives the session a new cookie. */
    suspend fun awaitPass(pageUrl: String, cookies: () -> String?) {
        webViewClient = object : WebViewClient() {
            // Keeps ads from navigating away
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val isMainFrame = request?.isForMainFrame ?: return false
                return isMainFrame && !request.url.toString().startsWith(BASE_URL)
            }

            override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
                if (request?.url?.path?.endsWith(VERIFY_PATH) == true) {
                    cookiesBeforePass = cookies()
                    isVerifying = true
                }
                return null
            }
        }

        Toast.makeText(hostContext, "Please solve the captcha to continue", Toast.LENGTH_LONG).show()

        // Also registers this driver. Registering it beforehand would destroy it here.
        loadUrl(pageUrl)

        while (!isVerifying || cookies() == cookiesBeforePass) delay(POLL_INTERVAL_MILLIS)
    }
}
