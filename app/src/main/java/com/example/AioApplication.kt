package com.example

import android.app.Application
import com.example.core.AioContainer
import com.example.core.stability.MemoryPressureRegistry

class AioApplication : Application() {
    val container: AioContainer by lazy { AioContainer.getInstance(this) }

    override fun onCreate() {
        super.onCreate()
        val c = try {
            container
        } catch (t: Throwable) {
            runCatching {
                val crashDir = java.io.File(filesDir, "aio_stability").apply { mkdirs() }
                java.io.File(crashDir, "last_crash_report.txt").writeText(
                    "AIO Startup Crash · ${java.util.Date()}\n" +
                        "Thread: ${Thread.currentThread().name}\n\n" +
                        "--- Stack Trace ---\n" +
                        com.example.core.stability.StabilityRedactor.redact(t.stackTraceToString().take(8000))
                )
            }
            throw t
        }
        c.crashLoopGuard.markAppLaunched()
        c.crashLoopGuard.installUncaughtHandler()
        c.mainThreadWatchdog.start()
        c.breadcrumbs.record("app", "AioApplication started")
        // App Check MUST be configured first in MainActivity.onCreate(savedInstanceState) with launch Intent,
        // before any Firebase AI / Auth / Firestore service call executes.
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        MemoryPressureRegistry.dispatchTrim(level)
    }

    @Suppress("DEPRECATION")
    override fun onLowMemory() {
        super.onLowMemory()
        MemoryPressureRegistry.dispatchTrim(TRIM_MEMORY_RUNNING_CRITICAL)
    }
}
