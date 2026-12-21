package com.example.gemini.protocol

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Pure-Kotlin constants and data-driven model registry ported from HanaokaYuzu/Gemini-API.
 * Isolated here so protocol endpoint or model-header changes only touch :gemini-protocol.
 */
object GeminiProtocolConstants {
    const val HOST_GEMINI = "https://gemini.google.com"
    const val HOST_ACCOUNTS = "https://accounts.google.com"

    const val ENDPOINT_APP = "https://gemini.google.com/app"
    const val ENDPOINT_USAGE = "https://gemini.google.com/usage"
    const val ENDPOINT_STREAM_GENERATE =
        "https://gemini.google.com/_/BardChatUi/data/assistant.lamda.BardFrontendService/StreamGenerate"
    const val ENDPOINT_BATCH_EXECUTE =
        "https://gemini.google.com/_/BardChatUi/data/batchexecute"
    const val ENDPOINT_ROTATE_COOKIES =
        "https://accounts.google.com/RotateCookies"
    const val ENDPOINT_UPLOAD =
        "https://content-push.googleapis.com/upload"

    const val MODEL_HEADER_NAME = "x-goog-ext-525001261-jspb"
    const val SAME_ORIGIN_HEADER = "x-same-domain"
    const val GOOGLE_APP_KEY_HEADER = "x-goog-ext-525001261-jspb"

    /** Desktop/mobile browser Chrome UA without any WebView `; wv)` marker. */
    const val CHROME_BROWSER_USER_AGENT =
        "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

    val ALLOWED_COOKIE_HOSTS = setOf("gemini.google.com", "accounts.google.com")

    // Known Gemini Web batchexecute RPC IDs from Gemini-API reference
    const val RPC_LIST_CHATS = "MaZiqc"
    const val RPC_READ_CHAT = "hNvQHb"
    const val RPC_DELETE_CHAT = "GzXR5e"
    const val RPC_RENAME_CHAT = "o30O0e"
    const val RPC_READ_SKILLS = "CNgdBe"
    const val RPC_CREATE_SKILL = "o30O0e"

    fun baseBrowserHeaders(): Map<String, String> = mapOf(
        "User-Agent" to CHROME_BROWSER_USER_AGENT,
        "Origin" to HOST_GEMINI,
        "Referer" to "$HOST_GEMINI/",
        SAME_ORIGIN_HEADER to "1"
    )

    fun rotateCookiesBody(): String = """[658,"--000000000000000000000000000"]"""
}

/**
 * Data-driven model registry: seeds baseline definitions matching Gemini-API headers and accepts
 * runtime discoveries from the user's account or editable JSON overrides without hardcoding UI walls.
 */
class ModelRegistryStore {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val modelsById = LinkedHashMap<String, ModelInfo>()

    init {
        loadFromJson(DEFAULT_MODELS_JSON)
    }

    @Synchronized
    fun all(): List<ModelInfo> = modelsById.values.toList()

    @Synchronized
    fun find(modelId: String): ModelInfo? {
        val clean = modelId.trim()
        return modelsById[clean]
            ?: modelsById.values.firstOrNull { it.displayName.equals(clean, ignoreCase = true) }
    }

    @Synchronized
    fun headerForModel(modelId: String): String? = find(modelId)?.headerSpecJson?.takeIf { it.isNotBlank() }

    @Synchronized
    fun mergeDiscovered(discovered: List<ModelInfo>) {
        discovered.forEach { item ->
            val existing = modelsById[item.id]
            modelsById[item.id] = if (existing == null) {
                item
            } else {
                val alwaysAvailable = existing.isAlwaysAvailable || item.isAlwaysAvailable
                existing.copy(
                    displayName = item.displayName.ifBlank { existing.displayName },
                    shortName = item.shortName.ifBlank { existing.shortName },
                    headerSpecJson = item.headerSpecJson.ifBlank { existing.headerSpecJson },
                    capabilities = existing.capabilities + item.capabilities,
                    isAlwaysAvailable = alwaysAvailable,
                    isLimitedTier = if (alwaysAvailable) false else (existing.isLimitedTier || item.isLimitedTier),
                    discoveredAtMillis = maxOf(existing.discoveredAtMillis, item.discoveredAtMillis)
                )
            }
        }
    }

    @Synchronized
    fun isAlwaysAvailable(modelId: String): Boolean = find(modelId)?.isAlwaysAvailable == true

