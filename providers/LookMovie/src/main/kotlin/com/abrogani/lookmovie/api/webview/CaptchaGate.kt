package com.abrogani.lookmovie.api.webview

/** Lets the user pass the site's captcha and exposes the session that passed it. */
internal interface CaptchaGate {
    /** Must be sent with any request that uses [cookies], since a pass may be tied to it. */
    val userAgent: String

    fun cookies(): String?

    /** Shows [pageUrl] until the user solves its captcha. Returns false if they didn't in time. */
    suspend fun solve(pageUrl: String): Boolean

    suspend fun destroy()
}
