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
                    m.providerId.supportsTextChat &&
                    m.providerId !in excludeProviders &&
                    m.providerId in connectedProviderIds &&
                    !isCooldownActive(m) &&
                    (allowPaidFallback || !failedModel.isFree || m.isFree) &&
                    supportsMedia(m, needsVision = needsVision, needsVideo = needsVideo) &&
                    ModelCapability.TEXT in m.capabilities
            }
            .sortedWith(
                compareByDescending<CatalogModel> { !RefusalDetector.isOverRefusalNanoModel(it) }
                    .thenByDescending { it.providerId in connectedProviderIds }
                    .thenByDescending { if (needsVision) ModelCapability.VISION in it.capabilities else true }
                    .thenByDescending { ModelCapability.CODING in it.capabilities || ModelCapability.REASONING in it.capabilities }
                    .thenByDescending { it.providerId == failedModel.providerId }
                    .thenByDescending { it.isFree == failedModel.isFree }
                    .thenByDescending { it.supportsTools }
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
                    m.providerId.supportsTextChat &&
                    m.providerId in connectedProviderIds &&
                    !RefusalDetector.isOverRefusalNanoModel(m) &&
                    (allowPaidFallback || !currentModel.isFree || m.isFree) &&
                    supportsMedia(m, needsVision = needsVision, needsVideo = needsVideo) &&
                    ModelCapability.TEXT in m.capabilities
            }
            .sortedWith(
                compareByDescending<CatalogModel> {
                    val hasCoding = ModelCapability.CODING in it.capabilities
                    val hasReasoning = ModelCapability.REASONING in it.capabilities
                    when {
                        hasCoding && hasReasoning -> 8
                        hasCoding -> 6
                        hasReasoning -> 5
                        it.supportsTools -> 3
                        else -> 1
                    }
                }
                    .thenByDescending { it.providerId == currentModel.providerId }
                    .thenByDescending { it.providerId in connectedProviderIds }
                    .thenByDescending { it.contextLength }
            )
            .firstOrNull()
    }

    /**
     * Selects the lowest-latency free conversational model for Live Voice Calls
     * based on discovered capabilities and latency hints.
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
                m.providerId.supportsTextChat &&
                m.providerId in connectedProviderIds &&
                !isCooldownActive(m) &&
                ModelCapability.TEXT in m.capabilities &&
                !m.id.contains("r1", ignoreCase = true) &&
                !m.id.contains("reason", ignoreCase = true)
        }
        return candidates.maxByOrNull { m ->
            val idLower = m.id.lowercase()
            val capabilityBonus = when {
                ModelCapability.LIVE_VOICE in m.capabilities && ModelCapability.FAST in m.capabilities -> 40
                ModelCapability.LIVE_VOICE in m.capabilities -> 30
                ModelCapability.FAST in m.capabilities -> 25
                else -> 0
            }
            val latencyHintScore = when {
                "instant" in idLower -> 50
                "flash-lite" in idLower || "lite" in idLower -> 45
                "8b" in idLower -> 42
                "flash" in idLower -> 36
                "mini" in idLower -> 30
                "70b" in idLower -> 24
                else -> 12
            }
            val providerBonus = if (m.providerId == fallbackModel.providerId) 5 else 0
            capabilityBonus + latencyHintScore + providerBonus
        } ?: fallbackModel
    }
}
