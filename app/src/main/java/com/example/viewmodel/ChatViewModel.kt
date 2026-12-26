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
        viewModelScope.launch(Dispatchers.IO) {
            _recoverableJournal.value = container.requestJournalStore.listRecoverableForConversation(convId).firstOrNull()
        }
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

    /** Refreshes session health, usage snapshot, and cross-checks active conversation on app resume (Spec §15). */
    fun onAppResumeSync() {
        viewModelScope.launch(Dispatchers.IO) {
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
                    refreshRecoverableJournal(convId)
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
        _activeConversationId.value = conversation.id
        _pendingBoundProjectId.value = null
        if (_pendingPlanProposal.value?.conversationId != conversation.id) {
            _pendingPlanProposal.value = null
        }
        _roadmapState.value = null
        _activeStepExecution.value = null
        toolExecutor.autoTodoTracker.clear()
        planApprovedForNextRun = false
        _chatError.value = null
        _compactionNotice.value = null
        refreshRecoverableJournal(conversation.id)
    }

    fun openConversationById(id: String) {
        if (id.isBlank()) return
        _activeConversationId.value = id
        _pendingBoundProjectId.value = null
        if (_pendingPlanProposal.value?.conversationId != id) {
            _pendingPlanProposal.value = null
        }
        _roadmapState.value = null
        _activeStepExecution.value = null
        toolExecutor.autoTodoTracker.clear()
        planApprovedForNextRun = false
        _chatError.value = null
        _compactionNotice.value = null
        refreshRecoverableJournal(id)
    }

    fun startNewConversation(workspaceId: String) {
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
                _isGenerating.value = false
                _streamingContent.value = ""
                _streamingReasoning.value = ""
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
                    _isGenerating.value = false
                    _streamingContent.value = ""
                    _streamingReasoning.value = ""
                    return@launch
                }
            }

            executeStreamingCompletion(
                convId = convId,
                model = model,
                attachments = effectiveAttachments,
                workspaceSystemPrompt = workspaceSystemPrompt,
                knowledgeContextSummary = knowledgeContextSummary,
                routingNote = routingNote,
                catalog = catalog.ifEmpty { latestCatalogSnapshot },
                pastedArtifacts = interceptedDescriptors
            )
        }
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
                executeStreamingCompletion(
                    convId = convId,
                    model = model,
                    attachments = emptyList(),
                    workspaceSystemPrompt = workspaceSystemPrompt,
                    knowledgeContextSummary = knowledgeContextSummary,
                    routingNote = routingNote,
                    catalog = effectiveCatalog,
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
                routingNote = routingNote,
                catalog = effectiveCatalog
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
        catalog: List<CatalogModel>
    ) {
        val totalSteps = allPoints.size.coerceAtLeast(queue.size)
        val combinedPatchedPaths = linkedSetOf<String>()
        val combinedDuskMarkers = linkedSetOf<String>()
        val combinedToolConfirmations = mutableListOf<com.example.engine.AioToolInvocation>()
        val aggregatedSummary = StringBuilder()
        val aggregatedReasoning = StringBuilder()
        val activeAdapter = container.providerRegistry.get(model.providerId)
            ?: throw IllegalStateException("Adapter not registered for ${model.providerId.displayName}")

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

                val stepOutcome = executeStreamingCompletion(
                    convId = convId,
                    model = model,
                    attachments = emptyList(),
                    workspaceSystemPrompt = workspaceSystemPrompt,
                    knowledgeContextSummary = knowledgeContextSummary,
                    routingNote = routingNote,
                    catalog = catalog,
                    isApprovedPlanOverride = true,
                    approvedStepOverridePrompt = stepPrompt,
                    deferMessageSaveForSequencer = true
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
                val preparedMsgId = "msg_${UUID.randomUUID().toString().take(10)}"
                val finalSummaryText = aggregatedSummary.toString().ifBlank {
                    if (haltedByFailure) "Plan execution paused at a blocked step." else "Completed all $totalSteps planned steps."
                }
                val finalPromptCtx = buildStreamSystemPromptForSummary(model)
                runPostStreamVerificationAndSave(
                    convId = convId,
                    projectId = projectId,
                    buildJobId = "job_${UUID.randomUUID().toString().take(10)}",
                    preparedAssistantMsgId = preparedMsgId,
                    initialFinalContent = finalSummaryText,
                    initialFinalReasoning = aggregatedReasoning.toString().trim(),
                    initialCitations = emptyList(),
                    activeModel = model,
                    activeAdapter = activeAdapter,
                    systemPrompt = finalPromptCtx,
                    effectiveHighThinking = _highThinkingEnabled.value,
                    toolsSchemaString = null,
                    isCreationRequest = combinedPatchedPaths.isNotEmpty() || combinedDuskMarkers.isNotEmpty(),
                    isPlanRun = false,
                    detectedCategory = null,
                    activeCreation = null,
                    latestUserMsg = "Approve & run plan ($planTitle)",
                    reasoningAcc = StringBuilder(aggregatedReasoning.toString()),
                    accumulatedToolConfirmations = combinedToolConfirmations,
                    patchedFilePaths = combinedPatchedPaths.toList(),
                    duskFileMarkers = combinedDuskMarkers.toList(),
                    actualModelUsed = model.id,
                    switchNotice = "",
                    allowAutoFallback = activeAutoFallbackEnabled.value,
                    invokedPlanCreateTool = false,
                    mediaItems = emptyList()
                )
            }
        } finally {
            _activeStepExecution.value = null
            _activeToolStatus.value = null
            _activeConfirmationMessageId.value = null
            _isGenerating.value = false
            _streamingContent.value = ""
            _streamingReasoning.value = ""
            planApprovedForNextRun = false
        }
    }

    private fun buildStreamSystemPromptForSummary(model: CatalogModel): String =
        com.example.ai.PromptInjectionBuilder.buildLightweightPrompt(
            identityName = if (currentDeveloperMode) model.displayName else "AIO ${currentAioTier.shortLabel}",
            intent = com.example.engine.TurnIntent.PROJECT_BUILD
        )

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
        val projId = _pendingPlanProposal.value?.projectId ?: _roadmapState.value?.projectId.orEmpty()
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

            executeStreamingCompletion(
                convId = convId,
                model = model,
                attachments = preservedAttachments,
                workspaceSystemPrompt = workspaceSystemPrompt,
                knowledgeContextSummary = knowledgeContextSummary,
                routingNote = routingNote,
                catalog = effectiveCatalog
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
            executeStreamingCompletion(
                convId = convId,
                model = model,
                attachments = preservedAttachments,
                workspaceSystemPrompt = workspaceSystemPrompt,
                knowledgeContextSummary = knowledgeContextSummary,
                routingNote = routingNote,
                catalog = effectiveCatalog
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
            executeStreamingCompletion(
                convId = convId,
                model = codingModel,
                attachments = preservedAttachments,
                workspaceSystemPrompt = workspaceSystemPrompt,
                knowledgeContextSummary = knowledgeContextSummary,
                routingNote = if (currentDeveloperMode) "One-shot retry using ${codingModel.displayName} (selector kept on ${currentModel.displayName})" else "Retrying with coding engine…",
                catalog = effectiveCatalog
            )
        }
    }

    fun stopGeneration() {
        val partialText = _streamingContent.value.trim()
        val partialReasoning = _streamingReasoning.value.trim()
        val convId = _activeConversationId.value
        val provId = _selectedProviderId.value.id
        val modId = _selectedModelId.value
        activeGenerationJob?.cancel()
        activeGenerationJob = null
        _isGenerating.value = false
        _streamingContent.value = ""
        _streamingReasoning.value = ""
        if (partialText.isNotBlank() && convId != null) {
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

    private suspend fun executeStreamingCompletion(
        convId: String,
        model: CatalogModel,
        attachments: List<ChatAttachment>,
        workspaceSystemPrompt: String,
        knowledgeContextSummary: String,
        routingNote: String? = null,
        catalog: List<CatalogModel> = latestCatalogSnapshot,
        pastedArtifacts: List<com.example.ai.PastedArtifactDescriptor> = emptyList(),
        isApprovedPlanOverride: Boolean = false,
        approvedStepOverridePrompt: String? = null,
        deferMessageSaveForSequencer: Boolean = false
    ): StepTurnOutcome {
        try {
            var activeModel = model
            val rawEntities = container.database.messageDao().listByConversation(convId)
            val baseHistory = rawEntities
                .map { ChatTurn(if (it.role == "assistant") "assistant" else "user", it.content) }
            val rawHistory = if (!approvedStepOverridePrompt.isNullOrBlank()) {
                baseHistory + ChatTurn("user", approvedStepOverridePrompt)
            } else {
                baseHistory
            }

            val resolvedPastedArtifacts = if (pastedArtifacts.isNotEmpty()) {
                pastedArtifacts
            } else {
                val lastUserEntity = rawEntities.lastOrNull { it.role == "user" }
                val artId = lastUserEntity?.pastedArtifactId.orEmpty()
                if (artId.isNotBlank()) {
                    val entity = runCatching { container.database.localSourceArtifactDao().getById(artId) }.getOrNull()
                    if (entity != null) {
                        listOf(
                            com.example.ai.PastedArtifactDescriptor(
                                artifactId = entity.id,
                                label = entity.label,
                                language = entity.language,
                                lineCount = entity.lineCount,
                                previewExcerpt = entity.content.replace("\r\n", "\n").lines().take(25).joinToString("\n")
                            )
                        )
                    } else emptyList()
                } else emptyList()
            }

            val latestUserMsg = rawHistory.lastOrNull { it.role == "user" }?.content.orEmpty()
            val classifiedIntent = com.example.engine.IntentClassifier.classify(latestUserMsg)
            if (classifiedIntent.isPunctuationOnly && !deferMessageSaveForSequencer) {
                val nowMs = System.currentTimeMillis()
                _roadmapState.value = null
                container.database.messageDao().upsert(
                    MessageEntity(
                        id = "msg_${UUID.randomUUID().toString().take(10)}",
                        conversationId = convId,
                        role = "assistant",
                        content = "What would you like to do next?",
                        providerId = activeModel.providerId.id,
                        modelId = activeModel.id,
                        actualModelUsed = activeModel.id,
                        createdAtMillis = nowMs
                    )
                )
                return StepTurnOutcome()
            }

            // Plan Mode is frozen: never enter blocking plan-draft approval passes.
            val isPlanRun = false
            val isApprovedPlanRun = isApprovedPlanOverride || planApprovedForNextRun
            _planModeEnabled.value = false
            planApprovedForNextRun = false

            val activeConvEntity = conversations.value.firstOrNull { it.id == convId }
            val projectId = activeConvEntity?.boundProjectId?.takeIf { it.isNotBlank() }
                ?: _pendingBoundProjectId.value?.takeIf { it.isNotBlank() }
                ?: run {
                    val generatedId = "proj_${convId.takeLast(10).replace(Regex("[^A-Za-z0-9_-]"), "_")}"
                    if (activeConvEntity != null) {
                        runCatching {
                            container.database.conversationDao().upsert(activeConvEntity.copy(boundProjectId = generatedId))
                        }
                    }
                    generatedId
                }

            val vfsManifest = runCatching { container.aioSandboxVfs.readManifest(projectId) }.getOrNull()
            val vfsFiles = runCatching { container.aioSandboxVfs.readTextFilesForCompile(projectId) }.getOrDefault(emptyMap())
            val existingCachedFiles = runCatching { container.projectFileCacheRepository.listProjectFiles(projectId) }.getOrDefault(emptyList())
            val hasVfsProjectFiles = vfsFiles.keys.any { !it.startsWith("docs/") && it != "project.aio" } ||
                existingCachedFiles.any { !it.path.startsWith("docs/") && !it.path.startsWith("artifacts/") } ||
                (vfsManifest != null && vfsManifest.patchCount > 0)

            val hasAttachedSource = attachments.any { (it.textSnippet?.length ?: 0) >= 120 } || resolvedPastedArtifacts.isNotEmpty()
            val hasInThreadCreation = CreationSourceTracker.findLatestInHistory(rawHistory) != null
            val rawPromptIntent = CreationSourceTracker.classifyPromptIntent(
                prompt = latestUserMsg,
                hasInThreadCreation = hasInThreadCreation || hasVfsProjectFiles,
                hasExplicitSourceAttachment = hasAttachedSource
            )
            val isDeviceActionTurn = com.example.voice.DeviceIntentRouter.classifyUtterance(
                transcript = latestUserMsg,
                inputSource = com.example.voice.DeviceIntentRouter.IntentInputSource.TEXT_CHAT
            ) != null
            val turnIntent = com.example.engine.TurnIntentRouter.classify(
                prompt = latestUserMsg,
                planModeEnabled = isPlanRun,
                webSearchEnabled = _searchGroundingEnabled.value,
                hasActiveProjectTarget = hasInThreadCreation || isApprovedPlanRun || hasVfsProjectFiles,
                hasAttachments = attachments.isNotEmpty() || resolvedPastedArtifacts.isNotEmpty(),
                isDeviceActionMatch = isDeviceActionTurn
            )
            val promptIntent = if (turnIntent == com.example.engine.TurnIntent.CASUAL_CHAT &&
                classifiedIntent.intent == com.example.engine.UserIntent.CHAT &&
                !hasAttachedSource &&
                !isApprovedPlanRun
            ) {
                if (_pendingPlanProposal.value == null && activePlanState.value?.points.isNullOrEmpty()) {
                    _roadmapState.value = null
                }
                PromptIntent.CASUAL_CHAT
            } else {
                rawPromptIntent
            }

            val prefersSingleShotPrompt = com.example.engine.WorkModeResolver.prefersSingleShotCreation(latestUserMsg)
            val prefersSingleShotNew = prefersSingleShotPrompt &&
                !hasAttachedSource &&
                rawPromptIntent == PromptIntent.CREATE_NEW &&
                !hasInThreadCreation &&
                !hasVfsProjectFiles

            // 1. Recover FULL source ONLY on genuine iterative creation edits (never isolate single-shot new prompts into unrelated saved projects)
            val savedDevFiles = if (!prefersSingleShotNew &&
                (promptIntent == PromptIntent.EDIT_CREATION ||
                    (promptIntent == PromptIntent.CREATE_NEW && !prefersSingleShotPrompt) ||
                    hasVfsProjectFiles ||
                    (!hasInThreadCreation && promptIntent != PromptIntent.CASUAL_CHAT))
            ) {
                runCatching { container.database.devFileDao().listAll() }.getOrElse { emptyList() }
            } else {
                emptyList()
            }
            val activeCreation: ActiveCreationSource? = if (!hasAttachedSource &&
                !prefersSingleShotNew &&
                !hasVfsProjectFiles &&
                promptIntent != PromptIntent.CASUAL_CHAT &&
                promptIntent != PromptIntent.STOP
            ) {
                CreationSourceTracker.resolveForFollowUp(
                    latestUserPrompt = latestUserMsg,
                    history = rawHistory,
                    savedDevFiles = savedDevFiles
                )
            } else {
                null
            }

            val localArtifactsForConv = if (hasAttachedSource || hasInThreadCreation ||
                hasVfsProjectFiles ||
                promptIntent == PromptIntent.EDIT_CREATION ||
                savedDevFiles.isNotEmpty()
            ) {
                runCatching { container.database.localSourceArtifactDao().listByConversation(convId) }.getOrDefault(emptyList())
            } else {
                emptyList()
            }

            val isCreationRequest = isApprovedPlanRun ||
                hasAttachedSource ||
                activeCreation != null ||
                (hasVfsProjectFiles && promptIntent != PromptIntent.CASUAL_CHAT && promptIntent != PromptIntent.STOP) ||
                (turnIntent == com.example.engine.TurnIntent.PROJECT_BUILD &&
                    (promptIntent == PromptIntent.CREATE_NEW || promptIntent == PromptIntent.EDIT_CREATION))

            val shouldBindMultiFileWorkspace = !prefersSingleShotPrompt &&
                (isApprovedPlanRun || hasAttachedSource || hasVfsProjectFiles || (isCreationRequest &&
                    com.example.engine.WorkModeResolver.shouldUseDuskScaffold(
                        latestUserMsg,
                        projectIsEmpty = savedDevFiles.isEmpty() && !hasVfsProjectFiles
                    )))

            val cachedActivePath = if (!prefersSingleShotNew &&
                (shouldBindMultiFileWorkspace || hasVfsProjectFiles || (savedDevFiles.isNotEmpty() && !prefersSingleShotPrompt) || localArtifactsForConv.isNotEmpty())
            ) {
                runCatching {
                    val activePath = container.projectFileCacheRepository.syncProjectSources(
                        projectId = projectId,
                        activeCreation = activeCreation,
                        savedDevFiles = savedDevFiles,
                        pastedArtifacts = localArtifactsForConv,
                        vfsFiles = vfsFiles,
                        preferredEntryPath = vfsManifest?.entryPath
                    )
                    if (shouldBindMultiFileWorkspace) {
                        container.aioSandboxVfs.ensureProjectWorkspace(
                            projectId = projectId,
                            title = activeCreation?.title
                                ?: vfsManifest?.title?.takeIf { it.isNotBlank() }
                                ?: activeConvEntity?.title?.takeIf { it.isNotBlank() }
                                ?: "AIO Project",
                            entryPath = container.aioSandboxVfs.normalizeToVfsRelativePath(activePath ?: vfsManifest?.entryPath ?: "src/index.html"),
                            specSummary = latestUserMsg.take(600)
                        )
                        if (activeCreation != null) {
                            container.aioSandboxVfs.syncSourceFileToVfs(
                                projectId = projectId,
                                rawPath = activePath ?: "src/index.html",
                                content = activeCreation.rawSource,
                                titleHint = activeCreation.title
                            )
                        }
                    }
                    activePath
                }.getOrNull()
            } else {
                null
            }

            val executionProfile = com.example.ai.ModelExecutionProfile.resolve(activeModel)
            val turnSteeringForRun = _activeSteeringMode.value
            val turnRebuildFailureSummary = pendingRebuildFailureSummary
            if (turnSteeringForRun != com.example.engine.TurnSteeringMode.AUTO) {
                _activeSteeringMode.value = com.example.engine.TurnSteeringMode.AUTO
                pendingRebuildFailureSummary = ""
            }

            val activeMemorySlice = if (shouldBindMultiFileWorkspace || hasVfsProjectFiles || cachedActivePath != null) {
                runCatching {
                    container.activeMemorySliceBuilder.buildSlice(
                        projectId = projectId,
                        userPrompt = latestUserMsg,
                        focusFilePath = cachedActivePath,
                        profile = executionProfile
                    )
                }.getOrNull()
            } else {
                null
            }
            val activeMemorySliceXml = if (prefersSingleShotPrompt && !isApprovedPlanRun && cachedActivePath == null && !hasVfsProjectFiles) {
                ""
            } else {
                activeMemorySlice?.toXmlBlock().orEmpty()
            }
            val hasCachedActiveTarget = (cachedActivePath != null || hasVfsProjectFiles) && activeMemorySliceXml.isNotBlank()

            // Never run heavy creation stage-drafting prompts or post-stream code enforcement on a Plan turn or non-build turn
            val detectedCategory = if (isCreationRequest && !isPlanRun && !isApprovedPlanRun) {
                AioStagedCreationEngine.detectIntendedCategory(latestUserMsg)
            } else {
                null
            }
            val stagedWorkflowInstruction = if (detectedCategory != null && !isPlanRun && !isApprovedPlanRun) {
                AioStagedCreationEngine.buildStageReasoningPrompt(latestUserMsg, detectedCategory)
            } else {
                ""
            }
            val needsDiagnostics = DeviceActionHelper.needsDiagnosticsContext(latestUserMsg)
            val liveDiagLine = if (needsDiagnostics) {
                runCatching { DeviceActionHelper.collectDeviceDiagnostics(container.appContext).toCompactPromptLine() }.getOrNull()
            } else null

            val existingPlanState = if (isApprovedPlanRun) {
                runCatching { container.planRoadmapManager.loadOrRehydrate(projectId) }.getOrNull()
            } else null
            val buildJobId = "job_${UUID.randomUUID().toString().take(10)}"
            val turnCheckpoint = if (!isPlanRun && (isCreationRequest || hasCachedActiveTarget || activeCreation != null)) {
                runCatching {
                    container.jamCheckpointCoordinator.beginTurnCheckpoint(
                        projectId = projectId,
                        turnId = buildJobId,
                        promptSummary = latestUserMsg
                    )
                }.getOrNull()
            } else null
            if (isApprovedPlanRun && existingPlanState != null && existingPlanState.points.isNotEmpty()) {
                syncRoadmapUiFromPlanState(existingPlanState)
            } else {
                _roadmapState.value = null
                _activeStepExecution.value = null
            }

            // Synthesize saved preferences + prior in-app user prompts so agents understand full workspace intent
            val userMemoryBlock = runCatching {
                val savedPrefs = container.database.userPreferenceDao().listAll()
                val priorUserPrompts = rawEntities
                    .filter { it.role == "user" }
                    .dropLast(1)
                    .map { it.content }
                com.example.ai.WorkspacePreferenceMemorySynthesizer.synthesizeMemoryBlock(
                    preferences = savedPrefs,
                    priorUserPrompts = priorUserPrompts
                )
            }.getOrDefault("")

            val isWebGeminiTurn = activeModel.providerId == ProviderId.GEMINI &&
                currentGeminiConnectionMode == com.example.data.local.GeminiConnectionMode.WEB_SESSION
            val toolCaps = toolExecutor.currentCapabilities()
            val matchedSkills = if (isCreationRequest && !isPlanRun) {
                com.example.engine.AioSkillRegistry.matchSkills(latestUserMsg, maxSkills = 3)
            } else emptyList()
            val directorBrief = if (isCreationRequest && !isPlanRun) {
                com.example.engine.AioSkillRegistry.buildDirectorBrief(latestUserMsg)
            } else ""
            val domainSkillsBlock = com.example.engine.AioSkillRegistry.formatSkillsBlock(
                skills = matchedSkills,
                compactForWebSession = isWebGeminiTurn,
                directorBrief = directorBrief
            )
            // Phase C: one routing policy for single-shot vs multi-file (active/bound projects edit incrementally).
            val workMode = com.example.engine.WorkModeResolver.resolve(
                prompt = latestUserMsg,
                planModeEnabled = isPlanRun,
                planApproved = isApprovedPlanRun,
                hasActiveProjectTarget = hasCachedActiveTarget,
                isDeviceAction = turnIntent == com.example.engine.TurnIntent.DEVICE_ACTION ||
                    promptIntent == PromptIntent.DEVICE_ACTION,
                isCasual = classifiedIntent.intent == com.example.engine.UserIntent.CHAT ||
                    promptIntent == PromptIntent.CASUAL_CHAT
            )
            val preferSingleRunnableOutput = isCreationRequest &&
                !isPlanRun &&
                !isApprovedPlanRun &&
                !hasCachedActiveTarget &&
                (
                    workMode == com.example.engine.WorkMode.SINGLE_SHOT ||
                        prefersSingleShotPrompt
                    )
            val toolProfile = when {
                preferSingleRunnableOutput ->
                    com.example.engine.AioToolProfile.SINGLE_SHOT
                isCreationRequest || isApprovedPlanRun || hasCachedActiveTarget ->
                    com.example.engine.AioToolProfile.WORKSPACE
                else ->
                    com.example.engine.AioToolProfile.RESEARCH_AND_MEDIA
            }
            val promptCtx = StreamPromptContext(
                projectId = projectId,
                attachments = attachments,
                rawHistory = rawHistory,
                isCreationRequest = isCreationRequest,
                isPlanRun = isPlanRun,
                isApprovedPlanRun = isApprovedPlanRun,
                turnIntent = turnIntent,
                activeCreation = activeCreation,
                workspaceSystemPrompt = workspaceSystemPrompt,
                knowledgeContextSummary = knowledgeContextSummary,
                resolvedPastedArtifacts = resolvedPastedArtifacts,
                stagedWorkflowInstruction = stagedWorkflowInstruction,
                toolCaps = toolCaps,
                includeDeviceActionsInCoding = turnIntent == com.example.engine.TurnIntent.DEVICE_ACTION || promptIntent == PromptIntent.DEVICE_ACTION,
                isDeviceOrDiagTurn = turnIntent == com.example.engine.TurnIntent.DEVICE_ACTION || promptIntent == PromptIntent.DEVICE_ACTION || liveDiagLine != null,
                liveDiagLine = liveDiagLine,
                activeMemorySliceXml = activeMemorySliceXml,
                hasCachedActiveTarget = hasCachedActiveTarget,
                domainSkillsBlock = domainSkillsBlock,
                preferSingleRunnableOutput = preferSingleRunnableOutput,
                compactForWebSession = isWebGeminiTurn,
                userMemoryBlock = userMemoryBlock,
                toolProfile = toolProfile,
                steeringDirective = turnSteeringForRun.buildDirectiveBlock(
                    priorFailureSummary = turnRebuildFailureSummary,
                    pinnedSpecsSummary = activeMemorySlice?.constitution.orEmpty()
                )
            )

            val contentAcc = StringBuilder()
            val reasoningAcc = StringBuilder()
            turnTimelineBuilder.reset()
            _streamingSegments.value = emptyList()
            val effectiveHighThinking = _highThinkingEnabled.value || isPlanRun ||
                (isCreationRequest && detectedCategory != null && detectedCategory != com.example.ui.components.ArtifactCategory.ANIMATION_MOTION)
            if (!routingNote.isNullOrBlank()) {
                _compactionNotice.value = routingNote
            }

            // 2. Universal live web search + URL reader (skipped offline or on casual greetings/approvals)
            var prefetchedCitations: List<GroundingCitation> = emptyList()
            val explicitUrls = WebResearchClient.extractUrlsFromPrompt(latestUserMsg)
            val allowAutoSearch = toolCaps.isOnline &&
                !CreationSourceTracker.isCasualChatOrApproval(latestUserMsg) &&
                !CreationSourceTracker.isStopOrCancelPrompt(latestUserMsg)
            val runClientSearch = allowAutoSearch && (
                (model.providerId != ProviderId.GEMINI &&
                    WebResearchClient.shouldAutoSearch(latestUserMsg, _searchGroundingEnabled.value)) ||
                    (model.providerId == ProviderId.GEMINI && !_searchGroundingEnabled.value &&
                        WebResearchClient.shouldAutoSearch(latestUserMsg, searchGroundingEnabled = false))
                )

            val searchResults = mutableListOf<WebSearchResult>()
            val fetchedPages = mutableListOf<WebPageExtract>()
            if (runClientSearch) {
                _activeToolStatus.value = "Searching live web…"
                searchResults += WebResearchClient.searchWeb(latestUserMsg, maxResults = 5)
            }
            if (toolCaps.isOnline) {
                for (url in explicitUrls.take(2)) {
                    _activeToolStatus.value = "Reading link…"
                    WebResearchClient.fetchAndReadUrl(url, maxChars = 4_000)?.let { fetchedPages += it }
                }
                if (explicitUrls.isEmpty() && searchResults.isNotEmpty() && !ProgressiveContextReader.isLowContextModel(model)) {
                    val top = searchResults.first()
                    WebResearchClient.fetchAndReadUrl(top.url, maxChars = 2_800)?.let { fetchedPages += it }
                }
            }
            _activeToolStatus.value = null
            val (webContextBlock, webCites) = WebResearchClient.formatResearchContext(
                searchResults = searchResults,
                pages = fetchedPages,
                maxTotalChars = if (ProgressiveContextReader.isLowContextModel(model)) 2_400 else 5_500
            )
            prefetchedCitations = webCites

            var activeAdapter = container.providerRegistry.get(activeModel.providerId)
                ?: throw IllegalStateException("Adapter not registered for ${activeModel.providerId.displayName}")

            // 3. Pre-flight capability negotiation & dynamic section-by-section progressive reader
            val textAttachmentChars = attachments.sumOf { it.textSnippet?.length ?: 0 }
            val activeSourceChars = if (hasCachedActiveTarget) {
                activeMemorySlice?.activeFilesXml?.length ?: 0
            } else {
                activeCreation?.rawSource?.length ?: 0
            }
            val combinedChars = latestUserMsg.length + textAttachmentChars + activeSourceChars + webContextBlock.length
            val needsVideoInput = attachments.any { it.bytes != null && it.mimeType.startsWith("video/") }
            val needsVisionInput = !needsVideoInput && attachments.any { it.bitmap != null }
            val capabilityAssessment = AioModelCapabilityRouter.assess(
                model = activeModel,
                inputChars = combinedChars,
                needsVision = needsVisionInput,
                needsVideo = needsVideoInput
            )

            var systemPrompt = buildStreamSystemPrompt(
                targetModel = activeModel,
                ctx = promptCtx,
                includeVerbatimSourceInPrompt = !capabilityAssessment.requiresProgressiveReading && !hasCachedActiveTarget
            )

            var usedProgressiveReader = false
            var requestTurns: List<ChatTurn>
            var requestAttachments: List<ChatAttachment> = attachments

            if (capabilityAssessment.requiresProgressiveReading) {
                val sections = buildProgressiveReadingSections(activeModel, attachments, activeCreation, latestUserMsg)
                if (sections.size >= 2) {
                    usedProgressiveReader = true
                    _compactionNotice.value = if (currentDeveloperMode) {
                        "Reading ${sections.size} sections slowly for ${activeModel.displayName}…"
                    } else {
                        "Reading ${sections.size} sections…"
                    }
                    val outcome = ProgressiveContextReader.readSectionsProgressively(
                        adapter = activeAdapter,
                        model = activeModel,
                        userGoal = latestUserMsg.take(600),
                        sections = sections,
                        maxSectionsToRead = 8
                    ) { heading, detail ->
                        _compactionNotice.value = "$heading · $detail"
                    }
                    val goalPreview = if (latestUserMsg.length > 900) {
                        latestUserMsg.take(700) + "\n…[full prompt read in sections above]"
                    } else latestUserMsg
                    val synthesisPrompt = buildString {
                        append("USER REQUEST:\n").append(goalPreview).append("\n\n")
                        if (webContextBlock.isNotBlank()) {
                            append(webContextBlock).append("\n\n")
                        }
                        if (outcome.manifestLedger.isNotBlank()) {
                            append(outcome.manifestLedger).append("\n\n")
                        }
                        append("STRUCTURED READING NOTES (${outcome.sectionsRead}/${outcome.totalSections} sections read):\n")
                        append(outcome.accumulatedNotes).append("\n\n")
                        if (outcome.compactExcerptForFinalPass.isNotBlank()) {
                            append("STRUCTURAL CODE ANCHORS:\n```\n")
                            append(outcome.compactExcerptForFinalPass)
                            append("\n```\n\n")
                        }
                        append("Using the exact identifiers, structure, and notes above, deliver the COMPLETE final answer or updated creation file. Preserve all existing working features unless told to change them.")
                    }
                    val trimmedHistory = rawHistory.dropLast(1).takeLast(2).map { turn ->
                        turn.copy(content = turn.content.take(450))
                    }
                    requestTurns = trimmedHistory + ChatTurn("user", synthesisPrompt)
                    requestAttachments = attachments.filter { it.bitmap != null || (it.bytes != null && it.textSnippet.isNullOrBlank()) }
                    _compactionNotice.value = if (outcome.omittedSections.isNotEmpty()) {
                        "Section reader active · ${outcome.sectionsRead}/${outcome.totalSections} sections read (${outcome.omittedSections.size} omitted for compact cap)"
                    } else {
                        "Section reader active · ${outcome.sectionsRead} sections inspected (${outcome.totalCharsRead / 1024} KB)"
                    }
                } else {
                    val compacted = ConversationContextCompactor.compactForRequest(
                        messages = rawHistory,
                        systemPrompt = systemPrompt,
                        model = model,
                        maxRecentTurns = 6
                    )
                    requestTurns = appendSupplementalTurn(compacted.turns, if (isCreationRequest) null else activeCreation, webContextBlock)
                    _compactionNotice.value = if (currentDeveloperMode && compacted.summarizedTurnCount > 0) {
                        "Sliding window active · ${compacted.summarizedTurnCount} earlier messages summarized"
                    } else null
                }
            } else {
                // High-context models get full source placed cleanly at the top in PromptInjectionBuilder (or supplemental turn for non-coding)
                val augmentedHistory = rawHistory.toMutableList()
                val insertParts = buildList {
                    if (webContextBlock.isNotBlank()) {
                        add(webContextBlock)
                    }
                }
                if (insertParts.isNotEmpty() && augmentedHistory.isNotEmpty()) {
                    val last = augmentedHistory.last()
                    val combinedLast = insertParts.joinToString("\n\n") + "\n\n[USER REQUEST]\n" + last.content
                    augmentedHistory[augmentedHistory.lastIndex] = last.copy(content = combinedLast)
                }

                val compacted = ConversationContextCompactor.compactForRequest(
                    messages = augmentedHistory,
                    systemPrompt = systemPrompt,
                    model = model,
                    maxRecentTurns = 8,
                    preserveLatestCreationSource = true
                )
                requestTurns = compacted.turns
                _compactionNotice.value = if (currentDeveloperMode && compacted.summarizedTurnCount > 0) {
                    "Sliding window active · ${compacted.summarizedTurnCount} earlier messages summarized (~${compacted.estimatedInputTokens} tok)"
                } else {
                    null
                }
            }

            // PS4: Only recite roadmap state when executing an approved plan.
            val initialRecitation = if (!isApprovedPlanRun) {
                ""
            } else if (isWebGeminiTurn) {
                val activePt = existingPlanState?.activePoint
                if (activePt != null && existingPlanState.phase == com.example.engine.PlanPhase.EXECUTE) {
                    "Active plan step: ${activePt.id} — ${activePt.title}."
                } else ""
            } else {
                runCatching {
                    container.planRoadmapManager.buildTailRecitation(projectId, consumeOwnerNotice = true)
                }.getOrDefault("")
            }
            if (initialRecitation.isNotBlank() && requestTurns.isNotEmpty()) {
                val mutableTurns = requestTurns.toMutableList()
                val lastTurn = mutableTurns.last()
                mutableTurns[mutableTurns.lastIndex] = lastTurn.copy(
                    content = lastTurn.content.trimEnd() + "\n\n" + initialRecitation
                )
                requestTurns = mutableTurns
            }

            val toolsSchemaString = runCatching {
                com.example.engine.AioToolRegistry.toOpenAiToolsJsonArray(toolCaps, promptCtx.toolProfile).toString()
            }.getOrNull()

            // Respect user's explicit per-conversation auto-fallback setting
            val allowAutoFallback = activeAutoFallbackEnabled.value
            var attemptCount = 1
            val firstPass = runSingleStreamPass(
                turns = requestTurns,
                passAttachments = requestAttachments,
                targetModel = activeModel,
                targetAdapter = activeAdapter,
                targetSystemPrompt = systemPrompt,
                effectiveHighThinking = effectiveHighThinking,
                toolsSchemaString = toolsSchemaString,
                isCreationRequest = isCreationRequest,
                reasoningAcc = reasoningAcc,
                streamToUi = true,
                allowTools = true,
                allowAutoFallback = allowAutoFallback,
                convId = convId,
                isExplicitPlanMode = isPlanRun
            )
            var finalContent = firstPass.text
            var passReasoning = firstPass.reasoning
            var citations: List<GroundingCitation> = mergeCitations(prefetchedCitations, firstPass.citations)
            val collectedMediaItems = mutableListOf<com.example.gemini.protocol.GeminiMediaItem>().apply {
                addAll(firstPass.mediaItems)
            }
            var streamError: String? = firstPass.error
            var activeToolCalls: List<StructuredToolCall> = firstPass.toolCalls
            var lastPassResult = firstPass
            var actualModelUsedForMsg = firstPass.actualModelId.ifBlank { activeModel.id }
            var modelSwitchNotice = ""
            var tokenEstimate = (finalContent.length / 4).coerceAtLeast(1)

            // 4. Reactive overflow recovery: if any provider rejects due to context length, retry section by section
            if (finalContent.isBlank() && activeToolCalls.isEmpty() && streamError != null &&
                (firstPass.errorKind == com.example.ai.ProviderErrorKind.CONTEXT_OVERFLOW ||
                    ProgressiveContextReader.looksLikeContextOverflow(streamError)) &&
                !usedProgressiveReader
            ) {
                val sections = buildProgressiveReadingSections(activeModel, attachments, activeCreation, latestUserMsg)
                if (sections.isNotEmpty()) {
                    _compactionNotice.value = "Context limit detected — reading in ${sections.size} sections…"
                    val outcome = ProgressiveContextReader.readSectionsProgressively(
                        adapter = activeAdapter,
                        model = activeModel,
                        userGoal = latestUserMsg.take(500),
                        sections = sections,
                        maxSectionsToRead = 6
                    ) { heading, detail ->
                        _compactionNotice.value = "$heading · $detail"
                    }
                    val retryPrompt = buildString {
                        append("USER REQUEST:\n").append(latestUserMsg.take(650)).append("\n\n")
                        append("READING NOTES:\n").append(outcome.accumulatedNotes).append("\n\n")
                        if (outcome.compactExcerptForFinalPass.isNotBlank()) {
                            append("ANCHORS:\n```\n").append(outcome.compactExcerptForFinalPass).append("\n```\n\n")
                        }
                        append("Produce the complete response now.")
                    }
                    val retryMediaOnly = attachments.filter { it.bitmap != null || (it.bytes != null && it.textSnippet.isNullOrBlank()) }
                    attemptCount++
                    val retryRes = runSingleStreamPass(
                        turns = listOf(ChatTurn("user", retryPrompt)),
                        passAttachments = retryMediaOnly,
                        targetModel = activeModel,
                        targetAdapter = activeAdapter,
                        targetSystemPrompt = systemPrompt,
                        effectiveHighThinking = effectiveHighThinking,
                        toolsSchemaString = toolsSchemaString,
                        isCreationRequest = isCreationRequest,
                        reasoningAcc = reasoningAcc,
                        streamToUi = true,
                        allowTools = true,
                        allowAutoFallback = allowAutoFallback,
                        convId = convId,
                        isExplicitPlanMode = isPlanRun
                    )
                    lastPassResult = retryRes
                    if (retryRes.actualModelId.isNotBlank()) actualModelUsedForMsg = retryRes.actualModelId
                    finalContent = retryRes.text
                    if (retryRes.reasoning.isNotBlank()) passReasoning = retryRes.reasoning
                    citations = mergeCitations(citations, retryRes.citations)
                    streamError = retryRes.error
                    activeToolCalls = retryRes.toolCalls
                    _compactionNotice.value = "Recovered via section reader (${outcome.sectionsRead} sections)"
                }
            }

            if (lastPassResult.errorKind == com.example.ai.ProviderErrorKind.RATE_LIMIT ||
                lastPassResult.isRateLimit || lastPassResult.statusCode == 429
            ) {
                markModelRateLimited(
                    model = activeModel,
                    errorMessage = streamError,
                    cooldownMs = lastPassResult.retryAfterMs,
                    statusCode = lastPassResult.statusCode,
                    sourceHeader = lastPassResult.sourceHeader
                )
            }

            // 4b. Non-negotiable policy (AIO v6): NEVER silently switch providers.
            // Only surface explicit choices (Retry, Wait until reset, Switch account, Choose another model).
            val triedModelKeys = mutableSetOf("${activeModel.providerId.id}:${activeModel.id}")
            var finalReasoning = reasoningAcc.toString().ifBlank { passReasoning }.trim()
            val hasPartialOutputOnError = streamError != null && (finalContent.isNotBlank() || activeToolCalls.isNotEmpty())
            if (hasPartialOutputOnError) {
                val interruptionMsg = streamError.orEmpty().trim()
                if (interruptionMsg.isNotBlank() && finalContent.isNotBlank() && !finalContent.contains(interruptionMsg.take(32))) {
                    finalContent = "$finalContent\n\n> **Interrupted:** $interruptionMsg (partial output preserved)"
                    _streamingContent.value = finalContent
                }
                _compactionNotice.value = interruptionMsg.ifBlank { "Response interrupted — partial output preserved" }
            }
            val receivedError = streamError != null && finalContent.isBlank() && activeToolCalls.isEmpty()
            if (receivedError) {
                val savedWs = conversations.value.firstOrNull { it.id == convId }?.workspaceId ?: "ws_aio_dev"
                var errText = streamError.orEmpty()
                var errLower = errText.lowercase()
                var isRateLimit = lastPassResult.errorKind == com.example.ai.ProviderErrorKind.RATE_LIMIT ||
                    lastPassResult.isRateLimit ||
                    lastPassResult.statusCode == 429 ||
                    "rate limit" in errLower ||
                    "rate_limit" in errLower ||
                    "too many requests" in errLower ||
                    "quota exceeded" in errLower ||
                    "resource_exhausted" in errLower
                var isAuthErr = lastPassResult.errorKind == com.example.ai.ProviderErrorKind.AUTH_EXPIRED ||
                    lastPassResult.statusCode == 401 ||
                    lastPassResult.statusCode == 403 ||
                    "auth" in errLower || "expired" in errLower || "sign in" in errLower || "app check" in errLower

                val isWeb = currentGeminiConnectionMode == com.example.data.local.GeminiConnectionMode.WEB_SESSION
                if (activeModel.providerId == ProviderId.GEMINI && isRateLimit && isWeb) {
                    val prefs = container.preferencesStore.preferences.first()
                    val accounts = container.webSessionVault.listAccounts()
                    val currentAcctId = prefs.activeWebAccountId
                    val otherHealthy = accounts.firstOrNull {
                        it.id != currentAcctId && it.isHealthyForUse && container.webSessionVault.hasCookies(it.id)
                    }
                    val policy = prefs.webSessionLimitPolicy

                    if (policy == com.example.data.local.WebSessionLimitPolicy.AUTO_SWITCH && otherHealthy != null) {
                        container.preferencesStore.setActiveWebAccountId(otherHealthy.id)
                        container.webSessionClient.setActiveAccount(
                            com.example.gemini.protocol.AccountRef(
                                id = otherHealthy.id,
                                label = otherHealthy.label,
                                mode = com.example.gemini.protocol.GeminiConnectionMode.WEB_SESSION
                            )
                        )
                        _compactionNotice.value = "Switched to ${otherHealthy.label} after limit on ${activeModel.displayName}. Retrying turn…"
                        attemptCount++
                        val switchRes = runSingleStreamPass(
                            turns = requestTurns,
                            passAttachments = requestAttachments,
                            targetModel = activeModel,
                            targetAdapter = activeAdapter,
                            targetSystemPrompt = systemPrompt,
                            effectiveHighThinking = effectiveHighThinking,
                            toolsSchemaString = toolsSchemaString,
                            isCreationRequest = isCreationRequest,
                            reasoningAcc = reasoningAcc,
                            streamToUi = true,
                            allowTools = true,
                            allowAutoFallback = allowAutoFallback,
                            convId = convId,
                            isExplicitPlanMode = isPlanRun
                        )
                        lastPassResult = switchRes
                        if (switchRes.text.isNotBlank() || switchRes.toolCalls.isNotEmpty()) {
                            finalContent = switchRes.text
                            passReasoning = switchRes.reasoning
                            citations = mergeCitations(citations, switchRes.citations)
                            streamError = switchRes.error
                            activeToolCalls = switchRes.toolCalls
                        } else {
                            streamError = switchRes.error ?: streamError
                            errText = streamError.orEmpty()
                            errLower = errText.lowercase()
                            isRateLimit = lastPassResult.errorKind == com.example.ai.ProviderErrorKind.RATE_LIMIT ||
                                lastPassResult.isRateLimit || lastPassResult.statusCode == 429 ||
                                "rate limit" in errLower || "rate_limit" in errLower ||
                                "too many requests" in errLower || "quota exceeded" in errLower || "resource_exhausted" in errLower
                            isAuthErr = lastPassResult.errorKind == com.example.ai.ProviderErrorKind.AUTH_EXPIRED ||
                                lastPassResult.statusCode == 401 || lastPassResult.statusCode == 403 ||
                                "auth" in errLower || "expired" in errLower || "sign in" in errLower || "app check" in errLower
                        }
                    } else if (policy == com.example.data.local.WebSessionLimitPolicy.ASK_ME) {
                        val resetLabel = (lastPassResult.retryAfterMs ?: 0L).let {
                            if (it > 0L) "in ${it / 1000L}s" else "at reset"
                        }
                        val currentAcctLabel = accounts.firstOrNull { it.id == currentAcctId }?.label ?: "Account"
                        val fallbackModel = when {
                            activeModel.id != "gemini-4-helium" -> "gemini-4-helium"
                            activeModel.id != "gemini-4-hydrogen" -> "gemini-4-hydrogen"
                            else -> "gemini-2.5-flash"
                        }
                        val fallbackModelName = when (fallbackModel) {
                            "gemini-4-helium" -> "Gemini 4 Helium"
                            "gemini-4-hydrogen" -> "Gemini 4 Hydrogen"
                            else -> "Gemini 2.5 Flash"
                        }
                        _rateLimitAskPrompt.value = com.example.ui.components.RateLimitAskPromptUi(
                            limitedModelLabel = activeModel.displayName,
                            fallbackModelLabel = fallbackModelName,
                            nextHealthyAccountLabel = otherHealthy?.label,
                            resetTimeFormatted = resetLabel,
                            accountLabel = currentAcctLabel,
                            nextAccountId = otherHealthy?.id,
                            nextModelId = fallbackModel
                        )
                    }
                }

                if (streamError != null && isWeb && finalContent.isBlank() && activeToolCalls.isEmpty() &&
                    ("empty response" in errLower || "empty or incomplete" in errLower || "incomplete reply" in errLower)
                ) {
                    val fallbackMsgId = "msg_${System.currentTimeMillis()}"
                    _emptyReplyPrompt.value = com.example.ui.components.EmptyReplyPromptUi(
                        messageId = fallbackMsgId,
                        userPrompt = latestUserMsg.take(120),
                        modelLabel = activeModel.displayName,
                        attemptCount = attemptCount,
                        canContinueOnSite = true
                    )
                }

                val codeLabel = when {
                    isAuthErr -> "AUTH_EXPIRED"
                    isRateLimit -> "RATE_LIMITED"
                    "high demand" in errLower || "busy" in errLower || "overload" in errLower -> "BUSY"
                    else -> "NETWORK"
                }
                val friendlyMessage = when {
                    activeModel.providerId == ProviderId.GEMINI && isAuthErr ->
                        "Your Gemini session needs to reconnect before continuing."
                    activeModel.providerId == ProviderId.GEMINI && isRateLimit ->
                        "${activeModel.displayName} reached its limit. Wait for reset, switch account, or choose another model."
                    lastPassResult.statusCode == 402 ->
                        "${activeModel.displayName} requires a paid key (HTTP 402). Add a key or choose another model."
                    errText.isNotBlank() -> errText
                    else -> "${activeModel.displayName} did not respond right now — request paused."
                }
                _chatError.value = if (currentDeveloperMode) errText.ifBlank { friendlyMessage } else null
                _highDemandPause.value = HighDemandPauseState(
                    tier = currentAioTier,
                    message = friendlyMessage,
                    promptText = latestUserMsg,
                    attachments = attachments,
                    workspaceId = savedWs,
                    failedProviderId = activeModel.providerId.id,
                    failedModelId = activeModel.id,
                    failedModelName = activeModel.displayName,
                    errorCode = codeLabel,
                    canSwitchWebAccount = activeModel.providerId == ProviderId.GEMINI,
                    resetTimeHint = (lastPassResult.retryAfterMs ?: 0L).let { retryMs ->
                        if (retryMs > 0L) {
                            val secs = (retryMs / 1000L).coerceAtLeast(1L)
                            "Retry available in ~${secs}s"
                        } else ""
                    }
                )
                container.diagnosticsLogger.logEvent(
                    tag = "ChatFailoverGuard",
                    message = "Paused without silent provider switch: provider=${activeModel.providerId.id}, model=${activeModel.id}, code=$codeLabel, err=${errText.take(180)}"
                )
            }

            // 4c. Automatic false-refusal recovery ONLY when opt-in autoFallbackEnabled is true
            if (!currentDeveloperMode &&
                allowAutoFallback &&
                finalContent.isNotBlank() &&
                com.example.ai.RefusalDetector.isFalseRefusal(finalContent, finalReasoning, latestUserMsg)
            ) {
                val recoveryModel = AioModelCapabilityRouter.selectCodingEngineFallback(
                    currentModel = activeModel,
                    catalog = catalog.ifEmpty { latestCatalogSnapshot },
                    connectedProviderIds = latestConnectedProviders,
                    needsVision = needsVisionInput,
                    needsVideo = needsVideoInput,
                    allowPaidFallback = !activeModel.isFree,
                    excludeModelKeys = triedModelKeys
                )
                val recoveryAdapter = recoveryModel?.let { container.providerRegistry.get(it.providerId) }
                if (recoveryModel != null && recoveryAdapter != null) {
                    triedModelKeys.add("${recoveryModel.providerId.id}:${recoveryModel.id}")
                    modelSwitchNotice = "Switched to ${recoveryModel.displayName}: Coding fallback"
                    activeModel = recoveryModel
                    activeAdapter = recoveryAdapter
                    actualModelUsedForMsg = recoveryModel.id
                    systemPrompt = buildStreamSystemPrompt(
                        targetModel = recoveryModel,
                        ctx = promptCtx,
                        includeVerbatimSourceInPrompt = !hasCachedActiveTarget
                    )
                    _compactionNotice.value = modelSwitchNotice
                    _streamingContent.value = ""
                    reasoningAcc.clear()
                    _streamingReasoning.value = ""
                    turnTimelineBuilder.reset()
                    _streamingSegments.value = emptyList()

                    val recCompacted = ConversationContextCompactor.compactForRequest(
                        messages = rawHistory,
                        systemPrompt = systemPrompt,
                        model = recoveryModel,
                        maxRecentTurns = if (ProgressiveContextReader.isLowContextModel(recoveryModel)) 4 else 8
                    )
                    val recTurns = appendSupplementalTurn(recCompacted.turns, if (hasCachedActiveTarget) null else activeCreation, webContextBlock)
                    val recRes = runSingleStreamPass(
                        turns = recTurns,
                        passAttachments = attachments,
                        targetModel = recoveryModel,
                        targetAdapter = recoveryAdapter,
                        targetSystemPrompt = systemPrompt,
                        effectiveHighThinking = effectiveHighThinking,
                        toolsSchemaString = toolsSchemaString,
                        isCreationRequest = isCreationRequest,
                        reasoningAcc = reasoningAcc,
                        streamToUi = true,
                        allowTools = true,
                        allowAutoFallback = allowAutoFallback,
                        convId = convId,
                        isExplicitPlanMode = isPlanRun
                    )
                    if (recRes.text.isNotBlank() || recRes.toolCalls.isNotEmpty()) {
                        lastPassResult = recRes
                        finalContent = recRes.text
                        finalReasoning = reasoningAcc.toString().ifBlank { recRes.reasoning }.trim()
                        citations = mergeCitations(citations, recRes.citations)
                        activeToolCalls = recRes.toolCalls
                        if (recRes.actualModelId.isNotBlank()) actualModelUsedForMsg = recRes.actualModelId
                    }
                }
            }

            // 5. Multi-step Autonomous Codespace offload + agentic tool loop & verification/persistence
            val preparedAssistantMsgId = "msg_${UUID.randomUUID().toString().take(10)}"
            if (passReasoning.isNotBlank() && reasoningAcc.isBlank()) {
                reasoningAcc.append(passReasoning.trim())
                _streamingReasoning.value = reasoningAcc.toString()
            }

            val effectiveReceivedError = streamError != null && finalContent.isBlank() && activeToolCalls.isEmpty()
            val accumulatedToolConfirmations = mutableListOf<com.example.engine.AioToolInvocation>()
            if (finalContent.isNotBlank() || activeToolCalls.isNotEmpty()) {
                val loopOutcome = runAgenticToolLoop(
                    convId = convId,
                    projectId = projectId,
                    preparedAssistantMsgId = preparedAssistantMsgId,
                    initialContent = finalContent,
                    initialReasoning = finalReasoning,
                    initialCitations = citations,
                    initialToolCalls = activeToolCalls,
                    initialReasoningBlocks = lastPassResult.reasoningBlocks,
                    requestTurns = requestTurns,
                    activeModel = activeModel,
                    activeAdapter = activeAdapter,
                    systemPrompt = systemPrompt,
                    effectiveHighThinking = effectiveHighThinking,
                    toolsSchemaString = toolsSchemaString,
                    isCreationRequest = isCreationRequest || isPlanRun,
                    isPlanRun = isPlanRun,
                    isApprovedPlanRun = isApprovedPlanRun,
                    reasoningAcc = reasoningAcc,
                    accumulatedToolConfirmations = accumulatedToolConfirmations,
                    allowAutoFallback = allowAutoFallback,
                    catalog = catalog.ifEmpty { latestCatalogSnapshot },
                    triedModelKeys = triedModelKeys,
                    turnCheckpointId = turnCheckpoint?.checkpointId.orEmpty(),
                    rebuildSystemPrompt = { newModel ->
                        val newIsWebGemini = newModel.providerId == ProviderId.GEMINI &&
                            currentGeminiConnectionMode == com.example.data.local.GeminiConnectionMode.WEB_SESSION
                        buildStreamSystemPrompt(
                            targetModel = newModel,
                            ctx = promptCtx.copy(compactForWebSession = newIsWebGemini),
                            includeVerbatimSourceInPrompt = !hasCachedActiveTarget
                        )
                    }
                )
                finalContent = loopOutcome.finalContent
                finalReasoning = loopOutcome.finalReasoning
                citations = loopOutcome.citations
                if (loopOutcome.switchNotice.isNotBlank()) modelSwitchNotice = loopOutcome.switchNotice
                if (loopOutcome.actualModelId.isNotBlank()) actualModelUsedForMsg = loopOutcome.actualModelId
                val postLoopModel = loopOutcome.finalModel ?: activeModel
                val postLoopAdapter = loopOutcome.finalAdapter ?: activeAdapter
                val postLoopSystemPrompt = loopOutcome.updatedSystemPrompt ?: systemPrompt

                if (deferMessageSaveForSequencer) {
                    return StepTurnOutcome(
                        finalContent = finalContent,
                        finalReasoning = finalReasoning,
                        patchedFilePaths = loopOutcome.patchedFilePaths,
                        duskFileMarkers = loopOutcome.duskFileMarkers,
                        toolConfirmations = accumulatedToolConfirmations.toList(),
                        error = streamError
                    )
                }

                runPostStreamVerificationAndSave(
                    convId = convId,
                    projectId = projectId,
                    buildJobId = buildJobId,
                    preparedAssistantMsgId = preparedAssistantMsgId,
                    initialFinalContent = finalContent,
                    initialFinalReasoning = finalReasoning,
                    initialCitations = citations,
                    activeModel = postLoopModel,
                    activeAdapter = postLoopAdapter,
                    systemPrompt = postLoopSystemPrompt,
                    effectiveHighThinking = effectiveHighThinking,
                    toolsSchemaString = toolsSchemaString,
                    isCreationRequest = isCreationRequest,
                    isPlanRun = isPlanRun,
                    detectedCategory = detectedCategory,
                    activeCreation = activeCreation,
                    latestUserMsg = latestUserMsg,
                    reasoningAcc = reasoningAcc,
                    accumulatedToolConfirmations = accumulatedToolConfirmations,
                    patchedFilePaths = loopOutcome.patchedFilePaths,
                    duskFileMarkers = loopOutcome.duskFileMarkers,
                    actualModelUsed = actualModelUsedForMsg,
                    switchNotice = modelSwitchNotice,
                    allowAutoFallback = allowAutoFallback,
                    invokedPlanCreateTool = loopOutcome.invokedPlanCreateTool,
                    mediaItems = collectedMediaItems.distinctBy { it.id + ":" + it.url },
                    preferSingleRunnableOutput = preferSingleRunnableOutput,
                    turnCheckpointId = turnCheckpoint?.checkpointId.orEmpty(),
                    executionProfile = com.example.ai.ModelExecutionProfile.resolve(postLoopModel),
                    steeringDirective = turnSteeringForRun.buildDirectiveBlock(
                        priorFailureSummary = turnRebuildFailureSummary,
                        pinnedSpecsSummary = activeMemorySlice?.constitution.orEmpty()
                    )
                )
                return StepTurnOutcome(
                    finalContent = finalContent,
                    finalReasoning = finalReasoning,
                    patchedFilePaths = loopOutcome.patchedFilePaths,
                    duskFileMarkers = loopOutcome.duskFileMarkers,
                    toolConfirmations = accumulatedToolConfirmations.toList(),
                    error = null
                )
            } else if (!effectiveReceivedError) {
                if (deferMessageSaveForSequencer) {
                    return StepTurnOutcome(
                        error = "${activeModel.displayName} returned an empty response."
                    )
                }
                if (currentDeveloperMode) {
                    _chatError.value = "${activeModel.displayName} returned an empty response. Please retry or switch models."
                } else {
                    _chatError.value = null
                    val savedWs = conversations.value.firstOrNull { it.id == convId }?.workspaceId ?: "ws_aio_dev"
                    _highDemandPause.value = HighDemandPauseState(
                        tier = currentAioTier,
                        message = "The model powering AIO is under high demand right now — request paused.",
                        promptText = latestUserMsg,
                        attachments = attachments,
                        workspaceId = savedWs
                    )
                }
                return StepTurnOutcome(error = "${activeModel.displayName} returned an empty response.")
            }
            return StepTurnOutcome(error = streamError)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!deferMessageSaveForSequencer) {
                if (currentDeveloperMode) {
                    _chatError.value = e.localizedMessage ?: "Failed to generate response."
                } else {
                    _chatError.value = null
                    val rawMsgs = runCatching { container.database.messageDao().listByConversation(convId) }.getOrDefault(emptyList())
                    val lastUserText = rawMsgs.lastOrNull { it.role == "user" }?.content.orEmpty()
                    val savedWs = conversations.value.firstOrNull { it.id == convId }?.workspaceId ?: "ws_aio_dev"
                    _highDemandPause.value = HighDemandPauseState(
                        tier = currentAioTier,
                        message = "The model powering AIO is under high demand right now — request paused.",
                        promptText = lastUserText,
                        attachments = attachments,
                        workspaceId = savedWs
                    )
                }
            }
            return StepTurnOutcome(error = e.localizedMessage ?: "Failed to generate response.")
        } finally {
            _activeToolStatus.value = null
            _activeConfirmationMessageId.value = null
            if (!deferMessageSaveForSequencer &&
                _pendingPlanProposal.value == null &&
                activePlanState.value?.points.isNullOrEmpty()
            ) {
                _roadmapState.value = null
            }
            if (!deferMessageSaveForSequencer) {
                _isGenerating.value = false
                _streamingContent.value = ""
                _streamingReasoning.value = ""
                turnTimelineBuilder.reset()
                _streamingSegments.value = emptyList()
            }
            pendingToolGateWaiters.keys.toList().forEach { key ->
                pendingToolGateWaiters.remove(key)?.complete(false to "Cancelled")
            }
            activeConsentWaiter?.complete(false)
            activeConsentWaiter = null
        }
    }

    private data class StepTurnOutcome(
        val finalContent: String = "",
        val finalReasoning: String = "",
        val patchedFilePaths: List<String> = emptyList(),
        val duskFileMarkers: List<String> = emptyList(),
        val toolConfirmations: List<com.example.engine.AioToolInvocation> = emptyList(),
        val error: String? = null
    )

    private data class StreamPromptContext(
        val projectId: String,
        val attachments: List<ChatAttachment>,
        val rawHistory: List<ChatTurn>,
        val isCreationRequest: Boolean,
        val isPlanRun: Boolean = false,
        val isApprovedPlanRun: Boolean = false,
        val turnIntent: com.example.engine.TurnIntent = com.example.engine.TurnIntent.CASUAL_CHAT,
        val activeCreation: ActiveCreationSource?,
        val workspaceSystemPrompt: String,
        val knowledgeContextSummary: String,
        val resolvedPastedArtifacts: List<com.example.ai.PastedArtifactDescriptor>,
        val stagedWorkflowInstruction: String,
        val toolCaps: com.example.engine.ToolEnvironmentCapabilities,
        val includeDeviceActionsInCoding: Boolean,
        val isDeviceOrDiagTurn: Boolean,
        val liveDiagLine: String?,
        val activeMemorySliceXml: String = "",
        val hasCachedActiveTarget: Boolean = false,
        val domainSkillsBlock: String = "",
        val preferSingleRunnableOutput: Boolean = false,
        val compactForWebSession: Boolean = false,
        val userMemoryBlock: String = "",
        val toolProfile: com.example.engine.AioToolProfile = com.example.engine.AioToolProfile.WORKSPACE,
        val steeringDirective: String = ""
    )

    private data class StreamPassResult(
        val text: String,
        val reasoning: String,
        val citations: List<GroundingCitation>,
        val error: String?,
        val errorKind: com.example.ai.ProviderErrorKind = com.example.ai.ProviderErrorKind.UNKNOWN,
        val stopReason: String = "",
        val toolCalls: List<StructuredToolCall> = emptyList(),
        val reasoningBlocks: List<com.example.ai.ReasoningBlock> = emptyList(),
        val actualModelId: String = "",
        val providerId: String = "",
        val routePath: String = "",
        val thinkingLevelUsed: String = "",
        val statusCode: Int? = null,
        val promptTokens: Int = 0,
        val cachedTokens: Int = 0,
        val outputTokens: Int = 0,
        val latencyMs: Long = 0L,
        val isRateLimit: Boolean = false,
        val retryAfterMs: Long? = null,
        val sourceHeader: String = "",
        val mediaItems: List<com.example.gemini.protocol.GeminiMediaItem> = emptyList()
    )

    private data class AgenticLoopOutcome(
        val finalContent: String,
        val finalReasoning: String,
        val citations: List<GroundingCitation>,
        val patchedFilePaths: List<String> = emptyList(),
        val duskFileMarkers: List<String> = emptyList(),
        val switchNotice: String = "",
        val actualModelId: String = "",
        val invokedPlanCreateTool: Boolean = false,
        val finalModel: CatalogModel? = null,
        val finalAdapter: com.example.ai.ProviderAdapter? = null,
        val updatedSystemPrompt: String? = null
    )

    private fun buildStreamSystemPrompt(
        targetModel: CatalogModel,
        ctx: StreamPromptContext,
        includeVerbatimSourceInPrompt: Boolean = true
    ): String {
        val identityName = if (currentDeveloperMode) targetModel.displayName else "AIO ${currentAioTier.shortLabel}"
        val hasImageReference = ctx.attachments.any { it.bitmap != null } ||
            ctx.rawHistory.dropLast(1).any {
                it.role == "user" && (it.content.contains("attached image", true) ||
                    it.content.contains("reference", true) ||
                    it.content.contains("screenshot", true))
            }
        if (ctx.isCreationRequest || ctx.isPlanRun || ctx.isApprovedPlanRun) {
            val extraCtx = buildString {
                append(com.example.ai.RefusalDetector.DEVELOPER_STUDIO_PREAMBLE)
                if (hasImageReference || ctx.activeCreation != null) {
                    append("\nDESIGN & VISUAL REFERENCE LOCK: If the user supplied a reference screenshot/image or aesthetic specification earlier in this conversation (or you are updating `active_creation_source`), strictly preserve its color palette, surface hierarchy (light/dark), accent color, layout rhythm, typography, and real functional behavior across turns unless explicitly asked to change them. NEVER turn a dark/light editorial reference into generic cyan neon slop or a fake toy UI.")
                }
                if (ctx.steeringDirective.isNotBlank()) append("\n\n").append(ctx.steeringDirective)
                if (ctx.workspaceSystemPrompt.isNotBlank()) append("\n\nWorkspace Context:\n${ctx.workspaceSystemPrompt}")
                if (_customInstructions.value.isNotBlank()) append("\n\nUser Instructions:\n${_customInstructions.value}")
                if (_includeWorkspaceKnowledge.value && ctx.knowledgeContextSummary.isNotBlank()) {
                    append("\n\nPinned Workspace Knowledge:\n${ctx.knowledgeContextSummary}")
                }
            }
            return com.example.ai.PromptInjectionBuilder.buildCodingPrompt(
                model = targetModel,
                identityName = identityName,
                autoApproveEnabled = currentAutoApproveActions,
                activeSourceLabel = ctx.activeCreation?.title,
                activeSourceContent = if (includeVerbatimSourceInPrompt) ctx.activeCreation?.rawSource else null,
                pastedArtifacts = ctx.resolvedPastedArtifacts,
                stagedWorkflowInstruction = ctx.stagedWorkflowInstruction,
                toolManifest = com.example.engine.AioToolRegistry.buildUnifiedToolManifest(
                    caps = ctx.toolCaps,
                    compactForVoice = false,
                    includeDeviceActions = ctx.includeDeviceActionsInCoding,
                    profile = ctx.toolProfile
                ),
                creationCatalogSuffix = toolSchemaPromptSuffix(
                    compactForVoice = false,
                    includeCreationCatalog = true,
                    includeDeviceActions = false
                ),
                extraWorkspaceContext = extraCtx,
                activeMemorySliceXml = ctx.activeMemorySliceXml,
                hasCachedActiveTarget = ctx.hasCachedActiveTarget,
                planModeEnabled = ctx.isPlanRun,
                defaultStorageBackendLabel = currentDefaultStorageBackend.label,
                domainSkillsBlock = ctx.domainSkillsBlock,
                preferSingleRunnableOutput = ctx.preferSingleRunnableOutput,
                compactForWebSession = ctx.compactForWebSession,
                userMemoryBlock = ctx.userMemoryBlock,
                isApprovedPlanRun = ctx.isApprovedPlanRun,
                executionProfile = com.example.ai.ModelExecutionProfile.resolve(targetModel)
            )
        }

        if (ctx.isDeviceOrDiagTurn) {
            return buildString {
                append(com.example.ai.RefusalDetector.DEVELOPER_STUDIO_PREAMBLE)
                append("\n\nYou are AIO, a sharp, warm personal AI assistant on Android (running on $identityName).")
                append("\nEmit the matching ```aio-action {...}``` block when helpful; external or device actions will show a user confirmation card.")
                if (!ctx.liveDiagLine.isNullOrBlank()) {
                    append("\n\nLive Device Diagnostics Snapshot:\n${ctx.liveDiagLine}")
                    append("\nDiagnose root causes accurately and suggest `open_app_settings` or `open_play_store` when relevant.")
                }
                append(
                    com.example.engine.AioToolRegistry.buildUnifiedToolManifest(
                        caps = ctx.toolCaps,
                        compactForVoice = false,
                        includeDeviceActions = true,
                        profile = com.example.engine.AioToolProfile.RESEARCH_AND_MEDIA
                    )
                )
                if (ctx.userMemoryBlock.isNotBlank()) append("\n\n").append(ctx.userMemoryBlock)
                if (ctx.workspaceSystemPrompt.isNotBlank()) append("\n\nWorkspace Context:\n${ctx.workspaceSystemPrompt}")
                if (_customInstructions.value.isNotBlank()) append("\n\nUser Instructions:\n${_customInstructions.value}")
            }
        }

        val extraLightCtx = buildString {
            if (ctx.workspaceSystemPrompt.isNotBlank()) append("Workspace Context:\n").append(ctx.workspaceSystemPrompt)
            if (_customInstructions.value.isNotBlank()) {
                if (isNotEmpty()) append("\n\n")
                append("User Instructions:\n").append(_customInstructions.value)
            }
            if (ctx.turnIntent == com.example.engine.TurnIntent.MEDIA_GEN) {
                if (isNotEmpty()) append("\n\n")
                append(
                    com.example.engine.AioToolRegistry.buildUnifiedToolManifest(
                        caps = ctx.toolCaps,
                        compactForVoice = false,
                        includeDeviceActions = false,
                        profile = com.example.engine.AioToolProfile.RESEARCH_AND_MEDIA
                    )
                )
            }
        }
        return com.example.ai.PromptInjectionBuilder.buildLightweightPrompt(
            identityName = identityName,
            intent = ctx.turnIntent,
            userMemoryBlock = ctx.userMemoryBlock,
            extraContext = extraLightCtx
        )
    }

    private fun buildProgressiveReadingSections(
        targetModel: CatalogModel,
        attachments: List<ChatAttachment>,
        activeCreation: ActiveCreationSource?,
        latestUserMsg: String
    ): List<TextSection> {
        val chunkSize = ProgressiveContextReader.sectionSizeChars(targetModel)
        val out = mutableListOf<TextSection>()
        attachments.forEach { att ->
            val txt = att.textSnippet
            if (!txt.isNullOrBlank() && txt.length >= 600 && !txt.startsWith("<document ")) {
                out += ProgressiveContextReader.splitIntoLogicalSections(txt, att.name, chunkSize)
            }
        }
        if (activeCreation != null) {
            val fileName = "${activeCreation.title.lowercase().replace(Regex("[^a-z0-9]+"), "_").take(24).ifBlank { "creation" }}.${activeCreation.language}"
            out += ProgressiveContextReader.splitIntoLogicalSections(activeCreation.rawSource, fileName, chunkSize)
        }
        if (latestUserMsg.length > chunkSize + 400) {
            out += ProgressiveContextReader.splitIntoLogicalSections(latestUserMsg, "prompt.txt", chunkSize)
        }
        return out
    }

    private fun isTrivialOrPunctuationOnly(text: String, toolCalls: List<StructuredToolCall>): Boolean {
        if (toolCalls.isNotEmpty()) return false
        val t = text.trim()
        return t.isEmpty() || (t.length <= 3 && t.none { it.isLetterOrDigit() })
    }

    private suspend fun runSingleStreamPass(
        turns: List<ChatTurn>,
        passAttachments: List<ChatAttachment>,
        targetModel: CatalogModel,
        targetAdapter: com.example.ai.ProviderAdapter,
        targetSystemPrompt: String,
        effectiveHighThinking: Boolean,
        toolsSchemaString: String?,
        isCreationRequest: Boolean,
        reasoningAcc: StringBuilder,
        streamToUi: Boolean = true,
        allowTools: Boolean = true,
        allowAutoFallback: Boolean = false,
        convId: String = "",
        isExplicitPlanMode: Boolean = false
    ): StreamPassResult {
        val passContent = StringBuilder()
        val passReason = StringBuilder()
        var doneText = ""
        var doneReason = ""
        var doneCites: List<GroundingCitation> = emptyList()
        var doneToolCalls: List<StructuredToolCall> = emptyList()
        var doneReasoningBlocks: List<com.example.ai.ReasoningBlock> = emptyList()
        var doneStopReason = ""
        var doneMediaItems: List<com.example.gemini.protocol.GeminiMediaItem> = emptyList()
        var errMsg: String? = null
        var errKind = com.example.ai.ProviderErrorKind.NONE
        var actualModelId = targetModel.id
        var actualProviderId = targetModel.providerId.id
        var routePath = ""
        var thinkingLevelUsed = ""
        var statusCode: Int? = null
        var promptTokens = 0
        var cachedTokens = 0
        var outputTokens = 0
        var latencyMs = 0L
        var isRateLimit = false
        var retryAfterMs: Long? = null
        var sourceHeader = ""
        val passStartMs = System.currentTimeMillis()
        val stallLimitMs = if (effectiveHighThinking) 100_000L else com.example.engine.ToolLoopWatchdog.DEFAULT_STREAM_STALL_TIMEOUT_MS
        val watchdog = com.example.engine.ToolLoopWatchdog(streamStallTimeoutMs = stallLimitMs)
        watchdog.markStreamActivity()
        try {
            com.example.ai.ProviderRequestQueue.withProviderLock(targetModel.providerId) {
                coroutineScope {
                    val collectorJob = launch {
                        targetAdapter.streamChat(
                            NormalizedChatRequest(
                                model = targetModel,
                                messages = turns,
                                systemPrompt = targetSystemPrompt,
                                attachments = passAttachments,
                                enableSearchGrounding = _searchGroundingEnabled.value,
                                enableHighThinking = effectiveHighThinking,
                                allowPaidFallback = false,
                                allowAutoFallback = allowAutoFallback,
                                taskIntent = if (isExplicitPlanMode) "plan" else if (isCreationRequest) "coding" else "chat",
                                conversationId = convId,
                                toolsSchemaJson = if (allowTools) toolsSchemaString else null,
                                isExplicitPlanMode = isExplicitPlanMode
                            )
                        ).collect { event ->
                            when (event) {
                                is NormalizedStreamEvent.Status -> {
                                    // Status heartbeats update UI without resetting the stall watchdog
                                    if (streamToUi && event.message.isNotBlank()) {
                                        _activeToolStatus.value = event.message
                                    }
                                }
                                is NormalizedStreamEvent.Delta -> {
                                    watchdog.markStreamActivity()
                                    val hasTextUpdate = event.fullTextSnapshot != null || event.textDelta.isNotEmpty()
                                    if (hasTextUpdate) {
                                        if (event.fullTextSnapshot != null) {
                                            passContent.setLength(0)
                                            passContent.append(event.fullTextSnapshot)
                                        } else {
                                            passContent.append(event.textDelta)
                                        }
                                        if (streamToUi) {
                                            val rawSoFar = passContent.toString()
                                            val sanitized = com.example.engine.AioToolRegistry.StreamSanitizer.sanitizeForDisplay(rawSoFar)
                                            _streamingContent.value = sanitized
                                            if (sanitized.isNotBlank() && !sanitized.trimStart().startsWith("<tool_call")) {
                                                _streamingSegments.value = turnTimelineBuilder.updateStreamingProse(sanitized)
                                            }
                                            val hint = com.example.engine.AioToolRegistry.StreamSanitizer.detectStreamingActivityHint(rawSoFar)
                                            if (hint != null) _activeToolStatus.value = hint
                                            if (isCreationRequest && isExplicitPlanMode) {
                                                val parsedRoadmap = com.example.ai.PromptInjectionBuilder.extractRoadmapSteps(rawSoFar)
                                                val currentRm = _roadmapState.value ?: com.example.ai.AgenticRoadmapState()
                                                if (parsedRoadmap.isNotEmpty() && currentRm.steps != parsedRoadmap) {
                                                    val preservedCompleted = currentRm.milestones.count {
                                                        it.status == com.example.ai.MilestoneStatus.COMPLETED
                                                    }.coerceIn(0, parsedRoadmap.lastIndex)
                                                    val rebuiltMilestones = parsedRoadmap.mapIndexed { idx, lbl ->
                                                        val st = when {
                                                            idx < preservedCompleted -> com.example.ai.MilestoneStatus.COMPLETED
                                                            idx == preservedCompleted -> com.example.ai.MilestoneStatus.IN_PROGRESS
                                                            else -> com.example.ai.MilestoneStatus.PENDING
                                                        }
                                                        com.example.ai.RoadmapMilestone("ms_${idx + 1}", lbl, st)
                                                    }
                                                    _roadmapState.value = currentRm.copy(
                                                        phase = if (preservedCompleted == 0) com.example.ai.AgenticPhase.PLAN else currentRm.phase,
                                                        progressPercent = maxOf(currentRm.progressPercent, 18),
                                                        focusingOnStep = rebuiltMilestones[preservedCompleted].label,
                                                        steps = parsedRoadmap,
                                                        activeStepIndex = preservedCompleted,
                                                        milestones = rebuiltMilestones
                                                    )
                                                }
                                                val hasCodeFence = rawSoFar.contains("```aio", ignoreCase = true) ||
                                                    rawSoFar.contains("```html", ignoreCase = true) ||
                                                    rawSoFar.contains("<!doctype", ignoreCase = true)
                                                if (hasCodeFence && !currentRm.isPlanMode) {
                                                    val cur = _roadmapState.value ?: currentRm
                                                    val msList = cur.milestones.ifEmpty {
                                                        com.example.ai.PromptInjectionBuilder.defaultMilestones(cur.isRevision)
                                                    }
                                                    val hasCompletedPlan = msList.firstOrNull()?.status == com.example.ai.MilestoneStatus.COMPLETED
                                                    if (!hasCompletedPlan && msList.size > 1) {
                                                        val updated = msList.mapIndexed { idx, m ->
                                                            when {
                                                                idx == 0 -> m.copy(status = com.example.ai.MilestoneStatus.COMPLETED)
                                                                idx == 1 -> m.copy(status = com.example.ai.MilestoneStatus.IN_PROGRESS)
                                                                else -> m.copy(status = com.example.ai.MilestoneStatus.PENDING)
                                                            }
                                                        }
                                                        val dynamicPct = (35 + (rawSoFar.length / 550)).coerceIn(35, 84)
                                                        _roadmapState.value = cur.copy(
                                                            phase = com.example.ai.AgenticPhase.BUILD,
                                                            progressPercent = maxOf(cur.progressPercent, dynamicPct),
                                                            focusingOnStep = updated[1].label,
                                                            steps = updated.map { it.label },
                                                            activeStepIndex = 1,
                                                            milestones = updated
                                                        )
                                                    } else {
                                                        val dynamicPct = (35 + (rawSoFar.length / 550)).coerceIn(35, 84)
                                                        _roadmapState.value = cur.copy(
                                                            phase = com.example.ai.AgenticPhase.BUILD,
                                                            progressPercent = maxOf(cur.progressPercent, dynamicPct)
                                                        )
                                                    }
                                                }
                                            }
                                            if (passReason.isEmpty()) {
                                                val leaked = com.example.engine.AioToolRegistry.StreamSanitizer.extractLeakedThinking(rawSoFar)
                                                if (leaked.isNotBlank()) _streamingReasoning.value = leaked
                                            }
                                        }
                                    }
                                    if (event.reasoningDelta.isNotEmpty()) {
                                        passReason.append(event.reasoningDelta)
                                        if (streamToUi) {
                                            reasoningAcc.append(event.reasoningDelta)
                                            _streamingReasoning.value = reasoningAcc.toString()
                                            _streamingSegments.value = turnTimelineBuilder.recordThinking(passReason.toString())
                                            if (isCreationRequest && isExplicitPlanMode) {
                                                val curRm = _roadmapState.value
                                                if (curRm != null && curRm.phase == com.example.ai.AgenticPhase.PLAN && curRm.progressPercent < 20) {
                                                    _roadmapState.value = curRm.copy(
                                                        progressPercent = 18
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                                is NormalizedStreamEvent.Completed -> {
                                    watchdog.markStreamActivity()
                                    doneText = event.fullText.ifBlank { passContent.toString() }
                                    doneReason = event.reasoningTrace.ifBlank { passReason.toString() }.trim()
                                    doneCites = event.citations
                                    doneToolCalls = event.toolCalls
                                    doneReasoningBlocks = event.reasoningBlocks
                                    doneStopReason = event.stopReason
                                    if (event.mediaItems.isNotEmpty()) doneMediaItems = event.mediaItems
                                    if (event.actualModelId.isNotBlank()) actualModelId = event.actualModelId
                                    if (event.providerId.isNotBlank()) actualProviderId = event.providerId
                                    if (event.routePath.isNotBlank()) routePath = event.routePath
                                    if (event.thinkingLevelUsed.isNotBlank()) thinkingLevelUsed = event.thinkingLevelUsed
                                    if (event.statusCode > 0) statusCode = event.statusCode
                                    promptTokens = event.promptTokens
                                    cachedTokens = event.cachedTokens
                                    outputTokens = event.outputTokens
                                    if (event.latencyMs > 0L) latencyMs = event.latencyMs
                                }
                                is NormalizedStreamEvent.Error -> {
                                    watchdog.markStreamActivity()
                                    errMsg = event.message
                                    errKind = if (event.isTimeout) com.example.ai.ProviderErrorKind.TIMEOUT else event.errorKind
                                    if (event.statusCode > 0) statusCode = event.statusCode
                                    isRateLimit = event.errorKind == com.example.ai.ProviderErrorKind.RATE_LIMIT ||
                                        event.isRateLimit || event.statusCode == 429
                                    retryAfterMs = event.retryAfterMs ?: retryAfterMs
                                    if (event.sourceHeader.isNotBlank()) sourceHeader = event.sourceHeader
                                    if (event.routePath.isNotBlank()) routePath = event.routePath
                                    if (event.thinkingLevelUsed.isNotBlank()) thinkingLevelUsed = event.thinkingLevelUsed
                                }
                            }
                        }
                    }
                    val stallTickerJob = launch {
                        while (collectorJob.isActive) {
                            delay(4_000L)
                            if (watchdog.isStreamStalled()) {
                                errMsg = "Stream stalled for ${stallLimitMs / 1000L}s — auto-recovering"
                                errKind = com.example.ai.ProviderErrorKind.TIMEOUT
                                collectorJob.cancel()
                                break
                            }
                        }
                    }
                    collectorJob.join()
                    stallTickerJob.cancel()
                }
            }
        } catch (ce: CancellationException) {
            if (errMsg == null) throw ce
        }
        if (latencyMs <= 0L) latencyMs = (System.currentTimeMillis() - passStartMs).coerceAtLeast(1L)
        val resolvedText = doneText.ifBlank { passContent.toString() }
        val leakedThinking = com.example.engine.AioToolRegistry.StreamSanitizer.extractLeakedThinking(resolvedText)
        val resolvedReason = doneReason.ifBlank { passReason.toString() }.ifBlank { leakedThinking }.trim()
        val safeText = if (isTrivialOrPunctuationOnly(resolvedText, doneToolCalls)) "" else resolvedText
        val finalError = if (safeText.isBlank() && doneToolCalls.isEmpty() && errMsg == null) {
            "${targetModel.displayName} returned an empty or incomplete reply."
        } else errMsg
        val resolvedErrKind = if (finalError != null && errKind == com.example.ai.ProviderErrorKind.NONE) {
            com.example.ai.ProviderErrorKind.UNKNOWN
        } else errKind
        val diagEntity = com.example.data.local.ModelCallDiagnosticEntity(
            id = "diag_${UUID.randomUUID().toString().take(10)}",
            conversationId = convId.ifBlank { _activeConversationId.value.orEmpty() },
            requestedProviderId = targetModel.providerId.id,
            requestedModelId = targetModel.id,
            actualProviderId = actualProviderId,
            actualModelId = actualModelId,
            routePath = routePath,
            thinkingLevel = thinkingLevelUsed,
            statusCode = statusCode ?: if (finalError == null) 200 else 500,
            promptTokens = promptTokens,
            cachedTokens = cachedTokens,
            outputTokens = outputTokens,
            latencyMs = latencyMs,
            success = finalError == null && (safeText.isNotBlank() || doneToolCalls.isNotEmpty()),
            errorSummary = finalError.orEmpty().take(240),
            createdAtMillis = System.currentTimeMillis()
        )
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val dao = container.database.modelCallDiagnosticDao()
                dao.insert(diagEntity)
                dao.pruneOlderThan(200)
            }
        }
        return StreamPassResult(
            text = safeText,
            reasoning = resolvedReason,
            citations = doneCites,
            error = finalError,
            errorKind = resolvedErrKind,
            stopReason = doneStopReason,
            toolCalls = doneToolCalls,
            reasoningBlocks = doneReasoningBlocks,
            actualModelId = actualModelId,
            providerId = actualProviderId,
            routePath = routePath,
            thinkingLevelUsed = thinkingLevelUsed,
            statusCode = statusCode,
            promptTokens = promptTokens,
            cachedTokens = cachedTokens,
            outputTokens = outputTokens,
            latencyMs = latencyMs,
            isRateLimit = isRateLimit,
            retryAfterMs = retryAfterMs,
            sourceHeader = sourceHeader,
            mediaItems = doneMediaItems
        )
    }

    private fun appendTimelineStep(reasoningAcc: StringBuilder, stepText: String) {
        val clean = stepText.trim().take(72)
        if (clean.isBlank()) return
        val heading = "**$clean**"
        if (!reasoningAcc.toString().contains(heading)) {
            if (reasoningAcc.isNotEmpty() && !reasoningAcc.endsWith("\n")) reasoningAcc.append('\n')
            reasoningAcc.append(heading).append('\n')
            _streamingReasoning.value = reasoningAcc.toString().trim()
        }
    }

    private fun normalizedToolSignature(call: com.example.engine.AioToolInvocation): String {
        if (call.toolName == "read_local_source") {
            val obj = runCatching { JSONObject(call.rawJson) }.getOrNull()
            val target = obj?.optString("target")?.trim()?.lowercase().orEmpty()
            val artId = obj?.optString("artifact_id")?.trim().orEmpty()
            val startLine = obj?.optInt("start_line", 1) ?: 1
            val endLine = obj?.optInt("end_line", startLine + 119) ?: (startLine + 119)
            return "read_local_source:$target:$artId:$startLine:$endLine"
        }
        if (call.toolName == "read_file") {
            val obj = runCatching { JSONObject(call.rawJson) }.getOrNull()
            val path = obj?.optString("path")?.trim()?.lowercase().orEmpty()
            val knownHash = obj?.optString("known_hash")?.trim()?.lowercase().orEmpty()
            val startLine = if (obj?.has("start_line") == true) obj.optInt("start_line", -1) else -1
            val endLine = if (obj?.has("end_line") == true) obj.optInt("end_line", -1) else -1
            val symbol = obj?.optString("symbol")?.trim()?.lowercase().orEmpty()
            return "read_file:$path:$knownHash:$startLine:$endLine:$symbol"
        }
        return "${call.toolName}:${call.rawJson}"
    }

    private fun advanceRoadmapSequential(
        stepLabel: String,
        isCompletionStep: Boolean = false,
        failed: Boolean = false
    ) {
        val cur = _roadmapState.value ?: return
        val base = cur.milestones.ifEmpty {
            com.example.ai.PromptInjectionBuilder.defaultMilestones(cur.isRevision)
        }
        if (base.isEmpty()) return
        if (isCompletionStep) {
            val completedAll = base.mapIndexed { idx, m ->
                val st = if (failed && idx == base.lastIndex) {
                    com.example.ai.MilestoneStatus.FAILED
                } else {
                    com.example.ai.MilestoneStatus.COMPLETED
                }
                m.copy(status = st)
            }
            _roadmapState.value = cur.copy(
                phase = com.example.ai.AgenticPhase.CHECK,
                progressPercent = if (failed) 95 else 100,
                focusingOnStep = stepLabel,
                activeStepIndex = base.lastIndex,
                milestones = completedAll,
                steps = completedAll.map { it.label }
            )
            return
        }

        val curActive = base.indexOfFirst { it.status == com.example.ai.MilestoneStatus.IN_PROGRESS }
            .takeIf { it >= 0 }
            ?: cur.activeStepIndex.coerceIn(0, base.lastIndex)
        val buildLimitIdx = (base.lastIndex - 1).coerceAtLeast(0)
        val nextActive = (curActive + 1).coerceAtMost(buildLimitIdx)
        val updated = base.mapIndexed { idx, m ->
            when {
                idx < nextActive -> m.copy(status = com.example.ai.MilestoneStatus.COMPLETED)
                idx == nextActive -> m.copy(status = com.example.ai.MilestoneStatus.IN_PROGRESS)
                else -> m.copy(status = com.example.ai.MilestoneStatus.PENDING)
            }
        }
        val pct = (20 + ((nextActive + 1) * 62 / base.size.coerceAtLeast(1))).coerceIn(20, 88)
        _roadmapState.value = cur.copy(
            phase = if (nextActive == 0) com.example.ai.AgenticPhase.PLAN else com.example.ai.AgenticPhase.BUILD,
            progressPercent = maxOf(cur.progressPercent, pct),
            focusingOnStep = stepLabel.ifBlank { updated[nextActive].label },
            activeStepIndex = nextActive,
            milestones = updated,
            steps = updated.map { it.label }
        )
    }

    private fun buildBoundedLoopHistory(
        turns: List<ChatTurn>,
        maxTailTurns: Int = 8,
        maxTotalChars: Int = 24_000
    ): MutableList<ChatTurn> {
        if (turns.size <= maxTailTurns && turns.sumOf { it.content.length } <= maxTotalChars) {
            return turns.toMutableList()
        }
        val anchorTurn = turns.firstOrNull { it.role == "user" }
            ?.let { it.copy(content = it.content.take(3_200)) }
        val tail = turns.takeLast(maxTailTurns)
        val combined = mutableListOf<ChatTurn>()
        if (anchorTurn != null && tail.firstOrNull() != anchorTurn) {
            combined.add(anchorTurn)
            if (tail.firstOrNull()?.role == "user") {
                combined.add(ChatTurn("assistant", "Continuing with your request."))
            }
        }
        combined.addAll(tail)
        while (combined.size > 2 && combined.sumOf { it.content.length } > maxTotalChars) {
            val dropIdx = if (anchorTurn != null && combined.firstOrNull() == anchorTurn) 2 else 0
            if (dropIdx >= combined.lastIndex) break
            combined.removeAt(dropIdx)
        }
        return combined
    }

    private fun trimToolOutputsPreservingOrder(outputs: List<String>, maxChars: Int): String {
        val raw = outputs.joinToString("\n\n")
        if (raw.length <= maxChars || outputs.isEmpty()) return raw
        val isCritical = outputs.map { out ->
            out.contains("ERROR", ignoreCase = true) ||
                out.contains("FAIL", ignoreCase = true) ||
                out.contains("DUSK_CHECK", ignoreCase = true) ||
                out.contains("GUARD_REJECTED", ignoreCase = true) ||
                out.contains("TOOLS_DEFERRED", ignoreCase = true)
        }
        val selected = arrayOfNulls<String>(outputs.size)
        var used = 0
        for (i in outputs.indices) {
            if (isCritical[i]) {
                val snippet = outputs[i].take((maxChars / 2).coerceAtLeast(1_500))
                if (used + snippet.length + 2 <= maxChars) {
                    selected[i] = snippet
                    used += snippet.length + 2
                }
            }
        }
        for (i in outputs.indices.reversed()) {
            if (selected[i] != null) continue
            val rem = (maxChars - used - 64).coerceAtLeast(0)
            if (rem <= 120) break
            val chunk = outputs[i].let { if (it.length <= rem) it else it.take(rem) + "\n…[trimmed]" }
            selected[i] = chunk
            used += chunk.length + 2
        }
        return selected.filterNotNull().joinToString("\n\n")
    }

    private suspend fun runAgenticToolLoop(
        convId: String,
        projectId: String,
        preparedAssistantMsgId: String,
        initialContent: String,
        initialReasoning: String,
        initialCitations: List<GroundingCitation>,
        initialToolCalls: List<StructuredToolCall>,
        initialReasoningBlocks: List<com.example.ai.ReasoningBlock> = emptyList(),
        requestTurns: List<ChatTurn>,
        activeModel: CatalogModel,
        activeAdapter: com.example.ai.ProviderAdapter,
        systemPrompt: String,
        effectiveHighThinking: Boolean,
        toolsSchemaString: String?,
        isCreationRequest: Boolean,
        isPlanRun: Boolean = false,
        isApprovedPlanRun: Boolean = false,
        reasoningAcc: StringBuilder,
        accumulatedToolConfirmations: MutableList<com.example.engine.AioToolInvocation>,
        allowAutoFallback: Boolean = true,
        catalog: List<CatalogModel> = emptyList(),
        triedModelKeys: MutableSet<String> = mutableSetOf("${activeModel.providerId.id}:${activeModel.id}"),
        turnCheckpointId: String = "",
        rebuildSystemPrompt: ((CatalogModel) -> String)? = null
    ): AgenticLoopOutcome {
        var finalContent = initialContent
        var finalReasoning = initialReasoning
        var citations = initialCitations
        var activeToolCalls = initialToolCalls
        var currentReasoningBlocks = initialReasoningBlocks
        var currentLoopModel = activeModel
        var currentLoopAdapter = activeAdapter
        var currentLoopSystemPrompt = systemPrompt
        var loopSwitchNotice = ""

        val executedToolSignatures = hashSetOf<String>()
        val readLocalSourceSignatures = hashSetOf<String>()
        val patchedFilePaths = linkedSetOf<String>()
        val duskFileMarkers = linkedSetOf<String>()
        val duskFileMarkerRegex = Regex("""\[\[(?:DUSK_FILE|AIO_ATTACH):[^\]]+\]\]""")
        val generatedMediaPaths = mutableListOf<String>()
        val generatedAudioPaths = mutableListOf<String>()
        var invokedPlanCreateTool = false
        val mediaOnlyToolNames = setOf(
            "generate_image", "create_image", "image_generation",
            "generate_voice_audio", "text_to_speech", "synthesize_voice",
            "generate_music_track", "compose_song", "create_song", "generate_song"
        )
        val loopTurns = buildBoundedLoopHistory(requestTurns)
        var lastToolOutputsForFallback: List<String> = emptyList()
        var lastAllMediaOnly = false
        val maxToolsBudget = if (isCreationRequest || isApprovedPlanRun) {
            com.example.engine.ToolLoopWatchdog.DEFAULT_MAX_TOOL_CALLS_BUILD
        } else {
            com.example.engine.ToolLoopWatchdog.DEFAULT_MAX_TOOL_CALLS_CHAT
        }
        val watchdog = com.example.engine.ToolLoopWatchdog(
            maxToolCallsPerTurn = maxToolsBudget,
            maxIdenticalCalls = com.example.engine.ToolLoopWatchdog.DEFAULT_MAX_IDENTICAL_CALLS,
            maxZeroProgressRounds = com.example.engine.ToolLoopWatchdog.DEFAULT_MAX_ZERO_PROGRESS_ROUNDS
        )
        var watchdogAbortMessage: String? = null
        val agentRunId = "run_${preparedAssistantMsgId.removePrefix("msg_")}"
        val eventCoordinator = container.agentEventCoordinator
        var agentRunStarted = false
        var fgBuildServiceStarted = false
        var agentStepCounter = 0
        fun ensureBuildForegroundStarted(statusLabel: String) {
            if (!fgBuildServiceStarted) {
                fgBuildServiceStarted = true
                com.example.gemini.android.GeminiForegroundTurnService.startBuildLoop(
                    context = container.appContext,
                    buildId = agentRunId,
                    conversationId = convId,
                    status = statusLabel
                )
            }
        }
        suspend fun ensureAgentRunStarted() {
            if (!agentRunStarted) {
                agentRunStarted = true
                if (isCreationRequest || isApprovedPlanRun) {
                    ensureBuildForegroundStarted("Building project…")
                }
                runCatching {
                    eventCoordinator.startRun(
                        runId = agentRunId,
                        conversationId = convId,
                        projectId = projectId,
                        prompt = requestTurns.lastOrNull { it.role == "user" }?.content.orEmpty().take(2_000)
                    )
                }
                if (initialReasoning.isNotBlank()) {
                    runCatching {
                        eventCoordinator.emit(
                            com.example.engine.AgentEvent.ThinkingDelta(
                                runId = agentRunId,
                                projectId = projectId,
                                conversationId = convId,
                                delta = initialReasoning.trim().take(2_000)
                            )
                        )
                    }
                }
            }
        }
        suspend fun emitAgentEventSafe(event: com.example.engine.AgentEvent) {
            ensureAgentRunStarted()
            runCatching { eventCoordinator.emit(event) }
        }

        val maxAgenticRounds = 25
        var toolRound = 0
        var intentPromiseRecoveryCount = 0
        var toolCallPending = true
        val intentPromiseRegex = Regex(
            """(?i)\b(?:i(?:'ll|\s+will|\s+am\s+going\s+to|'m\s+going\s+to)|let\s+me|now\s+i(?:'ll|\s+will)|next,?\s+i(?:'ll|\s+will)|going\s+to)\s+(?:build|create|write|implement|generate|make|code|design|craft|patch|update|add|animate|render)\b"""
        )
        val latestUserPromptForLoop = requestTurns.lastOrNull { it.role == "user" }?.content.orEmpty()
        try {
            if (isCreationRequest || isApprovedPlanRun) {
                ensureBuildForegroundStarted("Starting project build…")
            }
            while (toolCallPending && toolRound < maxAgenticRounds) {
                val roundInvocations = com.example.engine.AioToolRegistry.extractAllToolInvocations(
                    markdown = finalContent,
                    nativeToolCalls = activeToolCalls
                )
                if (roundInvocations.isNotEmpty()) {
                    val activityLabel = com.example.engine.ToolActivityFormatter.labelForTool(roundInvocations.first().toolName).active
                    ensureBuildForegroundStarted(activityLabel)
                    com.example.gemini.android.GeminiForegroundTurnService.updateBuildLoop(
                        context = container.appContext,
                        buildId = agentRunId,
                        status = activityLabel
                    )
                }

            // 5a. Dispatch <offload_codespace> / offload_codespace immediately when emitted
            val offloadCall = roundInvocations.firstOrNull {
                it.category == com.example.engine.ToolCategory.OFFLOAD &&
                    executedToolSignatures.add("${it.toolName}:${it.rawJson}")
            }
            if (offloadCall != null) {
                val wd = watchdog.recordToolCall(offloadCall.toolName, offloadCall.rawJson)
                if (!wd.allowed) {
                    watchdogAbortMessage = wd.abortReason
                    toolCallPending = false
                    break
                }
                appendTimelineStep(reasoningAcc, offloadCall.title)
                _activeToolStatus.value = "Starting cloud workspace"
                val offloadRes = toolExecutor.executeOffloadTool(
                    invocation = offloadCall,
                    conversationId = convId,
                    messageId = preparedAssistantMsgId,
                    providerId = activeModel.providerId.id,
                    modelId = activeModel.id
                )
                _activeToolStatus.value = null
                finalContent = com.example.engine.AioToolRegistry.StreamSanitizer.sanitizeForDisplay(finalContent)
                if (offloadRes.offloadedTask != null) {
                    val t = offloadRes.offloadedTask
                    val csNote = if (t.codespaceName.isNotBlank()) " (Codespace `${t.codespaceName}` active)" else ""
                    val notice = "**Autonomous Cloud Workspace Active**\nQueued `${t.title}` in private repo `${t.repoFullName}` via ${t.runnerMode.label}$csNote. " +
                        "Live reasoning status, step progress, Playwright verification screenshots, and the finished artifact sync automatically below — even if your phone locks or loses connection."
                    finalContent = if (finalContent.isBlank()) notice else "$finalContent\n\n$notice"
                } else if (!offloadRes.success) {
                    finalContent = if (finalContent.isBlank()) {
                        offloadRes.summary
                    } else {
                        "$finalContent\n\n> **Cloud Offload Notice:** ${offloadRes.summary}"
                    }
                }
                _streamingContent.value = finalContent
            }

            // 5b. Collect READ calls + WRITE_OR_EXTERNAL calls without mutating deduplication sets inside filter()
            val pendingReadCalls = roundInvocations.filter { call ->
                val sig = "${call.toolName}:${call.rawJson}"
                val isReadDedupe = call.toolName == "read_local_source" || call.toolName == "read_file"
                call.category == com.example.engine.ToolCategory.READ &&
                    sig !in executedToolSignatures &&
                    (!isReadDedupe || normalizedToolSignature(call) !in readLocalSourceSignatures)
            }
            val readCalls = pendingReadCalls.take(12)
            readCalls.forEach { call ->
                executedToolSignatures.add("${call.toolName}:${call.rawJson}")
                if (call.toolName == "read_local_source" || call.toolName == "read_file") {
                    readLocalSourceSignatures.add(normalizedToolSignature(call))
                }
            }

            val pendingWriteCalls = roundInvocations.filter { call ->
                call.category == com.example.engine.ToolCategory.WRITE_OR_EXTERNAL &&
                    "${call.toolName}:${call.rawJson}" !in executedToolSignatures
            }
            val writeCalls = pendingWriteCalls.take(12)
            val deferredWritesCount = (pendingWriteCalls.size - writeCalls.size).coerceAtLeast(0)
            writeCalls.forEach { call ->
                executedToolSignatures.add("${call.toolName}:${call.rawJson}")
            }

            if (readCalls.isEmpty() && writeCalls.isEmpty()) {
                val strippedNow = com.example.engine.AioToolRegistry.stripAllToolAndDraftMarkup(finalContent).trim()
                val hasDeliveredCreation = com.example.engine.CreationLibraryHelper.extractCreationsFromMarkdown(strippedNow).isNotEmpty()
                val hasDeliveredWork = hasDeliveredCreation ||
                    patchedFilePaths.isNotEmpty() ||
                    duskFileMarkers.isNotEmpty() ||
                    generatedMediaPaths.isNotEmpty() ||
                    generatedAudioPaths.isNotEmpty()
                val isIntentStall = intentPromiseRecoveryCount == 0 &&
                    isCreationRequest &&
                    !hasDeliveredWork &&
                    !strippedNow.contains("```") &&
                    strippedNow.length in 15..1200 &&
                    intentPromiseRegex.containsMatchIn(strippedNow)
                if (isIntentStall) {
                    intentPromiseRecoveryCount++
                    val singleShotRecovery = com.example.engine.WorkModeResolver.prefersSingleShotCreation(latestUserPromptForLoop) &&
                        patchedFilePaths.isEmpty() &&
                        duskFileMarkers.isEmpty()
                    appendTimelineStep(reasoningAcc, "Delivering creation now")
                    _activeToolStatus.value = "Delivering creation now"
                    _streamingSegments.value = turnTimelineBuilder.recordPivot("Delivering creation now")
                    loopTurns += ChatTurn("assistant", strippedNow.take(1_200))
                    val nudge = if (singleShotRecovery) {
                        "Stop narrating next steps and deliver the complete, runnable artifact right now as ONE self-contained ```html or ```aio block (use pure Canvas 2D for custom narrative/character animation or window.Muse for living-ink graphic/kinetic-type loops — never invent APIs or ask the user to copy HTML). No project folder, no plan block, no placeholders."
                    } else {
                        "Stop narrating next steps and execute immediately — either emit the required tool calls (`write_file` / `apply_patch`) or deliver the complete runnable ```html/```aio creation now."
                    }
                    loopTurns += ChatTurn("user", nudge)
                    val recovered = runSingleStreamPass(
                        turns = loopTurns,
                        passAttachments = emptyList(),
                        targetModel = currentLoopModel,
                        targetAdapter = currentLoopAdapter,
                        targetSystemPrompt = currentLoopSystemPrompt,
                        effectiveHighThinking = effectiveHighThinking,
                        toolsSchemaString = toolsSchemaString,
                        isCreationRequest = isCreationRequest,
                        reasoningAcc = reasoningAcc,
                        streamToUi = true,
                        allowTools = !singleShotRecovery,
                        allowAutoFallback = allowAutoFallback,
                        convId = convId,
                        isExplicitPlanMode = isPlanRun
                    )
                    _activeToolStatus.value = null
                    citations = mergeCitations(citations, recovered.citations)
                    if (recovered.reasoning.isNotBlank() && !reasoningAcc.toString().contains(recovered.reasoning.take(40))) {
                        if (reasoningAcc.isNotEmpty() && !reasoningAcc.endsWith("\n")) reasoningAcc.append('\n')
                        reasoningAcc.append(recovered.reasoning.trim())
                        _streamingReasoning.value = reasoningAcc.toString().trim()
                    }
                    if (recovered.text.isNotBlank() || recovered.toolCalls.isNotEmpty()) {
                        finalContent = recovered.text
                        activeToolCalls = recovered.toolCalls
                        currentReasoningBlocks = recovered.reasoningBlocks
                        if (!singleShotRecovery && recovered.toolCalls.isNotEmpty()) {
                            toolRound++
                            continue
                        }
                    }
                }
                toolCallPending = false
                break
            }

            val toolOutputs = mutableListOf<String>()
            val roundStructuredCalls = mutableListOf<StructuredToolCall>()
            val roundToolResultParts = mutableListOf<com.example.ai.ToolResultPart>()
            var roundHasSyntaxError = false
            val combinedMediaCheckCalls = readCalls + writeCalls
            lastAllMediaOnly = combinedMediaCheckCalls.isNotEmpty() &&
                combinedMediaCheckCalls.all { it.toolName in mediaOnlyToolNames }

            fun recordRoundWirePair(
                call: com.example.engine.AioToolInvocation,
                outputText: String,
                isError: Boolean
            ) {
                val matchedNative = activeToolCalls.firstOrNull {
                    it.id.isNotBlank() && it.id == call.id
                } ?: activeToolCalls.firstOrNull {
                    it.name == call.toolName && it.argumentsJson == call.rawJson
                } ?: activeToolCalls.firstOrNull {
                    it.name == call.toolName && roundStructuredCalls.none { added -> added.id == it.id }
                }
                val resolvedId = matchedNative?.id?.takeIf { it.isNotBlank() }
                    ?: call.id.ifBlank { "call_${toolRound}_${roundStructuredCalls.size}" }
                roundStructuredCalls += StructuredToolCall(
                    id = resolvedId,
                    name = call.toolName,
                    argumentsJson = matchedNative?.argumentsJson?.takeIf { it.isNotBlank() } ?: call.rawJson.ifBlank { "{}" },
                    thoughtSignature = matchedNative?.thoughtSignature
                )
                roundToolResultParts += com.example.ai.ToolResultPart(
                    toolCallId = resolvedId,
                    name = call.toolName,
                    content = outputText.ifBlank { if (isError) "Tool error" else "OK" }.take(12_000),
                    isError = isError
                )
            }

            suspend fun recordExecutedToolOutcome(
                call: com.example.engine.AioToolInvocation,
                stepTitle: String,
                targetPathArg: String,
                durationMs: Long,
                res: com.example.engine.ToolExecResult
            ) {
                val resPaths = (listOfNotNull(res.patchedFilePath) + res.patchedFilePaths)
                    .map { it.trim() }
                    .filter { it.isNotBlank() }
                    .distinct()
                if (resPaths.isNotEmpty()) {
                    for (path in resPaths) {
                        if (path !in patchedFilePaths) patchedFilePaths += path
                        if (turnCheckpointId.isNotBlank()) {
                            runCatching {
                                container.jamCheckpointCoordinator.recordModifiedFile(projectId, turnCheckpointId, path)
                            }
                        }
                        val patchedLower = path.lowercase()
                        readLocalSourceSignatures.removeAll { it.startsWith("read_file:$patchedLower:") }
                        emitAgentEventSafe(
                            com.example.engine.AgentEvent.FileChanged(
                                runId = agentRunId,
                                projectId = projectId,
                                conversationId = convId,
                                relativePath = path,
                                action = if (call.toolName.contains("patch", true)) "PATCH" else "WRITE"
                            )
                        )
                    }
                    executedToolSignatures.removeAll { it.startsWith("read_file:") }
                }
                if (!res.syntaxOk) roundHasSyntaxError = true
                if (call.toolName == "dusk_check" || call.toolName == "preview_verify") {
                    emitAgentEventSafe(
                        com.example.engine.AgentEvent.CheckResult(
                            runId = agentRunId,
                            projectId = projectId,
                            conversationId = convId,
                            checkName = call.toolName,
                            passed = res.success && res.syntaxOk,
                            exitCode = if (res.success && res.syntaxOk) 0 else 1,
                            detail = res.summary.take(240)
                        )
                    )
                }
                val toolStatus = when {
                    res.success && res.syntaxOk -> "OK"
                    res.summary.contains("not found", ignoreCase = true) ||
                        res.outputForModel.contains("No such file", ignoreCase = true) -> "NOT_FOUND"
                    else -> "FAILED"
                }
                emitAgentEventSafe(
                    com.example.engine.AgentEvent.ToolResult(
                        runId = agentRunId,
                        projectId = projectId,
                        conversationId = convId,
                        toolName = call.toolName,
                        status = toolStatus,
                        exitCode = if (toolStatus == "OK") 0 else 1,
                        outputSummary = res.summary.take(240)
                    )
                )
                if (res.mediaPaths.isNotEmpty()) generatedMediaPaths.addAll(res.mediaPaths)
                if (res.audioPaths.isNotEmpty()) generatedAudioPaths.addAll(res.audioPaths)
                duskFileMarkerRegex.findAll(res.outputForModel).forEach { duskFileMarkers += it.value }
                if (res.outputForModel.isNotBlank()) toolOutputs += res.outputForModel
                _streamingSegments.value = turnTimelineBuilder.finishToolActivity(
                    label = stepTitle,
                    summary = res.summary,
                    success = res.success && res.syntaxOk
                )
                recordRoundWirePair(
                    call = call,
                    outputText = res.outputForModel.ifBlank { res.summary },
                    isError = !res.success || !res.syntaxOk
                )
                if (isPlanRun || isApprovedPlanRun) {
                    val st = container.planRoadmapManager.recordToolOutcome(
                        projectId = projectId,
                        toolName = call.toolName,
                        title = stepTitle,
                        detail = res.summary,
                        durationMs = durationMs,
                        ok = res.success,
                        syntaxOk = res.syntaxOk,
                        targetPath = targetPathArg
                    )
                    emitAgentEventSafe(
                        com.example.engine.AgentEvent.StepProgress(
                            runId = agentRunId,
                            projectId = projectId,
                            conversationId = convId,
                            stepIndex = agentStepCounter++,
                            stepId = st.activePointId ?: "step_${agentStepCounter}",
                            title = stepTitle,
                            status = if (res.success && res.syntaxOk) "COMPLETED" else "FAILED",
                            detail = res.summary.take(240)
                        )
                    )
                    syncRoadmapUiFromPlanState(st, toolActionHint = stepTitle)
                } else {
                    emitAgentEventSafe(
                        com.example.engine.AgentEvent.StepProgress(
                            runId = agentRunId,
                            projectId = projectId,
                            conversationId = convId,
                            stepIndex = agentStepCounter++,
                            stepId = "step_${agentStepCounter}",
                            title = stepTitle,
                            status = if (res.success && res.syntaxOk) "COMPLETED" else "FAILED",
                            detail = res.summary.take(240)
                        )
                    )
                }
            }

            for (call in readCalls) {
                val wd = watchdog.recordToolCall(call.toolName, normalizedToolSignature(call))
                if (!wd.allowed) {
                    watchdogAbortMessage = wd.abortReason
                    toolCallPending = false
                    break
                }
                val callArgs = runCatching { JSONObject(call.rawJson) }.getOrNull()
                val targetPathArg = callArgs?.let {
                    it.optString("path").ifBlank { it.optString("file_path") }.ifBlank { it.optString("cmd") }
                }.orEmpty().trim()
                val explicitPtArg = callArgs?.optString("point_id")?.ifBlank { callArgs.optString("step_id") }?.trim()?.ifBlank { null }

                // Plan guard applies only when executing an approved plan
                if (isPlanRun || isApprovedPlanRun) {
                    val guard = container.planRoadmapManager.guardToolExecution(
                        projectId = projectId,
                        toolName = call.toolName,
                        targetPathOrCmd = targetPathArg,
                        explicitTargetPointId = explicitPtArg,
                        isPlanRun = isPlanRun
                    )
                    if (guard.isFailure) {
                        val rejMsg = guard.exceptionOrNull()?.message ?: "Blocked by plan guard"
                        val rejOut = "[GUARD_REJECTED tool=${call.toolName}]: $rejMsg"
                        toolOutputs += rejOut
                        recordRoundWirePair(call = call, outputText = rejOut, isError = true)
                        val st = container.planRoadmapManager.recordToolOutcome(
                            projectId = projectId,
                            toolName = call.toolName,
                            title = call.title,
                            detail = rejMsg,
                            ok = false
                        )
                        syncRoadmapUiFromPlanState(st, toolActionHint = "guarded ${call.title}")
                        continue
                    }
                }

                val stepTitle = com.example.engine.ToolActivityFormatter.labelForTool(call.toolName).active
                appendTimelineStep(reasoningAcc, stepTitle)
                _activeToolStatus.value = stepTitle
                _streamingSegments.value = turnTimelineBuilder.startToolActivity(call.toolName, stepTitle, targetPathArg)
                if (isPlanRun || isApprovedPlanRun) {
                    container.planRoadmapManager.getCachedState(projectId)?.let { curPlan ->
                        if (curPlan.points.isNotEmpty()) {
                            syncRoadmapUiFromPlanState(curPlan, toolActionHint = stepTitle)
                        }
                    }
                }
                val tStart = System.currentTimeMillis()
                emitAgentEventSafe(
                    com.example.engine.AgentEvent.ToolCall(
                        runId = agentRunId,
                        projectId = projectId,
                        conversationId = convId,
                        toolName = call.toolName,
                        argsSummary = targetPathArg.ifBlank { call.subtitle }.take(180)
                    )
                )
                val result = toolExecutor.executeReadTool(
                    invocation = call,
                    conversationId = convId,
                    projectId = projectId,
                    isPlanMode = isPlanRun
                )
                val tDur = (System.currentTimeMillis() - tStart).coerceAtLeast(1L)
                if (result.needsConsentSender != null) {
                    val consentDeferred = kotlinx.coroutines.CompletableDeferred<Boolean>()
                    activeConsentWaiter?.complete(false)
                    activeConsentWaiter = consentDeferred
                    _pendingToolConsent.value = result.needsConsentSender
                    val granted = kotlinx.coroutines.withTimeoutOrNull(120_000L) { consentDeferred.await() } ?: false
                    if (granted) {
                        val retryStart = System.currentTimeMillis()
                        val retryRes = toolExecutor.executeReadTool(call, conversationId = convId, projectId = projectId, isPlanMode = isPlanRun)
                        val retryDur = (System.currentTimeMillis() - retryStart).coerceAtLeast(1L)
                        recordExecutedToolOutcome(call, stepTitle, targetPathArg, retryDur, retryRes)
                    } else {
                        val deniedOut = result.outputForModel.ifBlank { "[CONSENT_DECLINED tool=${call.toolName}]" }
                        toolOutputs += deniedOut
                        recordRoundWirePair(call = call, outputText = deniedOut, isError = true)
                    }
                } else {
                    recordExecutedToolOutcome(call, stepTitle, targetPathArg, tDur, result)
                }
            }

            if (!toolCallPending) break

            // 5c. Execute WRITE_OR_EXTERNAL calls: autonomous for sandbox writes or Auto-Approve ON (when NOT OS-gated), else suspend for user Approve/Skip
            for (call in writeCalls) {
                val wd = watchdog.recordToolCall(call.toolName, normalizedToolSignature(call))
                if (!wd.allowed) {
                    watchdogAbortMessage = wd.abortReason
                    toolCallPending = false
                    break
                }
                val normCallName = call.toolName.lowercase().trim()
                val callArgs = runCatching { JSONObject(call.rawJson) }.getOrNull()
                val targetPathArg = when (normCallName) {
                    "write_files_batch" -> {
                        val filesArr = callArgs?.optJSONArray("files")
                        buildString {
                            if (filesArr != null) {
                                for (i in 0 until filesArr.length()) {
                                    val p = filesArr.optJSONObject(i)?.optString("path").orEmpty().trim()
                                    if (p.isNotBlank()) {
                                        if (isNotEmpty()) append('\n')
                                        append(p)
                                    }
                                }
                            }
                        }
                    }
                    "move_file" -> callArgs?.optString("source_path").orEmpty()
                        .ifBlank { callArgs?.optString("dest_path").orEmpty() }
                        .trim()
                    else -> callArgs?.let {
                        it.optString("path")
                            .ifBlank { it.optString("file_path") }
                            .ifBlank { it.optString("cmd") }
                            .ifBlank { it.optString("command") }
                    }.orEmpty().trim()
                }
                val explicitPtArg = callArgs?.let {
                    it.optString("point_id")
                        .ifBlank { it.optString("step_id") }
                        .ifBlank { if (normCallName == "plan_update" || normCallName == "plan.update") it.optString("id") else "" }
                }?.trim()?.ifBlank { null }

                if (isPlanRun || isApprovedPlanRun) {
                    val guard = container.planRoadmapManager.guardToolExecution(
                        projectId = projectId,
                        toolName = call.toolName,
                        targetPathOrCmd = targetPathArg,
                        explicitTargetPointId = explicitPtArg,
                        isPlanRun = isPlanRun
                    )
                    if (guard.isFailure) {
                        val rejMsg = guard.exceptionOrNull()?.message ?: "Blocked by plan guard"
                        val rejOut = "[GUARD_REJECTED tool=${call.toolName}]: $rejMsg"
                        toolOutputs += rejOut
                        recordRoundWirePair(call = call, outputText = rejOut, isError = true)
                        val st = container.planRoadmapManager.recordToolOutcome(
                            projectId = projectId,
                            toolName = call.toolName,
                            title = call.title,
                            detail = rejMsg,
                            ok = false
                        )
                        syncRoadmapUiFromPlanState(st, toolActionHint = "guarded ${call.title}")
                        continue
                    }
                }

                val isOsGated = com.example.engine.AioToolRegistry.requiresOsPromptGate(call.toolName)
                val isSandboxAutonomous = com.example.engine.AioToolRegistry.isAutonomousSandboxWrite(call)
                if (normCallName == "plan_create" || normCallName == "plan.create") {
                    invokedPlanCreateTool = true
                }
                val writeStepTitle = com.example.engine.ToolActivityFormatter.labelForTool(normCallName).active

                if (!isOsGated && (currentAutoApproveActions || isSandboxAutonomous)) {
                    appendTimelineStep(reasoningAcc, writeStepTitle)
                    _activeToolStatus.value = writeStepTitle
                    _streamingSegments.value = turnTimelineBuilder.startToolActivity(normCallName, writeStepTitle, targetPathArg)
                    if (isPlanRun || isApprovedPlanRun) {
                        container.planRoadmapManager.getCachedState(projectId)?.let { curPlan ->
                            if (curPlan.points.isNotEmpty()) {
                                syncRoadmapUiFromPlanState(curPlan, toolActionHint = writeStepTitle)
                            }
                        }
                    }
                    var runningCard: com.example.engine.AioToolInvocation? = null
                    if (!isSandboxAutonomous) {
                        val card = call.copy(
                            status = com.example.engine.ToolConfirmationStatus.RUNNING,
                            resultDetail = "Auto-Approve enabled — executing…"
                        )
                        runningCard = card
                        accumulatedToolConfirmations += card
                        _toolConfirmations.value = _toolConfirmations.value + (preparedAssistantMsgId to accumulatedToolConfirmations.toList())
                    }

                    val convAttachments = resolveConversationAttachments(convId)
                    val wStart = System.currentTimeMillis()
                    emitAgentEventSafe(
                        com.example.engine.AgentEvent.ToolCall(
                            runId = agentRunId,
                            projectId = projectId,
                            conversationId = convId,
                            toolName = call.toolName,
                            argsSummary = targetPathArg.ifBlank { call.subtitle }.take(180)
                        )
                    )
                    var writeRes = toolExecutor.executeWriteOrExternalTool(
                        invocation = call,
                        workspaceBackupJsonProvider = { exportWorkspacesSnapshotJson() },
                        projectId = projectId,
                        conversationId = convId,
                        attachments = convAttachments,
                        isPlanMode = isPlanRun
                    )
                    if (writeRes.needsConsentSender != null) {
                        val consentDeferred = kotlinx.coroutines.CompletableDeferred<Boolean>()
                        activeConsentWaiter?.complete(false)
                        activeConsentWaiter = consentDeferred
                        _pendingToolConsent.value = writeRes.needsConsentSender
                        val granted = kotlinx.coroutines.withTimeoutOrNull(120_000L) { consentDeferred.await() } ?: false
                        if (granted) {
                            writeRes = toolExecutor.executeWriteOrExternalTool(
                                invocation = call,
                                workspaceBackupJsonProvider = { exportWorkspacesSnapshotJson() },
                                projectId = projectId,
                                conversationId = convId,
                                attachments = convAttachments,
                                isPlanMode = isPlanRun
                            )
                        }
                    }
                    if (!writeRes.success && writeRes.needsPermission != null) {
                        com.example.engine.PendingDevicePermissionBus.request(
                            permission = writeRes.needsPermission,
                            rawJson = call.rawJson,
                            rationale = writeRes.summary
                        )
                    }
                    val wDur = (System.currentTimeMillis() - wStart).coerceAtLeast(1L)
                    recordExecutedToolOutcome(call, writeStepTitle, targetPathArg, wDur, writeRes)
                    if (runningCard != null) {
                        val finalCardStatus = if (writeRes.success) {
                            com.example.engine.ToolConfirmationStatus.APPROVED_DONE
                        } else {
                            com.example.engine.ToolConfirmationStatus.FAILED
                        }
                        val cardIdx = accumulatedToolConfirmations.indexOfLast { it.id == call.id }
                        if (cardIdx >= 0) {
                            accumulatedToolConfirmations[cardIdx] = runningCard.copy(
                                status = finalCardStatus,
                                resultDetail = writeRes.summary
                            )
                        }
                        _toolConfirmations.value = _toolConfirmations.value + (preparedAssistantMsgId to accumulatedToolConfirmations.toList())
                    }
                    if (writeRes.outputForModel.isBlank()) {
                        toolOutputs += "[${call.toolName.uppercase()} ${if (writeRes.success) "SUCCESS" else "FAILED"}]: ${writeRes.summary}"
                    }
                } else {
                    val gateStart = System.currentTimeMillis()
                    val pendingCard = call.copy(
                        status = com.example.engine.ToolConfirmationStatus.PENDING,
                        resultDetail = if (isOsGated && currentAutoApproveActions) {
                            "Requires OS / system confirmation"
                        } else ""
                    )
                    accumulatedToolConfirmations += pendingCard
                    _toolConfirmations.value = _toolConfirmations.value + (preparedAssistantMsgId to accumulatedToolConfirmations.toList())
                    _activeConfirmationMessageId.value = preparedAssistantMsgId
                    _activeToolStatus.value = "Awaiting approval: ${call.title}"

                    val gateKey = "$preparedAssistantMsgId:${call.id}"
                    val gateDeferred = kotlinx.coroutines.CompletableDeferred<Pair<Boolean, String>>()
                    pendingToolGateWaiters[gateKey] = gateDeferred
                    val (approvedSuccess, outcomeSummary) = try {
                        gateDeferred.await()
                    } finally {
                        pendingToolGateWaiters.remove(gateKey)
                    }
                    val gateDur = (System.currentTimeMillis() - gateStart).coerceAtLeast(1L)
                    if (approvedSuccess && (normCallName == "plan_create" || normCallName == "plan.create")) {
                        invokedPlanCreateTool = true
                    }
                    _activeConfirmationMessageId.value = null
                    val updatedLatest = _toolConfirmations.value[preparedAssistantMsgId].orEmpty()
                    val matchedUpdated = updatedLatest.firstOrNull { it.id == call.id }
                    if (matchedUpdated != null) {
                        val idx = accumulatedToolConfirmations.indexOfLast { it.id == call.id }
                        if (idx >= 0) accumulatedToolConfirmations[idx] = matchedUpdated
                    }
                    recordExecutedToolOutcome(
                        call = call,
                        stepTitle = writeStepTitle,
                        targetPathArg = targetPathArg,
                        durationMs = gateDur,
                        res = com.example.engine.ToolExecResult(
                            success = approvedSuccess,
                            summary = outcomeSummary,
                            outputForModel = "[${call.toolName.uppercase()} ${if (approvedSuccess) "APPROVED" else "SKIPPED_OR_FAILED"}]: $outcomeSummary"
                        )
                    )
                }
            }

            if (deferredWritesCount > 0) {
                toolOutputs += "[TOOLS_DEFERRED: $deferredWritesCount write tool call(s) deferred beyond per-round batch of 12 — emit remaining calls next round.]"
            }

            _activeToolStatus.value = null
            lastToolOutputsForFallback = toolOutputs

            if (lastAllMediaOnly) {
                toolCallPending = false
                break
            }

            // If this round only updated lightweight checklist/todo state AND the model already delivered
            // a complete creation or substantial response in finalContent, exit immediately preserving finalContent intact!
            val bookkeepingNames = setOf("todo_write", "plan_create", "plan_update", "plan_show", "plan.create", "plan.update", "plan.show")
            val hadNonBookkeepingCalls = readCalls.isNotEmpty() || writeCalls.any { it.toolName.lowercase().trim() !in bookkeepingNames }
            val strippedDraftCheck = com.example.engine.AioToolRegistry.stripAllToolAndDraftMarkup(finalContent).trim()
            val hasCreationOrEditsAfterBookkeeping =
                com.example.engine.CreationLibraryHelper.extractCreationsFromMarkdown(strippedDraftCheck).isNotEmpty() ||
                    patchedFilePaths.isNotEmpty() ||
                    duskFileMarkers.isNotEmpty() ||
                    generatedMediaPaths.isNotEmpty() ||
                    generatedAudioPaths.isNotEmpty()
            val isBookkeepingIntentStall = !hadNonBookkeepingCalls &&
                intentPromiseRecoveryCount == 0 &&
                isCreationRequest &&
                !hasCreationOrEditsAfterBookkeeping &&
                !strippedDraftCheck.contains("```") &&
                (strippedDraftCheck.isBlank() || intentPromiseRegex.containsMatchIn(strippedDraftCheck))
            if (isBookkeepingIntentStall) {
                intentPromiseRecoveryCount++
                val singleShotRecovery = com.example.engine.WorkModeResolver.prefersSingleShotCreation(latestUserPromptForLoop) &&
                    patchedFilePaths.isEmpty() &&
                    duskFileMarkers.isEmpty()
                appendTimelineStep(reasoningAcc, "Delivering creation now")
                _activeToolStatus.value = "Delivering creation now"
                _streamingSegments.value = turnTimelineBuilder.recordPivot("Delivering creation now")
                loopTurns += ChatTurn("assistant", strippedDraftCheck.ifBlank { "Updated checklist." }.take(1_200))
                val nudge = if (singleShotRecovery) {
                    "Checklist updated. Now deliver the complete, runnable artifact right away as ONE self-contained ```html or ```aio block (use pure Canvas 2D for custom narrative/character animation or window.Muse for living-ink graphic/kinetic-type loops — never invent APIs or ask the user to copy HTML). No project folder or further checklists."
                } else {
                    "Checklist updated. Execute the implementation immediately now — emit the file edits or complete runnable ```html/```aio creation."
                }
                loopTurns += ChatTurn("user", nudge)
                val recovered = runSingleStreamPass(
                    turns = loopTurns,
                    passAttachments = emptyList(),
                    targetModel = currentLoopModel,
                    targetAdapter = currentLoopAdapter,
                    targetSystemPrompt = currentLoopSystemPrompt,
                    effectiveHighThinking = effectiveHighThinking,
                    toolsSchemaString = toolsSchemaString,
                    isCreationRequest = isCreationRequest,
                    reasoningAcc = reasoningAcc,
                    streamToUi = true,
                    allowTools = !singleShotRecovery,
                    allowAutoFallback = allowAutoFallback,
                    convId = convId,
                    isExplicitPlanMode = isPlanRun
                )
                _activeToolStatus.value = null
                citations = mergeCitations(citations, recovered.citations)
                if (recovered.text.isNotBlank() || recovered.toolCalls.isNotEmpty()) {
                    finalContent = recovered.text
                    activeToolCalls = recovered.toolCalls
                    currentReasoningBlocks = recovered.reasoningBlocks
                    if (!singleShotRecovery && recovered.toolCalls.isNotEmpty()) {
                        toolRound++
                        continue
                    }
                }
                toolCallPending = false
                break
            }
            if (!hadNonBookkeepingCalls && (
                com.example.engine.CreationLibraryHelper.extractCreationsFromMarkdown(strippedDraftCheck).isNotEmpty() ||
                    strippedDraftCheck.length >= 60
                )
            ) {
                finalContent = strippedDraftCheck
                toolCallPending = false
                break
            }

            // PS13: Only inspect PlanState blocks when executing an approved plan
            val latestPlanAfterRound = if (isPlanRun || isApprovedPlanRun) {
                container.planRoadmapManager.getCachedState(projectId)
            } else null
            if (latestPlanAfterRound?.blockedPoint != null) {
                syncRoadmapUiFromPlanState(latestPlanAfterRound)
                toolCallPending = false
                break
            }

            val roundProgressSig = buildString {
                append(patchedFilePaths.size).append(':')
                append(duskFileMarkers.size).append(':')
                append(latestPlanAfterRound?.points?.joinToString(",") { "${it.id}:${it.status}" }.orEmpty()).append(':')
                append(accumulatedToolConfirmations.count { it.status == com.example.engine.ToolConfirmationStatus.APPROVED_DONE })
            }
            val progressWd = watchdog.recordRoundProgress(roundProgressSig)
            if (!progressWd.allowed) {
                watchdogAbortMessage = progressWd.abortReason
                toolCallPending = false
                break
            }

            val maxToolCtxChars = maxOf(
                16_000,
                ProgressiveContextReader.effectiveSafeInputChars(currentLoopModel) / 2
            ).coerceAtMost(48_000)
            val toolCtx = trimToolOutputsPreservingOrder(toolOutputs, maxToolCtxChars)
            if (toolCtx.isBlank()) {
                toolCallPending = false
                break
            }

            val strippedDraft = strippedDraftCheck
            val assistantTurnContent = if (roundStructuredCalls.isNotEmpty()) {
                strippedDraft.take(2_400)
            } else {
                strippedDraft.ifBlank { "Step ${toolRound + 1} completed." }.take(2_400)
            }
            loopTurns += ChatTurn(
                role = "assistant",
                content = assistantTurnContent,
                toolCalls = roundStructuredCalls.toList(),
                reasoningBlocks = currentReasoningBlocks
            )
            val syntaxAlert = if (roundHasSyntaxError) {
                "- CRITICAL: A tool or check above reported a syntax/validation error! Inspect the affected file and line numbers and fix it immediately before wrapping up.\n"
            } else ""
            // PS4: Recite ROADMAP.md only on approved plan runs
            val tailRecitation = if (isPlanRun || isApprovedPlanRun) {
                runCatching {
                    container.planRoadmapManager.buildTailRecitation(projectId, consumeOwnerNotice = true)
                }.getOrDefault("")
            } else ""
            val hasActiveRoadmap = tailRecitation.isNotBlank() || isApprovedPlanRun || isPlanRun
            val completionHint = when {
                hasActiveRoadmap && roundHasSyntaxError ->
                    "- Fix the reported error for the active plan step, then call plan_update when evidence is real — do not skip ahead."
                hasActiveRoadmap ->
                    "- Stay on the active plan step only. Prefer the next tool for this step; call plan_update only with verified evidence. Do not dump a full answer or skip remaining steps."
                patchedFilePaths.isNotEmpty() ->
                    "- Otherwise, summarize what changed cleanly without rewriting the whole existing file."
                else ->
                    "- Complete the user's request directly now; emit another tool call only if genuinely required."
            }
            if (roundToolResultParts.isNotEmpty()) {
                val guidanceBody = buildString {
                    if (deferredWritesCount > 0) {
                        append("[TOOLS_DEFERRED: $deferredWritesCount write tool call(s) deferred beyond per-round batch of 12 — emit remaining calls next round.]\n\n")
                    }
                    append("Using the verified live tool outputs above:\n")
                    append(syntaxAlert)
                    append("- If you need another line slice or tool step (avoiding identical duplicate reads), emit it directly now without asking the user.\n")
                    append(completionHint)
                    if (tailRecitation.isNotBlank()) {
                        append("\n\n").append(tailRecitation)
                    }
                }
                loopTurns += ChatTurn(
                    role = "tool",
                    content = guidanceBody,
                    toolResults = roundToolResultParts.toList()
                )
            } else {
                val nextUserTurnBody = buildString {
                    append(toolCtx).append("\n\nUsing the verified live tool outputs above:\n")
                    append(syntaxAlert)
                    append("- If you need another line slice or tool step (avoiding identical duplicate reads), emit it directly now without asking the user.\n")
                    append(completionHint)
                    if (tailRecitation.isNotBlank()) {
                        append("\n\n").append(tailRecitation)
                    }
                }
                loopTurns += ChatTurn("user", nextUserTurnBody)
            }
            toolRound++
            val allowMoreTools = toolRound < maxAgenticRounds
            var grounded = runSingleStreamPass(
                turns = loopTurns,
                passAttachments = emptyList(),
                targetModel = currentLoopModel,
                targetAdapter = currentLoopAdapter,
                targetSystemPrompt = currentLoopSystemPrompt,
                effectiveHighThinking = effectiveHighThinking,
                toolsSchemaString = toolsSchemaString,
                isCreationRequest = isCreationRequest,
                reasoningAcc = reasoningAcc,
                streamToUi = true,
                allowTools = allowMoreTools,
                allowAutoFallback = allowAutoFallback,
                convId = convId,
                isExplicitPlanMode = isPlanRun
            )
            // Mid-loop healthy model auto-switch if provider failed or returned empty (PS5 + user rule)
            if (allowAutoFallback &&
                grounded.text.isBlank() &&
                grounded.toolCalls.isEmpty() &&
                grounded.error != null
            ) {
                val backup = AioModelCapabilityRouter.selectFailoverCandidates(
                    failedModel = currentLoopModel,
                    catalog = catalog.ifEmpty { latestCatalogSnapshot },
                    connectedProviderIds = latestConnectedProviders,
                    needsVision = false,
                    needsVideo = false,
                    allowPaidFallback = false,
                    excludeModelKeys = triedModelKeys,
                    isCooldownActive = ::isModelInCooldown,
                    limit = 1
                ).firstOrNull()
                val backupAdapter = backup?.let { container.providerRegistry.get(it.providerId) }
                if (backup != null && backupAdapter != null) {
                    triedModelKeys.add("${backup.providerId.id}:${backup.id}")
                    currentLoopModel = backup
                    currentLoopAdapter = backupAdapter
                    currentLoopSystemPrompt = rebuildSystemPrompt?.invoke(backup) ?: currentLoopSystemPrompt
                    loopSwitchNotice = "Switched to ${backup.displayName}: ${grounded.error.take(40)}"
                    _compactionNotice.value = loopSwitchNotice
                    grounded = runSingleStreamPass(
                        turns = loopTurns,
                        passAttachments = emptyList(),
                        targetModel = backup,
                        targetAdapter = backupAdapter,
                        targetSystemPrompt = currentLoopSystemPrompt,
                        effectiveHighThinking = effectiveHighThinking,
                        toolsSchemaString = toolsSchemaString,
                        isCreationRequest = isCreationRequest,
                        reasoningAcc = reasoningAcc,
                        streamToUi = true,
                        allowTools = allowMoreTools,
                        allowAutoFallback = allowAutoFallback,
                        convId = convId,
                        isExplicitPlanMode = isPlanRun
                    )
                }
            }
            if (grounded.reasoning.isNotBlank() && !reasoningAcc.toString().contains(grounded.reasoning.take(40))) {
                if (reasoningAcc.isNotEmpty() && !reasoningAcc.endsWith("\n")) reasoningAcc.append('\n')
                reasoningAcc.append(grounded.reasoning.trim())
                _streamingReasoning.value = reasoningAcc.toString().trim()
                emitAgentEventSafe(
                    com.example.engine.AgentEvent.ThinkingDelta(
                        runId = agentRunId,
                        projectId = projectId,
                        conversationId = convId,
                        delta = grounded.reasoning.trim().take(2_000)
                    )
                )
            }
            currentReasoningBlocks = grounded.reasoningBlocks
            citations = mergeCitations(citations, grounded.citations)
            if (grounded.text.isNotBlank() || grounded.toolCalls.isNotEmpty()) {
                finalContent = grounded.text
                activeToolCalls = grounded.toolCalls
            } else {
                if (!grounded.error.isNullOrBlank()) {
                    val sanitizedSoFar = com.example.engine.AioToolRegistry.StreamSanitizer.sanitizeForDisplay(finalContent)
                    finalContent = if (sanitizedSoFar.isBlank()) {
                        "> **Provider Notice:** ${grounded.error}"
                    } else {
                        "$sanitizedSoFar\n\n> **Provider Notice:** ${grounded.error}"
                    }
                    _streamingContent.value = finalContent
                }
                activeToolCalls = emptyList()
                toolCallPending = false
                break
            }
        }

        if (!toolCallPending && watchdogAbortMessage != null) {
            appendTimelineStep(reasoningAcc, watchdogAbortMessage.orEmpty())
            val sanitized = com.example.engine.AioToolRegistry.StreamSanitizer.sanitizeForDisplay(finalContent)
            finalContent = if (sanitized.isBlank()) {
                watchdogAbortMessage.orEmpty()
            } else {
                "$sanitized\n\n> **Loop Watchdog:** $watchdogAbortMessage"
            }
            _streamingContent.value = finalContent
        }
        if (executedToolSignatures.isNotEmpty()) {
            finalContent = com.example.engine.AioToolRegistry.stripAllToolAndDraftMarkup(finalContent)
            val injectedParts = mutableListOf<String>()
            if (generatedMediaPaths.isNotEmpty()) {
                val mediaMarkdown = generatedMediaPaths.distinct()
                    .filterNot { finalContent.contains("aio-media://$it") }
                    .joinToString("\n\n") { "![Generated Artwork](aio-media://$it)" }
                if (mediaMarkdown.isNotBlank()) injectedParts += mediaMarkdown
            }
            if (generatedAudioPaths.isNotEmpty()) {
                val audioMarkdown = generatedAudioPaths.distinct()
                    .filterNot { finalContent.contains("aio-audio://$it") }
                    .joinToString("\n\n") { path ->
                        val label = when {
                            path.contains("aio_song_") -> "AIO Studio Song"
                            path.contains("aio_voice_") -> "AIO Voice Clip"
                            else -> "Generated Audio"
                        }
                        "[$label](aio-audio://$path)"
                    }
                if (audioMarkdown.isNotBlank()) injectedParts += audioMarkdown
            }
            if (injectedParts.isNotEmpty()) {
                val combinedMedia = injectedParts.joinToString("\n\n")
                finalContent = if (finalContent.isBlank()) {
                    "$combinedMedia\n\nReady to play or save from Projects."
                } else {
                    "$combinedMedia\n\n$finalContent"
                }
            } else if (finalContent.isBlank() && lastToolOutputsForFallback.isNotEmpty()) {
                val cleanToolLines = lastToolOutputsForFallback.mapNotNull { raw ->
                    val stripped = raw
                        .replace(Regex("""\[[A-Z0-9_ -]+]:?\s*"""), "")
                        .trim()
                    stripped.takeIf { it.isNotBlank() }?.lineSequence()?.firstOrNull()?.take(220)
                }
                finalContent = if (lastAllMediaOnly && cleanToolLines.isNotEmpty()) {
                    cleanToolLines.joinToString("\n")
                } else if (patchedFilePaths.isNotEmpty()) {
                    "Updated ${patchedFilePaths.joinToString(", ") { it.substringAfterLast('/') }}."
                } else if (cleanToolLines.isNotEmpty()) {
                    "AIO summary: ${cleanToolLines.take(3).joinToString(" · ")}"
                } else {
                    "Completed the requested action."
                }
            }
            _streamingContent.value = finalContent
            finalReasoning = reasoningAcc.toString().trim()
        }

        if (agentRunStarted) {
            val finalRunStatus = when {
                watchdogAbortMessage != null -> "ABORTED"
                container.planRoadmapManager.getCachedState(projectId)?.blockedPoint != null -> "BLOCKED"
                else -> "COMPLETED"
            }
            runCatching { eventCoordinator.completeRun(agentRunId, finalRunStatus) }
        }
        } finally {
            _activeToolStatus.value = null
            if (fgBuildServiceStarted) {
                com.example.gemini.android.GeminiForegroundTurnService.stopBuildLoop(
                    context = container.appContext,
                    buildId = agentRunId
                )
            }
        }

        return AgenticLoopOutcome(
            finalContent = finalContent,
            finalReasoning = finalReasoning,
            citations = citations,
            patchedFilePaths = patchedFilePaths.toList(),
            duskFileMarkers = duskFileMarkers.toList(),
            switchNotice = loopSwitchNotice,
            actualModelId = currentLoopModel.id,
            invokedPlanCreateTool = invokedPlanCreateTool,
            finalModel = currentLoopModel,
            finalAdapter = currentLoopAdapter,
            updatedSystemPrompt = currentLoopSystemPrompt
        )
    }

    private suspend fun runPostStreamVerificationAndSave(
        convId: String,
        projectId: String,
        buildJobId: String = "",
        preparedAssistantMsgId: String,
        initialFinalContent: String,
        initialFinalReasoning: String,
        initialCitations: List<GroundingCitation>,
        activeModel: CatalogModel,
        activeAdapter: com.example.ai.ProviderAdapter,
        systemPrompt: String,
        effectiveHighThinking: Boolean,
        toolsSchemaString: String?,
        isCreationRequest: Boolean,
        isPlanRun: Boolean = false,
        detectedCategory: com.example.ui.components.ArtifactCategory?,
        activeCreation: ActiveCreationSource?,
        latestUserMsg: String,
        reasoningAcc: StringBuilder,
        accumulatedToolConfirmations: MutableList<com.example.engine.AioToolInvocation>,
        patchedFilePaths: List<String> = emptyList(),
        duskFileMarkers: List<String> = emptyList(),
        actualModelUsed: String = "",
        switchNotice: String = "",
        allowAutoFallback: Boolean = false,
        invokedPlanCreateTool: Boolean = false,
        mediaItems: List<com.example.gemini.protocol.GeminiMediaItem> = emptyList(),
        preferSingleRunnableOutput: Boolean = false,
        turnCheckpointId: String = "",
        executionProfile: com.example.ai.ModelExecutionProfile = com.example.ai.ModelExecutionProfile.resolve(activeModel),
        steeringDirective: String = ""
    ) {
        var finalContent = initialFinalContent
        var finalReasoning = initialFinalReasoning
        var citations = initialCitations

        // 5b-patch. If incremental patches or Dusk project scaffolding updated files without
        // re-emitting a monolithic code fence in chat text, attach the unified Dusk project card.
        if ((patchedFilePaths.isNotEmpty() || duskFileMarkers.isNotEmpty()) &&
            com.example.engine.CreationLibraryHelper.extractCreationsFromMarkdown(finalContent).isEmpty() &&
            !finalContent.contains("[[AIO_ATTACH:")
        ) {
            val vfsManifest = runCatching { container.aioSandboxVfs.readManifest(projectId) }.getOrNull()
            val playablePath = patchedFilePaths.lastOrNull { p ->
                p.endsWith(".aio", true) || p.endsWith(".html", true) || p.endsWith(".htm", true)
            } ?: vfsManifest?.entryPath?.takeIf { it.isNotBlank() }
            if (playablePath != null || (vfsManifest != null && patchedFilePaths.isNotEmpty())) {
                val displayName = vfsManifest?.title?.takeIf { it.isNotBlank() }
                    ?: playablePath?.substringAfterLast('/')?.ifBlank { projectId }
                    ?: projectId
                val projectRefTag = "[[AIO_ATTACH:aio://project/$projectId/project.aio|$displayName]]"
                val summaryLine = if (finalContent.isBlank()) {
                    "Updated `$displayName` in Dusk (${patchedFilePaths.size.coerceAtLeast(1)} file(s))."
                } else {
                    com.example.engine.IntentAndSpeechRouter.stripMachineTags(finalContent.trim())
                }
                finalContent = "$summaryLine\n\n$projectRefTag"
                _streamingContent.value = finalContent
            }
        }

        val userAskedForReview = CreationSourceTracker.isExplicitReviewOrAuditRequest(latestUserMsg)
        if (finalContent.isNotBlank()) {
            val normalizedCreationMd = withContext(Dispatchers.Default) {
                com.example.engine.CreationLibraryHelper.normalizeAndDedupeCreationMarkdown(finalContent)
            }
            if (normalizedCreationMd != finalContent) {
                finalContent = normalizedCreationMd
                _streamingContent.value = finalContent
            }
        }

        // 5c. Staged reasoning enforcement ONLY if no playable creation or Dusk multi-file project was produced yet
        val combinedReasoningForDrafts = reasoningAcc.toString().ifBlank { finalReasoning }
        val preEnforcementCreations = withContext(Dispatchers.Default) {
            com.example.engine.CreationLibraryHelper.extractCreationsFromMarkdown(finalContent)
        }
        if (!isPlanRun && detectedCategory != null && finalContent.isNotBlank() &&
            patchedFilePaths.isEmpty() &&
            duskFileMarkers.isEmpty() &&
            !finalContent.contains("Autonomous Cloud Workspace Active") &&
            (preEnforcementCreations.isEmpty() || userAskedForReview)
        ) {
            val harvestedDrafts = withContext(Dispatchers.Default) {
                AioStagedCreationEngine.extractStageDrafts(combinedReasoningForDrafts + "\n" + finalContent)
            }
            val stageAudit = withContext(Dispatchers.Default) {
                AioStagedCreationEngine.auditStageExecution(
                    reasoningTrace = combinedReasoningForDrafts,
                    finalContent = finalContent,
                    category = detectedCategory,
                    drafts = harvestedDrafts,
                    promptHint = latestUserMsg
                )
            }
            val canAffordEnforcement = !ProgressiveContextReader.isLowContextModel(activeModel) ||
                (harvestedDrafts.sumOf { it.content.length } + finalContent.length) <=
                ProgressiveContextReader.effectiveSafeInputChars(activeModel)
            if (stageAudit.requiresEnforcementPass && canAffordEnforcement) {
                _compactionNotice.value = "Completing ${detectedCategory.label.lowercase()} build stages…"
                val titleHint = activeCreation?.title
                    ?: Regex("""(?m)^(?:@title|title:)\s*(.+)$""").find(combinedReasoningForDrafts)?.groupValues?.getOrNull(1)?.trim()
                    ?: ""
                val enforcementPrompt = AioStagedCreationEngine.buildStrictEnforcementPrompt(
                    userPrompt = latestUserMsg,
                    titleHint = titleHint,
                    category = detectedCategory,
                    audit = stageAudit,
                    drafts = harvestedDrafts,
                    partialFinalContent = finalContent
                )
                val enforced = runSingleStreamPass(
                    turns = listOf(ChatTurn("user", enforcementPrompt)),
                    passAttachments = emptyList(),
                    targetModel = activeModel,
                    targetAdapter = activeAdapter,
                    targetSystemPrompt = systemPrompt,
                    effectiveHighThinking = effectiveHighThinking,
                    toolsSchemaString = toolsSchemaString,
                    isCreationRequest = isCreationRequest,
                    reasoningAcc = reasoningAcc,
                    streamToUi = true,
                    allowTools = false,
                    allowAutoFallback = allowAutoFallback,
                    convId = convId
                )
                if (enforced.text.isNotBlank()) {
                    finalContent = enforced.text
                    citations = mergeCitations(citations, enforced.citations)
                    _streamingContent.value = com.example.engine.AioToolRegistry.StreamSanitizer.sanitizeForDisplay(finalContent)
                    finalReasoning = reasoningAcc.toString().trim()
                }
            }
        }
        if (finalContent.isNotBlank()) {
            val preWriteCleaned = com.example.gemini.protocol.GeminiTextSanitizer.sanitizeFinalText(
                com.example.engine.AioToolRegistry.StreamSanitizer.sanitizeForDisplay(
                    finalContent,
                    keepWriteConfirmations = true
                )
            )
            val dedupedCleaned = withContext(Dispatchers.Default) {
                com.example.engine.CreationLibraryHelper.normalizeAndDedupeCreationMarkdown(preWriteCleaned)
            }
            if (dedupedCleaned != finalContent) {
                finalContent = dedupedCleaned
                _streamingContent.value = finalContent
            }
        }
        if (com.example.engine.IntentAndSpeechRouter.isEffectivelyEmptyResponse(finalContent)) {
            val savedWs = conversations.value.firstOrNull { it.id == convId }?.workspaceId ?: "ws_aio_dev"
            _highDemandPause.value = HighDemandPauseState(
                tier = currentAioTier,
                message = "No answer came back from ${activeModel.displayName}. Retry or choose another model.",
                promptText = latestUserMsg,
                attachments = emptyList(),
                workspaceId = savedWs,
                failedProviderId = activeModel.providerId.id,
                failedModelId = activeModel.id,
                failedModelName = activeModel.displayName,
                errorCode = "EMPTY_RESPONSE",
                canSwitchWebAccount = activeModel.providerId == ProviderId.GEMINI,
                isEmptyResponse = true
            )
            container.diagnosticsLogger.logEvent(
                tag = "EmptyResponseGuard",
                message = "Blocked degenerate/empty reply from ${activeModel.providerId.id}:${activeModel.id}"
            )
            return
        }

        // 6. Local static lint check (extra LLM repair pass runs ONLY if user explicitly asked for review/fix)
        val initialCreations = withContext(Dispatchers.Default) {
            com.example.engine.CreationLibraryHelper.extractCreationsFromMarkdown(finalContent)
        }
        val brokenCreation = initialCreations.firstOrNull { creation ->
            creation.project.repairPrompt != null || creation.isTruncatedFence
        }
        if (brokenCreation != null && (userAskedForReview || brokenCreation.isTruncatedFence)) {
            _roadmapState.value?.let { curRm ->
                _roadmapState.value = curRm.copy(
                    phase = com.example.ai.AgenticPhase.CHECK,
                    progressPercent = 94,
                    focusingOnStep = "Repairing syntax issues",
                    activeStepIndex = curRm.steps.lastIndex.coerceAtLeast(0)
                )
            }
            val originalErrors = com.example.engine.CreationLibraryHelper.errorCount(brokenCreation)
            val healPrompt = brokenCreation.project.repairPrompt ?: buildString {
                append("Your previous creation was cut off before the closing fence. Return the COMPLETE, finished, self-contained file inside a single ")
                append(if (brokenCreation.isAioScript) "```aio" else "```html")
                append(" fence. Keep the exact concept, design direction, and features, and make sure every tag and bracket is closed.\n\nPartial output:\n```")
                append(if (brokenCreation.isAioScript) "aio" else "html")
                append("\n").append(brokenCreation.rawSource.trim()).append("\n```")
            }
            if (originalErrors > 0) {
                _compactionNotice.value = "Repairing $originalErrors syntax issue(s)…"
                finalReasoning = reasoningAcc.toString().trim()

                val repairAcc = StringBuilder()
                var repairFull = ""
                runCatching {
                    activeAdapter.streamChat(
                        NormalizedChatRequest(
                            model = activeModel,
                            messages = listOf(ChatTurn("user", healPrompt)),
                            systemPrompt = "You are a precise code repair engineer. Fix every syntax, bracket, truncation, and missing DOM ID error. Return one complete runnable creation fence.",
                            enableSearchGrounding = false,
                            enableHighThinking = false,
                            allowPaidFallback = false
                        )
                    ).collect { ev ->
                        when (ev) {
                            is NormalizedStreamEvent.Status -> Unit
                            is NormalizedStreamEvent.Delta -> if (ev.textDelta.isNotEmpty()) repairAcc.append(ev.textDelta)
                            is NormalizedStreamEvent.Completed -> repairFull = ev.fullText.ifBlank { repairAcc.toString() }
                            is NormalizedStreamEvent.Error -> Unit
                        }
                    }
                }
                val repairedText = repairFull.ifBlank { repairAcc.toString() }
                val repairedCreation = com.example.engine.CreationLibraryHelper
                    .extractCreationsFromMarkdown(repairedText)
                    .firstOrNull()
                if (repairedCreation != null &&
                    com.example.engine.CreationLibraryHelper.isSafeReplacement(brokenCreation, repairedCreation)
                ) {
                    val repairedErrors = com.example.engine.CreationLibraryHelper.errorCount(repairedCreation)
                    if (repairedErrors < originalErrors) {
                        finalContent = com.example.engine.CreationLibraryHelper.replaceCreationFence(
                            markdown = finalContent,
                            original = brokenCreation,
                            replacement = repairedCreation
                        )
                        _streamingContent.value = finalContent
                        _compactionNotice.value = "Static syntax check repaired cleanly."
                        finalReasoning = reasoningAcc.toString().trim()
                    }
                }
            }
        }

        // 7. Automatic offscreen WebView verification & thumbnail capture for newly generated creations;
        //    LLM visual auto-repair triggers on user review requests or concrete runtime defects (non-Web-Session).
        val postLintCreations = withContext(Dispatchers.Default) {
            com.example.engine.CreationLibraryHelper.extractCreationsFromMarkdown(finalContent)
        }
        val primaryCreation = postLintCreations.firstOrNull()
        val isWebGeminiPostTurn = activeModel.providerId == ProviderId.GEMINI &&
            currentGeminiConnectionMode == com.example.data.local.GeminiConnectionMode.WEB_SESSION
        if (primaryCreation != null && primaryCreation.project.htmlContent.length >= 120) {
            _roadmapState.value?.let { curRm ->
                _roadmapState.value = curRm.copy(
                    phase = com.example.ai.AgenticPhase.CHECK,
                    progressPercent = 96,
                    focusingOnStep = if (userAskedForReview) "Reviewing layout & WebView render" else "Verifying render & runtime"
                )
            }
            if (userAskedForReview) {
                _compactionNotice.value = "Reviewing \"${primaryCreation.project.title}\" in WebView…"
            }
            val report = runCatching {
                OffscreenCreationInspector.inspectAndCapture(
                    context = container.appContext,
                    compiledHtml = primaryCreation.project.htmlContent,
                    contentHash = primaryCreation.contentHash
                )
            }.getOrNull()

            if (!userAskedForReview && report != null && report.hasIssues) {
                appendTimelineStep(
                    reasoningAcc,
                    "Offscreen verify flagged: ${report.diagnosticSummary().lineSequence().firstOrNull().orEmpty().take(120)}"
                )
            }

            val studioReport = runCatching {
                withContext(Dispatchers.Default) {
                    com.example.engine.AioStudioBar.evaluate(
                        html = primaryCreation.project.htmlContent,
                        category = primaryCreation.project.category
                    )
                }
            }.getOrNull()

            val mustQualityGaps = studioReport?.gaps
                ?.filter { it.severity == com.example.engine.GapSeverity.MUST }
                .orEmpty()
            val failsQualityGate = userAskedForReview && studioReport != null &&
                !studioReport.rubric.meetsReleaseGate &&
                (studioReport.tier == com.example.engine.StudioTier.PROTOTYPE || mustQualityGaps.isNotEmpty())

            val canAffordVisualRepair = !ProgressiveContextReader.isLowContextModel(activeModel) ||
                primaryCreation.rawSource.length <= (ProgressiveContextReader.effectiveSafeInputChars(activeModel) * 1.35).toInt()
            val shouldAttemptRepair = (userAskedForReview && ((report != null && report.hasIssues) || failsQualityGate)) ||
                (!userAskedForReview && !isWebGeminiPostTurn && report != null && (report.runtimeErrors.isNotEmpty() || report.isBlankScreen || report.hasCollapsedCanvas))

            if (shouldAttemptRepair && canAffordVisualRepair) {
                val combinedDiag = buildString {
                    val renderDiag = report?.diagnosticSummary().orEmpty()
                    if (renderDiag.isNotBlank()) append(renderDiag).append("\n")
                    if (failsQualityGate && mustQualityGaps.isNotEmpty()) {
                        append("Universal Quality Gate (${studioReport.tier.label}, rubric ${"%.1f".format(studioReport.rubric.averageScore)}/5.0):\n")
                        mustQualityGaps.take(4).forEach { gap ->
                            append("- ${gap.title}: ${gap.fix}\n")
                        }
                    }
                }.trim()
                _compactionNotice.value = "Polishing render layout for \"${primaryCreation.project.title}\"…"
                val fence = if (primaryCreation.isAioScript) "aio" else "html"
                val visualAttachments = buildList {
                    val bytes = report?.screenshotPngBytes
                    if (bytes != null && ModelCapability.VISION in activeModel.capabilities) {
                        val bmp = runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size) }.getOrNull()
                        if (bmp != null) {
                            add(ChatAttachment(name = "preview_screenshot.png", mimeType = "image/png", bytes = bytes, bitmap = bmp))
                        }
                    }
                }
                val visualRepairPrompt = buildString {
                    append("I just rendered \"${primaryCreation.project.title}\" in Android WebView and audited its layout & quality")
                    if (visualAttachments.isNotEmpty()) append(" (screenshot attached)")
                    append(". The automated inspection caught these real issues:\n")
                    append(combinedDiag).append("\n\n")
                    append("Fix every issue above while keeping all existing features, art direction, CSS, controls, and audio. ")
                    append("Use Android 8.1 safe CSS (`height: 100%; height: 100vh;` alongside `var(--aio-vh, 100vh)`), keep active controls & bottom sheet accents vivid against the canvas (no stark white defaults or overlapping HUDs), and paint a rich animated first frame immediately behind any modal. ")
                    append("CRITICAL: Return ONLY the COMPLETE updated file inside a single ```$fence fence with ZERO prose or commentary inside the fence.\n\n")
                    append("CURRENT COMPLETE SOURCE:\n```$fence\n")
                    append(primaryCreation.rawSource.trim())
                    append("\n```")
                }

                val visAcc = StringBuilder()
                var visFull = ""
                runCatching {
                    activeAdapter.streamChat(
                        NormalizedChatRequest(
                            model = activeModel,
                            messages = listOf(ChatTurn("user", visualRepairPrompt)),
                            systemPrompt = "You are a senior frontend & game rendering engineer reviewing your own live Android WebView screenshot. Return one complete, polished, error-free runnable file inside the code fence with zero commentary.",
                            attachments = visualAttachments,
                            enableSearchGrounding = false,
                            enableHighThinking = false,
                            allowPaidFallback = false
                        )
                    ).collect { ev ->
                        when (ev) {
                            is NormalizedStreamEvent.Status -> Unit
                            is NormalizedStreamEvent.Delta -> if (ev.textDelta.isNotEmpty()) visAcc.append(ev.textDelta)
                            is NormalizedStreamEvent.Completed -> visFull = ev.fullText.ifBlank { visAcc.toString() }
                            is NormalizedStreamEvent.Error -> Unit
                        }
                    }
                }
                val visRepaired = com.example.engine.CreationLibraryHelper
                    .extractCreationsFromMarkdown(visFull.ifBlank { visAcc.toString() })
                    .firstOrNull()
                if (visRepaired != null &&
                    com.example.engine.CreationLibraryHelper.isSafeReplacement(primaryCreation, visRepaired) &&
                    com.example.engine.CreationLibraryHelper.errorCount(visRepaired) <=
                    com.example.engine.CreationLibraryHelper.errorCount(primaryCreation)
                ) {
                    finalContent = com.example.engine.CreationLibraryHelper.replaceCreationFence(
                        markdown = finalContent,
                        original = primaryCreation,
                        replacement = visRepaired
                    )
                    _streamingContent.value = finalContent
                    runCatching {
                        OffscreenCreationInspector.inspectAndCapture(
                            context = container.appContext,
                            compiledHtml = visRepaired.project.htmlContent,
                            contentHash = visRepaired.contentHash
                        )
                    }
                    if (userAskedForReview || currentDeveloperMode) {
                        _compactionNotice.value = report?.playtestSummary?.takeIf { it.isNotBlank() }
                            ?: "Verified creation ready."
                    }
                }
            } else if ((userAskedForReview || currentDeveloperMode) && report?.thumbFile != null) {
                _compactionNotice.value = report.playtestSummary.takeIf { it.isNotBlank() }
                    ?: "Interactive playtest & thumbnail verified."
            }
            finalReasoning = reasoningAcc.toString().trim()
        }

        // 7b. Plan Mode is frozen: never publish blocking plan approval cards.
        _pendingPlanProposal.value = null
        toolExecutor.autoTodoTracker.markAllCompleted()

        // 8. Truthfulness Gate (TRD v22): Run AioStaticValidator before signing off 100%; fail <= 95% if blocking issues exist.
        val verifiedCreations = withContext(Dispatchers.Default) {
            com.example.engine.CreationLibraryHelper.extractCreationsFromMarkdown(finalContent)
        }
        val primaryVerified = verifiedCreations.firstOrNull()
        val staticGateReport = primaryVerified?.let { cr ->
            withContext(Dispatchers.Default) {
                com.example.engine.AioStaticValidator.validate(
                    filePath = cr.storageFileName,
                    rawContent = cr.rawSource,
                    requireEmbeddedIndex = false
                )
            }
        }
        val gateFailed = primaryVerified != null &&
            (primaryVerified.isTruncatedFence || staticGateReport?.passed == false)
        val issueCountForGate = when {
            primaryVerified == null -> 0
            primaryVerified.isTruncatedFence -> maxOf(1, staticGateReport?.blockingErrorCount ?: 1)
            else -> staticGateReport?.blockingErrorCount ?: 0
        }

        if (_roadmapState.value != null && _pendingPlanProposal.value == null &&
            activePlanState.value?.points.isNullOrEmpty()
        ) {
            advanceRoadmapSequential(
                stepLabel = if (gateFailed) {
                    "Verify Failed — $issueCountForGate ${if (issueCountForGate == 1) "issue" else "issues"}"
                } else {
                    "Verified & ready"
                },
                isCompletionStep = true,
                failed = gateFailed
            )
        }
        if (buildJobId.isNotBlank() && (isCreationRequest || primaryVerified != null)) {
                runCatching {
                    container.cloudRuntimeSyncRepository.recordBuildProgress(
                        projectId = projectId,
                        jobId = buildJobId,
                        status = if (gateFailed) "VERIFY_FAILED" else "COMPLETED",
                        currentPhase = "CHECK",
                        focusingOn = if (gateFailed) {
                            "Verify Failed — $issueCountForGate ${if (issueCountForGate == 1) "issue" else "issues"}"
                        } else {
                            "Verified & ready"
                        },
                        progressPercent = if (gateFailed) 95 else 100,
                        issueCount = issueCountForGate,
                        activeVersionHash = primaryVerified?.contentHash.orEmpty()
                    )
                }
            }
        if (turnCheckpointId.isNotBlank() && primaryVerified != null) {
            runCatching {
                container.jamCheckpointCoordinator.markVerificationOutcome(
                    projectId = projectId,
                    checkpointId = turnCheckpointId,
                    passed = !gateFailed,
                    summary = if (gateFailed) {
                        "Verify failed ($issueCountForGate issue(s))"
                    } else {
                        "Verified (${primaryVerified.storageFileName})"
                    }
                )
            }
        }
        if (primaryVerified != null) {
            val convWsId = conversations.value.firstOrNull { it.id == convId }?.workspaceId ?: "ws_ark_studio"
            runCatching {
                container.database.draftBuildDao().upsert(
                    com.example.data.local.DraftBuildEntity(
                        id = "draft_${primaryVerified.storageId}",
                        workspaceId = convWsId,
                        projectId = projectId,
                        title = primaryVerified.project.title,
                        creationType = primaryVerified.project.category.label,
                        status = if (gateFailed) "VERIFY_FAILED" else "READY_UNAPPROVED",
                        entryPath = primaryVerified.storageFileName,
                        rawSource = primaryVerified.rawSource,
                        versionHash = primaryVerified.contentHash,
                        issueCount = issueCountForGate,
                        linkedCreationId = primaryVerified.storageId
                    )
                )
            }
        }

        val recordedByKey = accumulatedToolConfirmations.associateBy { "${it.toolName}:${it.rawJson}" }
        val trailingWriteConfirmations = com.example.engine.AioToolRegistry.extractAllToolInvocations(finalContent)
            .filter { it.category == com.example.engine.ToolCategory.WRITE_OR_EXTERNAL }
            .filterNot { "${it.toolName}:${it.rawJson}" in recordedByKey }
        val writeConfirmations = accumulatedToolConfirmations + trailingWriteConfirmations

        val conv = conversations.value.firstOrNull { it.id == convId }
        val targetWorkspaceId = conv?.workspaceId
            ?: runCatching { container.preferencesStore.preferences.first().activeWorkspaceId }.getOrDefault("ws_default")
        val savedNow = System.currentTimeMillis()
        runCatching {
            val devDao = container.database.devFileDao()
            val cpDao = container.database.creationCheckpointDao()
            val extractedCreationsToSave = withContext(Dispatchers.Default) {
                com.example.engine.CreationLibraryHelper.extractCreationsFromMarkdown(finalContent)
            }
            val allExistingDev = devDao.listAll()
            extractedCreationsToSave.forEach { extracted ->
                val existing = allExistingDev.firstOrNull {
                    it.projectId == projectId && projectId.isNotBlank()
                } ?: allExistingDev.firstOrNull {
                    it.id == extracted.storageId
                } ?: allExistingDev.firstOrNull {
                    it.path.equals(extracted.storageFileName, ignoreCase = true)
                }
                val targetId = existing?.id
                    ?: "creation_${com.example.engine.CreationLibraryHelper.sha256Short(projectId.ifBlank { extracted.contentHash })}"
                val canonicalPath = existing?.path?.takeIf { it.isNotBlank() }
                    ?: com.example.engine.ProjectFileCacheRepository.canonicalCreationPath(
                        title = extracted.project.title,
                        language = extracted.storageLanguage,
                        shortId = projectId.takeLast(6)
                    )
                var latestVer = cpDao.latestVersion(targetId)
                val continuity = AioProjectVersionManager.assessContinuity(
                    previousSource = existing?.content.orEmpty(),
                    newSource = extracted.rawSource
                )
                if (existing != null && existing.content != extracted.rawSource) {
                    runCatching {
                        container.aioSandboxVfs.snapshotBeforeWrite(
                            projectId = projectId,
                            relativePath = canonicalPath,
                            content = existing.content,
                            reason = "Chat revision pre-edit snapshot"
                        )
                    }
                    if (latestVer == 0) {
                        val preEditRecord = AioProjectVersionManager.createVersionRecord(
                            version = 1,
                            title = extracted.project.title,
                            source = existing.content,
                            note = "Pre-edit backup"
                        )
                        cpDao.insert(
                            com.example.data.local.CreationCheckpointEntity(
                                id = "cp_${UUID.randomUUID().toString().take(10)}",
                                creationId = targetId,
                                versionNumber = preEditRecord.versionNumber,
                                title = preEditRecord.title,
                                language = existing.language.ifBlank { extracted.storageLanguage },
                                rawSource = existing.content,
                                note = preEditRecord.changeSummary,
                                createdAtMillis = (savedNow - 1L).coerceAtLeast(0L)
                            )
                        )
                        latestVer = 1
                    }
                }
                val nextVer = (latestVer + 1).coerceAtLeast(existing?.versionNumber ?: 1)
                devDao.upsert(
                    com.example.data.local.DevFileEntity(
                        id = targetId,
                        workspaceId = existing?.workspaceId ?: targetWorkspaceId,
                        path = canonicalPath,
                        language = extracted.storageLanguage,
                        content = extracted.rawSource,
                        updatedAtMillis = savedNow,
                        isStarred = existing?.isStarred ?: false,
                        isPinned = existing?.isPinned ?: false,
                        approvalState = if (gateFailed && existing?.isStarred != true) "VERIFY_FAILED" else (existing?.approvalState ?: "APPROVED"),
                        thumbnailPath = existing?.thumbnailPath.orEmpty(),
                        identityHash = extracted.contentHash,
                        projectId = projectId,
                        versionNumber = nextVer,
                        fileTreeJson = existing?.fileTreeJson ?: "[]"
                    )
                )
                runCatching {
                    container.projectFileCacheRepository.cacheFile(
                        projectId = projectId,
                        path = canonicalPath,
                        content = extracted.rawSource,
                        markRead = true,
                        nowMillis = savedNow
                    )
                    val shouldSyncVfsWorkspace = !preferSingleRunnableOutput ||
                        patchedFilePaths.isNotEmpty() ||
                        isPlanRun ||
                        invokedPlanCreateTool
                    if (shouldSyncVfsWorkspace) {
                        container.aioSandboxVfs.syncSourceFileToVfs(
                            projectId = projectId,
                            rawPath = canonicalPath,
                            content = extracted.rawSource,
                            titleHint = extracted.project.title,
                            advancePatchCounter = existing != null,
                            advanceRevision = existing != null
                        )
                        container.planRoadmapManager.getCachedState(projectId)?.let { trackedPlan ->
                            if ((isPlanRun || invokedPlanCreateTool || activePlanState.value?.points?.isNotEmpty() == true) &&
                                trackedPlan.points.isEmpty() && _roadmapState.value?.steps?.isNotEmpty() == true
                            ) {
                                _roadmapState.value?.let { rm ->
                                    val rmMd = buildString {
                                        append("# Roadmap — ").append(extracted.project.title).append("\n\n")
                                        rm.steps.forEachIndexed { idx, stepTitle ->
                                            append("- [ ] P").append(idx + 1).append(' ').append(stepTitle).append('\n')
                                        }
                                    }
                                    container.aioSandboxVfs.writeDocFile(projectId, "ROADMAP.md", rmMd)
                                }
                            }
                        }
                        val walkthroughMd = buildString {
                            append("# Verification Walkthrough — ").append(extracted.project.title).append("\n\n")
                            append("## Build Verification Status: ").append(if (gateFailed) "FAILED" else "PASSED").append("\n\n")
                            append("### 1. Static Checks & Syntax\n")
                            if (staticGateReport != null) {
                                append("- Status: ").append(if (staticGateReport.passed) "Passed" else "Has Issues").append("\n")
                                append("- Blocking Errors: ").append(staticGateReport.blockingErrorCount).append("\n")
                                append("- Warnings: ").append(staticGateReport.warningCount).append("\n")
                                if (staticGateReport.issues.isNotEmpty()) {
                                    append("- Findings:\n")
                                    staticGateReport.issues.take(5).forEach { issue ->
                                        append("  * ").append(issue.code).append(": ").append(issue.message).append('\n')
                                    }
                                }
                            } else {
                                append("- Static analysis: Clean (0 syntax or tag balance issues)\n")
                            }
                            append("\n### 2. Visual & Structural Inspection\n")
                            append("- Truncation check: ").append(if (extracted.isTruncatedFence) "FENCE TRUNCATED" else "Complete fence intact").append("\n")
                            append("- Content Hash: `").append(extracted.contentHash).append("`\n")
                            append("- Entry Path: `").append(canonicalPath).append("`\n")
                            append("- Language: ").append(extracted.storageLanguage).append("\n")
                            append("\n### 3. Runtime Console & Telemetry\n")
                            append("- Active Version: v").append(nextVer).append("\n")
                            append("- Continuity: ").append(if (continuity.valid) "Intact" else "Break detected: ${continuity.reason}").append("\n")
                            append("- Timestamp: ").append(java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.US).format(java.util.Date(savedNow))).append("\n")
                        }
                        container.aioSandboxVfs.writeDocFile(projectId, "WALKTHROUGH.md", walkthroughMd)
                    }
                }
                val prevCheckpoint = cpDao.listForCreation(targetId).firstOrNull()
                if (prevCheckpoint == null || prevCheckpoint.rawSource != extracted.rawSource) {
                    val baseNote = when {
                        !continuity.valid && !continuity.reason.isNullOrBlank() -> "Continuity warning: ${continuity.reason}"
                        latestVer == 0 -> "Initial generation"
                        else -> "Chat update / polish"
                    }
                    val nextRecord = AioProjectVersionManager.createVersionRecord(
                        version = nextVer,
                        title = extracted.project.title,
                        source = extracted.rawSource,
                        note = baseNote
                    )
                    cpDao.insert(
                        com.example.data.local.CreationCheckpointEntity(
                            id = "cp_${UUID.randomUUID().toString().take(10)}",
                            creationId = targetId,
                            versionNumber = nextRecord.versionNumber,
                            title = nextRecord.title,
                            language = extracted.storageLanguage,
                            rawSource = extracted.rawSource,
                            note = nextRecord.changeSummary,
                            createdAtMillis = savedNow
                        )
                    )
                    cpDao.pruneOldVersions(targetId, keepCount = 12)
                }
                // Maintain 1:1 CreationRegistry and ChatTaskRecord (Spec §§13.2, 15.1)
                runCatching {
                    container.database.creationRegistryDao().upsert(
                        com.example.data.local.CreationRegistryEntity(
                            creationId = targetId,
                            projectId = projectId,
                            title = extracted.project.title,
                            relativeFilePath = canonicalPath,
                            entryPath = canonicalPath,
                            sourceHash = extracted.contentHash,
                            updatedAtMillis = savedNow
                        )
                    )
                    container.database.chatTaskRecordDao().upsert(
                        com.example.data.local.ChatTaskRecordEntity(
                            conversationId = convId,
                            currentRequest = extracted.project.title,
                            lastGoodSnapshotHash = extracted.contentHash,
                            status = if (gateFailed) "BLOCKED" else "COMPLETED",
                            activeCreationId = targetId,
                            updatedAtMillis = savedNow
                        )
                    )
                }
                if (turnCheckpointId.isNotBlank()) {
                    runCatching {
                        container.jamCheckpointCoordinator.recordModifiedFile(projectId, turnCheckpointId, canonicalPath)
                    }
                }
            }

            // Multi-file Dusk workspace sync + bounded Diagnostic Critic Loop
            if (extractedCreationsToSave.isEmpty() &&
                projectId.isNotBlank() &&
                (patchedFilePaths.isNotEmpty() || duskFileMarkers.isNotEmpty())
            ) {
                verifyAndPersistDuskProject(
                    convId = convId,
                    projectId = projectId,
                    buildJobId = buildJobId,
                    preparedAssistantMsgId = preparedAssistantMsgId,
                    citations = citations,
                    activeModel = activeModel,
                    activeAdapter = activeAdapter,
                    systemPrompt = systemPrompt,
                    toolsSchemaString = toolsSchemaString,
                    isPlanRun = isPlanRun,
                    reasoningAcc = reasoningAcc,
                    accumulatedToolConfirmations = accumulatedToolConfirmations,
                    turnCheckpointId = turnCheckpointId,
                    executionProfile = executionProfile,
                    convTitle = conv?.title,
                    allExistingDev = allExistingDev,
                    targetWorkspaceId = targetWorkspaceId,
                    savedNow = savedNow
                )
            }
        }

        val savedCreationsForTrace = com.example.engine.CreationLibraryHelper.extractCreationsFromMarkdown(finalContent)
        savedCreationsForTrace.forEach { ext ->
            val fname = ext.storageFileName.ifBlank { "${ext.project.title}.html" }
            val marker = "**Creating $fname**"
            if (!finalReasoning.contains(marker)) {
                finalReasoning = if (finalReasoning.isBlank()) marker else "$finalReasoning\n$marker"
            }
        }
        val persistedTodos = toolExecutor.autoTodoTracker.items.value
        val persistedTodoMarker = com.example.engine.AutoTodoParser.encodeTraceMarker(persistedTodos)
        if (persistedTodoMarker.isNotBlank()) {
            val cleanedReasoning = com.example.engine.AutoTodoParser.stripTraceMarker(finalReasoning)
            finalReasoning = if (cleanedReasoning.isBlank()) {
                persistedTodoMarker
            } else {
                "$cleanedReasoning\n$persistedTodoMarker"
            }
        }
        val finalTurnSegments = turnTimelineBuilder.markAllDone()
        val persistedSegmentsMarker = com.example.engine.TurnTimelineCodec.encodeTraceMarker(finalTurnSegments)
        if (persistedSegmentsMarker.isNotBlank()) {
            val cleanedForSegments = com.example.engine.TurnTimelineCodec.stripTraceMarker(finalReasoning)
            finalReasoning = if (cleanedForSegments.isBlank()) {
                persistedSegmentsMarker
            } else {
                "$cleanedForSegments\n$persistedSegmentsMarker"
            }
        }

        val tokenEstimate = (finalContent.length / 4).coerceAtLeast(1)
        val citationsJson = if (mediaItems.isNotEmpty()) {
            com.example.ui.components.serializeMessageExtrasJson(citations, mediaItems)
        } else {
            JSONArray().apply {
                citations.forEach { c ->
                    put(JSONObject().apply {
                        put("title", c.title)
                        put("url", c.url)
                    })
                }
            }.toString()
        }

        val allFileMarkers = linkedSetOf<String>().apply {
            addAll(duskFileMarkers)
            if (isEmpty() && patchedFilePaths.isNotEmpty()) {
                patchedFilePaths.take(10).forEach { rel ->
                    val txt = runCatching { container.aioSandboxVfs.readFileContent(projectId, rel) }.getOrNull()
                    if (txt != null) {
                        val lang = com.example.engine.RepoMapBuilder.inferLanguage(rel, txt)
                        add("[[DUSK_FILE:$projectId:$rel|${txt.lines().size}|$lang]]")
                    }
                }
            }
        }

        var cleanedFinalContent = com.example.engine.AioToolRegistry.StreamSanitizer.sanitizeForDisplay(
            rawText = com.example.engine.AioToolRegistry.stripAllToolAndDraftMarkup(finalContent, keepWriteConfirmations = true),
            keepWriteConfirmations = true
        )
        val missingMarkers = allFileMarkers.filterNot { marker -> cleanedFinalContent.contains(marker) }
        if (missingMarkers.isNotEmpty()) {
            cleanedFinalContent = buildString {
                if (cleanedFinalContent.isNotBlank()) append(cleanedFinalContent.trimEnd()).append("\n\n")
                missingMarkers.take(12).forEach { m -> append(m).append('\n') }
            }.trim()
        }
        _activeToolStatus.value = null
        container.database.messageDao().upsert(
            MessageEntity(
                id = preparedAssistantMsgId,
                conversationId = convId,
                role = "assistant",
                content = cleanedFinalContent,
                reasoningTrace = finalReasoning,
                providerId = activeModel.providerId.id,
                modelId = activeModel.id,
                actualModelUsed = actualModelUsed.ifBlank { activeModel.id },
                switchNotice = switchNotice,
                citationsJson = citationsJson,
                tokenCount = tokenEstimate.coerceAtLeast((cleanedFinalContent.length / 4).coerceAtLeast(1)),
                createdAtMillis = savedNow
            )
        )
        if (writeConfirmations.isNotEmpty()) {
            _toolConfirmations.value = _toolConfirmations.value + (preparedAssistantMsgId to writeConfirmations)
        }
        if (conv != null) {
            val smartTitle = deriveConversationTitleIfAuto(
                currentTitle = conv.title,
                userPrompt = latestUserMsg,
                creationTitle = savedCreationsForTrace.firstOrNull()?.project?.title,
                assistantContent = cleanedFinalContent
            )
            container.database.conversationDao().upsert(
                conv.copy(
                    title = smartTitle,
                    updatedAtMillis = savedNow
                )
            )
        }

        // Enqueue Ticket M5 Dreaming Consolidation after creation, patch, or bound project turns
        val hasCachedProject = runCatching {
            container.database.fileCacheDao().listByProject(projectId).isNotEmpty()
        }.getOrDefault(false)
        if (hasCachedProject || savedCreationsForTrace.isNotEmpty() || patchedFilePaths.isNotEmpty() || isCreationRequest) {
            runCatching {
                com.example.engine.DreamingConsolidationWorker.enqueue(
                    context = container.appContext,
                    projectId = projectId,
                    conversationId = convId
                )
            }
        }
    }

    private suspend fun verifyAndPersistDuskProject(
        convId: String,
        projectId: String,
        buildJobId: String,
        preparedAssistantMsgId: String,
        citations: List<GroundingCitation>,
        activeModel: CatalogModel,
        activeAdapter: com.example.ai.ProviderAdapter,
        systemPrompt: String,
        toolsSchemaString: String?,
        isPlanRun: Boolean,
        reasoningAcc: StringBuilder,
        accumulatedToolConfirmations: MutableList<com.example.engine.AioToolInvocation>,
        turnCheckpointId: String,
        executionProfile: com.example.ai.ModelExecutionProfile,
        convTitle: String?,
        allExistingDev: List<com.example.data.local.DevFileEntity>,
        targetWorkspaceId: String,
        savedNow: Long
    ) {
        val devDao = container.database.devFileDao()
        val cpDao = container.database.creationCheckpointDao()
        var compileFiles = container.aioSandboxVfs.readTextFilesForCompile(projectId)
        if (compileFiles.isEmpty()) return

        val vfsManifest = runCatching { container.aioSandboxVfs.readManifest(projectId) }.getOrNull()
        var duskCompileReport = withContext(Dispatchers.Default) {
            com.example.engine.DuskProjectCompiler.compileAndCheck(projectId, compileFiles)
        }
        var entryPath = vfsManifest?.entryPath?.takeIf { it.isNotBlank() && compileFiles.containsKey(it) }
            ?: compileFiles.keys.firstOrNull { p ->
                p.endsWith(".html", true) || p.endsWith(".htm", true) || p.endsWith(".aio", true)
            }
            ?: compileFiles.keys.firstOrNull().orEmpty()
        var entryText = compileFiles[entryPath].orEmpty()
        val projectTitle = vfsManifest?.title?.takeIf { it.isNotBlank() }
            ?: convTitle?.takeIf { it.isNotBlank() && it != "New Chat" }
            ?: entryPath.substringAfterLast('/').ifBlank { projectId }
        val targetId = allExistingDev.firstOrNull { it.projectId == projectId }?.id
            ?: "creation_${com.example.engine.CreationLibraryHelper.sha256Short(projectId)}"
        var sourceHash = com.example.engine.CreationLibraryHelper.sha256Short(
            compileFiles.entries.sortedBy { it.key }.joinToString("\n") { "${it.key}:${it.value}" }
        )

        val isWebBundle = compileFiles.keys.any { p ->
            p.endsWith(".html", true) || p.endsWith(".htm", true) || p.endsWith(".ts", true) || p.endsWith(".js", true)
        }
        var bundleResult = if (isWebBundle) {
            runCatching {
                val specs = compileFiles.entries.map { (p, txt) ->
                    com.example.engine.ProjectFileSpec(
                        path = p,
                        language = com.example.engine.RepoMapBuilder.inferLanguage(p, txt),
                        content = txt
                    )
                }
                com.example.engine.ProjectAssetPackager.bundleSpecs(
                    specs = specs,
                    projectTitle = projectTitle,
                    preferredEntryPath = entryPath
                )
            }.getOrNull()
        } else null

        var inspectReport = bundleResult?.project?.htmlContent?.takeIf { it.length >= 120 }?.let { compiledHtml ->
            runCatching {
                OffscreenCreationInspector.inspectAndCapture(
                    context = container.appContext,
                    compiledHtml = compiledHtml,
                    contentHash = sourceHash,
                    projectIdOrSlug = projectId
                )
            }.getOrNull()
        }

        // Bounded Diagnostic Critic Auto-Repair for multi-file Dusk WebGL / Canvas builds
        val isWebGeminiMulti = activeModel.providerId == ProviderId.GEMINI &&
            currentGeminiConnectionMode == com.example.data.local.GeminiConnectionMode.WEB_SESSION
        if (!isPlanRun && !isWebGeminiMulti) {
            var criticPass = 0
            var criticVerdict = com.example.engine.TurnQualityGateCoordinator.evaluateMultiFileDuskProject(
                projectId = projectId,
                files = compileFiles,
                duskReport = duskCompileReport,
                inspectReport = inspectReport
            )
            while (!criticVerdict.passed && criticPass < executionProfile.maxCriticRepairPasses) {
                criticPass++
                _compactionNotice.value = "Fixing ${criticVerdict.blockingIssueCount} build/runtime issue(s) (pass $criticPass)…"
                appendTimelineStep(reasoningAcc, "Auto-repair pass $criticPass: ${criticVerdict.blockingReasons.firstOrNull().orEmpty().take(90)}")
                val repairMsg = com.example.engine.TurnQualityGateCoordinator.buildMultiFileRepairPrompt(
                    projectId = projectId,
                    verdict = criticVerdict,
                    profile = executionProfile
                )
                val criticOutcome = runAgenticToolLoop(
                    convId = convId,
                    projectId = projectId,
                    preparedAssistantMsgId = preparedAssistantMsgId,
                    initialContent = "",
                    initialReasoning = "",
                    initialCitations = citations,
                    initialToolCalls = emptyList(),
                    requestTurns = listOf(ChatTurn("user", repairMsg)),
                    activeModel = activeModel,
                    activeAdapter = activeAdapter,
                    systemPrompt = systemPrompt,
                    effectiveHighThinking = false,
                    toolsSchemaString = toolsSchemaString,
                    isCreationRequest = true,
                    isPlanRun = false,
                    isApprovedPlanRun = false,
                    reasoningAcc = reasoningAcc,
                    accumulatedToolConfirmations = accumulatedToolConfirmations,
                    allowAutoFallback = false,
                    turnCheckpointId = turnCheckpointId
                )
                if (criticOutcome.patchedFilePaths.isEmpty()) break
                compileFiles = container.aioSandboxVfs.readTextFilesForCompile(projectId)
                duskCompileReport = withContext(Dispatchers.Default) {
                    com.example.engine.DuskProjectCompiler.compileAndCheck(projectId, compileFiles, isExplicitUserRetry = true)
                }
                entryPath = vfsManifest?.entryPath?.takeIf { it.isNotBlank() && compileFiles.containsKey(it) }
                    ?: compileFiles.keys.firstOrNull { p ->
                        p.endsWith(".html", true) || p.endsWith(".htm", true) || p.endsWith(".aio", true)
                    }
                    ?: entryPath
                entryText = compileFiles[entryPath].orEmpty()
                sourceHash = com.example.engine.CreationLibraryHelper.sha256Short(
                    compileFiles.entries.sortedBy { it.key }.joinToString("\n") { "${it.key}:${it.value}" }
                )
                bundleResult = if (isWebBundle) {
                    runCatching {
                        val specs = compileFiles.entries.map { (p, txt) ->
                            com.example.engine.ProjectFileSpec(
                                path = p,
                                language = com.example.engine.RepoMapBuilder.inferLanguage(p, txt),
                                content = txt
                            )
                        }
                        com.example.engine.ProjectAssetPackager.bundleSpecs(specs, projectTitle, preferredEntryPath = entryPath)
                    }.getOrNull()
                } else null
                inspectReport = bundleResult?.project?.htmlContent?.takeIf { it.length >= 120 }?.let { compiledHtml ->
                    runCatching {
                        OffscreenCreationInspector.inspectAndCapture(
                            context = container.appContext,
                            compiledHtml = compiledHtml,
                            contentHash = sourceHash,
                            projectIdOrSlug = projectId
                        )
                    }.getOrNull()
                }
                criticVerdict = com.example.engine.TurnQualityGateCoordinator.evaluateMultiFileDuskProject(
                    projectId = projectId,
                    files = compileFiles,
                    duskReport = duskCompileReport,
                    inspectReport = inspectReport
                )
            }
        }

        val finalMultiVerdict = com.example.engine.TurnQualityGateCoordinator.evaluateMultiFileDuskProject(
            projectId = projectId,
            files = compileFiles,
            duskReport = duskCompileReport,
            inspectReport = inspectReport
        )
        if (turnCheckpointId.isNotBlank()) {
            container.jamCheckpointCoordinator.markVerificationOutcome(
                projectId = projectId,
                checkpointId = turnCheckpointId,
                passed = finalMultiVerdict.passed,
                summary = finalMultiVerdict.summaryLine
            )
        }
        val duskErrorCount = duskCompileReport.findings.count { it.severity == com.example.engine.FindingSeverity.ERROR }
        val duskFailed = !finalMultiVerdict.passed
        val thumbFile = inspectReport?.thumbFile

        val fileTreeArr = JSONArray().apply {
            compileFiles.entries.sortedBy { it.key }.forEach { (p, txt) ->
                put(
                    JSONObject().apply {
                        put("path", p)
                        put("lang", com.example.engine.RepoMapBuilder.inferLanguage(p, txt))
                        put("lines", txt.lines().size)
                        put("hash", com.example.engine.CreationLibraryHelper.sha256Short(txt))
                    }
                )
            }
        }

        val existingDuskDev = allExistingDev.firstOrNull { it.projectId == projectId }
        val effectiveSourceForDev = bundleResult?.project?.htmlContent?.takeIf { it.isNotBlank() } ?: entryText
        val effectiveLang = com.example.engine.RepoMapBuilder.inferLanguage(entryPath, effectiveSourceForDev)
        val nextVer = (cpDao.latestVersion(targetId) + 1).coerceAtLeast(existingDuskDev?.versionNumber ?: 1)

        devDao.upsert(
            com.example.data.local.DevFileEntity(
                id = targetId,
                workspaceId = existingDuskDev?.workspaceId ?: targetWorkspaceId,
                path = entryPath.ifBlank { "$projectTitle.aio" },
                language = effectiveLang,
                content = effectiveSourceForDev,
                updatedAtMillis = savedNow,
                isStarred = existingDuskDev?.isStarred ?: false,
                isPinned = existingDuskDev?.isPinned ?: false,
                approvalState = if (duskFailed && existingDuskDev?.isStarred != true) "VERIFY_FAILED" else (existingDuskDev?.approvalState ?: "APPROVED"),
                thumbnailPath = thumbFile?.absolutePath ?: existingDuskDev?.thumbnailPath.orEmpty(),
                identityHash = sourceHash,
                projectId = projectId,
                versionNumber = nextVer,
                fileTreeJson = fileTreeArr.toString()
            )
        )

        container.aioSandboxVfs.writeDocFile(
            projectId,
            "WALKTHROUGH.md",
            buildString {
                append("# Verification Walkthrough — ").append(projectTitle).append("\n\n")
                append("## Build Verification Status: ").append(if (duskFailed) "FAILED" else "PASSED").append("\n\n")
                append("- Project Kind: ").append(duskCompileReport.projectKind).append("\n")
                append("- Modular Files: ").append(compileFiles.size).append("\n")
                append("- Entry Point: `").append(entryPath).append("`\n")
                append("- Compiler Summary: ").append(duskCompileReport.toCompactSummary()).append("\n")
                if (inspectReport != null) {
                    val diag = inspectReport.diagnosticSummary()
                    if (diag.isNotBlank()) {
                        append("\n## Runtime WebView Check\n").append(diag).append("\n")
                    } else {
                        append("\n## Runtime WebView Check\nClean — zero JS errors, non-blank frame, responsive layout.\n")
                    }
                }
            }
        )

        container.database.draftBuildDao().upsert(
            com.example.data.local.DraftBuildEntity(
                id = "draft_$targetId",
                workspaceId = targetWorkspaceId,
                projectId = projectId,
                title = projectTitle,
                creationType = duskCompileReport.projectKind,
                status = if (duskFailed) "VERIFY_FAILED" else "READY_UNAPPROVED",
                entryPath = entryPath,
                rawSource = effectiveSourceForDev,
                versionHash = sourceHash,
                issueCount = duskErrorCount,
                linkedCreationId = targetId
            )
        )
        container.database.creationRegistryDao().upsert(
            com.example.data.local.CreationRegistryEntity(
                creationId = targetId,
                projectId = projectId,
                title = projectTitle,
                relativeFilePath = entryPath,
                entryPath = entryPath,
                sourceHash = sourceHash,
                updatedAtMillis = savedNow
            )
        )
        container.database.chatTaskRecordDao().upsert(
            com.example.data.local.ChatTaskRecordEntity(
                conversationId = convId,
                currentRequest = projectTitle,
                lastGoodSnapshotHash = sourceHash,
                status = if (duskFailed) "BLOCKED" else "COMPLETED",
                activeCreationId = targetId,
                updatedAtMillis = savedNow
            )
        )
        if (buildJobId.isNotBlank()) {
            container.cloudRuntimeSyncRepository.recordBuildProgress(
                projectId = projectId,
                jobId = buildJobId,
                status = if (duskFailed) "VERIFY_FAILED" else "COMPLETED",
                currentPhase = "CHECK",
                focusingOn = if (duskFailed) "Verify Failed — $duskErrorCount issue(s)" else "Verified (${compileFiles.size} files)",
                progressPercent = if (duskFailed) 95 else 100,
                issueCount = duskErrorCount,
                activeVersionHash = sourceHash
            )
        }
    }

    private fun deriveConversationTitleIfAuto(
        currentTitle: String,
        userPrompt: String,
        creationTitle: String?,
        assistantContent: String
    ): String {
        val cleanCur = currentTitle.trim()
        val isAutoPlaceholder = cleanCur.isBlank() ||
            cleanCur.equals("New Chat", ignoreCase = true) ||
            cleanCur.equals("Multimodal Thread", ignoreCase = true) ||
            userPrompt.trim().startsWith(cleanCur.removeSuffix("…"), ignoreCase = true)
        if (!isAutoPlaceholder) return currentTitle

        val explicitCreation = creationTitle?.trim()?.takeIf { it.length in 3..42 }
        if (explicitCreation != null) return explicitCreation

        val heading = Regex("""(?m)^#{1,3}\s+([^\n]{3,42})$""")
            .find(assistantContent)?.groupValues?.getOrNull(1)
            ?.replace(Regex("""[*_`#]+"""), "")
            ?.trim()
            ?.takeIf { it.length in 3..42 && !it.startsWith("Step ", ignoreCase = true) }
        if (heading != null) return heading

        val stopWords = setOf(
            "the", "a", "an", "and", "or", "for", "with", "to", "of", "in", "on", "me", "my",
            "build", "create", "make", "please", "can", "you", "help", "write"
        )
        val words = userPrompt.replace(Regex("""```[\s\S]*?```"""), " ")
            .replace(Regex("""[^a-zA-Z0-9\s'-]"""), " ")
            .split(Regex("""\s+"""))
            .filter { it.length >= 2 }
        val keywords = words.filterNot { it.lowercase() in stopWords }.ifEmpty { words }.take(5)
        val derived = keywords.joinToString(" ") { w ->
            w.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
        }.trim().take(42)
        return derived.ifBlank { cleanCur.ifBlank { "AIO Session" } }
    }

    private fun appendSupplementalTurn(
        turns: List<ChatTurn>,
        activeCreation: ActiveCreationSource?,
        webContextBlock: String
    ): List<ChatTurn> {
        if (turns.isEmpty()) return turns
        val parts = buildList {
            if (activeCreation != null) add(CreationSourceTracker.buildFullSourceEditInstruction(activeCreation))
            if (webContextBlock.isNotBlank()) add(webContextBlock)
        }
        if (parts.isEmpty()) return turns
        val mutable = turns.toMutableList()
        val last = mutable.last()
        mutable[mutable.lastIndex] = last.copy(content = parts.joinToString("\n\n") + "\n\n" + last.content)
        return mutable
    }

    private fun mergeCitations(
        primary: List<GroundingCitation>,
        secondary: List<GroundingCitation>
    ): List<GroundingCitation> {
        if (primary.isEmpty()) return secondary
        if (secondary.isEmpty()) return primary
        val map = linkedMapOf<String, GroundingCitation>()
        primary.forEach { map.putIfAbsent(it.url, it) }
        secondary.forEach { map.putIfAbsent(it.url, it) }
        return map.values.toList()
    }

    private fun toolSchemaPromptSuffix(
        compactForVoice: Boolean = false,
        includeCreationCatalog: Boolean = !compactForVoice,
        includeDeviceActions: Boolean = true
    ): String = buildString {
        if (includeDeviceActions) {
            append("\n\nReal Android Device Actions (emit inside ```aio-action {JSON}``` whenever relevant): ")
            append("{\"type\":\"play_music\",\"query\":\"song or playlist\",\"artist\":\"optional\",\"app\":\"optional e.g. Spotify|YouTube Music\"}, ")
            append("{\"type\":\"media_control\",\"command\":\"play|pause|toggle|next|previous|stop\"}, ")
            append("{\"type\":\"open_app\",\"app\":\"Spotify\"}, ")
            append("{\"type\":\"open_app_settings\",\"app\":\"App Name\"} (opens App Info for Force Stop/Clear Cache), ")
            append("{\"type\":\"open_play_store\",\"app\":\"App Name\"} (check crash-fix updates), ")
            append("{\"type\":\"device_diagnostics\"} (live RAM/storage/battery/thermal card), ")
            append("{\"type\":\"open_settings\",\"section\":\"wifi|bluetooth|battery|storage|display|sound|notifications|apps|location|main\"}, ")
            append("{\"type\":\"search_web\",\"query\":\"...\"}, ")
            append("{\"type\":\"search_youtube\",\"query\":\"...\"}, ")
            append("{\"type\":\"open_url\",\"url\":\"https://...\"}, ")
            append("{\"type\":\"navigate_maps\",\"destination\":\"...\"}, ")
            append("{\"type\":\"set_alarm\",\"hour\":7,\"minute\":30,\"message\":\"\"}, ")
            append("{\"type\":\"set_timer\",\"seconds\":300,\"message\":\"\"}, ")
            append("{\"type\":\"add_calendar_event\",\"title\":\"\",\"startIso\":\"2026-12-06T10:00\",\"durationMinutes\":60,\"location\":\"\"}, ")
            append("{\"type\":\"send_email\",\"to\":\"\",\"subject\":\"\",\"body\":\"\"}, ")
            append("{\"type\":\"draft_sms\",\"to\":\"\",\"body\":\"\"}, ")
            append("{\"type\":\"dial\",\"number\":\"\"}, ")
            append("{\"type\":\"flashlight\",\"state\":\"on|off|toggle\"}, ")
            append("{\"type\":\"volume\",\"direction\":\"up|down|mute|unmute\"}, ")
            append("{\"type\":\"copy_text\",\"text\":\"\"}, ")
            append("{\"type\":\"share_text\",\"text\":\"\"}.")
        }
        if (!compactForVoice && includeCreationCatalog) {
            append("\nWidgets: Checklist ```aio-widget {\"type\":\"checklist\",\"title\":\"\",\"items\":[\"\"]}```, Flashcards ```aio-widget {\"type\":\"flashcards\",\"title\":\"\",\"cards\":[{\"front\":\"\",\"back\":\"\"}]}```.")
            append("\n\n")
            val dm = container.appContext.resources.displayMetrics
            val dpr = dm.density.coerceAtLeast(1f)
            val wCss = (dm.widthPixels / dpr).toInt().coerceAtLeast(320)
            val hCss = (dm.heightPixels / dpr).toInt().coerceAtLeast(480)
            val shortSide = minOf(wCss, hCss)
            val longSide = maxOf(wCss, hCss)
            val orient = if (wCss >= hCss) "landscape" else "portrait"
            val dprLabel = String.format(java.util.Locale.US, "%.2f", dpr)
            val viewportHint = "${shortSide}x${longSide} CSS px portrait (${longSide}x${shortSide} landscape), DPR $dprLabel, currently $orient"
            append(com.example.engine.AioCreationCatalog.creationPrompt(viewportHint))
        }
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
