package com.example.engine

import android.content.IntentSender
import android.graphics.BitmapFactory
import com.example.ai.CatalogModel
import com.example.ai.ChatAttachment
import com.example.ai.ChatTurn
import com.example.ai.ConversationContextCompactor
import com.example.ai.GroundingCitation
import com.example.ai.ModelCapability
import com.example.ai.ModelExecutionProfile
import com.example.ai.NormalizedChatRequest
import com.example.ai.NormalizedStreamEvent
import com.example.ai.PastedArtifactDescriptor
import com.example.ai.ProgressiveContextReader
import com.example.ai.PromptInjectionBuilder
import com.example.ai.ProviderAdapter
import com.example.ai.ProviderErrorKind
import com.example.ai.ProviderId
import com.example.ai.ProviderRequestQueue
import com.example.ai.ProviderTelemetryUtils
import com.example.ai.ReasoningBlock
import com.example.ai.RefusalDetector
import com.example.ai.StructuredToolCall
import com.example.ai.TextSection
import com.example.ai.WorkspacePreferenceMemorySynthesizer
import com.example.core.AioContainer
import com.example.core.security.SecretProviderKey
import com.example.data.local.ChatTaskRecordEntity
import com.example.data.local.CreationCheckpointEntity
import com.example.data.local.CreationRegistryEntity
import com.example.data.local.DevFileEntity
import com.example.data.local.DraftBuildEntity
import com.example.data.local.GeminiConnectionMode
import com.example.data.local.MessageEntity
import com.example.data.local.ModelCallDiagnosticEntity
import com.example.data.local.WebSessionLimitPolicy
import com.example.gemini.protocol.AccountRef
import com.example.gemini.protocol.GeminiMediaItem
import com.example.gemini.protocol.GeminiTextSanitizer
import com.example.ui.components.ArtifactCategory
import com.example.ui.components.EmptyReplyPromptUi
import com.example.ui.components.RateLimitAskPromptUi
import com.example.ui.components.serializeMessageExtrasJson
import com.example.voice.DeviceIntentRouter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

data class StepTurnOutcome(
    val finalContent: String = "",
    val finalReasoning: String = "",
    val patchedFilePaths: List<String> = emptyList(),
    val duskFileMarkers: List<String> = emptyList(),
    val toolConfirmations: List<AioToolInvocation> = emptyList(),
    val error: String? = null,
    val messageSaved: Boolean = false
)

interface AiTurnCallbacks {
    fun onStatus(message: String?) {}
    fun onNotice(message: String?) {}
    fun onStreamUpdate(
        streamedText: String,
        reasoningText: String,
        segmentsJson: String,
        todosJson: String
    ) {}
    fun onToolConfirmations(messageId: String, items: List<AioToolInvocation>) {}
    suspend fun awaitToolApproval(
        messageId: String,
        call: AioToolInvocation,
        detail: String
    ): Pair<Boolean, String> = false to "Skipped in background"

    suspend fun awaitConsent(sender: IntentSender): Boolean = false
    fun onTurnError(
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
    ) {}
    fun onRateLimitAskPrompt(prompt: RateLimitAskPromptUi) {}
    fun onEmptyReplyPrompt(prompt: EmptyReplyPromptUi) {}
    fun onRoadmapProgress(
        stepLabel: String,
        phase: String,
        progressPercent: Int,
        failed: Boolean = false
    ) {}
}

/**
 * Headless AI Execution Engine designed to execute inside `:workstation_engine`
 * ([AiWorkerProcessService]) completely detached from the UI Activity lifecycle.
 *
 * Streams model tokens, invokes workspace/Dusk/WebGL tools, runs offscreen verification &
 * auto-repair, persists checkpoints/Room messages, and pushes incremental live snapshots via
 * [AiTurnCallbacks] so any UI process can attach, detach, crash, and seamlessly reconnect.
 */
