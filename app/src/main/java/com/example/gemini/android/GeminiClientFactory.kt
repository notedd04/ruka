package com.example.gemini.android

import com.example.ai.AiMessage
import com.example.ai.ChatRequest
import com.example.ai.GeminiFirebaseAdapter
import com.example.ai.StreamChunk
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

    suspend fun activeWebAccountRef(preferredAccountId: String): AccountRef {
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
        val hasConn = adapter.hasConnection()
        return HealthReport(
            ok = hasConn,
            state = if (hasConn) WebAccountState.ACTIVE else WebAccountState.NEEDS_REAUTH,
            message = if (hasConn) "${mode.label} connected" else "Configure ${mode.label} in Settings"
        )
    }

    override suspend fun models(): List<ModelInfo> =
        adapter.fetchModels().getOrDefault(emptyList()).map { m ->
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
        val chatReq = ChatRequest(
            modelId = req.modelId.ifBlank { "gemini-4-hydrogen" },
            messages = listOf(AiMessage(role = "user", text = req.prompt))
        )
        var lastError: String? = null
        adapter.streamChat(chatReq).collect { chunk ->
            when (chunk) {
                is StreamChunk.TextDelta -> {
                    fullText.append(chunk.text)
                    emit(GeminiEvent.TextDelta(chunk.text, fullText.toString()))
                }
                is StreamChunk.ReasoningDelta -> {
                    fullThought.append(chunk.text)
                    emit(GeminiEvent.Thought(chunk.text, fullThought.toString()))
                }
                is StreamChunk.Error -> {
                    lastError = chunk.message
                    val code = when (chunk.statusCode) {
                        401, 403 -> GeminiErrorCode.AUTH_EXPIRED
                        429 -> GeminiErrorCode.RATE_LIMITED
                        in 500..599 -> GeminiErrorCode.BUSY
                        else -> GeminiErrorCode.NETWORK
                    }
                    emit(GeminiEvent.Error(code, chunk.message))
                }
                is StreamChunk.Done -> {
                    emit(
                        GeminiEvent.Done(
                            finalText = fullText.toString(),
                            fullThought = fullThought.toString(),
                            handle = req.conversation ?: ConversationHandle(),
                            modelUsed = chunk.actualModelId?.takeIf { it.isNotBlank() } ?: chatReq.modelId
                        )
                    )
                }
                else -> Unit
            }
        }
        if (lastError == null && fullText.isEmpty()) {
            emit(GeminiEvent.Error(GeminiErrorCode.EMPTY_RESPONSE, "Empty response returned."))
        }
    }

    override suspend fun usage(): UsageSnapshot? = null

    override fun close() = Unit
}
