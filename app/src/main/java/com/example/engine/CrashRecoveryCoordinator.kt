package com.example.engine

import com.example.data.local.AgentPersistenceDao
import com.example.data.local.AgentRunEntity
import com.example.data.local.AgentStepCheckpointEntity
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

/**
 * Structured runtime repair payload routed from the GameWindow / Pre-render Inspector back into
 * the active chat thread without resetting conversation state.
 */
data class AioRepairRequest(
    val title: String,
    val sourceFile: String = "index.html",
    val errors: List<String> = emptyList(),
    val lineNumber: Int? = null,
    val symbolName: String? = null,
    val codeSnippet: String = "",
    val stackTrace: String = "",
    val conversationId: String? = null
) {
    fun buildRepairPrompt(): String = buildString {
        append("Fix the runtime issue in `").append(sourceFile.ifBlank { "index.html" }).append("`")
        if (title.isNotBlank()) append(" (").append(title).append(")")
        append(".\n")
        if (lineNumber != null) append("- Line: `").append(lineNumber).append("`\n")
        if (!symbolName.isNullOrBlank()) append("- Symbol: symbol=`").append(symbolName).append("`\n")
        if (errors.isNotEmpty()) {
            append("- Errors:\n")
            errors.take(6).forEach { err ->
                append("  - ").append(err.trim()).append('\n')
            }
        }
        if (codeSnippet.isNotBlank()) {
            append("\nRelevant snippet:\n```\n").append(codeSnippet.trim().take(1200)).append("\n```\n")
        }
        if (stackTrace.isNotBlank()) {
            append("\nRecent console/stack:\n```\n").append(stackTrace.trim().take(1000)).append("\n```\n")
        }
        append("\nPatch the root cause cleanly and verify before returning.")
    }.trim()
}

data class WatchdogDecision(
    val allowed: Boolean,
    val abortReason: String? = null
)

/**
 * Guards agentic tool loops and streaming calls against runaway loops, repeated identical calls,
 * and silent stalls.
 */
class ToolLoopWatchdog(
    private val maxToolCallsPerTurn: Int = DEFAULT_MAX_TOOL_CALLS_PER_TURN,
    private val maxIdenticalCalls: Int = DEFAULT_MAX_IDENTICAL_CALLS,
    private val maxZeroProgressRounds: Int = DEFAULT_MAX_ZERO_PROGRESS_ROUNDS,
    private val streamStallTimeoutMs: Long = DEFAULT_STREAM_STALL_TIMEOUT_MS
) {
    private var totalCalls = 0
    private val callCounts = mutableMapOf<String, Int>()
    private var zeroProgressRounds = 0
    private var lastProgressSignature: String? = null

    @Volatile
    private var lastActivityMs: Long = System.currentTimeMillis()

    fun markStreamActivity(nowMs: Long = System.currentTimeMillis()) {
        lastActivityMs = nowMs
    }

    fun isStreamStalled(nowMs: Long = System.currentTimeMillis()): Boolean =
        (nowMs - lastActivityMs) > streamStallTimeoutMs

    fun recordToolCall(toolName: String, rawArgsJson: String): WatchdogDecision {
        totalCalls++
        if (totalCalls > maxToolCallsPerTurn) {
            return WatchdogDecision(
                allowed = false,
                abortReason = "MAX_TOOL_CALLS_REACHED: Reached $maxToolCallsPerTurn-call limit — tap Continue to resume."
            )
        }
        val key = "${toolName.trim().lowercase()}:${rawArgsJson.trim().hashCode()}"
        val count = (callCounts[key] ?: 0) + 1
        callCounts[key] = count
        if (count >= maxIdenticalCalls) {
            return WatchdogDecision(
                allowed = false,
                abortReason = "IDENTICAL_TOOL_LOOP: Stopped after repeating `$toolName` $count times with identical arguments."
            )
        }
        return WatchdogDecision(allowed = true)
    }

    fun recordRoundProgress(progressSignature: String): WatchdogDecision {
        val prev = lastProgressSignature
        lastProgressSignature = progressSignature
        if (prev == null || prev != progressSignature) {
            zeroProgressRounds = 0
            return WatchdogDecision(allowed = true)
        }
        zeroProgressRounds++
        if (zeroProgressRounds >= maxZeroProgressRounds) {
            return WatchdogDecision(
                allowed = false,
                abortReason = "ZERO_PROGRESS_LOOP: Paused after $maxZeroProgressRounds rounds with no file/plan progress."
            )
        }
        return WatchdogDecision(allowed = true)
    }

    companion object {
        const val DEFAULT_MAX_TOOL_CALLS_PER_TURN = 25
        const val DEFAULT_MAX_TOOL_CALLS_BUILD = 80
        const val DEFAULT_MAX_TOOL_CALLS_CHAT = 16
        const val DEFAULT_MAX_IDENTICAL_CALLS = 3
        const val DEFAULT_MAX_ZERO_PROGRESS_ROUNDS = 4
        const val DEFAULT_STREAM_STALL_TIMEOUT_MS = 65_000L
    }
}