class AiTurnEngine(
    private val container: AioContainer
) {
    val toolExecutor = AioToolExecutor(container)
    private val turnTimelineBuilder = TurnTimelineBuilder()

    @Volatile
    private var lastStreamedText = ""

    @Volatile
    private var lastReasoningText = ""

    @Volatile
    private var assistantMessageSaved = false

    fun hasSavedAssistantMessage(): Boolean = assistantMessageSaved

    fun currentPartialStreamText(): String = lastStreamedText

    fun currentPartialReasoningText(): String = lastReasoningText

    private data class StreamPromptContext(
        val projectId: String,
        val attachments: List<ChatAttachment>,
        val rawHistory: List<ChatTurn>,
        val isCreationRequest: Boolean,
        val isPlanRun: Boolean = false,
        val isApprovedPlanRun: Boolean = false,
        val turnIntent: TurnIntent = TurnIntent.CASUAL_CHAT,
        val activeCreation: ActiveCreationSource?,
        val workspaceSystemPrompt: String,
        val knowledgeContextSummary: String,
        val resolvedPastedArtifacts: List<PastedArtifactDescriptor>,
        val stagedWorkflowInstruction: String,
        val toolCaps: ToolEnvironmentCapabilities,
        val includeDeviceActionsInCoding: Boolean,
        val isDeviceOrDiagTurn: Boolean,
        val liveDiagLine: String?,
        val activeMemorySliceXml: String = "",
        val hasCachedActiveTarget: Boolean = false,
        val domainSkillsBlock: String = "",
        val preferSingleRunnableOutput: Boolean = false,
        val compactForWebSession: Boolean = false,
        val userMemoryBlock: String = "",
        val toolProfile: AioToolProfile = AioToolProfile.WORKSPACE,
        val steeringDirective: String = ""
    )

    private data class StreamPassResult(
        val text: String,
        val reasoning: String,
        val citations: List<GroundingCitation>,
        val error: String?,
        val errorKind: ProviderErrorKind = ProviderErrorKind.UNKNOWN,
        val stopReason: String = "",
        val toolCalls: List<StructuredToolCall> = emptyList(),
        val reasoningBlocks: List<ReasoningBlock> = emptyList(),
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
        val mediaItems: List<GeminiMediaItem> = emptyList()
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
        val finalAdapter: ProviderAdapter? = null,
        val updatedSystemPrompt: String? = null,
        val mediaItems: List<GeminiMediaItem> = emptyList(),
        val stopReason: String = ""
    )

    private fun dedupeMediaItems(items: List<GeminiMediaItem>): List<GeminiMediaItem> {
        if (items.size <= 1) return items
        val merged = LinkedHashMap<String, GeminiMediaItem>()
        items.forEach { item ->
            val key = item.id.ifBlank {
                item.url.substringAfter("/stream/", item.url).substringBefore('?').substringBefore('#')
            }
            val prev = merged[key]
            if (prev == null) {
                merged[key] = item
            } else {
                val upgradeKind = prev.kind == com.example.gemini.protocol.GeminiMediaKind.IMAGE &&
                    item.kind != com.example.gemini.protocol.GeminiMediaKind.IMAGE
                val addCover = prev.coverArtUrl.isBlank() && item.coverArtUrl.isNotBlank() &&
                    item.coverArtUrl != item.url
                val upgradeTitle = (prev.title.isBlank() || prev.title.equals(prev.kind.name, ignoreCase = true)) &&
                    item.title.isNotBlank() && !item.title.equals(item.kind.name, ignoreCase = true)
                merged[key] = prev.copy(
                    kind = if (upgradeKind) item.kind else prev.kind,
                    mimeType = if (upgradeKind && item.mimeType.isNotBlank()) item.mimeType else prev.mimeType,
                    coverArtUrl = if (addCover) item.coverArtUrl else prev.coverArtUrl,
                    title = if (upgradeTitle) item.title else prev.title
                )
            }
        }
        return merged.values.toList()
    }

    private fun mergeMediaItems(
        target: MutableList<GeminiMediaItem>,
        incoming: List<GeminiMediaItem>
    ) {
        if (incoming.isEmpty()) return
        val merged = dedupeMediaItems(target + incoming)
        target.clear()
        target.addAll(merged)
    }

    @Volatile
    private var lastStreamPushMs: Long = 0L

    private fun pushStreamSnapshot(callbacks: AiTurnCallbacks) {
        lastStreamPushMs = System.currentTimeMillis()
        val segmentsJson = TurnTimelineCodec.encodeTraceMarker(
            turnTimelineBuilder.snapshot(),
            omitTrailingProse = true
        )
        val todosJson = AutoTodoParser.encodeTraceMarker(toolExecutor.autoTodoTracker.items.value)
        callbacks.onStreamUpdate(
            streamedText = lastStreamedText,
            reasoningText = lastReasoningText,
            segmentsJson = segmentsJson,
            todosJson = todosJson
        )
    }

    private fun pushStreamSnapshotThrottled(callbacks: AiTurnCallbacks) {
        val now = System.currentTimeMillis()
        val textLen = lastStreamedText.length
        val minIntervalMs = when {
            textLen > 20_000 -> 160L
            textLen > 6_000 -> 95L
            else -> 50L
        }
        if (lastStreamPushMs == 0L || now - lastStreamPushMs >= minIntervalMs) {
            pushStreamSnapshot(callbacks)
        }
    }

    private suspend fun resolveAttachmentsForTurn(request: AiWorkerTurnRequest): List<ChatAttachment> {
        val msgId = request.attachmentMessageId
        val entities = if (msgId.isNotBlank()) {
            runCatching { container.database.chatAttachmentDao().listByMessage(msgId) }.getOrDefault(emptyList())
        } else {
            runCatching { container.database.chatAttachmentDao().listByConversation(request.conversationId) }
                .getOrDefault(emptyList())
                .takeLast(6)
        }
        return if (entities.isEmpty()) emptyList() else ChatAttachmentStore.rehydrateAttachments(entities)
    }

    private suspend fun resolveConversationAttachments(convId: String): List<ChatAttachment> {
        if (convId.isBlank()) return emptyList()
        val persisted = runCatching {
            container.database.chatAttachmentDao().listByConversation(convId)
        }.getOrDefault(emptyList()).takeLast(6)
        return if (persisted.isEmpty()) emptyList() else ChatAttachmentStore.rehydrateAttachments(persisted)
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

    private suspend fun providerAccountKeyHash(
        providerId: ProviderId,
        connMode: GeminiConnectionMode,
        activeWebAccountId: String
    ): String {
        val secretKey = when (providerId) {
            ProviderId.GEMINI -> {
                if (connMode == GeminiConnectionMode.WEB_SESSION) {
                    val acctId = activeWebAccountId.ifBlank { "default_web" }
                    return ProviderTelemetryUtils.hashAccountKey("web_session_$acctId")
                }
                return container.geminiAdapter.accountKeyHash()
            }
            ProviderId.OPENROUTER -> SecretProviderKey.OPENROUTER
            ProviderId.GROQ -> SecretProviderKey.GROQ
            ProviderId.CEREBRAS -> SecretProviderKey.CEREBRAS
            ProviderId.CLOUDFLARE -> SecretProviderKey.CLOUDFLARE
            ProviderId.DEEPSEEK -> SecretProviderKey.DEEPSEEK
            ProviderId.XAI -> SecretProviderKey.XAI
            ProviderId.ANTHROPIC -> SecretProviderKey.ANTHROPIC
            ProviderId.OPENAI -> SecretProviderKey.OPENAI
            ProviderId.POLLINATIONS -> SecretProviderKey.POLLINATIONS
            ProviderId.CUSTOM -> null
        }
        val raw = secretKey?.let { container.keyVault.getKey(it) }.orEmpty().ifBlank { "default" }
        return ProviderTelemetryUtils.hashAccountKey(raw)
    }

    private suspend fun computeActiveCooldownModels(
        models: List<CatalogModel>,
        connMode: GeminiConnectionMode,
        activeWebAccountId: String
    ): Set<String> {
        val now = System.currentTimeMillis()
        val cooldowns = runCatching {
            container.database.providerCooldownDao().observeActive(now).first()
        }.getOrDefault(emptyList())
        if (cooldowns.isEmpty()) return emptySet()
        val acctByProvider = mutableMapOf<ProviderId, String>()
        val result = mutableSetOf<String>()
        for (model in models) {
            val acctHash = acctByProvider.getOrPut(model.providerId) {
                providerAccountKeyHash(model.providerId, connMode, activeWebAccountId)
            }
            val cooled = cooldowns.any { cd ->
                cd.resetAtMillis > now &&
                    cd.providerId == model.providerId.id &&
                    (cd.modelId.isBlank() || cd.modelId == model.id) &&
                    (cd.accountKeyHash == "default" || cd.accountKeyHash == acctHash)
            }
            if (cooled) result += "${model.providerId.id}:${model.id}"
        }
        return result
    }

    private suspend fun isModelInCooldown(
        model: CatalogModel,
        connMode: GeminiConnectionMode,
        activeWebAccountId: String
    ): Boolean = computeActiveCooldownModels(listOf(model), connMode, activeWebAccountId)
        .contains("${model.providerId.id}:${model.id}")

    private suspend fun markModelRateLimited(
        model: CatalogModel,
        connMode: GeminiConnectionMode,
        activeWebAccountId: String,
        errorMessage: String? = null,
        cooldownMs: Long? = null,
        statusCode: Int? = null,
        sourceHeader: String = ""
    ) {
        val acctHash = providerAccountKeyHash(model.providerId, connMode, activeWebAccountId)
        val resolvedMs = cooldownMs ?: CrashRecoveryCoordinator.parseRetryAfterMillis(
            headerValue = sourceHeader.ifBlank { null },
            errorMessage = errorMessage,
            defaultMs = 45_000L
        )
        runCatching {
            container.cloudRuntimeSyncRepository.saveProviderCooldown(
                providerId = model.providerId.id,
                modelId = model.id,
                accountKeyHash = acctHash,
                reason = errorMessage?.take(160)?.ifBlank { "Rate limit reached" } ?: "Rate limit reached",
                retryAfterMillis = resolvedMs,
                fallbackProviderId = "",
                statusCode = statusCode ?: 429,
                sourceHeader = sourceHeader
            )
        }
    }

    suspend fun executeTurn(
        request: AiWorkerTurnRequest,
        catalog: List<CatalogModel>,
        connectedProviders: Set<ProviderId>,
        callbacks: AiTurnCallbacks
    ): StepTurnOutcome {
        val convId = request.conversationId
        var activeModel = request.model
        lastStreamedText = ""
        lastReasoningText = ""
        assistantMessageSaved = false
        turnTimelineBuilder.reset()
        toolExecutor.autoTodoTracker.clear()

        val prefs = runCatching { container.preferencesStore.preferences.first() }
            .getOrDefault(com.example.data.local.AppPreferences())
        val devMode = prefs.developerMode
        val autoApproveActions = prefs.autoApproveActions
        val aioTier = prefs.aioTier
        val defaultStorageBackend = prefs.defaultStorageBackend
        val geminiConnMode = prefs.geminiConnectionMode
        val activeWebAccountId = prefs.activeWebAccountId
        val activeWorkspaceId = request.workspaceId.ifBlank { prefs.activeWorkspaceId }

        try {
            val attachments = resolveAttachmentsForTurn(request)
            val rawEntities = container.database.messageDao().listByConversation(convId)
            val baseHistory = rawEntities.map {
                ChatTurn(if (it.role == "assistant") "assistant" else "user", it.content)
            }
            val rawHistory = if (!request.approvedStepOverridePrompt.isNullOrBlank()) {
                baseHistory + ChatTurn("user", request.approvedStepOverridePrompt)
            } else {
                baseHistory
            }

            val resolvedPastedArtifacts = if (request.pastedArtifacts.isNotEmpty()) {
                request.pastedArtifacts
            } else {
                val lastUserEntity = rawEntities.lastOrNull { it.role == "user" }
                val artId = lastUserEntity?.pastedArtifactId.orEmpty()
                if (artId.isNotBlank()) {
                    val entity = runCatching { container.database.localSourceArtifactDao().getById(artId) }.getOrNull()
                    if (entity != null) {
                        listOf(
                            PastedArtifactDescriptor(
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
            val classifiedIntent = IntentClassifier.classify(latestUserMsg)
            if (classifiedIntent.isPunctuationOnly && !request.deferMessageSaveForSequencer) {
                val nowMs = System.currentTimeMillis()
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
                assistantMessageSaved = true
                return StepTurnOutcome(messageSaved = true)
            }

            val isPlanRun = false
            val isApprovedPlanRun = request.isApprovedPlanOverride
            val activeConvEntity = runCatching { container.database.conversationDao().getById(convId) }.getOrNull()
            val hasAttachedSource = attachments.any { (it.textSnippet?.length ?: 0) >= 120 } || resolvedPastedArtifacts.isNotEmpty()
            val hasInThreadCreation = CreationSourceTracker.findLatestInHistory(rawHistory) != null
            val prefersSingleShotPrompt = WorkModeResolver.prefersSingleShotCreation(latestUserMsg)
            val preliminaryIntent = CreationSourceTracker.classifyPromptIntent(
                prompt = latestUserMsg,
                hasInThreadCreation = hasInThreadCreation,
                hasExplicitSourceAttachment = hasAttachedSource
            )
            val isFreshSingleShotRequest = prefersSingleShotPrompt &&
                !hasAttachedSource &&
                !isApprovedPlanRun &&
                request.projectId.isBlank() &&
                preliminaryIntent == PromptIntent.CREATE_NEW

            val projectId = request.projectId.takeIf { it.isNotBlank() }
                ?: if (isFreshSingleShotRequest) {
                    "proj_ss_${convId.takeLast(6).replace(Regex("[^A-Za-z0-9_-]"), "_")}_${UUID.randomUUID().toString().take(6)}"
                } else {
                    activeConvEntity?.boundProjectId?.takeIf { it.isNotBlank() }
                        ?: run {
                            val generatedId = "proj_${convId.takeLast(10).replace(Regex("[^A-Za-z0-9_-]"), "_")}"
                            if (activeConvEntity != null) {
                                runCatching {
                                    container.database.conversationDao().upsert(activeConvEntity.copy(boundProjectId = generatedId))
                                }
                            }
                            generatedId
                        }
                }

            val vfsManifest = if (isFreshSingleShotRequest) null else runCatching { container.aioSandboxVfs.readManifest(projectId) }.getOrNull()
            val vfsFiles = if (isFreshSingleShotRequest) emptyMap() else runCatching { container.aioSandboxVfs.readTextFilesForCompile(projectId) }.getOrDefault(emptyMap())
            val existingCachedFiles = if (isFreshSingleShotRequest) emptyList() else runCatching { container.projectFileCacheRepository.listProjectFiles(projectId) }.getOrDefault(emptyList())
            val hasVfsProjectFiles = !isFreshSingleShotRequest && (
                vfsFiles.keys.any { !it.startsWith("docs/") && it != "project.aio" } ||
                    existingCachedFiles.any { !it.path.startsWith("docs/") && !it.path.startsWith("artifacts/") } ||
                    (vfsManifest != null && vfsManifest.patchCount > 0)
                )

            val rawPromptIntent = CreationSourceTracker.classifyPromptIntent(
                prompt = latestUserMsg,
                hasInThreadCreation = hasInThreadCreation || hasVfsProjectFiles,
                hasExplicitSourceAttachment = hasAttachedSource
            )
            val isDeviceActionTurn = DeviceIntentRouter.classifyUtterance(
                transcript = latestUserMsg,
                inputSource = DeviceIntentRouter.IntentInputSource.TEXT_CHAT
            ) != null
            val turnIntent = TurnIntentRouter.classify(
                prompt = latestUserMsg,
                planModeEnabled = isPlanRun,
                webSearchEnabled = request.searchGroundingEnabled,
                hasActiveProjectTarget = hasInThreadCreation || isApprovedPlanRun || hasVfsProjectFiles,
                hasAttachments = attachments.isNotEmpty() || resolvedPastedArtifacts.isNotEmpty(),
                isDeviceActionMatch = isDeviceActionTurn
            )
            val promptIntent = if (turnIntent == TurnIntent.CASUAL_CHAT &&
                classifiedIntent.intent == UserIntent.CHAT &&
                !hasAttachedSource &&
                !isApprovedPlanRun
            ) {
                PromptIntent.CASUAL_CHAT
            } else {
                rawPromptIntent
            }

            val prefersSingleShotNew = prefersSingleShotPrompt &&
                !hasAttachedSource &&
                rawPromptIntent == PromptIntent.CREATE_NEW &&
                !hasInThreadCreation &&
                !hasVfsProjectFiles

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
            } else null

            val localArtifactsForConv = if (hasAttachedSource || hasInThreadCreation ||
                hasVfsProjectFiles ||
                promptIntent == PromptIntent.EDIT_CREATION ||
                savedDevFiles.isNotEmpty()
            ) {
                runCatching { container.database.localSourceArtifactDao().listByConversation(convId) }.getOrDefault(emptyList())
            } else emptyList()

            val isCreationRequest = isApprovedPlanRun ||
                hasAttachedSource ||
                activeCreation != null ||
                (hasVfsProjectFiles && promptIntent != PromptIntent.CASUAL_CHAT && promptIntent != PromptIntent.STOP) ||
                (turnIntent == TurnIntent.PROJECT_BUILD &&
                    (promptIntent == PromptIntent.CREATE_NEW || promptIntent == PromptIntent.EDIT_CREATION))

            val shouldBindMultiFileWorkspace = !prefersSingleShotPrompt &&
                (isApprovedPlanRun || hasAttachedSource || hasVfsProjectFiles || (isCreationRequest &&
                    WorkModeResolver.shouldUseDuskScaffold(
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
            } else null

            val executionProfile = ModelExecutionProfile.resolve(activeModel)
            val turnSteeringForRun = runCatching {
                TurnSteeringMode.valueOf(request.steeringModeName)
            }.getOrDefault(TurnSteeringMode.AUTO)
            val turnRebuildFailureSummary = request.rebuildFailureSummary

            val activeMemorySlice = if (shouldBindMultiFileWorkspace || hasVfsProjectFiles || cachedActivePath != null) {
                runCatching {
                    container.activeMemorySliceBuilder.buildSlice(
                        projectId = projectId,
                        userPrompt = latestUserMsg,
                        focusFilePath = cachedActivePath,
                        profile = executionProfile
                    )
                }.getOrNull()
            } else null

            val activeMemorySliceXml = if (prefersSingleShotPrompt && !isApprovedPlanRun && cachedActivePath == null && !hasVfsProjectFiles) {
                ""
            } else {
                activeMemorySlice?.toXmlBlock().orEmpty()
            }
            val hasCachedActiveTarget = (cachedActivePath != null || hasVfsProjectFiles) && activeMemorySliceXml.isNotBlank()

            val detectedCategory = if (isCreationRequest && !isPlanRun && !isApprovedPlanRun) {
                AioStagedCreationEngine.detectIntendedCategory(latestUserMsg)
            } else null

            val stagedWorkflowInstruction = if (detectedCategory != null && !isPlanRun && !isApprovedPlanRun) {
                val isWorkspaceModeForStaging = !prefersSingleShotPrompt &&
                    (shouldBindMultiFileWorkspace || hasVfsProjectFiles || hasCachedActiveTarget)
                AioStagedCreationEngine.buildStageReasoningPrompt(
                    prompt = latestUserMsg,
                    category = detectedCategory,
                    isWorkspaceMode = isWorkspaceModeForStaging
                )
            } else ""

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

            val userMemoryBlock = runCatching {
                val savedPrefs = container.database.userPreferenceDao().listAll()
                val priorUserPrompts = rawEntities
                    .filter { it.role == "user" }
                    .dropLast(1)
                    .map { it.content }
                WorkspacePreferenceMemorySynthesizer.synthesizeMemoryBlock(
                    preferences = savedPrefs,
                    priorUserPrompts = priorUserPrompts
                )
            }.getOrDefault("")

            val isWebGeminiTurn = activeModel.providerId == ProviderId.GEMINI &&
                geminiConnMode == GeminiConnectionMode.WEB_SESSION
            val toolCaps = toolExecutor.currentCapabilities()
            val matchedSkills = if (isCreationRequest && !isPlanRun) {
                AioSkillRegistry.matchSkills(latestUserMsg, maxSkills = 3)
            } else emptyList()
            val directorBrief = if (isCreationRequest && !isPlanRun) {
                AioSkillRegistry.buildDirectorBrief(latestUserMsg)
            } else ""
            val domainSkillsBlock = AioSkillRegistry.formatSkillsBlock(
                skills = matchedSkills,
                compactForWebSession = isWebGeminiTurn,
                directorBrief = directorBrief
            )
            val workMode = WorkModeResolver.resolve(
                prompt = latestUserMsg,
                planModeEnabled = isPlanRun,
                planApproved = isApprovedPlanRun,
                hasActiveProjectTarget = hasCachedActiveTarget,
                isDeviceAction = turnIntent == TurnIntent.DEVICE_ACTION || promptIntent == PromptIntent.DEVICE_ACTION,
                isCasual = classifiedIntent.intent == UserIntent.CHAT || promptIntent == PromptIntent.CASUAL_CHAT
            )
            val preferSingleRunnableOutput = isCreationRequest &&
                !isPlanRun &&
                !isApprovedPlanRun &&
                !hasCachedActiveTarget &&
                (workMode == WorkMode.SINGLE_SHOT || prefersSingleShotPrompt)
            val toolProfile = when {
                preferSingleRunnableOutput -> AioToolProfile.SINGLE_SHOT
                isCreationRequest || isApprovedPlanRun || hasCachedActiveTarget -> AioToolProfile.WORKSPACE
                else -> AioToolProfile.RESEARCH_AND_MEDIA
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
                workspaceSystemPrompt = request.workspaceSystemPrompt,
                knowledgeContextSummary = request.knowledgeContextSummary,
                resolvedPastedArtifacts = resolvedPastedArtifacts,
                stagedWorkflowInstruction = stagedWorkflowInstruction,
                toolCaps = toolCaps,
                includeDeviceActionsInCoding = turnIntent == TurnIntent.DEVICE_ACTION || promptIntent == PromptIntent.DEVICE_ACTION,
                isDeviceOrDiagTurn = turnIntent == TurnIntent.DEVICE_ACTION || promptIntent == PromptIntent.DEVICE_ACTION || liveDiagLine != null,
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

            val reasoningAcc = StringBuilder()
            val effectiveHighThinking = request.highThinkingEnabled || isPlanRun ||
                (isCreationRequest && detectedCategory != null && detectedCategory != ArtifactCategory.ANIMATION_MOTION)
            if (!request.routingNote.isNullOrBlank()) {
                callbacks.onNotice(request.routingNote)
            }

            // Live web search + URL reader
            val explicitUrls = WebResearchClient.extractUrlsFromPrompt(latestUserMsg)
            val allowAutoSearch = toolCaps.isOnline &&
                !CreationSourceTracker.isCasualChatOrApproval(latestUserMsg) &&
                !CreationSourceTracker.isStopOrCancelPrompt(latestUserMsg)
            val runClientSearch = allowAutoSearch && (
                (activeModel.providerId != ProviderId.GEMINI &&
                    WebResearchClient.shouldAutoSearch(latestUserMsg, request.searchGroundingEnabled)) ||
                    (activeModel.providerId == ProviderId.GEMINI && !request.searchGroundingEnabled &&
                        WebResearchClient.shouldAutoSearch(latestUserMsg, searchGroundingEnabled = false))
                )

            val searchResults = mutableListOf<WebSearchResult>()
            val fetchedPages = mutableListOf<WebPageExtract>()
            val failedLinks = mutableListOf<WebFetchOutcome>()
            if (runClientSearch) {
                callbacks.onStatus("Searching live web…")
                searchResults += withTimeoutOrNull(4_500L) {
                    WebResearchClient.searchWeb(latestUserMsg, maxResults = 5)
                }.orEmpty()
            }
            if (toolCaps.isOnline && explicitUrls.isNotEmpty()) {
                callbacks.onStatus("Reading link…")
                val targetUrls = explicitUrls.take(2)
                val outcomes = withTimeoutOrNull(5_000L) {
                    coroutineScope {
                        targetUrls.map { url ->
                            async { WebResearchClient.fetchUrlDetailed(url, maxChars = 4_000) }
                        }.awaitAll()
                    }
                }
                if (outcomes == null) {
                    targetUrls.forEach { u ->
                        failedLinks += WebFetchOutcome(
                            url = u,
                            failureReason = "Timed out while reading link before response stream."
                        )
                    }
                    callbacks.onNotice("Could not read link quickly — continuing stream.")
                } else {
                    outcomes.forEach { out ->
                        val ext = out.extract
                        if (ext != null) fetchedPages += ext else failedLinks += out
                    }
                    if (fetchedPages.isEmpty() && failedLinks.isNotEmpty()) {
                        callbacks.onNotice("Could not read link (${failedLinks.first().failureReason ?: "blocked"}). Continuing…")
                    }
                }
            } else if (toolCaps.isOnline && explicitUrls.isEmpty() && searchResults.isNotEmpty() && !ProgressiveContextReader.isLowContextModel(activeModel)) {
                callbacks.onStatus("Reading source…")
                withTimeoutOrNull(3_200L) {
                    WebResearchClient.fetchUrlDetailed(searchResults.first().url, maxChars = 2_800).extract
                }?.let { fetchedPages += it }
            }
            callbacks.onStatus(null)
            val (webContextBlock, webCites) = WebResearchClient.formatResearchContext(
                searchResults = searchResults,
                pages = fetchedPages,
                maxTotalChars = if (ProgressiveContextReader.isLowContextModel(activeModel)) 2_400 else 5_500,
                failedLinks = failedLinks
            )
            var citations: List<GroundingCitation> = webCites

            var activeAdapter = container.providerRegistry.get(activeModel.providerId)
                ?: throw IllegalStateException("Adapter not registered for ${activeModel.providerId.displayName}")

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
                customInstructions = request.customInstructions,
                includeWorkspaceKnowledge = request.includeWorkspaceKnowledge,
                developerMode = devMode,
                aioTier = aioTier,
                autoApproveActions = autoApproveActions,
                defaultStorageBackendLabel = defaultStorageBackend.label,
                includeVerbatimSourceInPrompt = !capabilityAssessment.requiresProgressiveReading && !hasCachedActiveTarget
            )

            var usedProgressiveReader = false
            var requestTurns: List<ChatTurn>
            var requestAttachments: List<ChatAttachment> = attachments

            if (capabilityAssessment.requiresProgressiveReading) {
                val sections = buildProgressiveReadingSections(activeModel, attachments, activeCreation, latestUserMsg)
                if (sections.size >= 2) {
                    usedProgressiveReader = true
                    callbacks.onNotice(
                        if (devMode) "Reading ${sections.size} sections slowly for ${activeModel.displayName}…"
                        else "Reading ${sections.size} sections…"
                    )
                    val outcome = ProgressiveContextReader.readSectionsProgressively(
                        adapter = activeAdapter,
                        model = activeModel,
                        userGoal = latestUserMsg.take(600),
                        sections = sections,
                        maxSectionsToRead = 8
                    ) { heading, detail ->
                        callbacks.onNotice("$heading · $detail")
                    }
                    val goalPreview = if (latestUserMsg.length > 900) {
                        latestUserMsg.take(700) + "\n…[full prompt read in sections above]"
                    } else latestUserMsg
                    val synthesisPrompt = buildString {
                        append("USER REQUEST:\n").append(goalPreview).append("\n\n")
                        if (webContextBlock.isNotBlank()) append(webContextBlock).append("\n\n")
                        if (outcome.manifestLedger.isNotBlank()) append(outcome.manifestLedger).append("\n\n")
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
                    callbacks.onNotice(
                        if (outcome.omittedSections.isNotEmpty()) {
                            "Section reader active · ${outcome.sectionsRead}/${outcome.totalSections} sections read (${outcome.omittedSections.size} omitted for compact cap)"
                        } else {
                            "Section reader active · ${outcome.sectionsRead} sections inspected (${outcome.totalCharsRead / 1024} KB)"
                        }
                    )
                } else {
                    val compacted = ConversationContextCompactor.compactForRequest(
                        messages = rawHistory,
                        systemPrompt = systemPrompt,
                        model = activeModel,
                        maxRecentTurns = 6,
                        allowWorkspaceHints = promptCtx.toolProfile == AioToolProfile.WORKSPACE
                    )
                    requestTurns = appendSupplementalTurn(compacted.turns, if (isCreationRequest) null else activeCreation, webContextBlock)
                    if (devMode && compacted.summarizedTurnCount > 0) {
                        callbacks.onNotice("Sliding window active · ${compacted.summarizedTurnCount} earlier messages summarized")
                    }
                }
            } else {
                val augmentedHistory = rawHistory.toMutableList()
                val insertParts = buildList {
                    if (webContextBlock.isNotBlank()) add(webContextBlock)
                }
                if (insertParts.isNotEmpty() && augmentedHistory.isNotEmpty()) {
                    val last = augmentedHistory.last()
                    val combinedLast = insertParts.joinToString("\n\n") + "\n\n[USER REQUEST]\n" + last.content
                    augmentedHistory[augmentedHistory.lastIndex] = last.copy(content = combinedLast)
                }
                val compacted = ConversationContextCompactor.compactForRequest(
                    messages = augmentedHistory,
                    systemPrompt = systemPrompt,
                    model = activeModel,
                    maxRecentTurns = 8,
                    preserveLatestCreationSource = true,
                    allowWorkspaceHints = promptCtx.toolProfile == AioToolProfile.WORKSPACE
                )
                requestTurns = compacted.turns
                if (devMode && compacted.summarizedTurnCount > 0) {
                    callbacks.onNotice("Sliding window active · ${compacted.summarizedTurnCount} earlier messages summarized (~${compacted.estimatedInputTokens} tok)")
                }
            }

            val initialRecitation = if (!isApprovedPlanRun) {
                ""
            } else if (isWebGeminiTurn) {
                val activePt = existingPlanState?.activePoint
                if (activePt != null && existingPlanState.phase == PlanPhase.EXECUTE) {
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
                mutableTurns[mutableTurns.lastIndex] = lastTurn.copy(content = lastTurn.content.trimEnd() + "\n\n" + initialRecitation)
                requestTurns = mutableTurns
            }

            val toolsSchemaString = runCatching {
                AioToolRegistry.toOpenAiToolsJsonArray(toolCaps, promptCtx.toolProfile).toString()
            }.getOrNull()

            val allowAutoFallback = activeConvEntity?.autoFallbackEnabled ?: request.allowAutoFallback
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
                searchGroundingEnabled = request.searchGroundingEnabled,
                convId = convId,
                isExplicitPlanMode = isPlanRun,
                callbacks = callbacks
            )
            var finalContent = firstPass.text
            var passReasoning = firstPass.reasoning
            citations = mergeCitations(citations, firstPass.citations)
            val collectedMediaItems = mutableListOf<GeminiMediaItem>().apply { addAll(firstPass.mediaItems) }
            var streamError: String? = firstPass.error
            var activeToolCalls: List<StructuredToolCall> = firstPass.toolCalls
            var lastPassResult = firstPass
            var actualModelUsedForMsg = firstPass.actualModelId.ifBlank { activeModel.id }
            var modelSwitchNotice = ""

            if (finalContent.isBlank() && activeToolCalls.isEmpty() && collectedMediaItems.isEmpty() && streamError != null &&
                (firstPass.errorKind == ProviderErrorKind.CONTEXT_OVERFLOW ||
                    ProgressiveContextReader.looksLikeContextOverflow(streamError)) &&
                !usedProgressiveReader
            ) {
                val sections = buildProgressiveReadingSections(activeModel, attachments, activeCreation, latestUserMsg)
                if (sections.isNotEmpty()) {
                    callbacks.onNotice("Context limit detected — reading in ${sections.size} sections…")
                    val outcome = ProgressiveContextReader.readSectionsProgressively(
                        adapter = activeAdapter,
                        model = activeModel,
                        userGoal = latestUserMsg.take(500),
                        sections = sections,
                        maxSectionsToRead = 6
                    ) { heading, detail ->
                        callbacks.onNotice("$heading · $detail")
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
                        searchGroundingEnabled = request.searchGroundingEnabled,
                        convId = convId,
                        isExplicitPlanMode = isPlanRun,
                        callbacks = callbacks
                    )
                    lastPassResult = retryRes
                    if (retryRes.actualModelId.isNotBlank()) actualModelUsedForMsg = retryRes.actualModelId
                    finalContent = retryRes.text
                    if (retryRes.reasoning.isNotBlank()) passReasoning = retryRes.reasoning
                    citations = mergeCitations(citations, retryRes.citations)
                    mergeMediaItems(collectedMediaItems, retryRes.mediaItems)
                    streamError = retryRes.error
                    activeToolCalls = retryRes.toolCalls
                    callbacks.onNotice("Recovered via section reader (${outcome.sectionsRead} sections)")
                }
            }

            if (lastPassResult.errorKind == ProviderErrorKind.RATE_LIMIT ||
                lastPassResult.isRateLimit || lastPassResult.statusCode == 429
            ) {
                markModelRateLimited(
                    model = activeModel,
                    connMode = geminiConnMode,
                    activeWebAccountId = activeWebAccountId,
                    errorMessage = streamError,
                    cooldownMs = lastPassResult.retryAfterMs,
                    statusCode = lastPassResult.statusCode,
                    sourceHeader = lastPassResult.sourceHeader
                )
            }

            val triedModelKeys = mutableSetOf("${activeModel.providerId.id}:${activeModel.id}")
            var finalReasoning = reasoningAcc.toString().ifBlank { passReasoning }.trim()
            val hasPartialOutputOnError = streamError != null && (finalContent.isNotBlank() || activeToolCalls.isNotEmpty() || collectedMediaItems.isNotEmpty())
            if (hasPartialOutputOnError) {
                val interruptionMsg = streamError.orEmpty().trim()
                if (interruptionMsg.isNotBlank() && finalContent.isNotBlank() && !finalContent.contains(interruptionMsg.take(32))) {
                    finalContent = "$finalContent\n\n> **Interrupted:** $interruptionMsg (partial output preserved)"
                    lastStreamedText = finalContent
                    turnTimelineBuilder.replaceFinalProse(finalContent)
                    pushStreamSnapshot(callbacks)
                }
                callbacks.onNotice(interruptionMsg.ifBlank { "Response interrupted — partial output preserved" })
            }

            val receivedError = streamError != null && finalContent.isBlank() && activeToolCalls.isEmpty() && collectedMediaItems.isEmpty()
            if (receivedError) {
                var errText = streamError.orEmpty()
                var errLower = errText.lowercase()
                var isRateLimit = lastPassResult.errorKind == ProviderErrorKind.RATE_LIMIT ||
                    lastPassResult.isRateLimit ||
                    lastPassResult.statusCode == 429 ||
                    "rate limit" in errLower ||
                    "rate_limit" in errLower ||
                    "too many requests" in errLower ||
                    "quota exceeded" in errLower ||
                    "resource_exhausted" in errLower
                var isAuthErr = lastPassResult.errorKind == ProviderErrorKind.AUTH_EXPIRED ||
                    lastPassResult.statusCode == 401 ||
                    lastPassResult.statusCode == 403 ||
                    "auth" in errLower || "expired" in errLower || "sign in" in errLower || "app check" in errLower

                val isWeb = geminiConnMode == GeminiConnectionMode.WEB_SESSION
                if (activeModel.providerId == ProviderId.GEMINI && isRateLimit && isWeb) {
                    val accounts = container.webSessionVault.listAccounts()
                    val currentAcctId = activeWebAccountId
                    val otherHealthy = accounts.firstOrNull {
                        it.id != currentAcctId && it.isHealthyForUse && container.webSessionVault.hasCookies(it.id)
                    }
                    val policy = prefs.webSessionLimitPolicy

                    if (policy == WebSessionLimitPolicy.AUTO_SWITCH && otherHealthy != null) {
                        container.preferencesStore.setActiveWebAccountId(otherHealthy.id)
                        container.webSessionClient.setActiveAccount(
                            AccountRef(
                                id = otherHealthy.id,
                                label = otherHealthy.label,
                                mode = com.example.gemini.protocol.GeminiConnectionMode.WEB_SESSION
                            )
                        )
                        callbacks.onNotice("Switched to ${otherHealthy.label} after limit on ${activeModel.displayName}. Retrying turn…")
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
                            searchGroundingEnabled = request.searchGroundingEnabled,
                            convId = convId,
                            isExplicitPlanMode = isPlanRun,
                            callbacks = callbacks
                        )
                        lastPassResult = switchRes
                        if (switchRes.text.isNotBlank() || switchRes.toolCalls.isNotEmpty() || switchRes.mediaItems.isNotEmpty()) {
                            finalContent = switchRes.text
                            passReasoning = switchRes.reasoning
                            citations = mergeCitations(citations, switchRes.citations)
                            mergeMediaItems(collectedMediaItems, switchRes.mediaItems)
                            streamError = switchRes.error
                            activeToolCalls = switchRes.toolCalls
                        } else {
                            streamError = switchRes.error ?: streamError
                            errText = streamError.orEmpty()
                            errLower = errText.lowercase()
                            isRateLimit = lastPassResult.errorKind == ProviderErrorKind.RATE_LIMIT ||
                                lastPassResult.isRateLimit || lastPassResult.statusCode == 429 ||
                                "rate limit" in errLower || "rate_limit" in errLower ||
                                "too many requests" in errLower || "quota exceeded" in errLower || "resource_exhausted" in errLower
                            isAuthErr = lastPassResult.errorKind == ProviderErrorKind.AUTH_EXPIRED ||
                                lastPassResult.statusCode == 401 || lastPassResult.statusCode == 403 ||
                                "auth" in errLower || "expired" in errLower || "sign in" in errLower || "app check" in errLower
                        }
                    } else if (policy == WebSessionLimitPolicy.ASK_ME) {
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
                        callbacks.onRateLimitAskPrompt(
                            RateLimitAskPromptUi(
                                limitedModelLabel = activeModel.displayName,
                                fallbackModelLabel = fallbackModelName,
                                nextHealthyAccountLabel = otherHealthy?.label,
                                resetTimeFormatted = resetLabel,
                                accountLabel = currentAcctLabel,
                                nextAccountId = otherHealthy?.id,
                                nextModelId = fallbackModel
                            )
                        )
                    }
                }

                if (streamError != null && isWeb && finalContent.isBlank() && activeToolCalls.isEmpty() && collectedMediaItems.isEmpty() &&
                    ("empty response" in errLower || "empty or incomplete" in errLower || "incomplete reply" in errLower)
                ) {
                    callbacks.onEmptyReplyPrompt(
                        EmptyReplyPromptUi(
                            messageId = "msg_${System.currentTimeMillis()}",
                            userPrompt = latestUserMsg.take(120),
                            modelLabel = activeModel.displayName,
                            attemptCount = attemptCount,
                            canContinueOnSite = true
                        )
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
                if (finalContent.isBlank() && activeToolCalls.isEmpty() && collectedMediaItems.isEmpty()) {
                    callbacks.onTurnError(
                        code = codeLabel,
                        friendlyMessage = friendlyMessage,
                        rawError = errText,
                        isRateLimit = isRateLimit,
                        isAuthError = isAuthErr,
                        isEmptyResponse = false,
                        providerId = activeModel.providerId.id,
                        modelId = activeModel.id,
                        modelLabel = activeModel.displayName,
                        retryAfterMs = lastPassResult.retryAfterMs ?: 0L,
                        canSwitchWebAccount = activeModel.providerId == ProviderId.GEMINI
                    )
                    container.diagnosticsLogger.logEvent(
                        tag = "ChatFailoverGuard",
                        message = "Paused without silent provider switch: provider=${activeModel.providerId.id}, model=${activeModel.id}, code=$codeLabel, err=${errText.take(180)}"
                    )
                    return StepTurnOutcome(error = friendlyMessage)
                }
            }

            if (!devMode &&
                allowAutoFallback &&
                finalContent.isNotBlank() &&
                RefusalDetector.isFalseRefusal(finalContent, finalReasoning, latestUserMsg)
            ) {
                val recoveryModel = AioModelCapabilityRouter.selectCodingEngineFallback(
                    currentModel = activeModel,
                    catalog = catalog,
                    connectedProviderIds = connectedProviders,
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
                        customInstructions = request.customInstructions,
                        includeWorkspaceKnowledge = request.includeWorkspaceKnowledge,
                        developerMode = devMode,
                        aioTier = aioTier,
                        autoApproveActions = autoApproveActions,
                        defaultStorageBackendLabel = defaultStorageBackend.label,
                        includeVerbatimSourceInPrompt = !hasCachedActiveTarget
                    )
                    callbacks.onNotice(modelSwitchNotice)
                    lastStreamedText = ""
                    reasoningAcc.clear()
                    lastReasoningText = ""
                    turnTimelineBuilder.reset()
                    pushStreamSnapshot(callbacks)

                    val recCompacted = ConversationContextCompactor.compactForRequest(
                        messages = rawHistory,
                        systemPrompt = systemPrompt,
                        model = recoveryModel,
                        maxRecentTurns = if (ProgressiveContextReader.isLowContextModel(recoveryModel)) 4 else 8,
                        allowWorkspaceHints = promptCtx.toolProfile == AioToolProfile.WORKSPACE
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
                        searchGroundingEnabled = request.searchGroundingEnabled,
                        convId = convId,
                        isExplicitPlanMode = isPlanRun,
                        callbacks = callbacks
                    )
                    if (recRes.text.isNotBlank() || recRes.toolCalls.isNotEmpty() || recRes.mediaItems.isNotEmpty()) {
                        lastPassResult = recRes
                        finalContent = recRes.text
                        finalReasoning = reasoningAcc.toString().ifBlank { recRes.reasoning }.trim()
                        citations = mergeCitations(citations, recRes.citations)
                        mergeMediaItems(collectedMediaItems, recRes.mediaItems)
                        activeToolCalls = recRes.toolCalls
                        if (recRes.actualModelId.isNotBlank()) actualModelUsedForMsg = recRes.actualModelId
                    }
                }
            }

            val preparedAssistantMsgId = "msg_${UUID.randomUUID().toString().take(10)}"
            if (passReasoning.isNotBlank() && reasoningAcc.isBlank()) {
                reasoningAcc.append(passReasoning.trim())
                lastReasoningText = reasoningAcc.toString()
                pushStreamSnapshot(callbacks)
            }

            val effectiveReceivedError = streamError != null && finalContent.isBlank() && activeToolCalls.isEmpty() && collectedMediaItems.isEmpty()
            val accumulatedToolConfirmations = mutableListOf<AioToolInvocation>()
            if (finalContent.isNotBlank() || activeToolCalls.isNotEmpty() || collectedMediaItems.isNotEmpty()) {
                val loopOutcome = runAgenticToolLoop(
                    convId = convId,
                    projectId = projectId,
                    preparedAssistantMsgId = preparedAssistantMsgId,
                    initialContent = finalContent,
                    initialReasoning = finalReasoning,
                    initialCitations = citations,
                    initialToolCalls = activeToolCalls,
                    initialReasoningBlocks = lastPassResult.reasoningBlocks,
                    initialMediaItems = collectedMediaItems,
                    initialStopReason = lastPassResult.stopReason,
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
                    searchGroundingEnabled = request.searchGroundingEnabled,
                    autoApproveActions = autoApproveActions,
                    connMode = geminiConnMode,
                    activeWebAccountId = activeWebAccountId,
                    catalog = catalog,
                    connectedProviders = connectedProviders,
                    triedModelKeys = triedModelKeys,
                    turnCheckpointId = turnCheckpoint?.checkpointId.orEmpty(),
                    callbacks = callbacks,
                    rebuildSystemPrompt = { newModel ->
                        val newIsWebGemini = newModel.providerId == ProviderId.GEMINI &&
                            geminiConnMode == GeminiConnectionMode.WEB_SESSION
                        buildStreamSystemPrompt(
                            targetModel = newModel,
                            ctx = promptCtx.copy(compactForWebSession = newIsWebGemini),
                            customInstructions = request.customInstructions,
                            includeWorkspaceKnowledge = request.includeWorkspaceKnowledge,
                            developerMode = devMode,
                            aioTier = aioTier,
                            autoApproveActions = autoApproveActions,
                            defaultStorageBackendLabel = defaultStorageBackend.label,
                            includeVerbatimSourceInPrompt = !hasCachedActiveTarget
                        )
                    }
                )
                finalContent = loopOutcome.finalContent
                finalReasoning = loopOutcome.finalReasoning
                citations = loopOutcome.citations
                mergeMediaItems(collectedMediaItems, loopOutcome.mediaItems)
                if (loopOutcome.switchNotice.isNotBlank()) modelSwitchNotice = loopOutcome.switchNotice
                if (loopOutcome.actualModelId.isNotBlank()) actualModelUsedForMsg = loopOutcome.actualModelId
                val postLoopModel = loopOutcome.finalModel ?: activeModel
                val postLoopAdapter = loopOutcome.finalAdapter ?: activeAdapter
                val postLoopSystemPrompt = loopOutcome.updatedSystemPrompt ?: systemPrompt

                if (request.deferMessageSaveForSequencer) {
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
                    mediaItems = dedupeMediaItems(collectedMediaItems),
                    preferSingleRunnableOutput = preferSingleRunnableOutput,
                    turnCheckpointId = turnCheckpoint?.checkpointId.orEmpty(),
                    executionProfile = ModelExecutionProfile.resolve(postLoopModel),
                    developerMode = devMode,
                    connMode = geminiConnMode,
                    defaultWorkspaceId = activeWorkspaceId,
                    searchGroundingEnabled = request.searchGroundingEnabled,
                    initialStopReason = loopOutcome.stopReason,
                    callbacks = callbacks
                )
                return StepTurnOutcome(
                    finalContent = finalContent,
                    finalReasoning = finalReasoning,
                    patchedFilePaths = loopOutcome.patchedFilePaths,
                    duskFileMarkers = loopOutcome.duskFileMarkers,
                    toolConfirmations = accumulatedToolConfirmations.toList(),
                    error = null,
                    messageSaved = assistantMessageSaved
                )
            } else if (!effectiveReceivedError) {
                val emptyMsg = "${activeModel.displayName} returned an empty response."
                if (!request.deferMessageSaveForSequencer) {
                    callbacks.onTurnError(
                        code = "EMPTY_RESPONSE",
                        friendlyMessage = emptyMsg,
                        rawError = emptyMsg,
                        isRateLimit = false,
                        isAuthError = false,
                        isEmptyResponse = true,
                        providerId = activeModel.providerId.id,
                        modelId = activeModel.id,
                        modelLabel = activeModel.displayName,
                        retryAfterMs = 0L,
                        canSwitchWebAccount = activeModel.providerId == ProviderId.GEMINI
                    )
                }
                return StepTurnOutcome(error = emptyMsg)
            }
            return StepTurnOutcome(error = streamError)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            val errMsg = e.localizedMessage ?: "Failed to generate response."
            if (!request.deferMessageSaveForSequencer) {
                callbacks.onTurnError(
                    code = "NETWORK",
                    friendlyMessage = errMsg,
                    rawError = errMsg,
                    isRateLimit = false,
                    isAuthError = false,
                    isEmptyResponse = false,
                    providerId = activeModel.providerId.id,
                    modelId = activeModel.id,
                    modelLabel = activeModel.displayName,
                    retryAfterMs = 0L,
                    canSwitchWebAccount = activeModel.providerId == ProviderId.GEMINI
                )
            }
            return StepTurnOutcome(error = errMsg)
        } finally {
            callbacks.onStatus(null)
        }
    }

    private fun buildStreamSystemPrompt(
        targetModel: CatalogModel,
        ctx: StreamPromptContext,
        customInstructions: String,
        includeWorkspaceKnowledge: Boolean,
        developerMode: Boolean,
        aioTier: com.example.data.local.AioTier,
        autoApproveActions: Boolean,
        defaultStorageBackendLabel: String,
        includeVerbatimSourceInPrompt: Boolean = true
    ): String {
        val identityName = if (developerMode) targetModel.displayName else "AIO ${aioTier.shortLabel}"
        val hasImageReference = ctx.attachments.any { it.bitmap != null } ||
            ctx.rawHistory.dropLast(1).any {
                it.role == "user" && (it.content.contains("attached image", true) ||
                    it.content.contains("reference", true) ||
                    it.content.contains("screenshot", true))
            }
        if (ctx.isCreationRequest || ctx.isPlanRun || ctx.isApprovedPlanRun) {
            val extraCtx = buildString {
                append(RefusalDetector.DEVELOPER_STUDIO_PREAMBLE)
                if (hasImageReference || ctx.activeCreation != null) {
                    append("\nDESIGN & VISUAL REFERENCE LOCK: If the user supplied a reference screenshot/image or aesthetic specification earlier in this conversation (or you are updating `active_creation_source`), strictly preserve its color palette, surface hierarchy (light/dark), accent color, layout rhythm, typography, and real functional behavior across turns unless explicitly asked to change them. NEVER turn a dark/light editorial reference into generic cyan neon slop or a fake toy UI.")
                }
                if (ctx.steeringDirective.isNotBlank()) append("\n\n").append(ctx.steeringDirective)
                if (ctx.workspaceSystemPrompt.isNotBlank()) append("\n\nWorkspace Context:\n${ctx.workspaceSystemPrompt}")
                if (customInstructions.isNotBlank()) append("\n\nUser Instructions:\n$customInstructions")
                if (includeWorkspaceKnowledge && ctx.knowledgeContextSummary.isNotBlank()) {
                    append("\n\nPinned Workspace Knowledge:\n${ctx.knowledgeContextSummary}")
                }
            }
            return PromptInjectionBuilder.buildCodingPrompt(
                model = targetModel,
                identityName = identityName,
                autoApproveEnabled = autoApproveActions,
                activeSourceLabel = ctx.activeCreation?.title,
                activeSourceContent = if (includeVerbatimSourceInPrompt) ctx.activeCreation?.rawSource else null,
                pastedArtifacts = ctx.resolvedPastedArtifacts,
                stagedWorkflowInstruction = ctx.stagedWorkflowInstruction,
                toolManifest = AioToolRegistry.buildUnifiedToolManifest(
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
                defaultStorageBackendLabel = defaultStorageBackendLabel,
                domainSkillsBlock = ctx.domainSkillsBlock,
                preferSingleRunnableOutput = ctx.preferSingleRunnableOutput,
                compactForWebSession = ctx.compactForWebSession,
                userMemoryBlock = ctx.userMemoryBlock,
                isApprovedPlanRun = ctx.isApprovedPlanRun,
                executionProfile = ModelExecutionProfile.resolve(targetModel)
            )
        }

        if (ctx.isDeviceOrDiagTurn) {
            return buildString {
                append(RefusalDetector.DEVELOPER_STUDIO_PREAMBLE)
                append("\n\nYou are AIO, a sharp, warm personal AI assistant on Android (running on $identityName).")
                append("\nEmit the matching ```aio-action {...}``` block when helpful; external or device actions will show a user confirmation card.")
                if (!ctx.liveDiagLine.isNullOrBlank()) {
                    append("\n\nLive Device Diagnostics Snapshot:\n${ctx.liveDiagLine}")
                    append("\nDiagnose root causes accurately and suggest `open_app_settings` or `open_play_store` when relevant.")
                }
                append(
                    AioToolRegistry.buildUnifiedToolManifest(
                        caps = ctx.toolCaps,
                        compactForVoice = false,
                        includeDeviceActions = true,
                        profile = AioToolProfile.RESEARCH_AND_MEDIA
                    )
                )
                if (ctx.userMemoryBlock.isNotBlank()) append("\n\n").append(ctx.userMemoryBlock)
                if (ctx.workspaceSystemPrompt.isNotBlank()) append("\n\nWorkspace Context:\n${ctx.workspaceSystemPrompt}")
                if (customInstructions.isNotBlank()) append("\n\nUser Instructions:\n$customInstructions")
            }
        }

        val extraLightCtx = buildString {
            if (ctx.workspaceSystemPrompt.isNotBlank()) append("Workspace Context:\n").append(ctx.workspaceSystemPrompt)
            if (customInstructions.isNotBlank()) {
                if (isNotEmpty()) append("\n\n")
                append("User Instructions:\n").append(customInstructions)
            }
            if (ctx.turnIntent == TurnIntent.MEDIA_GEN) {
                if (isNotEmpty()) append("\n\n")
                append(
                    AioToolRegistry.buildUnifiedToolManifest(
                        caps = ctx.toolCaps,
                        compactForVoice = false,
                        includeDeviceActions = false,
                        profile = AioToolProfile.RESEARCH_AND_MEDIA
                    )
                )
            }
        }
        return PromptInjectionBuilder.buildLightweightPrompt(
            identityName = identityName,
            intent = ctx.turnIntent,
            userMemoryBlock = ctx.userMemoryBlock,
            extraContext = extraLightCtx
        )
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
            val dprLabel = String.format(Locale.US, "%.2f", dpr)
            val viewportHint = "${shortSide}x${longSide} CSS px portrait (${longSide}x${shortSide} landscape), DPR $dprLabel, currently $orient"
            append(AioCreationCatalog.creationPrompt(viewportHint))
        }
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
        targetAdapter: ProviderAdapter,
        targetSystemPrompt: String,
        effectiveHighThinking: Boolean,
        toolsSchemaString: String?,
        isCreationRequest: Boolean,
        reasoningAcc: StringBuilder,
        streamToUi: Boolean = true,
        allowTools: Boolean = true,
        allowAutoFallback: Boolean = false,
        searchGroundingEnabled: Boolean = false,
        convId: String = "",
        isExplicitPlanMode: Boolean = false,
        callbacks: AiTurnCallbacks
    ): StreamPassResult {
        val passContent = StringBuilder()
        val passReason = StringBuilder()
        var doneText = ""
        var doneReason = ""
        var doneCites: List<GroundingCitation> = emptyList()
        var doneToolCalls: List<StructuredToolCall> = emptyList()
        var doneReasoningBlocks: List<ReasoningBlock> = emptyList()
        var doneStopReason = ""
        var doneMediaItems: List<GeminiMediaItem> = emptyList()
        var errMsg: String? = null
        var errKind = ProviderErrorKind.NONE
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
        val stallLimitMs = if (effectiveHighThinking) 100_000L else ToolLoopWatchdog.DEFAULT_STREAM_STALL_TIMEOUT_MS
        val watchdog = ToolLoopWatchdog(streamStallTimeoutMs = stallLimitMs)
        watchdog.markStreamActivity()
        try {
            ProviderRequestQueue.withProviderLock(targetModel.providerId) {
                coroutineScope {
                    val collectorJob = launch {
                        targetAdapter.streamChat(
                            NormalizedChatRequest(
                                model = targetModel,
                                messages = turns,
                                systemPrompt = targetSystemPrompt,
                                attachments = passAttachments,
                                enableSearchGrounding = searchGroundingEnabled,
                                enableHighThinking = effectiveHighThinking,
                                allowPaidFallback = false,
                                allowAutoFallback = allowAutoFallback,
                                taskIntent = if (isExplicitPlanMode) "plan" else if (isCreationRequest) "coding" else "chat",
                                conversationId = convId,
                                toolsSchemaJson = if (allowTools) toolsSchemaString else null,
                                isExplicitPlanMode = isExplicitPlanMode,
                                maxOutputTokens = ConversationContextCompactor.recommendedMaxOutputTokens(
                                    model = targetModel,
                                    estimatedInputTokens = ConversationContextCompactor.estimateTokens(targetSystemPrompt) +
                                        turns.sumOf { ConversationContextCompactor.estimateTokens(it.content) + 6 }
                                )
                            )
                        ).collect { event ->
                            when (event) {
                                is NormalizedStreamEvent.Status -> {
                                    if (streamToUi && event.message.isNotBlank()) {
                                        callbacks.onStatus(event.message)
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
                                            val hasMarkup = rawSoFar.indexOf('<') >= 0 ||
                                                rawSoFar.indexOf("```") >= 0 ||
                                                rawSoFar.indexOf("[[") >= 0 ||
                                                rawSoFar.indexOf("\"tool_name\"") >= 0
                                            val sanitized = if (hasMarkup) {
                                                AioToolRegistry.StreamSanitizer.sanitizeForDisplay(rawSoFar)
                                            } else rawSoFar
                                            lastStreamedText = sanitized
                                            if (sanitized.isNotBlank() && !sanitized.trimStart().startsWith("<tool_call")) {
                                                turnTimelineBuilder.updateStreamingProse(sanitized)
                                            }
                                            if (hasMarkup) {
                                                val hint = AioToolRegistry.StreamSanitizer.detectStreamingActivityHint(rawSoFar)
                                                if (hint != null) callbacks.onStatus(hint)
                                                if (passReason.isEmpty()) {
                                                    val leaked = AioToolRegistry.StreamSanitizer.extractLeakedThinking(rawSoFar)
                                                    if (leaked.isNotBlank()) lastReasoningText = leaked
                                                }
                                            }
                                            pushStreamSnapshotThrottled(callbacks)
                                        }
                                    }
                                    if (event.reasoningDelta.isNotEmpty()) {
                                        passReason.append(event.reasoningDelta)
                                        if (streamToUi) {
                                            reasoningAcc.append(event.reasoningDelta)
                                            lastReasoningText = reasoningAcc.toString()
                                            turnTimelineBuilder.recordThinking(passReason.toString())
                                            pushStreamSnapshotThrottled(callbacks)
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
                                    if (streamToUi && doneText.isNotBlank()) {
                                        val sanitizedDone = AioToolRegistry.StreamSanitizer.sanitizeForDisplay(doneText)
                                        if (sanitizedDone.isNotBlank() &&
                                            sanitizedDone != lastStreamedText &&
                                            !sanitizedDone.trimStart().startsWith("<tool_call")
                                        ) {
                                            lastStreamedText = sanitizedDone
                                            turnTimelineBuilder.updateStreamingProse(sanitizedDone)
                                            pushStreamSnapshot(callbacks)
                                        }
                                    }
                                }
                                is NormalizedStreamEvent.Error -> {
                                    watchdog.markStreamActivity()
                                    errMsg = event.message
                                    errKind = if (event.isTimeout) ProviderErrorKind.TIMEOUT else event.errorKind
                                    if (event.statusCode > 0) statusCode = event.statusCode
                                    isRateLimit = event.errorKind == ProviderErrorKind.RATE_LIMIT ||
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
                                errKind = ProviderErrorKind.TIMEOUT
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
        val leakedThinking = AioToolRegistry.StreamSanitizer.extractLeakedThinking(resolvedText)
        val resolvedReason = doneReason.ifBlank { passReason.toString() }.ifBlank { leakedThinking }.trim()
        val safeText = if (isTrivialOrPunctuationOnly(resolvedText, doneToolCalls)) "" else resolvedText
        val finalError = if (safeText.isBlank() && doneToolCalls.isEmpty() && doneMediaItems.isEmpty() && errMsg == null) {
            "${targetModel.displayName} returned an empty or incomplete reply."
        } else errMsg
        val resolvedErrKind = if (finalError != null && errKind == ProviderErrorKind.NONE) {
            ProviderErrorKind.UNKNOWN
        } else errKind

        val diagEntity = ModelCallDiagnosticEntity(
            id = "diag_${UUID.randomUUID().toString().take(10)}",
            conversationId = convId,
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
            success = finalError == null && (safeText.isNotBlank() || doneToolCalls.isNotEmpty() || doneMediaItems.isNotEmpty()),
            errorSummary = finalError.orEmpty().take(240),
            createdAtMillis = System.currentTimeMillis()
        )
        runCatching {
            val dao = container.database.modelCallDiagnosticDao()
            dao.insert(diagEntity)
            dao.pruneOlderThan(200)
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

    private fun appendTimelineStep(
        reasoningAcc: StringBuilder,
        stepText: String,
        callbacks: AiTurnCallbacks
    ) {
        val clean = stepText.trim().take(72)
        if (clean.isBlank()) return
        val heading = "**$clean**"
        if (!reasoningAcc.toString().contains(heading)) {
            if (reasoningAcc.isNotEmpty() && !reasoningAcc.endsWith("\n")) reasoningAcc.append('\n')
            reasoningAcc.append(heading).append('\n')
            lastReasoningText = reasoningAcc.toString().trim()
            pushStreamSnapshot(callbacks)
        }
    }

    private fun normalizedToolSignature(call: AioToolInvocation): String {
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

    private fun buildBoundedLoopHistory(
        turns: List<ChatTurn>,
        maxTailTurns: Int = 8,
        maxTotalChars: Int = 24_000
    ): MutableList<ChatTurn> {
        if (turns.size <= maxTailTurns && turns.sumOf { it.content.length } <= maxTotalChars) {
            return turns.toMutableList()
        }
        val anchorTurn = turns.firstOrNull { it.role == "user" }?.let { it.copy(content = it.content.take(3_200)) }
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
        initialMediaItems: List<GeminiMediaItem> = emptyList(),
        initialToolCalls: List<StructuredToolCall>,
        initialReasoningBlocks: List<ReasoningBlock> = emptyList(),
        requestTurns: List<ChatTurn>,
        activeModel: CatalogModel,
        activeAdapter: ProviderAdapter,
        systemPrompt: String,
        effectiveHighThinking: Boolean,
        toolsSchemaString: String?,
        isCreationRequest: Boolean,
        isPlanRun: Boolean = false,
        isApprovedPlanRun: Boolean = false,
        reasoningAcc: StringBuilder,
        accumulatedToolConfirmations: MutableList<AioToolInvocation>,
        allowAutoFallback: Boolean = true,
        searchGroundingEnabled: Boolean = false,
        autoApproveActions: Boolean = false,
        connMode: GeminiConnectionMode = GeminiConnectionMode.GOOGLE_ACCOUNT,
        activeWebAccountId: String = "",
        catalog: List<CatalogModel> = emptyList(),
        connectedProviders: Set<ProviderId> = emptySet(),
        triedModelKeys: MutableSet<String> = mutableSetOf("${activeModel.providerId.id}:${activeModel.id}"),
        turnCheckpointId: String = "",
        initialStopReason: String = "",
        callbacks: AiTurnCallbacks,
        rebuildSystemPrompt: ((CatalogModel) -> String)? = null
    ): AgenticLoopOutcome {
        var finalContent = initialContent
        var finalReasoning = initialReasoning
        var citations = initialCitations
        val aggregatedMediaItems = mutableListOf<GeminiMediaItem>().apply { addAll(initialMediaItems) }
        var activeToolCalls = initialToolCalls
        var currentReasoningBlocks = initialReasoningBlocks
        var currentLoopModel = activeModel
        var currentLoopAdapter = activeAdapter
        var currentLoopSystemPrompt = systemPrompt
        var loopSwitchNotice = ""
        var latestStopReason = initialStopReason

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
            ToolLoopWatchdog.DEFAULT_MAX_TOOL_CALLS_BUILD
        } else {
            ToolLoopWatchdog.DEFAULT_MAX_TOOL_CALLS_CHAT
        }
        val watchdog = ToolLoopWatchdog(
            maxToolCallsPerTurn = maxToolsBudget,
            maxIdenticalCalls = ToolLoopWatchdog.DEFAULT_MAX_IDENTICAL_CALLS,
            maxZeroProgressRounds = ToolLoopWatchdog.DEFAULT_MAX_ZERO_PROGRESS_ROUNDS
        )
        var watchdogAbortMessage: String? = null
        val agentRunId = "run_${preparedAssistantMsgId.removePrefix("msg_")}"
        val eventCoordinator = container.agentEventCoordinator
        var agentRunStarted = false
        var agentStepCounter = 0

        suspend fun ensureAgentRunStarted() {
            if (!agentRunStarted) {
                agentRunStarted = true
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
                            AgentEvent.ThinkingDelta(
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
        suspend fun emitAgentEventSafe(event: AgentEvent) {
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
            while (toolCallPending && toolRound < maxAgenticRounds) {
                val roundInvocations = AioToolRegistry.extractAllToolInvocations(
                    markdown = finalContent,
                    nativeToolCalls = activeToolCalls
                )
                if (roundInvocations.isNotEmpty()) {
                    val activityLabel = ToolActivityFormatter.labelForTool(roundInvocations.first().toolName).active
                    callbacks.onStatus(activityLabel)
                }

                val offloadCall = roundInvocations.firstOrNull {
                    it.category == ToolCategory.OFFLOAD &&
                        executedToolSignatures.add("${it.toolName}:${it.rawJson}")
                }
                if (offloadCall != null) {
                    val wd = watchdog.recordToolCall(offloadCall.toolName, offloadCall.rawJson)
                    if (!wd.allowed) {
                        watchdogAbortMessage = wd.abortReason
                        toolCallPending = false
                        break
                    }
                    appendTimelineStep(reasoningAcc, offloadCall.title, callbacks)
                    callbacks.onStatus("Starting cloud workspace")
                    val offloadRes = toolExecutor.executeOffloadTool(
                        invocation = offloadCall,
                        conversationId = convId,
                        messageId = preparedAssistantMsgId,
                        providerId = activeModel.providerId.id,
                        modelId = activeModel.id
                    )
                    callbacks.onStatus(null)
                    finalContent = AioToolRegistry.StreamSanitizer.sanitizeForDisplay(finalContent)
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
                    lastStreamedText = finalContent
                    pushStreamSnapshot(callbacks)
                }

                val pendingReadCalls = roundInvocations.filter { call ->
                    val sig = "${call.toolName}:${call.rawJson}"
                    val isReadDedupe = call.toolName == "read_local_source" || call.toolName == "read_file"
                    call.category == ToolCategory.READ &&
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
                    call.category == ToolCategory.WRITE_OR_EXTERNAL &&
                        "${call.toolName}:${call.rawJson}" !in executedToolSignatures
                }
                val writeCalls = pendingWriteCalls.take(12)
                val deferredWritesCount = (pendingWriteCalls.size - writeCalls.size).coerceAtLeast(0)
                writeCalls.forEach { call ->
                    executedToolSignatures.add("${call.toolName}:${call.rawJson}")
                }

                if (readCalls.isEmpty() && writeCalls.isEmpty()) {
                    val strippedNow = AioToolRegistry.stripAllToolAndDraftMarkup(finalContent).trim()
                    val hasDeliveredCreation = CreationLibraryHelper.extractCreationsFromMarkdown(strippedNow).isNotEmpty()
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
                        val singleShotRecovery = WorkModeResolver.prefersSingleShotCreation(latestUserPromptForLoop) &&
                            patchedFilePaths.isEmpty() &&
                            duskFileMarkers.isEmpty()
                        appendTimelineStep(reasoningAcc, "Delivering creation now", callbacks)
                        callbacks.onStatus("Delivering creation now")
                        turnTimelineBuilder.recordPivot("Delivering creation now")
                        pushStreamSnapshot(callbacks)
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
                            searchGroundingEnabled = searchGroundingEnabled,
                            convId = convId,
                            isExplicitPlanMode = isPlanRun,
                            callbacks = callbacks
                        )
                        callbacks.onStatus(null)
                        citations = mergeCitations(citations, recovered.citations)
                        if (recovered.reasoning.isNotBlank() && !reasoningAcc.toString().contains(recovered.reasoning.take(40))) {
                            if (reasoningAcc.isNotEmpty() && !reasoningAcc.endsWith("\n")) reasoningAcc.append('\n')
                            reasoningAcc.append(recovered.reasoning.trim())
                            lastReasoningText = reasoningAcc.toString().trim()
                            pushStreamSnapshot(callbacks)
                        }
                        if (recovered.stopReason.isNotBlank()) {
                            latestStopReason = recovered.stopReason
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
                    call: AioToolInvocation,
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
                    call: AioToolInvocation,
                    stepTitle: String,
                    targetPathArg: String,
                    durationMs: Long,
                    res: ToolExecResult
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
                                AgentEvent.FileChanged(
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
                            AgentEvent.CheckResult(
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
                        AgentEvent.ToolResult(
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
                    turnTimelineBuilder.finishToolActivity(
                        label = stepTitle,
                        summary = res.summary,
                        success = res.success && res.syntaxOk
                    )
                    pushStreamSnapshot(callbacks)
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
                            AgentEvent.StepProgress(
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
                    } else {
                        emitAgentEventSafe(
                            AgentEvent.StepProgress(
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
                            container.planRoadmapManager.recordToolOutcome(
                                projectId = projectId,
                                toolName = call.toolName,
                                title = call.title,
                                detail = rejMsg,
                                ok = false
                            )
                            continue
                        }
                    }

                    val stepTitle = ToolActivityFormatter.labelForTool(call.toolName).active
                    appendTimelineStep(reasoningAcc, stepTitle, callbacks)
                    callbacks.onStatus(stepTitle)
                    turnTimelineBuilder.startToolActivity(call.toolName, stepTitle, targetPathArg)
                    pushStreamSnapshot(callbacks)
                    val tStart = System.currentTimeMillis()
                    emitAgentEventSafe(
                        AgentEvent.ToolCall(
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
                        val granted = callbacks.awaitConsent(result.needsConsentSender)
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
                            container.planRoadmapManager.recordToolOutcome(
                                projectId = projectId,
                                toolName = call.toolName,
                                title = call.title,
                                detail = rejMsg,
                                ok = false
                            )
                            continue
                        }
                    }

                    val isOsGated = AioToolRegistry.requiresOsPromptGate(call.toolName)
                    val isSandboxAutonomous = AioToolRegistry.isAutonomousSandboxWrite(call)
                    if (normCallName == "plan_create" || normCallName == "plan.create") {
                        invokedPlanCreateTool = true
                    }
                    val writeStepTitle = ToolActivityFormatter.labelForTool(normCallName).active

                    if (!isOsGated && (autoApproveActions || isSandboxAutonomous)) {
                        appendTimelineStep(reasoningAcc, writeStepTitle, callbacks)
                        callbacks.onStatus(writeStepTitle)
                        turnTimelineBuilder.startToolActivity(normCallName, writeStepTitle, targetPathArg)
                        pushStreamSnapshot(callbacks)
                        var runningCard: AioToolInvocation? = null
                        if (!isSandboxAutonomous) {
                            val card = call.copy(
                                status = ToolConfirmationStatus.RUNNING,
                                resultDetail = "Auto-Approve enabled — executing…"
                            )
                            runningCard = card
                            accumulatedToolConfirmations += card
                            callbacks.onToolConfirmations(preparedAssistantMsgId, accumulatedToolConfirmations.toList())
                        }

                        val convAttachments = resolveConversationAttachments(convId)
                        val wStart = System.currentTimeMillis()
                        emitAgentEventSafe(
                            AgentEvent.ToolCall(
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
                            val granted = callbacks.awaitConsent(writeRes.needsConsentSender)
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
                            PendingDevicePermissionBus.request(
                                permission = writeRes.needsPermission,
                                rawJson = call.rawJson,
                                rationale = writeRes.summary
                            )
                        }
                        val wDur = (System.currentTimeMillis() - wStart).coerceAtLeast(1L)
                        recordExecutedToolOutcome(call, writeStepTitle, targetPathArg, wDur, writeRes)
                        if (runningCard != null) {
                            val finalCardStatus = if (writeRes.success) {
                                ToolConfirmationStatus.APPROVED_DONE
                            } else {
                                ToolConfirmationStatus.FAILED
                            }
                            val cardIdx = accumulatedToolConfirmations.indexOfLast { it.id == call.id }
                            if (cardIdx >= 0) {
                                accumulatedToolConfirmations[cardIdx] = runningCard.copy(
                                    status = finalCardStatus,
                                    resultDetail = writeRes.summary
                                )
                            }
                            callbacks.onToolConfirmations(preparedAssistantMsgId, accumulatedToolConfirmations.toList())
                        }
                        if (writeRes.outputForModel.isBlank()) {
                            toolOutputs += "[${call.toolName.uppercase()} ${if (writeRes.success) "SUCCESS" else "FAILED"}]: ${writeRes.summary}"
                        }
                    } else {
                        val gateStart = System.currentTimeMillis()
                        val pendingDetail = if (isOsGated && autoApproveActions) {
                            "Requires OS / system confirmation"
                        } else ""
                        val pendingCard = call.copy(
                            status = ToolConfirmationStatus.PENDING,
                            resultDetail = pendingDetail
                        )
                        accumulatedToolConfirmations += pendingCard
                        callbacks.onToolConfirmations(preparedAssistantMsgId, accumulatedToolConfirmations.toList())
                        callbacks.onStatus("Awaiting approval: ${call.title}")
                        val (approvedSuccess, outcomeSummary) = callbacks.awaitToolApproval(
                            messageId = preparedAssistantMsgId,
                            call = pendingCard,
                            detail = pendingDetail
                        )
                        val gateDur = (System.currentTimeMillis() - gateStart).coerceAtLeast(1L)
                        if (approvedSuccess && (normCallName == "plan_create" || normCallName == "plan.create")) {
                            invokedPlanCreateTool = true
                        }
                        val idx = accumulatedToolConfirmations.indexOfLast { it.id == call.id }
                        if (idx >= 0) {
                            accumulatedToolConfirmations[idx] = pendingCard.copy(
                                status = if (approvedSuccess) ToolConfirmationStatus.APPROVED_DONE else ToolConfirmationStatus.SKIPPED,
                                resultDetail = outcomeSummary
                            )
                            callbacks.onToolConfirmations(preparedAssistantMsgId, accumulatedToolConfirmations.toList())
                        }
                        recordExecutedToolOutcome(
                            call = call,
                            stepTitle = writeStepTitle,
                            targetPathArg = targetPathArg,
                            durationMs = gateDur,
                            res = ToolExecResult(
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
                callbacks.onStatus(null)
                lastToolOutputsForFallback = toolOutputs

                if (lastAllMediaOnly) {
                    toolCallPending = false
                    break
                }

                val bookkeepingNames = setOf("todo_write", "plan_create", "plan_update", "plan_show", "plan.create", "plan.update", "plan.show")
                val hadNonBookkeepingCalls = readCalls.isNotEmpty() || writeCalls.any { it.toolName.lowercase().trim() !in bookkeepingNames }
                val strippedDraftCheck = AioToolRegistry.stripAllToolAndDraftMarkup(finalContent).trim()
                val hasCreationOrEditsAfterBookkeeping =
                    CreationLibraryHelper.extractCreationsFromMarkdown(strippedDraftCheck).isNotEmpty() ||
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
                    val singleShotRecovery = WorkModeResolver.prefersSingleShotCreation(latestUserPromptForLoop) &&
                        patchedFilePaths.isEmpty() &&
                        duskFileMarkers.isEmpty()
                    appendTimelineStep(reasoningAcc, "Delivering creation now", callbacks)
                    callbacks.onStatus("Delivering creation now")
                    turnTimelineBuilder.recordPivot("Delivering creation now")
                    pushStreamSnapshot(callbacks)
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
                        searchGroundingEnabled = searchGroundingEnabled,
                        convId = convId,
                        isExplicitPlanMode = isPlanRun,
                        callbacks = callbacks
                    )
                    callbacks.onStatus(null)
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
                    CreationLibraryHelper.extractCreationsFromMarkdown(strippedDraftCheck).isNotEmpty() ||
                        strippedDraftCheck.length >= 60
                    )
                ) {
                    finalContent = strippedDraftCheck
                    toolCallPending = false
                    break
                }

                val latestPlanAfterRound = if (isPlanRun || isApprovedPlanRun) {
                    container.planRoadmapManager.getCachedState(projectId)
                } else null
                if (latestPlanAfterRound?.blockedPoint != null) {
                    toolCallPending = false
                    break
                }

                val roundProgressSig = buildString {
                    append(patchedFilePaths.size).append(':')
                    append(duskFileMarkers.size).append(':')
                    append(latestPlanAfterRound?.points?.joinToString(",") { "${it.id}:${it.status}" }.orEmpty()).append(':')
                    append(accumulatedToolConfirmations.count { it.status == ToolConfirmationStatus.APPROVED_DONE })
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
                        if (tailRecitation.isNotBlank()) append("\n\n").append(tailRecitation)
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
                        if (tailRecitation.isNotBlank()) append("\n\n").append(tailRecitation)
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
                    searchGroundingEnabled = searchGroundingEnabled,
                    convId = convId,
                    isExplicitPlanMode = isPlanRun,
                    callbacks = callbacks
                )
                if (allowAutoFallback &&
                    grounded.text.isBlank() &&
                    grounded.toolCalls.isEmpty() &&
                    grounded.mediaItems.isEmpty() &&
                    grounded.error != null
                ) {
                    val cooldownSet = computeActiveCooldownModels(catalog, connMode, activeWebAccountId)
                    val backup = AioModelCapabilityRouter.selectFailoverCandidates(
                        failedModel = currentLoopModel,
                        catalog = catalog,
                        connectedProviderIds = connectedProviders,
                        needsVision = false,
                        needsVideo = false,
                        allowPaidFallback = false,
                        excludeModelKeys = triedModelKeys,
                        isCooldownActive = { m -> "${m.providerId.id}:${m.id}" in cooldownSet },
                        limit = 1
                    ).firstOrNull()
                    val backupAdapter = backup?.let { container.providerRegistry.get(it.providerId) }
                    if (backup != null && backupAdapter != null) {
                        triedModelKeys.add("${backup.providerId.id}:${backup.id}")
                        currentLoopModel = backup
                        currentLoopAdapter = backupAdapter
                        currentLoopSystemPrompt = rebuildSystemPrompt?.invoke(backup) ?: currentLoopSystemPrompt
                        loopSwitchNotice = "Switched to ${backup.displayName}: ${grounded.error.take(40)}"
                        callbacks.onNotice(loopSwitchNotice)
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
                            searchGroundingEnabled = searchGroundingEnabled,
                            convId = convId,
                            isExplicitPlanMode = isPlanRun,
                            callbacks = callbacks
                        )
                    }
                }
                if (grounded.reasoning.isNotBlank() && !reasoningAcc.toString().contains(grounded.reasoning.take(40))) {
                    if (reasoningAcc.isNotEmpty() && !reasoningAcc.endsWith("\n")) reasoningAcc.append('\n')
                    reasoningAcc.append(grounded.reasoning.trim())
                    lastReasoningText = reasoningAcc.toString().trim()
                    pushStreamSnapshot(callbacks)
                    emitAgentEventSafe(
                        AgentEvent.ThinkingDelta(
                            runId = agentRunId,
                            projectId = projectId,
                            conversationId = convId,
                            delta = grounded.reasoning.trim().take(2_000)
                        )
                    )
                }
                currentReasoningBlocks = grounded.reasoningBlocks
                if (grounded.stopReason.isNotBlank()) latestStopReason = grounded.stopReason
                citations = mergeCitations(citations, grounded.citations)
                mergeMediaItems(aggregatedMediaItems, grounded.mediaItems)
                if (grounded.text.isNotBlank() || grounded.toolCalls.isNotEmpty() || grounded.mediaItems.isNotEmpty()) {
                    finalContent = grounded.text
                    activeToolCalls = grounded.toolCalls
                } else {
                    if (!grounded.error.isNullOrBlank()) {
                        val sanitizedSoFar = AioToolRegistry.StreamSanitizer.sanitizeForDisplay(finalContent)
                        finalContent = if (sanitizedSoFar.isBlank()) {
                            "> **Provider Notice:** ${grounded.error}"
                        } else {
                            "$sanitizedSoFar\n\n> **Provider Notice:** ${grounded.error}"
                        }
                        lastStreamedText = finalContent
                        turnTimelineBuilder.replaceFinalProse(finalContent)
                        pushStreamSnapshot(callbacks)
                    }
                    activeToolCalls = emptyList()
                    toolCallPending = false
                    break
                }
            }

            if (!toolCallPending && watchdogAbortMessage != null) {
                appendTimelineStep(reasoningAcc, watchdogAbortMessage.orEmpty(), callbacks)
                val sanitized = AioToolRegistry.StreamSanitizer.sanitizeForDisplay(finalContent)
                finalContent = if (sanitized.isBlank()) {
                    watchdogAbortMessage.orEmpty()
                } else {
                    "$sanitized\n\n> **Loop Watchdog:** $watchdogAbortMessage"
                }
                lastStreamedText = finalContent
                pushStreamSnapshot(callbacks)
            }
            if (executedToolSignatures.isNotEmpty()) {
                finalContent = AioToolRegistry.stripAllToolAndDraftMarkup(finalContent)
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
                        val stripped = raw.replace(Regex("""\[[A-Z0-9_ -]+]:?\s*"""), "").trim()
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
                lastStreamedText = finalContent
                finalReasoning = reasoningAcc.toString().trim()
                lastReasoningText = finalReasoning
                turnTimelineBuilder.replaceFinalProse(finalContent)
                pushStreamSnapshot(callbacks)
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
            callbacks.onStatus(null)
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
            updatedSystemPrompt = currentLoopSystemPrompt,
            mediaItems = dedupeMediaItems(aggregatedMediaItems),
            stopReason = latestStopReason
        )
    }

    suspend fun saveAggregatedPlanSummary(
        convId: String,
        projectId: String,
        planTitle: String,
        finalSummaryText: String,
        aggregatedReasoning: String,
        model: CatalogModel,
        patchedFilePaths: List<String>,
        duskFileMarkers: List<String>,
        toolConfirmations: MutableList<AioToolInvocation>,
        highThinkingEnabled: Boolean,
        allowAutoFallback: Boolean,
        developerMode: Boolean,
        aioTier: com.example.data.local.AioTier,
        defaultWorkspaceId: String,
        callbacks: AiTurnCallbacks = object : AiTurnCallbacks {}
    ) {
        val adapter = container.providerRegistry.get(model.providerId) ?: return
        val systemPrompt = com.example.ai.PromptInjectionBuilder.buildLightweightPrompt(
            identityName = if (developerMode) model.displayName else "AIO ${aioTier.shortLabel}",
            intent = TurnIntent.PROJECT_BUILD
        )
        runPostStreamVerificationAndSave(
            convId = convId,
            projectId = projectId,
            buildJobId = "job_${UUID.randomUUID().toString().take(10)}",
            preparedAssistantMsgId = "msg_${UUID.randomUUID().toString().take(10)}",
            initialFinalContent = finalSummaryText,
            initialFinalReasoning = aggregatedReasoning,
            initialCitations = emptyList(),
            activeModel = model,
            activeAdapter = adapter,
            systemPrompt = systemPrompt,
            effectiveHighThinking = highThinkingEnabled,
            toolsSchemaString = null,
            isCreationRequest = patchedFilePaths.isNotEmpty() || duskFileMarkers.isNotEmpty(),
            isPlanRun = false,
            detectedCategory = null,
            activeCreation = null,
            latestUserMsg = "Approve & run plan ($planTitle)",
            reasoningAcc = StringBuilder(aggregatedReasoning),
            accumulatedToolConfirmations = toolConfirmations,
            patchedFilePaths = patchedFilePaths,
            duskFileMarkers = duskFileMarkers,
            actualModelUsed = model.id,
            switchNotice = "",
            allowAutoFallback = allowAutoFallback,
            invokedPlanCreateTool = false,
            mediaItems = emptyList(),
            developerMode = developerMode,
            defaultWorkspaceId = defaultWorkspaceId,
            callbacks = callbacks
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
        activeAdapter: ProviderAdapter,
        systemPrompt: String,
        effectiveHighThinking: Boolean,
        toolsSchemaString: String?,
        isCreationRequest: Boolean,
        isPlanRun: Boolean = false,
        detectedCategory: ArtifactCategory?,
        activeCreation: ActiveCreationSource?,
        latestUserMsg: String,
        reasoningAcc: StringBuilder,
        accumulatedToolConfirmations: MutableList<AioToolInvocation>,
        patchedFilePaths: List<String> = emptyList(),
        duskFileMarkers: List<String> = emptyList(),
        actualModelUsed: String = "",
        switchNotice: String = "",
        allowAutoFallback: Boolean = false,
        invokedPlanCreateTool: Boolean = false,
        mediaItems: List<GeminiMediaItem> = emptyList(),
        preferSingleRunnableOutput: Boolean = false,
        turnCheckpointId: String = "",
        executionProfile: ModelExecutionProfile = ModelExecutionProfile.resolve(activeModel),
        developerMode: Boolean = false,
        connMode: GeminiConnectionMode = GeminiConnectionMode.GOOGLE_ACCOUNT,
        defaultWorkspaceId: String = "ws_aio_dev",
        searchGroundingEnabled: Boolean = false,
        initialStopReason: String = "",
        callbacks: AiTurnCallbacks
    ) {
        var finalContent = initialFinalContent
        var finalReasoning = initialFinalReasoning
        var citations = initialCitations
        val workingMediaItems = mediaItems.toMutableList()

        if ((patchedFilePaths.isNotEmpty() || duskFileMarkers.isNotEmpty()) &&
            CreationLibraryHelper.extractCreationsFromMarkdown(finalContent).isEmpty() &&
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
                    IntentAndSpeechRouter.stripMachineTags(finalContent.trim())
                }
                finalContent = "$summaryLine\n\n$projectRefTag"
                lastStreamedText = finalContent
                pushStreamSnapshot(callbacks)
            }
        }

        val userAskedForReview = CreationSourceTracker.isExplicitReviewOrAuditRequest(latestUserMsg)
        if (finalContent.isNotBlank()) {
            val normalizedCreationMd = withContext(Dispatchers.Default) {
                CreationLibraryHelper.normalizeAndDedupeCreationMarkdown(finalContent)
            }
            if (normalizedCreationMd != finalContent) {
                finalContent = normalizedCreationMd
                lastStreamedText = finalContent
                pushStreamSnapshot(callbacks)
            }
        }

        val combinedReasoningForDrafts = reasoningAcc.toString().ifBlank { finalReasoning }
        val preEnforcementCreations = withContext(Dispatchers.Default) {
            CreationLibraryHelper.extractCreationsFromMarkdown(finalContent)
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
                callbacks.onNotice("Completing ${detectedCategory.label.lowercase()} build stages…")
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
                    searchGroundingEnabled = searchGroundingEnabled,
                    convId = convId,
                    callbacks = callbacks
                )
                if (enforced.text.isNotBlank() || enforced.mediaItems.isNotEmpty()) {
                    if (enforced.text.isNotBlank()) finalContent = enforced.text
                    citations = mergeCitations(citations, enforced.citations)
                    mergeMediaItems(workingMediaItems, enforced.mediaItems)
                    lastStreamedText = AioToolRegistry.StreamSanitizer.sanitizeForDisplay(finalContent)
                    finalReasoning = reasoningAcc.toString().trim()
                    lastReasoningText = finalReasoning
                    turnTimelineBuilder.replaceFinalProse(lastStreamedText)
                    pushStreamSnapshot(callbacks)
                }
            }
        }
        if (finalContent.isNotBlank()) {
            val preWriteCleaned = GeminiTextSanitizer.sanitizeFinalText(
                AioToolRegistry.StreamSanitizer.sanitizeForDisplay(
                    finalContent,
                    keepWriteConfirmations = true
                )
            )
            val dedupedCleaned = withContext(Dispatchers.Default) {
                CreationLibraryHelper.normalizeAndDedupeCreationMarkdown(preWriteCleaned)
            }
            if (dedupedCleaned != finalContent) {
                finalContent = dedupedCleaned
                lastStreamedText = finalContent
                turnTimelineBuilder.replaceFinalProse(finalContent)
                pushStreamSnapshot(callbacks)
            }
        }
        if (IntentAndSpeechRouter.isEffectivelyEmptyResponse(finalContent) &&
            workingMediaItems.isEmpty() &&
            !finalContent.contains("[[AIO_ATTACH:") &&
            !finalContent.contains("[[DUSK_FILE:")
        ) {
            callbacks.onTurnError(
                code = "EMPTY_RESPONSE",
                friendlyMessage = "No answer came back from ${activeModel.displayName}. Retry or choose another model.",
                rawError = "No answer came back from ${activeModel.displayName}.",
                isRateLimit = false,
                isAuthError = false,
                isEmptyResponse = true,
                providerId = activeModel.providerId.id,
                modelId = activeModel.id,
                modelLabel = activeModel.displayName,
                retryAfterMs = 0L,
                canSwitchWebAccount = activeModel.providerId == ProviderId.GEMINI
            )
            container.diagnosticsLogger.logEvent(
                tag = "EmptyResponseGuard",
                message = "Blocked degenerate/empty reply from ${activeModel.providerId.id}:${activeModel.id}"
            )
            return
        }

        val initialCreations = withContext(Dispatchers.Default) {
            CreationLibraryHelper.extractCreationsFromMarkdown(finalContent)
        }
        val brokenCreation = initialCreations.firstOrNull { creation ->
            creation.project.repairPrompt != null || creation.isTruncatedFence
        }
        val hitTokenCeiling = initialStopReason.lowercase() in setOf("max_tokens", "length", "max_token", "max_output_tokens")
        if (brokenCreation != null && (userAskedForReview || brokenCreation.isTruncatedFence || hitTokenCeiling)) {
            callbacks.onRoadmapProgress("Repairing syntax issues", "CHECK", 94)
            val originalErrors = CreationLibraryHelper.errorCount(brokenCreation)
            val healPrompt = brokenCreation.project.repairPrompt ?: buildString {
                append("Your previous creation was cut off before the closing fence. Return the COMPLETE, finished, self-contained file inside a single ")
                append(if (brokenCreation.isAioScript) "```aio" else "```html")
                append(" fence. Keep the exact concept, design direction, and features, and make sure every tag and bracket is closed.\n\nPartial output:\n```")
                append(if (brokenCreation.isAioScript) "aio" else "html")
                append("\n").append(brokenCreation.rawSource.trim()).append("\n```")
            }
            if (originalErrors > 0) {
                callbacks.onNotice("Repairing $originalErrors syntax issue(s)…")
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
                            allowPaidFallback = false,
                            maxOutputTokens = ConversationContextCompactor.recommendedMaxOutputTokens(
                                model = activeModel,
                                estimatedInputTokens = ConversationContextCompactor.estimateTokens(healPrompt) + 128
                            )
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
                val repairedCreation = CreationLibraryHelper.extractCreationsFromMarkdown(repairedText).firstOrNull()
                if (repairedCreation != null && CreationLibraryHelper.isSafeReplacement(brokenCreation, repairedCreation)) {
                    val repairedErrors = CreationLibraryHelper.errorCount(repairedCreation)
                    if (repairedErrors < originalErrors) {
                        finalContent = CreationLibraryHelper.replaceCreationFence(
                            markdown = finalContent,
                            original = brokenCreation,
                            replacement = repairedCreation
                        )
                        lastStreamedText = finalContent
                        callbacks.onNotice("Static syntax check repaired cleanly.")
                        finalReasoning = reasoningAcc.toString().trim()
                        lastReasoningText = finalReasoning
                        pushStreamSnapshot(callbacks)
                    }
                }
            }
        }

        val postLintCreations = withContext(Dispatchers.Default) {
            CreationLibraryHelper.extractCreationsFromMarkdown(finalContent)
        }
        val primaryCreation = postLintCreations.firstOrNull()
        val isWebGeminiPostTurn = activeModel.providerId == ProviderId.GEMINI &&
            connMode == GeminiConnectionMode.WEB_SESSION
        if (primaryCreation != null && primaryCreation.project.htmlContent.length >= 120) {
            callbacks.onStatus("Verifying WebGL & layout…")
            callbacks.onRoadmapProgress(
                if (userAskedForReview) "Reviewing layout & WebView render" else "Verifying render & runtime",
                "CHECK",
                96
            )
            if (userAskedForReview) {
                callbacks.onNotice("Reviewing \"${primaryCreation.project.title}\" in WebView…")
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
                    "Offscreen verify flagged: ${report.diagnosticSummary().lineSequence().firstOrNull().orEmpty().take(120)}",
                    callbacks
                )
            }

            val studioReport = runCatching {
                withContext(Dispatchers.Default) {
                    AioStudioBar.evaluate(
                        html = primaryCreation.project.htmlContent,
                        category = primaryCreation.project.category
                    )
                }
            }.getOrNull()

            val mustQualityGaps = studioReport?.gaps?.filter { it.severity == GapSeverity.MUST }.orEmpty()
            val failsQualityGate = userAskedForReview && studioReport != null &&
                !studioReport.rubric.meetsReleaseGate &&
                (studioReport.tier == StudioTier.PROTOTYPE || mustQualityGaps.isNotEmpty())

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
                callbacks.onNotice("Polishing render layout for \"${primaryCreation.project.title}\"…")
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
                            allowPaidFallback = false,
                            maxOutputTokens = ConversationContextCompactor.recommendedMaxOutputTokens(
                                model = activeModel,
                                estimatedInputTokens = ConversationContextCompactor.estimateTokens(visualRepairPrompt) + 256
                            )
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
                val visRepaired = CreationLibraryHelper.extractCreationsFromMarkdown(visFull.ifBlank { visAcc.toString() }).firstOrNull()
                if (visRepaired != null &&
                    CreationLibraryHelper.isSafeReplacement(primaryCreation, visRepaired) &&
                    CreationLibraryHelper.errorCount(visRepaired) <= CreationLibraryHelper.errorCount(primaryCreation)
                ) {
                    finalContent = CreationLibraryHelper.replaceCreationFence(
                        markdown = finalContent,
                        original = primaryCreation,
                        replacement = visRepaired
                    )
                    lastStreamedText = finalContent
                    pushStreamSnapshot(callbacks)
                    runCatching {
                        OffscreenCreationInspector.inspectAndCapture(
                            context = container.appContext,
                            compiledHtml = visRepaired.project.htmlContent,
                            contentHash = visRepaired.contentHash
                        )
                    }
                    if (userAskedForReview || developerMode) {
                        callbacks.onNotice(report?.playtestSummary?.takeIf { it.isNotBlank() } ?: "Verified creation ready.")
                    }
                }
            } else if ((userAskedForReview || developerMode) && report?.thumbFile != null) {
                callbacks.onNotice(report.playtestSummary.takeIf { it.isNotBlank() } ?: "Interactive playtest & thumbnail verified.")
            }
            finalReasoning = reasoningAcc.toString().trim()
        }

        toolExecutor.autoTodoTracker.markAllCompleted()

        val verifiedCreations = withContext(Dispatchers.Default) {
            CreationLibraryHelper.extractCreationsFromMarkdown(finalContent)
        }
        val primaryVerified = verifiedCreations.firstOrNull()
        val staticGateReport = primaryVerified?.let { cr ->
            withContext(Dispatchers.Default) {
                AioStaticValidator.validate(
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

        callbacks.onRoadmapProgress(
            if (gateFailed) {
                "Verify Failed — $issueCountForGate ${if (issueCountForGate == 1) "issue" else "issues"}"
            } else {
                "Verified & ready"
            },
            "CHECK",
            if (gateFailed) 95 else 100,
            gateFailed
        )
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
                    summary = if (gateFailed) "Verify failed ($issueCountForGate issue(s))" else "Verified (${primaryVerified.storageFileName})"
                )
            }
        }
        val conv = runCatching { container.database.conversationDao().getById(convId) }.getOrNull()
        val targetWorkspaceId = conv?.workspaceId ?: defaultWorkspaceId
        if (primaryVerified != null) {
            runCatching {
                container.database.draftBuildDao().upsert(
                    DraftBuildEntity(
                        id = "draft_${primaryVerified.storageId}",
                        workspaceId = targetWorkspaceId,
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
        val trailingWriteConfirmations = AioToolRegistry.extractAllToolInvocations(finalContent)
            .filter { it.category == ToolCategory.WRITE_OR_EXTERNAL }
            .filterNot { "${it.toolName}:${it.rawJson}" in recordedByKey }
        val writeConfirmations = accumulatedToolConfirmations + trailingWriteConfirmations

        val savedNow = System.currentTimeMillis()
        runCatching {
            val devDao = container.database.devFileDao()
            val cpDao = container.database.creationCheckpointDao()
            val extractedCreationsToSave = withContext(Dispatchers.Default) {
                CreationLibraryHelper.extractCreationsFromMarkdown(finalContent)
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
                    ?: "creation_${CreationLibraryHelper.sha256Short(projectId.ifBlank { extracted.contentHash })}"
                val canonicalPath = existing?.path?.takeIf { it.isNotBlank() }
                    ?: ProjectFileCacheRepository.canonicalCreationPath(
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
                            CreationCheckpointEntity(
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
                    DevFileEntity(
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
                            append("- Timestamp: ").append(SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date(savedNow))).append("\n")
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
                        CreationCheckpointEntity(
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
                runCatching {
                    container.database.creationRegistryDao().upsert(
                        CreationRegistryEntity(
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
                        ChatTaskRecordEntity(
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
                    savedNow = savedNow,
                    connMode = connMode,
                    callbacks = callbacks
                )
            }
        }

        val savedCreationsForTrace = CreationLibraryHelper.extractCreationsFromMarkdown(finalContent)
        savedCreationsForTrace.forEach { ext ->
            val fname = ext.storageFileName.ifBlank { "${ext.project.title}.html" }
            val marker = "**Creating $fname**"
            if (!finalReasoning.contains(marker)) {
                finalReasoning = if (finalReasoning.isBlank()) marker else "$finalReasoning\n$marker"
            }
        }
        val persistedTodos = toolExecutor.autoTodoTracker.items.value
        val persistedTodoMarker = AutoTodoParser.encodeTraceMarker(persistedTodos)
        if (persistedTodoMarker.isNotBlank()) {
            val cleanedReasoning = AutoTodoParser.stripTraceMarker(finalReasoning)
            finalReasoning = if (cleanedReasoning.isBlank()) persistedTodoMarker else "$cleanedReasoning\n$persistedTodoMarker"
        }
        val allFileMarkers = linkedSetOf<String>().apply {
            addAll(duskFileMarkers)
            if (isEmpty() && patchedFilePaths.isNotEmpty() && projectId.isNotBlank()) {
                patchedFilePaths.take(10).forEach { rel ->
                    val txt = runCatching { container.aioSandboxVfs.readFileContent(projectId, rel) }.getOrNull()
                    if (txt != null) {
                        val lang = RepoMapBuilder.inferLanguage(rel, txt)
                        add("[[DUSK_FILE:$projectId:$rel|${txt.lines().size}|$lang]]")
                    }
                }
            }
        }
        var cleanedFinalContent = AioToolRegistry.StreamSanitizer.sanitizeForDisplay(
            rawText = AioToolRegistry.stripAllToolAndDraftMarkup(finalContent, keepWriteConfirmations = true),
            keepWriteConfirmations = true
        )
        val missingMarkers = allFileMarkers.filterNot { marker -> cleanedFinalContent.contains(marker) }
        if (missingMarkers.isNotEmpty()) {
            cleanedFinalContent = buildString {
                if (cleanedFinalContent.isNotBlank()) append(cleanedFinalContent.trimEnd()).append("\n\n")
                missingMarkers.take(12).forEach { m -> append(m).append('\n') }
            }.trim()
        }
        if (cleanedFinalContent.isNotBlank()) {
            turnTimelineBuilder.replaceFinalProse(cleanedFinalContent)
        }
        val finalTurnSegments = turnTimelineBuilder.markAllDone()
        val persistedSegmentsMarker = TurnTimelineCodec.encodeTraceMarker(finalTurnSegments)
        if (persistedSegmentsMarker.isNotBlank()) {
            val cleanedForSegments = TurnTimelineCodec.stripTraceMarker(finalReasoning)
            finalReasoning = if (cleanedForSegments.isBlank()) persistedSegmentsMarker else "$cleanedForSegments\n$persistedSegmentsMarker"
        }

        val tokenEstimate = (cleanedFinalContent.length / 4).coerceAtLeast(1)
        val distinctFinalMedia = dedupeMediaItems(workingMediaItems)
        val citationsJson = if (distinctFinalMedia.isNotEmpty()) {
            serializeMessageExtrasJson(citations, distinctFinalMedia)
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
        callbacks.onStatus(null)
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
        assistantMessageSaved = true
        if (writeConfirmations.isNotEmpty()) {
            callbacks.onToolConfirmations(preparedAssistantMsgId, writeConfirmations)
        }
        if (conv != null) {
            val smartTitle = deriveConversationTitleIfAuto(
                currentTitle = conv.title,
                userPrompt = latestUserMsg,
                creationTitle = savedCreationsForTrace.firstOrNull()?.project?.title,
                assistantContent = cleanedFinalContent
            )
            container.database.conversationDao().upsert(
                conv.copy(title = smartTitle, updatedAtMillis = savedNow)
            )
        }

        val hasCachedProject = runCatching {
            container.database.fileCacheDao().listByProject(projectId).isNotEmpty()
        }.getOrDefault(false)
        if (hasCachedProject || savedCreationsForTrace.isNotEmpty() || patchedFilePaths.isNotEmpty() || isCreationRequest) {
            runCatching {
                DreamingConsolidationWorker.enqueue(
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
        activeAdapter: ProviderAdapter,
        systemPrompt: String,
        toolsSchemaString: String?,
        isPlanRun: Boolean,
        reasoningAcc: StringBuilder,
        accumulatedToolConfirmations: MutableList<AioToolInvocation>,
        turnCheckpointId: String,
        executionProfile: ModelExecutionProfile,
        convTitle: String?,
        allExistingDev: List<DevFileEntity>,
        targetWorkspaceId: String,
        savedNow: Long,
        connMode: GeminiConnectionMode,
        callbacks: AiTurnCallbacks
    ) {
        val devDao = container.database.devFileDao()
        val cpDao = container.database.creationCheckpointDao()
        var compileFiles = container.aioSandboxVfs.readTextFilesForCompile(projectId)
        if (compileFiles.isEmpty()) return

        val vfsManifest = runCatching { container.aioSandboxVfs.readManifest(projectId) }.getOrNull()
        var duskCompileReport = withContext(Dispatchers.Default) {
            DuskProjectCompiler.compileAndCheck(projectId, compileFiles)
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
            ?: "creation_${CreationLibraryHelper.sha256Short(projectId)}"
        var sourceHash = CreationLibraryHelper.sha256Short(
            compileFiles.entries.sortedBy { it.key }.joinToString("\n") { "${it.key}:${it.value}" }
        )

        val isWebBundle = compileFiles.keys.any { p ->
            p.endsWith(".html", true) || p.endsWith(".htm", true) || p.endsWith(".ts", true) || p.endsWith(".js", true)
        }
        var bundleResult = if (isWebBundle) {
            runCatching {
                val specs = compileFiles.entries.map { (p, txt) ->
                    ProjectFileSpec(
                        path = p,
                        language = RepoMapBuilder.inferLanguage(p, txt),
                        content = txt
                    )
                }
                ProjectAssetPackager.bundleSpecs(specs, projectTitle, preferredEntryPath = entryPath)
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

        val isWebGeminiMulti = activeModel.providerId == ProviderId.GEMINI && connMode == GeminiConnectionMode.WEB_SESSION
        if (!isPlanRun && !isWebGeminiMulti) {
            var criticPass = 0
            var criticVerdict = TurnQualityGateCoordinator.evaluateMultiFileDuskProject(
                projectId = projectId,
                files = compileFiles,
                duskReport = duskCompileReport,
                inspectReport = inspectReport
            )
            while (!criticVerdict.passed && criticPass < executionProfile.maxCriticRepairPasses) {
                criticPass++
                callbacks.onNotice("Fixing ${criticVerdict.blockingIssueCount} build/runtime issue(s) (pass $criticPass)…")
                appendTimelineStep(reasoningAcc, "Auto-repair pass $criticPass: ${criticVerdict.blockingReasons.firstOrNull().orEmpty().take(90)}", callbacks)
                val repairMsg = TurnQualityGateCoordinator.buildMultiFileRepairPrompt(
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
                    turnCheckpointId = turnCheckpointId,
                    callbacks = callbacks
                )
                if (criticOutcome.patchedFilePaths.isEmpty()) break
                compileFiles = container.aioSandboxVfs.readTextFilesForCompile(projectId)
                duskCompileReport = withContext(Dispatchers.Default) {
                    DuskProjectCompiler.compileAndCheck(projectId, compileFiles, isExplicitUserRetry = true)
                }
                entryPath = vfsManifest?.entryPath?.takeIf { it.isNotBlank() && compileFiles.containsKey(it) }
                    ?: compileFiles.keys.firstOrNull { p ->
                        p.endsWith(".html", true) || p.endsWith(".htm", true) || p.endsWith(".aio", true)
                    }
                    ?: entryPath
                entryText = compileFiles[entryPath].orEmpty()
                sourceHash = CreationLibraryHelper.sha256Short(
                    compileFiles.entries.sortedBy { it.key }.joinToString("\n") { "${it.key}:${it.value}" }
                )
                bundleResult = if (isWebBundle) {
                    runCatching {
                        val specs = compileFiles.entries.map { (p, txt) ->
                            ProjectFileSpec(path = p, language = RepoMapBuilder.inferLanguage(p, txt), content = txt)
                        }
                        ProjectAssetPackager.bundleSpecs(specs, projectTitle, preferredEntryPath = entryPath)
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
                criticVerdict = TurnQualityGateCoordinator.evaluateMultiFileDuskProject(
                    projectId = projectId,
                    files = compileFiles,
                    duskReport = duskCompileReport,
                    inspectReport = inspectReport
                )
            }
        }

        val finalMultiVerdict = TurnQualityGateCoordinator.evaluateMultiFileDuskProject(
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
        val duskErrorCount = duskCompileReport.findings.count { it.severity == FindingSeverity.ERROR }
        val duskFailed = !finalMultiVerdict.passed
        val thumbFile = inspectReport?.thumbFile

        val fileTreeArr = JSONArray().apply {
            compileFiles.entries.sortedBy { it.key }.forEach { (p, txt) ->
                put(JSONObject().apply {
                    put("path", p)
                    put("lang", RepoMapBuilder.inferLanguage(p, txt))
                    put("lines", txt.lines().size)
                    put("hash", CreationLibraryHelper.sha256Short(txt))
                })
            }
        }

        val existingDuskDev = allExistingDev.firstOrNull { it.projectId == projectId }
        val effectiveSourceForDev = bundleResult?.project?.htmlContent?.takeIf { it.isNotBlank() } ?: entryText
        val effectiveLang = RepoMapBuilder.inferLanguage(entryPath, effectiveSourceForDev)
        val nextVer = (cpDao.latestVersion(targetId) + 1).coerceAtLeast(existingDuskDev?.versionNumber ?: 1)

        devDao.upsert(
            DevFileEntity(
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
            DraftBuildEntity(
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
            CreationRegistryEntity(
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
            ChatTaskRecordEntity(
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
}
