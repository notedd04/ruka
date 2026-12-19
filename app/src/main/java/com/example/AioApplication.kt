package com.example

import android.app.Application
import com.example.core.AioContainer
import com.example.core.stability.MemoryPressureRegistry

class AioApplication : Application() {
    val container: AioContainer by lazy { AioContainer.getInstance(this) }

    override fun onCreate() {
        super.onCreate()
        val c = container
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