/**
 * Inspects Room-persisted agent_runs on app relaunch and recovers any interrupted RUNNING work
 * from its last durable step checkpoint so crashes or background kills lose zero progress.
 */
data class RecoverableAgentRun(
    val run: AgentRunEntity,
    val checkpoints: List<AgentStepCheckpointEntity>,
    val nextPendingStep: AgentStepCheckpointEntity?
)

class CrashRecoveryCoordinator(
    private val dao: AgentPersistenceDao? = null
) {
    suspend fun findInterruptedRuns(): List<RecoverableAgentRun> {
        val activeDao = dao ?: return emptyList()
        val active = activeDao.listActiveRuns()
        return active.map { run ->
            val cps = activeDao.listCheckpointsForRun(run.runId)
            val next = cps.firstOrNull { it.status == "RUNNING" || it.status == "PENDING" }
            RecoverableAgentRun(run = run, checkpoints = cps, nextPendingStep = next)
        }
    }

    suspend fun markPausedForRecovery(runId: String) {
        val activeDao = dao ?: return
        val existing = activeDao.getRunById(runId) ?: return
        activeDao.upsertRun(existing.copy(status = "PAUSED", updatedAtMillis = System.currentTimeMillis()))
    }

    suspend fun markCancelled(runId: String) {
        val activeDao = dao ?: return
        val existing = activeDao.getRunById(runId) ?: return
        activeDao.upsertRun(existing.copy(status = "CANCELLED", updatedAtMillis = System.currentTimeMillis()))
    }

    companion object {
        private val RETRY_SECONDS_RE = Regex(
            """retry\s*(?:after|in)\s*(\d+(?:\.\d+)?)\s*(ms|milliseconds?|s|sec|seconds?|m|min|minutes?|h|hr|hours?)?""",
            RegexOption.IGNORE_CASE
        )

        fun parseRetryAfterMillis(
            headerValue: String? = null,
            errorMessage: String? = null,
            defaultMs: Long = 45_000L
        ): Long {
            val hdr = headerValue?.trim().orEmpty()
            if (hdr.isNotBlank()) {
                hdr.toLongOrNull()?.let { sec ->
                    if (sec > 0L) return (sec * 1000L).coerceIn(1_000L, 24L * 60L * 60L * 1000L)
                }
                val parsedDate = runCatching {
                    SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss z", Locale.US).apply {
                        timeZone = TimeZone.getTimeZone("GMT")
                    }.parse(hdr)?.time
                }.getOrNull()
                if (parsedDate != null) {
                    val delta = parsedDate - System.currentTimeMillis()
                    if (delta > 0L) return delta.coerceIn(1_000L, 24L * 60L * 60L * 1000L)
                }
            }

            val msg = errorMessage.orEmpty()
            if (msg.isNotBlank()) {
                val m = RETRY_SECONDS_RE.find(msg)
                if (m != null) {
                    val value = m.groupValues[1].toDoubleOrNull() ?: 0.0
                    val unit = m.groupValues[2].lowercase()
                    val mult = when {
                        unit.startsWith("ms") || unit.startsWith("millisecond") -> 1.0
                        unit.startsWith("h") -> 3_600_000.0
                        unit.startsWith("m") -> 60_000.0
                        else -> 1_000.0
                    }
                    val ms = (value * mult).toLong()
                    if (ms > 0L) return ms.coerceIn(1_000L, 24L * 60L * 60L * 1000L)
                }
            }

            return defaultMs.coerceIn(1_000L, 24L * 60L * 60L * 1000L)
        }

        fun formatCooldownRemaining(resetAtMillis: Long, nowMillis: Long = System.currentTimeMillis()): String {
            val remainingSec = ((resetAtMillis - nowMillis) / 1000L).coerceAtLeast(0L)
            if (remainingSec <= 0L) return "ready"
            val hours = remainingSec / 3600L
            val mins = (remainingSec % 3600L) / 60L
            val secs = remainingSec % 60L
            return when {
                hours > 0L -> "${hours}h ${mins}m"
                mins > 0L -> "${mins}m ${secs}s"
                else -> "${secs}s"
            }
        }
    }
}
