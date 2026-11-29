package com.example.domain.model

enum class ModelPriceTier(val label: String) {
    FREE("Free"),
    PAID("Paid"),
    UNKNOWN("API Billed")
}

enum class ReasoningEffort(val apiValue: String, val label: String) {
    AUTO("", "Auto"),
    OFF("none", "Off"),
    LOW("low", "Low"),
    MEDIUM("medium", "Medium"),
    HIGH("high", "High")
}

data class AiModelOption(
    val id: String,
    val displayName: String = id,
    val priceTier: ModelPriceTier = ModelPriceTier.UNKNOWN,
    val priceLabel: String = "",
    val contextWindow: String = "",
    val supportsReasoning: Boolean = false,
    val supportsVision: Boolean = false,
    val supportsTools: Boolean = false
)

enum class AiProviderType(
    val displayName: String,
    val badge: String,
    val defaultBaseUrl: String,
    val keyHint: String,
    val accentColorHex: Long,
    val supportsPublicCatalog: Boolean = false
) {
    OPENROUTER(
        displayName = "OpenRouter",
        badge = "OR",
        defaultBaseUrl = "https://openrouter.ai/api/v1/chat/completions",
        keyHint = "sk-or-v1-...",
        accentColorHex = 0xFF6366F1,
        supportsPublicCatalog = true
    ),
    GEMINI(
        displayName = "Google Gemini",
        badge = "GEM",
        defaultBaseUrl = "https://generativelanguage.googleapis.com/v1beta",
        keyHint = "AIza...",
        accentColorHex = 0xFF4285F4
    ),
    GROQ(
        displayName = "Groq",
        badge = "GRQ",
        defaultBaseUrl = "https://api.groq.com/openai/v1/chat/completions",
        keyHint = "gsk_...",
        accentColorHex = 0xFFF55036
    ),
    MISTRAL(
        displayName = "Mistral AI",
        badge = "MST",
        defaultBaseUrl = "https://api.mistral.ai/v1/chat/completions",
        keyHint = "mistral-...",
        accentColorHex = 0xFFFF7000
    ),
    OPENAI(
        displayName = "OpenAI",
        badge = "OAI",
        defaultBaseUrl = "https://api.openai.com/v1/chat/completions",
        keyHint = "sk-proj-...",
        accentColorHex = 0xFF10A37F
    ),
    ANTHROPIC(
        displayName = "Anthropic Claude",
        badge = "ANT",
        defaultBaseUrl = "https://api.anthropic.com/v1/messages",
        keyHint = "sk-ant-...",
        accentColorHex = 0xFFD97757
    ),
    TOGETHER(
        displayName = "Together AI",
        badge = "TGR",
        defaultBaseUrl = "https://api.together.xyz/v1/chat/completions",
        keyHint = "tok_...",
        accentColorHex = 0xFF3B82F6,
        supportsPublicCatalog = true
    ),
    FIREWORKS(
        displayName = "Fireworks AI",
        badge = "FW",
        defaultBaseUrl = "https://api.fireworks.ai/inference/v1/chat/completions",
        keyHint = "fw_...",
        accentColorHex = 0xFF9333EA
    ),
    DEEPSEEK(
        displayName = "DeepSeek",
        badge = "DS",
        defaultBaseUrl = "https://api.deepseek.com/chat/completions",
        keyHint = "sk-...",
        accentColorHex = 0xFF4D6BFE
    ),
    XAI(
        displayName = "xAI Grok",
        badge = "XAI",
        defaultBaseUrl = "https://api.x.ai/v1/chat/completions",
        keyHint = "xai-...",
        accentColorHex = 0xFFE2E8F0
    ),
    PERPLEXITY(
        displayName = "Perplexity",
        badge = "PPLX",
        defaultBaseUrl = "https://api.perplexity.ai/chat/completions",
        keyHint = "pplx-...",
        accentColorHex = 0xFF20B2AA
    ),
    CUSTOM(
        displayName = "Custom OpenAI-Compat",
        badge = "URL",
        defaultBaseUrl = "https://your-host.example.com/v1/chat/completions",
        keyHint = "optional-or-bearer-token",
        accentColorHex = 0xFF949BA4,
        supportsPublicCatalog = true
    )
}
