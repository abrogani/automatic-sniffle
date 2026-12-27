package com.abrogani.cloudstream.activity

import android.annotation.SuppressLint
import android.app.Activity
import android.app.Instrumentation
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import androidx.annotation.MainThread
import com.flixclusive.core.util.log.warnLog
import java.lang.reflect.Field
import java.util.UUID

@SuppressLint("PrivateApi", "DiscouragedPrivateApi")
internal object ActivityBorrower {
    private const val HOST_ACTIVITY = "androidx.compose.ui.tooling.PreviewActivity"
    private const val TOKEN = "com.abrogani.cloudstream.TOKEN"
    private const val TIMEOUT_MS = 5_000L

    private val handler = Handler(Looper.getMainLooper())
    private var restore: (() -> Unit)? = null

    @MainThread
    fun open(context: Context, create: () -> Activity) {
        check(Looper.myLooper() == Looper.getMainLooper()) { "Must be called on the main thread" }
        restore?.invoke()

        val token = UUID.randomUUID().toString()
        val intent = Intent()
            .setClassName(context.packageName, HOST_ACTIVITY)
            .putExtra(TOKEN, token)
        if (context !is Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

        val threadClass = Class.forName("android.app.ActivityThread")
        val thread = threadClass.getDeclaredMethod("currentActivityThread")
            .apply { isAccessible = true }
            .invoke(null)
        val field = threadClass.getDeclaredField("mInstrumentation").apply { isAccessible = true }
        val original = field.get(thread) as Instrumentation

        context.startActivity(intent)

        val borrowed = BorrowedInstrumentation(original, token, create)
        field.set(thread, borrowed)
        restore = { restore(thread, field, borrowed, original) }
        handler.postDelayed({ restoreIfCurrent(borrowed, field, thread, original) }, TIMEOUT_MS)
    }

    private fun restoreIfCurrent(borrowed: Instrumentation, field: Field, thread: Any?, original: Instrumentation) {
        if (field.get(thread) !== borrowed) return
        warnLog("[CloudStream] The plugin screen was never started")
        restore(thread, field, borrowed, original)
    }

    private fun restore(thread: Any?, field: Field, borrowed: Instrumentation, original: Instrumentation) {
        if (field.get(thread) === borrowed) field.set(thread, original)
        restore = null
    }

    private class BorrowedInstrumentation(
        private val original: Instrumentation,
        private val token: String,
        private val create: () -> Activity,
    ) : Instrumentation() {
        override fun newActivity(cl: ClassLoader?, className: String?, intent: Intent?): Activity {
            if (intent?.getStringExtra(TOKEN) != token) return original.newActivity(cl, className, intent)

            restore?.invoke()
            return create()
        }
    }
}
