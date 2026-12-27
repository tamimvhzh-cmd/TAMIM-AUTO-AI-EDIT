package com.example.core

import android.content.Context
import android.util.Log

private const val CRASH_PREFS = "tamim_startup_diagnostics"
private const val KEY_LAST_CRASH = "last_crash_trace"

/**
 * Records the latest uncaught exception so the next launch can display a readable error summary
 * with a one-tap Copy button instead of failing silently.
 */
fun installCrashRecorder(context: Context) {
    val appContext = context.applicationContext
    val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
    Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
        try {
            val trace = buildString {
                append(throwable::class.java.name)
                if (!throwable.message.isNullOrBlank()) {
                    append(": ")
                    append(throwable.message)
                }
                append('\n')
                append(Log.getStackTraceString(throwable))
            }.take(3000)
            appContext.getSharedPreferences(CRASH_PREFS, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_LAST_CRASH, trace)
                .commit()
        } catch (_: Throwable) {
            // Best-effort recording only
        }
        previousHandler?.uncaughtException(thread, throwable)
    }
}

fun readLastCrash(context: Context): String? {
    return try {
        context.applicationContext
            .getSharedPreferences(CRASH_PREFS, Context.MODE_PRIVATE)
            .getString(KEY_LAST_CRASH, null)
            ?.takeIf { it.isNotBlank() }
    } catch (_: Throwable) {
        null
    }
}

fun clearLastCrash(context: Context) {
    try {
        context.applicationContext
            .getSharedPreferences(CRASH_PREFS, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_LAST_CRASH)
            .apply()
    } catch (_: Throwable) {
        // Ignore
    }
}
