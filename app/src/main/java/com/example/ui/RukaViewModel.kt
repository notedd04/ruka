package com.example.ui

import android.app.Application
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.RukaApplication
import com.example.data.local.ActivityLogEntity
import com.example.data.local.AiProviderKeyEntity
import com.example.data.local.BotProfileEntity
import com.example.data.local.DiscordContextEventEntity
import com.example.data.local.EmbedCodec
import com.example.data.local.ModRuleEntity
import com.example.data.local.PersonaEntity
import com.example.data.local.RukaMemoryEntity
import com.example.data.local.ScheduledPostEntity
import com.example.data.local.ServerSnapshotEntity
import com.example.data.local.SlashCommandEntity
import com.example.data.local.StepsCodec
import com.example.data.local.TemplateEntity
import com.example.data.local.WebhookEntity
import com.example.data.network.AgentStreamingPreview
import com.example.data.network.AuditChannelInput
import com.example.data.network.AuditOverwriteInput
import com.example.data.network.AuditRoleInput
import com.example.data.network.AwarenessChannelInput
import com.example.data.network.AwarenessCoverageReport
import com.example.data.network.AwarenessEventInput
import com.example.data.network.ChannelReadProbe
import com.example.data.network.ChatModelCompatibilityPolicy
import com.example.data.network.DiscordAwarenessDiagnosticsPolicy
import com.example.data.network.PermissionAuditPolicy
import com.example.data.network.PermissionAuditReport
import com.example.domain.model.ActionExecutionStep
import com.example.domain.model.AiModelOption
import com.example.domain.model.AiProviderType
import com.example.domain.model.BuiltInStudioPresets
import com.example.domain.model.DiscordAuditLogEntry
import com.example.domain.model.DiscordBanInfo
import com.example.domain.model.DiscordBotUser
import com.example.domain.model.DiscordChannelInfo
import com.example.domain.model.DiscordChannelMessage
import com.example.domain.model.DiscordEmbedDraft
import com.example.domain.model.DiscordGuildInfo
import com.example.domain.model.DiscordMemberInfo
import com.example.domain.model.DiscordRoleInfo
import com.example.domain.model.DiscordScheduledEventInfo
import com.example.domain.model.EmbedFieldDraft
import com.example.domain.model.GatewayTelemetry
import com.example.domain.model.ModActionType
import com.example.domain.model.ModTriggerType
import com.example.domain.model.ModelPriceTier
import com.example.domain.model.ReasoningEffort
import com.example.domain.model.RukaAgentMessage
import com.example.domain.model.SandboxMessage
import com.example.domain.model.SlashResponseMode
import com.example.domain.model.StudioAiImageMode
import com.example.service.DiscordGatewayService
import com.example.service.ScheduledPostWorkScheduler
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject

enum class RukaTab(val label: String) {
    HOME("Home"),
    RUKA("Ruka"),
    BOTS("Bots"),
    STUDIO("Studio"),
    LOUNGE("Lounge"),
    VAULT("Vault")
}

enum class StudioDestinationMode {
    WEBHOOK,
    BOT_CHANNEL
}

data class StudioState(
    val destinationMode: StudioDestinationMode = StudioDestinationMode.WEBHOOK,
    val selectedWebhookId: Long? = null,
    val selectedBotId: Long? = null,
    val selectedChannelId: String = "",
    val selectedChannelName: String = "",
    val draft: DiscordEmbedDraft = DiscordEmbedDraft(
        title = "Ruka Broadcast Ready",
        description = "Craft rich embeds, ping roles, or let **Ruka AI** write your next community announcement.",
        colorInt = 0x5865F2,
        footerText = "Sent via Ruka Companion"
    ),
    val pinAfterSend: Boolean = false,
    val isSending: Boolean = false,
    val isAiGenerating: Boolean = false,
    val isGeneratingImage: Boolean = false,
    val lastAiSummary: String = ""
)

data class AwarenessDiagnosticsState(
    val isChecking: Boolean = false,
    val lastCheckedAtMs: Long? = null,
    val probeByChannelId: Map<String, ChannelReadProbe> = emptyMap(),
    val coverageReport: AwarenessCoverageReport? = null
)

data class BotInspectorState(
    val selectedBotId: Long? = null,
    val verifiedUser: DiscordBotUser? = null,
    val guilds: List<DiscordGuildInfo> = emptyList(),
    val channels: List<DiscordChannelInfo> = emptyList(),
    val allChannels: List<DiscordChannelInfo> = emptyList(),
    val roles: List<DiscordRoleInfo> = emptyList(),
    val members: List<DiscordMemberInfo> = emptyList(),
    val channelMessages: List<DiscordChannelMessage> = emptyList(),
    val isLoadingChannelFeed: Boolean = false,
    val guildBans: List<DiscordBanInfo> = emptyList(),
    val isLoadingBans: Boolean = false,
    val isSearchingMembers: Boolean = false,
    val isLoadingDiscord: Boolean = false,
    val sandboxMessages: List<SandboxMessage> = emptyList(),
    val isSandboxThinking: Boolean = false,
    val permissionAuditReport: PermissionAuditReport? = null,
    val auditLogs: List<DiscordAuditLogEntry> = emptyList(),
    val isLoadingAuditLogs: Boolean = false,
    val scheduledEvents: List<DiscordScheduledEventInfo> = emptyList(),
    val isLoadingScheduledEvents: Boolean = false
)

data class RukaAgentUiState(
    val selectedBotId: Long? = null,
    val selectedKeyId: Long? = null,
    val selectedModelOverride: String = "",
    val selectedPersonaId: Long = 1L,
    val autoExecute: Boolean = false,
    val reasoningEffort: ReasoningEffort = ReasoningEffort.AUTO,
    val isWorking: Boolean = false,
    val liveReasoningText: String = "",
    val liveAnswerPreview: String = "",
    val liveProgressLabel: String = "",
    val activeDraftId: Long? = null,
    val liveSteps: List<ActionExecutionStep> = emptyList()
)

class RukaViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as RukaApplication
    private val repo = app.repository
    private val rest = app.discordRest
    private val aiRouter = app.aiRouter
    private val pollinations = app.pollinations
    private val agentEngine = app.agentEngine

    val bots: StateFlow<List<BotProfileEntity>> = repo.bots
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val providerKeys: StateFlow<List<AiProviderKeyEntity>> = repo.providerKeys
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val personas: StateFlow<List<PersonaEntity>> = repo.personas
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val webhooks: StateFlow<List<WebhookEntity>> = repo.webhooks
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val templates: StateFlow<List<TemplateEntity>> = repo.templates
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val logs: StateFlow<List<ActivityLogEntity>> = repo.logs
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val rukaMessages: StateFlow<List<RukaAgentMessage>> = repo.rukaChatMessages
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val memories: StateFlow<List<RukaMemoryEntity>> = repo.memories
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val snapshots: StateFlow<List<ServerSnapshotEntity>> = repo.snapshots
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val scheduledPosts: StateFlow<List<ScheduledPostEntity>> = repo.scheduledPosts
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val activeGatewayBotIds: StateFlow<Set<Long>> = app.gatewayManager.activeBotIds
    val gatewayTelemetry: StateFlow<Map<Long, GatewayTelemetry>> = app.gatewayManager.telemetryByBotId
    private var activeAgentJob: Job? = null
    private var activeAgentDraftId: Long? = null
    private var activeAgentRunToken: Long = 0L
    private var awarenessEventsJob: Job? = null

    private val _awarenessEvents = MutableStateFlow<List<DiscordContextEventEntity>>(emptyList())
    val awarenessEvents: StateFlow<List<DiscordContextEventEntity>> = _awarenessEvents.asStateFlow()

    private val _awarenessDiagnostics = MutableStateFlow(AwarenessDiagnosticsState())
    val awarenessDiagnostics: StateFlow<AwarenessDiagnosticsState> = _awarenessDiagnostics.asStateFlow()

    private val _currentTab = MutableStateFlow(RukaTab.HOME)
    val currentTab: StateFlow<RukaTab> = _currentTab.asStateFlow()

    private val _showLogsOverlay = MutableStateFlow(false)
    val showLogsOverlay: StateFlow<Boolean> = _showLogsOverlay.asStateFlow()

    private val _rukaAgentState = MutableStateFlow(RukaAgentUiState())
    val rukaAgentState: StateFlow<RukaAgentUiState> = _rukaAgentState.asStateFlow()

    private val _studioState = MutableStateFlow(StudioState())
    val studioState: StateFlow<StudioState> = _studioState.asStateFlow()

    private val _inspectorState = MutableStateFlow(BotInspectorState())
    val inspectorState: StateFlow<BotInspectorState> = _inspectorState.asStateFlow()

    private val _bannerMessage = MutableStateFlow<Pair<String, Boolean>?>(null)
    val bannerMessage: StateFlow<Pair<String, Boolean>?> = _bannerMessage.asStateFlow()

    private val _pingingKeyIds = MutableStateFlow<Set<Long>>(emptySet())
    val pingingKeyIds: StateFlow<Set<Long>> = _pingingKeyIds.asStateFlow()

    private val _personaSamplePreview = MutableStateFlow<Pair<Long, String>?>(null)
    val personaSamplePreview: StateFlow<Pair<Long, String>?> = _personaSamplePreview.asStateFlow()

    private val _liveModelsByProvider = MutableStateFlow<Map<String, List<AiModelOption>>>(emptyMap())
    val liveModelsByProvider: StateFlow<Map<String, List<AiModelOption>>> = _liveModelsByProvider.asStateFlow()

    init {
        viewModelScope.launch {
            repo.ensureDefaultPersonas()
            // A process death must not leave a draft stuck in the generating state.
            repo.markAbandonedRukaGenerationsInterrupted()
            // Rebuild durable work from Room in case the queue predates WorkManager scheduling.
            repo.getPendingScheduledPosts().forEach { post ->
                ScheduledPostWorkScheduler.ensureEnqueued(app, post.id, post.scheduledAtMs)
            }
        }
        viewModelScope.launch {
            bots.collect { savedBots ->
                if (_rukaAgentState.value.selectedBotId == null) {
                    savedBots.firstOrNull()?.let { selectAgentBot(it.id) }
                }
            }
        }
    }

    fun selectTab(tab: RukaTab) {
        _currentTab.value = tab
    }

    fun openLogsOverlay() {
        _showLogsOverlay.value = true
    }

    fun closeLogsOverlay() {
        _showLogsOverlay.value = false
    }

    fun dismissBanner() {
        _bannerMessage.value = null
    }

    private fun showBanner(message: String, isError: Boolean = false) {
        _bannerMessage.value = message to isError
    }

    // --- Ruka Autonomous Agent, Memory & Snapshots ---

    fun selectAgentBot(botId: Long) {
        _rukaAgentState.update { it.copy(selectedBotId = botId) }
        awarenessEventsJob?.cancel()
        _awarenessEvents.value = emptyList()
        _awarenessDiagnostics.update {
            it.copy(probeByChannelId = emptyMap(), coverageReport = null, lastCheckedAtMs = null)
        }
        awarenessEventsJob = viewModelScope.launch {
            val bot = repo.getBot(botId) ?: return@launch
            loadGuildStructureIntoInspector(bot)
            refreshAwarenessReport(bot)
            if (bot.watchedGuildId.isNotBlank()) {
                repo.observeDiscordContextEvents(bot.id, bot.watchedGuildId).collect { events ->
                    _awarenessEvents.value = events
                    refreshAwarenessReport(bot)
                }
            }
        }
    }

    private suspend fun refreshAwarenessReport(botOverride: BotProfileEntity? = null) {
        val activeBot = botOverride
            ?: bots.value.firstOrNull { it.id == _rukaAgentState.value.selectedBotId }
            ?: bots.value.firstOrNull()
        if (activeBot == null || activeBot.watchedGuildId.isBlank()) {
            _awarenessDiagnostics.update { it.copy(coverageReport = null) }
            return
        }
        val hasToken = !repo.getBotToken(activeBot.id).isNullOrBlank()
        val isOnline = activeBot.isOnline || app.gatewayManager.isBotActive(activeBot.id)
        val watchedIds = activeBot.watchedChannelIds
            .split(",")
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .toSet()
        val gatewayErrs = logs.value
            .filter { it.category == "GATEWAY" && !it.isSuccess }
            .take(8)
            .map { "${it.title} ${it.detail}" }

        val channels = _inspectorState.value.allChannels
        val events = _awarenessEvents.value
        val probes = _awarenessDiagnostics.value.probeByChannelId
        val report = DiscordAwarenessDiagnosticsPolicy.evaluate(
            channels = channels.map { AwarenessChannelInput(it.id, it.name, it.type, it.parentId) },
            events = events.map { ev ->
                AwarenessEventInput(
                    channelId = ev.channelId,
                    channelName = ev.channelName,
                    eventType = ev.eventType,
                    actorIsBot = ev.actorIsBot,
                    content = ev.content,
                    attachmentsCount = DiscordAwarenessDiagnosticsPolicy.extractIntMetadataField(ev.metadataJson, "attachments"),
                    embedsCount = DiscordAwarenessDiagnosticsPolicy.extractIntMetadataField(ev.metadataJson, "embeds"),
                    createdAt = ev.createdAt
                )
            },
            watchedChannelIds = watchedIds,
            channelProbes = probes,
            hasBotToken = hasToken,
            isGatewayOnline = isOnline,
            recentGatewayErrors = gatewayErrs
        )
        _awarenessDiagnostics.update { it.copy(coverageReport = report) }
    }

    fun runAwarenessCoverageCheck() {
        val activeBot = bots.value.firstOrNull { it.id == _rukaAgentState.value.selectedBotId }
            ?: bots.value.firstOrNull()
        if (activeBot == null || activeBot.watchedGuildId.isBlank()) {
            showBanner("Select a bot and server before checking awareness coverage", isError = true)
            return
        }
        viewModelScope.launch {
            val token = repo.getBotToken(activeBot.id)
            if (token.isNullOrBlank()) {
                refreshAwarenessReport(activeBot)
                showBanner("No bot token stored for ${activeBot.name}", isError = true)
                return@launch
            }
            _awarenessDiagnostics.update { it.copy(isChecking = true) }
            val allCh = rest.fetchAllChannels(token, activeBot.watchedGuildId).data.orEmpty()
            val threads = rest.fetchActiveGuildThreads(token, activeBot.watchedGuildId).data.orEmpty()
            val roles = rest.fetchRoles(token, activeBot.watchedGuildId).data.orEmpty()
            val combinedChannels = (allCh + threads).distinctBy { it.id }

            if (allCh.isNotEmpty()) {
                val permAudit = PermissionAuditPolicy.auditServerAccess(
                    guildName = activeBot.watchedGuildName.ifBlank { activeBot.watchedGuildId },
                    channels = allCh.map { ch ->
                        AuditChannelInput(
                            id = ch.id,
                            name = ch.name,
                            type = ch.type,
                            overwrites = ch.permissionOverwrites.map { ow ->
                                AuditOverwriteInput(ow.id, ow.type, ow.allow, ow.deny)
                            }
                        )
                    },
                    roles = roles.map { r -> AuditRoleInput(r.id, r.name, r.position, r.permissions) }
                )
                _inspectorState.update {
                    it.copy(
                        allChannels = allCh,
                        channels = allCh.filter { ch -> ch.type == 0 || ch.type == 5 },
                        roles = roles,
                        permissionAuditReport = permAudit
                    )
                }
            }

            val watchedIds = activeBot.watchedChannelIds
                .split(",")
                .map { it.trim() }
                .filter { it.isNotBlank() }
                .toSet()
            val readableTargets = combinedChannels
                .filter { it.type == 0 || it.type == 5 || it.type == 11 || it.type == 12 }
                .sortedByDescending { watchedIds.isEmpty() || watchedIds.contains(it.id) }
                .take(10)

            val probes = mutableMapOf<String, ChannelReadProbe>()
            val nowMs = System.currentTimeMillis()
            readableTargets.forEach { ch ->
                val res = rest.fetchRecentMessages(token, ch.id, limit = 5)
                val msgs = res.data.orEmpty()
                val human = msgs.filter { !it.isBot }
                probes[ch.id] = ChannelReadProbe(
                    channelId = ch.id,
                    statusCode = res.statusCode,
                    success = res.success,
                    readableMessageCount = msgs.size,
                    humanNonEmptyCount = human.count { it.content.isNotBlank() },
                    humanEmptyCount = human.count { it.content.isBlank() && it.embedTitles.isEmpty() },
                    checkedAtMs = nowMs,
                    errorMessage = res.errorMessage.orEmpty()
                )
            }

            _awarenessDiagnostics.update {
                it.copy(
                    isChecking = false,
                    lastCheckedAtMs = nowMs,
                    probeByChannelId = probes
                )
            }
            refreshAwarenessReport(activeBot)
            val report = _awarenessDiagnostics.value.coverageReport
            if (report != null) {
                showBanner("Awareness check: ${report.coveragePercent}% observed • ${report.intentStatus.label}")
            }
        }
    }

    fun selectAgentKey(keyId: Long) {
        _rukaAgentState.update { it.copy(selectedKeyId = keyId, selectedModelOverride = "") }
    }

    fun selectAgentModel(modelId: String) {
        _rukaAgentState.update { it.copy(selectedModelOverride = modelId.trim()) }
    }

    fun selectAgentPersona(personaId: Long) {
        _rukaAgentState.update { it.copy(selectedPersonaId = personaId) }
    }

    fun setAgentAutoExecute(enabled: Boolean) {
        _rukaAgentState.update { it.copy(autoExecute = enabled) }
    }

    fun setAgentReasoningEffort(effort: ReasoningEffort) {
        _rukaAgentState.update { it.copy(reasoningEffort = effort) }
    }

    fun clearAgentChat() {
        viewModelScope.launch {
            repo.clearRukaChat()
            _rukaAgentState.update { it.copy(liveSteps = emptyList(), liveReasoningText = "") }
            showBanner("Cleared Ruka chat history")
        }
    }

    fun stopRukaAgentGeneration() {
        if (!_rukaAgentState.value.isWorking) return
        val stoppingToken = activeAgentRunToken
        val stoppingJob = activeAgentJob
        _rukaAgentState.update {
            it.copy(liveProgressLabel = "Stopping and saving the interrupted draft…")
        }
        showBanner("Stopping Ruka and saving the partial response…")
        stoppingJob?.cancel()
        viewModelScope.launch {
            stoppingJob?.join()
            // The generation's NonCancellable finally block commits the draft before
            // join() returns. This fallback only handles cancellation before its body starts.
            if (stoppingToken == activeAgentRunToken && _rukaAgentState.value.isWorking) {
                _rukaAgentState.update {
                    it.copy(
                        isWorking = false,
                        activeDraftId = null,
                        liveProgressLabel = "",
                        liveAnswerPreview = "",
                        liveSteps = emptyList()
                    )
                }
            }
        }
    }

    fun pushImageUrlToStudio(imageUrl: String, isThumbnail: Boolean = false) {
        val clean = imageUrl.trim()
        if (clean.isBlank()) return
        _studioState.update { state ->
            state.copy(
                draft = if (isThumbnail) {
                    state.draft.copy(hasEmbed = true, thumbnailUrl = clean)
                } else {
                    state.draft.copy(hasEmbed = true, imageUrl = clean)
                }
            )
        }
        _currentTab.value = RukaTab.STUDIO
        showBanner("Loaded Pollinations image into Embed Studio")
    }

    fun regenerateLastRukaReply() {
        if (_rukaAgentState.value.isWorking) return
        val msgs = rukaMessages.value
        val lastUserIdx = msgs.indexOfLast { it.isUser }
        if (lastUserIdx == -1) return
        val lastPrompt = msgs[lastUserIdx].text
        val toDelete = msgs.drop(lastUserIdx).map { it.id }
        viewModelScope.launch {
            toDelete.forEach { repo.deleteRukaChatMessage(it) }
            sendRukaAgentCommand(lastPrompt)
        }
    }

    fun sendRukaAgentCommand(rawPrompt: String) {
        val prompt = rawPrompt.trim()
        if (prompt.isBlank()) return

        val state = _rukaAgentState.value
        val activeBot = bots.value.firstOrNull { it.id == state.selectedBotId } ?: bots.value.firstOrNull()
        val keyId = state.selectedKeyId ?: activeBot?.assignedProviderKeyId ?: providerKeys.value.firstOrNull()?.id
        val personaId = state.selectedPersonaId
        val conversationSnapshot = rukaMessages.value

        activeAgentJob?.cancel()
        activeAgentRunToken += 1L
        val runToken = activeAgentRunToken
        _rukaAgentState.update {
            it.copy(
                isWorking = true,
                liveSteps = emptyList(),
                liveReasoningText = "",
                liveAnswerPreview = "",
                liveProgressLabel = "Starting a new turn…",
                activeDraftId = null
            )
        }

        activeAgentJob = viewModelScope.launch {
            repo.appendRukaChatMessage(isUser = true, text = prompt)
            val draftId = repo.appendRukaChatMessage(
                isUser = false,
                text = "",
                generationStatus = "STREAMING",
                generationPrompt = prompt
            )
            activeAgentDraftId = draftId
            _rukaAgentState.update { it.copy(activeDraftId = draftId, liveProgressLabel = "Understanding your request…") }

            var streamedReply = ""
            var streamedTrace = ""
            val streamedSteps = mutableListOf<ActionExecutionStep>()
            val writeMutex = kotlinx.coroutines.sync.Mutex()
            var lastPersistedAt = 0L
            var lastPersistedSize = 0
            val persistenceJobs = mutableListOf<Job>()

            suspend fun awaitPendingDraftWrites() {
                while (true) {
                    val pending = synchronized(persistenceJobs) {
                        persistenceJobs.toList().also { persistenceJobs.clear() }
                    }
                    if (pending.isEmpty()) break
                    pending.forEach { it.join() }
                }
            }

            fun persistDraft(force: Boolean = false) {
                val now = System.currentTimeMillis()
                val size = streamedReply.length + streamedTrace.length + streamedSteps.size * 32
                if (!force && now - lastPersistedAt < 900L && size - lastPersistedSize < 100) return
                lastPersistedAt = now
                lastPersistedSize = size
                val replySnapshot = streamedReply
                val traceSnapshot = streamedTrace
                val stepsSnapshot = streamedSteps.toList()
                val writeJob = viewModelScope.launch {
                    writeMutex.withLock {
                        repo.updateRukaGeneration(
                            id = draftId,
                            text = replySnapshot,
                            reasoningText = traceSnapshot,
                            generationStatus = "STREAMING",
                            steps = stepsSnapshot
                        )
                    }
                }
                synchronized(persistenceJobs) { persistenceJobs.add(writeJob) }
            }

            try {
                val keyEntity = keyId?.let { repo.getProviderKeyEntity(it) }
                val apiKey = keyId?.let { repo.getProviderApiKey(it) }
                val persona = repo.getPersona(personaId) ?: personas.value.firstOrNull()

                if (keyEntity == null || apiKey == null || persona == null) {
                    val message = "Add an AI Provider Key (like your OpenRouter key) in the AI Vault tab first so I can think!"
                    writeMutex.withLock {
                        repo.updateRukaGeneration(
                            id = draftId,
                            text = message,
                            reasoningText = "",
                            generationStatus = "FAILED"
                        )
                    }
                    return@launch
                }

                val baseBot = activeBot ?: BotProfileEntity(name = "Ruka")
                val effectiveModel = state.selectedModelOverride.ifBlank {
                    if (state.selectedKeyId == null || state.selectedKeyId == activeBot?.assignedProviderKeyId) {
                        baseBot.assignedModelId
                    } else ""
                }
                val botToUse = baseBot.copy(assignedModelId = effectiveModel)
                val history = conversationSnapshot
                    .filter {
                        it.text.isNotBlank() &&
                            it.generationStatus != "FAILED" &&
                            it.generationStatus != "STREAMING" &&
                            !ChatModelCompatibilityPolicy.isFailureExplanation(it.text)
                    }
                    .takeLast(persona.memoryTurns)
                    .map { message ->
                        SandboxMessage(
                            isUser = message.isUser,
                            authorName = if (message.isUser) "You" else "Ruka",
                            text = message.text
                        )
                    }

                _rukaAgentState.update { it.copy(liveProgressLabel = "Checking context…") }
                val outcome = agentEngine.runNaturalCommand(
                    userPrompt = prompt,
                    bot = botToUse,
                    guildId = botToUse.watchedGuildId,
                    keyEntity = keyEntity,
                    apiKey = apiKey,
                    persona = persona,
                    conversationHistory = history,
                    autoExecute = state.autoExecute,
                    reasoningEffort = state.reasoningEffort,
                    onReasoningStream = { trace ->
                        streamedTrace = trace
                        _rukaAgentState.update { current ->
                            current.copy(
                                liveReasoningText = trace,
                                liveProgressLabel = "Working through the request…"
                            )
                        }
                        persistDraft()
                    },
                    onAnswerStream = { rawAnswer ->
                        streamedReply = AgentStreamingPreview.extractReply(rawAnswer)
                        _rukaAgentState.update { current ->
                            current.copy(
                                liveAnswerPreview = streamedReply,
                                liveProgressLabel = "Writing the response…"
                            )
                        }
                        persistDraft()
                    },
                    onStepProgress = { step ->
                        streamedSteps.add(step)
                        _rukaAgentState.update { current ->
                            current.copy(
                                liveSteps = streamedSteps.toList(),
                                liveProgressLabel = "Working on Discord (${streamedSteps.size} completed)…"
                            )
                        }
                        persistDraft(force = true)
                    }
                )

                // Every streamed snapshot must finish before the terminal status is written.
                // Otherwise a delayed STREAMING write can overwrite COMPLETE/INTERRUPTED.
                awaitPendingDraftWrites()
                val partialReply = outcome.partialResponseText.ifBlank { streamedReply }
                val finalStatus = when {
                    outcome.success -> "COMPLETE"
                    partialReply.isNotBlank() -> "INTERRUPTED"
                    else -> "FAILED"
                }
                val finalText = if (outcome.success) outcome.replyText else partialReply.ifBlank { outcome.replyText }
                writeMutex.withLock {
                    repo.updateRukaGeneration(
                        id = draftId,
                        text = finalText,
                        reasoningText = outcome.reasoningText.ifBlank { streamedTrace },
                        generationStatus = finalStatus,
                        steps = outcome.steps,
                        plannedActionsJson = outcome.plannedActionsJson,
                        modelLabel = "${keyEntity.label} • ${outcome.modelUsed}",
                        latencyMs = outcome.latencyMs
                    )
                }
                if (!outcome.success && partialReply.isNotBlank()) {
                    showBanner("The response stopped early. Ruka saved the partial draft so you can continue it.", isError = true)
                }
                if (outcome.steps.isNotEmpty() && outcome.plannedActionsJson.isBlank() && botToUse.watchedGuildId.isNotBlank()) {
                    loadGuildStructureIntoInspector(botToUse)
                }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                withContext(kotlinx.coroutines.NonCancellable) {
                    awaitPendingDraftWrites()
                    writeMutex.withLock {
                        repo.updateRukaGeneration(
                            id = draftId,
                            text = streamedReply,
                            reasoningText = streamedTrace,
                            generationStatus = "INTERRUPTED",
                            steps = streamedSteps.toList()
                        )
                    }
                }
                throw cancelled
            } catch (error: Exception) {
                awaitPendingDraftWrites()
                writeMutex.withLock {
                    repo.updateRukaGeneration(
                        id = draftId,
                        text = streamedReply.ifBlank { "Ruka's response was interrupted: ${error.message ?: "connection error"}" },
                        reasoningText = streamedTrace,
                        generationStatus = if (streamedReply.isBlank()) "FAILED" else "INTERRUPTED",
                        steps = streamedSteps.toList()
                    )
                }
                showBanner("Ruka saved the interrupted response instead of losing it.", isError = true)
            } finally {
                if (activeAgentDraftId == draftId) {
                    activeAgentDraftId = null
                }
                // A cancelled older turn must never clear the UI state of a newer turn.
                if (runToken == activeAgentRunToken) {
                    activeAgentJob = null
                    _rukaAgentState.update {
                        it.copy(
                            isWorking = false,
                            activeDraftId = null,
                            liveAnswerPreview = "",
                            liveProgressLabel = "",
                            liveSteps = emptyList()
                        )
                    }
                }
            }
        }
    }

    fun continueInterruptedRukaMessage(messageId: Long) {
        if (_rukaAgentState.value.isWorking) return
        viewModelScope.launch {
            val interrupted = repo.getRukaChatMessage(messageId) ?: return@launch
            if (interrupted.isUser || interrupted.generationStatus !in setOf("INTERRUPTED", "FAILED")) return@launch
            val originalPrompt = interrupted.generationPrompt.ifBlank { "Continue the previous conversation." }
            val partial = interrupted.text.take(7000)
            val resumePrompt = buildString {
                append("Continue the interrupted response to my original request. Do not restart or repeat material already present in the partial reply. ")
                append("Re-check saved operation history and current Discord state before any action; do not repeat completed side effects. ")
                append("Return the complete response in Ruka's normal agent JSON format.\n\n")
                append("Original request:\n").append(originalPrompt.take(5000)).append("\n\n")
                append("Partial reply already displayed (continue from it, do not quote it back):\n").append(partial)
            }
            sendRukaAgentCommand(resumePrompt)
        }
    }

    fun executePlannedRukaMessage(messageId: Long) {
        val state = _rukaAgentState.value
        val activeBot = bots.value.firstOrNull { it.id == state.selectedBotId } ?: bots.value.firstOrNull()
        if (activeBot == null || activeBot.watchedGuildId.isBlank()) {
            showBanner("Select a verified bot and target server first", isError = true)
            return
        }
        val keyId = state.selectedKeyId ?: activeBot.assignedProviderKeyId ?: providerKeys.value.firstOrNull()?.id
        _rukaAgentState.update { it.copy(isWorking = true, liveSteps = emptyList()) }

        viewModelScope.launch {
            val entity = repo.getRukaChatMessage(messageId)
            val keyEntity = keyId?.let { repo.getProviderKeyEntity(it) }
            val apiKey = keyId?.let { repo.getProviderApiKey(it) }
            val persona = repo.getPersona(state.selectedPersonaId) ?: personas.value.firstOrNull()
            if (entity == null || entity.plannedActionsJson.isBlank() || keyEntity == null || apiKey == null || persona == null) {
                _rukaAgentState.update { it.copy(isWorking = false) }
                showBanner("Unable to run planned actions (missing key or plan)", isError = true)
                return@launch
            }
            val (steps, appendix) = agentEngine.executePlannedActionsBatch(
                plannedActionsJson = entity.plannedActionsJson,
                bot = activeBot,
                guildId = activeBot.watchedGuildId,
                keyEntity = keyEntity,
                apiKey = apiKey,
                persona = persona,
                onStepProgress = { step ->
                    _rukaAgentState.update { cur -> cur.copy(liveSteps = cur.liveSteps + step) }
                }
            )
            _rukaAgentState.update { it.copy(isWorking = false, liveSteps = emptyList()) }
            val updatedText = if (appendix.isNotBlank()) "${entity.text}\n\n$appendix" else entity.text
            repo.updateRukaChatMessage(
                entity.copy(
                    text = updatedText,
                    stepsJson = StepsCodec.toJson(steps),
                    plannedActionsJson = ""
                )
            )
            loadGuildStructureIntoInspector(activeBot)
            showBanner("Executed ${steps.count { it.success }}/${steps.size} planned actions!")
        }
    }

    fun saveRukaMemory(guildId: String, title: String, fact: String) {
        if (fact.isBlank()) return
        viewModelScope.launch {
            repo.saveMemory(
                RukaMemoryEntity(
                    guildId = guildId,
                    title = title.trim().ifBlank { "Server Preference" },
                    fact = fact.trim(),
                    isPinned = true
                )
            )
            showBanner("Saved to Ruka's memory")
        }
    }

    fun toggleMemoryPin(memory: RukaMemoryEntity) {
        viewModelScope.launch {
            repo.updateMemory(memory.copy(isPinned = !memory.isPinned))
        }
    }

    fun deleteMemory(id: Long) {
        viewModelScope.launch { repo.deleteMemory(id) }
    }

    fun loadActiveAgentServerStructure() {
        val bot = bots.value.firstOrNull { it.id == _rukaAgentState.value.selectedBotId }
            ?: bots.value.firstOrNull()
        if (bot == null || bot.watchedGuildId.isBlank()) {
            showBanner("Pick a bot with a target server first", isError = true)
            return
        }
        viewModelScope.launch {
            loadGuildStructureIntoInspector(bot)
        }
    }

    private suspend fun loadGuildStructureIntoInspector(bot: BotProfileEntity) {
        val token = repo.getBotToken(bot.id) ?: return
        if (bot.watchedGuildId.isBlank()) return
        _inspectorState.update { it.copy(isLoadingDiscord = true) }
        val allChRes = rest.fetchAllChannels(token, bot.watchedGuildId)
        val rolesRes = rest.fetchRoles(token, bot.watchedGuildId)
        val all = allChRes.data.orEmpty()
        val roles = rolesRes.data.orEmpty()
        val permAudit = if (all.isNotEmpty() || roles.isNotEmpty()) {
            PermissionAuditPolicy.auditServerAccess(
                guildName = bot.watchedGuildName.ifBlank { bot.watchedGuildId },
                channels = all.map { ch ->
                    AuditChannelInput(
                        id = ch.id,
                        name = ch.name,
                        type = ch.type,
                        overwrites = ch.permissionOverwrites.map { ow ->
                            AuditOverwriteInput(ow.id, ow.type, ow.allow, ow.deny)
                        }
                    )
                },
                roles = roles.map { r -> AuditRoleInput(r.id, r.name, r.position, r.permissions) }
            )
        } else null
        _inspectorState.update {
            it.copy(
                isLoadingDiscord = false,
                allChannels = all,
                channels = all.filter { ch -> ch.type == 0 || ch.type == 5 },
                roles = roles,
                permissionAuditReport = permAudit
            )
        }
        if (bot.id == _rukaAgentState.value.selectedBotId) {
            refreshAwarenessReport(bot)
        }
    }

    fun hideChannelFromEveryone(bot: BotProfileEntity, channelId: String, hide: Boolean = true) {
        if (bot.watchedGuildId.isBlank()) return
        viewModelScope.launch {
            val token = repo.getBotToken(bot.id) ?: return@launch
            val res = rest.setChannelViewPermission(token, channelId, bot.watchedGuildId, hideFromTarget = hide)
            if (res.success) {
                loadGuildStructureIntoInspector(bot)
                showBanner(if (hide) "Hid channel from @everyone" else "Restored @everyone view access")
            } else {
                showBanner(res.errorMessage ?: "Permission overwrite update failed", isError = true)
            }
        }
    }

    fun fetchGuildAuditLogs(bot: BotProfileEntity) {
        if (bot.watchedGuildId.isBlank()) return
        viewModelScope.launch {
            val token = repo.getBotToken(bot.id) ?: return@launch
            _inspectorState.update { it.copy(isLoadingAuditLogs = true) }
            val res = rest.fetchAuditLog(token, bot.watchedGuildId, limit = 15)
            _inspectorState.update {
                it.copy(
                    isLoadingAuditLogs = false,
                    auditLogs = res.data.orEmpty()
                )
            }
            if (!res.success) {
                showBanner(res.errorMessage ?: "Could not load audit logs", isError = true)
            }
        }
    }

    fun fetchGuildScheduledEvents(bot: BotProfileEntity) {
        if (bot.watchedGuildId.isBlank()) return
        viewModelScope.launch {
            val token = repo.getBotToken(bot.id) ?: return@launch
            _inspectorState.update { it.copy(isLoadingScheduledEvents = true) }
            val res = rest.fetchScheduledEvents(token, bot.watchedGuildId)
            _inspectorState.update {
                it.copy(
                    isLoadingScheduledEvents = false,
                    scheduledEvents = res.data.orEmpty()
                )
            }
            if (!res.success) {
                showBanner(res.errorMessage ?: "Could not load scheduled events", isError = true)
            }
        }
    }

    fun cancelGuildScheduledEvent(bot: BotProfileEntity, eventId: String) {
        if (bot.watchedGuildId.isBlank() || eventId.isBlank()) return
        viewModelScope.launch {
            val token = repo.getBotToken(bot.id) ?: return@launch
            val res = rest.cancelScheduledEvent(token, bot.watchedGuildId, eventId)
            if (res.success) {
                _inspectorState.update { cur ->
                    cur.copy(scheduledEvents = cur.scheduledEvents.filterNot { it.id == eventId })
                }
                showBanner("Cancelled scheduled event")
            } else {
                showBanner(res.errorMessage ?: "Could not cancel scheduled event", isError = true)
            }
        }
    }

    fun captureServerSnapshot() {
        val bot = bots.value.firstOrNull { it.id == _rukaAgentState.value.selectedBotId }
            ?: bots.value.firstOrNull { it.id == _inspectorState.value.selectedBotId }
            ?: bots.value.firstOrNull()
        if (bot == null || bot.watchedGuildId.isBlank()) {
            showBanner("Select a bot and server before saving a snapshot", isError = true)
            return
        }
        viewModelScope.launch {
            val token = repo.getBotToken(bot.id)
            if (token.isNullOrBlank()) {
                showBanner("Bot token missing", isError = true)
                return@launch
            }
            val channels = rest.fetchAllChannels(token, bot.watchedGuildId).data.orEmpty()
            val roles = rest.fetchRoles(token, bot.watchedGuildId).data.orEmpty()
            val json = JSONObject().apply {
                put("guildId", bot.watchedGuildId)
                put("guildName", bot.watchedGuildName)
                val chArr = JSONArray()
                channels.forEach { c ->
                    chArr.put(JSONObject().apply {
                        put("id", c.id)
                        put("name", c.name)
                        put("type", c.type)
                        put("parentId", c.parentId ?: "")
                        put("topic", c.topic ?: "")
                    })
                }
                put("channels", chArr)
                val rArr = JSONArray()
                roles.filter { it.name != "@everyone" }.forEach { r ->
                    rArr.put(JSONObject().apply {
                        put("name", r.name)
                        put("color", r.color)
                    })
                }
                put("roles", rArr)
            }.toString()

            val cats = channels.count { it.type == 4 }
            val nonCats = channels.count { it.type != 4 }
            repo.saveSnapshot(
                ServerSnapshotEntity(
                    guildId = bot.watchedGuildId,
                    guildName = bot.watchedGuildName.ifBlank { bot.watchedGuildId },
                    summary = "$cats categories, $nonCats channels, ${roles.size} roles",
                    snapshotJson = json
                )
            )
            showBanner("Saved server snapshot for ${bot.watchedGuildName.ifBlank { "server" }}")
        }
    }

    fun restoreServerSnapshot(snapshot: ServerSnapshotEntity) {
        val selectedBotId = _rukaAgentState.value.selectedBotId
        val bot = bots.value.firstOrNull { it.id == selectedBotId && it.watchedGuildId == snapshot.guildId }
            ?: bots.value.firstOrNull { it.watchedGuildId == snapshot.guildId }
        if (bot == null) {
            showBanner("No configured bot is linked to ${snapshot.guildName}. Select a bot that belongs to this server first.", isError = true)
            return
        }
        viewModelScope.launch {
            val token = repo.getBotToken(bot.id)
            if (token.isNullOrBlank()) {
                showBanner("Missing bot token", isError = true)
                return@launch
            }
            val root = runCatching { JSONObject(snapshot.snapshotJson) }.getOrNull() ?: return@launch
            val existing = rest.fetchAllChannels(token, snapshot.guildId).data.orEmpty()
            val existingKeys = existing.map { "${it.type}:${it.name.lowercase()}" }.toMutableSet()
            val catIdByOldId = mutableMapOf<String, String>()
            existing.filter { it.type == 4 }.forEach { catIdByOldId[it.id] = it.id }

            val chArr = root.optJSONArray("channels") ?: JSONArray()
            var created = 0
            // Categories first
            for (i in 0 until chArr.length()) {
                val c = chArr.optJSONObject(i) ?: continue
                if (c.optInt("type") == 4) {
                    val name = c.optString("name")
                    val match = existing.firstOrNull { it.type == 4 && it.name.equals(name, ignoreCase = true) }
                    if (match != null) {
                        catIdByOldId[c.optString("id")] = match.id
                    } else {
                        val res = rest.createChannel(token, snapshot.guildId, name = name, type = 4)
                        if (res.success && res.data != null) {
                            catIdByOldId[c.optString("id")] = res.data.id
                            created++
                        }
                    }
                }
            }
            // Channels second
            for (i in 0 until chArr.length()) {
                val c = chArr.optJSONObject(i) ?: continue
                val type = c.optInt("type")
                if (type == 4) continue
                val name = c.optString("name")
                val channelKey = "$type:${name.lowercase()}"
                if (!existingKeys.contains(channelKey)) {
                    val mappedParent = catIdByOldId[c.optString("parentId")]
                    val topic = c.optString("topic").ifBlank { null }
                    val res = rest.createChannel(token, snapshot.guildId, name, type, mappedParent, topic)
                    if (res.success) {
                        existingKeys.add(channelKey)
                        created++
                    }
                }
            }
            loadGuildStructureIntoInspector(bot)
            showBanner("Restored $created missing channels/categories from snapshot")
        }
    }

    fun deleteSnapshot(id: Long) {
        viewModelScope.launch { repo.deleteSnapshot(id) }
    }

    // --- Bot Management & Inspector ---

    fun openBotDetail(botId: Long) {
        _inspectorState.update {
            it.copy(
                selectedBotId = botId,
                verifiedUser = null,
                guilds = emptyList(),
                channels = emptyList(),
                allChannels = emptyList(),
                roles = emptyList(),
                sandboxMessages = emptyList()
            )
        }
        viewModelScope.launch {
            val bot = repo.getBot(botId)
            val token = repo.getBotToken(botId)
            if (bot != null && !token.isNullOrBlank()) {
                val guildsRes = rest.fetchGuilds(token)
                if (guildsRes.success && guildsRes.data != null) {
                    _inspectorState.update { it.copy(guilds = guildsRes.data) }
                }
                if (bot.watchedGuildId.isNotBlank()) {
                    loadGuildStructureIntoInspector(bot)
                }
            }
        }
    }

    fun closeBotDetail() {
        _inspectorState.update { it.copy(selectedBotId = null) }
    }

    fun observeModRules(botId: Long) = repo.observeModRules(botId)
    fun observeSlashCommands(botId: Long) = repo.observeSlashCommands(botId)

    fun saveOrVerifyBot(
        existingBot: BotProfileEntity?,
        name: String,
        rawToken: String,
        role: String,
        presenceType: String,
        presenceText: String,
        providerKeyId: Long?,
        modelId: String,
        personaId: Long,
        verifyFirst: Boolean,
        onDone: (Long) -> Unit = {}
    ) {
        viewModelScope.launch {
            _inspectorState.update { it.copy(isLoadingDiscord = true) }
            val trimmedToken = rawToken.trim()
            var finalName = name.trim().ifBlank { "Ruka Bot" }
            var appId = existingBot?.applicationId.orEmpty()
            var userId = existingBot?.discordUserId.orEmpty()
            var avatarUrl = existingBot?.avatarUrl.orEmpty()

            if (verifyFirst && trimmedToken.isNotBlank()) {
                val res = rest.verifyBotToken(trimmedToken)
                if (res.success && res.data != null) {
                    val u = res.data
                    if (name.isBlank()) finalName = u.username
                    appId = u.applicationId
                    userId = u.id
                    avatarUrl = u.avatarUrl.orEmpty()
                    showBanner("Verified Discord Bot: ${u.username}")
                } else {
                    _inspectorState.update { it.copy(isLoadingDiscord = false) }
                    showBanner(res.errorMessage ?: "Bot token verification failed", isError = true)
                    return@launch
                }
            }

            val entity = (existingBot ?: BotProfileEntity(name = finalName)).copy(
                name = finalName,
                applicationId = appId,
                discordUserId = userId,
                avatarUrl = avatarUrl,
                role = role,
                presenceType = presenceType,
                presenceText = presenceText.trim(),
                assignedProviderKeyId = providerKeyId,
                assignedModelId = modelId.trim(),
                personaId = personaId
            )

            val savedId = try {
                repo.saveBot(entity, trimmedToken.ifBlank { null })
            } catch (error: Exception) {
                _inspectorState.update { it.copy(isLoadingDiscord = false) }
                showBanner(
                    error.message ?: "Secure credential storage failed. The bot was not saved.",
                    isError = true
                )
                return@launch
            }
            _inspectorState.update { it.copy(isLoadingDiscord = false) }
            if (!verifyFirst) showBanner("Saved bot \"$finalName\"")
            onDone(savedId)
        }
    }

    fun rotateBotToken(bot: BotProfileEntity, newToken: String) {
        val clean = newToken.trim()
        if (clean.isBlank()) return
        viewModelScope.launch {
            _inspectorState.update { it.copy(isLoadingDiscord = true) }
            val res = rest.verifyBotToken(clean)
            if (res.success && res.data != null) {
                val u = res.data
                try {
                    repo.saveBot(
                        bot.copy(
                            applicationId = u.applicationId,
                            discordUserId = u.id,
                            avatarUrl = u.avatarUrl ?: bot.avatarUrl
                        ),
                        clean
                    )
                } catch (error: Exception) {
                    _inspectorState.update { it.copy(isLoadingDiscord = false) }
                    showBanner(
                        error.message ?: "Secure credential storage failed. The token was not changed.",
                        isError = true
                    )
                    return@launch
                }
                val guilds = rest.fetchGuilds(clean).data.orEmpty()
                _inspectorState.update { it.copy(isLoadingDiscord = false, verifiedUser = u, guilds = guilds) }
                showBanner("Rotated & verified token for ${u.username}")
            } else {
                _inspectorState.update { it.copy(isLoadingDiscord = false) }
                showBanner(res.errorMessage ?: "Token verification failed", isError = true)
            }
        }
    }

    fun verifyExistingBot(botId: Long) {
        viewModelScope.launch {
            val bot = repo.getBot(botId) ?: return@launch
            val token = repo.getBotToken(botId)
            if (token.isNullOrBlank()) {
                showBanner("No Discord token stored for ${bot.name}", isError = true)
                return@launch
            }
            _inspectorState.update { it.copy(isLoadingDiscord = true) }
            val res = rest.verifyBotToken(token)
            if (res.success && res.data != null) {
                val u = res.data
                val updated = bot.copy(
                    name = bot.name.ifBlank { u.username },
                    applicationId = u.applicationId,
                    discordUserId = u.id,
                    avatarUrl = u.avatarUrl ?: bot.avatarUrl
                )
                repo.updateBot(updated)
                val guildsRes = rest.fetchGuilds(token)
                _inspectorState.update {
                    it.copy(
                        isLoadingDiscord = false,
                        verifiedUser = u,
                        guilds = guildsRes.data.orEmpty()
                    )
                }
                if (updated.watchedGuildId.isNotBlank()) {
                    loadGuildStructureIntoInspector(updated)
                }
                showBanner("Connected to ${u.username} (${guildsRes.data?.size ?: 0} servers)")
            } else {
                _inspectorState.update { it.copy(isLoadingDiscord = false) }
                showBanner(res.errorMessage ?: "Verification failed", isError = true)
            }
        }
    }

    fun selectBotGuild(bot: BotProfileEntity, guild: DiscordGuildInfo) {
        viewModelScope.launch {
            val updated = bot.copy(
                watchedGuildId = guild.id,
                watchedGuildName = guild.name
            )
            repo.updateBot(updated)
            loadGuildStructureIntoInspector(updated)
        }
    }

    fun updateBotSettings(bot: BotProfileEntity) {
        viewModelScope.launch {
            repo.updateBot(bot)
            if (app.gatewayManager.isBotActive(bot.id)) {
                app.gatewayManager.updateLivePresence(bot.id, bot)
            }
            showBanner("Updated ${bot.name} configuration")
        }
    }

    fun quickCreateChannel(bot: BotProfileEntity, name: String, typeInt: Int, parentId: String?) {
        if (name.isBlank() || bot.watchedGuildId.isBlank()) return
        viewModelScope.launch {
            val token = repo.getBotToken(bot.id) ?: return@launch
            val res = rest.createChannel(token, bot.watchedGuildId, name.trim(), typeInt, parentId)
            if (res.success) {
                loadGuildStructureIntoInspector(bot)
                val reconciledNote = if (res.reconciledAfterTimeout) " (confirmed after timeout)" else ""
                showBanner("Created #${res.data?.name ?: name}$reconciledNote")
            } else {
                val msg = if (res.uncertainTimeout) {
                    res.errorMessage ?: "Channel creation timed out — refresh before retrying."
                } else {
                    res.errorMessage ?: "Failed to create channel"
                }
                showBanner(msg, isError = true)
            }
        }
    }

    fun quickDeleteChannel(bot: BotProfileEntity, channelId: String) {
        viewModelScope.launch {
            val token = repo.getBotToken(bot.id) ?: return@launch
            val res = rest.deleteChannel(token, channelId)
            if (res.success) {
                loadGuildStructureIntoInspector(bot)
                showBanner("Channel deleted")
            } else {
                showBanner(res.errorMessage ?: "Failed to delete channel", isError = true)
            }
        }
    }

    fun quickCreateRole(bot: BotProfileEntity, name: String, colorInt: Int) {
        if (name.isBlank() || bot.watchedGuildId.isBlank()) return
        viewModelScope.launch {
            val token = repo.getBotToken(bot.id) ?: return@launch
            val res = rest.createRole(token, bot.watchedGuildId, name.trim(), colorInt)
            if (res.success) {
                loadGuildStructureIntoInspector(bot)
                val reconciledNote = if (res.reconciledAfterTimeout) " (confirmed after timeout)" else ""
                showBanner("Created role @${res.data?.name ?: name}$reconciledNote")
            } else {
                val msg = if (res.uncertainTimeout) {
                    res.errorMessage ?: "Role creation timed out — refresh before retrying."
                } else {
                    res.errorMessage ?: "Failed to create role"
                }
                showBanner(msg, isError = true)
            }
        }
    }

    fun duplicateBot(bot: BotProfileEntity) {
        viewModelScope.launch {
            val existingToken = repo.getBotToken(bot.id)
            val copyEntity = bot.copy(
                id = 0L,
                name = "${bot.name} Copy",
                isOnline = false,
                createdAt = System.currentTimeMillis()
            )
            try {
                repo.saveBot(copyEntity, existingToken)
                showBanner("Duplicated ${bot.name}")
            } catch (error: Exception) {
                showBanner(
                    error.message ?: "The bot could not be duplicated because its token could not be secured.",
                    isError = true
                )
            }
        }
    }

    fun updateChannelDetails(
        bot: BotProfileEntity,
        channelId: String,
        newName: String,
        newTopic: String,
        slowmodeSeconds: Int
    ) {
        viewModelScope.launch {
            val token = repo.getBotToken(bot.id) ?: return@launch
            val res = rest.modifyChannel(
                rawToken = token,
                channelId = channelId,
                name = newName.trim().ifBlank { null },
                topic = newTopic.trim(),
                slowmodeSeconds = slowmodeSeconds.coerceAtLeast(0)
            )
            if (res.success) {
                loadGuildStructureIntoInspector(bot)
                showBanner("Updated #${res.data?.name ?: newName}")
            } else {
                showBanner(res.errorMessage ?: "Channel update failed", isError = true)
            }
        }
    }

    fun setChannelLock(bot: BotProfileEntity, channelId: String, lock: Boolean) {
        if (bot.watchedGuildId.isBlank()) return
        viewModelScope.launch {
            val token = repo.getBotToken(bot.id) ?: return@launch
            val res = rest.setChannelSendPermission(token, channelId, bot.watchedGuildId, allowSend = !lock)
            if (res.success) {
                showBanner(if (lock) "Locked channel for @everyone" else "Unlocked channel")
            } else {
                showBanner(res.errorMessage ?: "Lock/unlock failed", isError = true)
            }
        }
    }

    fun cloneChannel(bot: BotProfileEntity, channel: DiscordChannelInfo) {
        if (bot.watchedGuildId.isBlank()) return
        viewModelScope.launch {
            val token = repo.getBotToken(bot.id) ?: return@launch
            val res = rest.createChannel(token, bot.watchedGuildId, "${channel.name}-copy", channel.type, channel.parentId, channel.topic)
            if (res.success) {
                loadGuildStructureIntoInspector(bot)
                showBanner("Cloned #${channel.name}")
            } else {
                showBanner(res.errorMessage ?: "Clone failed", isError = true)
            }
        }
    }

    fun sendQuickChannelMessage(bot: BotProfileEntity, channelId: String, text: String) {
        if (text.isBlank()) return
        viewModelScope.launch {
            val token = repo.getBotToken(bot.id) ?: return@launch
            val res = rest.sendBotTextReply(token, channelId, text.trim())
            if (res.success) {
                val msg = if (res.reconciledAfterTimeout) {
                    "Message posted & reconciled after timeout!"
                } else {
                    "Message posted to channel"
                }
                showBanner(msg)
                fetchChannelFeed(bot, channelId)
            } else {
                val err = if (res.uncertainTimeout) {
                    res.errorMessage ?: "Send timed out — check channel feed before retrying."
                } else {
                    res.errorMessage ?: "Failed to post"
                }
                showBanner(err, isError = true)
            }
        }
    }

    fun fetchChannelFeed(bot: BotProfileEntity, channelId: String, limit: Int = 15) {
        viewModelScope.launch {
            val token = repo.getBotToken(bot.id) ?: return@launch
            _inspectorState.update { it.copy(isLoadingChannelFeed = true) }
            val res = rest.fetchRecentMessages(token, channelId, limit)
            _inspectorState.update {
                it.copy(
                    isLoadingChannelFeed = false,
                    channelMessages = res.data.orEmpty()
                )
            }
            if (!res.success) {
                showBanner(res.errorMessage ?: "Could not load channel messages", isError = true)
            }
        }
    }

    fun purgeChannelRecent(bot: BotProfileEntity, channelId: String, count: Int = 10) {
        viewModelScope.launch {
            val token = repo.getBotToken(bot.id) ?: return@launch
            val msgsRes = rest.fetchRecentMessages(token, channelId, count.coerceIn(1, 50))
            val ids = msgsRes.data.orEmpty().map { it.id }
            if (ids.isEmpty()) {
                showBanner("No messages found to purge")
                return@launch
            }
            val delRes = rest.bulkDeleteMessages(token, channelId, ids)
            if (delRes.success) {
                showBanner("Purged ${delRes.data ?: ids.size} recent messages")
                fetchChannelFeed(bot, channelId)
            } else {
                showBanner(delRes.errorMessage ?: "Purge failed", isError = true)
            }
        }
    }

    fun createOrImportChannelWebhook(
        bot: BotProfileEntity,
        channelId: String,
        channelName: String,
        openStudioAfter: Boolean = false
    ) {
        viewModelScope.launch {
            val token = repo.getBotToken(bot.id) ?: run {
                showBanner("Bot token missing", isError = true)
                return@launch
            }
            val existingRes = rest.fetchChannelWebhooks(token, channelId)
            val existingHook = existingRes.data?.firstOrNull()
            val chosen = if (existingHook != null) {
                existingHook
            } else {
                val created = rest.createChannelWebhook(token, channelId, "${bot.name} Studio")
                if (!created.success || created.data == null) {
                    showBanner(created.errorMessage ?: "Could not create channel webhook", isError = true)
                    return@launch
                }
                created.data
            }

            val existingLocal = webhooks.value.firstOrNull { it.url == chosen.url }
            val savedId = existingLocal?.id ?: repo.saveWebhook(
                WebhookEntity(
                    name = "#${channelName.ifBlank { channelId }} • ${chosen.name}",
                    url = chosen.url
                )
            )
            _studioState.update {
                it.copy(
                    destinationMode = StudioDestinationMode.WEBHOOK,
                    selectedWebhookId = savedId
                )
            }
            if (openStudioAfter) {
                _currentTab.value = RukaTab.STUDIO
            }
            showBanner(if (existingHook != null) "Imported existing webhook for #$channelName" else "Created & saved webhook for #$channelName")
        }
    }

    fun searchGuildMembers(bot: BotProfileEntity, query: String) {
        if (bot.watchedGuildId.isBlank()) return
        viewModelScope.launch {
            val token = repo.getBotToken(bot.id) ?: return@launch
            _inspectorState.update { it.copy(isSearchingMembers = true) }
            val res = rest.searchMembers(token, bot.watchedGuildId, query.ifBlank { "a" }, limit = 20)
            _inspectorState.update {
                it.copy(
                    isSearchingMembers = false,
                    members = res.data.orEmpty()
                )
            }
            if (!res.success) {
                showBanner(res.errorMessage ?: "Member search failed", isError = true)
            }
        }
    }

    fun toggleMemberRole(bot: BotProfileEntity, member: DiscordMemberInfo, roleId: String) {
        if (bot.watchedGuildId.isBlank()) return
        viewModelScope.launch {
            val token = repo.getBotToken(bot.id) ?: return@launch
            val hasRole = member.roleIds.contains(roleId)
            val res = if (hasRole) {
                rest.removeRole(token, bot.watchedGuildId, member.userId, roleId)
            } else {
                rest.assignRole(token, bot.watchedGuildId, member.userId, roleId)
            }
            if (res.success) {
                _inspectorState.update { cur ->
                    cur.copy(
                        members = cur.members.map { m ->
                            if (m.userId == member.userId) {
                                val nextRoles = if (hasRole) m.roleIds - roleId else m.roleIds + roleId
                                m.copy(roleIds = nextRoles)
                            } else m
                        }
                    )
                }
                showBanner(if (hasRole) "Removed role from @${member.username}" else "Assigned role to @${member.username}")
            } else {
                showBanner(res.errorMessage ?: "Role update failed", isError = true)
            }
        }
    }

    fun timeoutGuildMember(bot: BotProfileEntity, member: DiscordMemberInfo, minutes: Int = 5) {
        if (bot.watchedGuildId.isBlank()) return
        viewModelScope.launch {
            val token = repo.getBotToken(bot.id) ?: return@launch
            val res = rest.timeoutMember(token, bot.watchedGuildId, member.userId, minutes, "Quick timeout from Ruka Inspector")
            if (res.success) showBanner("Timed out @${member.username} for ${minutes}m")
            else showBanner(res.errorMessage ?: "Timeout failed", isError = true)
        }
    }

    fun kickGuildMember(bot: BotProfileEntity, member: DiscordMemberInfo) {
        if (bot.watchedGuildId.isBlank()) return
        viewModelScope.launch {
            val token = repo.getBotToken(bot.id) ?: return@launch
            val res = rest.kickMember(token, bot.watchedGuildId, member.userId, "Kicked from Ruka Inspector")
            if (res.success) {
                _inspectorState.update { cur -> cur.copy(members = cur.members.filterNot { it.userId == member.userId }) }
                showBanner("Kicked @${member.username}")
            } else {
                showBanner(res.errorMessage ?: "Kick failed", isError = true)
            }
        }
    }

    fun banGuildMember(bot: BotProfileEntity, member: DiscordMemberInfo) {
        if (bot.watchedGuildId.isBlank()) return
        viewModelScope.launch {
            val token = repo.getBotToken(bot.id) ?: return@launch
            val res = rest.banMember(token, bot.watchedGuildId, member.userId, "Banned from Ruka Inspector")
            if (res.success) {
                _inspectorState.update { cur -> cur.copy(members = cur.members.filterNot { it.userId == member.userId }) }
                fetchGuildBans(bot)
                showBanner("Banned @${member.username}")
            } else {
                showBanner(res.errorMessage ?: "Ban failed", isError = true)
            }
        }
    }

    fun setGuildMemberNickname(bot: BotProfileEntity, member: DiscordMemberInfo, nickname: String) {
        if (bot.watchedGuildId.isBlank()) return
        viewModelScope.launch {
            val token = repo.getBotToken(bot.id) ?: return@launch
            val clean = nickname.trim()
            val res = rest.setMemberNickname(token, bot.watchedGuildId, member.userId, clean)
            if (res.success) {
                _inspectorState.update { cur ->
                    cur.copy(
                        members = cur.members.map { m ->
                            if (m.userId == member.userId) m.copy(displayName = clean.ifBlank { m.username }) else m
                        }
                    )
                }
                showBanner("Updated nickname for @${member.username}")
            } else {
                showBanner(res.errorMessage ?: "Nickname update failed", isError = true)
            }
        }
    }

    fun fetchGuildBans(bot: BotProfileEntity) {
        if (bot.watchedGuildId.isBlank()) return
        viewModelScope.launch {
            val token = repo.getBotToken(bot.id) ?: return@launch
            _inspectorState.update { it.copy(isLoadingBans = true) }
            val res = rest.fetchGuildBans(token, bot.watchedGuildId)
            _inspectorState.update {
                it.copy(
                    isLoadingBans = false,
                    guildBans = res.data.orEmpty()
                )
            }
            if (!res.success) {
                showBanner(res.errorMessage ?: "Could not load bans", isError = true)
            }
        }
    }

    fun unbanGuildMember(bot: BotProfileEntity, userId: String) {
        if (bot.watchedGuildId.isBlank()) return
        viewModelScope.launch {
            val token = repo.getBotToken(bot.id) ?: return@launch
            val res = rest.unbanMember(token, bot.watchedGuildId, userId)
            if (res.success) {
                _inspectorState.update { cur -> cur.copy(guildBans = cur.guildBans.filterNot { it.userId == userId }) }
                showBanner("Unbanned user $userId")
            } else {
                showBanner(res.errorMessage ?: "Unban failed", isError = true)
            }
        }
    }

    fun buildBotInviteUrl(bot: BotProfileEntity, admin: Boolean): String {
        val appId = bot.applicationId.ifBlank { bot.discordUserId }
        return if (appId.isBlank()) "" else rest.buildBotInviteUrl(appId, admin)
    }

    fun startAllBots(context: Context) {
        viewModelScope.launch {
            val candidates = bots.value.filterNot { app.gatewayManager.isBotActive(it.id) }
            var started = 0
            var missingToken = 0
            candidates.forEach { bot ->
                val token = repo.getBotToken(bot.id)
                if (token.isNullOrBlank()) {
                    missingToken++
                } else {
                    val intent = DiscordGatewayService.startBotIntent(context, bot.id)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        context.startForegroundService(intent)
                    } else {
                        context.startService(intent)
                    }
                    started++
                }
            }
            showBanner(
                when {
                    started == 0 && missingToken > 0 -> "No bots started: $missingToken missing a saved token"
                    started == 0 -> "All configured bots are already connected"
                    missingToken > 0 -> "Starting $started bots; $missingToken skipped because they have no saved token"
                    else -> "Starting $started bots across the fleet"
                },
                isError = started == 0 && missingToken > 0
            )
        }
    }

    fun stopAllBots(context: Context) {
        val intent = Intent(context, DiscordGatewayService::class.java).apply {
            action = DiscordGatewayService.ACTION_STOP_ALL
        }
        context.startService(intent)
        showBanner("Stopping all live bot sessions...")
    }

    fun toggleBotGateway(context: Context, bot: BotProfileEntity) {
        viewModelScope.launch {
            val isRunning = app.gatewayManager.isBotActive(bot.id)
            if (isRunning) {
                val intent = DiscordGatewayService.stopBotIntent(context, bot.id)
                context.startService(intent)
                showBanner("Disconnecting ${bot.name} from Gateway...")
            } else {
                val token = repo.getBotToken(bot.id)
                if (token.isNullOrBlank()) {
                    showBanner("Add a valid Discord Bot Token first", isError = true)
                    return@launch
                }
                val intent = DiscordGatewayService.startBotIntent(context, bot.id)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
                showBanner("Starting live Gateway for ${bot.name}...")
            }
        }
    }

    fun deleteBot(botId: Long) {
        viewModelScope.launch {
            app.gatewayManager.stopBot(botId)
            repo.deleteBot(botId)
            if (_inspectorState.value.selectedBotId == botId) {
                closeBotDetail()
            }
            showBanner("Bot removed")
        }
    }

    // --- Moderation & Slash Commands ---

    fun addModRule(
        botId: Long,
        name: String,
        trigger: ModTriggerType,
        pattern: String,
        action: ModActionType,
        reason: String
    ) {
        viewModelScope.launch {
            repo.saveModRule(
                ModRuleEntity(
                    botId = botId,
                    name = name.trim().ifBlank { trigger.label },
                    triggerType = trigger.name,
                    pattern = pattern.trim(),
                    actionType = action.name,
                    reason = reason.trim().ifBlank { "Auto-moderated by Ruka" }
                )
            )
            showBanner("Added moderation rule")
        }
    }

    fun addStarterModPack(botId: Long) {
        viewModelScope.launch {
            repo.saveModRule(
                ModRuleEntity(
                    botId = botId,
                    name = "Invite Link Blocker",
                    triggerType = ModTriggerType.INVITE_LINK.name,
                    pattern = "discord.gg",
                    actionType = ModActionType.WARN.name,
                    reason = "Unsolicited Discord invites are not allowed."
                )
            )
            repo.saveModRule(
                ModRuleEntity(
                    botId = botId,
                    name = "Anti-Caps Screaming",
                    triggerType = ModTriggerType.CAPS_FLOOD.name,
                    pattern = "80",
                    actionType = ModActionType.DELETE.name,
                    reason = "Please ease up on ALL CAPS."
                )
            )
            repo.saveModRule(
                ModRuleEntity(
                    botId = botId,
                    name = "Spam Burst Shield",
                    triggerType = ModTriggerType.SPAM.name,
                    pattern = "5",
                    actionType = ModActionType.TIMEOUT_5M.name,
                    reason = "Rapid spam burst detected."
                )
            )
            showBanner("Added 3 starter auto-mod rules")
        }
    }

    fun toggleModRule(rule: ModRuleEntity) {
        viewModelScope.launch {
            repo.updateModRule(rule.copy(isEnabled = !rule.isEnabled))
        }
    }

    fun deleteModRule(id: Long) {
        viewModelScope.launch { repo.deleteModRule(id) }
    }

    fun addAndOptionallySyncSlashCommand(
        bot: BotProfileEntity,
        name: String,
        description: String,
        mode: SlashResponseMode,
        promptOrBody: String,
        syncNow: Boolean
    ) {
        viewModelScope.launch {
            val cleanName = name.trim().lowercase().replace(" ", "-")
            if (cleanName.isBlank()) {
                showBanner("Command name is required", isError = true)
                return@launch
            }
            var synced = false
            if (syncNow) {
                val token = repo.getBotToken(bot.id)
                val appId = bot.applicationId.ifBlank { bot.discordUserId }
                if (!token.isNullOrBlank() && appId.isNotBlank()) {
                    val res = rest.registerSlashCommand(
                        rawToken = token,
                        applicationId = appId,
                        guildId = bot.watchedGuildId.ifBlank { null },
                        name = cleanName,
                        description = description
                    )
                    synced = res.success
                    if (!res.success) {
                        showBanner("Saved locally, sync failed: ${res.errorMessage}", isError = true)
                    } else {
                        showBanner("Registered /$cleanName on Discord!")
                    }
                } else {
                    showBanner("Verify bot token first to sync slash commands to Discord", isError = true)
                }
            } else {
                showBanner("Saved /$cleanName command")
            }

            repo.saveSlashCommand(
                SlashCommandEntity(
                    botId = bot.id,
                    commandName = cleanName,
                    description = description.trim().ifBlank { "Ruka slash command" },
                    responseMode = mode.name,
                    promptOrBody = promptOrBody.trim(),
                    isSyncedToDiscord = synced
                )
            )
        }
    }

    fun syncExistingSlashCommand(bot: BotProfileEntity, cmd: SlashCommandEntity) {
        viewModelScope.launch {
            val token = repo.getBotToken(bot.id)
            val appId = bot.applicationId.ifBlank { bot.discordUserId }
            if (token.isNullOrBlank() || appId.isBlank()) {
                showBanner("Verify bot token first to register slash commands", isError = true)
                return@launch
            }
            val res = rest.registerSlashCommand(
                rawToken = token,
                applicationId = appId,
                guildId = bot.watchedGuildId.ifBlank { null },
                name = cmd.commandName,
                description = cmd.description
            )
            if (res.success) {
                repo.updateSlashCommand(cmd.copy(isSyncedToDiscord = true))
                showBanner("Synced /${cmd.commandName} to Discord!")
            } else {
                showBanner(res.errorMessage ?: "Failed to sync command", isError = true)
            }
        }
    }

    fun syncAllSlashCommands(bot: BotProfileEntity) {
        viewModelScope.launch {
            val token = repo.getBotToken(bot.id)
            val appId = bot.applicationId.ifBlank { bot.discordUserId }
            if (token.isNullOrBlank() || appId.isBlank()) {
                showBanner("Verify bot token first", isError = true)
                return@launch
            }
            val cmds = repo.getSlashCommands(bot.id)
            if (cmds.isEmpty()) {
                showBanner("No slash commands to sync")
                return@launch
            }
            var ok = 0
            cmds.forEach { cmd ->
                val res = rest.registerSlashCommand(token, appId, bot.watchedGuildId.ifBlank { null }, cmd.commandName, cmd.description)
                if (res.success) {
                    repo.updateSlashCommand(cmd.copy(isSyncedToDiscord = true))
                    ok++
                }
            }
            showBanner("Synced $ok/${cmds.size} slash commands to Discord")
        }
    }

    fun deleteSlashCommand(id: Long) {
        viewModelScope.launch { repo.deleteSlashCommand(id) }
    }

    // --- Bot Sandbox Live AI Test Chat ---

    fun sendSandboxPrompt(bot: BotProfileEntity, messageText: String) {
        val text = messageText.trim()
        if (text.isBlank()) return
        val userMsg = SandboxMessage(isUser = true, authorName = "You", text = text)
        _inspectorState.update {
            it.copy(
                sandboxMessages = it.sandboxMessages + userMsg,
                isSandboxThinking = true
            )
        }

        viewModelScope.launch {
            val keyId = bot.assignedProviderKeyId
            val keyEntity = keyId?.let { repo.getProviderKeyEntity(it) }
            val apiKey = keyId?.let { repo.getProviderApiKey(it) }
            val persona = repo.getPersona(bot.personaId) ?: personas.value.firstOrNull()

            if (keyEntity == null || apiKey == null) {
                _inspectorState.update {
                    it.copy(
                        isSandboxThinking = false,
                        sandboxMessages = it.sandboxMessages + SandboxMessage(
                            isUser = false,
                            authorName = bot.name,
                            text = "Assign an AI Provider Key from AI Vault to test my live responses!"
                        )
                    )
                }
                return@launch
            }
            if (persona == null) {
                _inspectorState.update { it.copy(isSandboxThinking = false) }
                return@launch
            }

            val history = _inspectorState.value.sandboxMessages.dropLast(1).takeLast(persona.memoryTurns)
            val fallbackPairs = providerKeys.value
                .filter { it.isFallback && it.id != keyEntity.id }
                .mapNotNull { fb ->
                    val secret = repo.getProviderApiKey(fb.id)
                    if (secret.isNullOrBlank()) null else fb to secret
                }
            val result = aiRouter.sendChatWithFailover(
                primaryKey = keyEntity,
                primaryApiKey = apiKey,
                modelOverride = bot.assignedModelId,
                persona = persona,
                history = history,
                userPrompt = text,
                fallbackPairs = fallbackPairs,
                reasoningEffort = ReasoningEffort.AUTO
            )

            val replyMsg = if (result.success) {
                SandboxMessage(
                    isUser = false,
                    authorName = bot.name,
                    text = result.text,
                    reasoningText = result.reasoningText,
                    providerLabel = "${keyEntity.label} • ${result.modelUsed}",
                    latencyMs = result.latencyMs
                )
            } else {
                SandboxMessage(
                    isUser = false,
                    authorName = "System Error",
                    text = result.errorMessage ?: "Request failed",
                    reasoningText = result.reasoningText
                )
            }
            _inspectorState.update {
                it.copy(
                    isSandboxThinking = false,
                    sandboxMessages = it.sandboxMessages + replyMsg
                )
            }
        }
    }

    fun clearSandbox() {
        _inspectorState.update { it.copy(sandboxMessages = emptyList()) }
    }

    // --- 12-Provider AI Vault & Personas ---

    fun saveProviderKey(
        existing: AiProviderKeyEntity?,
        providerType: AiProviderType,
        label: String,
        rawApiKey: String,
        baseUrl: String,
        defaultModel: String,
        isFallback: Boolean = existing?.isFallback ?: false
    ) {
        viewModelScope.launch {
            val cleanBase = baseUrl.trim().ifBlank { providerType.defaultBaseUrl }
            val cleanSecret = rawApiKey.trim().ifBlank {
                existing?.id?.let { repo.getProviderApiKey(it) }.orEmpty()
            }
            var resolvedModel = ChatModelCompatibilityPolicy.normalizeModelId(providerType, defaultModel)
            if (resolvedModel.isBlank()) {
                var candidates = aiRouter.getCachedModels(providerType, cleanBase)
                if (candidates.isEmpty() && (providerType.supportsPublicCatalog || cleanSecret.isNotBlank())) {
                    candidates = aiRouter.fetchAvailableModels(providerType, cleanBase, cleanSecret)
                        .getOrNull()
                        ?.also { list -> _liveModelsByProvider.update { cur -> cur + (providerType.name to list) } }
                        .orEmpty()
                }
                resolvedModel = ChatModelCompatibilityPolicy.pickPreferredDefaultModel(providerType, candidates)?.id.orEmpty()
            }
            val entity = (existing ?: AiProviderKeyEntity(
                providerType = providerType.name,
                label = label.trim().ifBlank { "${providerType.displayName} Key" },
                baseUrl = cleanBase,
                defaultModel = resolvedModel,
                keyPreview = "",
                isFallback = isFallback
            )).copy(
                providerType = providerType.name,
                label = label.trim().ifBlank { "${providerType.displayName} Key" },
                baseUrl = cleanBase,
                defaultModel = resolvedModel,
                isFallback = isFallback
            )
            val savedId = try {
                repo.saveProviderKey(entity, rawApiKey.trim().ifBlank { null })
            } catch (error: Exception) {
                showBanner(
                    error.message ?: "Secure credential storage failed. The provider key was not saved.",
                    isError = true
                )
                return@launch
            }
            showBanner("Saved ${entity.label} to encrypted Vault")
            val saved = repo.getProviderKeyEntity(savedId)
            if (saved != null && rawApiKey.isNotBlank()) {
                pingProviderKey(saved)
            }
        }
    }

    fun toggleFallbackKey(entity: AiProviderKeyEntity) {
        viewModelScope.launch {
            repo.updateProviderKey(entity.copy(isFallback = !entity.isFallback))
            showBanner(
                if (!entity.isFallback) "${entity.label} enabled as failover backup"
                else "${entity.label} removed from failover pool"
            )
        }
    }

    fun fetchModelsForProvider(
        provider: AiProviderType,
        baseUrl: String,
        rawKeyInput: String,
        existingKeyId: Long?,
        onModelsLoaded: (List<AiModelOption>, String?) -> Unit
    ) {
        viewModelScope.launch {
            val secret = rawKeyInput.trim().ifBlank {
                existingKeyId?.let { repo.getProviderApiKey(it) }.orEmpty()
            }
            val res = aiRouter.fetchAvailableModels(provider, baseUrl, secret)
            res.onSuccess { list ->
                _liveModelsByProvider.update { cur -> cur + (provider.name to list) }
                onModelsLoaded(list, null)
            }.onFailure { err ->
                onModelsLoaded(emptyList(), err.message ?: "Could not retrieve model list from ${provider.displayName}")
            }
        }
    }

    fun fetchModelsForKeyId(
        keyId: Long,
        onModelsLoaded: (List<AiModelOption>, String?) -> Unit
    ) {
        viewModelScope.launch {
            val entity = repo.getProviderKeyEntity(keyId)
            if (entity == null) {
                onModelsLoaded(emptyList(), "Provider key not found")
                return@launch
            }
            val provider = runCatching { AiProviderType.valueOf(entity.providerType) }
                .getOrDefault(AiProviderType.OPENROUTER)
            val secret = repo.getProviderApiKey(keyId).orEmpty()
            val res = aiRouter.fetchAvailableModels(provider, entity.baseUrl, secret)
            res.onSuccess { list ->
                _liveModelsByProvider.update { cur -> cur + (provider.name to list) }
                onModelsLoaded(list, null)
            }.onFailure { err ->
                onModelsLoaded(emptyList(), err.message ?: "Could not retrieve model list from ${provider.displayName}")
            }
        }
    }

    fun pingProviderKey(entity: AiProviderKeyEntity) {
        viewModelScope.launch {
            val apiKey = repo.getProviderApiKey(entity.id).orEmpty()
            if (apiKey.isBlank() && entity.providerType != AiProviderType.CUSTOM.name) {
                showBanner("API key is empty for ${entity.label}", isError = true)
                return@launch
            }
            _pingingKeyIds.update { it + entity.id }
            val result = aiRouter.pingProvider(entity, apiKey)
            _pingingKeyIds.update { it - entity.id }

            repo.updateProviderKey(
                entity.copy(
                    lastPingMs = result.latencyMs,
                    lastVerifiedOk = result.success,
                    lastError = result.errorMessage
                )
            )
            if (result.success) {
                showBanner("${entity.label} verified (${result.latencyMs}ms)")
            } else {
                showBanner("${entity.label}: ${result.errorMessage}", isError = true)
            }
        }
    }

    fun pingAllProviderKeys() {
        val all = providerKeys.value
        if (all.isEmpty()) return
        viewModelScope.launch {
            var okCount = 0
            all.forEach { entity ->
                val apiKey = repo.getProviderApiKey(entity.id).orEmpty()
                if (apiKey.isNotBlank() || entity.providerType == AiProviderType.CUSTOM.name) {
                    _pingingKeyIds.update { it + entity.id }
                    val res = aiRouter.pingProvider(entity, apiKey)
                    _pingingKeyIds.update { it - entity.id }
                    if (res.success) okCount++
                    repo.updateProviderKey(
                        entity.copy(
                            lastPingMs = res.latencyMs,
                            lastVerifiedOk = res.success,
                            lastError = res.errorMessage
                        )
                    )
                }
            }
            showBanner("Health check complete: $okCount/${all.size} keys healthy")
        }
    }

    fun updateProviderKeyModel(entity: AiProviderKeyEntity, newModelId: String) {
        val clean = newModelId.trim()
        if (clean.isBlank()) return
        viewModelScope.launch {
            repo.updateProviderKey(entity.copy(defaultModel = clean))
            showBanner("${entity.label} model -> ${clean.substringAfterLast('/')}")
        }
    }

    fun deleteProviderKey(id: Long) {
        viewModelScope.launch {
            repo.deleteProviderKey(id)
            showBanner("Provider key deleted")
        }
    }

    fun savePersona(persona: PersonaEntity) {
        viewModelScope.launch {
            repo.savePersona(persona)
            showBanner("Saved personality \"${persona.name}\"")
        }
    }

    fun testPersonaSample(persona: PersonaEntity, preferredKeyId: Long? = null) {
        viewModelScope.launch {
            val key = preferredKeyId?.let { id -> providerKeys.value.firstOrNull { it.id == id } }
                ?: providerKeys.value.firstOrNull { !it.isFallback }
                ?: providerKeys.value.firstOrNull()
            if (key == null) {
                showBanner("Add an AI Provider Key first to sample ${persona.name}", isError = true)
                return@launch
            }
            val secret = repo.getProviderApiKey(key.id).orEmpty()
            val res = aiRouter.sendChat(
                keyEntity = key,
                apiKey = secret,
                modelOverride = key.defaultModel,
                persona = persona,
                history = emptyList(),
                userPrompt = "Introduce yourself to a new Discord server in 2 punchy sentences.",
                maxTokens = 140
            )
            if (res.success) {
                _personaSamplePreview.value = persona.id to res.text
            } else {
                showBanner(res.errorMessage ?: "Sample failed", isError = true)
            }
        }
    }

    fun deleteCustomPersona(id: Long) {
        viewModelScope.launch {
            repo.deleteCustomPersona(id)
            showBanner("Custom personality deleted")
        }
    }

    // --- Studio, Multi-Broadcast, JSON & Scheduled Posts ---

    fun setDestinationMode(mode: StudioDestinationMode) {
        _studioState.update { it.copy(destinationMode = mode) }
    }

    fun selectWebhook(id: Long) {
        _studioState.update { it.copy(selectedWebhookId = id) }
    }

    fun selectStudioBot(bot: BotProfileEntity) {
        _studioState.update {
            it.copy(
                selectedBotId = bot.id,
                selectedChannelId = "",
                selectedChannelName = ""
            )
        }
        viewModelScope.launch {
            val token = repo.getBotToken(bot.id) ?: return@launch
            if (bot.watchedGuildId.isNotBlank()) {
                val chRes = rest.fetchTextChannels(token, bot.watchedGuildId)
                if (chRes.success && chRes.data != null) {
                    _inspectorState.update { it.copy(channels = chRes.data) }
                }
            }
        }
    }

    fun selectStudioChannel(channel: DiscordChannelInfo) {
        _studioState.update {
            it.copy(selectedChannelId = channel.id, selectedChannelName = channel.name)
        }
    }

    fun updateDraft(transform: (DiscordEmbedDraft) -> DiscordEmbedDraft) {
        _studioState.update { it.copy(draft = transform(it.draft)) }
    }

    fun clearStudioDraft() {
        _studioState.update {
            it.copy(draft = DiscordEmbedDraft(hasEmbed = true, colorInt = 0x5865F2))
        }
        showBanner("Studio draft cleared")
    }

    fun importEmbedJson(rawJson: String): Boolean {
        return runCatching {
            JSONObject(rawJson.trim())
            val imported = EmbedCodec.fromJson(rawJson.trim())
            _studioState.update { it.copy(draft = imported) }
            showBanner("Imported JSON into Studio")
            true
        }.getOrElse {
            showBanner("Invalid Discord Embed JSON", isError = true)
            false
        }
    }

    fun exportCurrentDiscordPayloadJson(): String {
        return rest.buildPayloadJson(_studioState.value.draft, includeWebhookOverrides = true).toString(2)
    }

    fun addEmbedField() {
        updateDraft { d ->
            if (d.fields.size >= 25) d
            else d.copy(fields = d.fields + EmbedFieldDraft(name = "Field ${d.fields.size + 1}", value = "Details", inline = true))
        }
    }

    fun updateEmbedField(id: Long, name: String, value: String, inline: Boolean) {
        updateDraft { d ->
            d.copy(
                fields = d.fields.map { f ->
                    if (f.id == id) f.copy(name = name, value = value, inline = inline) else f
                }
            )
        }
    }

    fun removeEmbedField(id: Long) {
        updateDraft { d -> d.copy(fields = d.fields.filterNot { it.id == id }) }
    }

    fun moveEmbedField(id: Long, direction: Int) {
        updateDraft { d ->
            val list = d.fields.toMutableList()
            val idx = list.indexOfFirst { it.id == id }
            if (idx == -1) return@updateDraft d
            val target = (idx + direction).coerceIn(0, list.lastIndex)
            if (target == idx) return@updateDraft d
            val item = list.removeAt(idx)
            list.add(target, item)
            d.copy(fields = list)
        }
    }

    fun duplicateStudioDraft() {
        updateDraft { d ->
            d.copy(
                title = if (d.title.isNotBlank()) "${d.title} (Copy)" else d.title,
                fields = d.fields.mapIndexed { i, f -> f.copy(id = System.nanoTime() + i) }
            )
        }
        showBanner("Cloned embed draft with fresh field IDs")
    }

    fun saveWebhook(name: String, url: String, defaultUser: String, defaultAvatar: String) {
        viewModelScope.launch {
            val cleanUrl = url.trim()
            if (!cleanUrl.startsWith("https://")) {
                showBanner("Webhook URL must start with https://", isError = true)
                return@launch
            }
            val id = repo.saveWebhook(
                WebhookEntity(
                    name = name.trim().ifBlank { "Discord Webhook" },
                    url = cleanUrl,
                    defaultUsername = defaultUser.trim(),
                    defaultAvatarUrl = defaultAvatar.trim()
                )
            )
            _studioState.update { it.copy(selectedWebhookId = id) }
            showBanner("Webhook saved")
        }
    }

    fun updateWebhook(webhook: WebhookEntity) {
        viewModelScope.launch {
            val cleanUrl = webhook.url.trim()
            if (!cleanUrl.startsWith("https://")) {
                showBanner("Webhook URL must start with https://", isError = true)
                return@launch
            }
            repo.updateWebhook(webhook.copy(url = cleanUrl, name = webhook.name.trim().ifBlank { "Discord Webhook" }))
            showBanner("Updated webhook \"${webhook.name}\"")
        }
    }

    fun deleteWebhook(id: Long) {
        viewModelScope.launch {
            repo.deleteWebhook(id)
            if (_studioState.value.selectedWebhookId == id) {
                _studioState.update { it.copy(selectedWebhookId = null) }
            }
        }
    }

    fun setPinAfterSend(pin: Boolean) {
        _studioState.update { it.copy(pinAfterSend = pin) }
    }

    fun testWebhookConnection(webhook: WebhookEntity) {
        viewModelScope.launch {
            _studioState.update { it.copy(isSending = true) }
            val pingDraft = DiscordEmbedDraft(
                content = "",
                usernameOverride = webhook.defaultUsername.ifBlank { webhook.name },
                avatarUrlOverride = webhook.defaultAvatarUrl,
                hasEmbed = true,
                title = "Webhook Connected",
                description = "**${webhook.name}** is live and ready to broadcast from Ruka Studio.",
                colorInt = 0x23A55A,
                footerText = "Ruka Webhook Health Check",
                includeTimestamp = true
            )
            val res = rest.sendWebhook(webhook.url, pingDraft)
            _studioState.update { it.copy(isSending = false) }
            if (res.success) {
                showBanner("Test ping delivered to ${webhook.name}!")
            } else {
                showBanner(res.errorMessage ?: "Webhook test failed", isError = true)
            }
        }
    }

    fun generatePollinationsAvatar(prompt: String, onResult: (String) -> Unit) {
        val cleanPrompt = prompt.trim().ifBlank { "anime cyberpunk mascot avatar icon" }
        viewModelScope.launch {
            _studioState.update { it.copy(isGeneratingImage = true) }
            val res = pollinations.generateAndVerifyImage(cleanPrompt, 512, 512)
            _studioState.update { it.copy(isGeneratingImage = false) }
            res.onSuccess { url ->
                onResult(url)
                showBanner("Generated Pollinations avatar!")
            }.onFailure { err ->
                showBanner(err.message ?: "Avatar generation failed", isError = true)
            }
        }
    }

    fun generateStudioPollinationsImage(prompt: String, isThumbnail: Boolean) {
        val cleanPrompt = prompt.trim().ifBlank {
            _studioState.value.draft.title.ifBlank { "discord futuristic aesthetic banner" }
        }
        viewModelScope.launch {
            _studioState.update { it.copy(isGeneratingImage = true) }
            val w = if (isThumbnail) 512 else 1024
            val h = if (isThumbnail) 512 else 576
            val res = pollinations.generateAndVerifyImage(cleanPrompt, w, h)
            _studioState.update { it.copy(isGeneratingImage = false) }
            res.onSuccess { url ->
                updateDraft { d ->
                    if (isThumbnail) d.copy(hasEmbed = true, thumbnailUrl = url)
                    else d.copy(hasEmbed = true, imageUrl = url)
                }
                showBanner("Generated free Pollinations ${if (isThumbnail) "thumbnail" else "banner"}!")
            }.onFailure { err ->
                showBanner(err.message ?: "Pollinations image generation failed", isError = true)
            }
        }
    }

    fun generateAiEmbedWithRuka(
        keyId: Long,
        personaId: Long,
        prompt: String,
        modelOverride: String = "",
        tone: String = "",
        rules: String = "",
        imageMode: StudioAiImageMode = StudioAiImageMode.AUTO,
        sendImmediately: Boolean = false
    ) {
        viewModelScope.launch {
            val keyEntity = repo.getProviderKeyEntity(keyId)
            val apiKey = repo.getProviderApiKey(keyId)
            val persona = repo.getPersona(personaId) ?: personas.value.firstOrNull()

            if (keyEntity == null || apiKey.isNullOrBlank() || persona == null) {
                _studioState.update { it.copy(isAiGenerating = true, lastAiSummary = "") }
                val cleanPrompt = prompt.trim()
                val isRules = cleanPrompt.contains("rule", ignoreCase = true)
                val isEvent = cleanPrompt.contains("event", ignoreCase = true) || cleanPrompt.contains("tournament", ignoreCase = true) || cleanPrompt.contains("night", ignoreCase = true)
                val isPatch = cleanPrompt.contains("patch", ignoreCase = true) || cleanPrompt.contains("update", ignoreCase = true)

                val autoTitle = when {
                    isRules -> "Server Rules & Guidelines"
                    isEvent -> "Community Event Night"
                    isPatch -> "Release & Patch Notes"
                    else -> cleanPrompt.take(60).ifBlank { "Announcement" }
                }

                val autoDesc = buildString {
                    append(cleanPrompt)
                    if (rules.isNotBlank()) {
                        append("\n\n**Guidelines & Style:**\n${rules.trim()}")
                    }
                }

                val autoColor = when {
                    isRules -> 0xF23F43
                    isEvent -> 0x23A55A
                    isPatch -> 0x5865F2
                    else -> 0x9B59B6
                }

                val decision = when (imageMode) {
                    StudioAiImageMode.BANNER -> "banner"
                    StudioAiImageMode.THUMBNAIL -> "thumbnail"
                    StudioAiImageMode.NONE -> "none"
                    StudioAiImageMode.AUTO -> if (isEvent || cleanPrompt.contains("announce", ignoreCase = true) || cleanPrompt.contains("drop", ignoreCase = true)) "banner" else if (isRules) "thumbnail" else "banner"
                }

                var bannerUrl = ""
                var thumbUrl = ""
                if (decision == "banner") {
                    bannerUrl = pollinations.generateAndVerifyImage("$cleanPrompt aesthetic Discord banner", 1024, 576).getOrDefault("")
                } else if (decision == "thumbnail") {
                    thumbUrl = pollinations.generateAndVerifyImage("$cleanPrompt emblem icon badge", 512, 512).getOrDefault("")
                }

                val autoDraft = DiscordEmbedDraft(
                    content = if (isRules || isEvent) "@here" else "",
                    hasEmbed = true,
                    title = autoTitle,
                    description = autoDesc,
                    colorInt = autoColor,
                    imageUrl = bannerUrl,
                    thumbnailUrl = thumbUrl,
                    footerText = "Crafted with Ruka Studio",
                    includeTimestamp = true
                )

                val summaryText = "Ruka Autonomous Engine • ${if (bannerUrl.isNotBlank()) "Pollinations 16:9 Banner" else if (thumbUrl.isNotBlank()) "Pollinations 1:1 Thumbnail" else "Text Embed"}"

                _studioState.update { state ->
                    state.copy(
                        isAiGenerating = false,
                        draft = autoDraft.copy(
                            usernameOverride = state.draft.usernameOverride,
                            avatarUrlOverride = state.draft.avatarUrlOverride
                        ),
                        lastAiSummary = summaryText
                    )
                }

                if (sendImmediately) {
                    dispatchStudioMessage()
                } else {
                    showBanner("$summaryText — Review & tap Send!")
                }
                return@launch
            }

            _studioState.update { it.copy(isAiGenerating = true, lastAiSummary = "") }
            val combinedRules = buildString {
                if (tone.isNotBlank()) append("Tone: $tone. ")
                if (rules.isNotBlank()) append(rules.trim())
            }.trim()

            val fallbackPairs = repo.getAllProviderKeys()
                .filter { it.isFallback && it.id != keyId }
                .mapNotNull { fb ->
                    val secret = repo.getProviderApiKey(fb.id)
                    if (secret.isNullOrBlank()) null else fb to secret
                }

            val (res, outcome) = aiRouter.generateStructuredEmbed(
                keyEntity = keyEntity,
                apiKey = apiKey,
                modelOverride = modelOverride.ifBlank { null },
                persona = persona,
                topicPrompt = prompt,
                rulesPrompt = combinedRules,
                imageMode = imageMode,
                fallbackPairs = fallbackPairs
            )

            var bannerUrl = ""
            var thumbUrl = ""
            val decision = outcome?.imageDecision ?: "none"
            val imgPrompt = outcome?.imagePrompt.orEmpty()

            if (decision == "banner") {
                val p = imgPrompt.ifBlank { outcome?.draft?.title ?: prompt }
                bannerUrl = pollinations.generateAndVerifyImage(p, 1024, 576).getOrDefault("")
            } else if (decision == "thumbnail") {
                val p = imgPrompt.ifBlank { outcome?.draft?.title ?: prompt }
                thumbUrl = pollinations.generateAndVerifyImage(p, 512, 512).getOrDefault("")
            }

            val summaryText = buildString {
                append("Ruka drafted via ${res.modelUsed.substringAfterLast('/')}")
                append(
                    when {
                        bannerUrl.isNotBlank() -> " • Added Pollinations 16:9 banner"
                        thumbUrl.isNotBlank() -> " • Added Pollinations 1:1 thumbnail"
                        else -> " • Text-only embed (no image)"
                    }
                )
            }

            _studioState.update { state ->
                val updatedDraft = when {
                    res.success && outcome?.draft != null -> outcome.draft.copy(
                        imageUrl = if (decision == "none") "" else bannerUrl.ifBlank { state.draft.imageUrl },
                        thumbnailUrl = if (decision == "none") "" else thumbUrl.ifBlank { state.draft.thumbnailUrl },
                        usernameOverride = state.draft.usernameOverride,
                        avatarUrlOverride = state.draft.avatarUrlOverride
                    )
                    res.success -> state.draft.copy(
                        description = res.text,
                        hasEmbed = true,
                        imageUrl = bannerUrl.ifBlank { state.draft.imageUrl },
                        thumbnailUrl = thumbUrl.ifBlank { state.draft.thumbnailUrl }
                    )
                    else -> state.draft
                }
                state.copy(
                    isAiGenerating = false,
                    draft = updatedDraft,
                    lastAiSummary = if (res.success) summaryText else ""
                )
            }

            if (!res.success) {
                showBanner(res.errorMessage ?: "AI generation failed", isError = true)
                return@launch
            }

            if (sendImmediately) {
                dispatchStudioMessage()
            } else {
                showBanner("$summaryText — Review & tap Send!")
            }
        }
    }

    fun dispatchStudioMessage() {
        val state = _studioState.value
        val draft = state.draft
        if (draft.content.isBlank() && !draft.hasEmbed) {
            showBanner("Add message content or enable the embed before sending", isError = true)
            return
        }

        viewModelScope.launch {
            _studioState.update { it.copy(isSending = true) }
            if (state.destinationMode == StudioDestinationMode.WEBHOOK) {
                val hook = webhooks.value.firstOrNull { it.id == state.selectedWebhookId }
                    ?: webhooks.value.firstOrNull()
                if (hook == null) {
                    _studioState.update { it.copy(isSending = false) }
                    showBanner("Add and select a Webhook first", isError = true)
                    return@launch
                }
                val finalDraft = draft.copy(
                    usernameOverride = draft.usernameOverride.ifBlank { hook.defaultUsername },
                    avatarUrlOverride = draft.avatarUrlOverride.ifBlank { hook.defaultAvatarUrl }
                )
                val res = rest.sendWebhook(hook.url, finalDraft)
                _studioState.update { it.copy(isSending = false) }
                repo.logActivity(
                    category = "DISPATCH",
                    title = draft.title.ifBlank { "Webhook Message" },
                    targetLabel = hook.name,
                    detail = if (res.success) "Delivered via Webhook" else (res.errorMessage ?: "Failed"),
                    statusCode = res.statusCode,
                    isSuccess = res.success,
                    payloadJson = EmbedCodec.toJson(finalDraft)
                )
                if (res.success) showBanner("Dispatched to ${hook.name}!")
                else showBanner(res.errorMessage ?: "Webhook send failed", isError = true)
            } else {
                val bot = bots.value.firstOrNull { it.id == state.selectedBotId }
                val channelId = state.selectedChannelId.trim()
                if (bot == null || channelId.isBlank()) {
                    _studioState.update { it.copy(isSending = false) }
                    showBanner("Select a verified Bot and target Channel", isError = true)
                    return@launch
                }
                val token = repo.getBotToken(bot.id)
                if (token.isNullOrBlank()) {
                    _studioState.update { it.copy(isSending = false) }
                    showBanner("Missing bot token for ${bot.name}", isError = true)
                    return@launch
                }
                val res = rest.sendBotChannelMessage(token, channelId, draft)
                var pinned = false
                if (res.success && state.pinAfterSend && !res.data.isNullOrBlank() && res.data != "sent") {
                    pinned = rest.pinMessage(token, channelId, res.data).success
                }
                _studioState.update { it.copy(isSending = false) }
                val reconcileTag = if (res.reconciledAfterTimeout) " (confirmed after timeout)" else ""
                repo.logActivity(
                    category = "DISPATCH",
                    title = draft.title.ifBlank { "Bot Channel Message" },
                    targetLabel = "${bot.name} • #${state.selectedChannelName.ifBlank { channelId }}",
                    detail = if (res.success) {
                        (if (pinned) "Delivered & pinned by ${bot.name}$reconcileTag" else "Delivered by ${bot.name}$reconcileTag")
                    } else {
                        res.errorMessage ?: "Failed"
                    },
                    statusCode = res.statusCode,
                    isSuccess = res.success,
                    payloadJson = EmbedCodec.toJson(draft)
                )
                if (res.success) {
                    showBanner(
                        when {
                            res.reconciledAfterTimeout -> "Confirmed & reconciled after timeout via ${bot.name}!"
                            pinned -> "Sent & pinned via ${bot.name}!"
                            else -> "Sent via ${bot.name}!"
                        }
                    )
                } else {
                    val errMsg = if (res.uncertainTimeout) {
                        res.errorMessage ?: "Send timed out with uncertain outcome — verify channel before retrying."
                    } else {
                        res.errorMessage ?: "Channel send failed"
                    }
                    showBanner(errMsg, isError = true)
                }
            }
        }
    }

    fun broadcastToMultipleWebhooks(webhookIds: Set<Long>) {
        if (webhookIds.isEmpty()) return
        val draft = _studioState.value.draft
        viewModelScope.launch {
            _studioState.update { it.copy(isSending = true) }
            val targets = webhooks.value.filter { webhookIds.contains(it.id) }
            var ok = 0
            targets.forEach { hook ->
                val finalDraft = draft.copy(
                    usernameOverride = draft.usernameOverride.ifBlank { hook.defaultUsername },
                    avatarUrlOverride = draft.avatarUrlOverride.ifBlank { hook.defaultAvatarUrl }
                )
                val res = rest.sendWebhook(hook.url, finalDraft)
                if (res.success) ok++
                repo.logActivity(
                    category = "DISPATCH",
                    title = draft.title.ifBlank { "Broadcast Message" },
                    targetLabel = hook.name,
                    detail = if (res.success) "Multi-webhook broadcast" else (res.errorMessage ?: "Failed"),
                    statusCode = res.statusCode,
                    isSuccess = res.success,
                    payloadJson = EmbedCodec.toJson(finalDraft)
                )
                delay(200)
            }
            _studioState.update { it.copy(isSending = false) }
            showBanner("Broadcast delivered to $ok/${targets.size} webhooks")
        }
    }

    fun scheduleStudioPost(delayMinutes: Int) {
        val state = _studioState.value
        val draft = state.draft
        if (draft.content.isBlank() && !draft.hasEmbed) {
            showBanner("Add content or embed before scheduling", isError = true)
            return
        }
        viewModelScope.launch {
            val triggerAt = System.currentTimeMillis() + delayMinutes.coerceAtLeast(1) * 60_000L
            if (state.destinationMode == StudioDestinationMode.WEBHOOK) {
                val hook = webhooks.value.firstOrNull { it.id == state.selectedWebhookId } ?: webhooks.value.firstOrNull()
                if (hook == null) {
                    showBanner("Select a Webhook first", isError = true)
                    return@launch
                }
                val postId = repo.saveScheduledPost(
                    ScheduledPostEntity(
                        title = draft.title.ifBlank { draft.content.take(36).ifBlank { "Scheduled Webhook" } },
                        targetLabel = hook.name,
                        destinationMode = StudioDestinationMode.WEBHOOK.name,
                        webhookId = hook.id,
                        embedJson = EmbedCodec.toJson(draft),
                        scheduledAtMs = triggerAt
                    )
                )
                ScheduledPostWorkScheduler.enqueue(app, postId, triggerAt)
            } else {
                val bot = bots.value.firstOrNull { it.id == state.selectedBotId }
                if (bot == null || state.selectedChannelId.isBlank()) {
                    showBanner("Select a Bot and Channel first", isError = true)
                    return@launch
                }
                val postId = repo.saveScheduledPost(
                    ScheduledPostEntity(
                        title = draft.title.ifBlank { draft.content.take(36).ifBlank { "Scheduled Bot Post" } },
                        targetLabel = "${bot.name} • #${state.selectedChannelName.ifBlank { state.selectedChannelId }}",
                        destinationMode = StudioDestinationMode.BOT_CHANNEL.name,
                        botId = bot.id,
                        channelId = state.selectedChannelId,
                        embedJson = EmbedCodec.toJson(draft),
                        scheduledAtMs = triggerAt
                    )
                )
                ScheduledPostWorkScheduler.enqueue(app, postId, triggerAt)
            }
            showBanner("Scheduled post for ${delayMinutes}m from now")
        }
    }

    fun sendScheduledPostNow(post: ScheduledPostEntity) {
        viewModelScope.launch {
            val ready = post.copy(status = "PENDING", scheduledAtMs = System.currentTimeMillis(), errorDetail = "")
            repo.updateScheduledPost(ready)
            ScheduledPostWorkScheduler.enqueue(app, ready.id, ready.scheduledAtMs)
            showBanner("Queued ${post.title} for immediate delivery")
        }
    }

    fun delayScheduledPost(post: ScheduledPostEntity, addMinutes: Int = 15) {
        viewModelScope.launch {
            val base = maxOf(System.currentTimeMillis(), post.scheduledAtMs)
            val updated = post.copy(scheduledAtMs = base + addMinutes * 60_000L, status = "PENDING", errorDetail = "")
            repo.updateScheduledPost(updated)
            ScheduledPostWorkScheduler.enqueue(app, updated.id, updated.scheduledAtMs)
            showBanner("Rescheduled +${addMinutes}m")
        }
    }

    fun retryScheduledPost(post: ScheduledPostEntity) {
        viewModelScope.launch {
            val reset = post.copy(status = "PENDING", scheduledAtMs = System.currentTimeMillis(), errorDetail = "")
            repo.updateScheduledPost(reset)
            ScheduledPostWorkScheduler.enqueue(app, reset.id, reset.scheduledAtMs)
            showBanner("Queued ${post.title} for retry")
        }
    }

    fun deleteScheduledPost(id: Long) {
        ScheduledPostWorkScheduler.cancel(app, id)
        viewModelScope.launch { repo.deleteScheduledPost(id) }
    }

    fun saveCurrentDraftAsTemplate(title: String, category: String) {
        viewModelScope.launch {
            val draft = _studioState.value.draft
            repo.saveTemplate(
                TemplateEntity(
                    title = title.trim().ifBlank { draft.title.ifBlank { "Custom Template" } },
                    category = category.trim().ifBlank { "Custom" },
                    content = draft.content,
                    embedJson = EmbedCodec.toJson(draft)
                )
            )
            showBanner("Saved to Templates")
        }
    }

    fun seedStarterTemplates() {
        viewModelScope.launch {
            BuiltInStudioPresets.forEach { preset ->
                repo.saveTemplate(
                    TemplateEntity(
                        title = preset.label,
                        category = preset.category,
                        content = preset.draft.content,
                        embedJson = EmbedCodec.toJson(preset.draft)
                    )
                )
            }
            showBanner("Added ${BuiltInStudioPresets.size} starter templates")
        }
    }

    fun loadTemplateIntoStudio(template: TemplateEntity) {
        val loaded = EmbedCodec.fromJson(template.embedJson, template.content)
        _studioState.update { it.copy(draft = loaded) }
        _showLogsOverlay.value = false
        _currentTab.value = RukaTab.STUDIO
        showBanner("Loaded \"${template.title}\" into Studio")
    }

    fun loadLogPayloadIntoStudio(log: ActivityLogEntity) {
        if (log.payloadJson.isBlank()) return
        val loaded = EmbedCodec.fromJson(log.payloadJson)
        _studioState.update { it.copy(draft = loaded) }
        _showLogsOverlay.value = false
        _currentTab.value = RukaTab.STUDIO
        showBanner("Cloned log payload into Studio")
    }

    fun deleteTemplate(id: Long) {
        viewModelScope.launch { repo.deleteTemplate(id) }
    }

    fun clearLogs() {
        viewModelScope.launch {
            repo.clearLogs()
            showBanner("Activity logs cleared")
        }
    }
}
