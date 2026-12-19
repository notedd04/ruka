package com.example.engine

import com.example.ai.CatalogModel
import com.example.ai.ModelCapability
import com.example.ai.ProgressiveContextReader
import com.example.ai.ProviderId
import com.example.ai.RefusalDetector

data class CompatibilityAssessment(
    val compatible: Boolean,
    val requiresProgressiveReading: Boolean,
    val requiresVisionFallback: Boolean,
    val safeInputChars: Int = 32_000,
    val advisoryNote: String? = null
)

/**
 * Pre-flight capability, strict multimodal vision routing, and cross-provider failover selector.
 */
object AioModelCapabilityRouter {

    fun assess(
        model: CatalogModel,
        inputChars: Int,
        needsVision: Boolean,
        needsVideo: Boolean = false
    ): CompatibilityAssessment {
        val maxSafeChars = ProgressiveContextReader.effectiveSafeInputChars(model)
        val requiresChunking = ProgressiveContextReader.shouldUseProgressiveReading(model, inputChars)
        val supportsRequestedMedia = supportsMedia(model, needsVision = needsVision, needsVideo = needsVideo)
        val needsVisFallback = !supportsRequestedMedia

        val note = when {
            needsVisFallback && needsVideo ->
                "${model.displayName} does not support video input; routing through a video-capable vision model."
            needsVisFallback ->
                "${model.displayName} does not support image input; routing through a vision-capable model."
            requiresChunking ->
                "Input ($inputChars chars) exceeds ${model.displayName} compact limit ($maxSafeChars chars); enabling progressive section reader."
            else -> null
        }

        return CompatibilityAssessment(
            compatible = !needsVisFallback,
            requiresProgressiveReading = requiresChunking,
            requiresVisionFallback = needsVisFallback,
            safeInputChars = maxSafeChars,
            advisoryNote = note
        )
    }

    fun supportsMedia(
        model: CatalogModel,
        needsVision: Boolean,
        needsVideo: Boolean
    ): Boolean {
        if (needsVideo) {
            return ModelCapability.VIDEO_UNDERSTANDING in model.capabilities ||
                (model.providerId == ProviderId.GEMINI && ModelCapability.VISION in model.capabilities)
        }
        if (needsVision) {
            return ModelCapability.VISION in model.capabilities
        }
        return true
    }

    /**
     * Selects strictly capability-compatible failover candidates when a model fails (App Check, 429, 404/503).
     * Never silently degrades a photo/video prompt to a text-only model, and never escalates free -> paid silently.
     */
    fun selectFailoverCandidates(
        failedModel: CatalogModel,
        catalog: List<CatalogModel>,
        connectedProviderIds: Set<ProviderId>,
        needsVision: Boolean,
        needsVideo: Boolean,
        allowPaidFallback: Boolean = false,
        excludeProviders: Set<ProviderId> = emptySet(),
        excludeModelKeys: Set<String> = emptySet(),
        isCooldownActive: (CatalogModel) -> Boolean = { false },
        limit: Int = 3
    ): List<CatalogModel> {
        val failedKey = "${failedModel.providerId.id}:${failedModel.id}"
        return catalog
            .asSequence()
            .filter { m ->
                val key = "${m.providerId.id}:${m.id}"
                key != failedKey &&
                    key !in excludeModelKeys &&
                    m.isAvailable &&
                    m.providerId !in excludeProviders &&
                    (m.providerId in connectedProviderIds &&
                        (m.providerId != ProviderId.POLLINATIONS ||
                            !com.example.ai.PollinationsRequestCoordinator.isPaymentBlocked())) &&
                    !isCooldownActive(m) &&
                    (allowPaidFallback || !failedModel.isFree || m.isFree) &&
                    supportsMedia(m, needsVision = needsVision, needsVideo = needsVideo) &&
                    ModelCapability.TEXT in m.capabilities
            }
            .sortedWith(
                compareByDescending<CatalogModel> { !RefusalDetector.isOverRefusalNanoModel(it) }
                    .thenByDescending { it.providerId in connectedProviderIds && it.providerId != ProviderId.POLLINATIONS }
                    .thenByDescending { if (needsVision) ModelCapability.VISION in it.capabilities else true }
                    .thenByDescending { ModelCapability.CODING in it.capabilities || ModelCapability.REASONING in it.capabilities }
                    .thenByDescending { it.providerId == ProviderId.OPENROUTER && it.isFree }
                    .thenByDescending { it.providerId == ProviderId.POLLINATIONS }
                    .thenByDescending { it.contextLength }
            )
            .take(limit)
            .toList()
    }

