package com.pingmee.app.util

import com.pingmee.app.BuildConfig

internal object AppLog {
    // Callers supply constant operation names only. Never log messages or stack traces.
    fun w(tag: String, op: String, error: Throwable) {
        if (BuildConfig.DEBUG) runCatching {
            android.util.Log.w("PingMee/$tag", "$op failed: ${error::class.java.simpleName}")
        }
    }
}
