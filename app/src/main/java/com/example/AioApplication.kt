package com.example

import android.app.Application
import android.os.Build
import android.webkit.WebView
import com.example.core.AioContainer
import com.example.core.ProcessIdentity
import com.example.core.stability.MemoryPressureRegistry
import com.example.core.stability.StabilityRedactor
import com.example.engine.AiWorkerProcessService
import com.example.engine.AiWorkerTaskStatus
import java.io.File
import java.util.Date

class AioApplication : Application() {
    val container: AioContainer by lazy { AioContainer.getInstance(this) }

    override fun onCreate() {
        super.onCreate()
        val isWorker = ProcessIdentity.isWorkerProcess(this)
        if (isWorker && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            runCatching { WebView.setDataDirectorySuffix("workstation_engine") }
        }
        val c = try {
            container
        } catch (t: Throwable) {
            runCatching {
                val crashDir = File(filesDir, "aio_stability").apply { mkdirs() }
                val targetName = if (isWorker) "worker_crash_report.txt" else "last_crash_report.txt"
                File(crashDir, targetName).writeText(
                    "AIO Startup Crash · ${Date()}\n" +
                        "Process: ${if (isWorker) ":workstation_engine" else "main"}\n" +
                        "Thread: ${Thread.currentThread().name}\n\n" +
                        "--- Stack Trace ---\n" +
                        StabilityRedactor.redact(t.stackTraceToString().take(8000))
                )
            }
            throw t
        }
        if (isWorker) {
            installWorkerUncaughtHandler()
            c.breadcrumbs.record("worker", "Workstation engine process initialized")
        } else {
            c.crashLoopGuard.markAppLaunched()
            c.crashLoopGuard.installUncaughtHandler()
            c.mainThreadWatchdog.start()
            c.breadcrumbs.record("app", "AioApplication started")
        }
        // App Check MUST be configured first in MainActivity.onCreate(savedInstanceState) with launch Intent,
        // before any Firebase AI / Auth / Firestore service call executes.
    }

    private fun installWorkerUncaughtHandler() {
        val delegate = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching {
                val current = AiWorkerProcessService.readJournalDisk(this)
                if (current != null && current.isOngoing()) {
                    AiWorkerProcessService.writeJournalDisk(
                        this,
                        current.copy(
                            status = AiWorkerTaskStatus.FAILED,
                            errorMessage = error.localizedMessage ?: "Worker engine encountered an unexpected error",
                            errorCode = "WORKER_CRASH",
                            updatedAtMillis = System.currentTimeMillis(),
                            completedAtMillis = System.currentTimeMillis()
                        )
                    )
                }
                val crashDir = File(filesDir, "aio_stability").apply { mkdirs() }
                File(crashDir, "worker_crash_report.txt").writeText(
                    "AIO Worker Crash · ${Date()}\nThread: ${thread.name}\n\n" +
                        StabilityRedactor.redact(error.stackTraceToString().take(8000))
                )
            }
            delegate?.uncaughtException(thread, error)
        }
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
