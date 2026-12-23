package com.example.gemini.android

import com.example.ai.CatalogModel
import com.example.ai.ChatTurn
import com.example.ai.GeminiFirebaseAdapter
import com.example.ai.ModelCapability
import com.example.ai.NormalizedChatRequest
import com.example.ai.NormalizedStreamEvent
import com.example.ai.ProviderId
import com.example.gemini.protocol.AccountRef
import com.example.gemini.protocol.ConversationHandle
import com.example.gemini.protocol.GeminiClient
import com.example.gemini.protocol.GeminiConnectionMode
import com.example.gemini.protocol.GeminiErrorCode
import com.example.gemini.protocol.GeminiEvent
import com.example.gemini.protocol.HealthReport
import com.example.gemini.protocol.ModelInfo
import com.example.gemini.protocol.SendRequest
import com.example.gemini.protocol.StreamPhase
import com.example.gemini.protocol.UsageSnapshot
import com.example.gemini.protocol.WebAccountState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/**
 * Unifies all three connection modes (Gemini API, Google account, Web session) behind the
 * pure-Kotlin [GeminiClient] contract (Spec §§5.0, 9). No mode silently switches to another.
 */
class GeminiClientFactory(
    private val webSessionClient: WebSessionGeminiClient,
    private val legacyGeminiAdapter: GeminiFirebaseAdapter,
    private val webSessionVault: WebSessionVault
) {
    fun clientFor(mode: GeminiConnectionMode): GeminiClient = when (mode) {
        GeminiConnectionMode.WEB_SESSION -> webSessionClient
        GeminiConnectionMode.GEMINI_API -> LegacyAdapterGeminiClient(
            adapter = legacyGeminiAdapter,
            mode = GeminiConnectionMode.GEMINI_API
        )
        GeminiConnectionMode.GOOGLE_ACCOUNT -> LegacyAdapterGeminiClient(
            adapter = legacyGeminiAdapter,
            mode = GeminiConnectionMode.GOOGLE_ACCOUNT
        )
    }

    fun activeWebAccountRef(preferredAccountId: String): AccountRef {
        val accounts = webSessionVault.listAccounts()
        val selected = accounts.firstOrNull { it.id == preferredAccountId }
            ?: accounts.firstOrNull { it.isHealthyForUse }
            ?: accounts.firstOrNull()
        return if (selected != null) {
            AccountRef(id = selected.id, label = selected.label, mode = GeminiConnectionMode.WEB_SESSION)
        } else {
            AccountRef(id = "", label = "Not connected", mode = GeminiConnectionMode.WEB_SESSION)
        }
    }
}

private class LegacyAdapterGeminiClient(
    private val adapter: GeminiFirebaseAdapter,
    private val mode: GeminiConnectionMode
) : GeminiClient {
    private var account = AccountRef(id = mode.id, label = mode.label, mode = mode)

    override suspend fun init(account: AccountRef) {
        this.account = account
    }

    override suspend fun health(): HealthReport {
        val h = adapter.checkHealth()
        val ok = h.configured && h.availableModelCount > 0
        return HealthReport(
            ok = ok,
            state = if (ok) WebAccountState.ACTIVE else WebAccountState.NEEDS_REAUTH,
            message = h.statusMessage.ifBlank {
                if (ok) "${mode.label} connected" else "Configure ${mode.label} in Settings"
            }
        )
    }

    override suspend fun models(): List<ModelInfo> =
        adapter.discoverModels(forceRefresh = false).getOrDefault(emptyList()).map { m ->
            ModelInfo(
                id = m.id,
                displayName = m.displayName,
                shortName = m.displayName.removePrefix("Gemini ").ifBlank { m.displayName },
                description = m.description
            )
        }

    override fun send(req: SendRequest): Flow<GeminiEvent> = flow {
        emit(GeminiEvent.Status(StreamPhase.CONNECTING, "Connecting via ${mode.label}…"))
        val fullText = StringBuilder()
        val fullThought = StringBuilder()
        val targetModelId = req.modelId.ifBlank { "gemini-2.5-flash" }
        val catalogModel = adapter.discoverModels(forceRefresh = false)
            .getOrDefault(emptyList())
            .firstOrNull { it.id == targetModelId }
            ?: CatalogModel(
                id = targetModelId,
                providerId = ProviderId.GEMINI,
                displayName = targetModelId,
                description = mode.label,
                contextLength = 1_000_000,
                promptPricePerMillion = null,
                completionPricePerMillion = null,
                isFree = true,
                capabilities = setOf(ModelCapability.TEXT, ModelCapability.STREAMING)
            )

        val chatReq = NormalizedChatRequest(
            model = catalogModel,
            messages = listOf(ChatTurn(role = "user", content = req.prompt)),
            systemPrompt = req.systemSeedOnNewChat.orEmpty(),
            enableHighThinking = false,
            allowAutoFallback = false
        )
        var lastError: String? = null
        adapter.streamChat(chatReq).collect { ev ->
            when (ev) {
                is NormalizedStreamEvent.Delta -> {
                    if (ev.reasoningDelta.isNotEmpty()) {
                        fullThought.append(ev.reasoningDelta)
                        emit(GeminiEvent.Thought(ev.reasoningDelta, fullThought.toString()))
                    }
                    if (ev.textDelta.isNotEmpty()) {
                        fullText.append(ev.textDelta)
                        emit(GeminiEvent.TextDelta(ev.textDelta, fullText.toString()))
                    }
                }
                is NormalizedStreamEvent.Error -> {
                    lastError = ev.message
                    val code = when {
                        ev.statusCode == 401 || ev.statusCode == 403 -> GeminiErrorCode.AUTH_EXPIRED
                        ev.isRateLimit || ev.statusCode == 429 -> GeminiErrorCode.RATE_LIMITED
                        ev.isUnavailable || ev.statusCode in 500..599 -> GeminiErrorCode.BUSY
                        else -> GeminiErrorCode.NETWORK
                    }
                    emit(GeminiEvent.Error(code, ev.message))
                }
                is NormalizedStreamEvent.Status -> {
                    if (ev.message.isNotBlank()) {
                        emit(GeminiEvent.Status(StreamPhase.GENERATING, ev.message))
                    }
                }
                is NormalizedStreamEvent.Completed -> {
                    val outText = ev.fullText.ifBlank { fullText.toString() }
                    val outThought = ev.reasoningTrace.ifBlank { fullThought.toString() }
                    emit(
                        GeminiEvent.Done(
                            finalText = outText,
                            fullThought = outThought,
                            handle = req.conversation ?: ConversationHandle(),
                            modelUsed = ev.actualModelId.takeIf { it.isNotBlank() } ?: targetModelId
                        )
                    )
                }
            }
        }
        if (lastError == null && fullText.isEmpty()) {
            emit(GeminiEvent.Error(GeminiErrorCode.EMPTY_RESPONSE, "Empty response returned."))
        }
    }

    override suspend fun usage(): UsageSnapshot? = null

    override fun close() = Unit
}
