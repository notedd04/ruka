package com.example.engine

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.Process
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import com.example.core.AioContainer
import com.example.data.local.MessageEntity
import com.example.ui.components.EmptyReplyPromptUi
import com.example.ui.components.RateLimitAskPromptUi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

enum class AiWorkerTaskStatus {
    IDLE,
    INITIALIZING,
    STREAMING,
    AWAITING_APPROVAL,
    VERIFYING,
    COMPLETED,
    FAILED,
    CANCELLED
}

data class AiWorkerJournalSnapshot(
    val taskId: String,
    val conversationId: String,
    val projectId: String,
    val promptSummary: String,
    val modelId: String,
    val status: AiWorkerTaskStatus,
    val streamedText: String = "",
    val reasoningText: String = "",
    val toolStatus: String? = null,
    val noticeMessage: String? = null,
    val segmentsJson: String = "",
    val todosJson: String = "",
    val toolConfirmationsJson: String = "",
    val pendingApprovalMsgId: String = "",
    val pendingApprovalToolId: String = "",
    val errorCode: String? = null,
    val failedProviderId: String = "",
    val failedModelId: String = "",
    val failedModelName: String = "",
    val retryAfterMs: Long = 0L,
    val canSwitchWebAccount: Boolean = false,
    val isEmptyResponse: Boolean = false,
    val errorConsumed: Boolean = false,
    val rateLimitPromptJson: String? = null,
    val emptyReplyPromptJson: String? = null,
    val startedAtMillis: Long = System.currentTimeMillis(),
    val updatedAtMillis: Long = System.currentTimeMillis(),
    val completedAtMillis: Long? = null,
    val errorMessage: String? = null,
    val processPid: Int = Process.myPid()
) {
    fun isOngoing(): Boolean = status == AiWorkerTaskStatus.INITIALIZING ||
        status == AiWorkerTaskStatus.STREAMING ||
        status == AiWorkerTaskStatus.AWAITING_APPROVAL ||
        status == AiWorkerTaskStatus.VERIFYING

    fun toJson(): String {
        return JSONObject().apply {
            put("taskId", taskId)
            put("conversationId", conversationId)
            put("projectId", projectId)
            put("promptSummary", promptSummary)
            put("modelId", modelId)
            put("status", status.name)
            put("streamedText", streamedText)
            put("reasoningText", reasoningText)
            if (toolStatus != null) put("toolStatus", toolStatus)
            if (noticeMessage != null) put("noticeMessage", noticeMessage)
            if (segmentsJson.isNotEmpty()) put("segmentsJson", segmentsJson)
            if (todosJson.isNotEmpty()) put("todosJson", todosJson)
            if (toolConfirmationsJson.isNotEmpty()) put("toolConfirmationsJson", toolConfirmationsJson)
            if (pendingApprovalMsgId.isNotEmpty()) put("pendingApprovalMsgId", pendingApprovalMsgId)
            if (pendingApprovalToolId.isNotEmpty()) put("pendingApprovalToolId", pendingApprovalToolId)
            if (errorCode != null) put("errorCode", errorCode)
            if (failedProviderId.isNotEmpty()) put("failedProviderId", failedProviderId)
            if (failedModelId.isNotEmpty()) put("failedModelId", failedModelId)
            if (failedModelName.isNotEmpty()) put("failedModelName", failedModelName)
            if (retryAfterMs > 0L) put("retryAfterMs", retryAfterMs)
            if (canSwitchWebAccount) put("canSwitchWebAccount", true)
            if (isEmptyResponse) put("isEmptyResponse", true)
            if (errorConsumed) put("errorConsumed", true)
            if (rateLimitPromptJson != null) put("rateLimitPromptJson", rateLimitPromptJson)
            if (emptyReplyPromptJson != null) put("emptyReplyPromptJson", emptyReplyPromptJson)
            put("startedAtMillis", startedAtMillis)
            put("updatedAtMillis", updatedAtMillis)
            if (completedAtMillis != null) put("completedAtMillis", completedAtMillis)
            if (errorMessage != null) put("errorMessage", errorMessage)
            put("processPid", processPid)
        }.toString()
    }

    companion object {
        fun fromJson(raw: String): AiWorkerJournalSnapshot? = runCatching {
            val obj = JSONObject(raw)
            val st = runCatching { AiWorkerTaskStatus.valueOf(obj.getString("status")) }
                .getOrDefault(AiWorkerTaskStatus.IDLE)
            AiWorkerJournalSnapshot(
                taskId = obj.getString("taskId"),
                conversationId = obj.optString("conversationId", ""),
                projectId = obj.optString("projectId", ""),
                promptSummary = obj.optString("promptSummary", ""),
                modelId = obj.optString("modelId", ""),
                status = st,
                streamedText = obj.optString("streamedText", ""),
                reasoningText = obj.optString("reasoningText", ""),
                toolStatus = obj.optString("toolStatus", "").takeIf { it.isNotBlank() },
                noticeMessage = obj.optString("noticeMessage", "").takeIf { it.isNotBlank() },
                segmentsJson = obj.optString("segmentsJson", ""),
                todosJson = obj.optString("todosJson", ""),
                toolConfirmationsJson = obj.optString("toolConfirmationsJson", ""),
                pendingApprovalMsgId = obj.optString("pendingApprovalMsgId", ""),
                pendingApprovalToolId = obj.optString("pendingApprovalToolId", ""),
                errorCode = obj.optString("errorCode", "").takeIf { it.isNotBlank() },
                failedProviderId = obj.optString("failedProviderId", ""),
                failedModelId = obj.optString("failedModelId", ""),
                failedModelName = obj.optString("failedModelName", ""),
                retryAfterMs = obj.optLong("retryAfterMs", 0L),
                canSwitchWebAccount = obj.optBoolean("canSwitchWebAccount", false),
                isEmptyResponse = obj.optBoolean("isEmptyResponse", false),
                errorConsumed = obj.optBoolean("errorConsumed", false),
                rateLimitPromptJson = obj.optString("rateLimitPromptJson", "").takeIf { it.isNotBlank() },
                emptyReplyPromptJson = obj.optString("emptyReplyPromptJson", "").takeIf { it.isNotBlank() },
                startedAtMillis = obj.optLong("startedAtMillis", 0L),
                updatedAtMillis = obj.optLong("updatedAtMillis", 0L),
                completedAtMillis = if (obj.has("completedAtMillis")) obj.getLong("completedAtMillis") else null,
                errorMessage = obj.optString("errorMessage", "").takeIf { it.isNotBlank() },
                processPid = obj.optInt("processPid", 0)
            )
        }.getOrNull()
    }
}

