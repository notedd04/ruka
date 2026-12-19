package com.example.core.stability

import android.content.Context
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * Redacts cookies, session tokens, Bearer headers, and query secrets before anything hits disk or UI logs.
 */
object StabilityRedactor {
    private val COOKIE_NAME_RE = Regex(
        """(__Secure-1PSID(?:TS|CC)?|SAPISID|APISID|SSID|HSID|SID|NID|SIDCC|Cookie|Set-Cookie|Authorization)\s*[:=]\s*([^\s;"'\n\r&]+)""",
        RegexOption.IGNORE_CASE
    )
    private val SNLM0E_RE = Regex("""(["']?(?:SNlM0e|at|f\.sid|bl)["']?\s*[:=]\s*["']?)([^"'\s,&}\]]{8,})""")
    private val BEARER_RE = Regex("""Bearer\s+[A-Za-z0-9\-._~+/]+=*""", RegexOption.IGNORE_CASE)
    private val KEY_VALUE_RE = Regex("""(AIza[0-9A-Za-z\-_]{20,}|sk-[A-Za-z0-9\-_]{16,}|ghp_[A-Za-z0-9]{20,}|github_pat_[A-Za-z0-9_]{20,})""")

    fun redact(raw: String): String {
        if (raw.isBlank()) return raw
        var out = BEARER_RE.replace(raw, "Bearer [REDACTED]")
        out = COOKIE_NAME_RE.replace(out) { m -> "${m.groupValues[1]}=[REDACTED]" }
        out = SNLM0E_RE.replace(out) { m -> "${m.groupValues[1]}[REDACTED]" }
        out = KEY_VALUE_RE.replace(out, "[REDACTED_KEY]")
        return out
    }
}

data class BreadcrumbEntry(
    val timestampMs: Long,
    val category: String,
    val message: String
) {
    fun formatLine(): String {
        val ts = SimpleDateFormat("HH:mm:ss.SSS", Locale.US).format(Date(timestampMs))
        return "[$ts] $category: $message"
    }
}

/**
 * Lock-free 50-action breadcrumb ring buffer persisted off the main thread every few seconds.
 */
class BreadcrumbLog(context: Context) {
    private val appContext = context.applicationContext
    private val stabilityDir = File(appContext.filesDir, "aio_stability").apply { mkdirs() }
    private val breadcrumbFile = File(stabilityDir, "breadcrumbs.json")
    private val ioExecutor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "aio-breadcrumb-io").apply { isDaemon = true }
    }
    private val ring = ArrayDeque<BreadcrumbEntry>(MAX_ENTRIES)
    private val dirty = AtomicBoolean(false)
    private val lastFlushMs = AtomicLong(0L)

    init {
        ioExecutor.execute { loadFromDisk() }
    }

    fun record(category: String, message: String) {
        val safeCat = category.trim().take(24).ifBlank { "app" }
        val safeMsg = StabilityRedactor.redact(message.trim().take(220))
        val entry = BreadcrumbEntry(System.currentTimeMillis(), safeCat, safeMsg)
        synchronized(ring) {
            if (ring.size >= MAX_ENTRIES) ring.removeFirst()
            ring.addLast(entry)
            dirty.set(true)
        }
        val now = System.currentTimeMillis()
        if (now - lastFlushMs.get() >= 2500L) {
            flushAsync()
        }
    }

    fun snapshot(limit: Int = MAX_ENTRIES): List<BreadcrumbEntry> = synchronized(ring) {
        ring.takeLast(limit.coerceIn(1, MAX_ENTRIES))
    }

    fun flushAsync() {
        if (!dirty.getAndSet(false)) return
        val copy = snapshot()
        lastFlushMs.set(System.currentTimeMillis())
        ioExecutor.execute { writeToDisk(copy) }
    }

    fun flushBlockingForCrash() {
        val copy = snapshot()
        runCatching { writeToDisk(copy) }
    }

    private fun loadFromDisk() {
        if (!breadcrumbFile.exists()) return
        runCatching {
            val arr = JSONArray(breadcrumbFile.readText())
            synchronized(ring) {
                ring.clear()
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    ring.addLast(
                        BreadcrumbEntry(
                            timestampMs = obj.optLong("ts", 0L),
                            category = obj.optString("cat", "app"),
                            message = obj.optString("msg", "")
                        )
                    )
                }
                while (ring.size > MAX_ENTRIES) ring.removeFirst()
            }
        }
    }

    private fun writeToDisk(items: List<BreadcrumbEntry>) {
        runCatching {
            val arr = JSONArray()
            items.forEach {
                arr.put(JSONObject().apply {
                    put("ts", it.timestampMs)
                    put("cat", it.category)
                    put("msg", it.message)
                })
            }
            val tmp = File(stabilityDir, "breadcrumbs.json.tmp")
            tmp.writeText(arr.toString())
            if (!tmp.renameTo(breadcrumbFile)) {
                breadcrumbFile.writeText(arr.toString())
                tmp.delete()
            }
        }
    }

    companion object {
        const val MAX_ENTRIES = 50
    }
}

