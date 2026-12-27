package com.example.gemini.protocol

import kotlinx.coroutines.flow.Flow

enum class GeminiConnectionMode(val id: String, val label: String) {
    GEMINI_API("gemini_api", "Gemini API"),
    GOOGLE_ACCOUNT("google_account", "Google account"),
    WEB_SESSION("web_session", "Web session");

    companion object {
        fun fromId(raw: String?): GeminiConnectionMode =
            entries.firstOrNull { it.id.equals(raw?.trim(), ignoreCase = true) || it.name.equals(raw?.trim(), ignoreCase = true) }
                ?: WEB_SESSION
    }
}

enum class RateLimitSwitchPolicy(val id: String, val label: String) {
    ASK_ME("ask_me", "Ask me"),
    AUTO_SWITCH("auto_switch", "Auto-switch to next healthy account"),
    WAIT_FOR_RESET("wait_for_reset", "Wait for reset");

    companion object {
        fun fromId(raw: String?): RateLimitSwitchPolicy =
            entries.firstOrNull { it.id.equals(raw?.trim(), ignoreCase = true) || it.name.equals(raw?.trim(), ignoreCase = true) }
                ?: ASK_ME
    }
}

enum class MediaDeliveryPreference(val id: String, val label: String) {
    STREAM_FIRST("stream_first", "Stream first, save on tap"),
    STREAM_AND_CACHE("stream_cache", "Stream + small cache");

    companion object {
        fun fromId(raw: String?): MediaDeliveryPreference =
            entries.firstOrNull { it.id.equals(raw?.trim(), ignoreCase = true) || it.name.equals(raw?.trim(), ignoreCase = true) }
                ?: STREAM_FIRST
    }
}

enum class WebAccountState {
    ACTIVE,
    LIMITED,
    EXPIRED,
    NEEDS_REAUTH,
    DISABLED
}

enum class GeminiCapability {
    TEXT,
    STREAMING,
    THINKING,
    VISION,
    IMAGE_GEN,
    IMAGE_EDIT,
    VOICEOVER,
    PODCAST,
    MUSIC,
    AUDIO,
    VIDEO,
    EXTENSIONS,
    SKILLS,
    NOTEBOOKS
}

enum class GeminiMediaKind {
    IMAGE,
    VOICEOVER,
    PODCAST,
    MUSIC,
    AUDIO,
    VIDEO
}

enum class StreamPhase(val label: String) {
    QUEUED("Queued"),
    CONNECTING("Connecting"),
    GENERATING("Gemini is generating"),
    FINISHING("Finishing")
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
    EMPTY_RESPONSE,
    CANCELLED
}

data class BootstrapTokens(
    val snlm0e: String,
    val buildLabel: String,
    val sessionId: String,
    val fetchedAtMillis: Long
)

data class AccountRef(
    val id: String,
    val label: String,
    val mode: GeminiConnectionMode = GeminiConnectionMode.WEB_SESSION,
    val cookieHeader: String = "",
    val psid: String = "",
    val psidts: String = "",
    val apiKey: String = ""
)

data class TierUsageSnapshot(
    val tierId: String,
    val currentPercent: Int? = null,
    val currentResetAt: String? = null,
    val isAlwaysAvailable: Boolean = false
)

data class UsageSnapshot(
    val currentPercent: Int? = null,
    val currentResetAt: String? = null,
    val currentResetAtMillis: Long? = null,
    val weeklyPercent: Int? = null,
    val weeklyResetAt: String? = null,
    val readAtMillis: Long? = null,
    val isEstimated: Boolean = false,
    val tierQuotas: Map<String, TierUsageSnapshot> = emptyMap()
)

data class ModelInfo(
    val id: String,
    val displayName: String,
    val shortName: String = displayName,
    val description: String = "",
    val headerSpecJson: String = "",
    val capabilities: Set<GeminiCapability> = setOf(GeminiCapability.TEXT, GeminiCapability.STREAMING),
    val isAlwaysAvailable: Boolean = false,
    val isLimitedTier: Boolean = false,
    val discoveredAtMillis: Long = 0L
)