    /**
     * Selects the strongest non-nano Coding/Reasoning model connected on the user's account for 1-tap refusal retry.
     */
    fun selectCodingEngineFallback(
        currentModel: CatalogModel,
        catalog: List<CatalogModel>,
        connectedProviderIds: Set<ProviderId>,
        needsVision: Boolean = false,
        needsVideo: Boolean = false,
        allowPaidFallback: Boolean = false,
        excludeModelKeys: Set<String> = emptySet()
    ): CatalogModel? {
        val currentKey = "${currentModel.providerId.id}:${currentModel.id}"
        return catalog
            .asSequence()
            .filter { m ->
                val key = "${m.providerId.id}:${m.id}"
                key != currentKey &&
                    key !in excludeModelKeys &&
                    m.isAvailable &&
                    (m.providerId in connectedProviderIds &&
                        (m.providerId != ProviderId.POLLINATIONS ||
                            !com.example.ai.PollinationsRequestCoordinator.isPaymentBlocked())) &&
                    !RefusalDetector.isOverRefusalNanoModel(m) &&
                    (allowPaidFallback || !currentModel.isFree || m.isFree) &&
                    supportsMedia(m, needsVision = needsVision, needsVideo = needsVideo) &&
                    ModelCapability.TEXT in m.capabilities
            }
            .sortedWith(
                compareByDescending<CatalogModel> {
                    val hay = "${it.id} ${it.displayName}".lowercase()
                    when {
                        it.id == "gemini-4-argon" || it.id == "gemini-4-hydrogen" -> 10
                        "deepseek" in hay && "r1" in hay -> 9
                        "qwen" in hay && ("coder" in hay || "32b" in hay || "72b" in hay || "3-" in hay) -> 8
                        "deepseek" in hay -> 7
                        "llama-3.3-70b" in hay -> 6
                        ModelCapability.CODING in it.capabilities -> 5
                        ModelCapability.REASONING in it.capabilities -> 4
                        else -> 1
                    }
                }
                    .thenByDescending { it.providerId in connectedProviderIds && it.providerId != ProviderId.POLLINATIONS }
                    .thenByDescending { it.contextLength }
            )
            .firstOrNull()
    }

    /**
     * Selects the lowest-latency free conversational model for Live Voice Calls:
     * 1. Connected Groq (`llama-3.1-8b-instant` or fastest Groq text model)
     * 2. Gemini Neon / Flash Lite (`gemini-4-neon`, `gemini-3.5-flash-lite`)
     * 3. Fast OpenRouter `:free` model (Llama 3.1 8B / Flash / Mistral)
     * 4. Pollinations `mistral` / `openai`
     */
    fun selectFastVoiceModel(
        catalog: List<CatalogModel>,
        connectedProviderIds: Set<ProviderId>,
        fallbackModel: CatalogModel,
        isCooldownActive: (CatalogModel) -> Boolean = { false }
    ): CatalogModel {
        val candidates = catalog.filter { m ->
            m.isAvailable &&
                m.isFree &&
                (m.providerId in connectedProviderIds &&
                    (m.providerId != ProviderId.POLLINATIONS ||
                        !com.example.ai.PollinationsRequestCoordinator.isPaymentBlocked())) &&
                !isCooldownActive(m) &&
                ModelCapability.TEXT in m.capabilities &&
                !m.id.contains("r1", ignoreCase = true) &&
                !m.id.contains("reason", ignoreCase = true)
        }
        return candidates.maxByOrNull { m ->
            val idLower = m.id.lowercase()
            when {
                m.providerId == ProviderId.GROQ && "llama-3.1-8b" in idLower -> 100
                m.providerId == ProviderId.GROQ && ("instant" in idLower || "8b" in idLower || "70b" in idLower) -> 95
                m.providerId == ProviderId.GROQ -> 90
                m.providerId == ProviderId.GEMINI && idLower == "gemini-4-neon" -> 86
                m.providerId == ProviderId.GEMINI && idLower == "gemini-3.5-flash-lite" -> 84
                m.providerId == ProviderId.GEMINI && idLower.contains("flash") -> 76
                m.providerId == ProviderId.OPENROUTER && ("8b" in idLower || "flash" in idLower || "mistral" in idLower) -> 68
                m.providerId == ProviderId.OPENROUTER -> 60
                m.providerId == ProviderId.POLLINATIONS && ("mistral" in idLower || "openai" in idLower) -> 50
                else -> 20
            }
        } ?: fallbackModel
    }
}