    @Synchronized
    fun loadFromJson(rawJson: String): List<ModelInfo> {
        val root = runCatching { json.parseToJsonElement(rawJson) }.getOrNull() as? JsonArray ?: return all()
        val parsed = root.mapNotNull { el ->
            val obj = el as? JsonObject ?: return@mapNotNull null
            val id = obj["id"]?.jsonPrimitive?.content?.trim().orEmpty()
            if (id.isBlank()) return@mapNotNull null
            val caps = obj["capabilities"]?.jsonArray?.mapNotNull { capEl ->
                runCatching { GeminiCapability.valueOf(capEl.jsonPrimitive.content.trim()) }.getOrNull()
            }?.toSet() ?: setOf(GeminiCapability.TEXT, GeminiCapability.STREAMING)
            ModelInfo(
                id = id,
                displayName = obj["displayName"]?.jsonPrimitive?.content ?: id,
                shortName = obj["shortName"]?.jsonPrimitive?.content ?: id,
                description = obj["description"]?.jsonPrimitive?.content.orEmpty(),
                headerSpecJson = obj["headerSpecJson"]?.jsonPrimitive?.content.orEmpty(),
                capabilities = caps,
                isAlwaysAvailable = obj["isAlwaysAvailable"]?.jsonPrimitive?.booleanOrNull ?: false,
                isLimitedTier = obj["isLimitedTier"]?.jsonPrimitive?.booleanOrNull ?: false
            )
        }
        parsed.forEach { modelsById[it.id] = it }
        return all()
    }

    companion object {
        // Editable baseline data table aligned with HanaokaYuzu/Gemini-API header JSPB payloads.
        val DEFAULT_MODELS_JSON = """
            [
              {
                "id": "gemini-4-helium",
                "displayName": "Gemini 4 Helium",
                "shortName": "Helium",
                "description": "Default fast Gemini 4 Helium model available on your session.",
                "headerSpecJson": "[1,null,null,null,\"56fdd199312815e2\",null,null,0,[4]]",
                "capabilities": ["TEXT","STREAMING","THINKING","VISION","IMAGE_GEN","IMAGE_EDIT","VOICEOVER","PODCAST","MUSIC"],
                "isAlwaysAvailable": true,
                "isLimitedTier": false
              },
              {
                "id": "gemini-4-hydrogen",
                "displayName": "Gemini 4 Hydrogen",
                "shortName": "Hydrogen",
                "description": "Fast tier available alongside limited reasoning models.",
                "headerSpecJson": "[1,null,null,null,\"56fdd199312815e2\",null,null,0,[4]]",
                "capabilities": ["TEXT","STREAMING","VISION","IMAGE_GEN","IMAGE_EDIT","VOICEOVER","PODCAST","MUSIC"],
                "isAlwaysAvailable": true,
                "isLimitedTier": false
              },
              {
                "id": "gemini-2.5-flash",
                "displayName": "Gemini 2.5 Flash",
                "shortName": "2.5 Flash",
                "description": "Fast responsive Gemini model on web session.",
                "headerSpecJson": "[1,null,null,null,\"71c2d248d3b102ff\",null,null,0,[4]]",
                "capabilities": ["TEXT","STREAMING","VISION","IMAGE_GEN","IMAGE_EDIT","MUSIC"],
                "isAlwaysAvailable": true,
                "isLimitedTier": false
              },
              {
                "id": "gemini-2.5-pro",
                "displayName": "Gemini 2.5 Pro",
                "shortName": "2.5 Pro",
                "description": "Deep reasoning and coding Gemini Pro tier.",
                "headerSpecJson": "[1,null,null,null,\"4af6c7f5da75d69d\",null,null,0,[4]]",
                "capabilities": ["TEXT","STREAMING","THINKING","VISION","IMAGE_GEN","IMAGE_EDIT"],
                "isAlwaysAvailable": false,
                "isLimitedTier": true
              },
              {
                "id": "gemini-3.0-pro",
                "displayName": "Gemini 3.0 Pro",
                "shortName": "3.0 Pro",
                "description": "High-capacity Gemini Pro session model.",
                "headerSpecJson": "[1,null,null,null,\"9d8ca3786ebdfbea\",null,null,0,[4]]",
                "capabilities": ["TEXT","STREAMING","THINKING","VISION","IMAGE_GEN","IMAGE_EDIT","VOICEOVER","PODCAST","MUSIC"],
                "isAlwaysAvailable": false,
                "isLimitedTier": true
              },
              {
                "id": "gemini-deep-research",
                "displayName": "Deep Research",
                "shortName": "Deep Research",
                "description": "Multi-step research synthesis on your Gemini web session.",
                "headerSpecJson": "[1,null,null,null,\"9d8ca3786ebdfbea\",null,null,0,[4]]",
                "capabilities": ["TEXT","STREAMING","THINKING","EXTENSIONS"],
                "isAlwaysAvailable": false,
                "isLimitedTier": true
              }
            ]
        """.trimIndent()
    }
}