/**
 * 1-second watchdog monitoring the Main Looper. Any stall > 2,000 ms logs the main thread's
 * stack trace and the last 50 breadcrumbs to disk for post-mortem diagnostics.
 */
class MainThreadWatchdog(
    private val breadcrumbs: BreadcrumbLog,
    private val crashDir: File
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val started = AtomicBoolean(false)
    private val running = AtomicBoolean(false)
    @Volatile private var lastTickAckMs: Long = System.currentTimeMillis()
    @Volatile private var pendingPingSinceMs: Long = 0L
    @Volatile private var longestStallMs: Long = 0L
    private var thread: Thread? = null

    fun start() {
        if (!started.compareAndSet(false, true)) return
        running.set(true)
        thread = Thread({
            while (running.get()) {
                val now = System.currentTimeMillis()
                val waitingSince = pendingPingSinceMs
                if (waitingSince == 0L) {
                    pendingPingSinceMs = now
                    mainHandler.post {
                        lastTickAckMs = System.currentTimeMillis()
                        pendingPingSinceMs = 0L
                    }
                } else {
                    val stallDuration = now - waitingSince
                    if (stallDuration >= STALL_THRESHOLD_MS) {
                        if (stallDuration > longestStallMs) longestStallMs = stallDuration
                        recordStallDump(stallDuration)
                        // Back off slightly until resolved so we don't spam disk every second
                        pendingPingSinceMs = now
                    }
                }
                try {
                    Thread.sleep(1000L)
                } catch (_: InterruptedException) {
                    break
                }
            }
        }, "aio-main-watchdog").apply {
            isDaemon = true
            start()
        }
    }

    fun stop() {
        running.set(false)
        thread?.interrupt()
        thread = null
        started.set(false)
    }

    fun longestObservedStallMs(): Long = longestStallMs

    private fun recordStallDump(stallMs: Long) {
        runCatching {
            crashDir.mkdirs()
            val mainStack = Looper.getMainLooper().thread.stackTrace
                .take(30)
                .joinToString("\n") { "  at ${it.className}.${it.methodName}(${it.fileName}:${it.lineNumber})" }
            val trail = breadcrumbs.snapshot(50).joinToString("\n") { it.formatLine() }
            val report = buildString {
                append("=== MAIN THREAD STALL (${stallMs}ms) at ${Date()} ===\n")
                append(StabilityRedactor.redact(mainStack)).append("\n")
                append("--- Last 50 breadcrumbs ---\n")
                append(trail).append("\n\n")
            }
            val stallFile = File(crashDir, "anr_watchdog.log")
            val existing = if (stallFile.exists()) stallFile.readText().takeLast(24_000) else ""
            stallFile.writeText((existing + report).takeLast(32_000))
            breadcrumbs.record("watchdog", "Main thread stall detected (${stallMs}ms)")
        }
    }

    companion object {
        const val STALL_THRESHOLD_MS = 2_000L
    }
}

/**
 * Tracks web-session startup crashes (2 crashes within 60s triggers safe mode) and stores the last
 * redacted crash report (stack + last 50 diagnostic lines) copyable from Diagnostics.
 */
