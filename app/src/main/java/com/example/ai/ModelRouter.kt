package com.example.ai

enum class TaskRoutingIntent(val label: String) {
    GENERAL("General"),
    CODING("Coding & Ark"),
    DEEP_REASONING("Deep Reasoning"),
    WEB_RESEARCH("Search-Grounded"),
    MULTIMODAL_MEDIA("Image / Video Analysis"),
    FAST("Ultra-Low Latency"),
    FREE_ONLY("Strict Free-Only")
}

class ModelRouter {

    fun routeTask(
        intent: TaskRoutingIntent,
        catalog: List<CatalogModel>,
        preferFreeOnly: Boolean = true,
        connectedProviderIds: Set<ProviderId> = emptySet()
    ): RoutingDecision? {
        if (catalog.isEmpty() || connectedProviderIds.isEmpty()) return null

        val textCatalog = catalog.filter { it.providerId.supportsTextChat && ModelCapability.TEXT in it.capabilities }
        if (textCatalog.isEmpty()) return null

        val accessibleCatalog = textCatalog.filter { it.isAvailable }.ifEmpty { textCatalog }

        val connectedPool = accessibleCatalog.filter {
            it.providerId in connectedProviderIds
        }
        if (connectedPool.isEmpty()) return null

        val pool = if (preferFreeOnly || intent == TaskRoutingIntent.FREE_ONLY) {
            connectedPool.filter { it.isFree }
        } else {
            connectedPool
        }
        val candidates = pool.ifEmpty {
            if (intent == TaskRoutingIntent.FREE_ONLY) return null
            connectedPool
        }

        // Sort: Non-nano -> Gemini -> OpenRouter :free -> Fast Free Connected -> Other Free
        val prioritized = candidates.sortedWith(
            compareByDescending<CatalogModel> { !RefusalDetector.isOverRefusalNanoModel(it) }
                .thenByDescending { it.providerId == ProviderId.GEMINI }
                .thenByDescending { it.providerId == ProviderId.OPENROUTER && it.isFree }
                .thenByDescending {
                    it.providerId in setOf(ProviderId.GROQ, ProviderId.CEREBRAS, ProviderId.CLOUDFLARE)
                }
                .thenByDescending { it.isFree }
        )

        val (selected, rationale) = when (intent) {
            TaskRoutingIntent.CODING -> {
                val pick = prioritized.firstOrNull { it.id == "gemini-4-helium" || it.id == "gemini-4-argon" || it.id == "gemini-4-hydrogen" }
                    ?: prioritized.firstOrNull { ModelCapability.CODING in it.capabilities && it.isFree }
                    ?: prioritized.firstOrNull { ModelCapability.CODING in it.capabilities }
                    ?: prioritized.first()
                pick to "Selected ${pick.displayName} (${pick.providerId.displayName}) for coding & interactive synthesis."
            }
            TaskRoutingIntent.DEEP_REASONING -> {
                val pick = prioritized.firstOrNull { it.id == "gemini-4-helium" || it.id == "gemini-4-argon" }
                    ?: prioritized.firstOrNull { it.id == "deepseek-reasoner" && ProviderId.DEEPSEEK in connectedProviderIds }
                    ?: prioritized.firstOrNull { ModelCapability.REASONING in it.capabilities }
                    ?: prioritized.first()
                pick to "Selected ${pick.displayName} (${pick.providerId.displayName}) for multi-step reasoning."
            }
            TaskRoutingIntent.WEB_RESEARCH -> {
                val pick = prioritized.firstOrNull { it.id == "gemini-3.8-flash" || it.id == "gemini-4-helium" }
                    ?: prioritized.firstOrNull { ModelCapability.SEARCH_GROUNDING in it.capabilities }
                    ?: prioritized.first()
                pick to "Selected ${pick.displayName} with live Google Search grounding."
            }
            TaskRoutingIntent.MULTIMODAL_MEDIA -> {
                val pick = prioritized.firstOrNull { it.id == "gemini-3.8-flash" || it.id == "gemini-4-helium" }
                    ?: prioritized.firstOrNull { ModelCapability.VISION in it.capabilities }
                    ?: prioritized.first()
                pick to "Selected ${pick.displayName} for image and video inspection."
            }
            TaskRoutingIntent.FAST -> {
                val pick = prioritized.firstOrNull { it.id == "gemini-3.5-flash-lite" || it.id == "gemini-4-helium" }
                    ?: prioritized.firstOrNull { ModelCapability.FAST in it.capabilities }
                    ?: prioritized.first()
                pick to "Selected ${pick.displayName} for lowest latency response."
            }
            TaskRoutingIntent.FREE_ONLY -> {
                val freePool = prioritized.filter { it.isFree }
                val pick = freePool.firstOrNull { it.id == "gemini-4-helium" || it.id == "gemini-3.8-flash" }
                    ?: freePool.firstOrNull { it.id == "openrouter/free" }
                    ?: freePool.firstOrNull { it.providerId == ProviderId.OPENROUTER && it.isFree }
                    ?: freePool.firstOrNull()
                    ?: return null
                pick to "Zero-cost routing to active free model ${pick.displayName}."
            }
            TaskRoutingIntent.GENERAL -> {
                val pick = prioritized.firstOrNull { it.id == "gemini-4-helium" || it.id == "gemini-4-hydrogen" || it.id == "gemini-3.8-flash" }
                    ?: prioritized.firstOrNull { it.id == "openrouter/free" && ProviderId.OPENROUTER in connectedProviderIds }
                    ?: prioritized.first()
                pick to "Balanced routing to connected model ${pick.displayName}."
            }
        }

        val alts = prioritized.filter { "${it.providerId.id}:${it.id}" != "${selected.providerId.id}:${selected.id}" }.take(3)
        return RoutingDecision(
            selectedModel = selected,
            rationale = rationale,
            taskCategory = intent.label,
            requiresPaidConfirmation = !selected.isFree,
            alternatives = alts
        )
    }

