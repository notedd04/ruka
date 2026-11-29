package com.example.data.network

import com.example.domain.model.AiModelOption
import com.example.domain.model.AiProviderType
import com.example.domain.model.ModelPriceTier

/**
 * Provider-independent rules for keeping non-chat models out of text chat,
 * selecting reliable default models, and translating provider errors clearly.
 */
object ChatModelCompatibilityPolicy {
    private val audioOnlyMarkers = listOf(
        "whisper-", "distil-whisper", "canopylabs/orpheus", "orpheus-v",
        "tts-", "text-to-speech", "speech-to-text", "transcribe-", "audio-preview",
        "gpt-audio", "gpt-4o-audio", "gpt-4o-realtime", "realtime-preview",
        "native-audio", "gemini-live", "flash-live"
    )

    private val nonTextChatMarkers = listOf(
        "embedding", "text-embedding", "gemini-embedding",
        "imagen-", "veo-", "lyria-", "nano-banana", "dall-e", "gpt-image",
        "image-generation", "-image-preview", "-flash-image", "-pro-image",
        "sora-", "rerank", "omni-moderation", "moderation-",
        "deep-research", "computer-use", "robotics",
        "llama-guard", "prompt-guard", "shieldgemma"
    )

    fun isTextChatModel(modelId: String): Boolean {
        val model = modelId.trim().lowercase()
        if (model.isBlank()) return false
        val shortName = model.substringAfterLast('/')
        if (shortName == "aqa" || shortName.startsWith("aqa-")) return false
        if (audioOnlyMarkers.any(model::contains)) return false
        if (nonTextChatMarkers.any(model::contains)) return false
        return true
    }

    fun pickPreferredDefaultModel(
        provider: AiProviderType,
        models: List<AiModelOption>
    ): AiModelOption? {
        val eligible = models.filter { isTextChatModel(it.id) }
        if (eligible.isEmpty()) return null
        return eligible.maxByOrNull { modelPreferenceScore(provider, it) }
    }

    fun sortCatalogModels(
        provider: AiProviderType,
        models: List<AiModelOption>
    ): List<AiModelOption> {
        return models.sortedWith(
            compareBy<AiModelOption> {
                when (it.priceTier) {
                    ModelPriceTier.FREE -> 0
                    ModelPriceTier.UNKNOWN -> 1
                    ModelPriceTier.PAID -> 2
                }
            }.thenByDescending { modelPreferenceScore(provider, it) }
                .thenBy { it.displayName.lowercase() }
        )
    }

    fun modelPreferenceScore(provider: AiProviderType, model: AiModelOption): Int {
        val id = model.id.trim().lowercase()
        val short = id.substringAfterLast('/')
        var score = when (model.priceTier) {
            ModelPriceTier.FREE -> 300
            ModelPriceTier.UNKNOWN -> 100
            ModelPriceTier.PAID -> 0
        }

        if ("-exp" in short || "experimental" in short) score -= 35
        if ("preview" in short) score -= 15
        if ("-lite" in short) score -= 25
        if ("1.0" in short || "1.5" in short) score -= 250

        when (provider) {
            AiProviderType.GEMINI -> {
                score += when {
                    short == "gemini-2.5-flash" -> 500
                    short.startsWith("gemini-2.5-flash") && "-lite" !in short -> 460
                    short == "gemini-2.5-pro" -> 440
                    short.startsWith("gemini-2.5-pro") -> 410
                    short == "gemini-2.0-flash" -> 390
                    short == "gemini-flash-latest" -> 380
                    short.startsWith("gemini-3") && "flash" in short -> 370
                    short.startsWith("gemini-3") -> 350
                    short.startsWith("gemini-2.5") -> 340
                    short.startsWith("gemini-2.0-flash") -> 320
                    short.startsWith("gemini-") -> 220
                    short.startsWith("gemma-") -> 80
                    else -> 120
                }
            }
            AiProviderType.OPENAI -> {
                score += when {
                    short.startsWith("gpt-4o-mini") -> 420
                    short.startsWith("gpt-4.1-mini") -> 410
                    short.startsWith("gpt-4o") -> 400
                    short.startsWith("gpt-4.1") -> 390
                    short.startsWith("gpt-5-mini") -> 380
                    short.startsWith("gpt-5") -> 360
                    short.startsWith("gpt-3.5") -> 50
                    else -> 150
                }
            }
            AiProviderType.ANTHROPIC -> {
                score += when {
                    "sonnet-4" in short -> 450
                    "3-7-sonnet" in short || "3-5-sonnet" in short -> 420
                    "haiku" in short -> 360
                    "opus" in short -> 340
                    else -> 180
                }
            }
            AiProviderType.DEEPSEEK -> {
                score += when {
                    short == "deepseek-chat" -> 450
                    "reasoner" in short -> 350
                    else -> 180
                }
            }
            AiProviderType.GROQ, AiProviderType.OPENROUTER, AiProviderType.TOGETHER, AiProviderType.FIREWORKS -> {
                score += when {
                    "llama-3.3-70b" in short -> 260
                    "gemini-2.5-flash" in short || "gemini-2.0-flash" in short -> 250
                    "qwen" in short && ("72b" in short || "32b" in short || "235b" in short) -> 240
                    "deepseek-chat" in short || "deepseek-v3" in short -> 235
                    "gpt-4o" in short || "claude" in short -> 220
                    "mistral" in short || "llama-3.1" in short -> 190
                    else -> 90
                }
            }
            else -> Unit
        }
        return score
    }