class CrashLoopGuard(
    context: Context,
    private val breadcrumbs: BreadcrumbLog
) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val crashDir = File(appContext.filesDir, "aio_stability").apply { mkdirs() }
    private val crashFile = File(crashDir, "last_crash_report.txt")

    private val _safeModeActive = MutableStateFlow(computeSafeModeActive())
    val safeModeActive: StateFlow<Boolean> = _safeModeActive.asStateFlow()

    @Volatile var isWebSessionSetupRunning: Boolean = false

    fun installUncaughtHandler() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        if (previous is AioUncaughtHandler) return
        Thread.setDefaultUncaughtExceptionHandler(AioUncaughtHandler(previous))
    }

    private inner class AioUncaughtHandler(
        private val delegate: Thread.UncaughtExceptionHandler?
    ) : Thread.UncaughtExceptionHandler {
        override fun uncaughtException(t: Thread, e: Throwable) {
            recordCrash(t.name, e)
            delegate?.uncaughtException(t, e)
        }
    }

    fun recordCrash(threadName: String, error: Throwable) {
        runCatching {
            val now = System.currentTimeMillis()
            val launchMs = prefs.getLong(KEY_LAST_LAUNCH_MS, now)
            val prevCrashMs = prefs.getLong(KEY_LAST_CRASH_MS, 0L)
            val prevCount = prefs.getInt(KEY_CRASH_STREAK, 0)
            val withinWindow = (now - launchMs) <= 60_000L || (now - prevCrashMs) <= 60_000L
            val nextCount = if (withinWindow) prevCount + 1 else 1
            val enterSafeMode = nextCount >= 2 && (isWebSessionSetupRunning || (now - launchMs) <= 60_000L)

            prefs.edit()
                .putLong(KEY_LAST_CRASH_MS, now)
                .putInt(KEY_CRASH_STREAK, nextCount)
                .putBoolean(KEY_SAFE_MODE, enterSafeMode || prefs.getBoolean(KEY_SAFE_MODE, false))
                .apply()

            breadcrumbs.flushBlockingForCrash()
            val stackText = StabilityRedactor.redact(error.stackTraceToString().take(8000))
            val recentTrail = breadcrumbs.snapshot(50).joinToString("\n") { it.formatLine() }
            val report = buildString {
                append("AIO Crash Report · ${Date(now)}\n")
                append("Thread: $threadName\n")
                append("WebSessionSetupActive: $isWebSessionSetupRunning · Streak: $nextCount\n\n")
                append("--- Stack Trace ---\n").append(stackText).append("\n\n")
                append("--- Last 50 Diagnostic Lines ---\n").append(recentTrail).append('\n')
            }
            crashFile.writeText(report)
            if (enterSafeMode) _safeModeActive.value = true
        }
    }

    fun markAppLaunched() {
        val now = System.currentTimeMillis()
        val lastCrash = prefs.getLong(KEY_LAST_CRASH_MS, 0L)
        if (lastCrash > 0L && now - lastCrash > 120_000L && !prefs.getBoolean(KEY_SAFE_MODE, false)) {
            prefs.edit().putInt(KEY_CRASH_STREAK, 0).apply()
        }
        prefs.edit().putLong(KEY_LAST_LAUNCH_MS, now).apply()
        _safeModeActive.value = computeSafeModeActive()
    }

    fun clearSafeMode() {
        prefs.edit()
            .putBoolean(KEY_SAFE_MODE, false)
            .putInt(KEY_CRASH_STREAK, 0)
            .apply()
        _safeModeActive.value = false
    }

    fun readLastCrashReport(): String {
        val crashText = if (crashFile.exists()) runCatching { crashFile.readText() }.getOrDefault("") else ""
        val watchdogFile = File(crashDir, "anr_watchdog.log")
        val watchdogText = if (watchdogFile.exists()) runCatching { watchdogFile.readText() }.getOrDefault("") else ""
        return buildString {
            if (crashText.isNotBlank()) append(crashText)
            if (watchdogText.isNotBlank()) {
                if (isNotBlank()) append("\n\n")
                append(watchdogText)
            }
            if (isBlank()) append("No crash or watchdog stall recorded.")
        }
    }

    fun clearReports() {
        runCatching { crashFile.delete() }
        runCatching { File(crashDir, "anr_watchdog.log").delete() }
        clearSafeMode()
    }

    private fun computeSafeModeActive(): Boolean = prefs.getBoolean(KEY_SAFE_MODE, false)

    companion object {
        private const val PREFS_NAME = "aio_stability_prefs"
        private const val KEY_LAST_LAUNCH_MS = "last_launch_ms"
        private const val KEY_LAST_CRASH_MS = "last_crash_ms"
        private const val KEY_CRASH_STREAK = "crash_streak"
        private const val KEY_SAFE_MODE = "web_session_safe_mode"
    }
}

/**
 * Registry invoked by Application.onTrimMemory / onLowMemory so bitmaps/previews/caches are
 * released immediately under Android 8.1 memory pressure without losing state.
 */
object MemoryPressureRegistry {
    private val listeners = CopyOnWriteArrayList<(Int) -> Unit>()

    fun register(onTrim: (Int) -> Unit) {
        listeners.addIfAbsent(onTrim)
    }

    fun unregister(onTrim: (Int) -> Unit) {
        listeners.remove(onTrim)
    }

    fun dispatchTrim(level: Int) {
        listeners.forEach { listener ->
            runCatching { listener(level) }
        }
    }
}
