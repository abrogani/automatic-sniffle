package com.abrogani.cloudstream.runtime

import android.content.Context
import com.flixclusive.core.util.log.warnLog
import com.lagradost.cloudstream3.LoadResponse
import com.lagradost.cloudstream3.UnsafeSSL
import com.lagradost.cloudstream3.app
import com.lagradost.cloudstream3.insecureApp
import com.lagradost.nicehttp.ignoreAllSSLErrors
import dev.whyoleg.cryptography.CryptographyProviderApi
import dev.whyoleg.cryptography.CryptographyProviderContainer
import dev.whyoleg.cryptography.CryptographySystem
import okhttp3.Cache
import okhttp3.OkHttpClient
import java.io.File
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean

internal object CloudStreamRuntime {
    private const val CACHE_BYTES = 50L * 1024 * 1024
    private val initialized = AtomicBoolean(false)

    fun init(context: Context) {
        if (!initialized.compareAndSet(false, true)) return

        attempt("context holder") {
            Class.forName("com.lagradost.api.ContextHelper_androidKt")
                .getMethod("setContext", Any::class.java)
                .invoke(null, context)
        }
        attempt("application context") {
            val app = Class.forName("com.lagradost.cloudstream3.CloudStreamApp")
            Class.forName("com.lagradost.cloudstream3.CloudStreamApp\$Companion")
                .getDeclaredMethod("setContext", Context::class.java)
                .apply { isAccessible = true }
                .invoke(app.getField("Companion").get(null), context)
        }
        attempt("cryptography provider") { registerCryptography() }
        attempt("tracker prefixes") {
            LoadResponse.malIdPrefix = "mal"
            LoadResponse.kitsuIdPrefix = "kitsu"
            LoadResponse.aniListIdPrefix = "anilist"
            LoadResponse.simklIdPrefix = "simkl"
        }
        attempt("http client") { setHttpClients(context) }
    }

    @OptIn(CryptographyProviderApi::class)
    private fun registerCryptography() {
        val container = Class.forName("dev.whyoleg.cryptography.providers.jdk.JdkCryptographyProviderContainer")
            .getDeclaredConstructor()
            .newInstance() as CryptographyProviderContainer

        CryptographySystem.registerProvider(container.provider, container.priority)
    }

    @OptIn(UnsafeSSL::class)
    private fun setHttpClients(context: Context) {
        val base = OkHttpClient.Builder()
            .addInterceptor { chain ->
                try {
                    chain.proceed(chain.request())
                } catch (e: IOException) {
                    throw e
                } catch (e: Throwable) {
                    throw IOException(e)
                }
            }
            .cache(Cache(File(context.cacheDir, "cs3_http"), CACHE_BYTES))
            .build()

        app.baseClient = base
        insecureApp.baseClient = base.newBuilder().apply { ignoreAllSSLErrors() }.build()
    }

    private inline fun attempt(what: String, block: () -> Unit) {
        runCatching(block).onFailure { warnLog("[CloudStream] Could not set CloudStream's $what: $it") }
    }
}