    fun isFailureExplanation(text: String): Boolean {
        val normalized = text.trim()
        if (normalized.isBlank()) return false
        return "I haven't run any action for" in normalized ||
            "The technical detail is in Activity Logs." in normalized ||
            "I couldn't get a usable answer from" in normalized ||
            "dropped mid-thought." in normalized ||
            "hit a request limit, so I couldn't finish that reply." in normalized ||
            "rejected the API key or permissions." in normalized ||
            "wasn't found or is retired on" in normalized ||
            "out of credits or quota for that model." in normalized ||
            "blocked generating that reply due to its safety filter." in normalized
    }

    fun explainFailure(errorMessage: String?, providerLabel: String): String {
        val raw = errorMessage.orEmpty()
        val detail = raw.lowercase()
        val provider = providerLabel.ifBlank { "my AI provider" }
        return when {
            "401" in detail || "403" in detail || "invalid api key" in detail ||
                "api key not valid" in detail || "api_key_invalid" in detail ||
                "unauthorized" in detail || "permission_denied" in detail ->
                "$provider rejected the API key or permissions. Check that your key is active in AI Vault — I haven't run any action for this turn. 🖤"
            "free-models-per-day" in detail || "rate limit" in detail || "429" in detail ||
                "resource_exhausted" in detail || "too many requests" in detail ->
                "Oop, $provider hit a request limit, so I couldn't finish that reply. Try another configured provider/model or give the quota a little time to reset. I haven't run any action for this turn. 🖤"
            "402" in detail || "insufficient_quota" in detail || "insufficient balance" in detail ||
                "credits" in detail || "exceeded your current quota" in detail || "billing" in detail ->
                "$provider says that account is out of credits or quota. Top up billing or switch models/keys in AI Vault — I haven't run any action for this turn. 🖤"
            "404" in detail || "not found" in detail || "is not supported for generatecontent" in detail ||
                "deprecated" in detail ->
                "That selected model wasn't found or isn't supported for chat on $provider. Pick another live model in Browse Models and try again. 🖤"
            "does not support chat completions" in detail || "requires terms acceptance" in detail ||
                "whisper-" in detail || "orpheus" in detail || "image-generation" in detail ||
                "cannot answer chat-completion" in detail ->
                "Tiny model mismatch, my bad — that selection is for audio/image/special mode or needs its provider terms enabled, not normal chat. Choose a text-chat model in Browse Models and I'll be back. 🖤"
            "safety" in detail || "prohibited" in detail || "blocked" in detail || "recitation" in detail ->
                "$provider's safety filter blocked that response before finishing. Rephrase slightly and try me again. 🖤"
            "timeout" in detail || "timed out" in detail || "eof" in detail ||
                "connection" in detail || "socket" in detail || "reset" in detail ->
                "The connection to $provider dropped mid-thought. I haven't run any action for that message. Try me again in a moment. 🖤"
            else ->
                "I couldn't get a usable answer from $provider this turn, so I haven't run anything. Check its key/model or try another configured provider route. The technical detail is in Activity Logs. 🖤"
        }
    }

