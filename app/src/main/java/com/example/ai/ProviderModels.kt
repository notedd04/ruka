package com.example.ai

import android.graphics.Bitmap

enum class ProviderId(
    val id: String,
    val displayName: String,
    val authDescription: String,
    val supportsDynamicDiscovery: Boolean
) {
    GEMINI("gemini", "Google Gemini", "Firebase App Check or Personal API Key", true),
    POLLINATIONS("pollinations", "Pollinations", "Keyless free text & Flux image gateway", true),
    OPENROUTER("openrouter", "OpenRouter", "Catalog keyless; API key for inference", true),
    GROQ("groq", "Groq", "Fast free-tier inference API key (console.groq.com)", true),
    CEREBRAS("cerebras", "Cerebras", "Fast free-tier inference API key (cloud.cerebras.ai)", true),
    CLOUDFLARE("cloudflare", "Cloudflare AI", "Free daily neurons (ACCOUNT_ID:API_TOKEN)", true),
    DEEPSEEK("deepseek", "DeepSeek", "Official DeepSeek API Key", true),
    XAI("xai", "xAI (Grok)", "Official xAI API Key (separate from consumer plan)", true),
    ANTHROPIC("anthropic", "Anthropic (Claude)", "Official Anthropic API Key", false),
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
    val notes: String = ""
) {
    val pricingSummary: String
        get() = when {
            isFree -> "FREE ($0.00)"
            promptPricePerMillion == null -> "Usage-billed"
            else -> String.format("$%.3f / $%.3f per 1M", promptPricePerMillion, completionPricePerMillion ?: 0.0)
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

data class ChatTurn(
    val role: String, // "user" or "assistant"
    val content: String
)

data class StructuredToolCall(
    val id: String = "",
    val name: String,
    val argumentsJson: String
)

data class NormalizedChatRequest(
    val model: CatalogModel,
    val messages: List<ChatTurn>,
    val systemPrompt: String = "",
    val attachments: List<ChatAttachment> = emptyList(),
    val enableSearchGrounding: Boolean = false,
    val enableHighThinking: Boolean = false,
    val allowPaidFallback: Boolean = false,
    val temperature: Float? = null,
    val toolsSchemaJson: String? = null
)

sealed interface NormalizedStreamEvent {
    data class Delta(
        val textDelta: String = "",
        val reasoningDelta: String = ""
    ) : NormalizedStreamEvent

    data class Completed(
        val fullText: String,
        val reasoningTrace: String = "",
        val citations: List<GroundingCitation> = emptyList(),
        val searchEntryHtml: String? = null,
        val estimatedTokens: Int = 0,
        val toolCalls: List<StructuredToolCall> = emptyList()
    ) : NormalizedStreamEvent

    data class Error(
        val message: String,
        val isRateLimit: Boolean = false,
        val isUnavailable: Boolean = false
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
