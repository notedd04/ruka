package com.example.engine

import android.content.Context
import android.content.Intent
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn

/**
 * Client-side coordinator running in the UI process.
 *
 * Dispatches full AI turns to [AiWorkerProcessService] in `:workstation_engine`,
 * tails real-time streamed journal snapshots from disk, resolves interactive tool gates across processes,
 * and seamlessly reconnects when AIO restarts after a crash or process death.
 */
class AiWorkerCoordinator(private val context: Context) {

    /**
     * Enqueues a full autonomous AI turn inside the isolated `:workstation_engine` OS process.
     * Persists both the serialized payload and initial journal synchronously before firing the
     * foreground service so a rapid UI death never loses the turn.
     */
    fun enqueueTurnExecution(request: AiWorkerTurnRequest) {
        AiWorkerTurnRequest.writeDisk(context, request)
        val initialSnapshot = AiWorkerJournalSnapshot(
            taskId = request.taskId,
            conversationId = request.conversationId,
            projectId = request.projectId,
            promptSummary = request.userTextSummary.take(120),
            modelId = request.model.id,
            status = AiWorkerTaskStatus.INITIALIZING,
            startedAtMillis = System.currentTimeMillis(),
            updatedAtMillis = System.currentTimeMillis()
        )
        AiWorkerProcessService.writeJournalDisk(context, initialSnapshot)

        val intent = Intent(context, AiWorkerProcessService::class.java).apply {
            action = AiWorkerProcessService.ACTION_EXECUTE_TURN
            putExtra(AiWorkerProcessService.EXTRA_TASK_ID, request.taskId)
            putExtra(AiWorkerProcessService.EXTRA_CONVERSATION_ID, request.conversationId)
            putExtra(AiWorkerProcessService.EXTRA_PROJECT_ID, request.projectId)
            putExtra(AiWorkerProcessService.EXTRA_PROMPT_SUMMARY, request.userTextSummary.take(120))
            putExtra(AiWorkerProcessService.EXTRA_MODEL_ID, request.model.id)
        }
        dispatchServiceIntent(intent, requiresForeground = true)
    }

    fun resolveToolGate(
        messageId: String,
        toolId: String,
        approved: Boolean,
        detail: String
    ) {
        val intent = Intent(context, AiWorkerProcessService::class.java).apply {
            action = AiWorkerProcessService.ACTION_RESOLVE_TOOL_GATE
            putExtra(AiWorkerProcessService.EXTRA_APPROVAL_MSG_ID, messageId)
            putExtra(AiWorkerProcessService.EXTRA_APPROVAL_TOOL_ID, toolId)
            putExtra(AiWorkerProcessService.EXTRA_APPROVAL_GRANTED, approved)
            putExtra(AiWorkerProcessService.EXTRA_APPROVAL_DETAIL, detail)
        }
        dispatchServiceIntent(intent, requiresForeground = false)
    }

    fun markErrorConsumed(taskId: String) {
        val current = getActiveTask() ?: return
        if (current.taskId == taskId && !current.errorConsumed) {
            AiWorkerProcessService.writeJournalDisk(
                context,
                current.copy(errorConsumed = true, updatedAtMillis = System.currentTimeMillis())
            )
        }
    }

    fun startWorkerTurn(
        taskId: String,
        conversationId: String,
        projectId: String,
        promptSummary: String,
        modelId: String
    ) {
        val intent = Intent(context, AiWorkerProcessService::class.java).apply {
            action = AiWorkerProcessService.ACTION_START_TASK
            putExtra(AiWorkerProcessService.EXTRA_TASK_ID, taskId)
            putExtra(AiWorkerProcessService.EXTRA_CONVERSATION_ID, conversationId)
            putExtra(AiWorkerProcessService.EXTRA_PROJECT_ID, projectId)
            putExtra(AiWorkerProcessService.EXTRA_PROMPT_SUMMARY, promptSummary.take(120))
            putExtra(AiWorkerProcessService.EXTRA_MODEL_ID, modelId)
        }
        dispatchServiceIntent(intent, requiresForeground = true)
    }

    fun updateWorkerStream(
        taskId: String,
        streamDelta: String = "",
        fullBuffer: String? = null,
        reasoningText: String? = null,
        status: AiWorkerTaskStatus = AiWorkerTaskStatus.STREAMING
    ) {
        val intent = Intent(context, AiWorkerProcessService::class.java).apply {
            action = AiWorkerProcessService.ACTION_UPDATE_STREAM
            putExtra(AiWorkerProcessService.EXTRA_TASK_ID, taskId)
            if (streamDelta.isNotEmpty()) putExtra(AiWorkerProcessService.EXTRA_STREAM_DELTA, streamDelta)
            if (fullBuffer != null) putExtra(AiWorkerProcessService.EXTRA_STREAM_FULL, fullBuffer)
            if (reasoningText != null) putExtra(AiWorkerProcessService.EXTRA_REASONING_TEXT, reasoningText)
            putExtra(AiWorkerProcessService.EXTRA_TASK_STATUS, status.name)
        }
        if (!dispatchServiceIntent(intent, requiresForeground = false)) {
            val current = getActiveTask()
            if (current != null && current.taskId == taskId) {
                AiWorkerProcessService.writeJournalDisk(
                    context,
                    current.copy(
                        status = status,
                        streamedText = fullBuffer ?: (current.streamedText + streamDelta),
                        reasoningText = reasoningText ?: current.reasoningText,
                        updatedAtMillis = System.currentTimeMillis()
                    )
                )
            }
        }
    }

