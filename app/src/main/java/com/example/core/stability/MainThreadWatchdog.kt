package com.example.core.stability

import android.os.Handler
import android.os.Looper
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * Lightweight 1 Hz main-thread watchdog (Spec v2 Section 11.4).
 * Records the main thread's stack trace and 50-action breadcrumb ring whenever a stall exceeds 2s,
 * and persists breadcrumbs periodically off the main thread.
 */
object MainThreadWatchdog {
    private const val CHECK_INTERVAL_MS = 1_000L
    private const val STALL_THRESHOLD_MS = 2_000L
    private const val FLUSH_EVERY_TICKS = 6

    private val running = AtomicBoolean(false)
    private val lastPingAckMs = AtomicLong(0L)
    private val stallRecordedForCurrentHang = AtomicBoolean(false)
    private var workerThread: Thread? = null

    fun start() {
        if (!running.compareAndSet(false, true)) return
        val mainHandler = Handler(Looper.getMainLooper())
        lastPingAckMs.set(System.currentTimeMillis())

        val pingRunnable = Runnable {
            lastPingAckMs.set(System.currentTimeMillis())
            stallRecordedForCurrentHang.set(false)
        }

        val thread = Thread({
            var ticks = 0
            while (running.get()) {
                try {
                    mainHandler.post(pingRunnable)
                    Thread.sleep(CHECK_INTERVAL_MS)
                    ticks++

                    val stalledMs = System.currentTimeMillis() - lastPingAckMs.get()
                    if (stalledMs >= STALL_THRESHOLD_MS && stallRecordedForCurrentHang.compareAndSet(false, true)) {
                        val mainStack = Looper.getMainLooper().thread.stackTrace.map { it.toString() }
                        AioDiagnosticsLogger.recordCrashOrStall(
                            title = "Main Thread Stall (${stalledMs}ms)",
                            throwable = null,
                            stackLines = mainStack
                        )
                        AioDiagnosticsLogger.log("WARN", "Watchdog", "Main thread stalled for ${stalledMs}ms")
                    }
                    if (ticks % FLUSH_EVERY_TICKS == 0) {
                        AioDiagnosticsLogger.flushBreadcrumbsToDisk()
                    }
                } catch (_: InterruptedException) {
                    break
                } catch (_: Throwable) {
                    // Never crash the watchdog thread
                }
            }
        }, "aio-main-watchdog").apply {
            isDaemon = true
            priority = Thread.MIN_PRIORITY
        }
        workerThread = thread
        thread.start()
    }

    fun stop() {
        if (running.compareAndSet(true, false)) {
            workerThread?.interrupt()
            workerThread = null
        }
    }
}
