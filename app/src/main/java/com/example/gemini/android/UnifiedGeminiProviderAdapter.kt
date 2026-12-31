package com.example.gemini.android

import android.graphics.Bitmap
import android.util.Log
import com.example.ai.CatalogModel
import com.example.ai.ChatAttachment
import com.example.ai.ChatTurn
import com.example.ai.GeminiFirebaseAdapter
import com.example.ai.ModelCapability
import com.example.ai.NormalizedChatRequest
import com.example.ai.NormalizedStreamEvent
import com.example.ai.ProviderAdapter
import com.example.ai.ProviderErrorKind
import com.example.ai.ProviderHealth
import com.example.ai.ProviderId
import com.example.ai.StructuredToolCall
import com.example.data.local.RemoteChatBindingEntity
import com.example.data.local.UserPreferencesStore
import com.example.gemini.protocol.AccountRef
import com.example.gemini.protocol.AttachmentRef
import com.example.gemini.protocol.ConversationHandle
import com.example.gemini.protocol.GeminiCapability
import com.example.gemini.protocol.GeminiConnectionMode
import com.example.gemini.protocol.GeminiErrorCode
import com.example.gemini.protocol.GeminiEvent
import com.example.gemini.protocol.GeminiMediaItem
import com.example.gemini.protocol.GeminiMediaKind
import com.example.gemini.protocol.GeminiTextSanitizer
import com.example.gemini.protocol.ModelInfo
import com.example.gemini.protocol.SendRequest
import com.example.gemini.protocol.WebAccountState
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

private const val TAG = "UnifiedGeminiAdapter"

/**
 * Single source of truth adapter for ProviderId.GEMINI across the entire app.
 * Dynamically routes to WebSessionGeminiClient when geminiConnectionMode == WEB_SESSION
 * and delegates to GeminiFirebaseAdapter when GEMINI_API or GOOGLE_ACCOUNT is active.
 *
 * Guarantees zero API-only models leak into web session catalogs and eliminates any requirement
 * for an API key or Firebase when a healthy web session account is connected.
 */