/**
 * Dedicated Multi-Process Background AI Workstation Engine Service.
 *
 * Runs inside `:workstation_engine`, completely detached from AIO's UI process.
 * Executes [AiTurnEngine] inference, multi-turn tool loops, WebGL verification, and Room persistence
 * continuously even if the UI crashes, backgrounds, or is killed; writes throttled live snapshots
 * to disk so the UI process can reattach seamlessly upon restart.
 */
class AiWorkerProcessService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var activeExecutionJob: Job? = null

    @Volatile
    private var activeEngine: AiTurnEngine? = null

    @Volatile
    private var activeRequest: AiWorkerTurnRequest? = null

    @Volatile
    private var currentJournalSnapshot: AiWorkerJournalSnapshot? = null

    @Volatile
    private var lastDiskFlushMs: Long = 0L

    @Volatile
    private var heartbeatJob: Job? = null

    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null

    private val snapshotLock = Any()
    private val diskWriteLock = Any()
    private val pendingToolGateWaiters = ConcurrentHashMap<String, CompletableDeferred<Pair<Boolean, String>>>()

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureNotificationChannel(this)
    }

    override fun onDestroy() {
        heartbeatJob?.cancel()
        heartbeatJob = null
        activeExecutionJob?.cancel()
        releaseExecutionLocks()
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        if (action == null) {
            if (activeExecutionJob?.isActive == true) {
                return START_STICKY
            }
            val diskSnap = readJournalDisk(this)
            val pendingReqs = AiWorkerTurnRequest.listDisk(this)
            val resumeReq = diskSnap?.takeIf { it.isOngoing() }?.let { snap ->
                pendingReqs.firstOrNull { it.taskId == snap.taskId }
            } ?: pendingReqs.lastOrNull()
            if (resumeReq != null) {
                launchTurnInWorker(resumeReq)
                return START_STICKY
            }
            if (diskSnap != null && diskSnap.isOngoing()) {
                val interrupted = diskSnap.copy(
                    status = AiWorkerTaskStatus.FAILED,
                    toolStatus = null,
                    errorCode = "WORKER_RESTARTED",
                    errorMessage = "Background engine restarted before turn finished.",
                    updatedAtMillis = System.currentTimeMillis(),
                    completedAtMillis = System.currentTimeMillis(),
                    processPid = Process.myPid()
                )
                synchronized(snapshotLock) { currentJournalSnapshot = interrupted }
                writeJournalDisk(this, interrupted, syncToDisk = true)
            }
            scheduleGracefulStop()
            return START_NOT_STICKY
        }

        when (action) {
            ACTION_EXECUTE_TURN -> {
                val taskId = intent.getStringExtra(EXTRA_TASK_ID).orEmpty()
                if (taskId.isBlank()) return START_NOT_STICKY
                val request = AiWorkerTurnRequest.readDisk(this, taskId)
                if (request == null) {
                    val failSnapshot = AiWorkerJournalSnapshot(
                        taskId = taskId,
                        conversationId = intent.getStringExtra(EXTRA_CONVERSATION_ID).orEmpty(),
                        projectId = intent.getStringExtra(EXTRA_PROJECT_ID).orEmpty(),
                        promptSummary = intent.getStringExtra(EXTRA_PROMPT_SUMMARY).orEmpty(),
                        modelId = intent.getStringExtra(EXTRA_MODEL_ID).orEmpty(),
                        status = AiWorkerTaskStatus.FAILED,
                        errorCode = "MISSING_PAYLOAD",
                        errorMessage = "Worker payload could not be loaded.",
                        completedAtMillis = System.currentTimeMillis()
                    )
                    writeJournalDisk(this, failSnapshot)
                    scheduleGracefulStop()
                    return START_NOT_STICKY
                }
                launchTurnInWorker(request)
            }
            ACTION_RESOLVE_TOOL_GATE -> {
                val messageId = intent.getStringExtra(EXTRA_APPROVAL_MSG_ID).orEmpty()
                val toolId = intent.getStringExtra(EXTRA_APPROVAL_TOOL_ID).orEmpty()
                val approved = intent.getBooleanExtra(EXTRA_APPROVAL_GRANTED, false)
                val detail = intent.getStringExtra(EXTRA_APPROVAL_DETAIL).orEmpty()
                val key = "$messageId:$toolId"
                pendingToolGateWaiters.remove(key)?.complete(approved to detail)
            }
            ACTION_START_TASK -> {
                val taskId = intent.getStringExtra(EXTRA_TASK_ID).orEmpty()
                val convId = intent.getStringExtra(EXTRA_CONVERSATION_ID).orEmpty()
                val projId = intent.getStringExtra(EXTRA_PROJECT_ID).orEmpty()
                val prompt = intent.getStringExtra(EXTRA_PROMPT_SUMMARY).orEmpty()
                val model = intent.getStringExtra(EXTRA_MODEL_ID).orEmpty()
                if (taskId.isNotBlank()) {
                    val initial = AiWorkerJournalSnapshot(
                        taskId = taskId,
                        conversationId = convId,
                        projectId = projId,
                        promptSummary = prompt,
                        modelId = model,
                        status = AiWorkerTaskStatus.INITIALIZING,
                        startedAtMillis = System.currentTimeMillis(),
                        updatedAtMillis = System.currentTimeMillis()
                    )
                    synchronized(snapshotLock) { currentJournalSnapshot = initial }
                    writeJournalDisk(this, initial)
                    startAsForeground(initial)
                }
            }
            ACTION_UPDATE_STREAM -> {
                val taskId = intent.getStringExtra(EXTRA_TASK_ID).orEmpty()
                val deltaChunk = intent.getStringExtra(EXTRA_STREAM_DELTA).orEmpty()
                val fullBuffer = intent.getStringExtra(EXTRA_STREAM_FULL)
                val reasoning = intent.getStringExtra(EXTRA_REASONING_TEXT)
                val statusStr = intent.getStringExtra(EXTRA_TASK_STATUS)
                val newStatus = statusStr?.let { runCatching { AiWorkerTaskStatus.valueOf(it) }.getOrNull() }
                    ?: AiWorkerTaskStatus.STREAMING

                val current = readJournalDisk(this)
                if (current != null && current.taskId == taskId) {
                    val updatedText = fullBuffer ?: (current.streamedText + deltaChunk)
                    val updatedReasoning = reasoning ?: current.reasoningText
                    val updated = current.copy(
                        status = newStatus,
                        streamedText = updatedText,
                        reasoningText = updatedReasoning,
                        updatedAtMillis = System.currentTimeMillis(),
                        processPid = Process.myPid()
                    )
                    synchronized(snapshotLock) { currentJournalSnapshot = updated }
                    writeJournalDisk(this, updated)
                    updateNotification(updated)
                }
            }
            ACTION_COMPLETE_TASK -> {
                val taskId = intent.getStringExtra(EXTRA_TASK_ID).orEmpty()
                val errorMsg = intent.getStringExtra(EXTRA_ERROR_MESSAGE)
                val current = readJournalDisk(this)
                if (current != null && current.taskId == taskId) {
                    val isFail = !errorMsg.isNullOrBlank()
                    val completed = current.copy(
                        status = if (isFail) AiWorkerTaskStatus.FAILED else AiWorkerTaskStatus.COMPLETED,
                        errorMessage = errorMsg,
                        updatedAtMillis = System.currentTimeMillis(),
                        completedAtMillis = System.currentTimeMillis(),
                        processPid = Process.myPid()
                    )
                    synchronized(snapshotLock) { currentJournalSnapshot = completed }
                    writeJournalDisk(this, completed)
                }
                scheduleGracefulStop()
            }
            ACTION_CANCEL_TASK -> {
                val taskId = intent.getStringExtra(EXTRA_TASK_ID).orEmpty()
                pendingToolGateWaiters.values.forEach { it.complete(false to "Generation stopped by user") }
                pendingToolGateWaiters.clear()
                val runningJob = activeExecutionJob
                activeExecutionJob = null
                runningJob?.cancel()

                val engineSnap = activeEngine
                val reqSnap = activeRequest
                val current = synchronized(snapshotLock) { currentJournalSnapshot } ?: readJournalDisk(this)
                if (current != null && (taskId.isBlank() || current.taskId == taskId)) {
                    val cancelled = current.copy(
                        status = AiWorkerTaskStatus.CANCELLED,
                        toolStatus = null,
                        pendingApprovalMsgId = "",
                        pendingApprovalToolId = "",
                        updatedAtMillis = System.currentTimeMillis(),
                        completedAtMillis = System.currentTimeMillis(),
                        processPid = Process.myPid()
                    )
                    synchronized(snapshotLock) { currentJournalSnapshot = cancelled }
                    writeJournalDisk(this@AiWorkerProcessService, cancelled)
                }

                serviceScope.launch {
                    if (engineSnap != null && !engineSnap.hasSavedAssistantMessage()) {
                        val partialText = engineSnap.currentPartialStreamText()
                            .ifBlank { current?.streamedText.orEmpty() }
                            .trim()
                        val partialReasoning = engineSnap.currentPartialReasoningText()
                            .ifBlank { current?.reasoningText.orEmpty() }
                            .trim()
                        val convId = reqSnap?.conversationId?.takeIf { it.isNotBlank() }
                            ?: current?.conversationId.orEmpty()
                        if (partialText.isNotBlank() && convId.isNotBlank()) {
                            runCatching {
                                val container = AioContainer.getInstance(applicationContext)
                                container.database.messageDao().upsert(
                                    MessageEntity(
                                        id = "msg_${UUID.randomUUID().toString().take(10)}",
                                        conversationId = convId,
                                        role = "assistant",
                                        content = "$partialText\n\n_(Generation stopped)_",
                                        reasoningTrace = partialReasoning,
                                        providerId = reqSnap?.model?.providerId?.id ?: "gemini",
                                        modelId = reqSnap?.model?.id ?: current?.modelId.orEmpty(),
                                        tokenCount = (partialText.length / 4).coerceAtLeast(1),
                                        createdAtMillis = System.currentTimeMillis()
                                    )
                                )
                            }
                        }
                    }
                    if (reqSnap != null) AiWorkerTurnRequest.deleteDisk(this@AiWorkerProcessService, reqSnap.taskId)
                    activeEngine = null
                    activeRequest = null
                    runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
                    runCatching { stopSelf() }
                }
                return START_NOT_STICKY
            }
        }
        return START_STICKY
    }

    private fun launchTurnInWorker(request: AiWorkerTurnRequest) {
        pendingToolGateWaiters.values.forEach { it.complete(false to "Superseded by new turn") }
        pendingToolGateWaiters.clear()
        heartbeatJob?.cancel()
        heartbeatJob = null
        activeExecutionJob?.cancel()

        val initialSnapshot = AiWorkerJournalSnapshot(
            taskId = request.taskId,
            conversationId = request.conversationId,
            projectId = request.projectId,
            promptSummary = request.userTextSummary.take(120),
            modelId = request.model.id,
            status = AiWorkerTaskStatus.INITIALIZING,
            startedAtMillis = System.currentTimeMillis(),
            updatedAtMillis = System.currentTimeMillis(),
            processPid = Process.myPid()
        )
        synchronized(snapshotLock) { currentJournalSnapshot = initialSnapshot }
        writeJournalDisk(this, initialSnapshot, syncToDisk = true)
        lastDiskFlushMs = System.currentTimeMillis()
        startAsForeground(initialSnapshot)
        acquireExecutionLocks()

        activeRequest = request
        val container = AioContainer.getInstance(applicationContext)
        val engine = AiTurnEngine(container)
        activeEngine = engine

        activeExecutionJob = serviceScope.launch {
            heartbeatJob?.cancel()
            heartbeatJob = launch {
                while (true) {
                    delay(2_000L)
                    val cur = synchronized(snapshotLock) { currentJournalSnapshot }
                    if (cur != null && cur.taskId == request.taskId && cur.isOngoing()) {
                        mutateSnapshot(forceFlush = false) { snap ->
                            snap.copy(updatedAtMillis = System.currentTimeMillis())
                        }
                    }
                }
            }
            var capturedError = false
            val callbacks = object : AiTurnCallbacks {
                override fun onStatus(message: String?) {
                    val mappedStatus = when {
                        message == null -> null
                        message.contains("verif", true) ||
                            message.contains("compile", true) ||
                            message.contains("bundl", true) ||
                            message.contains("repair", true) ||
                            message.contains("dusk", true) -> AiWorkerTaskStatus.VERIFYING
                        else -> AiWorkerTaskStatus.STREAMING
                    }
                    mutateSnapshot(forceFlush = true, updateNotification = true) { cur ->
                        val nextStatus = if (cur.status == AiWorkerTaskStatus.AWAITING_APPROVAL) {
                            cur.status
                        } else {
                            mappedStatus ?: cur.status
                        }
                        cur.copy(
                            status = nextStatus,
                            toolStatus = message,
                            updatedAtMillis = System.currentTimeMillis()
                        )
                    }
                }

                override fun onNotice(message: String?) {
                    mutateSnapshot(forceFlush = true) { cur ->
                        cur.copy(
                            noticeMessage = message,
                            updatedAtMillis = System.currentTimeMillis()
                        )
                    }
                }

                override fun onStreamUpdate(
                    streamedText: String,
                    reasoningText: String,
                    segmentsJson: String,
                    todosJson: String
                ) {
                    mutateSnapshot(forceFlush = false) { cur ->
                        val nextStatus = if (cur.status == AiWorkerTaskStatus.INITIALIZING) {
                            AiWorkerTaskStatus.STREAMING
                        } else cur.status
                        cur.copy(
                            status = nextStatus,
                            streamedText = streamedText,
                            reasoningText = reasoningText,
                            segmentsJson = segmentsJson,
                            todosJson = todosJson,
                            updatedAtMillis = System.currentTimeMillis()
                        )
                    }
                }

                override fun onToolConfirmations(messageId: String, items: List<AioToolInvocation>) {
                    val encoded = AioToolInvocationJsonCodec.encodeList(items)
                    mutateSnapshot(forceFlush = true) { cur ->
                        cur.copy(
                            toolConfirmationsJson = encoded,
                            pendingApprovalMsgId = if (items.any { it.status == ToolConfirmationStatus.PENDING }) messageId else "",
                            updatedAtMillis = System.currentTimeMillis()
                        )
                    }
                }

                override suspend fun awaitToolApproval(
                    messageId: String,
                    call: AioToolInvocation,
                    detail: String
                ): Pair<Boolean, String> {
                    val key = "$messageId:${call.id}"
                    val waiter = CompletableDeferred<Pair<Boolean, String>>()
                    pendingToolGateWaiters[key]?.complete(false to "Replaced by newer check")
                    pendingToolGateWaiters[key] = waiter
                    mutateSnapshot(forceFlush = true, updateNotification = true) { cur ->
                        cur.copy(
                            status = AiWorkerTaskStatus.AWAITING_APPROVAL,
                            toolStatus = "Awaiting approval: ${call.title}",
                            pendingApprovalMsgId = messageId,
                            pendingApprovalToolId = call.id,
                            updatedAtMillis = System.currentTimeMillis()
                        )
                    }
                    val outcome = try {
                        waiter.await()
                    } finally {
                        pendingToolGateWaiters.remove(key)
                    }
                    mutateSnapshot(forceFlush = true, updateNotification = true) { cur ->
                        cur.copy(
                            status = AiWorkerTaskStatus.STREAMING,
                            pendingApprovalMsgId = "",
                            pendingApprovalToolId = "",
                            updatedAtMillis = System.currentTimeMillis()
                        )
                    }
                    return outcome
                }

                override suspend fun awaitConsent(sender: IntentSender): Boolean = false

                override fun onTurnError(
                    code: String,
                    friendlyMessage: String,
                    rawError: String,
                    isRateLimit: Boolean,
                    isAuthError: Boolean,
                    isEmptyResponse: Boolean,
                    providerId: String,
                    modelId: String,
                    modelLabel: String,
                    retryAfterMs: Long,
                    canSwitchWebAccount: Boolean
                ) {
                    capturedError = true
                    mutateSnapshot(forceFlush = true, updateNotification = true) { cur ->
                        cur.copy(
                            status = AiWorkerTaskStatus.FAILED,
                            toolStatus = null,
                            errorCode = code,
                            errorMessage = friendlyMessage,
                            failedProviderId = providerId,
                            failedModelId = modelId,
                            failedModelName = modelLabel,
                            retryAfterMs = retryAfterMs,
                            canSwitchWebAccount = canSwitchWebAccount,
                            isEmptyResponse = isEmptyResponse,
                            updatedAtMillis = System.currentTimeMillis(),
                            completedAtMillis = System.currentTimeMillis()
                        )
                    }
                }

                override fun onRateLimitAskPrompt(prompt: RateLimitAskPromptUi) {
                    val json = JSONObject().apply {
                        put("limitedModelLabel", prompt.limitedModelLabel)
                        put("fallbackModelLabel", prompt.fallbackModelLabel)
                        if (prompt.nextHealthyAccountLabel != null) {
                            put("nextHealthyAccountLabel", prompt.nextHealthyAccountLabel)
                        }
                        put("resetTimeFormatted", prompt.resetTimeFormatted)
                        put("accountLabel", prompt.accountLabel)
                        if (prompt.nextAccountId != null) put("nextAccountId", prompt.nextAccountId)
                        put("nextModelId", prompt.nextModelId)
                    }.toString()
                    mutateSnapshot(forceFlush = true) { cur ->
                        cur.copy(rateLimitPromptJson = json, updatedAtMillis = System.currentTimeMillis())
                    }
                }

                override fun onEmptyReplyPrompt(prompt: EmptyReplyPromptUi) {
                    val json = JSONObject().apply {
                        put("messageId", prompt.messageId)
                        put("userPrompt", prompt.userPrompt)
                        put("modelLabel", prompt.modelLabel)
                        put("attemptCount", prompt.attemptCount)
                        put("canContinueOnSite", prompt.canContinueOnSite)
                    }.toString()
                    mutateSnapshot(forceFlush = true) { cur ->
                        cur.copy(emptyReplyPromptJson = json, updatedAtMillis = System.currentTimeMillis())
                    }
                }
            }

            try {
                val catalogCache = com.example.ai.ProviderCatalogCache.load(applicationContext)
                val outcome = engine.executeTurn(
                    request = request,
                    catalog = catalogCache.catalog,
                    connectedProviders = catalogCache.connectedProviderIds,
                    callbacks = callbacks
                )
                val nowDone = System.currentTimeMillis()
                if (outcome.error != null && !capturedError) {
                    mutateSnapshot(forceFlush = true, updateNotification = true) { cur ->
                        cur.copy(
                            status = AiWorkerTaskStatus.FAILED,
                            toolStatus = null,
                            errorCode = cur.errorCode ?: "ERROR",
                            errorMessage = outcome.error,
                            updatedAtMillis = nowDone,
                            completedAtMillis = nowDone
                        )
                    }
                } else if (!capturedError) {
                    mutateSnapshot(forceFlush = true, updateNotification = true) { cur ->
                        cur.copy(
                            status = AiWorkerTaskStatus.COMPLETED,
                            toolStatus = null,
                            pendingApprovalMsgId = "",
                            pendingApprovalToolId = "",
                            updatedAtMillis = nowDone,
                            completedAtMillis = nowDone
                        )
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                val nowFail = System.currentTimeMillis()
                mutateSnapshot(forceFlush = true, updateNotification = true) { cur ->
                    cur.copy(
                        status = AiWorkerTaskStatus.FAILED,
                        toolStatus = null,
                        errorCode = "WORKER_EXCEPTION",
                        errorMessage = t.localizedMessage ?: "Worker encountered an unexpected error.",
                        updatedAtMillis = nowFail,
                        completedAtMillis = nowFail
                    )
                }
            } finally {
                heartbeatJob?.cancel()
                heartbeatJob = null
                releaseExecutionLocks()
                AiWorkerTurnRequest.deleteDisk(this@AiWorkerProcessService, request.taskId)
                activeEngine = null
                activeRequest = null
                scheduleGracefulStop()
            }
        }
    }

    private fun mutateSnapshot(
        forceFlush: Boolean,
        updateNotification: Boolean = false,
        transform: (AiWorkerJournalSnapshot) -> AiWorkerJournalSnapshot
    ) {
        val updated = synchronized(snapshotLock) {
            val base = currentJournalSnapshot ?: readJournalDisk(this) ?: return
            val next = transform(base).copy(processPid = Process.myPid())
            currentJournalSnapshot = next
            next
        }
        val now = System.currentTimeMillis()
        val flushIntervalMs = if (updated.streamedText.length > 16_000) 160L else 75L
        if (forceFlush) {
            lastDiskFlushMs = now
            synchronized(diskWriteLock) {
                writeJournalDisk(this, updated, syncToDisk = true)
            }
        } else if (now - lastDiskFlushMs >= flushIntervalMs) {
            lastDiskFlushMs = now
            serviceScope.launch(Dispatchers.IO) {
                val latest = synchronized(snapshotLock) { currentJournalSnapshot } ?: updated
                synchronized(diskWriteLock) {
                    writeJournalDisk(this@AiWorkerProcessService, latest, syncToDisk = false)
                }
            }
        }
        if (updateNotification) {
            updateNotification(updated)
        }
    }

    private fun acquireExecutionLocks() {
        runCatching {
            if (wakeLock == null) {
                val pm = applicationContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
                wakeLock = pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "AIO:WorkstationEngineWakeLock")?.apply {
                    setReferenceCounted(false)
                }
            }
            if (wakeLock?.isHeld == false) {
                wakeLock?.acquire(15 * 60 * 1000L)
            }
        }
        runCatching {
            if (wifiLock == null) {
                val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
                val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    WifiManager.WIFI_MODE_FULL_LOW_LATENCY
                } else {
                    @Suppress("DEPRECATION")
                    WifiManager.WIFI_MODE_FULL_HIGH_PERF
                }
                wifiLock = wm?.createWifiLock(mode, "AIO:WorkstationEngineWifiLock")?.apply {
                    setReferenceCounted(false)
                }
            }
            if (wifiLock?.isHeld == false) {
                wifiLock?.acquire()
            }
        }
    }

    private fun releaseExecutionLocks() {
        runCatching {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        }
        runCatching {
            if (wifiLock?.isHeld == true) wifiLock?.release()
        }
    }

    private fun scheduleGracefulStop() {
        serviceScope.launch {
            delay(3500)
            val afterDelay = synchronized(snapshotLock) { currentJournalSnapshot } ?: readJournalDisk(this@AiWorkerProcessService)
            if (afterDelay == null || !afterDelay.isOngoing()) {
                runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
                runCatching { stopSelf() }
            }
        }
    }

    private fun startAsForeground(journal: AiWorkerJournalSnapshot) {
        val notif = buildWorkerNotification(journal)
        val startedFg = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(NOTIFICATION_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
            } else {
                startForeground(NOTIFICATION_ID, notif)
            }
        }
        if (startedFg.isFailure) {
            updateNotification(journal)
        }
    }

    private fun updateNotification(journal: AiWorkerJournalSnapshot) {
        val mgr = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        runCatching {
            mgr.notify(NOTIFICATION_ID, buildWorkerNotification(journal))
        }
    }

    private fun buildWorkerNotification(journal: AiWorkerJournalSnapshot): Notification {
        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPending = PendingIntent.getActivity(
            this,
            881,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val cancelIntent = Intent(this, AiWorkerProcessService::class.java).apply {
            action = ACTION_CANCEL_TASK
            putExtra(EXTRA_TASK_ID, journal.taskId)
        }
        val cancelPending = PendingIntent.getService(
            this,
            882,
            cancelIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val title = when (journal.status) {
            AiWorkerTaskStatus.INITIALIZING -> "AIO Engine · Preparing turn"
            AiWorkerTaskStatus.STREAMING -> "AIO Engine · Working on response"
            AiWorkerTaskStatus.AWAITING_APPROVAL -> "AIO Engine · Approval requested"
            AiWorkerTaskStatus.VERIFYING -> "AIO Engine · Verifying build"
            AiWorkerTaskStatus.COMPLETED -> "AIO Engine · Complete"
            AiWorkerTaskStatus.FAILED -> "AIO Engine · Attention needed"
            else -> "AIO Engine"
        }
        val detail = journal.toolStatus?.takeIf { it.isNotBlank() }
            ?: journal.promptSummary.ifBlank { "Executing in isolated workstation engine" }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(detail)
            .setContentIntent(contentPending)
            .setOngoing(journal.isOngoing())
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .addAction(0, "Stop", cancelPending)
            .build()
    }

    companion object {
        const val CHANNEL_ID = "aio_workstation_worker"
        const val NOTIFICATION_ID = 5411
        const val ACTION_EXECUTE_TURN = "com.example.aio.worker.EXECUTE_TURN"
        const val ACTION_RESOLVE_TOOL_GATE = "com.example.aio.worker.RESOLVE_TOOL_GATE"
        const val ACTION_START_TASK = "com.example.aio.worker.START_TASK"
        const val ACTION_UPDATE_STREAM = "com.example.aio.worker.UPDATE_STREAM"
        const val ACTION_COMPLETE_TASK = "com.example.aio.worker.COMPLETE_TASK"
        const val ACTION_CANCEL_TASK = "com.example.aio.worker.CANCEL_TASK"

        const val EXTRA_TASK_ID = "extra_task_id"
        const val EXTRA_CONVERSATION_ID = "extra_conversation_id"
        const val EXTRA_PROJECT_ID = "extra_project_id"
        const val EXTRA_PROMPT_SUMMARY = "extra_prompt_summary"
        const val EXTRA_MODEL_ID = "extra_model_id"
        const val EXTRA_STREAM_DELTA = "extra_stream_delta"
        const val EXTRA_STREAM_FULL = "extra_stream_full"
        const val EXTRA_REASONING_TEXT = "extra_reasoning_text"
        const val EXTRA_TASK_STATUS = "extra_task_status"
        const val EXTRA_ERROR_MESSAGE = "extra_error_message"
        const val EXTRA_APPROVAL_MSG_ID = "extra_approval_msg_id"
        const val EXTRA_APPROVAL_TOOL_ID = "extra_approval_tool_id"
        const val EXTRA_APPROVAL_GRANTED = "extra_approval_granted"
        const val EXTRA_APPROVAL_DETAIL = "extra_approval_detail"

        private const val JOURNAL_FILENAME = "aio_worker_journal.json"

        fun getJournalFile(context: Context): File = File(context.filesDir, JOURNAL_FILENAME)

        fun readJournalDisk(context: Context): AiWorkerJournalSnapshot? {
            val file = getJournalFile(context)
            if (!file.exists()) return null
            return runCatching {
                val raw = file.readText(Charsets.UTF_8)
                AiWorkerJournalSnapshot.fromJson(raw)
            }.getOrNull()
        }

        fun writeJournalDisk(
            context: Context,
            journal: AiWorkerJournalSnapshot,
            syncToDisk: Boolean = true
        ) {
            val file = getJournalFile(context)
            AtomicDiskWriter.writeTextAtomically(file, journal.toJson(), syncToDisk = syncToDisk)
        }

        fun clearJournalDisk(context: Context) {
            runCatching { getJournalFile(context).delete() }
        }

        fun ensureNotificationChannel(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val mgr = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
                if (mgr.getNotificationChannel(CHANNEL_ID) == null) {
                    val channel = NotificationChannel(
                        CHANNEL_ID,
                        "AIO Workstation Engine",
                        NotificationManager.IMPORTANCE_LOW
                    ).apply {
                        description = "Displays background execution state and streaming progress for the isolated AI engine."
                    }
                    mgr.createNotificationChannel(channel)
                }
            }
        }
    }
}
