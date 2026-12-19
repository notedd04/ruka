package com.example.core.stability

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray

/**
 * Crash-loop guard (Spec v2 Section 11.1):
 * If the app crashes twice within 60 seconds during Web session startup, the next launch starts
 * Web session in safe mode (no automatic bootstrap, no media prefetch) with a banner and Copy crash report action.
 */
object CrashLoopGuard {
    private const val PREFS_NAME = "aio_stability_state"
    private const val KEY_CRASH_TIMESTAMPS = "crash_timestamps_json"
    private const val KEY_SAFE_MODE = "web_session_safe_mode"
    private const val KEY_IN_WEB_SETUP = "in_web_session_setup"
    private const val WINDOW_MS = 60_000L
    private const val CRASH_THRESHOLD = 2

    private val _safeModeActive = MutableStateFlow(false)
    val safeModeActive: StateFlow<Boolean> = _safeModeActive.asStateFlow()

    @Volatile
    private var initialized = false

    private var previousHandler: Thread.UncaughtExceptionHandler? = null

    fun install(context: Context) {
        val appContext = context.applicationContext
        if (initialized) return
        initialized = true

        val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        val recentCrashes = readTimestamps(prefs.getString(KEY_CRASH_TIMESTAMPS, "[]")).filter { now - it <= WINDOW_MS }
        val shouldEnterSafeMode = prefs.getBoolean(KEY_SAFE_MODE, false) || recentCrashes.size >= CRASH_THRESHOLD
        if (shouldEnterSafeMode) {
            prefs.edit().putBoolean(KEY_SAFE_MODE, true).apply()
            _safeModeActive.value = true
            AioDiagnosticsLogger.log("WARN", "CrashLoopGuard", "Safe mode enabled after repeated crashes during startup.")
        }

        previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching {
                AioDiagnosticsLogger.recordCrashOrStall("Uncaught Exception on ${thread.name}", throwable)
                val ts = System.currentTimeMillis()
                val updated = (readTimestamps(prefs.getString(KEY_CRASH_TIMESTAMPS, "[]"))
                    .filter { ts - it <= WINDOW_MS } + ts)
                val inWebSetup = prefs.getBoolean(KEY_IN_WEB_SETUP, false)
                val arr = JSONArray().apply { updated.forEach { put(it) } }
                prefs.edit()
                    .putString(KEY_CRASH_TIMESTAMPS, arr.toString())
                    .apply {
                        if (updated.size >= CRASH_THRESHOLD && inWebSetup) {
                            putBoolean(KEY_SAFE_MODE, true)
                        }
                    }
                    .commit()
            }
            previousHandler?.uncaughtException(thread, throwable)
        }
    }

    fun markWebSessionSetupInProgress(context: Context, inProgress: Boolean) {
        runCatching {
            context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_IN_WEB_SETUP, inProgress)
                .apply()
        }
    }

    fun clearSafeMode(context: Context) {
        runCatching {
            context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_SAFE_MODE, false)
                .putString(KEY_CRASH_TIMESTAMPS, "[]")
                .putBoolean(KEY_IN_WEB_SETUP, false)
                .apply()
        }
        _safeModeActive.value = false
        AioDiagnosticsLogger.clearCrashReport()
    }

    fun isSafeModeEnabled(): Boolean = _safeModeActive.value

    private fun readTimestamps(raw: String?): List<Long> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { arr.optLong(it, 0L).takeIf { v -> v > 0L } }
        }.getOrDefault(emptyList())
    }
}
