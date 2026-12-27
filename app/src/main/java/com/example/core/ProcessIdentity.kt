package com.example.core

import android.app.Application
import android.content.Context
import android.os.Build
import java.io.File

/**
 * Identifies whether code is executing inside the main UI process or the isolated
 * `:workstation_engine` AI worker process so process-local singletons (WebView data directory,
 * DataStore, CrashLoopGuard, Watchdog) remain strictly isolated without cross-process lock errors.
 */
object ProcessIdentity {
    const val WORKER_PROCESS_SUFFIX = ":workstation_engine"

    fun currentProcessName(context: Context): String {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val name = runCatching { Application.getProcessName() }.getOrNull()
            if (!name.isNullOrBlank()) return name
        }
        return runCatching {
            File("/proc/self/cmdline").readText(Charsets.UTF_8).trim('\u0000', ' ', '\n', '\r')
        }.getOrDefault("")
    }

    fun isWorkerProcess(context: Context): Boolean =
        currentProcessName(context).endsWith(WORKER_PROCESS_SUFFIX)
}
