package com.example

import android.app.Application
import com.example.core.AioContainer
import com.example.core.stability.AioDiagnosticsLogger
import com.example.core.stability.CrashLoopGuard
import com.example.core.stability.MainThreadWatchdog

class AioApplication : Application() {
    val container: AioContainer by lazy { AioContainer.getInstance(this) }

    override fun onCreate() {
        super.onCreate()
        AioDiagnosticsLogger.init(this)
        CrashLoopGuard.install(this)
        MainThreadWatchdog.start()
        AioDiagnosticsLogger.breadcrumb("App", "AioApplication started")
        // App Check MUST be configured first in MainActivity.onCreate(savedInstanceState) with launch Intent,
        // before AioContainer or any Firebase AI / Auth / Firestore service initializes.
    }
}
