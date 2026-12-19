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
        connectedProviderIds: Set<ProviderId> = setOf(ProviderId.GEMINI, ProviderId.POLLINATIONS)
    ): RoutingDecision? {
        if (catalog.isEmpty()) return null

        val accessibleCatalog = catalog.filter { it.isAvailable }.ifEmpty { catalog }

        val connectedPool = accessibleCatalog.filter {
            it.providerId in connectedProviderIds ||
                it.providerId == ProviderId.GEMINI ||
                it.providerId == ProviderId.POLLINATIONS
        }.ifEmpty { accessibleCatalog }

        val pool = if (preferFreeOnly || intent == TaskRoutingIntent.FREE_ONLY) {
            connectedPool.filter { it.isFree }
                .ifEmpty { accessibleCatalog.filter { it.isFree } }
        } else {
            connectedPool
        }
        val candidates = pool.ifEmpty { connectedPool }.ifEmpty { accessibleCatalog }

        // Sort: Connected -> Non-nano -> Gemini -> Pollinations -> OpenRouter :free -> Fast Free Connected -> Other Free
        val prioritized = candidates.sortedWith(
            compareByDescending<CatalogModel> { it.providerId in connectedProviderIds }
                .thenByDescending { !RefusalDetector.isOverRefusalNanoModel(it) }
                .thenByDescending { it.providerId == ProviderId.GEMINI }
                .thenByDescending { it.providerId == ProviderId.POLLINATIONS }
                .thenByDescending { it.providerId == ProviderId.OPENROUTER && it.isFree }
                .thenByDescending {
                    it.providerId in setOf(ProviderId.GROQ, ProviderId.CEREBRAS, ProviderId.CLOUDFLARE) &&
                        it.providerId in connectedProviderIds
                }
                .thenByDescending { it.isFree }
        )

        val (selected, rationale) = when (intent) {
            TaskRoutingIntent.CODING -> {
                val pick = prioritized.firstOrNull { it.id == "gemini-4-argon" }
                    ?: prioritized.firstOrNull { ModelCapability.CODING in it.capabilities && it.isFree }
                    ?: prioritized.firstOrNull { ModelCapability.CODING in it.capabilities }
                    ?: prioritized.first()
                pick to "Selected ${pick.displayName} (${pick.providerId.displayName}) for coding & interactive synthesis."
            }
            TaskRoutingIntent.DEEP_REASONING -> {
                val pick = prioritized.firstOrNull { it.id == "gemini-4-argon" }
                    ?: prioritized.firstOrNull { it.id == "deepseek-reasoner" && ProviderId.DEEPSEEK in connectedProviderIds }
                    ?: prioritized.firstOrNull { ModelCapability.REASONING in it.capabilities }
                    ?: prioritized.first()
                pick to "Selected ${pick.displayName} (${pick.providerId.displayName}) for multi-step reasoning."
            }
            TaskRoutingIntent.WEB_RESEARCH -> {
                val pick = prioritized.firstOrNull { it.id == "gemini-3.8-flash" }
                    ?: prioritized.firstOrNull { ModelCapability.SEARCH_GROUNDING in it.capabilities }
                    ?: prioritized.first()
                pick to "Selected ${pick.displayName} with live Google Search grounding."
            }
            TaskRoutingIntent.MULTIMODAL_MEDIA -> {
                val pick = prioritized.firstOrNull { it.id == "gemini-3.8-flash" }
                    ?: prioritized.firstOrNull { ModelCapability.VISION in it.capabilities }
                    ?: prioritized.first()
                pick to "Selected ${pick.displayName} for image and video inspection."
            }
            TaskRoutingIntent.FAST -> {
                val pick = prioritized.firstOrNull { it.id == "gemini-3.5-flash-lite" }
                    ?: prioritized.firstOrNull { ModelCapability.FAST in it.capabilities }
                    ?: prioritized.first()
                pick to "Selected ${pick.displayName} for lowest latency response."
            }
            TaskRoutingIntent.FREE_ONLY -> {
                val freePool = prioritized.filter { it.isFree }.ifEmpty {
                    accessibleCatalog.filter { it.isFree }
                }
                val pick = freePool.firstOrNull { it.id == "gemini-3.8-flash" }
                    ?: freePool.firstOrNull { it.providerId == ProviderId.POLLINATIONS && ModelCapability.TEXT in it.capabilities }
                    ?: freePool.firstOrNull { it.id == "openrouter/free" }
                    ?: freePool.firstOrNull { it.providerId == ProviderId.OPENROUTER && it.isFree }
                    ?: freePool.firstOrNull()
                    ?: return null
                pick to "Zero-cost routing to active free model ${pick.displayName}."
            }
            TaskRoutingIntent.GENERAL -> {
                val pick = prioritized.firstOrNull { it.id == "gemini-3.8-flash" }
                    ?: prioritized.firstOrNull { it.providerId == ProviderId.POLLINATIONS && ModelCapability.TEXT in it.capabilities }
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
     * Builds an ordered failover queue of models for Casual release tiers (`AIO High`, `AIO Medium`, `AIO Low`).
     * Never exposes paid third-party BYOK endpoints; cascades across built-in Firebase Gemini 4/3.8/3.5,
     * keyless Pollinations, and connected free-tier providers.
     */
    fun candidatesForTier(
        tier: com.example.data.local.AioTier,
        catalog: List<CatalogModel>,
        connectedProviderIds: Set<ProviderId> = setOf(ProviderId.GEMINI, ProviderId.POLLINATIONS),
        needsVision: Boolean = false,
        needsVideo: Boolean = false,
        isCooldownActive: (CatalogModel) -> Boolean = { false }
    ): List<CatalogModel> {
        val baseCatalog = catalog.ifEmpty { defaultTierSeedModels() }
        val eligible = baseCatalog.filter { m ->
            val supportsRequestedMedia = com.example.engine.AioModelCapabilityRouter.supportsMedia(
                model = m,
                needsVision = needsVision,
                needsVideo = needsVideo
            )
            val reachable = m.providerId == ProviderId.GEMINI ||
                (m.providerId == ProviderId.POLLINATIONS &&
                    m.providerId in connectedProviderIds &&
                    !PollinationsRequestCoordinator.isPaymentBlocked()) ||
                (m.providerId != ProviderId.POLLINATIONS && m.providerId in connectedProviderIds)
            val allowedCost = m.isFree || (m.providerId == ProviderId.GEMINI && !m.id.contains("pro-preview-paid", ignoreCase = true))
            m.isAvailable &&
                reachable &&
                allowedCost &&
                supportsRequestedMedia &&
                ModelCapability.TEXT in m.capabilities &&
                !isCooldownActive(m)
        }

        val nonNano = eligible.filterNot { RefusalDetector.isOverRefusalNanoModel(it) }.ifEmpty { eligible }

        fun tierScore(m: CatalogModel): Int {
            val id = m.id.lowercase()
            val hay = "${m.id} ${m.displayName}".lowercase()
            return when (tier) {
                com.example.data.local.AioTier.HIGH -> when {
                    id == "gemini-4-hydrogen" -> 100
                    id == "gemini-3.8-flash" -> 95
                    id == "gemini-4-argon" -> 90
                    id == "gemini-4-carbon" -> 86
                    m.providerId == ProviderId.OPENROUTER && ("deepseek-r1" in hay || "qwen" in hay) && m.isFree -> 76
                    id == "openrouter/free" && ProviderId.OPENROUTER in connectedProviderIds -> 72
                    m.providerId == ProviderId.OPENROUTER && m.isFree -> 68
                    m.providerId == ProviderId.POLLINATIONS && ("deepseek-reasoning" in id || "openai" in id || "qwen-coder" in id) -> 62
                    m.providerId == ProviderId.POLLINATIONS && "deepseek" in id -> 56
                    m.providerId == ProviderId.POLLINATIONS -> 50
                    id == "gemini-4-neon" || id == "gemini-3.5-flash-lite" -> 46
                    else -> 36
                }
                com.example.data.local.AioTier.MEDIUM -> when {
                    id == "gemini-3.8-flash" -> 100
                    id == "gemini-4-hydrogen" -> 96
                    id == "gemini-4-neon" -> 90
                    m.providerId == ProviderId.POLLINATIONS && ("openai" in id || "mistral" in id) -> 82
                    id == "openrouter/free" && ProviderId.OPENROUTER in connectedProviderIds -> 76
                    m.providerId == ProviderId.OPENROUTER && m.isFree -> 70
                    id == "gemini-3.5-flash-lite" -> 66
                    m.providerId == ProviderId.POLLINATIONS -> 58
                    id == "gemini-4-argon" || id == "gemini-4-carbon" -> 45
                    else -> 36
                }
                com.example.data.local.AioTier.LOW -> when {
                    id == "gemini-3.5-flash-lite" -> 100
                    id == "gemini-4-neon" -> 96
                    m.providerId in setOf(ProviderId.GROQ, ProviderId.CEREBRAS, ProviderId.CLOUDFLARE) &&
                        m.providerId in connectedProviderIds -> 86
                    m.providerId == ProviderId.POLLINATIONS && ("mistral" in id || "openai" in id) -> 78
                    id == "gemini-3.8-flash" -> 74
                    id == "gemini-4-hydrogen" -> 70
                    id == "openrouter/free" && ProviderId.OPENROUTER in connectedProviderIds -> 60
                    m.providerId == ProviderId.POLLINATIONS -> 54
                    else -> 32
                }
            }
        }

        val ordered = nonNano.sortedWith(
            compareByDescending<CatalogModel> { tierScore(it) }
                .thenByDescending { it.providerId in connectedProviderIds }
                .thenByDescending { it.contextLength }
        )
        return ordered.ifEmpty { defaultTierSeedModels() }
    }

    private fun defaultTierSeedModels(): List<CatalogModel> = listOf(
        CatalogModel(
            id = "gemini-4-hydrogen",
            providerId = ProviderId.GEMINI,
            displayName = "AIO Core",
            description = "Default multimodal & coding model",
            contextLength = 1_048_576,
            promptPricePerMillion = 0.0,
            completionPricePerMillion = 0.0,
            isFree = true,
            capabilities = setOf(
                ModelCapability.TEXT,
                ModelCapability.STREAMING,
                ModelCapability.VISION,
                ModelCapability.VIDEO_UNDERSTANDING,
                ModelCapability.CODING,
                ModelCapability.REASONING
            )
        ),
        CatalogModel(
            id = "gemini-3.8-flash",
            providerId = ProviderId.GEMINI,
            displayName = "AIO Balanced",
            description = "Fast multimodal model",
            contextLength = 1_000_000,
            promptPricePerMillion = 0.0,
            completionPricePerMillion = 0.0,
            isFree = true,
            capabilities = setOf(
                ModelCapability.TEXT,
                ModelCapability.STREAMING,
                ModelCapability.VISION,
                ModelCapability.VIDEO_UNDERSTANDING,
                ModelCapability.CODING,
                ModelCapability.FAST
            )
        ),
        CatalogModel(
            id = "gemini-3.5-flash-lite",
            providerId = ProviderId.GEMINI,
            displayName = "AIO Fast",
            description = "Lightweight fast model",
            contextLength = 1_000_000,
            promptPricePerMillion = 0.0,
            completionPricePerMillion = 0.0,
            isFree = true,
            capabilities = setOf(
                ModelCapability.TEXT,
                ModelCapability.STREAMING,
                ModelCapability.VISION,
                ModelCapability.FAST
            )
        ),
        CatalogModel(
            id = "openai",
            providerId = ProviderId.POLLINATIONS,
            displayName = "AIO Web Relay",
            description = "Keyless fallback model",
            contextLength = 16_000,
            promptPricePerMillion = 0.0,
            completionPricePerMillion = 0.0,
            isFree = true,
            capabilities = setOf(
                ModelCapability.TEXT,
                ModelCapability.STREAMING,
                ModelCapability.VISION,
                ModelCapability.CODING
            )
        )
    )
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
