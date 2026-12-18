package com.example.gemini.android

import android.content.Context
import com.example.BuildConfig
import com.example.core.stability.BreadcrumbLog
import com.example.gemini.protocol.GeminiErrorCode
import com.example.gemini.protocol.ProtocolRedactor
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

data class DiagnosticsMetrics(
    val lastBootstrapMs: Long = 0L,
    val lastTtftMs: Long = 0L,
    val lastTokensPerSec: Float = 0f,
    val lastRecoveryTimeMs: Long = 0L,
    val totalBytesTransferred: Long = 0L,
    val sessionLongevityHours: Float = 0f,
    val failureCounts: Map<GeminiErrorCode, Int> = emptyMap(),
    val lastVoiceStageSummary: String = ""
)

/**
 * Developer-Mode / Debug Diagnostics & Redacted Raw Frame Logger.
 * All frames, errors, and diagnostic lines pass through [ProtocolRedactor] before disk or UI.
 */
class DiagnosticsLogger(
    context: Context,
    private val breadcrumbs: BreadcrumbLog
) {
    private val appContext = context.applicationContext
    private val dir = File(appContext.filesDir, "aio_stability").apply { mkdirs() }
    private val frameLogFile = File(dir, "redacted_frames.log")
    private val lock = Any()

    private val _recentEvents = MutableStateFlow<List<String>>(emptyList())
    val recentEvents: StateFlow<List<String>> = _recentEvents.asStateFlow()

    private val _rawFrameSamples = MutableStateFlow<List<String>>(emptyList())
    val rawFrameSamples: StateFlow<List<String>> = _rawFrameSamples.asStateFlow()

    private val _metrics = MutableStateFlow(DiagnosticsMetrics())
    val metrics: StateFlow<DiagnosticsMetrics> = _metrics.asStateFlow()

    private val bytesCounter = AtomicLong(0L)
    private val failuresMap = ConcurrentHashMap<GeminiErrorCode, Int>()

    @Volatile
    var rawFrameCaptureEnabled: Boolean = BuildConfig.DEBUG

    fun logEvent(tag: String, message: String, developerMode: Boolean = BuildConfig.DEBUG) {
        val redacted = ProtocolRedactor.redact(message.trim().take(360))
        breadcrumbs.record(tag, redacted)
        val ts = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
        val line = "[$ts] $tag: $redacted"
        synchronized(lock) {
            _recentEvents.value = (_recentEvents.value + line).takeLast(120)
        }
        if (developerMode && rawFrameCaptureEnabled) {
            // Only metadata-level diagnostics persisted here
        }
    }

    fun recordRawFrameSample(sourceTag: String, rawFrame: String, developerMode: Boolean = BuildConfig.DEBUG) {
        if (!developerMode && !BuildConfig.DEBUG) return
        val safe = ProtocolRedactor.redactFrameSample(rawFrame, maxChars = 2048)
        val ts = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
        val block = "=== [$ts] $sourceTag ===\n$safe"
        synchronized(lock) {
            _rawFrameSamples.value = (_rawFrameSamples.value + block).takeLast(24)
            runCatching {
                val existing = if (frameLogFile.exists()) frameLogFile.readText().takeLast(32_000) else ""
                frameLogFile.writeText((existing + "\n" + block).takeLast(48_000))
            }
        }
    }

    fun recordBootstrapMs(ms: Long) {
        _metrics.value = _metrics.value.copy(lastBootstrapMs = ms.coerceAtLeast(0L))
    }

    fun recordTurnPerformance(ttftMs: Long, tokensPerSec: Float, bytes: Long) {
        val totalBytes = bytesCounter.addAndGet(bytes.coerceAtLeast(0L))
        _metrics.value = _metrics.value.copy(
            lastTtftMs = ttftMs.coerceAtLeast(0L),
            lastTokensPerSec = tokensPerSec.coerceAtLeast(0f),
            totalBytesTransferred = totalBytes
        )
    }

    fun recordBytesTransferred(bytes: Long) {
        val total = bytesCounter.addAndGet(bytes.coerceAtLeast(0L))
        _metrics.value = _metrics.value.copy(totalBytesTransferred = total)
    }

    fun recordRecoveryMs(ms: Long) {
        _metrics.value = _metrics.value.copy(lastRecoveryTimeMs = ms.coerceAtLeast(0L))
    }

    fun recordFailure(code: GeminiErrorCode) {
        val next = (failuresMap[code] ?: 0) + 1
        failuresMap[code] = next
        _metrics.value = _metrics.value.copy(failureCounts = failuresMap.toMap())
    }

    fun recordVoiceStages(summary: String) {
        _metrics.value = _metrics.value.copy(lastVoiceStageSummary = ProtocolRedactor.redact(summary))
    }

    fun buildCopyableDiagnosticReport(lastCrashReport: String): String = buildString {
        val m = _metrics.value
        append("# AIO Diagnostics Report\n")
        append("Bootstrap: ${m.lastBootstrapMs}ms · TTFT: ${m.lastTtftMs}ms · Speed: ${"%.1f".format(m.lastTokensPerSec)} tok/s\n")
        append("Bytes transferred: ${m.totalBytesTransferred} · Failures: ${m.failureCounts}\n")
        if (m.lastVoiceStageSummary.isNotBlank()) {
            append("Voice stages: ${m.lastVoiceStageSummary}\n")
        }
        append("\n## Recent Redacted Events (last 50)\n")
        _recentEvents.value.takeLast(50).forEach { append(it).append('\n') }
        append("\n## Last Crash / Watchdog Report\n")
        append(ProtocolRedactor.redact(lastCrashReport))
    }

    fun clearLogs() {
        synchronized(lock) {
            _recentEvents.value = emptyList()
            _rawFrameSamples.value = emptyList()
            runCatching { frameLogFile.delete() }
        }
    }
}
