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

        // Never recommend Puter unless the user has explicitly connected a Puter session
        val accessibleCatalog = catalog.filter { model ->
            model.isAvailable && (model.providerId != ProviderId.PUTER || ProviderId.PUTER in connectedProviderIds)
        }.ifEmpty { catalog.filter { it.providerId != ProviderId.PUTER }.ifEmpty { catalog } }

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

        // Sort: Connected -> Gemini -> Pollinations -> OpenRouter :free -> Fast Free Connected (Groq/Cerebras/Cloudflare) -> Other Free
        val prioritized = candidates.sortedWith(
            compareByDescending<CatalogModel> { it.providerId in connectedProviderIds }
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
}
