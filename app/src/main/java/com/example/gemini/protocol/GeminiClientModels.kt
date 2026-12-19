package com.example.gemini.protocol

import kotlinx.coroutines.flow.Flow

/**
 * Pure-Kotlin contract for AIO's swappable Gemini client (Spec v2 Section 9).
 * Zero Android imports so protocol parsing and error handling stay unit-testable on the JVM.
 */
interface GeminiClient {
    suspend fun init(account: AccountRef)
    suspend fun health(): HealthReport
    suspend fun models(): List<ModelInfo>
    fun send(req: SendRequest): Flow<GeminiEvent>
    suspend fun usage(): UsageSnapshot?
    fun close()
}

enum class GeminiAccountState {
    ACTIVE,
    LIMITED,
    EXPIRED,
    NEEDS_REAUTH,
    DISABLED
}

enum class GeminiErrorCode {
    AUTH_EXPIRED,
    TOKEN_STALE,
    RATE_LIMITED,
    BUSY,
    NETWORK,
    CONSENT_OR_REGION,
    PROTOCOL_CHANGED,
    CAPABILITY_UNAVAILABLE,
    CANCELLED
}

enum class TurnPhase(val label: String) {
    QUEUED("Queued"),
    CONNECTING("Connecting"),
    GENERATING("Gemini is generating"),
    FINISHING("Finishing")
}

data class AccountRef(
    val id: String,
    val label: String,
    val state: GeminiAccountState = GeminiAccountState.ACTIVE
)

data class UsageSnapshot(
    val currentPercent: Int? = null,
    val currentResetsAt: String? = null,
    val weeklyPercent: Int? = null,
    val weeklyResetsAt: String? = null,
    val readAtEpochMs: Long = System.currentTimeMillis(),
    val isEstimated: Boolean = false
)

data class AccountCapabilities(
    val image: Boolean = true,
    val audio: Boolean = false,
    val music: Boolean = false,
    val podcast: Boolean = false,
    val video: Boolean = false,
    val extensions: Boolean = false
)

data class ModelInfo(
    val id: String,
    val displayName: String,
    val headerValue: String = "",
    val supportsThinking: Boolean = false,
    val supportsImage: Boolean = true,
    val supportsAudio: Boolean = false,
    val isLimitedTier: Boolean = false
)

data class HealthReport(
    val healthy: Boolean,
    val accountId: String,
    val latencyMs: Long = 0L,
    val errorCode: GeminiErrorCode? = null,
    val message: String = "",
    val usage: UsageSnapshot? = null
)

data class RemoteChatIds(
    val conversationId: String = "",
    val responseId: String = "",
    val candidateId: String = ""
)

data class SendRequest(
    val requestId: String,
    val accountId: String,
    val prompt: String,
    val modelId: String = "",
    val modelHeaderValue: String = "",
    val remoteIds: RemoteChatIds = RemoteChatIds(),
    val attachmentLabels: List<String> = emptyList(),
    val localThreadId: String = ""
)

data class GeminiMediaItem(
    val url: String,
    val mimeType: String,
    val title: String = "",
    val coverArtUrl: String? = null,
    val isGenerated: Boolean = true,
    val mediaKind: String = "image" // image, audio, music, podcast, video
)

sealed interface GeminiEvent {
    data class Status(val phase: TurnPhase, val detail: String = "") : GeminiEvent
    data class TextDelta(val delta: String, val fullText: String) : GeminiEvent
    data class Thought(val text: String) : GeminiEvent
    data class Image(val item: GeminiMediaItem) : GeminiEvent
    data class Audio(val item: GeminiMediaItem) : GeminiEvent
    data class Done(
        val fullText: String,
        val thoughtText: String,
        val remoteIds: RemoteChatIds,
        val answeredModelId: String = "",
        val rawFramesCount: Int = 0,
        val media: List<GeminiMediaItem> = emptyList()
    ) : GeminiEvent
    data class Error(
        val code: GeminiErrorCode,
        val message: String,
        val httpStatus: Int? = null,
        val retryAfterSeconds: Long? = null,
        val recoverable: Boolean = true
    ) : GeminiEvent
    data object Cancelled : GeminiEvent
}

data class BootstrapTokens(
    val snlm0e: String,
    val buildLabel: String,
    val fSid: String,
    val discoveredModels: List<ModelInfo> = emptyList()
)

data class ParsedFrameResult(
    val text: String = "",
    val thought: String = "",
    val remoteIds: RemoteChatIds = RemoteChatIds(),
    val media: List<GeminiMediaItem> = emptyList(),
    val errorCode: GeminiErrorCode? = null,
    val errorMessage: String = "",
    val isVideoPlanGated: Boolean = false
)