    fun normalizeGeminiBaseUrl(rawBase: String): String {
        var base = rawBase.trim().trimEnd('/')
        if (base.isBlank()) return AiProviderType.GEMINI.defaultBaseUrl
        base = base.removeSuffix(":generateContent").removeSuffix(":streamGenerateContent").trimEnd('/')
        if (base.endsWith("/models")) {
            base = base.removeSuffix("/models").trimEnd('/')
        }
        val modelsMarker = base.indexOf("/models/")
        if (modelsMarker > 0) {
            base = base.substring(0, modelsMarker).trimEnd('/')
        }
        if (base.contains("generativelanguage.googleapis.com", ignoreCase = true) &&
            !base.endsWith("/v1beta") &&
            !base.endsWith("/v1") &&
            !base.endsWith("/v1alpha")
        ) {
            base = "$base/v1beta"
        }
        return base
    }

    fun normalizeModelId(provider: AiProviderType, rawModel: String): String {
        val clean = rawModel.trim()
        return if (provider == AiProviderType.GEMINI) {
            clean.removePrefix("models/").trim()
        } else {
            clean
        }
    }

    fun supportsGeminiThinkingConfig(modelId: String, modelSupportsReasoning: Boolean): Boolean {
        val short = modelId.trim().removePrefix("models/").lowercase()
        if (short.contains("gemma")) return false
        if (short.contains("2.5") || short.contains("gemini-3") || short.contains("thinking")) return true
        return modelSupportsReasoning && !short.startsWith("gemini-2.0-flash") && !short.startsWith("gemini-1.")
    }

    fun requiresGeminiThinking(modelId: String): Boolean {
        val short = modelId.trim().removePrefix("models/").lowercase()
        return (short.contains("2.5") && short.contains("pro")) || short.contains("gemini-3")
    }

    /**
     * Resolves a safe `thinkingBudget` for Gemini 2.5+ / 3 models:
     * - Never unbounded (null) on AUTO, which previously caused 60-90s idle socket timeouts.
     * - Never 0 on models that mandate thinking (`gemini-2.5-pro`, `gemini-3-*`), avoiding HTTP 400.
     * - Fast minimal budget for low-token casual chat (`hasReasoningStream == false && maxTokens <= 1200`).
     */
    fun resolveGeminiThinkingBudget(
        modelId: String,
        effort: com.example.domain.model.ReasoningEffort,
        hasReasoningStream: Boolean,
        requestedMaxTokens: Int
    ): Int? {
        val mandatory = requiresGeminiThinking(modelId)
        val isPro = modelId.lowercase().contains("pro")
        return when (effort) {
            com.example.domain.model.ReasoningEffort.OFF -> if (mandatory) 256 else 0
            com.example.domain.model.ReasoningEffort.LOW -> 512
            com.example.domain.model.ReasoningEffort.MEDIUM -> 2048
            com.example.domain.model.ReasoningEffort.HIGH -> 6144
            com.example.domain.model.ReasoningEffort.AUTO -> when {
                !hasReasoningStream && requestedMaxTokens <= 1200 -> if (mandatory) 256 else 0
                isPro -> 1536
                else -> 1024
            }
        }
    }

    /**
     * Merges consecutive same-role messages and strips empty / prior error bubbles so Gemini and
     * Anthropic never reject back-to-back user turns or confuse prior errors with assistant turns.
     */
    fun normalizeTurnHistory(
        history: List<com.example.domain.model.SandboxMessage>,
        userPrompt: String,
        assistantRole: String
    ): List<Pair<String, String>> {
        val merged = mutableListOf<Pair<String, String>>()
        fun appendTurn(role: String, rawText: String) {
            val clean = rawText.trim()
            if (clean.isBlank()) return
            if (merged.isNotEmpty() && merged.last().first == role) {
                val prev = merged.removeAt(merged.lastIndex)
                merged.add(role to "${prev.second}\n\n$clean")
            } else {
                merged.add(role to clean)
            }
        }
        history.forEach { msg ->
            if (msg.text.isNotBlank() && (msg.isUser || !isFailureExplanation(msg.text))) {
                appendTurn(if (msg.isUser) "user" else assistantRole, msg.text)
            }
        }
        appendTurn("user", userPrompt)
        return merged
    }
}
