package com.example.core.stability

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.ArrayDeque
import java.util.Date
import java.util.Locale

data class DiagnosticEntry(
    val timestampMillis: Long,
    val level: String,
    val tag: String,
    val message: String
)

data class RedactedFrameSample(
    val timestampMillis: Long,
    val direction: String,
    val endpoint: String,
    val statusCode: Int,
    val redactedPayload: String
)

/**
 * Centralized redaction and diagnostic ring buffer for AIO v6.
 * Enforces Spec v2 Section 3 & 17: cookies, tokens, Authorization headers, and API keys
 * never enter logs, breadcrumbs, crash reports, or saved frame captures.
 */
object AioDiagnosticsLogger {
    private const val MAX_BREADCRUMBS = 50
    private const val MAX_DIAG_LINES = 120
    private const val MAX_FRAME_SAMPLES = 30
    private const val MAX_FRAME_CHARS = 4_000
    private const val BREADCRUMBS_FILE = "aio_breadcrumbs.json"
    private const val CRASH_LOG_FILE = "aio_last_crash.txt"
    private const val FRAMES_FILE = "aio_redacted_frames.json"

    private val lock = Any()
    private val breadcrumbs = ArrayDeque<String>(MAX_BREADCRUMBS)
    private val diagEntries = ArrayDeque<DiagnosticEntry>(MAX_DIAG_LINES)
    private val frameSamples = ArrayDeque<RedactedFrameSample>(MAX_FRAME_SAMPLES)

    private val _recentDiagnostics = MutableStateFlow<List<DiagnosticEntry>>(emptyList())
    val recentDiagnostics: StateFlow<List<DiagnosticEntry>> = _recentDiagnostics.asStateFlow()

    private val _recentFrames = MutableStateFlow<List<RedactedFrameSample>>(emptyList())
    val recentFrames: StateFlow<List<RedactedFrameSample>> = _recentFrames.asStateFlow()

    @Volatile
    private var appFilesDir: File? = null

    @Volatile
    private var frameLoggingEnabled: Boolean = false

    private val REDACTION_PATTERNS: List<Pair<Regex, String>> = listOf(
        Regex("""(Bearer\s+)[A-Za-z0-9._\-+/=]{8,}""", RegexOption.IGNORE_CASE) to "$1[REDACTED]",
        Regex("""(__Secure-[13]PSID(?:TS|CC)?|SAPISID|APISID|HSID|SSID|SIDCC|LSID|NID|AEC)\s*=\s*[^;\s"'&]+""", RegexOption.IGNORE_CASE) to "$1=[REDACTED]",
        Regex("""("?(?:__Secure-[13]PSID(?:TS|CC)?|SAPISID|APISID|HSID|SSID|SIDCC|SNlM0e|at|cookie|set-cookie|authorization)"?\s*[:=]\s*"?)([^",;\n}]+)""", RegexOption.IGNORE_CASE) to "$1[REDACTED]",
        Regex("""\bAIza[0-9A-Za-z\-_]{20,}\b""") to "[REDACTED_API_KEY]",
        Regex("""\bsk-[0-9A-Za-z\-_]{16,}\b""") to "[REDACTED_API_KEY]",
        Regex("""\bgh[pousr]_[0-9A-Za-z]{20,}\b""") to "[REDACTED_TOKEN]",
        Regex("""\bAQ\.[0-9A-Za-z\-_]{16,}\b""") to "[REDACTED_API_KEY]"
    )

    fun init(context: Context) {
        val dir = File(context.applicationContext.filesDir, "diagnostics").apply { mkdirs() }
        appFilesDir = dir
        loadPersistedBreadcrumbs(dir)
    }

    fun setFrameLoggingEnabled(enabled: Boolean) {
        frameLoggingEnabled = enabled
    }

    fun isFrameLoggingEnabled(): Boolean = frameLoggingEnabled

    fun redactSecrets(raw: String): String {
        if (raw.isEmpty()) return raw
        var result = raw
        for ((pattern, replacement) in REDACTION_PATTERNS) {
            result = pattern.replace(result, replacement)
        }
        return result
    }

    fun breadcrumb(category: String, detail: String) {
        val ts = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
        val line = "$ts [$category] ${redactSecrets(detail.take(180))}"
        synchronized(lock) {
            while (breadcrumbs.size >= MAX_BREADCRUMBS) breadcrumbs.removeFirst()
            breadcrumbs.addLast(line)
        }
    }

    fun log(level: String, tag: String, message: String) {
        val clean = redactSecrets(message.take(600))
        val entry = DiagnosticEntry(
            timestampMillis = System.currentTimeMillis(),
            level = level.uppercase(Locale.US),
            tag = tag.take(32),
            message = clean
        )
        val snapshot = synchronized(lock) {
            while (diagEntries.size >= MAX_DIAG_LINES) diagEntries.removeFirst()
            diagEntries.addLast(entry)
            diagEntries.toList()
        }
        _recentDiagnostics.value = snapshot
        breadcrumb(tag, "$level: ${clean.take(120)}")
    }

