package com.example.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.ai.CatalogModel
import com.example.ai.ChatAttachment
import com.example.ai.ChatTurn
import com.example.ai.ConversationContextCompactor
import com.example.ai.GroundingCitation
import com.example.ai.ModelCapability
import com.example.ai.NormalizedChatRequest
import com.example.ai.NormalizedStreamEvent
import android.graphics.BitmapFactory
import com.example.ai.ProgressiveContextReader
import com.example.ai.ProviderId
import com.example.ai.StructuredToolCall
import com.example.ai.TextSection
import com.example.core.AioContainer
import com.example.data.local.AppPreferences
import com.example.data.local.ConversationEntity
import com.example.data.local.deleteConversationCascade
import com.example.data.local.restoreTombstonedCreation
import com.example.data.local.MessageEntity
import com.example.data.local.VoiceInputEngine
import com.example.data.local.VoiceNaturalnessMode
import com.example.engine.ActiveCreationSource
import com.example.engine.AiWorkerTaskStatus
import com.example.engine.AioModelCapabilityRouter
import com.example.engine.AioProjectVersionManager
import com.example.engine.AioStagedCreationEngine
import com.example.engine.CreationSourceTracker
import com.example.engine.DeviceActionHelper
import com.example.engine.OffscreenCreationInspector
import com.example.engine.PromptIntent
import com.example.engine.SpeechTurnResult
import com.example.engine.UniversalVoiceEngine
import com.example.engine.WebPageExtract
import com.example.engine.WebResearchClient
import com.example.engine.WebSearchResult
import com.example.engine.WebToolCall
import com.example.voice.VoiceCallMode
import com.example.voice.VoiceCallPhase
import com.example.voice.VoiceCallUiState
import com.example.voice.VoicePipelineMode
import com.example.voice.VoiceTranscriptTurn
import com.google.firebase.ai.type.LiveSession
import com.google.firebase.ai.type.PublicPreviewAPI
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class PlanProposalUi(
    val conversationId: String,
    val projectId: String,
    val title: String,
    val markdown: String,
    val milestones: List<com.example.ai.RoadmapMilestone> = emptyList()
)

data class ActiveStepExecution(
    val stepIndex: Int,
    val totalSteps: Int,
    val pointId: String,
    val title: String,
    val checkHint: String = "aio check",
    val deliverable: String = "",
    val toolRoundsForStep: Int = 0,
    val verifiedProof: String? = null
)

data class HighDemandPauseState(
    val tier: com.example.data.local.AioTier,
    val message: String = "The model powering AIO is under high demand right now — request paused.",
    val promptText: String,
    val attachments: List<ChatAttachment> = emptyList(),
    val workspaceId: String = "ws_aio_dev",
    val failedProviderId: String = "",
    val failedModelId: String = "",
    val failedModelName: String = "",
    val errorCode: String = "",
    val canSwitchWebAccount: Boolean = false,
    val resetTimeHint: String = "",
    val isEmptyResponse: Boolean = false
)

