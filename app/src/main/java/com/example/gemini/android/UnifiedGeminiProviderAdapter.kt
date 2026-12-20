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
            val hasHealthy = accounts.any {
                it.isHealthyForUse || it.state == WebAccountState.ACTIVE || webSessionVault.hasCookies(it.id)
            }
            if (hasHealthy) {
                val active = geminiClientFactory.activeWebAccountRef(prefs.activeWebAccountId)
                webSessionClient.setActiveAccount(active)
                val modelCount = webSessionClient.models().size.coerceAtLeast(4)
                return ProviderHealth(
                    providerId = ProviderId.GEMINI,
                    configured = true,
                    availableModelCount = modelCount,
                    statusMessage = "Web session · ${active.label} ready ($modelCount models)"
                )
            } else {
                return ProviderHealth(
                    providerId = ProviderId.GEMINI,
                    configured = false,
                    availableModelCount = 0,
                    statusMessage = "Connect a Google account in Settings -> Gemini connection"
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
                val active = geminiClientFactory.activeWebAccountRef(prefs.activeWebAccountId)
                if (active.id.isNotBlank()) {
                    webSessionClient.setActiveAccount(active)
                }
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
                        notes = if (info.isAlwaysAvailable) "Always available on your web session." else "Limited tier on your web session."
                    )
                }.sortedWith(
                    compareByDescending<CatalogModel> { it.id == "gemini-4-hydrogen" }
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
            clean == "gemini-4-hydrogen" || clean == "gemini-4" -> "gemini-4-hydrogen"
            clean == "gemini-2.5-flash" || clean == "2.5-flash" -> "gemini-2.5-flash"
            clean == "gemini-2.5-pro" || clean == "2.5-pro" -> "gemini-2.5-pro"
            clean == "gemini-3.0-pro" || clean == "3.0-pro" || clean == "gemini-3-pro" -> "gemini-3.0-pro"
            clean.contains("flash") || clean.contains("lite") || clean.contains("neon") -> "gemini-2.5-flash"
            clean.contains("pro") || clean.contains("argon") || clean.contains("carbon") || clean.contains("thinking") -> "gemini-3.0-pro"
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

        val activeAcct = geminiClientFactory.activeWebAccountRef(prefs.activeWebAccountId)
        if (activeAcct.id.isBlank() || !webSessionVault.hasCookies(activeAcct.id)) {
            send(
                NormalizedStreamEvent.Error(
                    message = "No connected Gemini account in web session mode. Connect an account in Settings -> Gemini connection.",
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

        // Only include prior context when seeding a new remote Gemini thread; linked threads already hold history server-side.
        val compositePrompt = buildString {
            if (binding == null) {
                if (request.systemPrompt.isNotBlank()) {
                    append("[System Instruction]\n").append(request.systemPrompt.trim()).append("\n\n")
                }
                val previousTurns = request.messages.dropLast(1)
                if (previousTurns.isNotEmpty()) {
                    append("[Previous Context]\n")
                    previousTurns.takeLast(12).forEach { turn ->
                        val roleLabel = if (turn.role == "assistant") "Assistant" else "User"
                        append("$roleLabel: ").append(turn.content.trim()).append("\n")
                    }
                    append("\n[Current Turn]\n")
                }
            }
            val lastMsg = request.messages.lastOrNull()?.content.orEmpty()
            append(lastMsg)
        }

        val sendReq = SendRequest(
            requestId = "req_${System.currentTimeMillis()}",
            prompt = compositePrompt,
            conversation = binding?.let {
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
                is GeminiEvent.Status -> Unit
                is GeminiEvent.TextDelta -> {
                    accumulatedText.append(event.delta)
                    send(NormalizedStreamEvent.Delta(textDelta = event.delta))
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
                    val resultText = buildString {
                        append(event.finalText.ifBlank { accumulatedText.toString() })
                        // If media items exist and are not already referenced in markdown, append them nicely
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
                            latencyMs = latency
                        )
                    )
                }
                is GeminiEvent.Error -> {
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
    }
}