    fun recordFrame(
        direction: String,
        endpoint: String,
        statusCode: Int,
        rawPayload: String
    ) {
        if (!frameLoggingEnabled) return
        val sample = RedactedFrameSample(
            timestampMillis = System.currentTimeMillis(),
            direction = direction.take(16),
            endpoint = redactSecrets(endpoint.take(180)),
            statusCode = statusCode,
            redactedPayload = redactSecrets(rawPayload.take(MAX_FRAME_CHARS))
        )
        val snapshot = synchronized(lock) {
            while (frameSamples.size >= MAX_FRAME_SAMPLES) frameSamples.removeFirst()
            frameSamples.addLast(sample)
            frameSamples.toList()
        }
        _recentFrames.value = snapshot
        persistFramesAsync(snapshot)
    }

    fun recordCrashOrStall(title: String, throwable: Throwable?, stackLines: List<String> = emptyList()) {
        val dir = appFilesDir ?: return
        val sb = StringBuilder()
        sb.append("=== ").append(title).append(" ===\n")
        sb.append("Time: ").append(SimpleDateFormat("yyyy-MM-dd HH:mm:ss Z", Locale.US).format(Date())).append("\n")
        if (throwable != null) {
            sb.append("Exception: ").append(throwable.javaClass.name).append(": ")
                .append(redactSecrets(throwable.message.orEmpty())).append("\n")
            throwable.stackTrace.take(35).forEach { frame ->
                sb.append("  at ").append(frame).append("\n")
            }
        }
        if (stackLines.isNotEmpty()) {
            sb.append("Main thread stack:\n")
            stackLines.take(35).forEach { sb.append("  ").append(it).append("\n") }
        }
        sb.append("\n--- Breadcrumbs (last ${MAX_BREADCRUMBS}) ---\n")
        synchronized(lock) {
            breadcrumbs.forEach { sb.append(it).append("\n") }
        }
        sb.append("\n--- Diagnostics (last 50) ---\n")
        synchronized(lock) {
            diagEntries.toList().takeLast(50).forEach { e ->
                val t = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(e.timestampMillis))
                sb.append("$t ${e.level}/${e.tag}: ${e.message}\n")
            }
        }
        runCatching {
            val target = File(dir, CRASH_LOG_FILE)
            val tmp = File(dir, "$CRASH_LOG_FILE.tmp")
            tmp.writeText(redactSecrets(sb.toString()))
            tmp.renameTo(target)
        }
    }

    fun flushBreadcrumbsToDisk() {
        val dir = appFilesDir ?: return
        val snapshot = synchronized(lock) { breadcrumbs.toList() }
        runCatching {
            val arr = JSONArray()
            snapshot.forEach { arr.put(it) }
            val tmp = File(dir, "$BREADCRUMBS_FILE.tmp")
            tmp.writeText(arr.toString())
            tmp.renameTo(File(dir, BREADCRUMBS_FILE))
        }
    }

    fun readLastCrashReport(): String {
        val dir = appFilesDir ?: return ""
        val f = File(dir, CRASH_LOG_FILE)
        return if (f.isFile) runCatching { redactSecrets(f.readText()) }.getOrDefault("") else ""
    }

    fun clearCrashReport() {
        appFilesDir?.let { runCatching { File(it, CRASH_LOG_FILE).delete() } }
    }

    fun clearFrameSamples() {
        synchronized(lock) { frameSamples.clear() }
        _recentFrames.value = emptyList()
        appFilesDir?.let { runCatching { File(it, FRAMES_FILE).delete() } }
    }

    fun buildCopyableDiagnosticsReport(): String = buildString {
        appendLine("# AIO v6 Diagnostics Report")
        val crash = readLastCrashReport()
        if (crash.isNotBlank()) {
            appendLine("\n## Last Crash / Stall")
            appendLine("```")
            appendLine(crash.take(6_000))
            appendLine("```")
        }
        val entries = synchronized(lock) { diagEntries.toList().takeLast(50) }
        appendLine("\n## Recent Events (${entries.size})")
        entries.forEach { e ->
            val t = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(e.timestampMillis))
            appendLine("- `$t` **${e.level}** `${e.tag}` — ${e.message}")
        }
        val frames = synchronized(lock) { frameSamples.toList().takeLast(10) }
        if (frames.isNotEmpty()) {
            appendLine("\n## Redacted Frame Samples (${frames.size})")
            frames.forEach { f ->
                appendLine("### ${f.direction} HTTP ${f.statusCode} · ${f.endpoint}")
                appendLine("```")
                appendLine(f.redactedPayload.take(1_200))
                appendLine("```")
            }
        }
    }

    private fun loadPersistedBreadcrumbs(dir: File) {
        val f = File(dir, BREADCRUMBS_FILE)
        if (!f.isFile) return
        runCatching {
            val arr = JSONArray(f.readText())
            synchronized(lock) {
                breadcrumbs.clear()
                for (i in 0 until minOf(arr.length(), MAX_BREADCRUMBS)) {
                    breadcrumbs.addLast(redactSecrets(arr.optString(i)))
                }
            }
        }
    }

    private fun persistFramesAsync(snapshot: List<RedactedFrameSample>) {
        val dir = appFilesDir ?: return
        runCatching {
            val arr = JSONArray()
            snapshot.forEach { s ->
                arr.put(JSONObject().apply {
                    put("ts", s.timestampMillis)
                    put("dir", s.direction)
                    put("ep", s.endpoint)
                    put("code", s.statusCode)
                    put("body", s.redactedPayload)
                })
            }
            val tmp = File(dir, "$FRAMES_FILE.tmp")
            tmp.writeText(arr.toString())
            tmp.renameTo(File(dir, FRAMES_FILE))
        }
    }
}
