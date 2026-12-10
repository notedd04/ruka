package com.example.engine

import com.example.ai.CatalogModel
import com.example.ai.ModelCapability
import com.example.ai.ProgressiveContextReader

data class CompatibilityAssessment(
    val compatible: Boolean,
    val requiresProgressiveReading: Boolean,
    val requiresVisionFallback: Boolean,
    val safeInputChars: Int = 32_000,
    val advisoryNote: String? = null
)

/**
 * Pre-flight capability and context window compatibility negotiator.
 */
object AioModelCapabilityRouter {

    fun assess(model: CatalogModel, inputChars: Int, needsVision: Boolean): CompatibilityAssessment {
        val maxSafeChars = ProgressiveContextReader.effectiveSafeInputChars(model)
        val requiresChunking = ProgressiveContextReader.shouldUseProgressiveReading(model, inputChars)
        val needsVisFallback = needsVision && ModelCapability.VISION !in model.capabilities

        val note = when {
            needsVisFallback -> "Model lacks vision support; routing media through vision-capable fallback."
            requiresChunking -> "Input ($inputChars chars) exceeds ${model.displayName} compact limit ($maxSafeChars chars); enabling progressive section reader."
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
}
