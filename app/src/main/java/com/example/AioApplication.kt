package com.example

import android.app.Application
import android.content.ComponentCallbacks2
import android.os.StrictMode
import coil.Coil
import com.example.core.AioContainer
import com.example.core.stability.MemoryPressureRegistry

class AioApplication : Application() {
    val container: AioContainer by lazy { AioContainer.getInstance(this) }

    override fun onCreate() {
        super.onCreate()
        if (BuildConfig.DEBUG) {
            StrictMode.setThreadPolicy(
                StrictMode.ThreadPolicy.Builder()
                    .detectNetwork()
                    .detectCustomSlowCalls()
                    .penaltyLog()
                    .build()
            )
            StrictMode.setVmPolicy(
                StrictMode.VmPolicy.Builder()
                    .detectLeakedClosableObjects()
                    .detectActivityLeaks()
                    .detectLeakedRegistrationObjects()
                    .penaltyLog()
                    .build()
            )
        }
        // Install crash guard, breadcrumb log, and main-thread stall watchdog immediately;
        // defer App Check token config to MainActivity.onCreate(intent).
        val c = container
        c.crashLoopGuard.markAppLaunched()
        c.crashLoopGuard.installUncaughtHandler()
        c.mainThreadWatchdog.start()
        c.breadcrumbs.record("lifecycle", "Application created (safeMode=${c.crashLoopGuard.safeModeActive.value})")
    }

    @Suppress("OVERRIDE_DEPRECATION")
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND ||
            level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW ||
            level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL
        ) {
            MemoryPressureRegistry.dispatchTrim(level)
            runCatching { Coil.imageLoader(this).memoryCache?.trimMemory(level) }
        }
    }

    override fun onLowMemory() {
        super.onLowMemory()
        MemoryPressureRegistry.dispatchTrim(ComponentCallbacks2.TRIM_MEMORY_COMPLETE)
        runCatching { Coil.imageLoader(this).memoryCache?.clear() }
    }
}