@OptIn(ExperimentalCoroutinesApi::class, PublicPreviewAPI::class)
class ChatViewModel(
    private val container: AioContainer
) : ViewModel() {

    private val _activeConversationId = MutableStateFlow<String?>(null)
    val activeConversationId: StateFlow<String?> = _activeConversationId.asStateFlow()

    val conversations: StateFlow<List<ConversationEntity>> =
        container.database.conversationDao().observeAll()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _pendingBoundProjectId = MutableStateFlow<String?>(null)
    val activeBoundProjectId: StateFlow<String?> = kotlinx.coroutines.flow.combine(
        _activeConversationId,
        conversations,
        _pendingBoundProjectId
    ) { convId, convList, pending ->
        if (convId != null) {
            convList.firstOrNull { it.id == convId }?.boundProjectId?.takeIf { it.isNotBlank() }
        } else {
            pending?.takeIf { it.isNotBlank() }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val activeMessages: StateFlow<List<MessageEntity>> = _activeConversationId
        .flatMapLatest { id ->
            if (id == null) flowOf(emptyList())
            else container.database.messageDao().observeByConversation(id)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val conversationOffloadTasks: StateFlow<List<com.example.engine.OffloadedTaskState>> = _activeConversationId
        .flatMapLatest { id ->
            if (id == null) flowOf(emptyList())
            else container.offloadTaskCoordinator.observeConversationTasks(id)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val conversationAttachments: StateFlow<Map<String, List<com.example.data.local.ChatAttachmentEntity>>> =
        _activeConversationId
            .flatMapLatest { id ->
                if (id == null) flowOf(emptyMap())
                else container.database.chatAttachmentDao().observeByConversation(id)
                    .map { list -> list.groupBy { it.messageId } }
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    val activeAgentEvents: StateFlow<List<com.example.engine.AgentEvent>> = _activeConversationId
        .flatMapLatest { id ->
            if (id == null) flowOf(emptyList())
            else container.agentEventCoordinator.observeEventsForConversation(id)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val crashRecoveryCoordinator by lazy {
        com.example.engine.CrashRecoveryCoordinator(container.database.agentPersistenceDao())
    }

    private val _interruptedRuns = MutableStateFlow<List<com.example.engine.RecoverableAgentRun>>(emptyList())
    val interruptedRuns: StateFlow<List<com.example.engine.RecoverableAgentRun>> = _interruptedRuns.asStateFlow()

    val activeTombstone: StateFlow<com.example.data.local.DeletedCreationTombstoneEntity?> = kotlinx.coroutines.flow.combine(
        _activeConversationId,
        conversations
    ) { convId, convList ->
        if (convId == null) null
        else {
            val conv = convList.firstOrNull { it.id == convId }
            Pair(convId, conv?.boundProjectId.orEmpty())
        }
    }.flatMapLatest { pair ->
        if (pair == null) flowOf(null)
        else {
            val (convId, projId) = pair
            container.database.deletedCreationTombstoneDao().observeActive()
                .map { list ->
                    list.firstOrNull {
                        it.conversationId == convId ||
                            (projId.isNotBlank() && (it.projectId == projId || it.creationId == projId))
                    }
                }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    fun restoreActiveTombstone() {
        val tomb = activeTombstone.value ?: return
        viewModelScope.launch {
            container.database.restoreTombstonedCreation(tomb.creationId)
        }
    }

    private val _selectedModelId = MutableStateFlow("gemini-4-hydrogen")
    val selectedModelId: StateFlow<String> = _selectedModelId.asStateFlow()

    private val _selectedProviderId = MutableStateFlow(ProviderId.GEMINI)
    val selectedProviderId: StateFlow<ProviderId> = _selectedProviderId.asStateFlow()

    private val _searchGroundingEnabled = MutableStateFlow(false)
    val searchGroundingEnabled: StateFlow<Boolean> = _searchGroundingEnabled.asStateFlow()

    private val _highThinkingEnabled = MutableStateFlow(false)
    val highThinkingEnabled: StateFlow<Boolean> = _highThinkingEnabled.asStateFlow()

    private val _streamingContent = MutableStateFlow("")
    val streamingContent: StateFlow<String> = _streamingContent.asStateFlow()

    private val _streamingReasoning = MutableStateFlow("")
    val streamingReasoning: StateFlow<String> = _streamingReasoning.asStateFlow()

    private val turnTimelineBuilder = com.example.engine.TurnTimelineBuilder()
    private val _streamingSegments = MutableStateFlow<List<com.example.engine.TurnSegment>>(emptyList())
    val streamingSegments: StateFlow<List<com.example.engine.TurnSegment>> = _streamingSegments.asStateFlow()

    private val _isGenerating = MutableStateFlow(false)
    val isGenerating: StateFlow<Boolean> = _isGenerating.asStateFlow()

    private val _chatError = MutableStateFlow<String?>(null)
    val chatError: StateFlow<String?> = _chatError.asStateFlow()

    private val _highDemandPause = MutableStateFlow<HighDemandPauseState?>(null)
    val highDemandPause: StateFlow<HighDemandPauseState?> = _highDemandPause.asStateFlow()

    val preferences: StateFlow<AppPreferences> = container.preferencesStore.preferences
        .stateIn(viewModelScope, SharingStarted.Eagerly, AppPreferences())

    val webUsageSnapshot: StateFlow<com.example.gemini.protocol.UsageSnapshot?> =
        combine(
            container.preferencesStore.preferences,
            container.webSessionVault.accounts
        ) { prefs, accounts ->
            val ref = container.geminiClientFactory.activeWebAccountRef(prefs.activeWebAccountId)
            accounts.firstOrNull { it.id == ref.id }?.usageSnapshot
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val activeAccountLabel: StateFlow<String?> =
        combine(
            container.preferencesStore.preferences,
            container.webSessionVault.accounts
        ) { prefs, accounts ->
            val ref = container.geminiClientFactory.activeWebAccountRef(prefs.activeWebAccountId)
            accounts.firstOrNull { it.id == ref.id }?.label ?: ref.label.takeIf { it.isNotBlank() }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    private val _rateLimitAskPrompt = MutableStateFlow<com.example.ui.components.RateLimitAskPromptUi?>(null)
    val rateLimitAskPrompt: StateFlow<com.example.ui.components.RateLimitAskPromptUi?> = _rateLimitAskPrompt.asStateFlow()

    private val _emptyReplyPrompt = MutableStateFlow<com.example.ui.components.EmptyReplyPromptUi?>(null)
    val emptyReplyPrompt: StateFlow<com.example.ui.components.EmptyReplyPromptUi?> = _emptyReplyPrompt.asStateFlow()

    private val _recoverableJournal = MutableStateFlow<com.example.gemini.android.RequestJournalEntry?>(null)
    val recoverableJournal: StateFlow<com.example.gemini.android.RequestJournalEntry?> = _recoverableJournal.asStateFlow()

    val turnCheckpointsByProject: StateFlow<Map<String, com.example.engine.TurnCheckpointSummary>> =
        container.jamCheckpointCoordinator.latestByProject

    private val _activeSteeringMode = MutableStateFlow(com.example.engine.TurnSteeringMode.AUTO)
    val activeSteeringMode: StateFlow<com.example.engine.TurnSteeringMode> = _activeSteeringMode.asStateFlow()

    @Volatile
    private var pendingRebuildFailureSummary: String = ""

    @Volatile
    private var currentTurnTaskId: String? = null

    private fun resolveProjectIdForConversation(convId: String?): String {
        val cid = convId?.takeIf { it.isNotBlank() } ?: _activeConversationId.value.orEmpty()
        if (cid.isBlank()) return ""
        val conv = conversations.value.firstOrNull { it.id == cid }
        return conv?.boundProjectId?.takeIf { it.isNotBlank() }
            ?: _pendingBoundProjectId.value?.takeIf { it.isNotBlank() }
            ?: "proj_${cid.takeLast(10).replace(Regex("[^A-Za-z0-9_-]"), "_")}"
    }

    fun setSteeringMode(mode: com.example.engine.TurnSteeringMode) {
        _activeSteeringMode.value = mode
    }

    fun rollbackLatestTurnCheckpoint(projectId: String? = null) {
        val convId = _activeConversationId.value.orEmpty()
        val candidateProj = when {
            !projectId.isNullOrBlank() && container.jamCheckpointCoordinator.latestSummaryFor(projectId) != null -> projectId
            !projectId.isNullOrBlank() && projectId.startsWith("proj_") -> projectId
            else -> resolveProjectIdForConversation(projectId ?: convId)
        }
        if (candidateProj.isBlank()) return
        val summary = container.jamCheckpointCoordinator.latestSummaryFor(candidateProj) ?: return
        viewModelScope.launch {
            _compactionNotice.value = "Rolling back last edit…"
            val outcome = container.jamCheckpointCoordinator.rollbackTurnCheckpoint(
                projectId = candidateProj,
                checkpointId = summary.checkpointId
            )
            _chatError.value = null
            _compactionNotice.value = outcome.message
        }
    }

    fun polishWithPrompt(
        tweakPrompt: String,
        catalog: List<CatalogModel> = latestCatalogSnapshot
    ) {
        val clean = tweakPrompt.trim()
        if (clean.isEmpty()) return
        _activeSteeringMode.value = com.example.engine.TurnSteeringMode.SURGICAL_POLISH
        sendMessage(
            userText = clean,
            workspaceId = lastWorkspaceId,
            workspaceSystemPrompt = lastWorkspaceSystemPrompt,
            knowledgeContextSummary = lastKnowledgeContextSummary,
            catalog = catalog
        )
    }

    fun rebuildCleanFromSpec(
        projectId: String? = null,
        failureReason: String = "",
        catalog: List<CatalogModel> = latestCatalogSnapshot
    ) {
        val convId = _activeConversationId.value.orEmpty()
        val targetProj = when {
            !projectId.isNullOrBlank() && container.jamCheckpointCoordinator.latestSummaryFor(projectId) != null -> projectId
            !projectId.isNullOrBlank() && projectId.startsWith("proj_") -> projectId
            else -> resolveProjectIdForConversation(projectId ?: convId)
        }
        if (convId.isBlank() && targetProj.isBlank()) return
        viewModelScope.launch {
            val cp = container.jamCheckpointCoordinator.latestSummaryFor(targetProj)
            val targetPrompt = cp?.promptSummary?.takeIf { it.isNotBlank() }
                ?: if (convId.isNotBlank()) {
                    runCatching {
                        container.database.messageDao().listByConversation(convId)
                            .lastOrNull { it.role == "user" }?.content
                    }.getOrNull().orEmpty().trim()
                } else ""
            if (cp != null && cp.canRollback) {
                container.jamCheckpointCoordinator.rollbackTurnCheckpoint(targetProj, cp.checkpointId)
            }
            if (targetPrompt.isBlank()) {
                _compactionNotice.value = "Restored pre-turn checkpoint."
                return@launch
            }
            pendingRebuildFailureSummary = failureReason.ifBlank { cp?.verifySummary.orEmpty() }
            _activeSteeringMode.value = com.example.engine.TurnSteeringMode.FOCUSED_REBUILD
            sendMessage(
                userText = targetPrompt,
                workspaceId = lastWorkspaceId,
                workspaceSystemPrompt = lastWorkspaceSystemPrompt,
                knowledgeContextSummary = lastKnowledgeContextSummary,
                catalog = catalog
            )
        }
    }

    fun dismissRateLimitAsk() {
        _rateLimitAskPrompt.value = null
    }

    @Volatile
    private var lastWorkspaceId: String = "ws_aio_dev"

    @Volatile
    private var lastWorkspaceSystemPrompt: String = ""

    @Volatile
    private var lastKnowledgeContextSummary: String = ""

    private fun isWebSessionWithoutApiKey(): Boolean =
        currentGeminiConnectionMode == com.example.data.local.GeminiConnectionMode.WEB_SESSION &&
            container.keyVault.getKey(com.example.core.security.SecretProviderKey.GEMINI).isBlank()

    fun handleRateLimitAction(action: com.example.ui.components.RateLimitAskAction) {
        val prompt = _rateLimitAskPrompt.value ?: return
        _rateLimitAskPrompt.value = null
        when (action) {
            com.example.ui.components.RateLimitAskAction.SWITCH_ACCOUNT -> {
                prompt.nextAccountId?.let { nextId ->
                    viewModelScope.launch {
                        container.preferencesStore.setActiveWebAccountId(nextId)
                        container.webSessionVault.findAccount(nextId)?.let { acct ->
                            container.webSessionClient.setActiveAccount(
                                com.example.gemini.protocol.AccountRef(
                                    id = acct.id,
                                    label = acct.label,
                                    mode = com.example.gemini.protocol.GeminiConnectionMode.WEB_SESSION
                                )
                            )
                        }
                        regenerateLastResponse(
                            workspaceSystemPrompt = lastWorkspaceSystemPrompt,
                            knowledgeContextSummary = lastKnowledgeContextSummary,
                            catalog = latestCatalogSnapshot
                        )
                    }
                }
            }
            com.example.ui.components.RateLimitAskAction.SWITCH_MODEL -> {
                prompt.nextModelId?.let { nextModel ->
                    viewModelScope.launch {
                        container.preferencesStore.setSelectedModel(nextModel, ProviderId.GEMINI.id)
                        _selectedModelId.value = nextModel
                        regenerateLastResponse(
                            workspaceSystemPrompt = lastWorkspaceSystemPrompt,
                            knowledgeContextSummary = lastKnowledgeContextSummary,
                            catalog = latestCatalogSnapshot
                        )
                    }
                }
            }
            com.example.ui.components.RateLimitAskAction.WAIT_FOR_RESET -> {
                val resetLabel = prompt.resetTimeFormatted?.ifBlank { "at reset time" } ?: "at reset time"
                _highDemandPause.value = HighDemandPauseState(
                    message = "Usage limit reached. Waiting until reset ($resetLabel).",
                    promptText = prompt.limitedModelLabel,
                    failedModelName = prompt.limitedModelLabel,
                    tier = currentAioTier
                )
            }
            com.example.ui.components.RateLimitAskAction.DISMISS -> Unit
        }
    }

    fun dismissEmptyReplyPrompt() {
        _emptyReplyPrompt.value = null
    }

    fun retryEmptyReply(
        workspaceSystemPrompt: String = "",
        knowledgeContextSummary: String = "",
        catalog: List<CatalogModel> = latestCatalogSnapshot
    ) {
        _emptyReplyPrompt.value = null
        regenerateLastResponse(
            workspaceSystemPrompt = workspaceSystemPrompt,
            knowledgeContextSummary = knowledgeContextSummary,
            catalog = catalog
        )
    }

    fun refreshRecoverableJournal(convId: String) {
        val hasActiveObserver = workerObserverJob?.isActive == true
        val existingTaskId = currentTurnTaskId
        viewModelScope.launch(Dispatchers.IO) {
            val workerTask = container.aiWorkerCoordinator.findRecoverableTurn(convId)
            if (workerTask != null) {
                if (workerTask.isOngoing()) {
                    if (container.aiWorkerCoordinator.isHeartbeatStale(workerTask)) {
                        withContext(Dispatchers.Main) {
                            clearLiveStreamingUi()
                        }
                        _recoverableJournal.value = container.requestJournalStore.listRecoverableForConversation(convId).firstOrNull()
                        return@launch
                    }
                    if (hasActiveObserver && existingTaskId == workerTask.taskId) {
                        return@launch
                    }
                    withContext(Dispatchers.Main) {
                        workerObserverJob?.cancel()
                        workerObserverJob = viewModelScope.launch(Dispatchers.IO) {
                            attachToWorkerTaskInternal(workerTask)
                        }
                    }
                    return@launch
                } else if (workerTask.status == AiWorkerTaskStatus.FAILED && !workerTask.errorConsumed) {
                    withContext(Dispatchers.Main) {
                        applyWorkerTerminalState(workerTask)
                    }
                    container.aiWorkerCoordinator.markErrorConsumed(workerTask.taskId)
                    return@launch
                }
            }
            _recoverableJournal.value = container.requestJournalStore.listRecoverableForConversation(convId).firstOrNull()
        }
    }

    private fun startObservingWorkerTask(
        taskId: String,
        convId: String,
        promptForPause: String = ""
    ) {
        workerObserverJob?.cancel()
        workerObserverJob = viewModelScope.launch(Dispatchers.IO) {
            val seed = container.aiWorkerCoordinator.getActiveTask()?.takeIf { it.taskId == taskId }
            if (seed != null) {
                attachToWorkerTaskInternal(seed, promptForPause)
            } else {
                container.aiWorkerCoordinator.observeTask(taskId).collect { snap ->
                    if (snap != null) {
                        if (snap.isOngoing()) {
                            withContext(Dispatchers.Main) {
                                syncUiFromWorkerSnapshot(snap, promptForPause)
                            }
                        } else {
                            onWorkerTurnFinished(snap)
                            withContext(Dispatchers.Main) {
                                applyWorkerTerminalState(snap, promptForPause)
                            }
                        }
                    } else {
                        withContext(Dispatchers.Main) {
                            clearLiveStreamingUi()
                        }
                    }
                }
            }
        }
    }

    private suspend fun attachToWorkerTaskInternal(
        initialSnapshot: com.example.engine.AiWorkerJournalSnapshot,
        promptForPause: String = ""
    ) {
        withContext(Dispatchers.Main) {
            currentTurnTaskId = initialSnapshot.taskId
            _isGenerating.value = true
            if (initialSnapshot.isOngoing()) {
                syncUiFromWorkerSnapshot(initialSnapshot, promptForPause)
            }
        }
        if (!initialSnapshot.isOngoing()) {
            onWorkerTurnFinished(initialSnapshot)
            withContext(Dispatchers.Main) {
                applyWorkerTerminalState(initialSnapshot, promptForPause)
            }
            return
        }
        container.aiWorkerCoordinator.observeTask(initialSnapshot.taskId).collect { snap ->
            if (snap != null) {
                if (snap.isOngoing()) {
                    withContext(Dispatchers.Main) {
                        syncUiFromWorkerSnapshot(snap, promptForPause)
                    }
                } else {
                    onWorkerTurnFinished(snap)
                    withContext(Dispatchers.Main) {
                        applyWorkerTerminalState(snap, promptForPause)
                    }
                }
            } else {
                withContext(Dispatchers.Main) {
                    clearLiveStreamingUi()
                }
            }
        }
    }

    private fun syncUiFromWorkerSnapshot(
        snap: com.example.engine.AiWorkerJournalSnapshot,
        promptForPause: String = ""
    ) {
        if (snap.isOngoing()) {
            _isGenerating.value = true
            if (snap.streamedText.isNotEmpty() || _streamingContent.value.isNotEmpty()) {
                _streamingContent.value = snap.streamedText
            }
            if (snap.reasoningText.isNotEmpty()) {
                _streamingReasoning.value = snap.reasoningText
            }
            _activeToolStatus.value = snap.toolStatus
            if (!snap.noticeMessage.isNullOrBlank()) {
                _compactionNotice.value = snap.noticeMessage
            }
            if (snap.segmentsJson.isNotBlank()) {
                val decoded = com.example.engine.TurnTimelineCodec.extractFromTrace(snap.segmentsJson).map { seg ->
                    if (seg is com.example.engine.TurnSegment.Activity &&
                        seg.steps.any { it.status == "active" }
                    ) {
                        seg.copy(isActive = true)
                    } else {
                        seg
                    }
                }
                _streamingSegments.value = if (snap.streamedText.isNotBlank() &&
                    decoded.lastOrNull() !is com.example.engine.TurnSegment.Prose
                ) {
                    decoded + com.example.engine.TurnSegment.Prose(
                        id = "live_prose",
                        text = snap.streamedText
                    )
                } else {
                    decoded
                }
            } else if (_streamingSegments.value.isNotEmpty()) {
                _streamingSegments.value = emptyList()
            }
            if (snap.todosJson.isNotBlank()) {
                val todos = com.example.engine.AutoTodoParser.extractFromTrace(snap.todosJson)
                if (todos.isNotEmpty()) toolExecutor.autoTodoTracker.replace(todos)
            }
            if (snap.toolConfirmationsJson.isNotBlank()) {
                val items = com.example.engine.AioToolInvocationJsonCodec.decodeList(snap.toolConfirmationsJson)
                if (items.isNotEmpty()) {
                    val keyMsgId = snap.pendingApprovalMsgId.ifBlank { snap.taskId }
                    val map = _toolConfirmations.value.toMutableMap()
                    map[keyMsgId] = items
                    _toolConfirmations.value = map
                    _activeConfirmationMessageId.value = snap.pendingApprovalMsgId.takeIf { it.isNotBlank() }
                }
            } else {
                _activeConfirmationMessageId.value = null
            }
        } else {
            applyWorkerTerminalState(snap, promptForPause)
        }
    }

    private fun applyWorkerTerminalState(
        snap: com.example.engine.AiWorkerJournalSnapshot,
        promptForPause: String = ""
    ) {
        if (snap.toolConfirmationsJson.isNotBlank()) {
            val items = com.example.engine.AioToolInvocationJsonCodec.decodeList(snap.toolConfirmationsJson)
            if (items.isNotEmpty()) {
                val keyMsgId = snap.pendingApprovalMsgId.ifBlank { snap.taskId }
                val map = _toolConfirmations.value.toMutableMap()
                map[keyMsgId] = items
                _toolConfirmations.value = map
            }
        }
        if (snap.status == AiWorkerTaskStatus.FAILED && !snap.errorConsumed) {
            snap.rateLimitPromptJson?.let { raw ->
                runCatching {
                    val obj = JSONObject(raw)
                    _rateLimitAskPrompt.value = com.example.ui.components.RateLimitAskPromptUi(
                        limitedModelLabel = obj.optString("limitedModelLabel", snap.failedModelName),
                        fallbackModelLabel = obj.optString("fallbackModelLabel", ""),
                        nextHealthyAccountLabel = obj.optString("nextHealthyAccountLabel", "").takeIf { it.isNotBlank() },
                        resetTimeFormatted = obj.optString("resetTimeFormatted", ""),
                        accountLabel = obj.optString("accountLabel", "Account"),
                        nextAccountId = obj.optString("nextAccountId", "").takeIf { it.isNotBlank() },
                        nextModelId = obj.optString("nextModelId", "").takeIf { it.isNotBlank() }
                    )
                }
            }
            snap.emptyReplyPromptJson?.let { raw ->
                runCatching {
                    val obj = JSONObject(raw)
                    _emptyReplyPrompt.value = com.example.ui.components.EmptyReplyPromptUi(
                        messageId = obj.optString("messageId", ""),
                        userPrompt = obj.optString("userPrompt", snap.promptSummary),
                        modelLabel = obj.optString("modelLabel", snap.failedModelName),
                        attemptCount = obj.optInt("attemptCount", 1),
                        canContinueOnSite = obj.optBoolean("canContinueOnSite", true)
                    )
                }
            }
            val friendly = snap.errorMessage ?: "Failed to generate response."
            if (!snap.errorCode.isNullOrBlank()) {
                val resetHint = if (snap.retryAfterMs > 0L) "in ${snap.retryAfterMs / 1000L}s" else ""
                _highDemandPause.value = HighDemandPauseState(
                    tier = currentAioTier,
                    message = friendly,
                    promptText = promptForPause.ifBlank { snap.promptSummary },
                    attachments = emptyList(),
                    workspaceId = lastWorkspaceId,
                    failedProviderId = snap.failedProviderId,
                    failedModelId = snap.failedModelId,
                    failedModelName = snap.failedModelName.ifBlank { snap.modelId },
                    errorCode = snap.errorCode,
                    canSwitchWebAccount = snap.canSwitchWebAccount,
                    resetTimeHint = resetHint,
                    isEmptyResponse = snap.isEmptyResponse
                )
            } else {
                _chatError.value = friendly
            }
        }
        clearLiveStreamingUi()
    }

    private suspend fun onWorkerTurnFinished(snap: com.example.engine.AiWorkerJournalSnapshot) {
        if (snap.status == AiWorkerTaskStatus.FAILED && !snap.errorConsumed) {
            container.aiWorkerCoordinator.markErrorConsumed(snap.taskId)
        }
        if (snap.status == AiWorkerTaskStatus.COMPLETED && snap.conversationId.isNotBlank()) {
            var msgs: List<MessageEntity> = emptyList()
            for (attempt in 0 until 10) {
                msgs = runCatching { container.database.messageDao().listByConversation(snap.conversationId) }
                    .getOrDefault(emptyList())
                val hasNewAssistant = msgs.any {
                    it.role == "assistant" && it.createdAtMillis >= (snap.startedAtMillis - 1_000L)
                }
                if (hasNewAssistant) {
                    // Brief yield so Room's InvalidationTracker delivers the row to the UI Flow before clearing streaming UI.
                    kotlinx.coroutines.delay(60L)
                    break
                }
                kotlinx.coroutines.delay(120L)
            }
            val lastAssistant = msgs.lastOrNull { it.role == "assistant" }
            if (lastAssistant != null) {
                val hasPlanBlock = com.example.ai.PromptInjectionBuilder.extractAioPlanBlock(lastAssistant.content) != null
                val diskPlan = if (snap.projectId.isNotBlank()) {
                    runCatching { container.planRoadmapManager.loadOrRehydrate(snap.projectId) }.getOrNull()
                } else null
                val awaitingPlanApproval = diskPlan != null && (diskPlan.awaitingApproval || (diskPlan.phase == com.example.engine.PlanPhase.PLAN && !diskPlan.planApproved))
                if (hasPlanBlock || awaitingPlanApproval) {
                    withContext(Dispatchers.Main) {
                        publishPlanProposalIfNeeded(
                            convId = snap.conversationId,
                            projectId = snap.projectId,
                            finalContent = lastAssistant.content,
                            isPlanRun = hasPlanBlock || awaitingPlanApproval
                        )
                    }
                } else if (diskPlan != null) {
                    syncRoadmapUiFromPlanState(diskPlan)
                }
            }
        }
    }

    private fun clearLiveStreamingUi() {
        _isGenerating.value = false
        _streamingContent.value = ""
        _streamingReasoning.value = ""
        _streamingSegments.value = emptyList()
        _activeToolStatus.value = null
        _activeConfirmationMessageId.value = null
        currentTurnTaskId = null
    }

    fun dismissRecoveredJournal() {
        val r = _recoverableJournal.value ?: return
        container.requestJournalStore.delete(r.requestId)
        _recoverableJournal.value = null
    }

    fun continueRecoveredJournal() {
        val r = _recoverableJournal.value ?: return
        _recoverableJournal.value = null
        if (r.partialText.isNotBlank()) {
            val convId = r.localConversationId.ifBlank { _activeConversationId.value.orEmpty() }
            if (convId.isNotBlank()) {
                if (_activeConversationId.value != convId) {
                    openConversationById(convId)
                }
                viewModelScope.launch(Dispatchers.IO) {
                    val msgId = "msg_${java.util.UUID.randomUUID().toString().take(10)}"
                    container.database.messageDao().upsert(
                        MessageEntity(
                            id = msgId,
                            conversationId = convId,
                            role = "assistant",
                            content = r.partialText,
                            modelId = r.modelId.ifBlank { "gemini-web" },
                            providerId = ProviderId.GEMINI.id,
                            createdAtMillis = System.currentTimeMillis()
                        )
                    )
                    container.requestJournalStore.delete(r.requestId)
                    _compactionNotice.value = "Saved interrupted reply."
                }
            }
        }
    }

    fun retryRecoveredJournal(
        workspaceSystemPrompt: String = "",
        knowledgeContextSummary: String = "",
        catalog: List<CatalogModel> = latestCatalogSnapshot
    ) {
        val r = _recoverableJournal.value ?: return
        container.requestJournalStore.delete(r.requestId)
        _recoverableJournal.value = null
        if (r.prompt.isNotBlank()) {
            val wsId = runCatching { preferences.value.activeWorkspaceId }.getOrDefault("ws_aio_dev")
            sendMessage(
                userText = r.prompt,
                workspaceId = wsId,
                workspaceSystemPrompt = workspaceSystemPrompt,
                knowledgeContextSummary = knowledgeContextSummary,
                catalog = catalog
            )
        }
    }

    fun resumeInterruptedRun(
        item: com.example.engine.RecoverableAgentRun,
        workspaceSystemPrompt: String = lastWorkspaceSystemPrompt,
        knowledgeContextSummary: String = lastKnowledgeContextSummary,
        catalog: List<CatalogModel> = latestCatalogSnapshot
    ) {
        _interruptedRuns.value = _interruptedRuns.value.filterNot { it.run.runId == item.run.runId }
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                runCatching { crashRecoveryCoordinator.markCancelled(item.run.runId) }
            }
            val convId = item.run.conversationId.ifBlank { _activeConversationId.value.orEmpty() }
            if (convId.isNotBlank()) {
                openConversationById(convId)
            }
            val stepHint = item.nextPendingStep?.title?.takeIf { it.isNotBlank() }
                ?: item.checkpoints.lastOrNull()?.title
            val resumePrompt = buildString {
                append("Resume the interrupted task")
                if (item.run.prompt.isNotBlank()) {
                    append(": ").append(item.run.prompt.take(500))
                }
                if (!stepHint.isNullOrBlank()) {
                    append("\nContinue from checkpoint: ").append(stepHint)
                }
            }
            val wsId = runCatching { preferences.value.activeWorkspaceId }.getOrDefault("ws_aio_dev")
            sendMessage(
                userText = resumePrompt,
                workspaceId = wsId,
                workspaceSystemPrompt = workspaceSystemPrompt,
                knowledgeContextSummary = knowledgeContextSummary,
                catalog = catalog
            )
        }
    }

    fun dismissInterruptedRun(runId: String) {
        _interruptedRuns.value = _interruptedRuns.value.filterNot { it.run.runId == runId }
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { crashRecoveryCoordinator.markCancelled(runId) }
        }
    }

    fun syncRemoteChats() {
        viewModelScope.launch(Dispatchers.IO) {
            val prefs = container.preferencesStore.preferences.first()
            val ref = container.geminiClientFactory.activeWebAccountRef(prefs.activeWebAccountId)
            if (ref.id.isBlank()) return@launch
            val client = container.geminiClientFactory.clientFor(
                com.example.gemini.protocol.GeminiConnectionMode.WEB_SESSION
            )
            client.init(ref)
            container.geminiAccountSyncCoordinator.refreshUsage(ref, client)
        }
    }

    /** Refreshes session health, worker reconnects, usage snapshot, and cross-checks active conversation on app resume (Spec §15). */
    fun onAppResumeSync() {
        viewModelScope.launch(Dispatchers.IO) {
            val activeWorker = container.aiWorkerCoordinator.findRecoverableTurn()
            if (activeWorker != null &&
                (activeWorker.isOngoing() || (activeWorker.status == AiWorkerTaskStatus.FAILED && !activeWorker.errorConsumed)) &&
                activeWorker.conversationId.isNotBlank()
            ) {
                val curConv = _activeConversationId.value
                if (curConv.isNullOrBlank()) {
                    withContext(Dispatchers.Main) { openConversationById(activeWorker.conversationId) }
                } else {
                    refreshRecoverableJournal(curConv)
                }
            } else {
                _activeConversationId.value?.let { refreshRecoverableJournal(it) }
            }
            val prefs = container.preferencesStore.preferences.first()
            if (prefs.geminiConnectionMode != com.example.data.local.GeminiConnectionMode.WEB_SESSION) return@launch
            val ref = container.geminiClientFactory.activeWebAccountRef(prefs.activeWebAccountId)
            if (ref.id.isBlank()) return@launch
            val client = container.geminiClientFactory.clientFor(
                com.example.gemini.protocol.GeminiConnectionMode.WEB_SESSION
            )
            runCatching {
                client.init(ref)
                container.geminiAccountSyncCoordinator.refreshUsage(ref, client)
                val convId = _activeConversationId.value
                if (!convId.isNullOrBlank()) {
                    container.geminiAccountSyncCoordinator.crossCheckOnOpen(convId, ref, client)
                }
            }
        }
    }

    @Volatile
    private var currentDeveloperMode: Boolean = false

    @Volatile
    private var currentAioTier: com.example.data.local.AioTier = com.example.data.local.AioTier.HIGH

    private val _compactionNotice = MutableStateFlow<String?>(null)
    val compactionNotice: StateFlow<String?> = _compactionNotice.asStateFlow()

    private val _pendingAttachments = MutableStateFlow<List<ChatAttachment>>(emptyList())
    val pendingAttachments: StateFlow<List<ChatAttachment>> = _pendingAttachments.asStateFlow()

    private val _customInstructions = MutableStateFlow("")
    val customInstructions: StateFlow<String> = _customInstructions.asStateFlow()

    private val _includeWorkspaceKnowledge = MutableStateFlow(true)
    val includeWorkspaceKnowledge: StateFlow<Boolean> = _includeWorkspaceKnowledge.asStateFlow()

    private val _isRecordingAudio = MutableStateFlow(false)
    val isRecordingAudio: StateFlow<Boolean> = _isRecordingAudio.asStateFlow()

    private val _transcribedDraft = MutableStateFlow<String?>(null)
    val transcribedDraft: StateFlow<String?> = _transcribedDraft.asStateFlow()

    val voiceCallState: StateFlow<VoiceCallUiState> = container.voiceSessionCoordinator.state

    val audioPlaybackState: StateFlow<com.example.engine.AudioPlaybackState> =
        container.audioMediaHelper.playbackState

    fun togglePlayAudioFile(filePath: String) {
        if (container.audioMediaHelper.playingFilePath.value == filePath) {
            container.audioMediaHelper.stopPlayback()
            return
        }
        viewModelScope.launch {
            container.audioMediaHelper.playAudioSource(filePath)
        }
    }

    fun seekAudio(positionMs: Int) {
        container.audioMediaHelper.seekTo(positionMs)
    }

    private val _compareResults = MutableStateFlow<List<Pair<String, String>>>(emptyList())
    val compareResults: StateFlow<List<Pair<String, String>>> = _compareResults.asStateFlow()

    private val toolExecutor = com.example.engine.AioToolExecutor(container)

    private val _toolConfirmations = MutableStateFlow<Map<String, List<com.example.engine.AioToolInvocation>>>(emptyMap())
    val toolConfirmations: StateFlow<Map<String, List<com.example.engine.AioToolInvocation>>> = _toolConfirmations.asStateFlow()

    private val _activeConfirmationMessageId = MutableStateFlow<String?>(null)
    val activeConfirmationMessageId: StateFlow<String?> = _activeConfirmationMessageId.asStateFlow()

    private val _roadmapState = MutableStateFlow<com.example.ai.AgenticRoadmapState?>(null)
    val roadmapState: StateFlow<com.example.ai.AgenticRoadmapState?> = _roadmapState.asStateFlow()

    val activePlanState: StateFlow<com.example.engine.PlanState?> = container.planRoadmapManager.activePlanState

    val autoTodos: StateFlow<List<com.example.engine.AutoTodoItem>> = toolExecutor.autoTodoTracker.items

    private val _planModeEnabled = MutableStateFlow(false)
    val planModeEnabled: StateFlow<Boolean> = _planModeEnabled.asStateFlow()

    private val _pendingPlanProposal = MutableStateFlow<PlanProposalUi?>(null)
    val pendingPlanProposal: StateFlow<PlanProposalUi?> = _pendingPlanProposal.asStateFlow()

    private val _activeStepExecution = MutableStateFlow<ActiveStepExecution?>(null)
    val activeStepExecution: StateFlow<ActiveStepExecution?> = _activeStepExecution.asStateFlow()

    private val _firstProjectStoragePromptVisible = MutableStateFlow(false)
    val firstProjectStoragePromptVisible: StateFlow<Boolean> = _firstProjectStoragePromptVisible.asStateFlow()

    @Volatile
    private var pendingStorageDraftText: String? = null

    private val _restoredComposerDraft = MutableStateFlow<String?>(null)
    val restoredComposerDraft: StateFlow<String?> = _restoredComposerDraft.asStateFlow()

    fun consumeRestoredComposerDraft() {
        _restoredComposerDraft.value = null
    }

    @Volatile
    private var currentHasChosenStorageBackend: Boolean = false

    @Volatile
    private var storageChoiceLockedInMemory: Boolean = false

    @Volatile
    private var storagePromptDismissedThisSession: Boolean = false

    @Volatile
    private var currentDefaultStorageBackend: com.example.data.local.ProjectStorageBackend =
        com.example.data.local.ProjectStorageBackend.GITHUB

    @Volatile
    private var planApprovedForNextRun: Boolean = false

    private var deferredSendAfterStorageChoice: (() -> Unit)? = null

    private val _activeToolStatus = MutableStateFlow<String?>(null)
    val activeToolStatus: StateFlow<String?> = _activeToolStatus.asStateFlow()

    private val _pendingToolConsent = MutableStateFlow<android.content.IntentSender?>(null)
    val pendingToolConsent: StateFlow<android.content.IntentSender?> = _pendingToolConsent.asStateFlow()

    @Volatile
    private var currentAutoApproveActions: Boolean = false

    private val pendingToolGateWaiters =
        java.util.concurrent.ConcurrentHashMap<String, kotlinx.coroutines.CompletableDeferred<Pair<Boolean, String>>>()

    @Volatile
    private var activeConsentWaiter: kotlinx.coroutines.CompletableDeferred<Boolean>? = null

    private var activeGenerationJob: Job? = null
    private var workerObserverJob: Job? = null
    private var activeLiveSession: LiveSession? = null
    private var activeVoiceCallJob: Job? = null
    private var activeVoiceTurnJob: Job? = null

    private var lastVoiceWorkspaceId: String = "default"
    private var lastVoiceSystemPrompt: String = ""
    private var lastVoiceKnowledgeSummary: String = ""
    private var lastVoiceCatalog: List<CatalogModel> = emptyList()
    private var hasRestoredPersistedModel: Boolean = false

    @Volatile
    private var latestCatalogSnapshot: List<CatalogModel> = emptyList()

    @Volatile
    private var latestConnectedProviders: Set<ProviderId> = emptySet()

    private val _pendingNewConvAutoFallback = MutableStateFlow(true)

    val activeAutoFallbackEnabled: StateFlow<Boolean> = kotlinx.coroutines.flow.combine(
        _activeConversationId,
        conversations,
        _pendingNewConvAutoFallback
    ) { convId, list, pending ->
        if (convId == null) pending
        else list.firstOrNull { it.id == convId }?.autoFallbackEnabled ?: pending
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    private val attachmentsByUserMsgId = object : LinkedHashMap<String, List<ChatAttachment>>(24, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<ChatAttachment>>?): Boolean = size > 24
    }

    private suspend fun resolveMessageAttachments(messageId: String): List<ChatAttachment> {
        val inRam = synchronized(attachmentsByUserMsgId) { attachmentsByUserMsgId[messageId] }
        if (!inRam.isNullOrEmpty()) return inRam
        val persisted = runCatching {
            container.database.chatAttachmentDao().listByMessage(messageId)
        }.getOrDefault(emptyList())
        if (persisted.isEmpty()) return emptyList()
        val rehydrated = com.example.engine.ChatAttachmentStore.rehydrateAttachments(persisted)
        if (rehydrated.isNotEmpty()) {
            synchronized(attachmentsByUserMsgId) {
                attachmentsByUserMsgId[messageId] = rehydrated
            }
        }
        return rehydrated
    }

    private suspend fun resolveConversationAttachments(convId: String): List<ChatAttachment> {
        val inRam = synchronized(attachmentsByUserMsgId) {
            attachmentsByUserMsgId.values.flatten().takeLast(6)
        }
        if (inRam.isNotEmpty()) return inRam
        if (convId.isBlank()) return emptyList()
        val persisted = runCatching {
            container.database.chatAttachmentDao().listByConversation(convId)
        }.getOrDefault(emptyList()).takeLast(6)
        return if (persisted.isEmpty()) emptyList()
        else com.example.engine.ChatAttachmentStore.rehydrateAttachments(persisted)
    }

    fun updateProviderContext(catalog: List<CatalogModel>, connectedProviderIds: Set<ProviderId>) {
        latestCatalogSnapshot = catalog
        latestConnectedProviders = connectedProviderIds
        com.example.ai.ProviderCatalogCache.save(container.appContext, catalog, connectedProviderIds)
        if (catalog.isNotEmpty()) {
            val activeProvider = _selectedProviderId.value
            val providerModels = catalog.filter { it.providerId == activeProvider && it.isAvailable }
            if (providerModels.isNotEmpty() && providerModels.none { it.id == _selectedModelId.value }) {
                _selectedModelId.value = providerModels.first().id
            } else if (providerModels.isEmpty() && connectedProviderIds.isNotEmpty() && activeProvider !in connectedProviderIds) {
                val firstConnected = catalog.firstOrNull { it.providerId in connectedProviderIds && it.isAvailable }
                if (firstConnected != null) {
                    _selectedProviderId.value = firstConnected.providerId
                    _selectedModelId.value = firstConnected.id
                }
            }
        }
    }

    private val currentGeminiConnectionMode: com.example.data.local.GeminiConnectionMode
        get() = preferences.value.geminiConnectionMode

    private val currentActiveWebAccountId: String
        get() = preferences.value.activeWebAccountId

    val activeCooldowns: StateFlow<List<com.example.data.local.ProviderCooldownEntity>> =
        container.cloudRuntimeSyncRepository.observeActiveCooldowns()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private fun providerAccountKeyHash(providerId: ProviderId): String {
        val secretKey = when (providerId) {
            ProviderId.GEMINI -> {
                if (currentGeminiConnectionMode == com.example.data.local.GeminiConnectionMode.WEB_SESSION) {
                    val acctId = currentActiveWebAccountId.ifBlank { "default_web" }
                    return com.example.ai.ProviderTelemetryUtils.hashAccountKey("web_session_$acctId")
                }
                return container.geminiAdapter.accountKeyHash()
            }
            ProviderId.OPENROUTER -> com.example.core.security.SecretProviderKey.OPENROUTER
            ProviderId.GROQ -> com.example.core.security.SecretProviderKey.GROQ
            ProviderId.CEREBRAS -> com.example.core.security.SecretProviderKey.CEREBRAS
            ProviderId.CLOUDFLARE -> com.example.core.security.SecretProviderKey.CLOUDFLARE
            ProviderId.DEEPSEEK -> com.example.core.security.SecretProviderKey.DEEPSEEK
            ProviderId.XAI -> com.example.core.security.SecretProviderKey.XAI
            ProviderId.ANTHROPIC -> com.example.core.security.SecretProviderKey.ANTHROPIC
            ProviderId.OPENAI -> com.example.core.security.SecretProviderKey.OPENAI
            ProviderId.POLLINATIONS -> com.example.core.security.SecretProviderKey.POLLINATIONS
            ProviderId.CUSTOM -> null
        }
        val raw = secretKey?.let { container.keyVault.getKey(it) }.orEmpty().ifBlank { "default" }
        return com.example.ai.ProviderTelemetryUtils.hashAccountKey(raw)
    }

    private fun isModelInCooldown(model: CatalogModel): Boolean {
        val now = System.currentTimeMillis()
        val acctHash = providerAccountKeyHash(model.providerId)
        return activeCooldowns.value.any { cd ->
            cd.resetAtMillis > now &&
                cd.providerId == model.providerId.id &&
                (cd.modelId.isBlank() || cd.modelId == model.id) &&
                (cd.accountKeyHash == "default" || cd.accountKeyHash == acctHash)
        }
    }

    private fun markModelRateLimited(
        model: CatalogModel,
        errorMessage: String? = null,
        fallbackProviderId: String = "",
        cooldownMs: Long? = null,
        statusCode: Int? = null,
        sourceHeader: String = ""
    ) {
        val acctHash = providerAccountKeyHash(model.providerId)
        val resolvedMs = cooldownMs ?: com.example.engine.CrashRecoveryCoordinator.parseRetryAfterMillis(
            headerValue = sourceHeader.ifBlank { null },
            errorMessage = errorMessage,
            defaultMs = 45_000L
        )
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                container.cloudRuntimeSyncRepository.saveProviderCooldown(
                    providerId = model.providerId.id,
                    modelId = model.id,
                    accountKeyHash = acctHash,
                    reason = errorMessage?.take(160)?.ifBlank { "Rate limit reached" } ?: "Rate limit reached",
                    retryAfterMillis = resolvedMs,
                    fallbackProviderId = fallbackProviderId,
                    statusCode = statusCode ?: 429,
                    sourceHeader = sourceHeader
                )
            }
        }
    }

    fun retryCooldownNow(cooldown: com.example.data.local.ProviderCooldownEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                container.cloudRuntimeSyncRepository.clearProviderCooldown(
                    providerId = cooldown.providerId,
                    modelId = cooldown.modelId,
                    accountKeyHash = cooldown.accountKeyHash
                )
            }
        }
    }

    fun setAutoFallbackEnabled(enabled: Boolean) {
        val convId = _activeConversationId.value
        if (convId == null) {
            _pendingNewConvAutoFallback.value = enabled
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            val conv = container.database.conversationDao().getById(convId) ?: return@launch
            container.database.conversationDao().upsert(
                conv.copy(autoFallbackEnabled = enabled, updatedAtMillis = System.currentTimeMillis())
            )
        }
    }

    init {
        viewModelScope.launch {
            activeTombstone.collect { tomb ->
                if (tomb != null && _isGenerating.value) {
                    activeGenerationJob?.cancel()
                    _isGenerating.value = false
                    _streamingContent.value = ""
                    _streamingReasoning.value = ""
                }
            }
        }
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { container.database.providerCooldownDao().clearExpired(System.currentTimeMillis()) }
            val recovered = runCatching { crashRecoveryCoordinator.findInterruptedRuns() }.getOrDefault(emptyList())
            if (recovered.isNotEmpty()) {
                _interruptedRuns.value = recovered
            }
            val activeWorker = container.aiWorkerCoordinator.findRecoverableTurn()
            if (activeWorker != null &&
                (activeWorker.isOngoing() || (activeWorker.status == AiWorkerTaskStatus.FAILED && !activeWorker.errorConsumed)) &&
                activeWorker.conversationId.isNotBlank()
            ) {
                withContext(Dispatchers.Main) {
                    openConversationById(activeWorker.conversationId)
                }
            }
        }
        com.example.gemini.android.GeminiForegroundTurnService.onBuildStopRequested = {
            stopGeneration()
        }
        viewModelScope.launch {
            container.voiceSessionCoordinator.endCallRequests.collect {
                stopVoiceCall()
            }
        }
        viewModelScope.launch {
            container.voiceSessionCoordinator.toggleMuteRequests.collect {
                toggleMuteVoice()
            }
        }
        viewModelScope.launch {
            container.universalVoiceEngine.activeVoiceLabel.collect { label ->
                container.voiceSessionCoordinator.updateState { st ->
                    st.copy(activeVoiceLabel = label)
                }
            }
        }
        var prevDevMode: Boolean? = null
        var prevConnMode: com.example.data.local.GeminiConnectionMode? = null
        viewModelScope.launch {
            container.preferencesStore.preferences.collect { prefs ->
                val toggledDevMode = prevDevMode != null && prevDevMode != prefs.developerMode
                val toggledConnMode = prevConnMode != null && prevConnMode != prefs.geminiConnectionMode
                prevDevMode = prefs.developerMode
                prevConnMode = prefs.geminiConnectionMode
                currentDeveloperMode = prefs.developerMode
                currentAutoApproveActions = prefs.autoApproveActions
                currentAioTier = prefs.aioTier
                if (prefs.hasChosenProjectStorageBackend || !storageChoiceLockedInMemory) {
                    currentHasChosenStorageBackend = prefs.hasChosenProjectStorageBackend
                    currentDefaultStorageBackend = prefs.defaultStorageBackend
                }
                if (!hasRestoredPersistedModel || (toggledDevMode && prefs.developerMode) || toggledConnMode) {
                    hasRestoredPersistedModel = true
                    val prefProv = ProviderId.entries.firstOrNull { it.id == prefs.selectedProviderId }
                        ?: ProviderId.GEMINI
                    val restoredId = if (prefProv == ProviderId.GEMINI) {
                        if (prefs.geminiConnectionMode == com.example.data.local.GeminiConnectionMode.WEB_SESSION) {
                            container.unifiedGeminiAdapter.normalizeWebModelId(prefs.selectedModelId)
                        } else {
                            com.example.ai.GeminiFirebaseAdapter.normalizeLegacyModelId(prefs.selectedModelId)
                        }
                    } else {
                        prefs.selectedModelId
                    }
                    if (restoredId.isNotBlank()) {
                        _selectedModelId.value = restoredId
                        _selectedProviderId.value = prefProv
                    }
                }
                container.universalVoiceEngine.setVoiceTuning(prefs.voiceSpeechRate, prefs.voicePitch)
                val geminiNatural = prefs.voiceNaturalnessMode == VoiceNaturalnessMode.GEMINI_NATURAL
                container.voiceSessionCoordinator.updateState { st ->
                    st.copy(
                        voiceNaturalnessMode = prefs.voiceNaturalnessMode,
                        geminiVoiceName = prefs.geminiVoiceName,
                        voiceInputEngine = prefs.voiceInputEngine,
                        voiceSpeechRate = prefs.voiceSpeechRate,
                        voicePitch = prefs.voicePitch,
                        isUsingGeminiNaturalVoice = geminiNatural,
                        extendedVisuals = prefs.extendedVisuals,
                        themeProfile = prefs.themeProfile
                    )
                }
            }
        }
    }

    fun selectConversation(conversation: ConversationEntity) {
        val sameConvWithActiveObserver =
            conversation.id == _activeConversationId.value &&
                workerObserverJob?.isActive == true &&
                currentTurnTaskId != null
        if (!sameConvWithActiveObserver) {
            workerObserverJob?.cancel()
            clearLiveStreamingUi()
            _roadmapState.value = null
            _activeStepExecution.value = null
            toolExecutor.autoTodoTracker.clear()
            planApprovedForNextRun = false
            _compactionNotice.value = null
        }
        _activeConversationId.value = conversation.id
        _pendingBoundProjectId.value = null
        if (_pendingPlanProposal.value?.conversationId != conversation.id) {
            _pendingPlanProposal.value = null
        }
        _chatError.value = null
        refreshRecoverableJournal(conversation.id)
    }

    fun openConversationById(id: String) {
        if (id.isBlank()) return
        val sameConvWithActiveObserver =
            id == _activeConversationId.value &&
                workerObserverJob?.isActive == true &&
                currentTurnTaskId != null
        if (!sameConvWithActiveObserver) {
            workerObserverJob?.cancel()
            clearLiveStreamingUi()
            _roadmapState.value = null
            _activeStepExecution.value = null
            toolExecutor.autoTodoTracker.clear()
            planApprovedForNextRun = false
            _compactionNotice.value = null
        }
        _activeConversationId.value = id
        _pendingBoundProjectId.value = null
        if (_pendingPlanProposal.value?.conversationId != id) {
            _pendingPlanProposal.value = null
        }
        _chatError.value = null
        refreshRecoverableJournal(id)
    }

    fun startNewConversation(workspaceId: String) {
        workerObserverJob?.cancel()
        clearLiveStreamingUi()
        _activeConversationId.value = null
        _pendingBoundProjectId.value = null
        _recoverableJournal.value = null
        _pendingPlanProposal.value = null
        _roadmapState.value = null
        _activeStepExecution.value = null
        _planModeEnabled.value = false
        toolExecutor.autoTodoTracker.clear()
        planApprovedForNextRun = false
        _pendingNewConvAutoFallback.value = true
        _chatError.value = null
        _compactionNotice.value = null
        _streamingContent.value = ""
        _streamingReasoning.value = ""
        turnTimelineBuilder.reset()
        _streamingSegments.value = emptyList()
    }

    fun bindConversationToProject(projectId: String, projectTitle: String = "") {
        val cleanPid = projectId.trim()
        if (cleanPid.isBlank()) return
        val convId = _activeConversationId.value
        if (convId == null) {
            _pendingBoundProjectId.value = cleanPid
        } else {
            viewModelScope.launch(Dispatchers.IO) {
                val conv = container.database.conversationDao().getById(convId)
                if (conv != null && conv.boundProjectId != cleanPid) {
                    container.database.conversationDao().upsert(conv.copy(boundProjectId = cleanPid))
                }
            }
        }
        viewModelScope.launch(Dispatchers.IO) {
            val vfsFiles = runCatching { container.aioSandboxVfs.readTextFilesForCompile(cleanPid) }.getOrDefault(emptyMap())
            val manifest = runCatching { container.aioSandboxVfs.readManifest(cleanPid) }.getOrNull()
            container.projectMemoryBank.ensureConstitution(cleanPid)
            container.projectFileCacheRepository.syncProjectSources(
                projectId = cleanPid,
                activeCreation = null,
                savedDevFiles = emptyList(),
                pastedArtifacts = emptyList(),
                vfsFiles = vfsFiles,
                preferredEntryPath = manifest?.entryPath
            )
        }
        val label = projectTitle.trim().ifBlank { cleanPid }
        _compactionNotice.value = "Linked chat to project: $label"
    }

    fun startBoundProjectChat(
        projectId: String,
        projectTitle: String = "",
        workspaceId: String = "ws_aio_dev"
    ) {
        startNewConversation(workspaceId)
        bindConversationToProject(projectId, projectTitle)
    }

    fun selectModel(model: CatalogModel) {
        _selectedModelId.value = model.id
        _selectedProviderId.value = model.providerId
        viewModelScope.launch {
            container.preferencesStore.setSelectedModel(model.id, model.providerId.id)
        }
        if (ModelCapability.SEARCH_GROUNDING in model.capabilities && model.id == "gemini-3.8-flash") {
            // Leave grounding user-controlled unless specifically requested
        }
        if (model.id == "gemini-4-argon") _highThinkingEnabled.value = true
    }

    fun toggleSearchGrounding() {
        _searchGroundingEnabled.value = !_searchGroundingEnabled.value
    }

    fun toggleHighThinking() {
        _highThinkingEnabled.value = !_highThinkingEnabled.value
    }

    fun togglePlanMode() {
        // Plan Mode is frozen: keep false so turns execute directly with auto-todos.
        _planModeEnabled.value = false
        _pendingPlanProposal.value = null
        _roadmapState.value = _roadmapState.value?.copy(isPlanMode = false, awaitingProceed = false)
    }

    fun setPlanMode(enabled: Boolean) {
        _planModeEnabled.value = false
        if (!enabled) {
            _pendingPlanProposal.value = null
        }
    }

    fun dismissPlanProposal() {
        val proposal = _pendingPlanProposal.value
        val projId = proposal?.projectId?.takeIf { it.isNotBlank() }
            ?: _roadmapState.value?.projectId.orEmpty()
        _pendingPlanProposal.value = null
        _roadmapState.value = null
        _planModeEnabled.value = false
        planApprovedForNextRun = false
        if (projId.isNotBlank()) {
            viewModelScope.launch(Dispatchers.IO) {
                runCatching { container.planRoadmapManager.dismissProposal(projId) }
            }
        }
    }

    private fun resolveActivePlanProjectId(convId: String?): String =
        conversations.value.firstOrNull { it.id == convId }?.boundProjectId
            ?.takeIf { it.isNotBlank() }
            ?: _roadmapState.value?.projectId?.takeIf { it.isNotBlank() }
            ?: _pendingPlanProposal.value?.projectId?.takeIf { it.isNotBlank() }
            .orEmpty()

    fun editPlanPoint(pointId: String, newTitle: String, newCheckHint: String? = null) {
        val convId = _activeConversationId.value
        val projId = resolveActivePlanProjectId(convId).ifBlank { return }
        viewModelScope.launch {
            val st = container.planRoadmapManager.handleOwnerEditPoint(projId, pointId, newTitle, newCheckHint)
            syncRoadmapUiFromPlanState(st)
            _pendingPlanProposal.value = _pendingPlanProposal.value?.let { prop ->
                prop.copy(milestones = planPointsToMilestones(st.points))
            }
        }
    }

    fun retryBlockedPoint(
        pointId: String,
        workspaceId: String = lastWorkspaceId,
        workspaceSystemPrompt: String = lastWorkspaceSystemPrompt,
        knowledgeContextSummary: String = lastKnowledgeContextSummary,
        catalog: List<CatalogModel> = latestCatalogSnapshot,
        autoContinue: Boolean = true
    ) {
        val convId = _activeConversationId.value ?: return
        val projId = resolveActivePlanProjectId(convId).ifBlank { return }
        if (workspaceId.isNotBlank()) lastWorkspaceId = workspaceId
        if (workspaceSystemPrompt.isNotBlank()) lastWorkspaceSystemPrompt = workspaceSystemPrompt
        if (knowledgeContextSummary.isNotBlank()) lastKnowledgeContextSummary = knowledgeContextSummary
        if (catalog.isNotEmpty()) latestCatalogSnapshot = catalog
        viewModelScope.launch {
            val st = container.planRoadmapManager.retryBlockedPoint(projId, pointId)
            syncRoadmapUiFromPlanState(st, toolActionHint = "Retrying $pointId")
            _chatError.value = null
            if (autoContinue && !_isGenerating.value) {
                resumePlanQueueFromState(
                    convId = convId,
                    projectId = projId,
                    state = st,
                    workspaceSystemPrompt = lastWorkspaceSystemPrompt,
                    knowledgeContextSummary = lastKnowledgeContextSummary,
                    catalog = latestCatalogSnapshot
                )
            }
        }
    }

    fun skipBlockedPoint(
        pointId: String,
        workspaceId: String = lastWorkspaceId,
        workspaceSystemPrompt: String = lastWorkspaceSystemPrompt,
        knowledgeContextSummary: String = lastKnowledgeContextSummary,
        catalog: List<CatalogModel> = latestCatalogSnapshot,
        autoContinue: Boolean = true
    ) {
        val convId = _activeConversationId.value ?: return
        val projId = resolveActivePlanProjectId(convId).ifBlank { return }
        if (workspaceId.isNotBlank()) lastWorkspaceId = workspaceId
        if (workspaceSystemPrompt.isNotBlank()) lastWorkspaceSystemPrompt = workspaceSystemPrompt
        if (knowledgeContextSummary.isNotBlank()) lastKnowledgeContextSummary = knowledgeContextSummary
        if (catalog.isNotEmpty()) latestCatalogSnapshot = catalog
        viewModelScope.launch {
            val res = container.planRoadmapManager.skipBlockedPoint(projId, pointId)
            syncRoadmapUiFromPlanState(res.state, toolActionHint = "Skipped $pointId")
            _chatError.value = null
            if (autoContinue && res.ok && !_isGenerating.value) {
                resumePlanQueueFromState(
                    convId = convId,
                    projectId = projId,
                    state = res.state,
                    workspaceSystemPrompt = lastWorkspaceSystemPrompt,
                    knowledgeContextSummary = lastKnowledgeContextSummary,
                    catalog = latestCatalogSnapshot
                )
            }
        }
    }

    private fun resumePlanQueueFromState(
        convId: String,
        projectId: String,
        state: com.example.engine.PlanState,
        workspaceSystemPrompt: String,
        knowledgeContextSummary: String,
        catalog: List<CatalogModel>
    ) {
        val pendingQueue = ArrayDeque(
            state.points.filter {
                it.status != com.example.engine.PlanPointStatus.DONE &&
                    it.status != com.example.engine.PlanPointStatus.SKIPPED
            }
        )
        if (pendingQueue.isEmpty()) {
            _compactionNotice.value = "All planned steps are complete."
            return
        }
        val (model, routingNote) = resolveEffectiveModelWithNote(
            catalog = catalog,
            attachments = emptyList(),
            isPlanningPass = false
        )
        activeGenerationJob?.cancel()
        activeGenerationJob = viewModelScope.launch {
            _chatError.value = null
            _highDemandPause.value = null
            _isGenerating.value = true
            _streamingContent.value = ""
            _streamingReasoning.value = ""
            planApprovedForNextRun = true
            executeDeterministicPlanQueue(
                convId = convId,
                projectId = projectId,
                planTitle = state.planTitle.ifBlank { "Implementation Plan" },
                model = model,
                queue = pendingQueue,
                allPoints = state.points,
                workspaceSystemPrompt = workspaceSystemPrompt,
                knowledgeContextSummary = knowledgeContextSummary,
                routingNote = routingNote,
                catalog = catalog
            )
        }
    }

    fun revertPlanChange() {
        val convId = _activeConversationId.value
        val projId = resolveActivePlanProjectId(convId).ifBlank { return }
        viewModelScope.launch {
            val res = container.planRoadmapManager.revertLastPlanChange(projId)
            syncRoadmapUiFromPlanState(res.state)
            _compactionNotice.value = res.message
        }
    }

    private fun planPointsToMilestones(points: List<com.example.engine.PlanPoint>): List<com.example.ai.RoadmapMilestone> =
        points.map { pt ->
            val msStatus = when (pt.status) {
                com.example.engine.PlanPointStatus.DONE -> com.example.ai.MilestoneStatus.COMPLETED
                com.example.engine.PlanPointStatus.IN_PROGRESS,
                com.example.engine.PlanPointStatus.VERIFYING -> com.example.ai.MilestoneStatus.IN_PROGRESS
                com.example.engine.PlanPointStatus.BLOCKED -> com.example.ai.MilestoneStatus.FAILED
                com.example.engine.PlanPointStatus.SKIPPED -> com.example.ai.MilestoneStatus.COMPLETED
                com.example.engine.PlanPointStatus.PENDING -> com.example.ai.MilestoneStatus.PENDING
            }
            com.example.ai.RoadmapMilestone(
                id = pt.id,
                label = "${pt.id} ${pt.title}",
                status = msStatus,
                detail = pt.evidence.ifBlank { pt.reason }
            )
        }

    private fun syncRoadmapUiFromPlanState(
        state: com.example.engine.PlanState,
        toolActionHint: String = ""
    ) {
        if (state.points.isEmpty()) return
        val activePt = state.activePoint
        val blockedPt = state.blockedPoint
        val verifyingPt = state.points.firstOrNull { it.status == com.example.engine.PlanPointStatus.VERIFYING }
        val activeIdx = state.points.indexOfFirst {
            it.id == (activePt?.id ?: blockedPt?.id)
        }.coerceAtLeast(0)
        val doneCount = state.points.count {
            it.status == com.example.engine.PlanPointStatus.DONE || it.status == com.example.engine.PlanPointStatus.SKIPPED
        }
        val pct = if (state.points.isEmpty()) 10 else ((doneCount * 85) / state.points.size + 15).coerceIn(10, 100)
        val phaseEnum = when (state.phase) {
            com.example.engine.PlanPhase.PLAN -> com.example.ai.AgenticPhase.PLAN
            com.example.engine.PlanPhase.EXECUTE -> com.example.ai.AgenticPhase.BUILD
            com.example.engine.PlanPhase.VERIFY, com.example.engine.PlanPhase.REPORT -> com.example.ai.AgenticPhase.CHECK
        }
        // Live line strictly derived from active [/] point + current tool call (Update 5 §4)
        val liveFocus = when {
            blockedPt != null -> "${blockedPt.id} ${blockedPt.title} · blocked"
            verifyingPt != null -> "${verifyingPt.id} ${verifyingPt.title} · verifying check"
            activePt != null && toolActionHint.isNotBlank() -> "${activePt.id} ${activePt.title} · ${toolActionHint.lowercase()}"
            activePt != null -> "${activePt.id} ${activePt.title}"
            state.awaitingApproval -> "Awaiting user approval"
            else -> "Verified & ready"
        }
        val milestones = planPointsToMilestones(state.points)
        _roadmapState.value = (_roadmapState.value ?: com.example.ai.AgenticRoadmapState()).copy(
            phase = phaseEnum,
            progressPercent = if (state.phase == com.example.engine.PlanPhase.REPORT) 100 else pct,
            focusingOnStep = liveFocus,
            steps = milestones.map { it.label },
            activeStepIndex = activeIdx,
            milestones = milestones,
            isPlanMode = state.phase == com.example.engine.PlanPhase.PLAN,
            planApproved = state.planApproved,
            awaitingProceed = state.awaitingApproval,
            planTitle = state.planTitle,
            planMarkdown = state.planMarkdown,
            planSummary = state.planMarkdown.take(400),
            projectId = state.projectId,
            planPhaseName = state.phase.label,
            planPoints = state.points,
            activityByPoint = state.activityByPoint,
            verifyingPointId = verifyingPt?.id,
            blockedPointId = blockedPt?.id,
            blockedReason = blockedPt?.reason.orEmpty(),
            recentChangeNotice = state.recentChangeNotice,
            canRevertPlanChange = state.revertSnapshotPoints != null,
            bookkeepingSharePercent = state.bookkeepingSharePercent
        )
    }

    fun confirmFirstProjectStorage(backend: com.example.data.local.ProjectStorageBackend) {
        storageChoiceLockedInMemory = true
        storagePromptDismissedThisSession = false
        pendingStorageDraftText = null
        currentDefaultStorageBackend = backend
        currentHasChosenStorageBackend = true
        _firstProjectStoragePromptVisible.value = false
        val pendingAction = deferredSendAfterStorageChoice
        deferredSendAfterStorageChoice = null
        viewModelScope.launch {
            runCatching {
                container.preferencesStore.setDefaultStorageBackend(backend, markChosen = true)
            }
            pendingAction?.invoke()
        }
    }

    fun dismissFirstProjectStoragePrompt() {
        val draftToRestore = pendingStorageDraftText
        pendingStorageDraftText = null
        storagePromptDismissedThisSession = true
        _firstProjectStoragePromptVisible.value = false
        deferredSendAfterStorageChoice = null
        if (!draftToRestore.isNullOrBlank()) {
            _restoredComposerDraft.value = draftToRestore
        }
    }

    fun setCustomInstructions(text: String) {
        _customInstructions.value = text
    }

    fun setIncludeWorkspaceKnowledge(enabled: Boolean) {
        _includeWorkspaceKnowledge.value = enabled
    }

    fun addAttachment(attachment: ChatAttachment) {
        _pendingAttachments.value = _pendingAttachments.value + attachment
    }

    fun removeAttachment(index: Int) {
        _pendingAttachments.value = _pendingAttachments.value.toMutableList().apply {
            if (index in indices) removeAt(index)
        }
    }

    fun clearError() {
        _chatError.value = null
    }

    fun dismissHighDemandPause() {
        _highDemandPause.value = null
    }

    fun retryPausedRequest(
        workspaceId: String,
        workspaceSystemPrompt: String,
        knowledgeContextSummary: String,
        catalog: List<CatalogModel>
    ) {
        val paused = _highDemandPause.value ?: return
        _highDemandPause.value = null
        val convId = _activeConversationId.value
        if (convId != null) {
            val lastUser = activeMessages.value.lastOrNull { it.role == "user" }
            if (lastUser != null && lastUser.content == paused.promptText) {
                regenerateLastResponse(
                    workspaceSystemPrompt = workspaceSystemPrompt,
                    knowledgeContextSummary = knowledgeContextSummary,
                    catalog = catalog
                )
                return
            }
        }
        if (paused.attachments.isNotEmpty()) {
            _pendingAttachments.value = paused.attachments
        }
        sendMessage(
            userText = paused.promptText,
            workspaceId = paused.workspaceId.ifBlank { workspaceId },
            workspaceSystemPrompt = workspaceSystemPrompt,
            knowledgeContextSummary = knowledgeContextSummary,
            catalog = catalog
        )
    }

    fun switchTierAndRetry(
        tier: com.example.data.local.AioTier,
        workspaceId: String,
        workspaceSystemPrompt: String,
        knowledgeContextSummary: String,
        catalog: List<CatalogModel>
    ) {
        currentAioTier = tier
        viewModelScope.launch {
            container.preferencesStore.setAioTier(tier)
        }
        retryPausedRequest(
            workspaceId = workspaceId,
            workspaceSystemPrompt = workspaceSystemPrompt,
            knowledgeContextSummary = knowledgeContextSummary,
            catalog = catalog
        )
    }

    fun consumeTranscribedDraft() {
        _transcribedDraft.value = null
    }

    fun clearPendingToolConsent() {
        onToolConsentCompleted(granted = false)
    }

    fun onToolConsentCompleted(granted: Boolean) {
        _pendingToolConsent.value = null
        activeConsentWaiter?.complete(granted)
        activeConsentWaiter = null
    }

    fun approveToolConfirmation(messageId: String, toolId: String) {
        val currentList = _toolConfirmations.value[messageId].orEmpty()
        val target = currentList.firstOrNull { it.id == toolId } ?: return
        if (target.status == com.example.engine.ToolConfirmationStatus.RUNNING ||
            target.status == com.example.engine.ToolConfirmationStatus.APPROVED_DONE
        ) return

        updateToolInvocationStatus(
            messageId = messageId,
            toolId = toolId,
            status = com.example.engine.ToolConfirmationStatus.RUNNING,
            detail = "Running…"
        )
        viewModelScope.launch {
            val activeConvId = _activeConversationId.value.orEmpty()
            val activeProjectId = conversations.value.firstOrNull { it.id == activeConvId }?.workspaceId
                ?: runCatching { container.preferencesStore.preferences.first().activeWorkspaceId }.getOrDefault("ws_aio_dev")
            val convAttachments = resolveConversationAttachments(activeConvId)
            var result = toolExecutor.executeWriteOrExternalTool(
                invocation = target,
                workspaceBackupJsonProvider = { exportWorkspacesSnapshotJson() },
                projectId = activeProjectId,
                conversationId = activeConvId,
                attachments = convAttachments
            )
            if (result.needsConsentSender != null) {
                val consentDeferred = kotlinx.coroutines.CompletableDeferred<Boolean>()
                activeConsentWaiter?.complete(false)
                activeConsentWaiter = consentDeferred
                _pendingToolConsent.value = result.needsConsentSender
                val granted = kotlinx.coroutines.withTimeoutOrNull(120_000L) { consentDeferred.await() } ?: false
                if (granted) {
                    result = toolExecutor.executeWriteOrExternalTool(
                        invocation = target,
                        workspaceBackupJsonProvider = { exportWorkspacesSnapshotJson() },
                        projectId = activeProjectId,
                        conversationId = activeConvId,
                        attachments = convAttachments
                    )
                } else {
                    updateToolInvocationStatus(
                        messageId = messageId,
                        toolId = toolId,
                        status = com.example.engine.ToolConfirmationStatus.PENDING,
                        detail = result.summary
                    )
                    pendingToolGateWaiters.remove("$messageId:$toolId")?.complete(false to result.summary)
                    return@launch
                }
            }
            if (!result.success && result.needsPermission != null) {
                com.example.engine.PendingDevicePermissionBus.request(
                    permission = result.needsPermission,
                    rawJson = target.rawJson,
                    rationale = result.summary
                )
            }
            updateToolInvocationStatus(
                messageId = messageId,
                toolId = toolId,
                status = if (result.success) {
                    com.example.engine.ToolConfirmationStatus.APPROVED_DONE
                } else {
                    com.example.engine.ToolConfirmationStatus.FAILED
                },
                detail = result.summary
            )
            pendingToolGateWaiters.remove("$messageId:$toolId")?.complete(result.success to result.summary)
            container.aiWorkerCoordinator.resolveToolGate(
                messageId = messageId,
                toolId = toolId,
                approved = result.success,
                detail = result.summary
            )
        }
    }

    fun skipToolConfirmation(messageId: String, toolId: String) {
        updateToolInvocationStatus(
            messageId = messageId,
            toolId = toolId,
            status = com.example.engine.ToolConfirmationStatus.SKIPPED,
            detail = "Skipped by user"
        )
        pendingToolGateWaiters.remove("$messageId:$toolId")?.complete(false to "Skipped by user")
        container.aiWorkerCoordinator.resolveToolGate(
            messageId = messageId,
            toolId = toolId,
            approved = false,
            detail = "Skipped by user"
        )
    }

    private fun updateToolInvocationStatus(
        messageId: String,
        toolId: String,
        status: com.example.engine.ToolConfirmationStatus,
        detail: String
    ) {
        val map = _toolConfirmations.value.toMutableMap()
        val list = map[messageId].orEmpty().map { inv ->
            if (inv.id == toolId) inv.copy(status = status, resultDetail = detail) else inv
        }
        if (list.isNotEmpty()) {
            map[messageId] = list
            _toolConfirmations.value = map
        }
    }

    private suspend fun exportWorkspacesSnapshotJson(): String {
        val list = runCatching { container.database.workspaceDao().observeAll().first() }.getOrDefault(emptyList())
        val arr = JSONArray()
        list.forEach { ws ->
            arr.put(JSONObject().apply {
                put("id", ws.id)
                put("name", ws.name)
                put("description", ws.description)
                put("systemInstructions", ws.systemInstructions)
                put("projectTarget", ws.projectTarget)
                put("remoteEndpoint", ws.remoteEndpoint)
            })
        }
        return JSONObject().apply {
            put("app", "AIO Mobile")
            put("exportedAt", System.currentTimeMillis())
            put("workspaces", arr)
        }.toString(2)
    }

    fun pinConversation(conv: ConversationEntity) {
        viewModelScope.launch {
            container.database.conversationDao().upsert(conv.copy(pinned = !conv.pinned))
        }
    }

    fun renameConversation(conv: ConversationEntity, newTitle: String) {
        viewModelScope.launch {
            container.database.conversationDao().upsert(
                conv.copy(title = newTitle.trim().ifBlank { conv.title }, updatedAtMillis = System.currentTimeMillis())
            )
        }
    }

    fun deleteConversation(id: String) {
        if (_activeConversationId.value == id) {
            activeGenerationJob?.cancel()
            activeGenerationJob = null
            _isGenerating.value = false
            _streamingContent.value = ""
            _streamingReasoning.value = ""
            _activeConversationId.value = null
        }
        viewModelScope.launch {
            container.cloudTombstoneStore.recordDeletion(
                com.example.data.remote.CloudDeletionTombstoneStore.COL_CONVERSATIONS,
                id
            )
            runCatching {
                com.example.engine.ChatAttachmentStore.deleteConversationFiles(container.appContext, id)
            }
            container.database.deleteConversationCascade(id)
        }
    }

    fun deleteConversationWithRemote(id: String, alsoDeleteRemote: Boolean) {
        if (_activeConversationId.value == id) {
            activeGenerationJob?.cancel()
            activeGenerationJob = null
            _isGenerating.value = false
            _streamingContent.value = ""
            _streamingReasoning.value = ""
            _activeConversationId.value = null
        }
        viewModelScope.launch(Dispatchers.IO) {
            container.cloudTombstoneStore.recordDeletion(
                com.example.data.remote.CloudDeletionTombstoneStore.COL_CONVERSATIONS,
                id
            )
            val prefs = container.preferencesStore.preferences.first()
            val ref = container.geminiClientFactory.activeWebAccountRef(prefs.activeWebAccountId)
            if (ref.id.isNotBlank()) {
                container.webSessionClient.setActiveAccount(ref)
                runCatching {
                    container.geminiAccountSyncCoordinator.deleteRemoteChatIfLinked(
                        localConversationId = id,
                        accountId = ref.id,
                        alsoDeleteOnGemini = alsoDeleteRemote,
                        geminiClient = container.webSessionClient
                    )
                }
            }
            runCatching {
                com.example.engine.ChatAttachmentStore.deleteConversationFiles(container.appContext, id)
            }
            container.database.deleteConversationCascade(id)
        }
    }

    private data class DirectCommandMatch(
        val rawJson: String,
        val outcome: com.example.engine.DeviceActionOutcome
    )

    private fun matchDirectDeviceCommandJson(text: String): String? {
        val trimmed = text.trim()
        // Never intercept long messages or requests asking to build/code/explain something
        if (trimmed.length > 96) return null
        val lower = trimmed.lowercase()
        val isBuildOrQuestion = Regex("\\b(build|create|make|code|write|design|develop|explain|how|why|what|app|game|website|script|html|tutorial)\\b")
            .containsMatchIn(lower)
        if (isBuildOrQuestion) return null

        return when {
            Regex("\\b(turn on|switch on|enable|start)\\b.*\\b(flashlight|flash\\s+light|torch)\\b|\\b(flashlight|flash\\s+light|torch)\\b.*\\b(on)\\b").containsMatchIn(lower) ->
                """{"type":"flashlight","state":"on"}"""
            Regex("\\b(turn off|switch off|disable|stop)\\b.*\\b(flashlight|flash\\s+light|torch)\\b|\\b(flashlight|flash\\s+light|torch)\\b.*\\b(off)\\b").containsMatchIn(lower) ->
                """{"type":"flashlight","state":"off"}"""
            Regex("\\b(toggle|flash)\\b.*\\b(flashlight|flash\\s+light|torch)\\b").containsMatchIn(lower) || lower == "flashlight" || lower == "torch" ->
                """{"type":"flashlight","state":"toggle"}"""
            Regex("\\b(volume up|turn up( the)? volume|louder|increase( the)? volume)\\b").containsMatchIn(lower) ->
                """{"type":"volume","direction":"up"}"""
            Regex("\\b(volume down|lower( the)? volume|quieter|decrease( the)? volume|turn down( the)? volume)\\b").containsMatchIn(lower) ->
                """{"type":"volume","direction":"down"}"""
            Regex("\\b(mute( the)? (volume|sound|audio)|silence volume)\\b").containsMatchIn(lower) || lower == "mute" ->
                """{"type":"volume","direction":"mute"}"""
            Regex("\\b(unmute|restore sound)\\b").containsMatchIn(lower) ->
                """{"type":"volume","direction":"unmute"}"""
            Regex("\\b(pause music|stop music|pause media|pause song)\\b").containsMatchIn(lower) ->
                """{"type":"media_control","command":"pause"}"""
            Regex("\\b(resume music|resume media|play music)\\b").containsMatchIn(lower) ->
                """{"type":"media_control","command":"play"}"""
            Regex("\\b(next song|skip song|skip track|next track)\\b").containsMatchIn(lower) ->
                """{"type":"media_control","command":"next"}"""
            Regex("\\b(previous song|prev song|previous track|last track)\\b").containsMatchIn(lower) ->
                """{"type":"media_control","command":"previous"}"""
            Regex("\\b(open wifi|wifi settings|open wi-fi|wi-fi settings)\\b").containsMatchIn(lower) ->
                """{"type":"open_settings","section":"wifi"}"""
            Regex("\\b(open bluetooth|bluetooth settings)\\b").containsMatchIn(lower) ->
                """{"type":"open_settings","section":"bluetooth"}"""
            Regex("\\b(open settings|phone settings|device settings)\\b").containsMatchIn(lower) ->
                """{"type":"open_settings","section":"main"}"""
            else -> null
        }
    }

    private fun interceptDirectDeviceCommand(text: String): DirectCommandMatch? {
        val rawJson = matchDirectDeviceCommandJson(text) ?: return null
        val outcome = com.example.engine.DeviceActionHelper.executeActionJson(container.appContext, rawJson)
        val neededPerm = outcome.requiredPermission
        if (!outcome.launched && neededPerm != null) {
            com.example.engine.PendingDevicePermissionBus.request(
                permission = neededPerm,
                rawJson = rawJson,
                rationale = outcome.summary
            )
        }
        return DirectCommandMatch(rawJson = rawJson, outcome = outcome)
    }

    fun sendMessage(
        userText: String,
        workspaceId: String,
        workspaceSystemPrompt: String,
        knowledgeContextSummary: String,
        catalog: List<CatalogModel>
    ) {
        val trimmed = userText.trim()
        val attachments = _pendingAttachments.value
        if (trimmed.isEmpty() && attachments.isEmpty()) return
        if (workspaceId.isNotBlank()) lastWorkspaceId = workspaceId
        lastWorkspaceSystemPrompt = workspaceSystemPrompt
        lastKnowledgeContextSummary = knowledgeContextSummary

        val isSingleShotNew = com.example.engine.WorkModeResolver.prefersSingleShotCreation(trimmed) ||
            !com.example.engine.WorkModeResolver.shouldUseDuskScaffold(trimmed, projectIsEmpty = true)
        if (!currentHasChosenStorageBackend &&
            !storagePromptDismissedThisSession &&
            !planApprovedForNextRun &&
            !isSingleShotNew &&
            CreationSourceTracker.classifyPromptIntent(trimmed, false, attachments.isNotEmpty()) == PromptIntent.CREATE_NEW
        ) {
            pendingStorageDraftText = trimmed
            deferredSendAfterStorageChoice = {
                sendMessage(
                    userText = userText,
                    workspaceId = workspaceId,
                    workspaceSystemPrompt = workspaceSystemPrompt,
                    knowledgeContextSummary = knowledgeContextSummary,
                    catalog = catalog
                )
            }
            _firstProjectStoragePromptVisible.value = true
            return
        }

        val isPlanningPass = false
        val (model, routingNote) = resolveEffectiveModelWithNote(
            catalog = catalog,
            attachments = attachments,
            isPlanningPass = isPlanningPass
        )
        activeGenerationJob?.cancel()
        activeGenerationJob = viewModelScope.launch {
            _chatError.value = null
            _highDemandPause.value = null
            _pendingPlanProposal.value = null
            _isGenerating.value = true
            _streamingContent.value = ""
            _streamingReasoning.value = ""
            toolExecutor.autoTodoTracker.clear()

            val now = System.currentTimeMillis()
            val taskId = "turn_${UUID.randomUUID().toString().take(8)}"
            currentTurnTaskId = taskId
            val convId = try {
                ensureActiveConversationId(
                    workspaceId = workspaceId,
                    model = model,
                    titleHint = trimmed.take(48).ifBlank { "Multimodal Thread" },
                    nowMillis = now
                )
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                _isGenerating.value = false
                _streamingContent.value = ""
                _streamingReasoning.value = ""
                _chatError.value = t.localizedMessage ?: "Unable to start conversation. Please retry."
                currentTurnTaskId = null
                return@launch
            }
            // Persist any explicit user preference directives (e.g., "stop verbose planning", "no one-shot HTML")
            runCatching {
                val extractedPrefs = com.example.ai.WorkspacePreferenceMemorySynthesizer.extractPreferencesFromPrompt(trimmed, now)
                extractedPrefs.forEach { pref ->
                    container.database.userPreferenceDao().upsert(pref)
                }
                container.database.conversationDraftDao().deleteByConversationId(convId)
            }

            // Large Paste & Text-Attachment Interception (> 15,000 chars persisted & deduplicated in Room)
            val threshold = com.example.ai.PromptInjectionBuilder.PASTE_INTERCEPT_THRESHOLD_CHARS
            val artifactDao = container.database.localSourceArtifactDao()
            val existingConvArtifacts = runCatching { artifactDao.listByConversation(convId) }.getOrDefault(emptyList())
            val interceptedDescriptors = mutableListOf<com.example.ai.PastedArtifactDescriptor>()
            val effectiveAttachments = mutableListOf<ChatAttachment>()

            for (att in attachments) {
                val snippet = att.textSnippet
                if (!snippet.isNullOrBlank() && snippet.length > threshold) {
                    val lines = snippet.replace("\r\n", "\n").lines()
                    val existingMatch = existingConvArtifacts.firstOrNull {
                        it.charCount == snippet.length && it.content == snippet
                    }
                    val artId = existingMatch?.id ?: "paste_${UUID.randomUUID().toString().take(10)}"
                    val artLabel = existingMatch?.label ?: att.name
                    val lang = existingMatch?.language ?: att.name.substringAfterLast('.', "txt").lowercase()
                    if (existingMatch == null) {
                        artifactDao.upsert(
                            com.example.data.local.LocalSourceArtifactEntity(
                                id = artId,
                                conversationId = convId,
                                label = artLabel,
                                language = lang,
                                content = snippet,
                                lineCount = lines.size,
                                charCount = snippet.length,
                                createdAtMillis = now
                            )
                        )
                    }
                    interceptedDescriptors += com.example.ai.PastedArtifactDescriptor(
                        artifactId = artId,
                        label = artLabel,
                        language = lang,
                        lineCount = lines.size,
                        previewExcerpt = lines.take(25).joinToString("\n")
                    )
                    // Keep lightweight attachment reference without raw multi-MB body
                    effectiveAttachments += att.copy(
                        textSnippet = "<document id=\"$artId\" source=\"pasted_text\" label=\"$artLabel\" lines=\"${lines.size}\" />"
                    )
                } else {
                    effectiveAttachments += att
                }
            }

            var isPastedMessage = interceptedDescriptors.isNotEmpty()
            var primaryArtifactId = interceptedDescriptors.firstOrNull()?.artifactId.orEmpty()
            var primaryLineCount = interceptedDescriptors.firstOrNull()?.lineCount ?: 0
            var visibleUserContent = trimmed

            if (trimmed.length > threshold) {
                val lines = trimmed.replace("\r\n", "\n").lines()
                val existingMatch = existingConvArtifacts.firstOrNull {
                    it.charCount == trimmed.length && it.content == trimmed
                }
                val artId = existingMatch?.id ?: "paste_${UUID.randomUUID().toString().take(10)}"
                val detectedName = existingMatch?.label
                    ?: ProgressiveContextReader.detectPasteFilename(trimmed, interceptedDescriptors.size + 1)
                val lang = existingMatch?.language ?: detectedName.substringAfterLast('.', "txt").lowercase()
                if (existingMatch == null) {
                    artifactDao.upsert(
                        com.example.data.local.LocalSourceArtifactEntity(
                            id = artId,
                            conversationId = convId,
                            label = detectedName,
                            language = lang,
                            content = trimmed,
                            lineCount = lines.size,
                            charCount = trimmed.length,
                            createdAtMillis = now
                        )
                    )
                }
                interceptedDescriptors += com.example.ai.PastedArtifactDescriptor(
                    artifactId = artId,
                    label = detectedName,
                    language = lang,
                    lineCount = lines.size,
                    previewExcerpt = lines.take(25).joinToString("\n")
                )
                isPastedMessage = true
                if (primaryArtifactId.isBlank()) {
                    primaryArtifactId = artId
                    primaryLineCount = lines.size
                }
                visibleUserContent = ""
            }

            val userMsg = MessageEntity(
                id = "msg_${UUID.randomUUID().toString().take(10)}",
                conversationId = convId,
                role = "user",
                content = visibleUserContent,
                providerId = model.providerId.id,
                modelId = model.id,
                attachmentsSummary = attachments.joinToString(", ") { it.name },
                createdAtMillis = now,
                isPastedText = isPastedMessage,
                pastedArtifactId = primaryArtifactId,
                pastedLineCount = primaryLineCount
            )
            container.database.messageDao().upsert(userMsg)
            if (effectiveAttachments.isNotEmpty()) {
                synchronized(attachmentsByUserMsgId) {
                    attachmentsByUserMsgId[userMsg.id] = effectiveAttachments
                }
                val persistedAttachments = com.example.engine.ChatAttachmentStore.persistAttachments(
                    context = container.appContext,
                    conversationId = convId,
                    messageId = userMsg.id,
                    attachments = effectiveAttachments,
                    createdAtMillis = now
                )
                if (persistedAttachments.isNotEmpty()) {
                    runCatching { container.database.chatAttachmentDao().upsertAll(persistedAttachments) }
                }
            }
            _pendingAttachments.value = emptyList()
            if (catalog.isNotEmpty()) latestCatalogSnapshot = catalog

            // Instant local fast-path for explicit stop/cancel prompts without triggering any model call
            if (attachments.isEmpty() && CreationSourceTracker.isStopOrCancelPrompt(trimmed)) {
                val doneAt = System.currentTimeMillis()
                container.database.messageDao().upsert(
                    MessageEntity(
                        id = "msg_${UUID.randomUUID().toString().take(10)}",
                        conversationId = convId,
                        role = "assistant",
                        content = "Stopped. Let me know what you'd like to do next.",
                        providerId = model.providerId.id,
                        modelId = model.id,
                        createdAtMillis = doneAt
                    )
                )
                clearLiveStreamingUi()
                return@launch
            }

            // Zero-button offline/online DeviceIntentRouter fast-path in text chat
            if (attachments.isEmpty() && trimmed.isNotEmpty()) {
                val intentOutcome = withContext(Dispatchers.Main) {
                    com.example.voice.DeviceIntentRouter.handleVoiceUtterance(
                        context = container.appContext,
                        dao = container.database.pendingVoiceActionDao(),
                        transcript = trimmed,
                        confidence = 1.0f,
                        inputSource = com.example.voice.DeviceIntentRouter.IntentInputSource.TEXT_CHAT
                    )
                }
                if (intentOutcome != null) {
                    val replyText = when (intentOutcome) {
                        is com.example.voice.VoiceIntentResolution.ExecutedImmediate -> intentOutcome.spokenReply
                        is com.example.voice.VoiceIntentResolution.AwaitingSpokenConfirmation -> intentOutcome.spokenQuestion
                        is com.example.voice.VoiceIntentResolution.ConfirmationResolved -> intentOutcome.spokenReply
                        is com.example.voice.VoiceIntentResolution.Blocked -> intentOutcome.spokenReply
                    }
                    val assistantMsgId = "msg_${UUID.randomUUID().toString().take(10)}"
                    container.database.messageDao().upsert(
                        MessageEntity(
                            id = assistantMsgId,
                            conversationId = convId,
                            role = "assistant",
                            content = replyText,
                            providerId = model.providerId.id,
                            modelId = model.id,
                            createdAtMillis = System.currentTimeMillis()
                        )
                    )
                    clearLiveStreamingUi()
                    return@launch
                }
            }

            dispatchTurnToWorker(
                taskId = taskId,
                convId = convId,
                workspaceId = workspaceId,
                userTextSummary = trimmed,
                model = model,
                attachmentMessageId = userMsg.id,
                workspaceSystemPrompt = workspaceSystemPrompt,
                knowledgeContextSummary = knowledgeContextSummary,
                routingNote = routingNote,
                pastedArtifacts = interceptedDescriptors
            )
        }
    }

    private fun dispatchTurnToWorker(
        taskId: String = "turn_${UUID.randomUUID().toString().take(8)}",
        convId: String,
        workspaceId: String = lastWorkspaceId,
        userTextSummary: String,
        model: CatalogModel,
        attachmentMessageId: String = "",
        workspaceSystemPrompt: String,
        knowledgeContextSummary: String,
        routingNote: String? = null,
        pastedArtifacts: List<com.example.ai.PastedArtifactDescriptor> = emptyList(),
        isApprovedPlanOverride: Boolean = false
    ) {
        val rebuildSummary = pendingRebuildFailureSummary
        pendingRebuildFailureSummary = ""
        val projectId = resolveProjectIdForConversation(convId)
        val request = com.example.engine.AiWorkerTurnRequest(
            taskId = taskId,
            conversationId = convId,
            projectId = projectId,
            workspaceId = workspaceId.ifBlank { lastWorkspaceId },
            userTextSummary = userTextSummary,
            model = model,
            attachmentMessageId = attachmentMessageId,
            workspaceSystemPrompt = workspaceSystemPrompt,
            knowledgeContextSummary = knowledgeContextSummary,
            customInstructions = _customInstructions.value,
            includeWorkspaceKnowledge = _includeWorkspaceKnowledge.value,
            routingNote = routingNote,
            searchGroundingEnabled = _searchGroundingEnabled.value,
            highThinkingEnabled = _highThinkingEnabled.value,
            allowAutoFallback = activeAutoFallbackEnabled.value,
            steeringModeName = _activeSteeringMode.value.name,
            rebuildFailureSummary = rebuildSummary,
            pastedArtifacts = pastedArtifacts,
            isApprovedPlanOverride = isApprovedPlanOverride || planApprovedForNextRun
        )
        planApprovedForNextRun = false
        currentTurnTaskId = taskId
        com.example.ai.ProviderCatalogCache.save(
            container.appContext,
            latestCatalogSnapshot,
            latestConnectedProviders
        )
        container.aiWorkerCoordinator.enqueueTurnExecution(request)
        startObservingWorkerTask(taskId, convId, promptForPause = userTextSummary)
    }

    suspend fun loadPastedArtifactContent(artifactId: String): com.example.data.local.LocalSourceArtifactEntity? =
        withContext(Dispatchers.IO) {
            container.database.localSourceArtifactDao().getById(artifactId)
        }

    /**
     * Launches an iterative improvement turn with the COMPLETE creation source attached cleanly
     * so the user's visible chat bubble stays concise while AIO inspects and edits the real code.
     */
    fun sendCreationImproveMessage(
        visiblePrompt: String,
        title: String,
        rawSource: String,
        language: String,
        workspaceId: String,
        workspaceSystemPrompt: String,
        knowledgeContextSummary: String,
        catalog: List<CatalogModel>
    ) {
        val cleanTitle = title.trim().ifBlank { "creation" }
        val ext = if (language.equals("aio", ignoreCase = true)) "aio" else "html"
        val slug = cleanTitle.lowercase()
            .replace(Regex("[^a-z0-9]+"), "_")
            .trim('_')
            .take(28)
            .ifBlank { "creation" }
        val sourceAttachment = ChatAttachment(
            name = "$slug.$ext",
            mimeType = "text/plain",
            textSnippet = rawSource
        )
        _pendingAttachments.value = listOf(sourceAttachment)
        sendMessage(
            userText = visiblePrompt.trim().ifBlank { "Improve \"$cleanTitle\" while keeping everything that already works." },
            workspaceId = workspaceId,
            workspaceSystemPrompt = workspaceSystemPrompt,
            knowledgeContextSummary = knowledgeContextSummary,
            catalog = catalog
        )
    }

    /**
     * Dispatches a structured runtime/static repair payload from GameWindowActivity Console /
     * Pre-render Inspector straight back into the SAME active chat session without resetting threads.
     */
    fun sendStructuredRepairRequest(
        request: com.example.engine.AioRepairRequest,
        workspaceId: String,
        workspaceSystemPrompt: String,
        knowledgeContextSummary: String,
        catalog: List<CatalogModel>
    ) {
        if (_activeConversationId.value == null && !request.conversationId.isNullOrBlank()) {
            _activeConversationId.value = request.conversationId
        }
        sendMessage(
            userText = request.buildRepairPrompt(),
            workspaceId = workspaceId,
            workspaceSystemPrompt = workspaceSystemPrompt,
            knowledgeContextSummary = knowledgeContextSummary,
            catalog = catalog
        )
    }

    fun proceedWithPlan(
        workspaceId: String,
        workspaceSystemPrompt: String,
        knowledgeContextSummary: String,
        catalog: List<CatalogModel>
    ) {
        if (_isGenerating.value) return
        val proposal = _pendingPlanProposal.value
        _pendingPlanProposal.value = null
        _planModeEnabled.value = false
        planApprovedForNextRun = true
        if (workspaceId.isNotBlank()) lastWorkspaceId = workspaceId
        lastWorkspaceSystemPrompt = workspaceSystemPrompt
        lastKnowledgeContextSummary = knowledgeContextSummary
        if (catalog.isNotEmpty()) latestCatalogSnapshot = catalog
        val effectiveCatalog = catalog.ifEmpty { latestCatalogSnapshot }
        val (model, routingNote) = resolveEffectiveModelWithNote(
            catalog = effectiveCatalog,
            attachments = emptyList(),
            isPlanningPass = false
        )
        val projId = proposal?.projectId?.takeIf { it.isNotBlank() }
            ?: _roadmapState.value?.projectId.orEmpty()
        val planRef = proposal?.title?.takeIf { it.isNotBlank() }?.let { " ($it)" }.orEmpty()

        activeGenerationJob?.cancel()
        activeGenerationJob = viewModelScope.launch {
            _chatError.value = null
            _highDemandPause.value = null
            _isGenerating.value = true
            _streamingContent.value = ""
            _streamingReasoning.value = ""
            val now = System.currentTimeMillis()
            val convId = proposal?.conversationId?.takeIf { it.isNotBlank() }
                ?: ensureActiveConversationId(
                    workspaceId = workspaceId,
                    model = model,
                    titleHint = proposal?.title?.take(48).orEmpty().ifBlank { "Approved Plan" },
                    nowMillis = now
                )
            val resolvedProjId = projId.ifBlank {
                conversations.value.firstOrNull { it.id == convId }?.boundProjectId.orEmpty()
                    .ifBlank { "proj_${convId.takeLast(10).replace(Regex("[^A-Za-z0-9_-]"), "_")}" }
            }
            if (resolvedProjId.isNotBlank()) {
                val convRow = withContext(Dispatchers.IO) {
                    container.database.conversationDao().getById(convId)
                }
                if (convRow != null && convRow.boundProjectId.isBlank()) {
                    withContext(Dispatchers.IO) {
                        container.database.conversationDao().upsert(convRow.copy(boundProjectId = resolvedProjId))
                    }
                }
            }
            if (resolvedProjId.isNotBlank() && proposal != null) {
                val loaded = runCatching { container.planRoadmapManager.loadOrRehydrate(resolvedProjId) }.getOrNull()
                if (loaded == null || loaded.points.isEmpty()) {
                    val pts = proposal.milestones.mapIndexed { idx, ms ->
                        com.example.engine.PlanPoint(
                            id = ms.id.ifBlank { "P${idx + 1}" },
                            title = ms.label.removePrefix("${ms.id} ").trim().ifBlank { ms.label }
                        )
                    }
                    if (pts.isNotEmpty()) {
                        container.planRoadmapManager.createPlan(
                            projectId = resolvedProjId,
                            pointsInput = pts,
                            planTitle = proposal.title.ifBlank { "Implementation Plan" },
                            planMarkdown = proposal.markdown,
                            isPlanMode = false
                        )
                    }
                }
            }
            val approvedResult = if (resolvedProjId.isNotBlank()) {
                container.planRoadmapManager.approvePlan(resolvedProjId)
            } else null
            if (approvedResult != null) {
                syncRoadmapUiFromPlanState(approvedResult.state, toolActionHint = "starting execution")
            }

            val approveUserMsg = "Approve & run plan$planRef."
            container.database.messageDao().upsert(
                MessageEntity(
                    id = "msg_${UUID.randomUUID().toString().take(10)}",
                    conversationId = convId,
                    role = "user",
                    content = approveUserMsg,
                    providerId = model.providerId.id,
                    modelId = model.id,
                    createdAtMillis = now
                )
            )

            val planPoints = approvedResult?.state?.points.orEmpty()
            val pendingQueue = ArrayDeque(
                planPoints.filter {
                    it.status != com.example.engine.PlanPointStatus.DONE &&
                        it.status != com.example.engine.PlanPointStatus.SKIPPED
                }
            )
            if (pendingQueue.isEmpty()) {
                dispatchTurnToWorker(
                    convId = convId,
                    workspaceId = workspaceId,
                    userTextSummary = approveUserMsg,
                    model = model,
                    workspaceSystemPrompt = workspaceSystemPrompt,
                    knowledgeContextSummary = knowledgeContextSummary,
                    routingNote = routingNote,
                    isApprovedPlanOverride = true
                )
                return@launch
            }

            executeDeterministicPlanQueue(
                convId = convId,
                projectId = resolvedProjId,
                planTitle = approvedResult?.state?.planTitle ?: proposal?.title.orEmpty().ifBlank { "Implementation Plan" },
                model = model,
                queue = pendingQueue,
                allPoints = planPoints,
                workspaceSystemPrompt = workspaceSystemPrompt,
                knowledgeContextSummary = knowledgeContextSummary,
                routingNote = routingNote
            )
        }
    }

    private fun buildPlanStepCallbacks(): com.example.engine.AiTurnCallbacks = object : com.example.engine.AiTurnCallbacks {
        override fun onStatus(message: String?) {
            _activeToolStatus.value = message
        }

        override fun onNotice(message: String?) {
            _compactionNotice.value = message
        }

        override fun onStreamUpdate(
            streamedText: String,
            reasoningText: String,
            segmentsJson: String,
            todosJson: String
        ) {
            _streamingContent.value = streamedText
            _streamingReasoning.value = reasoningText
            if (segmentsJson.isNotBlank()) {
                _streamingSegments.value = com.example.engine.TurnTimelineCodec.extractFromTrace(segmentsJson)
            }
            if (todosJson.isNotBlank()) {
                val todos = com.example.engine.AutoTodoParser.extractFromTrace(todosJson)
                if (todos.isNotEmpty()) toolExecutor.autoTodoTracker.replace(todos)
            }
        }

        override fun onToolConfirmations(messageId: String, items: List<com.example.engine.AioToolInvocation>) {
            val map = _toolConfirmations.value.toMutableMap()
            map[messageId] = items
            _toolConfirmations.value = map
            _activeConfirmationMessageId.value = if (items.any { it.status == com.example.engine.ToolConfirmationStatus.PENDING }) {
                messageId
            } else null
        }

        override suspend fun awaitToolApproval(
            messageId: String,
            call: com.example.engine.AioToolInvocation,
            detail: String
        ): Pair<Boolean, String> {
            val key = "$messageId:${call.id}"
            val waiter = kotlinx.coroutines.CompletableDeferred<Pair<Boolean, String>>()
            pendingToolGateWaiters[key]?.complete(false to "Replaced")
            pendingToolGateWaiters[key] = waiter
            val outcome = try {
                waiter.await()
            } finally {
                pendingToolGateWaiters.remove(key)
            }
            return outcome
        }

        override suspend fun awaitConsent(sender: android.content.IntentSender): Boolean {
            val waiter = kotlinx.coroutines.CompletableDeferred<Boolean>()
            activeConsentWaiter?.complete(false)
            activeConsentWaiter = waiter
            _pendingToolConsent.value = sender
            return kotlinx.coroutines.withTimeoutOrNull(120_000L) { waiter.await() } ?: false
        }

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
            _highDemandPause.value = HighDemandPauseState(
                tier = currentAioTier,
                message = friendlyMessage,
                promptText = "",
                workspaceId = lastWorkspaceId,
                failedProviderId = providerId,
                failedModelId = modelId,
                failedModelName = modelLabel,
                errorCode = code,
                canSwitchWebAccount = canSwitchWebAccount,
                resetTimeHint = if (retryAfterMs > 0L) "in ${retryAfterMs / 1000L}s" else "",
                isEmptyResponse = isEmptyResponse
            )
        }

        override fun onRateLimitAskPrompt(prompt: com.example.ui.components.RateLimitAskPromptUi) {
            _rateLimitAskPrompt.value = prompt
        }

        override fun onEmptyReplyPrompt(prompt: com.example.ui.components.EmptyReplyPromptUi) {
            _emptyReplyPrompt.value = prompt
        }

        override fun onRoadmapProgress(stepLabel: String, phase: String, progressPercent: Int, failed: Boolean) {
            val currentRoad = _roadmapState.value ?: return
            _roadmapState.value = currentRoad.copy(
                planPhaseName = phase,
                progressPercent = progressPercent,
                focusingOnStep = stepLabel
            )
        }
    }

    private suspend fun executeDeterministicPlanQueue(
        convId: String,
        projectId: String,
        planTitle: String,
        model: CatalogModel,
        queue: ArrayDeque<com.example.engine.PlanPoint>,
        allPoints: List<com.example.engine.PlanPoint>,
        workspaceSystemPrompt: String,
        knowledgeContextSummary: String,
        routingNote: String?,
        catalog: List<CatalogModel> = latestCatalogSnapshot
    ) {
        val totalSteps = allPoints.size.coerceAtLeast(queue.size)
        val combinedPatchedPaths = linkedSetOf<String>()
        val combinedDuskMarkers = linkedSetOf<String>()
        val combinedToolConfirmations = mutableListOf<com.example.engine.AioToolInvocation>()
        val aggregatedSummary = StringBuilder()
        val aggregatedReasoning = StringBuilder()
        val engine = com.example.engine.AiTurnEngine(container)
        val stepCallbacks = buildPlanStepCallbacks()

        try {
            var haltedByFailure = false
            while (queue.isNotEmpty() && viewModelScope.isActive) {
                val pt = queue.first()
                val stepIndex = (allPoints.indexOfFirst { it.id == pt.id } + 1).coerceAtLeast(1)
                _activeStepExecution.value = ActiveStepExecution(
                    stepIndex = stepIndex,
                    totalSteps = totalSteps,
                    pointId = pt.id,
                    title = pt.title,
                    checkHint = pt.checkHint,
                    deliverable = pt.deliverable,
                    toolRoundsForStep = 0
                )
                val stepPrompt = buildString {
                    append("Execute ONLY roadmap step ").append(pt.id).append(" (").append(pt.title).append(") ")
                    append("[").append(stepIndex).append('/').append(totalSteps).append("] of plan \"").append(planTitle).append("\".\n")
                    if (pt.deliverable.isNotBlank()) {
                        append("- Target deliverable: ").append(pt.deliverable).append('\n')
                    }
                    if (pt.checkHint.isNotBlank()) {
                        append("- Verification check to pass: ").append(pt.checkHint).append('\n')
                    }
                    append("- Work strictly with workspace tools (`write_files_batch`, `write_file`, `apply_patch`, `dusk_check`, `preview_verify`) to complete this step.\n")
                    append("- Do NOT advance to later steps, emit placeholders, or declare the full plan complete.")
                }

                val stepRequest = com.example.engine.AiWorkerTurnRequest(
                    taskId = "planstep_${UUID.randomUUID().toString().take(8)}",
                    conversationId = convId,
                    projectId = projectId,
                    workspaceId = lastWorkspaceId,
                    userTextSummary = "Step ${pt.id}: ${pt.title}",
                    model = model,
                    workspaceSystemPrompt = workspaceSystemPrompt,
                    knowledgeContextSummary = knowledgeContextSummary,
                    customInstructions = _customInstructions.value,
                    includeWorkspaceKnowledge = _includeWorkspaceKnowledge.value,
                    routingNote = routingNote,
                    searchGroundingEnabled = _searchGroundingEnabled.value,
                    highThinkingEnabled = _highThinkingEnabled.value,
                    allowAutoFallback = activeAutoFallbackEnabled.value,
                    steeringModeName = _activeSteeringMode.value.name,
                    isApprovedPlanOverride = true,
                    approvedStepOverridePrompt = stepPrompt,
                    deferMessageSaveForSequencer = true
                )
                val stepOutcome = engine.executeTurn(
                    request = stepRequest,
                    catalog = catalog.ifEmpty { latestCatalogSnapshot },
                    connectedProviders = latestConnectedProviders,
                    callbacks = stepCallbacks
                )

                combinedPatchedPaths.addAll(stepOutcome.patchedFilePaths)
                combinedDuskMarkers.addAll(stepOutcome.duskFileMarkers)
                combinedToolConfirmations.addAll(stepOutcome.toolConfirmations)
                if (stepOutcome.finalReasoning.isNotBlank()) {
                    if (aggregatedReasoning.isNotEmpty()) aggregatedReasoning.append('\n')
                    aggregatedReasoning.append(stepOutcome.finalReasoning.trim())
                }

                val postStepPlan = runCatching { container.planRoadmapManager.loadOrRehydrate(projectId) }.getOrNull()
                if (postStepPlan?.blockedPoint != null || !stepOutcome.error.isNullOrBlank()) {
                    val reason = postStepPlan?.blockedPoint?.reason?.ifBlank { null }
                        ?: stepOutcome.error
                        ?: "Step execution failed"
                    haltedByFailure = true
                    _chatError.value = if (currentDeveloperMode) {
                        reason
                    } else {
                        "Paused at ${pt.id} (${pt.title}): ${reason.take(140)}"
                    }
                    if (aggregatedSummary.isNotEmpty()) aggregatedSummary.append("\n\n")
                    aggregatedSummary.append("**${pt.id} Blocked:** $reason")
                    if (postStepPlan != null) syncRoadmapUiFromPlanState(postStepPlan)
                    break
                }

                val latestPointState = postStepPlan?.points?.firstOrNull { it.id == pt.id }
                val verifyResult = if (latestPointState?.status == com.example.engine.PlanPointStatus.DONE) {
                    com.example.engine.PlanOperationResult(true, latestPointState.evidence.ifBlank { "Verified by tool" }, postStepPlan)
                } else {
                    val stepEvidence = stepOutcome.finalContent.trim().lineSequence().firstOrNull()?.take(180).orEmpty()
                        .ifBlank {
                            if (stepOutcome.patchedFilePaths.isNotEmpty()) {
                                "Updated ${stepOutcome.patchedFilePaths.joinToString(", ") { it.substringAfterLast('/') }}"
                            } else {
                                "Completed step ${pt.id}"
                            }
                        }
                    container.planRoadmapManager.updatePlanPoint(
                        projectId = projectId,
                        pointId = pt.id,
                        action = "status",
                        requestedStatus = com.example.engine.PlanPointStatus.DONE,
                        evidence = stepEvidence,
                        verificationCheck = { checkPt ->
                            val checkCmd = checkPt.checkHint.trim().ifBlank { "aio check" }
                            if (checkCmd.lowercase().startsWith("aio plan")) {
                                false to "Recursive 'aio plan' check command is not allowed"
                            } else {
                                val compileFiles = runCatching { container.aioSandboxVfs.readTextFilesForCompile(projectId) }.getOrDefault(emptyMap())
                                if (checkCmd.equals("aio check", ignoreCase = true) && compileFiles.isEmpty() && stepOutcome.finalContent.isNotBlank()) {
                                    true to stepEvidence
                                } else {
                                    val checkRes = container.aioLocalShellEngine.execute(projectId, checkCmd)
                                    (checkRes.exitCode == 0) to (stepEvidence.ifBlank { checkRes.summary })
                                }
                            }
                        }
                    )
                }

                syncRoadmapUiFromPlanState(verifyResult.state, toolActionHint = if (verifyResult.ok) "verified ${pt.id}" else "blocked ${pt.id}")
                if (!verifyResult.ok) {
                    haltedByFailure = true
                    if (aggregatedSummary.isNotEmpty()) aggregatedSummary.append("\n\n")
                    aggregatedSummary.append("**${pt.id} Verification Failed:** ${verifyResult.message}")
                    break
                }

                _activeStepExecution.value = _activeStepExecution.value?.copy(verifiedProof = verifyResult.message)
                queue.removeFirst()
                if (stepOutcome.finalContent.isNotBlank()) {
                    if (aggregatedSummary.isNotEmpty()) aggregatedSummary.append("\n\n")
                    aggregatedSummary.append("### ${pt.id}: ${pt.title}\n").append(stepOutcome.finalContent.trim())
                }
            }

            if (aggregatedSummary.isNotBlank() || combinedPatchedPaths.isNotEmpty() || combinedDuskMarkers.isNotEmpty()) {
                val finalSummaryText = aggregatedSummary.toString().ifBlank {
                    if (haltedByFailure) "Plan execution paused at a blocked step." else "Completed all $totalSteps planned steps."
                }
                engine.saveAggregatedPlanSummary(
                    convId = convId,
                    projectId = projectId,
                    planTitle = planTitle,
                    finalSummaryText = finalSummaryText,
                    aggregatedReasoning = aggregatedReasoning.toString().trim(),
                    model = model,
                    patchedFilePaths = combinedPatchedPaths.toList(),
                    duskFileMarkers = combinedDuskMarkers.toList(),
                    toolConfirmations = combinedToolConfirmations,
                    highThinkingEnabled = _highThinkingEnabled.value,
                    allowAutoFallback = activeAutoFallbackEnabled.value,
                    developerMode = currentDeveloperMode,
                    aioTier = currentAioTier,
                    defaultWorkspaceId = lastWorkspaceId,
                    callbacks = stepCallbacks
                )
            }
        } finally {
            _activeStepExecution.value = null
            clearLiveStreamingUi()
            planApprovedForNextRun = false
        }
    }

    fun revisePlan(
        feedback: String,
        workspaceId: String,
        workspaceSystemPrompt: String,
        knowledgeContextSummary: String,
        catalog: List<CatalogModel>
    ) {
        if (_isGenerating.value) return
        val cleanFeedback = feedback.trim()
        if (cleanFeedback.isBlank()) return
        _planModeEnabled.value = false
        planApprovedForNextRun = false
        _pendingPlanProposal.value = null
        viewModelScope.launch {
            sendMessage(
                userText = "Update the approach with this feedback: $cleanFeedback",
                workspaceId = workspaceId,
                workspaceSystemPrompt = workspaceSystemPrompt,
                knowledgeContextSummary = knowledgeContextSummary,
                catalog = catalog
            )
        }
    }

    fun regenerateLastResponse(
        workspaceSystemPrompt: String,
        knowledgeContextSummary: String,
        catalog: List<CatalogModel>
    ) {
        val convId = _activeConversationId.value ?: return
        val msgs = activeMessages.value
        val lastUser = msgs.lastOrNull { it.role == "user" } ?: return
        val effectiveCatalog = catalog.ifEmpty { latestCatalogSnapshot }
        if (workspaceSystemPrompt.isNotBlank()) lastWorkspaceSystemPrompt = workspaceSystemPrompt
        if (knowledgeContextSummary.isNotBlank()) lastKnowledgeContextSummary = knowledgeContextSummary

        activeGenerationJob?.cancel()
        activeGenerationJob = viewModelScope.launch {
            val preservedAttachments = resolveMessageAttachments(lastUser.id)
            val (model, routingNote) = resolveEffectiveModelWithNote(effectiveCatalog, preservedAttachments)
            container.database.messageDao().deleteAfter(convId, lastUser.createdAtMillis)
            _pendingPlanProposal.value = null
            _activeStepExecution.value = null
            planApprovedForNextRun = false
            _isGenerating.value = true
            _streamingContent.value = ""
            _streamingReasoning.value = ""
            _chatError.value = null
            _highDemandPause.value = null

            dispatchTurnToWorker(
                convId = convId,
                workspaceId = lastWorkspaceId,
                userTextSummary = lastUser.content,
                model = model,
                attachmentMessageId = lastUser.id,
                workspaceSystemPrompt = workspaceSystemPrompt,
                knowledgeContextSummary = knowledgeContextSummary,
                routingNote = routingNote
            )
        }
    }

    fun editAndResend(
        message: MessageEntity,
        newContent: String,
        workspaceSystemPrompt: String,
        knowledgeContextSummary: String,
        catalog: List<CatalogModel>
    ) {
        val convId = _activeConversationId.value ?: return
        val effectiveCatalog = catalog.ifEmpty { latestCatalogSnapshot }
        if (workspaceSystemPrompt.isNotBlank()) lastWorkspaceSystemPrompt = workspaceSystemPrompt
        if (knowledgeContextSummary.isNotBlank()) lastKnowledgeContextSummary = knowledgeContextSummary
        activeGenerationJob?.cancel()
        activeGenerationJob = viewModelScope.launch {
            val preservedAttachments = resolveMessageAttachments(message.id)
            val (model, routingNote) = resolveEffectiveModelWithNote(effectiveCatalog, preservedAttachments)
            container.database.messageDao().deleteAfter(convId, message.createdAtMillis)
            container.database.messageDao().upsert(message.copy(content = newContent.trim()))
            _pendingPlanProposal.value = null
            _activeStepExecution.value = null
            planApprovedForNextRun = false
            _isGenerating.value = true
            _streamingContent.value = ""
            _streamingReasoning.value = ""
            _chatError.value = null
            _highDemandPause.value = null
            dispatchTurnToWorker(
                convId = convId,
                workspaceId = lastWorkspaceId,
                userTextSummary = newContent.trim(),
                model = model,
                attachmentMessageId = message.id,
                workspaceSystemPrompt = workspaceSystemPrompt,
                knowledgeContextSummary = knowledgeContextSummary,
                routingNote = routingNote
            )
        }
    }

    fun retryWithCodingEngine(
        assistantMessage: MessageEntity,
        workspaceSystemPrompt: String,
        knowledgeContextSummary: String,
        catalog: List<CatalogModel>,
        connectedProviderIds: Set<ProviderId> = latestConnectedProviders
    ) {
        val convId = _activeConversationId.value ?: return
        val msgs = activeMessages.value
        val assistantIdx = msgs.indexOfFirst { it.id == assistantMessage.id }
        val targetUserMsg = if (assistantIdx > 0) {
            msgs.take(assistantIdx).lastOrNull { it.role == "user" }
        } else {
            msgs.lastOrNull { it.role == "user" }
        } ?: return

        val effectiveCatalog = catalog.ifEmpty { latestCatalogSnapshot }
        activeGenerationJob?.cancel()
        activeGenerationJob = viewModelScope.launch {
            val preservedAttachments = resolveMessageAttachments(targetUserMsg.id)
            val needsVideo = preservedAttachments.any { it.bytes != null && it.mimeType.startsWith("video/") }
            val needsVision = !needsVideo && preservedAttachments.any { it.bitmap != null }
            val currentModel = resolveEffectiveModel(effectiveCatalog, preservedAttachments)
            val codingModel = AioModelCapabilityRouter.selectCodingEngineFallback(
                currentModel = currentModel,
                catalog = effectiveCatalog,
                connectedProviderIds = connectedProviderIds.ifEmpty { latestConnectedProviders },
                needsVision = needsVision,
                needsVideo = needsVideo,
                allowPaidFallback = false
            ) ?: currentModel

            if (!currentDeveloperMode && (codingModel.id != currentModel.id || codingModel.providerId != currentModel.providerId)) {
                selectModel(codingModel)
            }

            container.database.messageDao().deleteAfter(convId, targetUserMsg.createdAtMillis)
            _isGenerating.value = true
            _streamingContent.value = ""
            _streamingReasoning.value = ""
            _chatError.value = null
            dispatchTurnToWorker(
                convId = convId,
                workspaceId = lastWorkspaceId,
                userTextSummary = targetUserMsg.content,
                model = codingModel,
                attachmentMessageId = targetUserMsg.id,
                workspaceSystemPrompt = workspaceSystemPrompt,
                knowledgeContextSummary = knowledgeContextSummary,
                routingNote = if (currentDeveloperMode) "One-shot retry using ${codingModel.displayName} (selector kept on ${currentModel.displayName})" else "Retrying with coding engine…"
            )
        }
    }

    fun stopGeneration() {
        val activeTaskId = currentTurnTaskId
        val partialText = _streamingContent.value.trim()
        val partialReasoning = _streamingReasoning.value.trim()
        val convId = _activeConversationId.value
        val provId = _selectedProviderId.value.id
        val modId = _selectedModelId.value
        workerObserverJob?.cancel()
        workerObserverJob = null
        activeGenerationJob?.cancel()
        activeGenerationJob = null
        clearLiveStreamingUi()
        if (!activeTaskId.isNullOrBlank()) {
            // Worker service persists partial message cleanly inside :workstation_engine
            container.aiWorkerCoordinator.cancelWorkerTurn(activeTaskId)
        } else if (partialText.isNotBlank() && convId != null) {
            viewModelScope.launch {
                runCatching {
                    container.database.messageDao().upsert(
                        MessageEntity(
                            id = "msg_${UUID.randomUUID().toString().take(10)}",
                            conversationId = convId,
                            role = "assistant",
                            content = "$partialText\n\n_(Generation stopped)_",
                            reasoningTrace = partialReasoning,
                            providerId = provId,
                            modelId = modId,
                            tokenCount = (partialText.length / 4).coerceAtLeast(1),
                            createdAtMillis = System.currentTimeMillis()
                        )
                    )
                }
            }
        }
    }

    fun runMultiModelComparison(
        prompt: String,
        models: List<CatalogModel>,
        systemPrompt: String
    ) {
        if (prompt.isBlank() || models.isEmpty()) return
        viewModelScope.launch {
            _isGenerating.value = true
            _compareResults.value = emptyList()
            try {
                val results = coroutineScope {
                    models.take(3).map { m ->
                        async {
                            val adapter = container.providerRegistry.get(m.providerId)
                                ?: return@async m.displayName to "Provider adapter unavailable."
                            val acc = StringBuilder()
                            var err: String? = null
                            adapter.streamChat(
                                NormalizedChatRequest(
                                    model = m,
                                    messages = listOf(ChatTurn("user", prompt)),
                                    systemPrompt = systemPrompt
                                )
                            ).collect { ev ->
                                when (ev) {
                                    is NormalizedStreamEvent.Status -> Unit
                                    is NormalizedStreamEvent.Delta -> acc.append(ev.textDelta)
                                    is NormalizedStreamEvent.Completed -> if (acc.isEmpty()) acc.append(ev.fullText)
                                    is NormalizedStreamEvent.Error -> err = ev.message
                                }
                            }
                            m.displayName to (err ?: acc.toString().ifBlank { "No response." })
                        }
                    }.awaitAll()
                }
                _compareResults.value = results
            } catch (e: CancellationException) {
                throw e
            } finally {
                _isGenerating.value = false
            }
        }
    }

    fun setVoiceNaturalnessMode(mode: VoiceNaturalnessMode) {
        viewModelScope.launch {
            container.preferencesStore.setVoiceNaturalnessMode(mode)
            container.voiceSessionCoordinator.updateState { it.copy(lastTtsNotice = null) }
        }
    }

    fun setGeminiVoiceName(voiceName: String) {
        viewModelScope.launch {
            container.preferencesStore.setGeminiVoiceName(voiceName)
            container.voiceSessionCoordinator.updateState { it.copy(lastTtsNotice = null) }
        }
    }

    fun setVoiceInputEngine(engine: VoiceInputEngine) {
        viewModelScope.launch {
            container.preferencesStore.setVoiceInputEngine(engine)
        }
        val state = voiceCallState.value
        if (state.isOpen && state.isCallRunning && state.mode == VoiceCallMode.UNIVERSAL) {
            val targetPipeline = if (engine == VoiceInputEngine.MANUAL_TAP) {
                VoicePipelineMode.MANUAL_HOLD
            } else {
                VoicePipelineMode.CONTINUOUS_VAD
            }
            selectVoicePipeline(targetPipeline)
        }
    }

    fun commitActiveVoiceTurn() {
        container.universalVoiceEngine.commitPendingSpeechNow()
    }

    fun setVoiceTuning(rate: Float, pitch: Float) {
        container.universalVoiceEngine.setVoiceTuning(rate, pitch)
        viewModelScope.launch {
            container.preferencesStore.setVoiceTuning(rate, pitch)
        }
    }

    fun toggleVoiceNaturalnessMode() {
        viewModelScope.launch {
            val prefs = container.preferencesStore.preferences.first()
            val allModes = VoiceNaturalnessMode.entries
            val next = allModes[(allModes.indexOf(prefs.voiceNaturalnessMode) + 1) % allModes.size]
            container.preferencesStore.setVoiceNaturalnessMode(next)
            container.voiceSessionCoordinator.updateState { it.copy(lastTtsNotice = null) }
        }
    }

    fun loadDeviceVoices() {
        viewModelScope.launch {
            container.universalVoiceEngine.ensureTtsReady()
        }
    }

    fun selectDeviceVoice(voiceName: String) {
        container.universalVoiceEngine.selectVoiceByName(voiceName)
    }

    fun installSystemVoicesIntent(): android.content.Intent =
        container.universalVoiceEngine.installTtsDataIntent()

    fun auditionActiveVoice(
        sampleText: String = "Hey, I'm AIO. My natural voice is active and ready whenever you need me."
    ) {
        viewModelScope.launch {
            val prefs = container.preferencesStore.preferences.first()
            container.universalVoiceEngine.stopSpeaking()
            container.audioMediaHelper.stopPlayback()
            val playedCloud = speakCloudAudioIfSelected(
                cleanSpeech = sampleText,
                mode = prefs.voiceNaturalnessMode,
                geminiVoiceName = prefs.geminiVoiceName,
                awaitPlayback = false
            )
            if (!playedCloud) {
                container.universalVoiceEngine.auditionVoice(sampleText)
            }
        }
    }

    fun speakMessageTts(text: String) {
        viewModelScope.launch {
            _chatError.value = null
            val clean = UniversalVoiceEngine.sanitizeSpeechText(text).take(1500)
            if (clean.isBlank()) return@launch
            val prefs = container.preferencesStore.preferences.first()
            val playedCloud = speakCloudAudioIfSelected(
                cleanSpeech = clean,
                mode = prefs.voiceNaturalnessMode,
                geminiVoiceName = prefs.geminiVoiceName,
                awaitPlayback = false
            )
            if (!playedCloud) {
                speakViaDeviceNeural(clean)
            }
        }
    }

    private suspend fun speakCloudAudioIfSelected(
        cleanSpeech: String,
        mode: VoiceNaturalnessMode,
        geminiVoiceName: String = com.example.ai.GeminiFirebaseAdapter.DEFAULT_GEMINI_VOICE,
        awaitPlayback: Boolean
    ): Boolean {
        val effectiveMode = if (!currentDeveloperMode && mode == VoiceNaturalnessMode.OPENAI_TTS) {
            VoiceNaturalnessMode.GEMINI_NATURAL
        } else mode
        val result: Result<ByteArray>? = when (effectiveMode) {
            VoiceNaturalnessMode.AUTO_NEURAL_DEVICE -> null
            VoiceNaturalnessMode.GEMINI_NATURAL -> {
                if (isWebSessionWithoutApiKey()) null
                else container.geminiAdapter.synthesizeSpeech(cleanSpeech, geminiVoiceName)
            }
            VoiceNaturalnessMode.OPENAI_TTS ->
                container.openAiAdapter.synthesizeSpeechWithOpenAi(cleanSpeech)
        }
        if (result == null) {
            container.voiceSessionCoordinator.updateState {
                it.copy(isUsingGeminiNaturalVoice = false, lastTtsNotice = null)
            }
            return false
        }
        val audioBytes = result.getOrNull()
        if (audioBytes == null || audioBytes.isEmpty()) {
            val reason = result.exceptionOrNull()?.localizedMessage?.take(90)
                ?: "Cloud voice unavailable"
            container.voiceSessionCoordinator.updateState {
                it.copy(
                    isUsingGeminiNaturalVoice = false,
                    lastTtsNotice = "Using phone voice ($reason)"
                )
            }
            return false
        }
        val playResult = if (awaitPlayback) {
            container.audioMediaHelper.playAudioBytesAndAwait(audioBytes)
        } else {
            container.audioMediaHelper.playAudioBytes(audioBytes)
        }
        if (playResult.isSuccess) {
            container.voiceSessionCoordinator.updateState {
                it.copy(
                    isUsingGeminiNaturalVoice = mode == VoiceNaturalnessMode.GEMINI_NATURAL,
                    lastTtsNotice = null
                )
            }
            return true
        }
        container.voiceSessionCoordinator.updateState {
            it.copy(
                isUsingGeminiNaturalVoice = false,
                lastTtsNotice = "Audio playback fell back to phone voice"
            )
        }
        return false
    }

    private suspend fun speakViaDeviceNeural(cleanText: String) {
        val ok = container.universalVoiceEngine.ensureTtsReady()
        if (ok) {
            container.universalVoiceEngine.speakSentenceAndAwait(cleanText)
        } else if (!isWebSessionWithoutApiKey()) {
            val res = container.geminiAdapter.synthesizeSpeech(cleanText)
            res.fold(
                onSuccess = { audio -> container.audioMediaHelper.playAudioBytes(audio) },
                onFailure = { _chatError.value = "Speech playback unavailable on this device." }
            )
        } else {
            _chatError.value = "On-device speech engine unavailable."
        }
    }

    private suspend fun transcribeAudioWithFallbacks(wavBytes: ByteArray): Result<String> {
        val openAiKey = container.keyVault.getKey(com.example.core.security.SecretProviderKey.OPENAI)
        if (isWebSessionWithoutApiKey()) {
            return if (openAiKey.isNotBlank()) {
                container.openAiAdapter.transcribeAudioWithOpenAi(wavBytes)
            } else {
                Result.failure(IllegalStateException("Voice transcription requires device speech input or an API key in Web Session mode."))
            }
        }
        val geminiRes = container.geminiAdapter.transcribeAudio(wavBytes)
        if (geminiRes.isSuccess) return geminiRes

        if (openAiKey.isNotBlank()) {
            val whisperRes = container.openAiAdapter.transcribeAudioWithOpenAi(wavBytes)
            if (whisperRes.isSuccess) return whisperRes
        }

        return geminiRes
    }

    fun startMicRecording() {
        try {
            container.audioMediaHelper.startMicCapture()
            _isRecordingAudio.value = true
            _chatError.value = null
        } catch (e: Exception) {
            _chatError.value = "Microphone capture failed: ${e.localizedMessage}"
        }
    }

    fun stopMicAndTranscribe() {
        _isRecordingAudio.value = false
        val wavBytes = container.audioMediaHelper.stopMicCaptureAsWav()
        if (wavBytes.size <= 44) return
        viewModelScope.launch {
            _isGenerating.value = true
            val res = transcribeAudioWithFallbacks(wavBytes)
            _isGenerating.value = false
            res.fold(
                onSuccess = { text -> _transcribedDraft.value = text },
                onFailure = { err -> _chatError.value = "Transcription failed: ${err.localizedMessage}" }
            )
        }
    }

    fun setVoiceCallMinimized(minimized: Boolean) {
        container.voiceSessionCoordinator.updateState {
            if (!it.isOpen) it else it.copy(isMinimized = minimized)
        }
        viewModelScope.launch {
            val prefs = container.preferencesStore.preferences.first()
            container.voiceSessionCoordinator.syncOverlayService(prefs.systemOverlayEnabled)
        }
    }

    fun toggleMuteVoice() {
        val current = voiceCallState.value
        if (!current.isOpen) return
        val nextMuted = !current.isMuted
        container.universalVoiceEngine.setContinuousMicMuted(nextMuted)
        container.voiceSessionCoordinator.updateState {
            it.copy(
                isMuted = nextMuted,
                amplitude = if (nextMuted) 0f else it.amplitude,
                liveUserPartial = if (nextMuted) "Microphone muted" else ""
            )
        }
        viewModelScope.launch {
            val prefs = container.preferencesStore.preferences.first()
            container.voiceSessionCoordinator.syncOverlayService(prefs.systemOverlayEnabled)
        }
    }

    fun selectVoicePipeline(pipeline: VoicePipelineMode) {
        container.voiceSessionCoordinator.updateState {
            it.copy(pipelineMode = pipeline, errorMessage = null)
        }
        if (voiceCallState.value.isOpen) {
            startVoiceCall(
                workspaceId = lastVoiceWorkspaceId,
                workspaceSystemPrompt = lastVoiceSystemPrompt,
                knowledgeContextSummary = lastVoiceKnowledgeSummary,
                catalog = lastVoiceCatalog,
                forceUniversalMode = pipeline == VoicePipelineMode.CONTINUOUS_VAD || pipeline == VoicePipelineMode.MANUAL_HOLD
            )
        }
    }

    fun startVoiceCall(
        workspaceId: String,
        workspaceSystemPrompt: String,
        knowledgeContextSummary: String,
        catalog: List<CatalogModel>,
        forceUniversalMode: Boolean = false
    ) {
        lastVoiceWorkspaceId = workspaceId
        lastVoiceSystemPrompt = workspaceSystemPrompt
        lastVoiceKnowledgeSummary = knowledgeContextSummary
        lastVoiceCatalog = catalog

        val baseSelected = resolveEffectiveModel(catalog, emptyList())
        val requestedPipeline = when {
            forceUniversalMode -> VoicePipelineMode.CONTINUOUS_VAD
            baseSelected.id == "gemini-3.8-live" -> VoicePipelineMode.GEMINI_LIVE_VERIFIED
            baseSelected.id == "gemini-live-2.5-flash-preview" -> VoicePipelineMode.GEMINI_LIVE_EXPERIMENTAL
            else -> voiceCallState.value.pipelineMode.let {
                if (it == VoicePipelineMode.MANUAL_HOLD) VoicePipelineMode.MANUAL_HOLD else VoicePipelineMode.CONTINUOUS_VAD
            }
        }
        val selected = if (requestedPipeline == VoicePipelineMode.GEMINI_LIVE_VERIFIED ||
            requestedPipeline == VoicePipelineMode.GEMINI_LIVE_EXPERIMENTAL
        ) {
            baseSelected
        } else if (isWebSessionWithoutApiKey() && baseSelected.providerId == ProviderId.GEMINI) {
            // Keep healthy Web Session Gemini model instead of routing to an unconfigured API provider
            val webCandidates = (catalog.ifEmpty { latestCatalogSnapshot }).filter {
                it.providerId == ProviderId.GEMINI && it.isAvailable
            }
            webCandidates.firstOrNull { it.id.contains("flash", ignoreCase = true) }
                ?: webCandidates.firstOrNull { it.id == "gemini-4-hydrogen" }
                ?: baseSelected
        } else if (!currentDeveloperMode ||
            !baseSelected.isFree ||
            baseSelected.providerId == ProviderId.OPENAI ||
            baseSelected.id.contains("hydrogen", ignoreCase = true) ||
            baseSelected.id.contains("argon", ignoreCase = true) ||
            baseSelected.id.contains("r1", ignoreCase = true) ||
            baseSelected.id.contains("reason", ignoreCase = true)
        ) {
            AioModelCapabilityRouter.selectFastVoiceModel(
                catalog = catalog.ifEmpty { latestCatalogSnapshot },
                connectedProviderIds = latestConnectedProviders,
                fallbackModel = baseSelected,
                isCooldownActive = ::isModelInCooldown
            )
        } else {
            baseSelected
        }
        val useGeminiLive = !isWebSessionWithoutApiKey() && (
            requestedPipeline == VoicePipelineMode.GEMINI_LIVE_VERIFIED ||
                requestedPipeline == VoicePipelineMode.GEMINI_LIVE_EXPERIMENTAL
            )

        activeVoiceTurnJob?.cancel()
        activeVoiceCallJob?.cancel()
        val previousSession = activeLiveSession
        activeLiveSession = null
        if (previousSession != null) {
            viewModelScope.launch { runCatching { previousSession.close() } }
        }
        container.universalVoiceEngine.stopListening()
        container.universalVoiceEngine.stopSpeaking()
        container.universalVoiceEngine.setContinuousMicMuted(false)
        container.universalVoiceEngine.setContinuousBotSpeaking(false)
        container.audioMediaHelper.stopPlayback()

        container.voiceSessionCoordinator.updateState { prev ->
            prev.copy(
                isOpen = true,
                isMinimized = false,
                mode = if (useGeminiLive) VoiceCallMode.GEMINI_LIVE else VoiceCallMode.UNIVERSAL,
                pipelineMode = requestedPipeline,
                phase = VoiceCallPhase.CONNECTING,
                modelName = if (!currentDeveloperMode) {
                    "AIO Voice"
                } else {
                    when (requestedPipeline) {
                        VoicePipelineMode.GEMINI_LIVE_VERIFIED -> "Gemini 3.8 Live"
                        VoicePipelineMode.GEMINI_LIVE_EXPERIMENTAL -> "Gemini Live 2.5 Preview"
                        else -> selected.displayName
                    }
                },
                isMuted = false,
                liveUserPartial = "",
                currentReplyPartial = "",
                errorMessage = null,
                isFallbackCaptureActive = false
            )
        }

        container.universalVoiceEngine.applyVoiceAudioRoute(voiceCallState.value.audioRoute)

        viewModelScope.launch {
            val prefs = container.preferencesStore.preferences.first()
            container.voiceSessionCoordinator.syncOverlayService(prefs.systemOverlayEnabled)
        }

        if (useGeminiLive) {
            val liveModelId = if (requestedPipeline == VoicePipelineMode.GEMINI_LIVE_EXPERIMENTAL) {
                "gemini-live-2.5-flash-preview"
            } else {
                "gemini-3.8-live"
            }
            activeVoiceCallJob = viewModelScope.launch {
                val voiceName = container.preferencesStore.preferences.first().geminiVoiceName
                val sessionRes = container.geminiAdapter.startLiveVoiceSession(liveModelId, voiceName)
                sessionRes.fold(
                    onSuccess = { session ->
                        activeLiveSession = session
                        container.voiceSessionCoordinator.updateState {
                            it.copy(phase = VoiceCallPhase.LISTENING, amplitude = 0.25f)
                        }
                        try {
                            session.startAudioConversation()
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            // Auto-fallback to zero-chime continuous VAD if Live audio drops
                            container.voiceSessionCoordinator.updateState {
                                it.copy(
                                    mode = VoiceCallMode.UNIVERSAL,
                                    pipelineMode = VoicePipelineMode.CONTINUOUS_VAD,
                                    modelName = if (currentDeveloperMode) selected.displayName else "AIO Voice",
                                    errorMessage = null
                                )
                            }
                            runUniversalVoiceSession(
                                model = selected,
                                workspaceId = workspaceId,
                                workspaceSystemPrompt = workspaceSystemPrompt,
                                knowledgeContextSummary = knowledgeContextSummary,
                                pipeline = VoicePipelineMode.CONTINUOUS_VAD
                            )
                        }
                    },
                    onFailure = {
                        // Seamless fallback to zero-chime continuous VAD so user is never blocked
                        container.voiceSessionCoordinator.updateState {
                            it.copy(
                                mode = VoiceCallMode.UNIVERSAL,
                                pipelineMode = VoicePipelineMode.CONTINUOUS_VAD,
                                modelName = if (currentDeveloperMode) selected.displayName else "AIO Voice",
                                errorMessage = null
                            )
                        }
                        runUniversalVoiceSession(
                            model = selected,
                            workspaceId = workspaceId,
                            workspaceSystemPrompt = workspaceSystemPrompt,
                            knowledgeContextSummary = knowledgeContextSummary,
                            pipeline = VoicePipelineMode.CONTINUOUS_VAD
                        )
                    }
                )
            }
        } else {
            activeVoiceCallJob = viewModelScope.launch {
                runUniversalVoiceSession(
                    model = selected,
                    workspaceId = workspaceId,
                    workspaceSystemPrompt = workspaceSystemPrompt,
                    knowledgeContextSummary = knowledgeContextSummary,
                    pipeline = requestedPipeline
                )
            }
        }
    }

    fun interruptVoiceAndListen() {
        val state = voiceCallState.value
        if (!state.isOpen) return
        if (state.mode == VoiceCallMode.GEMINI_LIVE) {
            startVoiceCall(
                workspaceId = lastVoiceWorkspaceId,
                workspaceSystemPrompt = lastVoiceSystemPrompt,
                knowledgeContextSummary = lastVoiceKnowledgeSummary,
                catalog = lastVoiceCatalog,
                forceUniversalMode = false
            )
            return
        }

        activeVoiceTurnJob?.cancel()
        activeVoiceTurnJob = null
        container.universalVoiceEngine.stopSpeaking()
        container.universalVoiceEngine.setContinuousBotSpeaking(false)
        container.audioMediaHelper.stopPlayback()

        if (state.pipelineMode == VoicePipelineMode.CONTINUOUS_VAD) {
            container.voiceSessionCoordinator.updateState {
                it.copy(
                    phase = VoiceCallPhase.LISTENING,
                    currentReplyPartial = "",
                    liveUserPartial = if (it.isMuted) "Microphone muted" else "",
                    errorMessage = null
                )
            }
            return
        }

        container.universalVoiceEngine.stopListening()
        if (state.phase == VoiceCallPhase.SPEAKING ||
            state.phase == VoiceCallPhase.THINKING ||
            state.phase == VoiceCallPhase.ERROR
        ) {
            val selected = resolveEffectiveModel(lastVoiceCatalog, emptyList())
            activeVoiceCallJob?.cancel()
            activeVoiceCallJob = viewModelScope.launch {
                runUniversalVoiceSession(
                    model = selected,
                    workspaceId = lastVoiceWorkspaceId,
                    workspaceSystemPrompt = lastVoiceSystemPrompt,
                    knowledgeContextSummary = lastVoiceKnowledgeSummary,
                    pipeline = state.pipelineMode
                )
            }
        }
    }

    /** Routes a typed message from the FloatingCallTray Peek panel into the active voice call turn (Spec §10.8). */
    fun sendTypedMessageInActiveVoiceCall(text: String) {
        val cleaned = text.trim()
        if (cleaned.isEmpty()) return
        val state = voiceCallState.value
        if (!state.isOpen) return
        activeVoiceTurnJob?.cancel()
        container.universalVoiceEngine.stopSpeaking()
        container.audioMediaHelper.stopPlayback()
        val selected = resolveEffectiveModel(lastVoiceCatalog, emptyList())
        activeVoiceTurnJob = viewModelScope.launch {
            executeSingleVoiceTurn(
                userSpokenText = cleaned,
                model = selected,
                workspaceId = lastVoiceWorkspaceId,
                workspaceSystemPrompt = lastVoiceSystemPrompt,
                knowledgeContextSummary = lastVoiceKnowledgeSummary
            )
        }
    }

    fun triggerFallbackVoiceRecording(finishAndSend: Boolean) {
        if (!finishAndSend) {
            try {
                container.audioMediaHelper.startMicCapture()
                container.voiceSessionCoordinator.updateState {
                    it.copy(
                        isFallbackCaptureActive = true,
                        phase = VoiceCallPhase.LISTENING,
                        liveUserPartial = "Recording audio turn... tap Send when done."
                    )
                }
            } catch (e: Exception) {
                container.voiceSessionCoordinator.updateState {
                    it.copy(phase = VoiceCallPhase.ERROR, errorMessage = e.localizedMessage)
                }
            }
        } else {
            val wav = container.audioMediaHelper.stopMicCaptureAsWav()
            container.voiceSessionCoordinator.updateState {
                it.copy(
                    isFallbackCaptureActive = false,
                    phase = VoiceCallPhase.THINKING,
                    liveUserPartial = "Transcribing audio..."
                )
            }
            if (wav.size <= 44) {
                container.voiceSessionCoordinator.updateState {
                    it.copy(phase = VoiceCallPhase.LISTENING, liveUserPartial = "")
                }
                return
            }
            viewModelScope.launch {
                val transcribed = transcribeAudioWithFallbacks(wav)
                transcribed.fold(
                    onSuccess = { text ->
                        val clean = text.trim()
                        if (clean.isNotBlank()) {
                            val selected = resolveEffectiveModel(lastVoiceCatalog, emptyList())
                            executeSingleVoiceTurn(
                                userSpokenText = clean,
                                model = selected,
                                workspaceId = lastVoiceWorkspaceId,
                                workspaceSystemPrompt = lastVoiceSystemPrompt,
                                knowledgeContextSummary = lastVoiceKnowledgeSummary
                            )
                        } else {
                            container.voiceSessionCoordinator.updateState {
                                it.copy(phase = VoiceCallPhase.LISTENING, liveUserPartial = "")
                            }
                        }
                    },
                    onFailure = { err ->
                        container.voiceSessionCoordinator.updateState {
                            it.copy(
                                phase = VoiceCallPhase.ERROR,
                                errorMessage = err.localizedMessage ?: "Audio transcription failed."
                            )
                        }
                    }
                )
            }
        }
    }

    fun cycleVoiceAudioRoute() {
        val current = voiceCallState.value.audioRoute
        val next = when (current) {
            com.example.voice.VoiceAudioRoute.SPEAKER -> com.example.voice.VoiceAudioRoute.EARPIECE
            com.example.voice.VoiceAudioRoute.EARPIECE -> com.example.voice.VoiceAudioRoute.BLUETOOTH
            com.example.voice.VoiceAudioRoute.BLUETOOTH -> com.example.voice.VoiceAudioRoute.SPEAKER
        }
        container.universalVoiceEngine.applyVoiceAudioRoute(next)
        container.voiceSessionCoordinator.updateState { it.copy(audioRoute = next) }
    }

    fun stopVoiceCall() {
        activeVoiceTurnJob?.cancel()
        activeVoiceTurnJob = null
        activeVoiceCallJob?.cancel()
        activeVoiceCallJob = null
        runCatching { container.audioMediaHelper.stopMicCaptureAsWav() }
        container.audioMediaHelper.stopPlayback()
        container.universalVoiceEngine.stopListening()
        container.universalVoiceEngine.stopSpeaking()
        container.universalVoiceEngine.resetAudioRouting()
        viewModelScope.launch {
            runCatching { activeLiveSession?.close() }
            activeLiveSession = null
        }
        container.voiceSessionCoordinator.setState(VoiceCallUiState())
        container.voiceSessionCoordinator.syncOverlayService(false)
    }

    private suspend fun runUniversalVoiceSession(
        model: CatalogModel,
        workspaceId: String,
        workspaceSystemPrompt: String,
        knowledgeContextSummary: String,
        pipeline: VoicePipelineMode = VoicePipelineMode.CONTINUOUS_VAD
    ) = coroutineScope {
        val voiceEngine = container.universalVoiceEngine
        // Warm up TTS asynchronously so live mic listening starts without blocking
        launch { voiceEngine.ensureTtsReady() }

        val partialObserver = launch {
            voiceEngine.partialText.collect { partial ->
                container.voiceSessionCoordinator.updateState { state ->
                    if (state.phase == VoiceCallPhase.LISTENING) state.copy(liveUserPartial = partial) else state
                }
            }
        }
        val rmsObserver = launch {
            voiceEngine.rmsLevel.collect { level ->
                container.voiceSessionCoordinator.updateState { state ->
                    if (state.phase == VoiceCallPhase.LISTENING && !state.isMuted) state.copy(amplitude = level) else state
                }
            }
        }
        val speakingObserver = launch {
            voiceEngine.isSpeaking.collect { speaking ->
                voiceEngine.setContinuousBotSpeaking(speaking)
                container.voiceSessionCoordinator.updateState { state ->
                    if (speaking && state.phase != VoiceCallPhase.IDLE) {
                        state.copy(phase = VoiceCallPhase.SPEAKING, amplitude = 0.65f)
                    } else state
                }
            }
        }

        try {
            val initialPrefs = container.preferencesStore.preferences.first()
            val inputEngine = initialPrefs.voiceInputEngine
            if (pipeline == VoicePipelineMode.MANUAL_HOLD || inputEngine == VoiceInputEngine.MANUAL_TAP) {
                container.voiceSessionCoordinator.updateState {
                    it.copy(
                        phase = VoiceCallPhase.LISTENING,
                        pipelineMode = VoicePipelineMode.MANUAL_HOLD,
                        isFallbackCaptureActive = false,
                        errorMessage = null,
                        liveUserPartial = "Tap the orb to speak"
                    )
                }
                return@coroutineScope
            }

            suspend fun runSpeechRecognizerLoop(allowFallbackToVad: Boolean): Boolean {
                if (!voiceEngine.isOnDeviceSpeechAvailable()) return allowFallbackToVad
                var silentTurns = 0
                var consecutiveErrors = 0
                while (isActive) {
                    if (voiceCallState.value.isMuted) {
                        delay(180L)
                        continue
                    }
                    // Wait for TTS playback & short speaker echo tail before reopening mic
                    while (isActive && voiceEngine.isSpeaking.value) {
                        delay(80L)
                    }
                    delay(180L)
                    if (!isActive) break
                    container.voiceSessionCoordinator.updateState {
                        it.copy(
                            phase = VoiceCallPhase.LISTENING,
                            liveUserPartial = "",
                            currentReplyPartial = "",
                            errorMessage = null
                        )
                    }
                    when (val speech = voiceEngine.listenSingleTurn()) {
                        is SpeechTurnResult.RecoverableSilence -> {
                            silentTurns++
                            consecutiveErrors = 0
                            delay(if (silentTurns > 3) 360L else 140L)
                        }
                        is SpeechTurnResult.Failure -> {
                            consecutiveErrors++
                            if (speech.code == android.speech.SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) {
                                container.voiceSessionCoordinator.updateState {
                                    it.copy(phase = VoiceCallPhase.ERROR, errorMessage = speech.message)
                                }
                                return false
                            }
                            if (consecutiveErrors < 4) {
                                delay(220L * consecutiveErrors)
                                continue
                            }
                            if (allowFallbackToVad) {
                                return true
                            }
                            container.voiceSessionCoordinator.updateState {
                                it.copy(
                                    phase = VoiceCallPhase.ERROR,
                                    errorMessage = if (currentDeveloperMode) speech.message
                                    else "Voice input was interrupted. Tap Retry or switch input mode."
                                )
                            }
                            return false
                        }
                        is SpeechTurnResult.FinalText -> {
                            silentTurns = 0
                            consecutiveErrors = 0
                            executeSingleVoiceTurn(
                                userSpokenText = speech.text,
                                model = model,
                                workspaceId = workspaceId,
                                workspaceSystemPrompt = workspaceSystemPrompt,
                                knowledgeContextSummary = knowledgeContextSummary
                            )
                        }
                    }
                }
                return false
            }

            suspend fun runCloudVadLoop(allowFallbackToSpeech: Boolean): Boolean {
                val vadChannel = voiceEngine.startContinuousVadSession() ?: return allowFallbackToSpeech
                container.voiceSessionCoordinator.updateState {
                    it.copy(
                        phase = VoiceCallPhase.LISTENING,
                        liveUserPartial = "",
                        currentReplyPartial = "",
                        errorMessage = null
                    )
                }
                var consecutiveSttFailures = 0
                var consecutiveEmptyTranscripts = 0
                for (wavBytes in vadChannel) {
                    if (!isActive) break
                    if (voiceCallState.value.isMuted) continue

                    container.voiceSessionCoordinator.updateState {
                        it.copy(
                            phase = VoiceCallPhase.THINKING,
                            liveUserPartial = "Listening processed…"
                        )
                    }
                    val transcribed = transcribeAudioWithFallbacks(wavBytes)
                    val clean = transcribed.getOrNull()?.trim().orEmpty()
                    if (clean.isNotBlank()) {
                        consecutiveSttFailures = 0
                        consecutiveEmptyTranscripts = 0
                        voiceEngine.setContinuousBotSpeaking(true)
                        try {
                            executeSingleVoiceTurn(
                                userSpokenText = clean,
                                model = model,
                                workspaceId = workspaceId,
                                workspaceSystemPrompt = workspaceSystemPrompt,
                                knowledgeContextSummary = knowledgeContextSummary
                            )
                        } finally {
                            delay(220L)
                            voiceEngine.setContinuousBotSpeaking(false)
                        }
                    } else if (transcribed.isFailure) {
                        consecutiveSttFailures++
                        if (allowFallbackToSpeech && consecutiveSttFailures >= 2 && voiceEngine.isOnDeviceSpeechAvailable()) {
                            voiceEngine.stopContinuousVadSession()
                            return true
                        }
                        if (consecutiveSttFailures >= 3) {
                            val errText = if (currentDeveloperMode) {
                                transcribed.exceptionOrNull()?.localizedMessage
                                    ?: "Cloud speech transcription unavailable. Switch to Auto Live Speech in Voice Settings."
                            } else {
                                "Voice recognition is busy right now. Tap Retry to continue."
                            }
                            voiceEngine.stopContinuousVadSession()
                            container.voiceSessionCoordinator.updateState { st ->
                                st.copy(phase = VoiceCallPhase.ERROR, errorMessage = errText)
                            }
                            return false
                        }
                    } else {
                        consecutiveEmptyTranscripts++
                        if (allowFallbackToSpeech && consecutiveEmptyTranscripts >= 2 && voiceEngine.isOnDeviceSpeechAvailable()) {
                            voiceEngine.stopContinuousVadSession()
                            return true
                        }
                    }
                    if (isActive) {
                        container.voiceSessionCoordinator.updateState { st ->
                            st.copy(
                                phase = VoiceCallPhase.LISTENING,
                                liveUserPartial = if (st.isMuted) "Muted" else "",
                                currentReplyPartial = ""
                            )
                        }
                    }
                }
                return false
            }

            if (inputEngine == VoiceInputEngine.AUTO_LIVE_SPEECH && voiceEngine.isOnDeviceSpeechAvailable()) {
                // Prefer Android live SpeechRecognizer first for instant captions & reliable turn commits on all phones
                val needsVadFallback = runSpeechRecognizerLoop(allowFallbackToVad = true)
                if (needsVadFallback && isActive) {
                    val stillUnavailable = runCloudVadLoop(allowFallbackToSpeech = false)
                    if (stillUnavailable && isActive) {
                        container.voiceSessionCoordinator.updateState {
                            it.copy(
                                phase = VoiceCallPhase.LISTENING,
                                pipelineMode = VoicePipelineMode.MANUAL_HOLD,
                                isFallbackCaptureActive = false,
                                liveUserPartial = "Tap the orb to speak"
                            )
                        }
                    }
                }
            } else {
                // Cloud VAD primary mode (with automatic handoff to SpeechRecognizer on empty/failed cloud STT)
                val needsSpeechFallback = runCloudVadLoop(allowFallbackToSpeech = true)
                if (needsSpeechFallback && isActive) {
                    val failed = runSpeechRecognizerLoop(allowFallbackToVad = false)
                    if (failed && isActive) {
                        container.voiceSessionCoordinator.updateState {
                            it.copy(
                                phase = VoiceCallPhase.LISTENING,
                                pipelineMode = VoicePipelineMode.MANUAL_HOLD,
                                isFallbackCaptureActive = false,
                                liveUserPartial = "Tap the orb to speak"
                            )
                        }
                    }
                }
            }
        } finally {
            partialObserver.cancel()
            rmsObserver.cancel()
            speakingObserver.cancel()
            voiceEngine.setContinuousBotSpeaking(false)
            voiceEngine.stopListening()
        }
    }

    private suspend fun executeSingleVoiceTurn(
        userSpokenText: String,
        model: CatalogModel,
        workspaceId: String,
        workspaceSystemPrompt: String,
        knowledgeContextSummary: String
    ) = coroutineScope {
        val now = System.currentTimeMillis()
        val convId = ensureActiveConversationId(
            workspaceId = workspaceId,
            model = model,
            titleHint = "Voice: ${userSpokenText.take(40)}",
            nowMillis = now
        )

        val userTurn = VoiceTranscriptTurn(isUser = true, text = userSpokenText, timestampMillis = now)
        container.voiceSessionCoordinator.updateState {
            it.copy(
                phase = VoiceCallPhase.THINKING,
                liveUserPartial = "",
                currentReplyPartial = "",
                transcriptTurns = (it.transcriptTurns + userTurn).takeLast(40)
            )
        }

        container.database.messageDao().upsert(
            MessageEntity(
                id = "msg_${UUID.randomUUID().toString().take(10)}",
                conversationId = convId,
                role = "user",
                content = userSpokenText,
                providerId = model.providerId.id,
                modelId = model.id,
                createdAtMillis = now
            )
        )

        val rawHistory = container.database.messageDao().listByConversation(convId)
            .map { ChatTurn(if (it.role == "assistant") "assistant" else "user", it.content) }

        val voiceDiagLine = if (DeviceActionHelper.needsDiagnosticsContext(userSpokenText)) {
            runCatching { DeviceActionHelper.collectDeviceDiagnostics(container.appContext).toCompactPromptLine() }.getOrNull()
        } else null

        val voiceToolCaps = toolExecutor.currentCapabilities()
        val voiceIdentityLabel = if (currentDeveloperMode) model.displayName else "AIO ${currentAioTier.shortLabel}"
        val voicePrompt = buildString {
            append("You are AIO, a warm, attentive, sharp personal AI assistant living right on the user's Android phone (running on $voiceIdentityLabel).")
            append("\nYou are in a live spoken voice call. Sound genuinely human, natural, direct, and present — like a capable friend sitting beside them. Never sound robotic or say boilerplate disclaimers.")
            append("\nKeep spoken answers crisp (1–3 short sentences) unless the user asks for depth. Never read raw JSON, markdown symbols, or code fences aloud.")
            append("\nWhen the user asks you to play music, control media, open an app, troubleshoot a crashing app, toggle flashlight, adjust volume, set timers/alarms, check device health, or search/navigate, ALWAYS emit the matching ```aio-action {...}``` block so AIO performs it automatically right now, and confirm briefly in natural speech.")
            if (!voiceDiagLine.isNullOrBlank()) {
                append("\n\nLive Phone Telemetry:\n$voiceDiagLine")
            }
            append(com.example.engine.AioToolRegistry.buildUnifiedToolManifest(voiceToolCaps, compactForVoice = true, includeDeviceActions = true))
            if (workspaceSystemPrompt.isNotBlank()) append("\n\nWorkspace Context:\n$workspaceSystemPrompt")
            if (_customInstructions.value.isNotBlank()) append("\n\nUser Instructions:\n${_customInstructions.value}")
            if (_includeWorkspaceKnowledge.value && knowledgeContextSummary.isNotBlank()) {
                append("\n\nPinned Workspace Knowledge:\n$knowledgeContextSummary")
            }
        }

        val initialAdapter = container.providerRegistry.get(model.providerId)
        if (initialAdapter == null) {
            container.voiceSessionCoordinator.updateState {
                it.copy(
                    phase = VoiceCallPhase.ERROR,
                    errorMessage = if (currentDeveloperMode) "Provider unavailable for ${model.displayName}"
                    else "AIO Voice is temporarily unavailable."
                )
            }
            return@coroutineScope
        }

        val prefs = container.preferencesStore.preferences.first()
        val rawVoiceMode = prefs.voiceNaturalnessMode
        // Live Voice Calls stay ultra-responsive and free: avoid paid OpenAI TTS unless explicitly selected by paid Dev user
        val voiceMode = if (rawVoiceMode == VoiceNaturalnessMode.OPENAI_TTS && !currentDeveloperMode) {
            VoiceNaturalnessMode.AUTO_NEURAL_DEVICE
        } else {
            rawVoiceMode
        }
        val geminiVoiceName = prefs.geminiVoiceName

        // Zero-button offline-capable 4-tier DeviceIntentRouter fast-path for live voice turns
        val directVoiceResolution = withContext(Dispatchers.Main) {
            com.example.voice.DeviceIntentRouter.handleVoiceUtterance(
                context = container.appContext,
                dao = container.database.pendingVoiceActionDao(),
                transcript = userSpokenText,
                confidence = 0.92f
            )
        }
        if (directVoiceResolution != null) {
            val spokenConfirm = when (directVoiceResolution) {
                is com.example.voice.VoiceIntentResolution.ExecutedImmediate -> directVoiceResolution.spokenReply
                is com.example.voice.VoiceIntentResolution.AwaitingSpokenConfirmation -> directVoiceResolution.spokenQuestion
                is com.example.voice.VoiceIntentResolution.ConfirmationResolved -> directVoiceResolution.spokenReply
                is com.example.voice.VoiceIntentResolution.Blocked -> directVoiceResolution.spokenReply
            }
            val actionReceipt = when (directVoiceResolution) {
                is com.example.voice.VoiceIntentResolution.ExecutedImmediate -> directVoiceResolution.outcome.summary
                is com.example.voice.VoiceIntentResolution.ConfirmationResolved ->
                    directVoiceResolution.outcome?.summary ?: directVoiceResolution.spokenReply
                else -> spokenConfirm
            }
            container.database.messageDao().upsert(
                MessageEntity(
                    id = "msg_${UUID.randomUUID().toString().take(10)}",
                    conversationId = convId,
                    role = "assistant",
                    content = spokenConfirm,
                    providerId = model.providerId.id,
                    modelId = model.id,
                    createdAtMillis = System.currentTimeMillis()
                )
            )
            container.voiceSessionCoordinator.updateState {
                it.copy(
                    phase = VoiceCallPhase.SPEAKING,
                    amplitude = 0.70f,
                    currentReplyPartial = spokenConfirm,
                    activeActionReceipt = actionReceipt,
                    transcriptTurns = (it.transcriptTurns + VoiceTranscriptTurn(isUser = false, text = spokenConfirm)).takeLast(40)
                )
            }
            val playedCloud = if (voiceMode != VoiceNaturalnessMode.AUTO_NEURAL_DEVICE) {
                kotlinx.coroutines.withTimeoutOrNull(3_200L) {
                    speakCloudAudioIfSelected(
                        cleanSpeech = spokenConfirm,
                        mode = voiceMode,
                        geminiVoiceName = geminiVoiceName,
                        awaitPlayback = true
                    )
                } == true
            } else false
            if (!playedCloud) {
                container.universalVoiceEngine.speakSentenceAndAwait(spokenConfirm)
            }
            container.voiceSessionCoordinator.updateState { it.copy(currentReplyPartial = "") }
            return@coroutineScope
        }

        // Zero-delay streaming sentence TTS: neural phone voice speaks every clause immediately as Groq/Gemini streams,
        // with tight 1.6s timeout only if user explicitly selects Gemini Natural or OpenAI Cloud TTS in Voice Settings.
        val cloudVoiceEnabled = voiceMode != VoiceNaturalnessMode.AUTO_NEURAL_DEVICE
        val audioQueue = Channel<Pair<String, kotlinx.coroutines.Deferred<ByteArray?>?>>(Channel.UNLIMITED)
        val enqueueSpeechChunk: (String) -> Unit = { sentence ->
            val clean = com.example.engine.UniversalVoiceEngine.sanitizeSpeechText(sentence)
            if (clean.isNotBlank()) {
                val prefetch = if (cloudVoiceEnabled) {
                    async(Dispatchers.IO) {
                        kotlinx.coroutines.withTimeoutOrNull(1_600L) {
                            when (voiceMode) {
                                VoiceNaturalnessMode.GEMINI_NATURAL -> {
                                    if (isWebSessionWithoutApiKey()) null
                                    else container.geminiAdapter.synthesizeSpeech(clean, geminiVoiceName).getOrNull()
                                }
                                VoiceNaturalnessMode.OPENAI_TTS ->
                                    container.openAiAdapter.synthesizeSpeechWithOpenAi(clean).getOrNull()
                                VoiceNaturalnessMode.AUTO_NEURAL_DEVICE -> null
                            }
                        }
                    }
                } else null
                audioQueue.trySend(clean to prefetch)
            }
        }

        val ttsSpeakerJob = launch {
            for ((sentence, prefetchedAudio) in audioQueue) {
                if (!isActive) break
                val audioBytes = if (prefetchedAudio != null) runCatching { prefetchedAudio.await() }.getOrNull() else null
                container.voiceSessionCoordinator.updateState {
                    it.copy(phase = VoiceCallPhase.SPEAKING, amplitude = 0.72f)
                }
                if (audioBytes != null && audioBytes.isNotEmpty()) {
                    val played = container.audioMediaHelper.playAudioBytesAndAwait(audioBytes).isSuccess
                    if (played) {
                        container.voiceSessionCoordinator.updateState {
                            it.copy(
                                isUsingGeminiNaturalVoice = voiceMode == VoiceNaturalnessMode.GEMINI_NATURAL,
                                lastTtsNotice = null
                            )
                        }
                        continue
                    }
                }
                container.universalVoiceEngine.speakSentenceAndAwait(sentence)
            }
        }

        val fullBuffer = StringBuilder()
        val speechChunker = com.example.engine.VoiceSpeechChunker()
        var streamError: String? = null
        var lastIsRateLimit = false
        var lastRetryAfterMs: Long? = null
        var lastStatusCode: Int? = null
        var lastSourceHeader = ""

        var voiceModel = model
        var voiceAdapter: com.example.ai.ProviderAdapter = initialAdapter
        val triedVoiceKeys = mutableSetOf("${voiceModel.providerId.id}:${voiceModel.id}")
        val allowVoiceFallback = !currentDeveloperMode ||
            (conversations.value.firstOrNull { it.id == convId }?.autoFallbackEnabled == true)
        val voiceTierPool = if (!currentDeveloperMode && allowVoiceFallback) {
            com.example.ai.ModelRouter().candidatesForTier(
                tier = currentAioTier,
                catalog = lastVoiceCatalog.ifEmpty { latestCatalogSnapshot },
                connectedProviderIds = latestConnectedProviders,
                needsVision = false,
                needsVideo = false,
                isCooldownActive = ::isModelInCooldown
            )
        } else {
            emptyList()
        }

        activeVoiceTurnJob = coroutineContext[Job]
        try {
            var hop = 0
            while (hop < 3) {
                fullBuffer.clear()
                streamError = null
                lastIsRateLimit = false
                lastRetryAfterMs = null
                lastStatusCode = null
                lastSourceHeader = ""
                val compactedHistory = ConversationContextCompactor.compactForRequest(
                    messages = rawHistory,
                    systemPrompt = voicePrompt,
                    model = voiceModel,
                    maxRecentTurns = 8
                ).turns

                com.example.ai.ProviderRequestQueue.withProviderLock(voiceModel.providerId) {
                    voiceAdapter.streamChat(
                        NormalizedChatRequest(
                            model = voiceModel,
                            messages = compactedHistory,
                            systemPrompt = voicePrompt,
                            enableSearchGrounding = _searchGroundingEnabled.value,
                            enableHighThinking = false,
                            allowPaidFallback = false,
                            allowAutoFallback = allowVoiceFallback,
                            taskIntent = "voice",
                            conversationId = convId
                        )
                    ).collect { ev ->
                        when (ev) {
                            is NormalizedStreamEvent.Status -> Unit
                            is NormalizedStreamEvent.Delta -> {
                                if (ev.textDelta.isNotEmpty()) {
                                    fullBuffer.append(ev.textDelta)
                                    val liveClean = com.example.engine.UniversalVoiceEngine.sanitizeLiveCaption(fullBuffer.toString())
                                    container.voiceSessionCoordinator.updateState {
                                        it.copy(currentReplyPartial = liveClean)
                                    }
                                    speechChunker.append(ev.textDelta).forEach(enqueueSpeechChunk)
                                }
                            }
                            is NormalizedStreamEvent.Completed -> {
                                if (fullBuffer.isEmpty() && ev.fullText.isNotBlank()) {
                                    fullBuffer.append(ev.fullText)
                                    speechChunker.append(ev.fullText).forEach(enqueueSpeechChunk)
                                }
                            }
                            is NormalizedStreamEvent.Error -> {
                                streamError = ev.message
                                lastIsRateLimit = ev.errorKind == com.example.ai.ProviderErrorKind.RATE_LIMIT ||
                                    ev.isRateLimit || ev.statusCode == 429
                                lastRetryAfterMs = ev.retryAfterMs
                                lastStatusCode = ev.statusCode
                                lastSourceHeader = ev.sourceHeader
                            }
                        }
                    }
                }

                if (lastIsRateLimit) {
                    markModelRateLimited(
                        model = voiceModel,
                        errorMessage = streamError,
                        cooldownMs = lastRetryAfterMs,
                        statusCode = lastStatusCode,
                        sourceHeader = lastSourceHeader
                    )
                }

                if (fullBuffer.isNotBlank() || !allowVoiceFallback || hop >= 2) break

                val nextVoiceModel = (if (!currentDeveloperMode) {
                    voiceTierPool.firstOrNull { "${it.providerId.id}:${it.id}" !in triedVoiceKeys }
                } else null) ?: AioModelCapabilityRouter.selectFailoverCandidates(
                    failedModel = voiceModel,
                    catalog = lastVoiceCatalog.ifEmpty { latestCatalogSnapshot },
                    connectedProviderIds = latestConnectedProviders,
                    needsVision = false,
                    needsVideo = false,
                    allowPaidFallback = false,
                    excludeModelKeys = triedVoiceKeys,
                    isCooldownActive = ::isModelInCooldown,
                    limit = 1
                ).firstOrNull() ?: break
                val nextVoiceAdapter = container.providerRegistry.get(nextVoiceModel.providerId) ?: break
                triedVoiceKeys.add("${nextVoiceModel.providerId.id}:${nextVoiceModel.id}")
                voiceModel = nextVoiceModel
                voiceAdapter = nextVoiceAdapter
                hop++
            }

            speechChunker.flush().forEach(enqueueSpeechChunk)
            audioQueue.close()

            val replyText = fullBuffer.toString().trim()
            if (replyText.isNotBlank()) {
                container.database.messageDao().upsert(
                    MessageEntity(
                        id = "msg_${UUID.randomUUID().toString().take(10)}",
                        conversationId = convId,
                        role = "assistant",
                        content = replyText,
                        providerId = voiceModel.providerId.id,
                        modelId = voiceModel.id,
                        createdAtMillis = System.currentTimeMillis()
                    )
                )
                // Auto-execute safe aio-action blocks directly during voice call so AIO genuinely acts for the user
                val actionBlocks = DeviceActionHelper.extractActionBlocks(replyText)
                var firstReceipt: String? = null
                for (rawJson in actionBlocks) {
                    val spec = DeviceActionHelper.parseActionSpec(rawJson) ?: continue
                    if (DeviceActionHelper.isSafeForVoiceAutoRun(spec.type)) {
                        val outcome = withContext(Dispatchers.Main) {
                            DeviceActionHelper.executeActionJson(container.appContext, rawJson)
                        }
                        val neededPerm = outcome.requiredPermission
                        if (!outcome.launched && neededPerm != null) {
                            com.example.engine.PendingDevicePermissionBus.request(
                                permission = neededPerm,
                                rawJson = rawJson,
                                rationale = outcome.summary
                            )
                        }
                        if (firstReceipt == null) firstReceipt = outcome.summary
                    }
                }
                val assistantTurn = VoiceTranscriptTurn(isUser = false, text = replyText)
                container.voiceSessionCoordinator.updateState {
                    it.copy(
                        currentReplyPartial = "",
                        activeActionReceipt = firstReceipt,
                        transcriptTurns = (it.transcriptTurns + assistantTurn).takeLast(40)
                    )
                }
            } else if (streamError != null) {
                container.voiceSessionCoordinator.updateState {
                    it.copy(
                        phase = VoiceCallPhase.ERROR,
                        errorMessage = if (currentDeveloperMode) streamError
                        else "The model powering AIO is under high demand right now — tap Retry."
                    )
                }
            }

            ttsSpeakerJob.join()
        } catch (e: CancellationException) {
            audioQueue.close()
            ttsSpeakerJob.cancel()
            throw e
        } finally {
            activeVoiceTurnJob = null
        }
    }

    fun exportConversationMarkdown(conv: ConversationEntity, messages: List<MessageEntity>): String =
        buildString {
            append("# ${conv.title}\n")
            append("- Provider: ${conv.providerId} | Model: ${conv.modelId}\n")
            append("- Workspace ID: ${conv.workspaceId}\n\n---\n\n")
            messages.forEach { msg ->
                append("### ${msg.role.uppercase()} (${msg.modelId})\n\n")
                if (msg.reasoningTrace.isNotBlank()) {
                    append("> Reasoning: ${msg.reasoningTrace}\n\n")
                }
                append("${msg.content}\n\n")
            }
        }

    private suspend fun ensureActiveConversationId(
        workspaceId: String,
        model: CatalogModel,
        titleHint: String,
        nowMillis: Long
    ): String {
        val existing = _activeConversationId.value
        if (existing != null) return existing
        val newId = "conv_${UUID.randomUUID().toString().take(10)}"
        val pendingFallback = _pendingNewConvAutoFallback.value
        val pendingProject = _pendingBoundProjectId.value.orEmpty()
        _pendingBoundProjectId.value = null
        _activeConversationId.value = newId
        container.database.conversationDao().upsert(
            ConversationEntity(
                id = newId,
                workspaceId = workspaceId,
                title = titleHint,
                pinned = false,
                providerId = model.providerId.id,
                modelId = model.id,
                boundProjectId = pendingProject,
                autoFallbackEnabled = pendingFallback,
                createdAtMillis = nowMillis,
                updatedAtMillis = nowMillis
            )
        )
        return newId
    }


    private fun resolveEffectiveModel(
        catalog: List<CatalogModel>,
        attachments: List<ChatAttachment>,
        isPlanningPass: Boolean = false
    ): CatalogModel = resolveEffectiveModelWithNote(catalog, attachments, isPlanningPass).first

    private fun resolveEffectiveModelWithNote(
        catalog: List<CatalogModel>,
        attachments: List<ChatAttachment>,
        isPlanningPass: Boolean = false
    ): Pair<CatalogModel, String?> {
        val needsVideo = attachments.any { it.bytes != null && it.mimeType.startsWith("video/") }
        val needsVision = !needsVideo && attachments.any { it.bitmap != null }
        val isWeb = currentGeminiConnectionMode == com.example.data.local.GeminiConnectionMode.WEB_SESSION
        val effectiveCatalog = catalog.ifEmpty { latestCatalogSnapshot }

        if (!currentDeveloperMode) {
            val effectiveTier = if (isPlanningPass) com.example.data.local.AioTier.HIGH else currentAioTier
            // If in Web Session mode with Gemini connected (or active account in vault), always map strictly to web models
            val hasWebSessionAccount = isWeb && (
                ProviderId.GEMINI in latestConnectedProviders ||
                    container.webSessionVault.findAccount(currentActiveWebAccountId)?.isHealthyForUse == true ||
                    container.webSessionVault.listAccounts().any { it.isHealthyForUse }
                )
            if (hasWebSessionAccount) {
                val preferredWebIds = when (effectiveTier) {
                    com.example.data.local.AioTier.HIGH -> listOf("gemini-4-helium", "gemini-3.0-pro", "gemini-2.5-pro", "gemini-4-hydrogen", "gemini-2.5-flash")
                    com.example.data.local.AioTier.MEDIUM -> listOf("gemini-4-helium", "gemini-4-hydrogen", "gemini-2.5-flash", "gemini-3.0-pro")
                    com.example.data.local.AioTier.LOW -> listOf("gemini-4-helium", "gemini-2.5-flash", "gemini-4-hydrogen")
                }
                for (webId in preferredWebIds) {
                    val candidate = effectiveCatalog.firstOrNull { it.id == webId && it.providerId == ProviderId.GEMINI && !isModelInCooldown(it) }
                    if (candidate != null) return candidate to null
                }
                val anyAvailableWeb = effectiveCatalog.firstOrNull { it.providerId == ProviderId.GEMINI && !isModelInCooldown(it) }
                    ?: effectiveCatalog.firstOrNull { it.providerId == ProviderId.GEMINI }
                if (anyAvailableWeb != null) return anyAvailableWeb to null
                // Even if catalog snapshot hasn't refreshed yet, never silently route Web Session Gemini to API-only models
                val fallbackWebId = preferredWebIds.first()
                return CatalogModel(
                    id = fallbackWebId,
                    providerId = ProviderId.GEMINI,
                    displayName = if (fallbackWebId == "gemini-4-helium") "Gemini 4 Helium" else fallbackWebId,
                    description = "Gemini Web session model",
                    contextLength = 1_048_576,
                    promptPricePerMillion = 0.0,
                    completionPricePerMillion = 0.0,
                    isFree = true,
                    capabilities = setOf(ModelCapability.TEXT, ModelCapability.STREAMING, ModelCapability.VISION, ModelCapability.CODING)
                ) to null
            }

            val tierModel = com.example.ai.ModelRouter().candidatesForTier(
                tier = effectiveTier,
                catalog = effectiveCatalog,
                connectedProviderIds = latestConnectedProviders,
                needsVision = needsVision,
                needsVideo = needsVideo,
                isCooldownActive = ::isModelInCooldown
            ).firstOrNull()
            if (tierModel != null) return tierModel to null

            return CatalogModel(
                id = _selectedModelId.value.ifBlank { "unconfigured" },
                providerId = _selectedProviderId.value.takeIf { it.supportsTextChat } ?: ProviderId.GEMINI,
                displayName = "No provider configured",
                description = "Connect a provider in Settings to discover live models.",
                contextLength = 0,
                promptPricePerMillion = 0.0,
                completionPricePerMillion = 0.0,
                isFree = true,
                isAvailable = false,
                capabilities = emptySet()
            ) to "No configured provider models discovered yet. Connect a provider in Settings."
        }

        val rawProvider = _selectedProviderId.value
        val normalizedId = if (rawProvider == ProviderId.GEMINI) {
            if (isWeb) {
                container.unifiedGeminiAdapter.normalizeWebModelId(_selectedModelId.value)
            } else {
                com.example.ai.GeminiFirebaseAdapter.normalizeLegacyModelId(_selectedModelId.value)
            }
        } else {
            _selectedModelId.value
        }
        val current = effectiveCatalog.firstOrNull {
            it.id == normalizedId && it.providerId == rawProvider
        } ?: if (normalizedId.isNotBlank()) {
            val lowerId = normalizedId.lowercase()
            val inferredCaps = buildSet {
                add(ModelCapability.TEXT)
                add(ModelCapability.STREAMING)
                add(ModelCapability.CODING)
                if (rawProvider == ProviderId.GEMINI ||
                    "vision" in lowerId || "vl" in lowerId || "pixtral" in lowerId ||
                    "gpt-4" in lowerId || "gpt-5" in lowerId || "claude-3" in lowerId ||
                    "claude-4" in lowerId || "gemini" in lowerId || "llama-4" in lowerId
                ) {
                    add(ModelCapability.VISION)
                }
                if (rawProvider == ProviderId.GEMINI && !lowerId.contains("nano")) {
                    add(ModelCapability.SEARCH_GROUNDING)
                    add(ModelCapability.REASONING)
                }
            }
            CatalogModel(
                id = normalizedId,
                providerId = rawProvider,
                displayName = normalizedId.substringAfterLast('/'),
                description = "Selected ${rawProvider.displayName} model",
                contextLength = if (rawProvider == ProviderId.GEMINI) 1_048_576 else 128_000,
                promptPricePerMillion = 0.0,
                completionPricePerMillion = 0.0,
                isFree = normalizedId.endsWith(":free"),
                capabilities = inferredCaps
            )
        } else {
            effectiveCatalog.firstOrNull {
                it.id == "gemini-4-hydrogen" || it.id == "gemini-2.5-flash" || (!isWeb && it.id == "gemini-3.8-flash")
            } ?: CatalogModel(
                id = "gemini-4-hydrogen",
                providerId = ProviderId.GEMINI,
                displayName = "Gemini 4",
                description = "Default fast Gemini 4 multimodal & coding model",
                contextLength = 1_048_576,
                promptPricePerMillion = 0.0,
                completionPricePerMillion = 0.0,
                isFree = true,
                capabilities = setOf(ModelCapability.TEXT, ModelCapability.STREAMING, ModelCapability.VISION, ModelCapability.CODING)
            )
        }

        if ((needsVision || needsVideo) &&
            !AioModelCapabilityRouter.supportsMedia(current, needsVision = needsVision, needsVideo = needsVideo)
        ) {
            return current to "${current.displayName} may have limited ${if (needsVideo) "video" else "image"} vision support — honoring your selected model."
        }
        return current to null
    }

    override fun onCleared() {
        activeVoiceTurnJob?.cancel()
        activeVoiceCallJob?.cancel()
        val live = activeLiveSession
        activeLiveSession = null
        if (live != null) {
            container.launchBackgroundCleanup { live.close() }
        }
        container.audioMediaHelper.stopPlayback()
        container.universalVoiceEngine.shutdown()
        super.onCleared()
    }

    private suspend fun publishPlanProposalIfNeeded(
        convId: String,
        projectId: String,
        finalContent: String,
        isPlanRun: Boolean
    ) {
        val existingDiskPlan = runCatching { container.planRoadmapManager.loadOrRehydrate(projectId) }.getOrNull()
        val extractedPlan = com.example.ai.PromptInjectionBuilder.extractAioPlanBlock(finalContent)
        val planTitle = extractedPlan?.first
            ?: existingDiskPlan?.planTitle?.takeIf { it.isNotBlank() && it != "Implementation Plan" }
            ?: "Implementation Plan"
        val rawPlanBody = extractedPlan?.second
            ?: com.example.ai.PromptInjectionBuilder.stripPlanBlocks(
                com.example.engine.AioToolRegistry.stripAllToolAndDraftMarkup(finalContent)
            ).takeIf { it.isNotBlank() }
            ?: existingDiskPlan?.planMarkdown.orEmpty()
        val planBody = com.example.gemini.protocol.GeminiTextSanitizer.sanitizeFinalText(
            com.example.ai.PromptInjectionBuilder.stripPlanBlocks(
                com.example.ai.PromptInjectionBuilder.stripRoadmapJsonBlocks(rawPlanBody)
            )
        ).trim()
        val rawParsedSteps = com.example.ai.PromptInjectionBuilder.extractRoadmapSteps(finalContent)
            .ifEmpty { com.example.ai.PromptInjectionBuilder.extractStructuredPlanSteps(planBody) }
        val parsedSteps = rawParsedSteps.toList()
        val effectivePlanMarkdown = planBody.ifBlank { "# $planTitle" }.let { md ->
            if (md.length < 80) {
                "$md\n\nModular execution blueprint with sequential milestones and verification checks."
            } else md
        }
        val shouldReplacePlan = existingDiskPlan == null ||
            existingDiskPlan.points.isEmpty() ||
            (isPlanRun && parsedSteps.size >= 2) ||
            (extractedPlan != null && parsedSteps.size >= 2)
        if (shouldReplacePlan && parsedSteps.isNotEmpty()) {
            val pts = parsedSteps.mapIndexed { idx, lbl ->
                com.example.engine.PlanPoint(id = "P${idx + 1}", title = lbl)
            }
            val createRes = runCatching {
                container.planRoadmapManager.createPlan(
                    projectId = projectId,
                    pointsInput = pts,
                    planTitle = planTitle,
                    planMarkdown = effectivePlanMarkdown,
                    isPlanMode = isPlanRun
                )
            }.getOrNull()
            if (createRes != null && !createRes.ok) {
                container.diagnosticsLogger.logEvent(
                    tag = "PlanRoadmap",
                    message = "Plan persistence warning: ${createRes.message}"
                )
            }
        }
        val latestPlan = runCatching { container.planRoadmapManager.loadOrRehydrate(projectId) }.getOrNull()
        val cleanMarkdown = com.example.ai.PromptInjectionBuilder.stripPlanBlocks(
            planBody.ifBlank { latestPlan?.planMarkdown.orEmpty() }
        ).trim()
        if (latestPlan != null && latestPlan.points.isNotEmpty()) {
            syncRoadmapUiFromPlanState(latestPlan)
            _pendingPlanProposal.value = PlanProposalUi(
                conversationId = convId,
                projectId = projectId,
                title = latestPlan.planTitle.ifBlank { planTitle },
                markdown = cleanMarkdown,
                milestones = planPointsToMilestones(latestPlan.points)
            )
        } else {
            val fallbackMilestones = parsedSteps.mapIndexed { idx, lbl ->
                com.example.ai.RoadmapMilestone("P${idx + 1}", lbl, com.example.ai.MilestoneStatus.PENDING)
            }
            _pendingPlanProposal.value = PlanProposalUi(
                conversationId = convId,
                projectId = projectId,
                title = planTitle,
                markdown = cleanMarkdown,
                milestones = fallbackMilestones
            )
        }
    }

    companion object {
        fun provideFactory(container: AioContainer): ViewModelProvider.Factory = viewModelFactory {
            initializer { ChatViewModel(container) }
        }
    }
}
