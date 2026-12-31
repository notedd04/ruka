package com.example.ai

import android.graphics.Bitmap

enum class ProviderId(
    val id: String,
    val displayName: String,
    val authDescription: String,
    val supportsDynamicDiscovery: Boolean,
    val supportsTextChat: Boolean = true
) {
    GEMINI("gemini", "Google Gemini", "Gemini Web Session, Firebase AI, or Personal API Key", true),
    POLLINATIONS("pollinations", "Pollinations", "Optional Flux image fallback (image-only)", false, supportsTextChat = false),
    OPENROUTER("openrouter", "OpenRouter", "Official OpenRouter API key for live discovery & inference", true),
    GROQ("groq", "Groq", "Fast free-tier inference API key (console.groq.com)", true),
    CEREBRAS("cerebras", "Cerebras", "Fast free-tier inference API key (cloud.cerebras.ai)", true),
    CLOUDFLARE("cloudflare", "Cloudflare AI", "Free daily neurons (ACCOUNT_ID:API_TOKEN)", true),
    DEEPSEEK("deepseek", "DeepSeek", "Official DeepSeek API Key", true),
    XAI("xai", "xAI (Grok)", "Official xAI API Key (separate from consumer plan)", true),
    ANTHROPIC("anthropic", "Anthropic (Claude)", "Official Anthropic API Key", true),
    OPENAI("openai", "OpenAI", "Official OpenAI API Key", true),
    CUSTOM("custom", "Custom Extension Provider", "Configured via Extension Registry", true)
}

enum class ModelCapability(val label: String) {
    TEXT("Text"),
    STREAMING("Streaming"),
    REASONING("Reasoning"),
    CODING("Coding"),
    FAST("Fast"),
    VISION("Vision"),
    VIDEO_UNDERSTANDING("Video Q&A"),
    SEARCH_GROUNDING("Web Search"),
    IMAGE_GEN("Image Gen"),
    IMAGE_EDIT("Image Edit"),
    VIDEO_GEN("Video Gen"),
    TTS("Text-to-Speech"),
    TRANSCRIPTION("Audio Transcribe"),
    MUSIC("Music Gen"),
    LIVE_VOICE("Live Voice")
}

data class CatalogModel(
    val id: String,
    val providerId: ProviderId,
    val displayName: String,
    val description: String,
    val contextLength: Int,
    val promptPricePerMillion: Double?,
    val completionPricePerMillion: Double?,
    val isFree: Boolean,
    val isAvailable: Boolean = true,
    val capabilities: Set<ModelCapability>,
    val providerBadge: String = providerId.displayName,
    val notes: String = "",
    val supportsTools: Boolean = true,
    val maxCompletionTokens: Int? = null
) {
    val pricingSummary: String
        get() = when {
            isFree -> "FREE ($0.00)"
            providerId == ProviderId.GEMINI && (promptPricePerMillion == null || promptPricePerMillion <= 0.0) -> "Tier / API quota"
            promptPricePerMillion == null || promptPricePerMillion < 0.0 -> "Usage-billed"
            else -> String.format(
                "$%.3f / $%.3f per 1M",
                promptPricePerMillion,
                (completionPricePerMillion ?: 0.0).coerceAtLeast(0.0)
            )
        }
}

data class GroundingCitation(
    val title: String,
    val url: String
)

data class ChatAttachment(
    val name: String,
    val mimeType: String,
    val bytes: ByteArray? = null,
    val bitmap: Bitmap? = null,
    val textSnippet: String? = null
)

data class ToolResultPart(
    val toolCallId: String,
    val name: String,
    val content: String,
    val isError: Boolean = false
)

data class ReasoningBlock(
    val type: String = "reasoning",
    val text: String = "",
    val signature: String? = null,
    val data: String? = null,
    val rawJson: String? = null
)

enum class ProviderErrorKind {
    NONE,
    RATE_LIMIT,
    AUTH_EXPIRED,
    PAYMENT_REQUIRED,
    CONTEXT_OVERFLOW,
    UNAVAILABLE,
    TIMEOUT,
    MODEL_NOT_FOUND,
    BAD_REQUEST,
    NETWORK,
    CANCELLED,
    UNKNOWN
}

data class ChatTurn(
    val role: String, // "user", "assistant", or "tool"
    val content: String,
    val toolCalls: List<StructuredToolCall> = emptyList(),
    val toolResults: List<ToolResultPart> = emptyList(),
    val reasoningBlocks: List<ReasoningBlock> = emptyList()
)

data class StructuredToolCall(
    val id: String = "",
    val name: String,
    val argumentsJson: String,
    val thoughtSignature: String? = null
)