    fun completeWorkerTurn(
        taskId: String,
        errorMessage: String? = null
    ) {
        val intent = Intent(context, AiWorkerProcessService::class.java).apply {
            action = AiWorkerProcessService.ACTION_COMPLETE_TASK
            putExtra(AiWorkerProcessService.EXTRA_TASK_ID, taskId)
            if (!errorMessage.isNullOrBlank()) {
                putExtra(AiWorkerProcessService.EXTRA_ERROR_MESSAGE, errorMessage)
            }
        }
        if (!dispatchServiceIntent(intent, requiresForeground = false)) {
            val current = getActiveTask()
            if (current != null && current.taskId == taskId) {
                val isFail = !errorMessage.isNullOrBlank()
                AiWorkerProcessService.writeJournalDisk(
                    context,
                    current.copy(
                        status = if (isFail) AiWorkerTaskStatus.FAILED else AiWorkerTaskStatus.COMPLETED,
                        errorMessage = errorMessage,
                        updatedAtMillis = System.currentTimeMillis(),
                        completedAtMillis = System.currentTimeMillis()
                    )
                )
            }
        }
    }

    fun cancelWorkerTurn(taskId: String = "") {
        val current = getActiveTask()
        if (current != null && current.isOngoing() && (taskId.isBlank() || current.taskId == taskId)) {
            AiWorkerProcessService.writeJournalDisk(
                context,
                current.copy(
                    status = AiWorkerTaskStatus.CANCELLED,
                    toolStatus = null,
                    pendingApprovalMsgId = "",
                    pendingApprovalToolId = "",
                    updatedAtMillis = System.currentTimeMillis(),
                    completedAtMillis = System.currentTimeMillis()
                )
            )
        }
        val intent = Intent(context, AiWorkerProcessService::class.java).apply {
            action = AiWorkerProcessService.ACTION_CANCEL_TASK
            putExtra(AiWorkerProcessService.EXTRA_TASK_ID, taskId)
        }
        dispatchServiceIntent(intent, requiresForeground = false)
    }

    fun getActiveTask(): AiWorkerJournalSnapshot? =
        AiWorkerProcessService.readJournalDisk(context)

    fun clearActiveTask() {
        AiWorkerProcessService.clearJournalDisk(context)
    }

    fun isHeartbeatStale(
        snapshot: AiWorkerJournalSnapshot,
        nowMillis: Long = System.currentTimeMillis(),
        staleThresholdMs: Long = 25_000L
    ): Boolean {
        if (!snapshot.isOngoing()) return false
        return (nowMillis - snapshot.updatedAtMillis) > staleThresholdMs
    }

    /**
     * Inspects if an ongoing or freshly finished turn was left in the background worker process.
     * Returns the snapshot if it matches the active conversation (or global when conversationId is blank)
     * and was active within 15 minutes.
     */
    fun findRecoverableTurn(conversationId: String = ""): AiWorkerJournalSnapshot? {
        val current = getActiveTask() ?: return null
        val now = System.currentTimeMillis()
        if (now - current.updatedAtMillis > 15 * 60 * 1000L) {
            clearActiveTask()
            return null
        }
        if (conversationId.isNotBlank() && current.conversationId.isNotBlank() && current.conversationId != conversationId) {
            return null
        }
        return current
    }

    /**
     * Emits journal updates as the worker in `:workstation_engine` writes to disk.
     */
    fun observeTask(taskId: String, pollIntervalMs: Long = 75L): Flow<AiWorkerJournalSnapshot?> = flow {
        var lastUpdated = -1L
        var lastStatus: AiWorkerTaskStatus? = null
        while (true) {
            val snapshot = getActiveTask()
            if (snapshot != null && snapshot.taskId == taskId) {
                if (snapshot.updatedAtMillis != lastUpdated || snapshot.status != lastStatus) {
                    lastUpdated = snapshot.updatedAtMillis
                    lastStatus = snapshot.status
                    emit(snapshot)
                }
                if (!snapshot.isOngoing()) {
                    break
                }
            } else if (snapshot == null) {
                emit(null)
                break
            } else {
                // Another task replaced this one in journal
                emit(null)
                break
            }
            delay(pollIntervalMs)
        }
    }.flowOn(Dispatchers.IO)

    private fun dispatchServiceIntent(intent: Intent, requiresForeground: Boolean): Boolean {
        return runCatching {
            if (requiresForeground && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
            true
        }.getOrDefault(false)
    }
}