data class HealthReport(
    val ok: Boolean,
    val state: WebAccountState,
    val message: String,
    val latencyMs: Long = 0L,
    val errorCode: GeminiErrorCode? = null,
    val bootstrapTokens: BootstrapTokens? = null
)

data class ConversationHandle(
    val conversationId: String = "",
    val responseId: String = "",
    val choiceId: String = "",
    val remoteTitle: String = ""
) {
    fun isBound(): Boolean = conversationId.isNotBlank()
}

data class AttachmentRef(
    val id: String,
    val mimeType: String,
    val fileName: String,
    val remoteResourceId: String = "",
    val byteSize: Long = 0L,
    val sha256: String = ""
)

data class GeminiMediaItem(
    val id: String,
    val kind: GeminiMediaKind,
    val url: String,
    val title: String = "",
    val mimeType: String = "",
    val coverArtUrl: String = "",
    val altText: String = "",
    val expiresAtMillis: Long = 0L,
    val capabilityGatedMessage: String? = null
)

data class SendRequest(
    val requestId: String,
    val prompt: String,
    val conversation: ConversationHandle? = null,
    val localConversationId: String = "",
    val modelId: String = "",
    val attachments: List<AttachmentRef> = emptyList(),
    val isRegenerate: Boolean = false,
    val branchFromResponseId: String? = null,
    val compactTaskContext: String? = null,
    val systemSeedOnNewChat: String? = null,
    val accountId: String = ""
)

sealed interface GeminiEvent {
    data class Status(val phase: StreamPhase, val message: String, val elapsedMs: Long = 0L) : GeminiEvent
    data class TextDelta(val delta: String, val fullTextSoFar: String) : GeminiEvent
    data class Thought(val delta: String, val fullThoughtSoFar: String) : GeminiEvent
    data class Media(val item: GeminiMediaItem) : GeminiEvent
    data class ConversationUpdated(val handle: ConversationHandle) : GeminiEvent
    data class UsageUpdated(val snapshot: UsageSnapshot) : GeminiEvent
    data class Done(
        val finalText: String,
        val fullThought: String = "",
        val handle: ConversationHandle,
        val modelUsed: String,
        val media: List<GeminiMediaItem> = emptyList()
    ) : GeminiEvent
    data class Error(
        val code: GeminiErrorCode,
        val message: String,
        val retryAfterSeconds: Int? = null,
        val redactedSample: String? = null,
        val isTimeout: Boolean = false
    ) : GeminiEvent
    data object Cancelled : GeminiEvent
}

data class RemoteChatSummary(
    val conversationId: String,
    val title: String,
    val updatedAtMillis: Long = 0L,
    val lastSnippet: String = ""
)

data class RemoteChatTurn(
    val isUser: Boolean,
    val text: String,
    val responseId: String = "",
    val choiceId: String = "",
    val mediaItems: List<GeminiMediaItem> = emptyList()
)

data class RemoteSkillSummary(
    val id: String,
    val name: String,
    val description: String = "",
    val slashCommand: String = ""
)

data class RemoteNotebookSummary(
    val id: String,
    val title: String,
    val sourceCount: Int = 0
)

data class ConnectedAppStatus(
    val id: String,
    val name: String,
    val category: String,
    val connected: Boolean,
    val detail: String = ""
)

data class ScheduledTaskSummary(
    val id: String,
    val title: String,
    val scheduleText: String = "",
    val enabled: Boolean = true
)

data class LibraryMediaSummary(
    val id: String,
    val kind: GeminiMediaKind,
    val title: String,
    val url: String,
    val coverArtUrl: String = ""
)

interface GeminiClient {
    suspend fun init(account: AccountRef)
    suspend fun health(): HealthReport
    suspend fun models(): List<ModelInfo>
    fun send(req: SendRequest): Flow<GeminiEvent>
    suspend fun usage(): UsageSnapshot?
    fun close()
}