data class NormalizedChatRequest(
    val model: CatalogModel,
    val messages: List<ChatTurn>,
    val systemPrompt: String = "",
    val attachments: List<ChatAttachment> = emptyList(),
    val enableSearchGrounding: Boolean = false,
    val enableHighThinking: Boolean = false,
    val allowPaidFallback: Boolean = false,
    val allowAutoFallback: Boolean = false,
    val taskIntent: String = "chat",
    val conversationId: String = "",
    val thinkingLevelOverride: String? = null,
    val temperature: Float? = null,
    val toolsSchemaJson: String? = null,
    val isExplicitPlanMode: Boolean = false,
    val forceDisableReasoning: Boolean = false,
    val maxOutputTokens: Int? = null
)

sealed interface NormalizedStreamEvent {
    data class Status(
        val phase: String,
        val message: String,
        val elapsedMs: Long = 0L
    ) : NormalizedStreamEvent

    data class Delta(
        val textDelta: String = "",
        val reasoningDelta: String = "",
        val fullTextSnapshot: String? = null
    ) : NormalizedStreamEvent

    data class Completed(
        val fullText: String,
        val reasoningTrace: String = "",
        val citations: List<GroundingCitation> = emptyList(),
        val searchEntryHtml: String? = null,
        val estimatedTokens: Int = 0,
        val toolCalls: List<StructuredToolCall> = emptyList(),
        val reasoningBlocks: List<ReasoningBlock> = emptyList(),
        val stopReason: String = "",
        val actualModelId: String = "",
        val providerId: String = "",
        val routePath: String = "",
        val thinkingLevelUsed: String = "",
        val statusCode: Int = 200,
        val promptTokens: Int = 0,
        val cachedTokens: Int = 0,
        val outputTokens: Int = 0,
        val latencyMs: Long = 0L,
        val mediaItems: List<com.example.gemini.protocol.GeminiMediaItem> = emptyList()
    ) : NormalizedStreamEvent

    data class Error(
        val message: String,
        val errorKind: ProviderErrorKind = ProviderErrorKind.UNKNOWN,
        val isRateLimit: Boolean = false,
        val isUnavailable: Boolean = false,
        val statusCode: Int = 0,
        val retryAfterMs: Long? = null,
        val sourceHeader: String = "",
        val routePath: String = "",
        val thinkingLevelUsed: String = "",
        val isTimeout: Boolean = false
    ) : NormalizedStreamEvent
}

data class RoutingDecision(
    val selectedModel: CatalogModel,
    val rationale: String,
    val taskCategory: String,
    val requiresPaidConfirmation: Boolean,
    val alternatives: List<CatalogModel>
)

data class ProviderHealth(
    val providerId: ProviderId,
    val configured: Boolean,
    val availableModelCount: Int,
    val statusMessage: String
)

object ProviderTelemetryUtils {
    fun hashAccountKey(rawSecret: String): String {
        val clean = rawSecret.trim().ifBlank { "default" }
        return runCatching {
            val digest = java.security.MessageDigest.getInstance("SHA-256")
                .digest(clean.toByteArray(Charsets.UTF_8))
            digest.take(6).joinToString("") { "%02x".format(it) }
        }.getOrDefault("default")
    }

    fun sanitizeHttpErrorBody(
        code: Int,
        rawBody: String,
        providerName: String,
        modelName: String = ""
    ): String {
        val trimmed = rawBody.trim()
        val extracted = runCatching {
            when {
                trimmed.startsWith("{") -> {
                    val obj = org.json.JSONObject(trimmed)
                    obj.optJSONObject("error")?.optString("message").orEmpty()
                        .ifBlank { obj.optString("message", "") }
                        .ifBlank { obj.optString("detail", "") }
                }
                trimmed.startsWith("[") -> {
                    val obj = org.json.JSONArray(trimmed).optJSONObject(0)
                    obj?.optJSONObject("error")?.optString("message").orEmpty()
                        .ifBlank { obj?.optString("message", "").orEmpty() }
                }
                else -> ""
            }
        }.getOrDefault("").ifBlank {
            if (trimmed.startsWith("<") || trimmed.contains("<html", ignoreCase = true) || trimmed.contains("<!doctype", ignoreCase = true)) {
                ""
            } else {
                trimmed.replace(Regex("\\s+"), " ")
            }
        }.take(180).trim()

        val subject = modelName.ifBlank { providerName }
        return when (code) {
            401, 403 -> "$providerName authentication rejected (HTTP $code). Check your API key or permissions."
            402 -> "$providerName billing/credits required (HTTP 402)."
            404 -> "$subject is unavailable or not found on $providerName (HTTP 404)."
            413 -> "Request payload too large for $subject (HTTP 413). Compacting history or attachments is needed."
            429 -> if (extracted.isNotBlank()) "$subject rate-limited (HTTP 429): $extracted" else "$subject rate-limited (HTTP 429)."
            in 500..599 -> "$providerName service temporarily unavailable (HTTP $code)."
            else -> if (extracted.isNotBlank()) "$providerName HTTP $code: $extracted" else "$providerName request failed (HTTP $code)."
        }
    }
}
