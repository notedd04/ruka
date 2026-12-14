package com.example.engine

import java.security.MessageDigest
import java.util.Locale

data class ToolWatchdogDecision(
    val allowed: Boolean,
    val abortReason: String? = null,
    val totalCallsSoFar: Int = 0,
    val identicalCount: Int = 0
)

/**
 * Runtime Loop Watchdog & Structured Same-Chat Repair Payload (TRD v22 Tickets 6 & 8).
 *
 * Protects AIO's agentic execution loop from infinite tool loops and silent stream hangs:
 * - Aborts when the same tool invocation hash is emitted 3 times (`maxIdenticalCalls = 3`)
 * - Caps total tool calls per turn (`maxToolCallsPerTurn = 25`)
 * - Detects stalled streams after 60s of zero stream tokens/events (`streamStallTimeoutMs = 60_000L`)
 */
class ToolLoopWatchdog(
    val maxToolCallsPerTurn: Int = DEFAULT_MAX_TOOL_CALLS_PER_TURN,
    val maxIdenticalCalls: Int = DEFAULT_MAX_IDENTICAL_CALLS,
    val streamStallTimeoutMs: Long = DEFAULT_STREAM_STALL_TIMEOUT_MS
) {
    private var totalCalls: Int = 0
    private val hashCounts = mutableMapOf<String, Int>()
    @Volatile
    var lastStreamActivityAtMs: Long = System.currentTimeMillis()
        private set

    fun markStreamActivity(nowMs: Long = System.currentTimeMillis()) {
        lastStreamActivityAtMs = nowMs
    }

    fun isStreamStalled(nowMs: Long = System.currentTimeMillis()): Boolean =
        (nowMs - lastStreamActivityAtMs) >= streamStallTimeoutMs

    fun recordToolCall(toolName: String, normalizedArgs: String): ToolWatchdogDecision {
        totalCalls++
        if (totalCalls > maxToolCallsPerTurn) {
            return ToolWatchdogDecision(
                allowed = false,
                abortReason = "LOOP_CAP_EXCEEDED: Aborted after reaching max $maxToolCallsPerTurn tool calls in this turn.",
                totalCallsSoFar = totalCalls,
                identicalCount = 0
            )
        }
        val sigHash = hashSignature(toolName.trim().lowercase(Locale.ROOT) + "::" + normalizedArgs.trim())
        val count = (hashCounts[sigHash] ?: 0) + 1
        hashCounts[sigHash] = count
        if (count >= maxIdenticalCalls) {
            return ToolWatchdogDecision(
                allowed = false,
                abortReason = "IDENTICAL_TOOL_LOOP: '$toolName' was repeated $count times with identical arguments. Stopping loop cleanly.",
                totalCallsSoFar = totalCalls,
                identicalCount = count
            )
        }
        return ToolWatchdogDecision(
            allowed = true,
            abortReason = null,
            totalCallsSoFar = totalCalls,
            identicalCount = count
        )
    }

    companion object {
        const val DEFAULT_MAX_TOOL_CALLS_PER_TURN = 25
        const val DEFAULT_MAX_IDENTICAL_CALLS = 3
        const val DEFAULT_STREAM_STALL_TIMEOUT_MS = 60_000L

        fun hashSignature(input: String): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
            return digest.take(8).joinToString("") { "%02x".format(it) }
        }
    }
}

/**
 * Structured error payload emitted from Console / Pre-render Inspector so "Fix in Chat"
 * lands cleanly inside the SAME active conversation with symbol/line/snippet context.
 */
data class AioRepairRequest(
    val title: String,
    val sourceFile: String = "index.html",
    val errors: List<String>,
    val lineNumber: Int? = null,
    val symbolName: String? = null,
    val codeSnippet: String = "",
    val stackTrace: String = "",
    val conversationId: String? = null
) {
    fun buildRepairPrompt(): String = buildString {
        append("Repair the following verified runtime/static error(s) in \"$title\" ($sourceFile) ")
        append("inside THIS same conversation.\n")
        append("Instructions:\n")
        append("1. Inspect the active index first via `get_index_overview` / `read_symbol` / `read_region` — NEVER rewrite untouched features.\n")
        append("2. Preserve the app identity lock (name/icon/palette) and all existing working features.\n")
        append("3. Patch incrementally via `patch_symbol` / `patch_region` / `apply_patch` (or return the corrected creation fence if single-file HTML/AIO) and run `validate_index`.\n\n")
        append("Reported Errors (${errors.size}):\n")
        errors.filter { it.isNotBlank() }.distinct().take(8).forEach { err ->
            append("- ").append(err).append('\n')
        }
        if (lineNumber != null || !symbolName.isNullOrBlank()) {
            append("\nMapped Location: ")
            if (!symbolName.isNullOrBlank()) append("symbol=`").append(symbolName).append("` ")
            if (lineNumber != null) append("at L").append(lineNumber)
            append('\n')
        }
        if (codeSnippet.isNotBlank()) {
            append("\nOffending Code Window:\n```html\n")
            append(codeSnippet.trim())
            append("\n```\n")
        }
        if (stackTrace.isNotBlank()) {
            append("\nConsole / Stack Context:\n```\n")
            append(stackTrace.trim().take(1200))
            append("\n```\n")
        }
    }
}

object CrashRecoveryCoordinator {

    /** Parses `Retry-After` duration in milliseconds from header value or HTTP error text. */
    fun parseRetryAfterMillis(headerValue: String?, errorMessage: String? = null, defaultMs: Long = 45_000L): Long {
        val cleanHeader = headerValue?.trim().orEmpty()
        if (cleanHeader.isNotBlank()) {
            cleanHeader.toLongOrNull()?.let { sec ->
                return (sec * 1000L).coerceIn(2_000L, 86_400_000L)
            }
        }
        val msg = errorMessage.orEmpty()
        Regex("""retry\s+in\s+(\d+)\s*([smh])""", RegexOption.IGNORE_CASE).find(msg)?.let { m ->
            val n = m.groupValues[1].toLongOrNull() ?: return@let
            val unit = m.groupValues[2].lowercase(Locale.ROOT)
            val ms = when (unit) {
                "h" -> n * 3_600_000L
                "m" -> n * 60_000L
                else -> n * 1_000L
            }
            return ms.coerceIn(2_000L, 86_400_000L)
        }
        Regex("""(\d+)\s*s\s*remaining""", RegexOption.IGNORE_CASE).find(msg)?.let { m ->
            val sec = m.groupValues[1].toLongOrNull()
            if (sec != null) return (sec * 1000L).coerceIn(2_000L, 86_400_000L)
        }
        return defaultMs
    }

    /** Formats remaining cooldown duration cleanly without any commercial upsell copy. */
    fun formatCooldownRemaining(resetAtMillis: Long, nowMillis: Long = System.currentTimeMillis()): String {
        val remSec = ((resetAtMillis - nowMillis) / 1000L).coerceAtLeast(0L)
        if (remSec <= 0L) return "ready"
        val hrs = remSec / 3600L
        val mins = (remSec % 3600L) / 60L
        val secs = remSec % 60L
        return when {
            hrs > 0L -> "${hrs}h ${mins}m"
            mins > 0L -> "${mins}m ${secs}s"
            else -> "${secs}s"
        }
    }
}
