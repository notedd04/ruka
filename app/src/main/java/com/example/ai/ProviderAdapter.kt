package com.example.ai

import kotlinx.coroutines.flow.Flow

interface ProviderAdapter {
    val providerId: ProviderId

    suspend fun checkHealth(): ProviderHealth

    suspend fun discoverModels(forceRefresh: Boolean = false): Result<List<CatalogModel>>

    fun streamChat(request: NormalizedChatRequest): Flow<NormalizedStreamEvent>
}

class ProviderRegistry(
    adapters: List<ProviderAdapter>
) {
    private val adapterMap = LinkedHashMap<ProviderId, ProviderAdapter>().apply {
        adapters.forEach { put(it.providerId, it) }
    }

    fun register(adapter: ProviderAdapter) {
        adapterMap[adapter.providerId] = adapter
    }

    fun unregister(providerId: ProviderId) {
        adapterMap.remove(providerId)
    }

    fun get(providerId: ProviderId): ProviderAdapter? = adapterMap[providerId]

    fun allAdapters(): List<ProviderAdapter> = adapterMap.values.toList()
}
