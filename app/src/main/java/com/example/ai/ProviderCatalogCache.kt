package com.example.ai

import android.content.Context
import com.example.engine.AtomicDiskWriter
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class CachedCatalogState(
    val catalog: List<CatalogModel> = emptyList(),
    val connectedProviderIds: Set<ProviderId> = emptySet()
)

/**
 * Cross-process snapshot of discovered provider models and connection states so
 * `:workstation_engine` always has full routing/failover visibility even after a UI restart.
 */
object ProviderCatalogCache {
    private const val FILE_NAME = "aio_provider_catalog_cache.json"

    private fun cacheFile(context: Context): File = File(context.applicationContext.filesDir, FILE_NAME)

    fun save(context: Context, catalog: List<CatalogModel>, connectedProviders: Set<ProviderId>) {
        if (catalog.isEmpty() && connectedProviders.isEmpty()) return
        runCatching {
            val root = JSONObject().apply {
                put("updatedAtMillis", System.currentTimeMillis())
                put("connectedProviders", JSONArray().apply {
                    connectedProviders.forEach { put(it.id) }
                })
                put("models", JSONArray().apply {
                    catalog.take(400).forEach { m ->
                        put(modelToJson(m))
                    }
                })
            }
            AtomicDiskWriter.writeTextAtomically(cacheFile(context), root.toString())
        }
    }

    fun load(context: Context): CachedCatalogState {
        val file = cacheFile(context)
        if (!file.exists()) return CachedCatalogState()
        return runCatching {
            val root = JSONObject(file.readText(Charsets.UTF_8))
            val provArr = root.optJSONArray("connectedProviders")
            val connected = buildSet {
                if (provArr != null) {
                    for (i in 0 until provArr.length()) {
                        val id = provArr.optString(i).orEmpty()
                        ProviderId.entries.firstOrNull { it.id == id }?.let { add(it) }
                    }
                }
            }
            val modelsArr = root.optJSONArray("models")
            val models = buildList {
                if (modelsArr != null) {
                    for (i in 0 until modelsArr.length()) {
                        val obj = modelsArr.optJSONObject(i) ?: continue
                        jsonToModel(obj)?.let { add(it) }
                    }
                }
            }
            CachedCatalogState(catalog = models, connectedProviderIds = connected)
        }.getOrDefault(CachedCatalogState())
    }

    fun modelToJson(m: CatalogModel): JSONObject = JSONObject().apply {
        put("id", m.id)
        put("providerId", m.providerId.id)
        put("displayName", m.displayName)
        put("description", m.description)
        put("contextLength", m.contextLength)
        if (m.promptPricePerMillion != null) put("promptPricePerMillion", m.promptPricePerMillion)
        if (m.completionPricePerMillion != null) put("completionPricePerMillion", m.completionPricePerMillion)
        put("isFree", m.isFree)
        put("isAvailable", m.isAvailable)
        put("providerBadge", m.providerBadge)
        put("notes", m.notes)
        put("supportsTools", m.supportsTools)
        if (m.maxCompletionTokens != null) put("maxCompletionTokens", m.maxCompletionTokens)
        put("capabilities", JSONArray().apply {
            m.capabilities.forEach { put(it.name) }
        })
    }

    fun jsonToModel(obj: JSONObject): CatalogModel? {
        val id = obj.optString("id").trim()
        val provStr = obj.optString("providerId").trim()
        val provider = ProviderId.entries.firstOrNull { it.id == provStr } ?: return null
        if (id.isBlank()) return null
        val capsArr = obj.optJSONArray("capabilities")
        val caps = buildSet {
            if (capsArr != null) {
                for (i in 0 until capsArr.length()) {
                    val name = capsArr.optString(i).orEmpty()
                    runCatching { ModelCapability.valueOf(name) }.getOrNull()?.let { add(it) }
                }
            }
        }
        return CatalogModel(
            id = id,
            providerId = provider,
            displayName = obj.optString("displayName", id),
            description = obj.optString("description", ""),
            contextLength = obj.optInt("contextLength", 128_000),
            promptPricePerMillion = if (obj.has("promptPricePerMillion")) obj.optDouble("promptPricePerMillion") else null,
            completionPricePerMillion = if (obj.has("completionPricePerMillion")) obj.optDouble("completionPricePerMillion") else null,
            isFree = obj.optBoolean("isFree", false),
            isAvailable = obj.optBoolean("isAvailable", true),
            capabilities = caps,
            providerBadge = obj.optString("providerBadge", provider.displayName),
            notes = obj.optString("notes", ""),
            supportsTools = obj.optBoolean("supportsTools", true),
            maxCompletionTokens = if (obj.has("maxCompletionTokens")) obj.optInt("maxCompletionTokens") else null
        )
    }
}
