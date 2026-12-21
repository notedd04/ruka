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
                val rawModels = webSessionClient.models()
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

        // Prepare attachments for web upload if present
        val uploadedRefs = mutableListOf<AttachmentRef>()
        for (att in request.attachments) {
            val bytes = att.bytes ?: att.bitmap?.let { bmp ->
                val stream = ByteArrayOutputStream()
                bmp.compress(Bitmap.CompressFormat.PNG, 95, stream)
                stream.toByteArray()
            }
            if (bytes != null && bytes.isNotEmpty()) {
                val ref = webSessionClient.uploadFileForChat(
                    fileName = att.name.ifBlank { "attachment.png" },
                    mimeType = att.mimeType.ifBlank { "image/png" },
                    bytes = bytes,
                    accountId = activeAcct.id
                )
                if (ref != null) uploadedRefs.add(ref)
            }
        }

        val binding = if (request.taskIntent.isNotBlank() && request.taskIntent.startsWith("conv_")) {
            syncCoordinator?.getBinding(request.taskIntent, activeAcct.id)
        } else null

        // Build a Gemini-Web-friendly prompt: avoid raw XML tool schemas & verbose boilerplate that cause
        // consumer web Gemini to stall, refuse, or emit empty/interrupted replies during planning.
        fun buildPrompt(useBinding: Boolean): String = buildString {
            val lastMsg = request.messages.lastOrNull()?.content.orEmpty().trim()
            val isPlanPrompt = request.isExplicitPlanMode
            val toolsActive = !request.toolsSchemaJson.isNullOrBlank() && !isPlanPrompt
            if (!useBinding) {
                val adaptedSystem = adaptSystemPromptForWebSession(
                    rawSystemPrompt = request.systemPrompt,
                    isPlanMode = isPlanPrompt,
                    toolsActive = toolsActive
                )
                if (adaptedSystem.isNotBlank()) {
                    append(adaptedSystem).append("\n\n")
                }
                val previousTurns = request.messages.dropLast(1)
                if (previousTurns.isNotEmpty()) {
                    append("Recent conversation context:\n")
                    previousTurns.takeLast(8).forEach { turn ->
                        val roleLabel = if (turn.role == "assistant") "Assistant" else "User"
                        append(roleLabel).append(": ").append(turn.content.trim().take(6_000)).append("\n")
                    }
                    append("\n")
                }
            } else if (isPlanPrompt) {
                append("Create a concise, actionable plan wrapped in <aio_plan title=\"Short Title\">...</aio_plan> tailored specifically to the user's request before writing code. Do not include raw Google search URLs or [cite:] markers.\n\n")
            } else if (toolsActive) {
                append("Follow-up note: When you need to inspect, edit, or verify Dusk workspace files, emit <tool_call name=\"TOOL_NAME\">{\"arg\":\"val\"}</tool_call> directly (e.g. read_file, write_file, apply_patch, list_files, grep_project, shell, dusk_check, dusk_build_apk). Otherwise answer cleanly in markdown without raw [cite:] tags or google.com/search links.\n\n")
            } else {
                append("Follow-up note: Answer directly in clean markdown or runnable code. Do NOT emit XML tool calls, raw [cite:] tags, or googleusercontent/google.com/search links.\n\n")
            }
            append(lastMsg)
        }

        suspend fun runAttempt(activeBinding: RemoteChatBindingEntity?): Boolean {
            var gotDone = false
            var gotText = false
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
                localConversationId = request.taskIntent,
                modelId = effectiveModelId,
                attachments = uploadedRefs
            )

            webSessionClient.send(sendReq).collect { event ->
                when (event) {
                    is GeminiEvent.Status -> {
                        // Heartbeat keeps the ViewModel stall watchdog alive while queued/connecting/retrying
                        send(NormalizedStreamEvent.Delta())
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
                        val playableUrl = localMediaProxy.registerPlayableUrl(activeAcct.id, event.item)
                        val proxiedItem = event.item.copy(url = playableUrl)
                        mediaItems.add(proxiedItem)
                    }
                    is GeminiEvent.ConversationUpdated -> {
                        finalHandle = event.handle
                        if (request.taskIntent.isNotBlank() && request.taskIntent.startsWith("conv_") && event.handle.conversationId.isNotBlank()) {
                            syncCoordinator?.updateBinding(
                                localConversationId = request.taskIntent,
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
                        finalHandle = event.handle
                        if (request.taskIntent.isNotBlank() && request.taskIntent.startsWith("conv_") && event.handle.conversationId.isNotBlank()) {
                            syncCoordinator?.updateBinding(
                                localConversationId = request.taskIntent,
                                accountId = activeAcct.id,
                                remoteConversationId = event.handle.conversationId,
                                lastResponseId = event.handle.responseId,
                                lastChoiceId = event.handle.choiceId,
                                remoteTitle = event.handle.remoteTitle
                            )
                        }
                        val latency = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
                        val baseText = GeminiTextSanitizer.sanitizeFinalText(
                            event.finalText.ifBlank { accumulatedText.toString() }
                        )
                        val resultText = buildString {
                            append(baseText)
                            mediaItems.forEach { media ->
                                if (!contains(media.url)) {
                                    append("\n\n")
                                    when (media.kind) {
                                        GeminiMediaKind.IMAGE -> append("![${media.title.ifBlank { "Generated Image" }}](${media.url})")
                                        GeminiMediaKind.MUSIC -> append("[Music: ${media.title.ifBlank { "Track" }}](${media.url})")
                                        GeminiMediaKind.VOICEOVER -> append("[Audio: ${media.title.ifBlank { "Voiceover" }}](${media.url})")
                                        GeminiMediaKind.PODCAST -> append("[Podcast: ${media.title.ifBlank { "Episode" }}](${media.url})")
                                        GeminiMediaKind.AUDIO -> append("[Audio: ${media.title.ifBlank { "Recording" }}](${media.url})")
                                        GeminiMediaKind.VIDEO -> append("[Video: ${media.title.ifBlank { "Clip" }}](${media.url})")
                                    }
                                }
                            }
                        }
                        send(
                            NormalizedStreamEvent.Completed(
                                fullText = resultText,
                                reasoningTrace = event.fullThought.ifBlank { reasoningTrace.toString() },
                                actualModelId = event.modelUsed.ifBlank { effectiveModelId },
                                providerId = ProviderId.GEMINI.id,
                                routePath = "web_session",
                                statusCode = 200,
                                latencyMs = latency,
                                mediaItems = mediaItems.toList()
                            )
                        )
                    }
                    is GeminiEvent.Error -> {
                        val canRetryFresh = activeBinding != null && !gotText &&
                            (event.code == GeminiErrorCode.EMPTY_RESPONSE || event.code == GeminiErrorCode.PROTOCOL_CHANGED)
                        if (canRetryFresh) {
                            retriedAsFreshNeeded = true
                            return@collect
                        }
                        val isRateLimit = event.code == GeminiErrorCode.RATE_LIMITED
                        val isAuth = event.code == GeminiErrorCode.AUTH_EXPIRED
                        val isBusy = event.code == GeminiErrorCode.BUSY
                        val status = when {
                            isRateLimit -> 429
                            isAuth -> 401
                            isBusy -> 503
                            else -> 500
                        }
                        send(
                            NormalizedStreamEvent.Error(
                                message = event.message,
                                isRateLimit = isRateLimit,
                                isUnavailable = isBusy,
                                statusCode = status,
                                retryAfterMs = event.retryAfterSeconds?.let { it * 1000L }
                            )
                        )
                    }
                    is GeminiEvent.Cancelled -> {
                        send(
                            NormalizedStreamEvent.Error(
                                message = "Turn was cancelled.",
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
            Log.w(TAG, "Linked Gemini Web thread returned empty/protocol frame; retrying once on fresh handle.")
            accumulatedText.setLength(0)
            reasoningTrace.setLength(0)
            mediaItems.clear()
            send(NormalizedStreamEvent.Delta(fullTextSnapshot = ""))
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
        toolsActive: Boolean = false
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

        return buildString {
            when {
                isPlanMode -> {
                    append("You are AIO, a senior software architect. Create a concise, actionable plan tailored to the user's request before writing code.\n")
                    append("Wrap the plan inside ONE <aio_plan title=\"Concise Plan Title\">...</aio_plan> block with real steps and verification checks. Avoid boilerplate or unnecessary open questions.\n")
                    append("Do NOT write full application code yet, do NOT emit JSON/XML tool calls, and do NOT emit raw Google search URLs or [cite:] markers.")
                }
                toolsActive -> {
                    append("You are AIO, a senior engineering and creative assistant with live Dusk workspace tools.\n")
                    append("To read, edit, run, or verify project files, emit concise XML calls: <tool_call name=\"TOOL_NAME\">{\"arg\":\"value\"}</tool_call> (available: list_files, read_file, grep_project, write_file, write_files_batch, apply_patch, dusk_scaffold, shell, dusk_check, preview_verify, dusk_build_apk, web_search, read_url, plan_create, plan_update, plan_show, generate_image, generate_music_track, generate_voice_audio).\n")
                    append("Never claim a file changed or compiled unless a tool result confirmed it. Do NOT emit raw [cite:] markers or google.com/search placeholder links.")
                }
                else -> {
                    append("You are AIO, a concise, accurate engineering and creative assistant. Answer directly in clean markdown or runnable code. Do NOT enter planning blueprint mode unless asked, and do NOT emit XML tool calls (<tool_call>, <invoke>, etc.), raw [cite:] markers, or google.com/search / googleusercontent.com placeholder links.")
                }
            }
            if (userMemory.isNotBlank()) {
                append("\n").append(userMemory)
            }
            if (workspaceBlock.isNotBlank()) {
                append("\nContext: ").append(workspaceBlock)
            }
            if (userInstructions.isNotBlank()) {
                append("\nPreferences: ").append(userInstructions)
            }
        }.trim()
    }
}