    /**
     * Builds an ordered failover queue of live-discovered models for the given [tier].
     * Strictly honors [catalog] and [connectedProviderIds] with zero hardcoded ghost seeds.
     */
    fun candidatesForTier(
        tier: com.example.data.local.AioTier,
        catalog: List<CatalogModel>,
        connectedProviderIds: Set<ProviderId> = emptySet(),
        needsVision: Boolean = false,
        needsVideo: Boolean = false,
        isCooldownActive: (CatalogModel) -> Boolean = { false }
    ): List<CatalogModel> {
        if (catalog.isEmpty() || connectedProviderIds.isEmpty()) return emptyList()

        val eligible = catalog.filter { m ->
            val supportsRequestedMedia = com.example.engine.AioModelCapabilityRouter.supportsMedia(
                model = m,
                needsVision = needsVision,
                needsVideo = needsVideo
            )
            val reachable = m.providerId.supportsTextChat && m.providerId in connectedProviderIds
            val allowedCost = m.isFree || (m.providerId == ProviderId.GEMINI && !m.id.contains("pro-preview-paid", ignoreCase = true))
            m.isAvailable &&
                reachable &&
                allowedCost &&
                supportsRequestedMedia &&
                ModelCapability.TEXT in m.capabilities &&
                !isCooldownActive(m)
        }
        if (eligible.isEmpty()) return emptyList()

        val nonNano = eligible.filterNot { RefusalDetector.isOverRefusalNanoModel(it) }.ifEmpty { eligible }

        fun tierScore(m: CatalogModel): Int {
            val id = m.id.lowercase()
            val hay = "${m.id} ${m.displayName}".lowercase()
            return when (tier) {
                com.example.data.local.AioTier.HIGH -> when {
                    id == "gemini-4-helium" -> 102
                    id == "gemini-4-hydrogen" -> 100
                    id == "gemini-3.8-flash" -> 95
                    id == "gemini-4-argon" -> 90
                    id == "gemini-4-carbon" -> 86
                    id == "gemini-3.0-pro" || id == "gemini-2.5-pro" -> 82
                    m.providerId == ProviderId.OPENROUTER && ("deepseek-r1" in hay || "qwen" in hay) && m.isFree -> 76
                    id == "openrouter/free" && ProviderId.OPENROUTER in connectedProviderIds -> 72
                    m.providerId == ProviderId.OPENROUTER && m.isFree -> 68
                    id == "gemini-4-neon" || id == "gemini-3.5-flash-lite" -> 46
                    else -> 36
                }
                com.example.data.local.AioTier.MEDIUM -> when {
                    id == "gemini-4-helium" -> 102
                    id == "gemini-3.8-flash" -> 100
                    id == "gemini-4-hydrogen" -> 96
                    id == "gemini-4-neon" -> 90
                    id == "gemini-2.5-flash" -> 84
                    id == "openrouter/free" && ProviderId.OPENROUTER in connectedProviderIds -> 76
                    m.providerId == ProviderId.OPENROUTER && m.isFree -> 70
                    id == "gemini-3.5-flash-lite" -> 66
                    id == "gemini-4-argon" || id == "gemini-4-carbon" -> 45
                    else -> 36
                }
                com.example.data.local.AioTier.LOW -> when {
                    id == "gemini-3.5-flash-lite" -> 100
                    id == "gemini-4-neon" -> 96
                    m.providerId in setOf(ProviderId.GROQ, ProviderId.CEREBRAS, ProviderId.CLOUDFLARE) &&
                        m.providerId in connectedProviderIds -> 86
                    id == "gemini-4-helium" -> 80
                    id == "gemini-2.5-flash" -> 78
                    id == "gemini-3.8-flash" -> 74
                    id == "gemini-4-hydrogen" -> 70
                    id == "openrouter/free" && ProviderId.OPENROUTER in connectedProviderIds -> 60
                    else -> 32
                }
            }
        }

        return nonNano.sortedWith(
            compareByDescending<CatalogModel> { tierScore(it) }
                .thenByDescending { it.providerId in connectedProviderIds }
                .thenByDescending { it.contextLength }
        )
    }
}

/**
 * Bounds concurrent active requests per provider using a counting Semaphore so background,
 * voice, retry, and main chat turns do not deadlock behind a single-lane mutex.
 */
object ProviderRequestQueue {
    private val semaphores = java.util.concurrent.ConcurrentHashMap<ProviderId, kotlinx.coroutines.sync.Semaphore>()

    suspend fun <T> withProviderLock(providerId: ProviderId, block: suspend () -> T): T {
        val semaphore = semaphores.computeIfAbsent(providerId) {
            kotlinx.coroutines.sync.Semaphore(permits = 3)
        }
        semaphore.acquire()
        return try {
            block()
        } finally {
            semaphore.release()
        }
    }
}