class UnifiedGeminiProviderAdapter(
    val webSessionClient: WebSessionGeminiClient,
    val legacyGeminiAdapter: GeminiFirebaseAdapter,
    val webSessionVault: WebSessionVault,
    val localMediaProxy: LocalMediaStreamingProxy,
    val preferencesStore: UserPreferencesStore,
    val geminiClientFactory: GeminiClientFactory,
    val syncCoordinator: GeminiAccountSyncCoordinator? = null
) : ProviderAdapter {

    override val providerId: ProviderId = ProviderId.GEMINI

    suspend fun isWebSessionActive(): Boolean {
        val prefs = preferencesStore.preferences.first()
        return prefs.geminiConnectionMode == com.example.data.local.GeminiConnectionMode.WEB_SESSION
    }

    suspend fun currentActiveAccount(): AccountRef {
        val prefs = preferencesStore.preferences.first()
        return geminiClientFactory.activeWebAccountRef(prefs.activeWebAccountId)
    }

    override suspend fun checkHealth(): ProviderHealth {
        val prefs = preferencesStore.preferences.first()
        val isWeb = prefs.geminiConnectionMode == com.example.data.local.GeminiConnectionMode.WEB_SESSION

        if (isWeb) {
            webSessionVault.refreshFromDisk()
            val accounts = webSessionVault.listAccounts()
            val healthyAccounts = accounts.filter {
                it.isHealthyForUse && webSessionVault.hasCookies(it.id)
            }
            if (healthyAccounts.isNotEmpty()) {
                val active = geminiClientFactory.activeWebAccountRef(prefs.activeWebAccountId)
                val targetActive = if (healthyAccounts.any { it.id == active.id }) active else healthyAccounts.first().let {
                    AccountRef(id = it.id, label = it.label)
                }
                webSessionClient.setActiveAccount(targetActive)
                val modelCount = webSessionClient.models().size
                return ProviderHealth(
                    providerId = ProviderId.GEMINI,
                    configured = true,
                    availableModelCount = modelCount,
                    statusMessage = "Web session · ${targetActive.label} ready ($modelCount models)"
                )
            } else {
                val msg = if (accounts.any { it.state == WebAccountState.EXPIRED || it.state == WebAccountState.DISABLED }) {
                    "Session expired — reconnect account in Settings -> Gemini connection"
                } else {
                    "Connect a Google account in Settings -> Gemini connection"
                }
                return ProviderHealth(
                    providerId = ProviderId.GEMINI,
                    configured = false,
                    availableModelCount = 0,
                    statusMessage = msg
                )
            }
        }

        return legacyGeminiAdapter.checkHealth()
    }

    override suspend fun discoverModels(forceRefresh: Boolean): Result<List<CatalogModel>> =
        withContext(Dispatchers.IO) {
            val prefs = preferencesStore.preferences.first()
            val isWeb = prefs.geminiConnectionMode == com.example.data.local.GeminiConnectionMode.WEB_SESSION

            if (isWeb) {
                webSessionVault.refreshFromDisk()
                val accounts = webSessionVault.listAccounts()
                val healthyAccounts = accounts.filter {
                    it.isHealthyForUse && webSessionVault.hasCookies(it.id)
                }
                if (healthyAccounts.isEmpty()) {
                    return@withContext Result.success(emptyList())
                }
                val active = geminiClientFactory.activeWebAccountRef(prefs.activeWebAccountId)
                val targetActive = if (healthyAccounts.any { it.id == active.id }) active else healthyAccounts.first().let {
                    AccountRef(id = it.id, label = it.label)
                }
                webSessionClient.setActiveAccount(targetActive)
                var rawModels = webSessionClient.models()
                if (forceRefresh || rawModels.isEmpty()) {
                    runCatching { webSessionClient.health() }
                    rawModels = webSessionClient.models()
                }
                val catalogModels = rawModels.map { info ->
                    val caps = buildSet {
                        add(ModelCapability.TEXT)
                        add(ModelCapability.STREAMING)
                        add(ModelCapability.CODING)
                        if (GeminiCapability.VISION in info.capabilities) add(ModelCapability.VISION)
                        if (GeminiCapability.IMAGE_GEN in info.capabilities) add(ModelCapability.IMAGE_GEN)
                        if (GeminiCapability.IMAGE_EDIT in info.capabilities) add(ModelCapability.IMAGE_EDIT)
                        if (GeminiCapability.MUSIC in info.capabilities) add(ModelCapability.MUSIC)
                        if (GeminiCapability.THINKING in info.capabilities) add(ModelCapability.REASONING)
                        if (GeminiCapability.VOICEOVER in info.capabilities || GeminiCapability.AUDIO in info.capabilities) {
                            add(ModelCapability.TTS)
                        }
                        if (info.isAlwaysAvailable) add(ModelCapability.FAST)
                    }
                    CatalogModel(
                        id = info.id,
                        providerId = ProviderId.GEMINI,
                        displayName = info.displayName,
                        description = info.description.ifBlank { "Gemini Web session model." },
                        contextLength = 1_048_576,
                        promptPricePerMillion = 0.0,
                        completionPricePerMillion = 0.0,
                        isFree = true,
                        isAvailable = true,
                        capabilities = caps,
                        providerBadge = "Gemini Web",
                        notes = if (info.isAlwaysAvailable) "Always available on your web session." else "Tier-limited on your web session."
                    )
                }.sortedWith(
                    compareByDescending<CatalogModel> { it.id == "gemini-4-helium" }
                        .thenByDescending { it.id == "gemini-4-hydrogen" }
                        .thenByDescending { it.isFree && it.capabilities.contains(ModelCapability.FAST) }
                        .thenBy { it.displayName }
                )
                return@withContext Result.success(catalogModels)
            }

            legacyGeminiAdapter.discoverModels(forceRefresh)
        }

    fun normalizeWebModelId(requestedId: String): String {
        val clean = requestedId.trim().lowercase().removePrefix("models/")
        return when {
            clean == "gemini-4-helium" || clean == "gemini-helium" || clean == "helium" || clean.contains("helium") -> "gemini-4-helium"
            clean == "gemini-4-hydrogen" || clean == "gemini-4" || clean.contains("hydrogen") -> "gemini-4-hydrogen"
            clean == "gemini-2.5-flash" || clean == "2.5-flash" -> "gemini-2.5-flash"
            clean == "gemini-2.5-pro" || clean == "2.5-pro" -> "gemini-2.5-pro"
            clean == "gemini-3.0-pro" || clean == "3.0-pro" || clean == "gemini-3-pro" -> "gemini-3.0-pro"
            clean == "gemini-deep-research" || clean == "deep-research" -> "gemini-deep-research"
            clean.contains("deep") && clean.contains("research") -> "gemini-deep-research"
            clean.contains("flash") || clean.contains("lite") || clean.contains("neon") -> "gemini-2.5-flash"
            clean.contains("pro") || clean.contains("argon") || clean.contains("carbon") || clean.contains("thinking") -> "gemini-3.0-pro"
            clean.startsWith("gemini-") -> clean
            else -> "gemini-4-hydrogen"
        }
    }

    override fun streamChat(request: NormalizedChatRequest): Flow<NormalizedStreamEvent> = channelFlow {
        val prefs = preferencesStore.preferences.first()
        val isWeb = prefs.geminiConnectionMode == com.example.data.local.GeminiConnectionMode.WEB_SESSION

        if (!isWeb) {
            legacyGeminiAdapter.streamChat(request).collect { send(it) }
            return@channelFlow
        }

        webSessionVault.refreshFromDisk()
        val allAccounts = webSessionVault.listAccounts()
        val healthyAccount = allAccounts.firstOrNull { it.id == prefs.activeWebAccountId && it.isHealthyForUse && webSessionVault.hasCookies(it.id) }
            ?: allAccounts.firstOrNull { it.isHealthyForUse && webSessionVault.hasCookies(it.id) }
        val activeAcct = if (healthyAccount != null) {
            AccountRef(id = healthyAccount.id, label = healthyAccount.label)
        } else {
            geminiClientFactory.activeWebAccountRef(prefs.activeWebAccountId)
        }
        val activeRecord = allAccounts.firstOrNull { it.id == activeAcct.id }
        if (activeAcct.id.isBlank() ||
            !webSessionVault.hasCookies(activeAcct.id) ||
            activeRecord?.state == WebAccountState.EXPIRED ||
            activeRecord?.state == WebAccountState.DISABLED
        ) {
            val errMsg = if (allAccounts.any { it.state == WebAccountState.EXPIRED || it.state == WebAccountState.DISABLED }) {
                "Gemini Web session expired. Reconnect your Google account in Settings -> Gemini connection."
            } else {
                "No connected Gemini account in web session mode. Connect an account in Settings -> Gemini connection."
            }
            send(
                NormalizedStreamEvent.Error(
                    message = errMsg,
                    statusCode = 401
                )
            )
            return@channelFlow
        }
        webSessionClient.setActiveAccount(activeAcct)

        val effectiveModelId = normalizeWebModelId(request.model.id)
        val startMs = System.currentTimeMillis()
        val accumulatedText = StringBuilder()
        val reasoningTrace = StringBuilder()
        val mediaItems = mutableListOf<GeminiMediaItem>()
        var finalHandle = ConversationHandle()

        // Prepare attachments for web upload (reusing cached remoteResourceId when unchanged)
        val uploadedRefs = mutableListOf<AttachmentRef>()
        val failedAttachmentNames = mutableListOf<String>()
        val nowAttachMs = System.currentTimeMillis()
        for (att in request.attachments) {
            val bytes = att.bytes ?: att.bitmap?.let { bmp ->
                val stream = ByteArrayOutputStream()
                bmp.compress(Bitmap.CompressFormat.PNG, 95, stream)
                stream.toByteArray()
            }
            if (bytes != null && bytes.isNotEmpty()) {
                val safeName = att.name.ifBlank { "attachment.png" }
                val safeMime = att.mimeType.ifBlank { "image/png" }
                val cacheKey = buildAttachmentCacheKey(activeAcct.id, safeName, safeMime, bytes)
                val cached = getCachedAttachment(cacheKey, nowAttachMs)
                val ref = cached ?: webSessionClient.uploadFileForChat(
                    fileName = safeName,
                    mimeType = safeMime,
                    bytes = bytes,
                    accountId = activeAcct.id
                )?.also { putCachedAttachment(cacheKey, it, nowAttachMs) }
                if (ref != null) {
                    uploadedRefs.add(ref)
                } else {
                    failedAttachmentNames.add(att.name.ifBlank { "attachment" })
                }
            }
        }
        if (failedAttachmentNames.isNotEmpty()) {
            send(
                NormalizedStreamEvent.Status(
                    phase = "ATTACHMENT_WARNING",
                    message = "Upload failed for ${failedAttachmentNames.joinToString(", ")}; sending text context."
                )
            )
        }

        val resolvedConvId = request.conversationId.ifBlank {
            request.taskIntent.takeIf { it.startsWith("conv_") }.orEmpty()
        }
        // Keep the linked remote Gemini conversation even during internal tool rounds so
        // AIO does not spawn orphaned duplicate threads on gemini.google.com.
        val binding = if (resolvedConvId.isNotBlank()) {
            syncCoordinator?.getBinding(resolvedConvId, activeAcct.id)
        } else null

        fun formatTurnForWeb(turn: ChatTurn): String = buildString {
            if (turn.toolCalls.isNotEmpty()) {
                turn.toolCalls.forEach { tc ->
                    append("<tool_call name=\"").append(tc.name).append("\">")
                    append(tc.argumentsJson.ifBlank { "{}" })
                    append("</tool_call>\n")
                }
            }
            if (turn.toolResults.isNotEmpty()) {
                turn.toolResults.forEach { tr ->
                    append("[Tool ").append(tr.name.ifBlank { "tool" })
                    if (tr.isError) append(" ERROR")
                    append("]: ").append(tr.content.trim()).append("\n")
                }
            }
            if (turn.content.isNotBlank()) {
                append(turn.content.trim())
            }
        }.trim()

        // Build a Gemini-Web-friendly prompt: preserve memory slice, project anchor, active skills,
        // and exact parameter schemas across BOTH initial and bound follow-up turns.
        fun buildPrompt(useBinding: Boolean): String = buildString {
            val lastMsg = request.messages.lastOrNull()?.let(::formatTurnForWeb).orEmpty()
            val toolsActive = !request.toolsSchemaJson.isNullOrBlank()
            if (!useBinding) {
                val adaptedSystem = adaptSystemPromptForWebSession(
                    rawSystemPrompt = request.systemPrompt,
                    isPlanMode = false,
                    toolsActive = toolsActive,
                    toolsSchemaJson = request.toolsSchemaJson
                )
                if (adaptedSystem.isNotBlank()) {
                    append(adaptedSystem).append("\n\n")
                }
                val previousTurns = request.messages.dropLast(1)
                if (previousTurns.isNotEmpty()) {
                    append("Recent conversation context:\n")
                    previousTurns.takeLast(8).forEach { turn ->
                        val roleLabel = when (turn.role) {
                            "assistant" -> "Assistant"
                            "tool" -> "ToolOutput"
                            else -> "User"
                        }
                        val turnBody = formatTurnForWeb(turn).take(6_000)
                        if (turnBody.isNotBlank()) {
                            append(roleLabel).append(": ").append(turnBody).append("\n")
                        }
                    }
                    append("\n")
                }
            } else {
                val deltaContext = extractFollowUpDeltaContext(request.systemPrompt)
                if (deltaContext.isNotBlank()) {
                    append(deltaContext).append("\n\n")
                }
                if (toolsActive) {
                    val followUpTools = buildCompactToolSignatureList(request.toolsSchemaJson, maxLen = 1_100)
                    append("Follow-up note: Continue naturally with full project continuity. Only emit <tool_call name=\"TOOL_NAME\">{\"arg\":\"val\"}</tool_call> when inspecting/editing project files, running verification, or updating checklist (todo_write)")
                    if (followUpTools.isNotBlank()) {
                        append(" [tools: ").append(followUpTools).append("]")
                    }
                    append(". For standalone animations, motion graphics, or single-file games, output one complete ```aio or ```html block with no project folder. Never invent nonexistent engines, emit raw [cite:] tags, or google.com/search links.\n\n")
                } else {
                    append("Follow-up note: Answer directly in clean markdown or runnable code. Do NOT emit XML tool calls, plan approval blocks, raw [cite:] tags, or googleusercontent/google.com/search links.\n\n")
                }
            }
            if (failedAttachmentNames.isNotEmpty()) {
                append("[Attachment Notice: Could not upload binary file(s) ${failedAttachmentNames.joinToString(", ")} to Gemini Web.]\n\n")
            }
            append(lastMsg)
        }

        suspend fun runAttempt(activeBinding: RemoteChatBindingEntity?): Boolean {
            var gotDone = false
            var gotText = false
            var terminalEmitted = false
            var retriedAsFreshNeeded = false
            val sendReq = SendRequest(
                requestId = "req_${System.currentTimeMillis()}",
                prompt = buildPrompt(useBinding = activeBinding != null),
                conversation = activeBinding?.let {
                    ConversationHandle(
                        conversationId = it.remoteConversationId,
                        responseId = it.lastResponseId,
                        choiceId = it.lastChoiceId,
                        remoteTitle = it.remoteTitle
                    )
                },
                localConversationId = resolvedConvId,
                modelId = effectiveModelId,
                attachments = uploadedRefs,
                accountId = activeAcct.id
            )

            webSessionClient.send(sendReq).collect { event ->
                if (terminalEmitted) return@collect
                when (event) {
                    is GeminiEvent.Status -> {
                        send(
                            NormalizedStreamEvent.Status(
                                phase = event.phase.name,
                                message = event.message,
                                elapsedMs = event.elapsedMs
                            )
                        )
                    }
                    is GeminiEvent.TextDelta -> {
                        val cleanSnapshot = event.fullTextSoFar
                        if (cleanSnapshot.isNotBlank()) gotText = true
                        accumulatedText.setLength(0)
                        accumulatedText.append(cleanSnapshot)
                        send(
                            NormalizedStreamEvent.Delta(
                                textDelta = event.delta,
                                fullTextSnapshot = cleanSnapshot
                            )
                        )
                    }
                    is GeminiEvent.Thought -> {
                        reasoningTrace.append(event.delta)
                        send(NormalizedStreamEvent.Delta(reasoningDelta = event.delta))
                    }
                    is GeminiEvent.Media -> {
                        val existingIdx = mediaItems.indexOfFirst { it.id == event.item.id }
                        if (existingIdx < 0) {
                            val playableUrl = localMediaProxy.registerPlayableUrl(activeAcct.id, event.item)
                            val proxiedItem = event.item.copy(url = playableUrl)
                            mediaItems.add(proxiedItem)
                            val readyLabel = when (proxiedItem.kind) {
                                GeminiMediaKind.MUSIC -> "Track ready"
                                GeminiMediaKind.PODCAST -> "Podcast ready"
                                GeminiMediaKind.VOICEOVER -> "Voiceover ready"
                                GeminiMediaKind.AUDIO -> "Audio ready"
                                GeminiMediaKind.VIDEO -> "Video ready"
                                GeminiMediaKind.IMAGE -> "Image ready"
                            }
                            send(NormalizedStreamEvent.Status(phase = "MEDIA", message = readyLabel))
                        } else {
                            val existing = mediaItems[existingIdx]
                            val upgradeKind = existing.kind == GeminiMediaKind.IMAGE && event.item.kind != GeminiMediaKind.IMAGE
                            val addCover = existing.coverArtUrl.isBlank() && event.item.coverArtUrl.isNotBlank() &&
                                event.item.coverArtUrl != event.item.url
                            val upgradeTitle = (existing.title.isBlank() || existing.title.equals(existing.kind.name, ignoreCase = true)) &&
                                event.item.title.isNotBlank() && !event.item.title.equals(event.item.kind.name, ignoreCase = true)
                            if (upgradeKind || addCover || upgradeTitle) {
                                mediaItems[existingIdx] = existing.copy(
                                    kind = if (upgradeKind) event.item.kind else existing.kind,
                                    mimeType = if (upgradeKind && event.item.mimeType.isNotBlank()) event.item.mimeType else existing.mimeType,
                                    coverArtUrl = if (addCover) event.item.coverArtUrl else existing.coverArtUrl,
                                    title = if (upgradeTitle) event.item.title else existing.title
                                )
                            }
                        }
                    }
                    is GeminiEvent.ConversationUpdated -> {
                        finalHandle = event.handle
                        if (resolvedConvId.isNotBlank() && event.handle.conversationId.isNotBlank()) {
                            syncCoordinator?.updateBinding(
                                localConversationId = resolvedConvId,
                                accountId = activeAcct.id,
                                remoteConversationId = event.handle.conversationId,
                                lastResponseId = event.handle.responseId,
                                lastChoiceId = event.handle.choiceId,
                                remoteTitle = event.handle.remoteTitle
                            )
                        }
                    }
                    is GeminiEvent.UsageUpdated -> Unit
                    is GeminiEvent.Done -> {
                        gotDone = true
                        terminalEmitted = true
                        finalHandle = event.handle
                        if (resolvedConvId.isNotBlank() && event.handle.conversationId.isNotBlank()) {
                            syncCoordinator?.updateBinding(
                                localConversationId = resolvedConvId,
                                accountId = activeAcct.id,
                                remoteConversationId = event.handle.conversationId,
                                lastResponseId = event.handle.responseId,
                                lastChoiceId = event.handle.choiceId,
                                remoteTitle = event.handle.remoteTitle
                            )
                        }
                        val latency = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
                        // Merge/upgrade any late or history-recovered media items strictly by ID
                        event.media.forEach { item ->
                            val existingIdx = mediaItems.indexOfFirst { it.id == item.id }
                            if (existingIdx < 0) {
                                val playableUrl = localMediaProxy.registerPlayableUrl(activeAcct.id, item)
                                mediaItems.add(item.copy(url = playableUrl))
                            } else {
                                val existing = mediaItems[existingIdx]
                                val upgradeKind = existing.kind == GeminiMediaKind.IMAGE && item.kind != GeminiMediaKind.IMAGE
                                val addCover = existing.coverArtUrl.isBlank() && item.coverArtUrl.isNotBlank() &&
                                    item.coverArtUrl != item.url
                                val upgradeTitle = (existing.title.isBlank() || existing.title.equals(existing.kind.name, ignoreCase = true)) &&
                                    item.title.isNotBlank() && !item.title.equals(item.kind.name, ignoreCase = true)
                                if (upgradeKind || addCover || upgradeTitle) {
                                    mediaItems[existingIdx] = existing.copy(
                                        kind = if (upgradeKind) item.kind else existing.kind,
                                        mimeType = if (upgradeKind && item.mimeType.isNotBlank()) item.mimeType else existing.mimeType,
                                        coverArtUrl = if (addCover) item.coverArtUrl else existing.coverArtUrl,
                                        title = if (upgradeTitle) item.title else existing.title
                                    )
                                }
                            }
                        }
                        val baseText = GeminiTextSanitizer.sanitizeFinalText(
                            event.finalText.ifBlank { accumulatedText.toString() }
                        )
                        // Keep structured media in mediaItems (rendered once as GeminiMediaPlayerCard)
                        // instead of duplicating raw localhost markdown links into resultText.
                        val dedupedMedia = mediaItems.distinctBy { it.id }
                        send(
                            NormalizedStreamEvent.Completed(
                                fullText = baseText,
                                reasoningTrace = event.fullThought.ifBlank { reasoningTrace.toString() },
                                actualModelId = event.modelUsed.ifBlank { effectiveModelId },
                                providerId = ProviderId.GEMINI.id,
                                routePath = "web_session",
                                statusCode = 200,
                                latencyMs = latency,
                                mediaItems = dedupedMedia
                            )
                        )
                    }
                    is GeminiEvent.Error -> {
                        val canRetryFresh = activeBinding != null && !gotText &&
                            (event.code == GeminiErrorCode.EMPTY_RESPONSE || event.code == GeminiErrorCode.PROTOCOL_CHANGED)
                        if (canRetryFresh) {
                            retriedAsFreshNeeded = true
                            terminalEmitted = true
                            return@collect
                        }
                        terminalEmitted = true
                        val isRateLimit = event.code == GeminiErrorCode.RATE_LIMITED
                        val isAuth = event.code == GeminiErrorCode.AUTH_EXPIRED
                        val isBusy = event.code == GeminiErrorCode.BUSY
                        val status = when {
                            isRateLimit -> 429
                            isAuth -> 401
                            isBusy -> 503
                            event.isTimeout -> 504
                            else -> 500
                        }
                        val errKind = when {
                            isRateLimit -> ProviderErrorKind.RATE_LIMIT
                            isAuth -> ProviderErrorKind.AUTH_EXPIRED
                            isBusy -> ProviderErrorKind.UNAVAILABLE
                            event.isTimeout -> ProviderErrorKind.TIMEOUT
                            else -> ProviderErrorKind.NETWORK
                        }
                        send(
                            NormalizedStreamEvent.Error(
                                message = event.message,
                                errorKind = errKind,
                                isRateLimit = isRateLimit,
                                isUnavailable = isBusy || event.isTimeout,
                                statusCode = status,
                                retryAfterMs = event.retryAfterSeconds?.let { it * 1000L },
                                isTimeout = event.isTimeout
                            )
                        )
                    }
                    is GeminiEvent.Cancelled -> {
                        terminalEmitted = true
                        send(
                            NormalizedStreamEvent.Error(
                                message = "Turn was cancelled.",
                                errorKind = ProviderErrorKind.CANCELLED,
                                statusCode = 499
                            )
                        )
                    }
                }
            }
            return retriedAsFreshNeeded && !gotDone
        }

        val retryFresh = runAttempt(binding)
        if (retryFresh) {
            Log.w(TAG, "Linked Gemini Web thread returned empty/protocol frame; clearing binding and retrying once on fresh handle.")
            if (resolvedConvId.isNotBlank()) {
                runCatching { syncCoordinator?.clearBinding(resolvedConvId, activeAcct.id) }
            }
            accumulatedText.setLength(0)
            reasoningTrace.setLength(0)
            mediaItems.clear()
            send(NormalizedStreamEvent.Status(phase = "RETRYING", message = "Starting fresh Gemini Web thread…"))
            runAttempt(null)
        }
    }

    /**
     * Converts verbose API-style system prompts (XML blocks + tool schemas) into concise,
     * natural-language instructions suited to the consumer Gemini Web session.
     */
    private fun adaptSystemPromptForWebSession(
        rawSystemPrompt: String,
        isPlanMode: Boolean,
        toolsActive: Boolean = false,
        toolsSchemaJson: String? = null
    ): String {
        if (rawSystemPrompt.isBlank() && !isPlanMode && !toolsActive) return ""
        val hasWorkspaceCtx = rawSystemPrompt.contains("Workspace Context:", ignoreCase = true)
        val workspaceBlock = if (hasWorkspaceCtx) {
            rawSystemPrompt.substringAfter("Workspace Context:")
                .substringBefore("</context>")
                .substringBefore("<task>")
                .substringBefore("User Instructions:")
                .trim()
                .take(2_400)
        } else ""
        val userInstructions = if (rawSystemPrompt.contains("User Instructions:", ignoreCase = true)) {
            rawSystemPrompt.substringAfter("User Instructions:")
                .substringBefore("Pinned Workspace Knowledge:")
                .substringBefore("</context>")
                .trim()
                .take(1_200)
        } else ""
        val userMemory = if (rawSystemPrompt.contains("<user_memory>", ignoreCase = true)) {
            "<user_memory>" + rawSystemPrompt.substringAfter("<user_memory>")
                .substringBefore("</user_memory>") + "</user_memory>"
        } else ""
        val activeSlice = extractTaggedBlock(rawSystemPrompt, "active_memory_slice", 4_500)
        val domainSkills = extractTaggedBlock(rawSystemPrompt, "domain_skills", 3_200)

        val compactToolList = if (toolsActive && !toolsSchemaJson.isNullOrBlank()) {
            buildCompactToolSignatureList(toolsSchemaJson, maxLen = 1_600)
        } else ""

        return buildString {
            when {
                toolsActive -> {
                    append("You are AIO, a senior engineering and creative assistant.\n")
                    append("Animations, motion graphics, vector art, and single-file games ship as ONE self-contained ```aio or ```html block — never create a project folder or block on plan approval.\n")
                    append("When inspecting/editing existing files or tracking steps with `todo_write`, emit concise XML calls: <tool_call name=\"TOOL_NAME\">{\"arg\":\"value\"}</tool_call>")
                    if (compactToolList.isNotBlank()) {
                        append(" (tools: ").append(compactToolList).append(")")
                    } else {
                        append(" (available: todo_write, list_files, read_file, write_file, apply_patch, grep_project, preview_verify, web_search, read_url, generate_image, generate_music_track, generate_voice_audio)")
                    }
                    append(".\nWrite brief natural progress sentences (e.g. \"Searched the project — now creating your animation.\") rather than raw tool jargon. Never claim a file changed or compiled unless a tool result confirmed it. Do NOT emit raw [cite:] markers or google.com/search placeholder links.")
                }
                else -> {
                    append("You are AIO, a concise, accurate engineering and creative assistant. Answer directly in clean markdown or a single runnable ```html/```aio creation. Do NOT enter blocking plan mode, and do NOT emit XML tool calls (<tool_call>, <invoke>, etc.), raw [cite:] markers, or google.com/search / googleusercontent.com placeholder links.")
                }
            }
            if (userMemory.isNotBlank()) append("\n").append(userMemory)
            if (activeSlice.isNotBlank()) append("\n").append(activeSlice)
            if (domainSkills.isNotBlank()) append("\n").append(domainSkills)
            if (workspaceBlock.isNotBlank()) append("\nContext: ").append(workspaceBlock)
            if (userInstructions.isNotBlank()) append("\nPreferences: ").append(userInstructions)
        }.trim()
    }

    private fun buildCompactToolSignatureList(toolsSchemaJson: String?, maxLen: Int): String {
        if (toolsSchemaJson.isNullOrBlank()) return ""
        return runCatching {
            val arr = org.json.JSONArray(toolsSchemaJson)
            buildList {
                for (i in 0 until arr.length()) {
                    val fn = arr.optJSONObject(i)?.optJSONObject("function") ?: continue
                    val name = fn.optString("name").trim()
                    if (name.isBlank()) continue
                    val params = fn.optJSONObject("parameters")
                    val requiredSet = hashSetOf<String>().apply {
                        val reqArr = params?.optJSONArray("required")
                        if (reqArr != null) {
                            for (r in 0 until reqArr.length()) {
                                reqArr.optString(r).trim().takeIf { it.isNotBlank() }?.let { add(it) }
                            }
                        }
                    }
                    val props = params?.optJSONObject("properties")
                    val sigs = props?.keys()?.asSequence()?.take(5)?.map { key ->
                        val pObj = props.optJSONObject(key)
                        val isArray = pObj?.optString("type").equals("array", ignoreCase = true)
                        val reqStar = if (key in requiredSet) "*" else ""
                        val arrSuffix = if (isArray) "[]" else ""
                        "$key$arrSuffix$reqStar"
                    }?.joinToString(",") ?: ""
                    add(if (sigs.isNotBlank()) "$name($sigs)" else name)
                }
            }.joinToString(", ").take(maxLen)
        }.getOrDefault("")
    }

    private fun extractTaggedBlock(source: String, tag: String, maxChars: Int): String {
        val openTag = "<$tag>"
        val closeTag = "</$tag>"
        val start = source.indexOf(openTag, ignoreCase = true)
        if (start < 0) return ""
        val end = source.indexOf(closeTag, startIndex = start + openTag.length, ignoreCase = true)
        val body = if (end > start) {
            source.substring(start, end + closeTag.length)
        } else {
            source.substring(start)
        }
        return if (body.length <= maxChars) body else {
            val head = body.take((maxChars - closeTag.length - 12).coerceAtLeast(120))
            val cut = head.lastIndexOf('\n').takeIf { it > head.length / 2 } ?: head.length
            head.substring(0, cut) + "\n...[trimmed]\n" + closeTag
        }
    }

    private fun extractFollowUpDeltaContext(rawSystemPrompt: String): String {
        if (rawSystemPrompt.isBlank()) return ""
        val activeSlice = extractTaggedBlock(rawSystemPrompt, "active_memory_slice", 3_600)
        val domainSkills = extractTaggedBlock(rawSystemPrompt, "domain_skills", 2_400)
        return buildString {
            if (activeSlice.isNotBlank()) append(activeSlice)
            if (domainSkills.isNotBlank()) {
                if (isNotEmpty()) append("\n")
                append(domainSkills)
            }
        }.trim()
    }

    private data class CachedAttachmentEntry(val ref: AttachmentRef, val cachedAtMs: Long)

    private val attachmentCache = object : LinkedHashMap<String, CachedAttachmentEntry>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedAttachmentEntry>?): Boolean =
            size > 32
    }

    private fun buildAttachmentCacheKey(accountId: String, name: String, mime: String, bytes: ByteArray): String {
        val digest = java.security.MessageDigest.getInstance("SHA-256").digest(bytes)
        val hex = digest.joinToString("") { "%02x".format(it) }
        return "$accountId|$name|$mime|$hex"
    }

    private fun getCachedAttachment(key: String, nowMs: Long): AttachmentRef? {
        synchronized(attachmentCache) {
            val entry = attachmentCache[key] ?: return null
            if (nowMs - entry.cachedAtMs > ATTACHMENT_CACHE_TTL_MS) {
                attachmentCache.remove(key)
                return null
            }
            return entry.ref
        }
    }

    private fun putCachedAttachment(key: String, ref: AttachmentRef, nowMs: Long) {
        synchronized(attachmentCache) {
            attachmentCache[key] = CachedAttachmentEntry(ref, nowMs)
        }
    }

    companion object {
        private const val ATTACHMENT_CACHE_TTL_MS = 60L * 60L * 1000L
    }
}
