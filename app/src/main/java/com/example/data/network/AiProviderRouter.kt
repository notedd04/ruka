package com.example.data.network

import com.example.data.local.AiProviderKeyEntity
import com.example.data.local.PersonaEntity
import com.example.domain.model.AiChatResultHolder
import com.example.domain.model.AiModelOption
import com.example.domain.model.AiProviderType
import com.example.domain.model.DiscordEmbedDraft
import com.example.domain.model.EmbedFieldDraft
import com.example.domain.model.GeneratedEmbedOutcome
import com.example.domain.model.ModelPriceTier
import com.example.domain.model.ReasoningEffort
import com.example.domain.model.SandboxMessage
import com.example.domain.model.StudioAiImageMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.io.BufferedReader
import java.io.EOFException
import java.io.IOException
import java.io.InputStreamReader
import java.net.SocketTimeoutException
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

data class AiChatResult(
    val success: Boolean,
    val text: String = "",
    val reasoningText: String = "",
    val latencyMs: Long = 0,
    val modelUsed: String = "",
    val errorMessage: String? = null,
    val finishReason: String = ""
)

class AiProviderRouter {

    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .writeTimeout(25, TimeUnit.SECONDS)
        .build()

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    private val modelListCache = ConcurrentHashMap<String, List<AiModelOption>>()
    private val modelMetaById = ConcurrentHashMap<String, AiModelOption>()

    private fun isLikelyTextChatModel(modelId: String): Boolean =
        ChatModelCompatibilityPolicy.isTextChatModel(modelId)

    fun explainUserFacingFailure(errorMessage: String?, providerLabel: String): String =
        ChatModelCompatibilityPolicy.explainFailure(errorMessage, providerLabel)

    fun getCachedModels(provider: AiProviderType, baseUrl: String = provider.defaultBaseUrl): List<AiModelOption> {
        val cleanBase = baseUrl.ifBlank { provider.defaultBaseUrl }.trimEnd('/')
        return modelListCache["${provider.name}|$cleanBase"]
            ?: modelListCache.entries.firstOrNull { it.key.startsWith("${provider.name}|") }?.value
            ?: emptyList()
    }

    fun getCachedModelMeta(modelId: String): AiModelOption? = modelMetaById[modelId.trim()]

    fun buildPersonaSystemPrompt(persona: PersonaEntity): String {
        val warmthDesc = when {
            persona.warmth >= 0.75f -> "very warm, welcoming, and emotionally expressive"
            persona.warmth >= 0.45f -> "balanced, approachable, and friendly"
            else -> "cool, detached, and concise"
        }
        val humorDesc = when {
            persona.humor >= 0.7f -> "playful, witty, and comfortable using clever banter"
            persona.humor >= 0.35f -> "occasionally lighthearted when natural"
            else -> "serious and focused with minimal jokes"
        }
        val strictDesc = when {
            persona.strictness >= 0.7f -> "firm on boundaries, rules, and precision"
            persona.strictness >= 0.4f -> "moderately structured and direct"
            else -> "relaxed, easygoing, and flexible"
        }
        return buildString {
            append(persona.systemPrompt.trim())
            append("\n\nPersonality calibration:")
            append("\n- Demeanor: $warmthDesc")
            append("\n- Humor style: $humorDesc")
            append("\n- Discipline/tone: $strictDesc")
            append("\n- Keep Discord replies crisp, readable, and under 1800 characters unless asked for deep detail.")
        }
    }

    suspend fun pingProvider(
        keyEntity: AiProviderKeyEntity,
        apiKey: String
    ): AiChatResult {
        val dummyPersona = PersonaEntity(
            name = "Ping",
            tagline = "",
            systemPrompt = "You are a connectivity probe. Reply with exactly: OK",
            temperature = 0.1f
        )
        return sendChat(
            keyEntity = keyEntity,
            apiKey = apiKey,
            modelOverride = keyEntity.defaultModel,
            persona = dummyPersona,
            history = emptyList(),
            userPrompt = "Reply with OK.",
            maxTokens = 48,
            reasoningEffort = ReasoningEffort.OFF
        )
    }

    suspend fun sendChat(
        keyEntity: AiProviderKeyEntity,
        apiKey: String,
        modelOverride: String?,
        persona: PersonaEntity,
        history: List<SandboxMessage>,
        userPrompt: String,
        maxTokens: Int = 700,
        reasoningEffort: ReasoningEffort = ReasoningEffort.AUTO,
        onReasoningStream: ((String) -> Unit)? = null,
        onAnswerStream: ((String) -> Unit)? = null
    ): AiChatResult = withContext(Dispatchers.IO) {
        val provider = runCatching { AiProviderType.valueOf(keyEntity.providerType) }
            .getOrDefault(AiProviderType.OPENROUTER)
        val cleanApiKey = apiKey.trim()
        var model = ChatModelCompatibilityPolicy.normalizeModelId(
            provider,
            modelOverride?.takeIf { it.isNotBlank() } ?: keyEntity.defaultModel
        )
        if (model.isBlank()) {
            val cached = getCachedModels(provider, keyEntity.baseUrl)
            model = ChatModelCompatibilityPolicy.pickPreferredDefaultModel(provider, cached)?.id
                ?: fetchAvailableModels(provider, keyEntity.baseUrl, cleanApiKey)
                    .getOrNull()
                    ?.let { fetched -> ChatModelCompatibilityPolicy.pickPreferredDefaultModel(provider, fetched)?.id }
                    .orEmpty()
        }
        if (model.isBlank()) {
            return@withContext AiChatResult(
                success = false,
                errorMessage = "No model selected for ${keyEntity.label}. Open Browse Models to pick a live model."
            )
        }

        if (!isLikelyTextChatModel(model)) {
            return@withContext AiChatResult(
                success = false,
                modelUsed = model,
                errorMessage = "'$model' is not a text-chat completion model. Choose a text/chat model in Browse Models."
            )
        }

        val systemText = buildPersonaSystemPrompt(persona)
        val startMs = System.currentTimeMillis()
        val modelMeta = getCachedModelMeta(model)
        var latestStreamedAnswer = ""
        var latestStreamedReasoning = ""
        val answerCallback: ((String) -> Unit)? = onAnswerStream?.let { downstream ->
            { snapshot ->
                latestStreamedAnswer = snapshot
                downstream(snapshot)
            }
        }
        val reasoningCallback: ((String) -> Unit)? = onReasoningStream?.let { downstream ->
            { snapshot ->
                latestStreamedReasoning = snapshot
                downstream(snapshot)
            }
        }

        suspend fun executeAttempt(): AiChatResult = when (provider) {
            AiProviderType.ANTHROPIC -> callAnthropic(
                baseUrl = keyEntity.baseUrl.ifBlank { provider.defaultBaseUrl }.trim(),
                apiKey = cleanApiKey,
                model = model,
                systemPrompt = systemText,
                history = history,
                userPrompt = userPrompt,
                temperature = persona.temperature,
                maxTokens = maxTokens,
                reasoningEffort = reasoningEffort,
                onReasoningStream = reasoningCallback,
                onAnswerStream = answerCallback
            )
            AiProviderType.GEMINI -> callGeminiRest(
                baseUrl = keyEntity.baseUrl.ifBlank { provider.defaultBaseUrl },
                apiKey = cleanApiKey,
                model = model,
                systemPrompt = systemText,
                history = history,
                userPrompt = userPrompt,
                temperature = persona.temperature,
                maxTokens = maxTokens,
                reasoningEffort = reasoningEffort,
                modelSupportsReasoning = modelMeta?.supportsReasoning == true,
                onReasoningStream = reasoningCallback,
                onAnswerStream = answerCallback
            )
            else -> callOpenAiCompatible(
                provider = provider,
                baseUrl = keyEntity.baseUrl.ifBlank { provider.defaultBaseUrl }.trim(),
                apiKey = cleanApiKey,
                model = model,
                systemPrompt = systemText,
                history = history,
                userPrompt = userPrompt,
                temperature = persona.temperature,
                maxTokens = maxTokens,
                reasoningEffort = reasoningEffort,
                modelSupportsReasoning = modelMeta?.supportsReasoning == true,
                onReasoningStream = reasoningCallback,
                onAnswerStream = answerCallback
            )
        }

        var lastException: Exception? = null
        for (attempt in 0..1) {
            try {
                val responseTuple = executeAttempt()
                val elapsed = System.currentTimeMillis() - startMs
                return@withContext responseTuple.copy(
                    text = responseTuple.text.ifBlank { latestStreamedAnswer },
                    reasoningText = responseTuple.reasoningText.ifBlank { latestStreamedReasoning },
                    latencyMs = elapsed,
                    modelUsed = model
                )
            } catch (e: Exception) {
                lastException = e
                val transientDrop = e is SocketTimeoutException || e is EOFException || e is IOException
                val canRetry = attempt == 0 &&
                    transientDrop &&
                    latestStreamedAnswer.isBlank() &&
                    latestStreamedReasoning.isBlank()
                if (!canRetry) break
            }
        }
        val elapsed = System.currentTimeMillis() - startMs
        AiChatResult(
            success = false,
            text = latestStreamedAnswer,
            reasoningText = latestStreamedReasoning,
            latencyMs = elapsed,
            modelUsed = model,
            errorMessage = lastException?.message ?: "Network error contacting ${provider.displayName}"
        )
    }

    suspend fun sendChatWithFailover(
        primaryKey: AiProviderKeyEntity,
        primaryApiKey: String,
        modelOverride: String?,
        persona: PersonaEntity,
        history: List<SandboxMessage>,
        userPrompt: String,
        fallbackPairs: List<Pair<AiProviderKeyEntity, String>>,
        maxTokens: Int = 700,
        reasoningEffort: ReasoningEffort = ReasoningEffort.AUTO,
        onReasoningStream: ((String) -> Unit)? = null,
        onAnswerStream: ((String) -> Unit)? = null
    ): AiChatResult {
        val first = sendChat(
            keyEntity = primaryKey,
            apiKey = primaryApiKey,
            modelOverride = modelOverride,
            persona = persona,
            history = history,
            userPrompt = userPrompt,
            maxTokens = maxTokens,
            reasoningEffort = reasoningEffort,
            onReasoningStream = onReasoningStream,
            onAnswerStream = onAnswerStream
        )
        // A partial stream is valuable progress. Do not immediately launch a second
        // billable generation and overwrite that visible output with a fallback stream.
        if (first.success || first.text.isNotBlank() || first.reasoningText.isNotBlank() || fallbackPairs.isEmpty()) return first

        for ((fbKey, fbSecret) in fallbackPairs) {
            if (fbKey.id == primaryKey.id || fbSecret.isBlank()) continue
            val retry = sendChat(
                keyEntity = fbKey,
                apiKey = fbSecret,
                modelOverride = fbKey.defaultModel,
                persona = persona,
                history = history,
                userPrompt = userPrompt,
                maxTokens = maxTokens,
                reasoningEffort = reasoningEffort,
                onReasoningStream = onReasoningStream,
                onAnswerStream = onAnswerStream
            )
            if (retry.success) {
                return retry.copy(modelUsed = "${retry.modelUsed} (failover: ${fbKey.label})")
            }
        }
        return first
    }

    suspend fun fetchAvailableModels(
        provider: AiProviderType,
        baseUrl: String,
        apiKey: String
    ): Result<List<AiModelOption>> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanBase = baseUrl.ifBlank { provider.defaultBaseUrl }.trimEnd('/')
            if (!provider.supportsPublicCatalog && apiKey.isBlank()) {
                error("Enter your ${provider.displayName} API key first to retrieve its live models.")
            }

            val cleanKey = apiKey.trim()
            val retrieved: List<AiModelOption> = when (provider) {
                AiProviderType.ANTHROPIC -> fetchAnthropicModels(cleanBase, cleanKey)
                AiProviderType.GEMINI -> fetchGeminiModels(
                    ChatModelCompatibilityPolicy.normalizeGeminiBaseUrl(cleanBase),
                    cleanKey
                )
                else -> fetchOpenAiCompatModels(provider, cleanBase, cleanKey)
            }

            if (retrieved.isEmpty()) {
                error("${provider.displayName} returned an empty model list for this endpoint.")
            }

            val sorted = ChatModelCompatibilityPolicy.sortCatalogModels(provider, retrieved)
            modelListCache["${provider.name}|$cleanBase"] = sorted
            sorted.forEach { m -> modelMetaById[m.id] = m }
            sorted
        }
    }

    private fun fetchAnthropicModels(cleanBase: String, apiKey: String): List<AiModelOption> {
        val modelsUrl = cleanBase.removeSuffix("/messages") + "/models?limit=100"
        val req = Request.Builder()
            .url(modelsUrl)
            .get()
            .header("x-api-key", apiKey)
            .header("anthropic-version", "2023-06-01")
            .build()
        client.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) error(parseErrorMessage(raw, "Anthropic HTTP ${resp.code}"))
            val arr = JSONObject(raw).optJSONArray("data") ?: JSONArray()
            return buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optString("id", "").trim()
                    if (id.isBlank() || !isLikelyTextChatModel(id)) continue
                    val display = obj.optString("display_name", id).ifBlank { id }
                    val ctx = obj.optInt("context_window", obj.optInt("max_tokens", 0))
                    val caps = obj.optJSONObject("capabilities")
                    val reasoning = caps?.optBoolean("thinking", false) == true ||
                        caps?.optBoolean("reasoning", false) == true
                    val vision = caps?.optBoolean("vision", false) == true
                    val tools = caps?.optBoolean("tool_use", false) == true
                    add(
                        AiModelOption(
                            id = id,
                            displayName = display,
                            priceTier = ModelPriceTier.UNKNOWN,
                            priceLabel = "",
                            contextWindow = formatContextTokens(ctx),
                            supportsReasoning = reasoning,
                            supportsVision = vision,
                            supportsTools = tools
                        )
                    )
                }
            }
        }
    }

    private fun fetchGeminiModels(cleanBase: String, apiKey: String): List<AiModelOption> {
        val url = "${ChatModelCompatibilityPolicy.normalizeGeminiBaseUrl(cleanBase)}/models?pageSize=200&key=${apiKey.trim()}"
        val req = Request.Builder().url(url).get().build()
        client.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) error(parseErrorMessage(raw, "Gemini HTTP ${resp.code}"))
            val arr = JSONObject(raw).optJSONArray("models") ?: JSONArray()
            return buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val methods = obj.optJSONArray("supportedGenerationMethods")
                    val supportsChat = if (methods != null) {
                        (0 until methods.length()).any { idx ->
                            methods.optString(idx) == "generateContent"
                        }
                    } else false
                    if (!supportsChat) continue

                    val cleanId = obj.optString("name", "").removePrefix("models/").trim()
                    if (cleanId.isBlank() || !isLikelyTextChatModel(cleanId)) continue
                    val display = obj.optString("displayName", cleanId).ifBlank { cleanId }
                    val limit = obj.optInt("inputTokenLimit", 0)
                    val thinking = obj.optBoolean("thinking", false)
                    add(
                        AiModelOption(
                            id = cleanId,
                            displayName = display,
                            priceTier = ModelPriceTier.UNKNOWN,
                            priceLabel = "",
                            contextWindow = formatContextTokens(limit),
                            supportsReasoning = thinking,
                            supportsVision = true,
                            supportsTools = true
                        )
                    )
                }
            }
        }
    }

    private fun fetchOpenAiCompatModels(
        provider: AiProviderType,
        cleanBase: String,
        apiKey: String
    ): List<AiModelOption> {
        val rootBase = cleanBase
            .removeSuffix("/chat/completions")
            .removeSuffix("/completions")
        val primaryModelsUrl = "$rootBase/models"

        fun executeModelsRequest(url: String): Pair<Int, String> {
            val reqBuilder = Request.Builder().url(url).get()
            if (apiKey.isNotBlank()) reqBuilder.header("Authorization", "Bearer $apiKey")
            if (provider == AiProviderType.OPENROUTER) {
                reqBuilder.header("HTTP-Referer", "https://ruka.companion.app")
                reqBuilder.header("X-Title", "Ruka Discord Companion")
            }
            return client.newCall(reqBuilder.build()).execute().use { resp ->
                resp.code to resp.body?.string().orEmpty()
            }
        }

        var (code, raw) = executeModelsRequest(primaryModelsUrl)
        if (code == 404 && !rootBase.endsWith("/v1")) {
            val (v1Code, v1Raw) = executeModelsRequest("$rootBase/v1/models")
            if (v1Code in 200..299) {
                code = v1Code
                raw = v1Raw
            }
        }

        if (code !in 200..299) {
            if (provider == AiProviderType.CUSTOM) {
                val ollama = runCatching { fetchOllamaTags(rootBase.removeSuffix("/v1"), apiKey) }.getOrNull()
                if (!ollama.isNullOrEmpty()) return ollama
            }
            error(parseErrorMessage(raw, "${provider.displayName} HTTP $code"))
        }

        val parsedRoot = JSONTokener(raw).nextValue()
        val arr = when (parsedRoot) {
            is JSONObject -> parsedRoot.optJSONArray("data") ?: parsedRoot.optJSONArray("models") ?: JSONArray()
            is JSONArray -> parsedRoot
            else -> JSONArray()
        }

        return buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id", obj.optString("name", "")).trim()
                if (id.isBlank() || !isLikelyTextChatModel(id)) continue
                if (obj.has("active") && !obj.optBoolean("active", true)) continue
                val modelType = obj.optString("type", "")
                if (modelType.isNotBlank() && modelType !in listOf("chat", "language", "text")) continue

                val display = obj.optString("display_name", obj.optString("name", id)).ifBlank { id }
                val topProv = obj.optJSONObject("top_provider")
                val ctx = obj.optInt(
                    "context_length",
                    obj.optInt(
                        "context_window",
                        obj.optInt("max_context_length", topProv?.optInt("context_length", 0) ?: 0)
                    )
                )

                val (priceTier, priceLabel) = extractPricingFromModelJson(provider, obj.optJSONObject("pricing"))

                val paramsArr = obj.optJSONArray("supported_parameters")
                val paramSet = buildSet {
                    if (paramsArr != null) {
                        for (p in 0 until paramsArr.length()) {
                            add(paramsArr.optString(p).lowercase())
                        }
                    }
                }
                val caps = obj.optJSONObject("capabilities")
                val arch = obj.optJSONObject("architecture")
                val inputMods = arch?.optJSONArray("input_modalities")
                val hasVisionMod = if (inputMods != null) {
                    (0 until inputMods.length()).any { inputMods.optString(it).equals("image", ignoreCase = true) }
                } else {
                    arch?.optString("modality", "")?.contains("image", ignoreCase = true) == true
                }

                val supportsReasoning = paramSet.contains("reasoning") ||
                    paramSet.contains("include_reasoning") ||
                    paramSet.contains("reasoning_effort") ||
                    obj.optBoolean("supports_reasoning", false) ||
                    caps?.optBoolean("reasoning", false) == true ||
                    caps?.optBoolean("thinking", false) == true
                val supportsVision = hasVisionMod ||
                    caps?.optBoolean("vision", false) == true ||
                    obj.optBoolean("supports_vision", false) ||
                    obj.optBoolean("supports_image_input", false)
                val supportsTools = paramSet.contains("tools") ||
                    caps?.optBoolean("function_calling", false) == true ||
                    caps?.optBoolean("tools", false) == true ||
                    obj.optBoolean("supports_tools", false)

                add(
                    AiModelOption(
                        id = id,
                        displayName = display,
                        priceTier = priceTier,
                        priceLabel = priceLabel,
                        contextWindow = formatContextTokens(ctx),
                        supportsReasoning = supportsReasoning,
                        supportsVision = supportsVision,
                        supportsTools = supportsTools
                    )
                )
            }
        }
    }

    private fun fetchOllamaTags(hostBase: String, apiKey: String): List<AiModelOption> {
        val url = "${hostBase.trimEnd('/')}/api/tags"
        val reqBuilder = Request.Builder().url(url).get()
        if (apiKey.isNotBlank()) reqBuilder.header("Authorization", "Bearer $apiKey")
        client.newCall(reqBuilder.build()).execute().use { resp ->
            if (!resp.isSuccessful) return emptyList()
            val raw = resp.body?.string().orEmpty()
            val arr = JSONObject(raw).optJSONArray("models") ?: return emptyList()
            return buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val name = obj.optString("name", "").trim()
                    if (name.isBlank()) continue
                    val details = obj.optJSONObject("details")
                    val paramSize = details?.optString("parameter_size", "").orEmpty()
                    add(
                        AiModelOption(
                            id = name,
                            displayName = if (paramSize.isNotBlank()) "$name ($paramSize)" else name,
                            priceTier = ModelPriceTier.FREE,
                            priceLabel = "Self-hosted"
                        )
                    )
                }
            }
        }
    }

    private fun extractPricingFromModelJson(
        provider: AiProviderType,
        pricing: JSONObject?
    ): Pair<ModelPriceTier, String> {
        if (pricing == null) return ModelPriceTier.UNKNOWN to ""

        val promptPerToken = pricing.optString("prompt", "").toDoubleOrNull()
        val compPerToken = pricing.optString("completion", "").toDoubleOrNull()
        if (promptPerToken != null && compPerToken != null) {
            if (promptPerToken < 0.0 || compPerToken < 0.0) {
                return ModelPriceTier.UNKNOWN to ""
            }
            if (promptPerToken == 0.0 && compPerToken == 0.0) {
                return ModelPriceTier.FREE to "Free"
            }
            val in1M = promptPerToken * 1_000_000.0
            val out1M = compPerToken * 1_000_000.0
            return ModelPriceTier.PAID to "${formatUsd(in1M)} / ${formatUsd(out1M)} per 1M"
        }

        if (pricing.has("input") && pricing.has("output")) {
            val rawIn = pricing.optDouble("input", -1.0)
            val rawOut = pricing.optDouble("output", -1.0)
            if (rawIn >= 0.0 && rawOut >= 0.0) {
                if (rawIn == 0.0 && rawOut == 0.0) {
                    return ModelPriceTier.FREE to "Free"
                }
                val isAlreadyPerMillion = provider == AiProviderType.TOGETHER || rawIn >= 0.005 || rawOut >= 0.005
                val in1M = if (isAlreadyPerMillion) rawIn else rawIn * 1_000_000.0
                val out1M = if (isAlreadyPerMillion) rawOut else rawOut * 1_000_000.0
                return ModelPriceTier.PAID to "${formatUsd(in1M)} / ${formatUsd(out1M)} per 1M"
            }
        }

        return ModelPriceTier.UNKNOWN to ""
    }

    private fun formatUsd(perMillion: Double): String {
        return when {
            perMillion >= 10.0 -> "$" + String.format(Locale.US, "%.1f", perMillion)
            perMillion >= 0.1 -> "$" + String.format(Locale.US, "%.2f", perMillion)
            else -> "$" + String.format(Locale.US, "%.3f", perMillion)
        }
    }

    private fun formatContextTokens(tokens: Int): String = when {
        tokens >= 1_000_000 -> "${tokens / 1_000_000}M"
        tokens >= 1_000 -> "${tokens / 1_000}K"
        else -> ""
    }

    suspend fun generateStructuredEmbed(
        keyEntity: AiProviderKeyEntity,
        apiKey: String,
        modelOverride: String?,
        persona: PersonaEntity,
        topicPrompt: String,
        rulesPrompt: String = "",
        imageMode: StudioAiImageMode = StudioAiImageMode.AUTO,
        fallbackPairs: List<Pair<AiProviderKeyEntity, String>> = emptyList()
    ): Pair<AiChatResult, GeneratedEmbedOutcome?> {
        val imageRuleText = when (imageMode) {
            StudioAiImageMode.AUTO ->
                """You MUST decide whether an AI-generated image adds value to this Discord post.
                Set "image_mode" to "banner" (16:9 wide hero art for hype announcements, events, memes, giveaways, gaming), "thumbnail" (1:1 square icon/emblem for profiles, status, updates, guides), or "none" (when clean text/rules without an image looks better).
                If "image_mode" is "banner" or "thumbnail", provide a rich visual scene prompt in "image_prompt" (otherwise leave "image_prompt" empty "")."""
            StudioAiImageMode.BANNER ->
                """The user explicitly wants a 16:9 banner image: set "image_mode" to "banner" and write a vivid scene prompt in "image_prompt"."""
            StudioAiImageMode.THUMBNAIL ->
                """The user explicitly wants a 1:1 thumbnail image: set "image_mode" to "thumbnail" and write a concise emblem/subject prompt in "image_prompt"."""
            StudioAiImageMode.NONE ->
                """The user explicitly wants NO image: set "image_mode" to "none" and "image_prompt" to ""."""
        }

        val systemInstruction = PersonaEntity(
            name = persona.name,
            tagline = persona.tagline,
            systemPrompt = buildString {
                append(persona.systemPrompt)
                append(
                    """
                    
                    You are crafting a Discord announcement/embed in Ruka Studio.
                    $imageRuleText
                    Respond ONLY with valid JSON (no markdown fences) matching:
                    {
                      "content": "optional short message outside embed (can mention role or @everyone if asked)",
                      "title": "concise punchy embed title (max 120 chars)",
                      "description": "rich formatted Discord markdown body",
                      "colorHex": "#5865F2",
                      "footer": "short footer note",
                      "image_mode": "banner | thumbnail | none",
                      "image_prompt": "vivid visual scene prompt for Pollinations AI if image_mode != none, else empty string",
                      "fields": [
                        {"name": "Field Title", "value": "Field content", "inline": true}
                      ]
                    }
                    """.trimIndent()
                )
            },
            warmth = persona.warmth,
            humor = persona.humor,
            strictness = persona.strictness,
            temperature = persona.temperature
        )

        val combinedPrompt = buildString {
            append("Topic / Task:\n$topicPrompt")
            if (rulesPrompt.isNotBlank()) {
                append("\n\nRules & Constraints to follow strictly:\n$rulesPrompt")
            }
        }

        val result = sendChatWithFailover(
            primaryKey = keyEntity,
            primaryApiKey = apiKey,
            modelOverride = modelOverride,
            persona = systemInstruction,
            history = emptyList(),
            userPrompt = combinedPrompt,
            fallbackPairs = fallbackPairs,
            maxTokens = 1400,
            reasoningEffort = ReasoningEffort.AUTO
        )

        if (!result.success) return result to null

        val cleaned = result.text
            .trim()
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()

        val parsedOutcome = runCatching {
            val start = cleaned.indexOf('{')
            val end = cleaned.lastIndexOf('}')
            val jsonSlice = if (start != -1 && end > start) cleaned.substring(start, end + 1) else cleaned
            val obj = JSONObject(jsonSlice)
            val colorStr = obj.optString("colorHex", "#5865F2").removePrefix("#")
            val colorInt = colorStr.toIntOrNull(16) ?: 0x5865F2
            val fieldsArr = obj.optJSONArray("fields") ?: JSONArray()
            val fields = buildList {
                for (i in 0 until minOf(fieldsArr.length(), 8)) {
                    val f = fieldsArr.getJSONObject(i)
                    add(
                        EmbedFieldDraft(
                            id = System.nanoTime() + i,
                            name = f.optString("name", ""),
                            value = f.optString("value", ""),
                            inline = f.optBoolean("inline", true)
                        )
                    )
                }
            }
            val decisionRaw = obj.optString("image_mode", "").lowercase().trim()
            val rawImgPrompt = obj.optString("image_prompt", "").trim()
            val resolvedDecision = when (imageMode) {
                StudioAiImageMode.NONE -> "none"
                StudioAiImageMode.BANNER -> "banner"
                StudioAiImageMode.THUMBNAIL -> "thumbnail"
                StudioAiImageMode.AUTO -> when {
                    decisionRaw == "banner" || decisionRaw == "thumbnail" || decisionRaw == "none" -> decisionRaw
                    rawImgPrompt.isNotBlank() -> "banner"
                    else -> "none"
                }
            }
            val draft = DiscordEmbedDraft(
                content = obj.optString("content", ""),
                hasEmbed = true,
                title = obj.optString("title", ""),
                description = obj.optString("description", ""),
                colorInt = colorInt,
                footerText = obj.optString("footer", "Crafted by Ruka"),
                includeTimestamp = true,
                fields = fields
            )
            GeneratedEmbedOutcome(
                chatResult = AiChatResultHolder(
                    success = result.success,
                    modelUsed = result.modelUsed,
                    latencyMs = result.latencyMs,
                    errorMessage = result.errorMessage
                ),
                draft = draft,
                imageDecision = resolvedDecision,
                imagePrompt = if (resolvedDecision == "none") "" else rawImgPrompt
            )
        }.getOrNull()

        return result to parsedOutcome
    }

    private fun isOpenAiReasoningId(model: String): Boolean {
        val short = model.substringAfterLast('/').lowercase()
        return short.startsWith("o1") ||
            short.startsWith("o3") ||
            short.startsWith("o4") ||
            short.startsWith("gpt-5")
    }

    private fun extractOpenAiMessageContent(msg: JSONObject?): String {
        if (msg == null) return ""
        val rawField = msg.opt("content") ?: return ""
        return when (rawField) {
            is String -> rawField
            is JSONArray -> buildString {
                for (i in 0 until rawField.length()) {
                    val part = rawField.opt(i)
                    when (part) {
                        is String -> append(part)
                        is JSONObject -> {
                            val txt = part.optString("text", part.optString("content", ""))
                            if (txt.isNotEmpty()) append(txt)
                        }
                    }
                }
            }
            else -> ""
        }
    }

    private fun callOpenAiCompatible(
        provider: AiProviderType,
        baseUrl: String,
        apiKey: String,
        model: String,
        systemPrompt: String,
        history: List<SandboxMessage>,
        userPrompt: String,
        temperature: Float,
        maxTokens: Int,
        reasoningEffort: ReasoningEffort,
        modelSupportsReasoning: Boolean,
        onReasoningStream: ((String) -> Unit)?,
        onAnswerStream: ((String) -> Unit)?,
        stripOptionalParams: Boolean = false
    ): AiChatResult {
        val useStream = onReasoningStream != null || onAnswerStream != null
        val isOSeries = provider == AiProviderType.OPENAI && isOpenAiReasoningId(model)
        val effectiveTokens = if (!stripOptionalParams && reasoningEffort != ReasoningEffort.OFF &&
            (modelSupportsReasoning || isOSeries || model.contains("reasoner", true) || model.contains("-r1", true))
        ) {
            maxOf(maxTokens, 2400)
        } else maxTokens

        val normalizedTurns = ChatModelCompatibilityPolicy.normalizeTurnHistory(history, userPrompt, "assistant")
        val messages = JSONArray().apply {
            if (systemPrompt.isNotBlank()) {
                put(JSONObject().apply {
                    put("role", "system")
                    put("content", systemPrompt)
                })
            }
            normalizedTurns.forEach { (role, text) ->
                put(JSONObject().apply {
                    put("role", role)
                    put("content", text)
                })
            }
        }

        val bodyObj = JSONObject().apply {
            put("model", model)
            put("messages", messages)
            if (useStream) put("stream", true)
            if (isOSeries) {
                put("max_completion_tokens", effectiveTokens)
            } else {
                if (!stripOptionalParams) {
                    put("temperature", temperature.toDouble().coerceIn(0.0, 1.5))
                }
                put("max_tokens", effectiveTokens)
            }

            if (!stripOptionalParams) {
                if (provider == AiProviderType.OPENROUTER) {
                    when {
                        reasoningEffort == ReasoningEffort.OFF && modelSupportsReasoning -> {
                            put("reasoning", JSONObject().put("effort", "none"))
                        }
                        reasoningEffort != ReasoningEffort.AUTO && reasoningEffort != ReasoningEffort.OFF -> {
                            put("reasoning", JSONObject().put("effort", reasoningEffort.apiValue))
                        }
                        reasoningEffort == ReasoningEffort.AUTO && modelSupportsReasoning -> {
                            put("include_reasoning", true)
                        }
                    }
                } else if (reasoningEffort != ReasoningEffort.AUTO && reasoningEffort != ReasoningEffort.OFF) {
                    if (isOSeries || modelSupportsReasoning || provider in setOf(AiProviderType.OPENAI, AiProviderType.GROQ, AiProviderType.XAI)) {
                        put("reasoning_effort", reasoningEffort.apiValue)
                    }
                }
            }
        }

        val reqBuilder = Request.Builder()
            .url(baseUrl)
            .post(bodyObj.toString().toRequestBody(jsonMediaType))
            .header("Content-Type", "application/json")

        if (apiKey.isNotBlank()) {
            reqBuilder.header("Authorization", "Bearer $apiKey")
        }
        if (provider == AiProviderType.OPENROUTER) {
            reqBuilder.header("HTTP-Referer", "https://ruka.companion.app")
            reqBuilder.header("X-Title", "Ruka Discord Companion")
        }

        client.newCall(reqBuilder.build()).execute().use { resp ->
            val contentType = resp.header("Content-Type").orEmpty().lowercase()
            if (!resp.isSuccessful) {
                val raw = resp.body?.string().orEmpty()
                val errMsg = parseErrorMessage(raw, "HTTP ${resp.code}")
                val lowerErr = errMsg.lowercase()
                if (!stripOptionalParams && resp.code == 400 &&
                    ("reasoning" in lowerErr || "temperature" in lowerErr || "unsupported parameter" in lowerErr)
                ) {
                    return callOpenAiCompatible(
                        provider = provider,
                        baseUrl = baseUrl,
                        apiKey = apiKey,
                        model = model,
                        systemPrompt = systemPrompt,
                        history = history,
                        userPrompt = userPrompt,
                        temperature = temperature,
                        maxTokens = maxTokens,
                        reasoningEffort = ReasoningEffort.OFF,
                        modelSupportsReasoning = modelSupportsReasoning,
                        onReasoningStream = onReasoningStream,
                        onAnswerStream = onAnswerStream,
                        stripOptionalParams = true
                    )
                }
                return AiChatResult(success = false, errorMessage = "${provider.displayName}: $errMsg")
            }

            if (useStream && contentType.contains("text/event-stream")) {
                val streamBody = resp.body ?: return AiChatResult(success = false, errorMessage = "Empty stream from ${provider.displayName}")
                val reasoningBuf = StringBuilder()
                val rawContentBuf = StringBuilder()
                val thinkParser = ThinkTagStreamSplitter()
                var finishReason = ""

                BufferedReader(InputStreamReader(streamBody.byteStream())).use { reader ->
                    var line: String?
                    while (reader.readLine().also { line = it } != null) {
                        val trimmed = line?.trim().orEmpty()
                        if (!trimmed.startsWith("data:")) continue
                        val payload = trimmed.removePrefix("data:").trim()
                        if (payload == "[DONE]" || payload.isBlank()) continue

                        val chunk = runCatching { JSONObject(payload) }.getOrNull() ?: continue
                        val errObj = chunk.optJSONObject("error")
                        if (errObj != null) {
                            return AiChatResult(
                                success = false,
                                text = rawContentBuf.toString(),
                                reasoningText = reasoningBuf.toString(),
                                errorMessage = "${provider.displayName}: ${errObj.optString("message", "Stream error")}"
                            )
                        }
                        val choice = chunk.optJSONArray("choices")?.optJSONObject(0) ?: continue
                        val observedFinishReason = choice.optString("finish_reason", "")
                        if (observedFinishReason.isNotBlank() && observedFinishReason != "null") {
                            finishReason = observedFinishReason
                        }
                        val delta = choice.optJSONObject("delta") ?: JSONObject()
                        val rChunk = extractReasoningDelta(delta)
                        if (rChunk.isNotEmpty()) {
                            reasoningBuf.append(rChunk)
                            onReasoningStream?.invoke(reasoningBuf.toString())
                        }
                        val cChunk = extractOpenAiMessageContent(delta)
                        if (cChunk.isNotEmpty()) {
                            val (inlineThought, inlineAnswer) = thinkParser.feed(cChunk)
                            if (inlineThought.isNotEmpty()) {
                                reasoningBuf.append(inlineThought)
                                onReasoningStream?.invoke(reasoningBuf.toString())
                            }
                            if (inlineAnswer.isNotEmpty()) {
                                rawContentBuf.append(inlineAnswer)
                                onAnswerStream?.invoke(rawContentBuf.toString())
                            }
                        }
                    }
                }
                val (tailThought, tailAnswer) = thinkParser.flush()
                if (tailThought.isNotEmpty()) {
                    reasoningBuf.append(tailThought)
                    onReasoningStream?.invoke(reasoningBuf.toString())
                }
                if (tailAnswer.isNotEmpty()) {
                    rawContentBuf.append(tailAnswer)
                    onAnswerStream?.invoke(rawContentBuf.toString())
                }

                val finalAnswer = rawContentBuf.toString().trim()
                val finalReasoning = reasoningBuf.toString().trim()
                if (finalAnswer.isBlank()) {
                    val hint = if (finishReason.equals("content_filter", true)) "blocked by content_filter" else "Empty response"
                    return AiChatResult(
                        success = false,
                        reasoningText = finalReasoning,
                        errorMessage = "$hint from ${provider.displayName}",
                        finishReason = finishReason
                    )
                }
                val truncated = finishReason.equals("length", true) || finishReason.equals("max_tokens", true)
                return AiChatResult(
                    success = !truncated,
                    text = finalAnswer,
                    reasoningText = finalReasoning,
                    errorMessage = if (truncated) "The model reached its output limit before completing the response." else null,
                    finishReason = finishReason
                )
            } else {
                val raw = resp.body?.string().orEmpty()
                val json = JSONObject(raw)
                val choice = json.optJSONArray("choices")?.optJSONObject(0)
                val finishReason = choice?.optString("finish_reason", "").orEmpty()
                val msg = choice?.optJSONObject("message")
                val rawContent = extractOpenAiMessageContent(msg)
                val explicitReasoning = extractReasoningDelta(msg)
                val (inlineThought, strippedAnswer) = splitThinkTags(rawContent)
                val finalReasoning = buildString {
                    if (explicitReasoning.isNotBlank()) append(explicitReasoning.trim())
                    if (inlineThought.isNotBlank()) {
                        if (isNotEmpty()) append("\n\n")
                        append(inlineThought.trim())
                    }
                }.trim()
                val finalAnswer = strippedAnswer.trim()

                if (finalReasoning.isNotBlank()) onReasoningStream?.invoke(finalReasoning)
                if (finalAnswer.isNotBlank()) onAnswerStream?.invoke(finalAnswer)

                if (finalAnswer.isBlank()) {
                    return AiChatResult(
                        success = false,
                        reasoningText = finalReasoning,
                        errorMessage = "Empty response from ${provider.displayName}",
                        finishReason = finishReason
                    )
                }
                val truncated = finishReason.equals("length", true) || finishReason.equals("max_tokens", true)
                return AiChatResult(
                    success = !truncated,
                    text = finalAnswer,
                    reasoningText = finalReasoning,
                    errorMessage = if (truncated) "The model reached its output limit before completing the response." else null,
                    finishReason = finishReason
                )
            }
        }
    }

    private fun extractReasoningDelta(obj: JSONObject?): String {
        if (obj == null) return ""
        val direct = obj.optString("reasoning", "").ifEmpty {
            obj.optString("reasoning_content", "")
        }
        if (direct.isNotEmpty() && direct != "null") return direct
        val details = obj.optJSONArray("reasoning_details")
        if (details != null) {
            return buildString {
                for (i in 0 until details.length()) {
                    val item = details.optJSONObject(i) ?: continue
                    val txt = item.optString("text", item.optString("summary", ""))
                    if (txt.isNotEmpty() && txt != "null") append(txt)
                }
            }
        }
        return ""
    }

    private fun callAnthropic(
        baseUrl: String,
        apiKey: String,
        model: String,
        systemPrompt: String,
        history: List<SandboxMessage>,
        userPrompt: String,
        temperature: Float,
        maxTokens: Int,
        reasoningEffort: ReasoningEffort,
        onReasoningStream: ((String) -> Unit)?,
        onAnswerStream: ((String) -> Unit)?
    ): AiChatResult {
        val useStream = onReasoningStream != null || onAnswerStream != null
        val thinkingEnabled = reasoningEffort != ReasoningEffort.AUTO && reasoningEffort != ReasoningEffort.OFF
        val budgetTokens = when (reasoningEffort) {
            ReasoningEffort.LOW -> 1024
            ReasoningEffort.MEDIUM -> 4096
            ReasoningEffort.HIGH -> 8192
            else -> 2048
        }
        val effectiveMaxTokens = if (thinkingEnabled) maxOf(maxTokens, budgetTokens + 1024) else maxTokens

        val normalizedTurns = ChatModelCompatibilityPolicy.normalizeTurnHistory(history, userPrompt, "assistant")
        val messages = JSONArray().apply {
            normalizedTurns.forEach { (role, text) ->
                put(JSONObject().apply {
                    put("role", role)
                    put("content", text)
                })
            }
        }

        val bodyJson = JSONObject().apply {
            put("model", model)
            put("system", systemPrompt)
            put("messages", messages)
            put("max_tokens", effectiveMaxTokens)
            if (useStream) put("stream", true)
            if (thinkingEnabled) {
                put("temperature", 1.0)
                put("thinking", JSONObject().apply {
                    put("type", "enabled")
                    put("budget_tokens", budgetTokens)
                })
            } else {
                put("temperature", temperature.toDouble().coerceIn(0.0, 1.0))
            }
        }.toString()

        val request = Request.Builder()
            .url(baseUrl)
            .post(bodyJson.toRequestBody(jsonMediaType))
            .header("Content-Type", "application/json")
            .header("x-api-key", apiKey)
            .header("anthropic-version", "2023-06-01")
            .build()

        client.newCall(request).execute().use { resp ->
            val contentType = resp.header("Content-Type").orEmpty().lowercase()
            if (!resp.isSuccessful) {
                val raw = resp.body?.string().orEmpty()
                val errMsg = parseErrorMessage(raw, "HTTP ${resp.code}")
                return AiChatResult(success = false, errorMessage = "Anthropic: $errMsg")
            }

            if (useStream && contentType.contains("text/event-stream")) {
                val streamBody = resp.body ?: return AiChatResult(success = false, errorMessage = "Empty stream from Anthropic")
                val thinkingBuf = StringBuilder()
                val answerBuf = StringBuilder()
                var finishReason = ""
                BufferedReader(InputStreamReader(streamBody.byteStream())).use { reader ->
                    var line: String?
                    while (reader.readLine().also { line = it } != null) {
                        val trimmed = line?.trim().orEmpty()
                        if (!trimmed.startsWith("data:")) continue
                        val payload = trimmed.removePrefix("data:").trim()
                        val obj = runCatching { JSONObject(payload) }.getOrNull() ?: continue
                        if (obj.optString("type") == "message_delta") {
                            finishReason = obj.optJSONObject("delta")?.optString("stop_reason", finishReason).orEmpty().ifBlank { finishReason }
                        }
                        if (obj.optString("type") == "content_block_delta") {
                            val delta = obj.optJSONObject("delta") ?: continue
                            when (delta.optString("type")) {
                                "thinking_delta" -> {
                                    val t = delta.optString("thinking", "")
                                    if (t.isNotEmpty()) {
                                        thinkingBuf.append(t)
                                        onReasoningStream?.invoke(thinkingBuf.toString())
                                    }
                                }
                                "text_delta" -> {
                                    val t = delta.optString("text", "")
                                    if (t.isNotEmpty()) {
                                        answerBuf.append(t)
                                        onAnswerStream?.invoke(answerBuf.toString())
                                    }
                                }
                            }
                        }
                    }
                }
                val finalAnswer = answerBuf.toString().trim()
                val finalReasoning = thinkingBuf.toString().trim()
                if (finalAnswer.isBlank()) {
                    return AiChatResult(success = false, reasoningText = finalReasoning, errorMessage = "Empty response from Anthropic")
                }
                val truncated = finishReason.equals("max_tokens", true)
                return AiChatResult(
                    success = !truncated,
                    text = finalAnswer,
                    reasoningText = finalReasoning,
                    errorMessage = if (truncated) "The model reached its output limit before completing the response." else null,
                    finishReason = finishReason
                )
            } else {
                val raw = resp.body?.string().orEmpty()
                val json = JSONObject(raw)
                val contentArr = json.optJSONArray("content")
                val finishReason = json.optString("stop_reason", "")
                val thinkingBuf = StringBuilder()
                val answerBuf = StringBuilder()
                if (contentArr != null) {
                    for (i in 0 until contentArr.length()) {
                        val block = contentArr.optJSONObject(i) ?: continue
                        when (block.optString("type")) {
                            "thinking" -> thinkingBuf.append(block.optString("thinking", ""))
                            "text" -> answerBuf.append(block.optString("text", ""))
                        }
                    }
                }
                val text = answerBuf.toString().trim()
                val reasoning = thinkingBuf.toString().trim()
                if (reasoning.isNotBlank()) onReasoningStream?.invoke(reasoning)
                if (text.isNotBlank()) onAnswerStream?.invoke(text)
                if (text.isBlank()) {
                    return AiChatResult(success = false, reasoningText = reasoning, errorMessage = "Empty response from Anthropic")
                }
                val truncated = finishReason.equals("max_tokens", true)
                return AiChatResult(
                    success = !truncated,
                    text = text,
                    reasoningText = reasoning,
                    errorMessage = if (truncated) "The model reached its output limit before completing the response." else null,
                    finishReason = finishReason
                )
            }
        }
    }

    private fun callGeminiRest(
        baseUrl: String,
        apiKey: String,
        model: String,
        systemPrompt: String,
        history: List<SandboxMessage>,
        userPrompt: String,
        temperature: Float,
        maxTokens: Int,
        reasoningEffort: ReasoningEffort,
        modelSupportsReasoning: Boolean,
        onReasoningStream: ((String) -> Unit)?,
        onAnswerStream: ((String) -> Unit)?,
        allowThinkingConfig: Boolean = true,
        allowSystemInstruction: Boolean = true
    ): AiChatResult {
        val cleanBase = ChatModelCompatibilityPolicy.normalizeGeminiBaseUrl(baseUrl)
        val cleanModel = ChatModelCompatibilityPolicy.normalizeModelId(AiProviderType.GEMINI, model)
        val cleanKey = apiKey.trim()
        // Always stream SSE from Gemini so long thoughts send progressive chunks instead of holding
        // an idle HTTP socket open and dropping mid-thought on mobile networks.
        val url = "$cleanBase/models/$cleanModel:streamGenerateContent?alt=sse&key=$cleanKey"

        val effectiveUserPrompt = if (allowSystemInstruction || systemPrompt.isBlank()) {
            userPrompt
        } else {
            "[Instructions]\n$systemPrompt\n\n[Message]\n$userPrompt"
        }
        val normalizedTurns = ChatModelCompatibilityPolicy.normalizeTurnHistory(history, effectiveUserPrompt, "model")
        val contents = JSONArray().apply {
            normalizedTurns.forEach { (role, text) ->
                put(JSONObject().apply {
                    put("role", role)
                    put("parts", JSONArray().put(JSONObject().put("text", text)))
                })
            }
        }

        val shouldUseThinking = allowThinkingConfig &&
            ChatModelCompatibilityPolicy.supportsGeminiThinkingConfig(cleanModel, modelSupportsReasoning)
        val thinkingBudget = if (shouldUseThinking) {
            ChatModelCompatibilityPolicy.resolveGeminiThinkingBudget(
                modelId = cleanModel,
                effort = reasoningEffort,
                hasReasoningStream = onReasoningStream != null,
                requestedMaxTokens = maxTokens
            )
        } else null
        val includeThoughts = onReasoningStream != null && (thinkingBudget ?: 0) > 0
        val effectiveMaxTokens = if ((thinkingBudget ?: 0) > 0) {
            (maxTokens + (thinkingBudget ?: 0)).coerceIn(maxTokens, 8192)
        } else maxTokens

        val genConfig = JSONObject().apply {
            put("temperature", temperature.toDouble().coerceIn(0.0, 1.5))
            put("maxOutputTokens", effectiveMaxTokens)
            if (shouldUseThinking && thinkingBudget != null) {
                put("thinkingConfig", JSONObject().apply {
                    if (includeThoughts) put("includeThoughts", true)
                    put("thinkingBudget", thinkingBudget)
                })
            }
        }

        val bodyJson = JSONObject().apply {
            if (allowSystemInstruction && systemPrompt.isNotBlank()) {
                put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemPrompt))))
            }
            put("contents", contents)
            put("generationConfig", genConfig)
        }.toString()

        val request = Request.Builder()
            .url(url)
            .post(bodyJson.toRequestBody(jsonMediaType))
            .header("Content-Type", "application/json")
            .build()

        client.newCall(request).execute().use { resp ->
            val contentType = resp.header("Content-Type").orEmpty().lowercase()
            if (!resp.isSuccessful) {
                val raw = resp.body?.string().orEmpty()
                val errMsg = parseErrorMessage(raw, "HTTP ${resp.code}")
                val lowerErr = errMsg.lowercase()
                if (resp.code == 400) {
                    if (allowThinkingConfig && ("thinking" in lowerErr || "budget" in lowerErr)) {
                        return callGeminiRest(
                            baseUrl = baseUrl,
                            apiKey = cleanKey,
                            model = cleanModel,
                            systemPrompt = systemPrompt,
                            history = history,
                            userPrompt = userPrompt,
                            temperature = temperature,
                            maxTokens = maxTokens,
                            reasoningEffort = reasoningEffort,
                            modelSupportsReasoning = false,
                            onReasoningStream = onReasoningStream,
                            onAnswerStream = onAnswerStream,
                            allowThinkingConfig = false,
                            allowSystemInstruction = allowSystemInstruction
                        )
                    }
                    if (allowSystemInstruction && ("developer instruction" in lowerErr || "systeminstruction" in lowerErr || "system_instruction" in lowerErr)) {
                        return callGeminiRest(
                            baseUrl = baseUrl,
                            apiKey = cleanKey,
                            model = cleanModel,
                            systemPrompt = systemPrompt,
                            history = history,
                            userPrompt = userPrompt,
                            temperature = temperature,
                            maxTokens = maxTokens,
                            reasoningEffort = reasoningEffort,
                            modelSupportsReasoning = modelSupportsReasoning,
                            onReasoningStream = onReasoningStream,
                            onAnswerStream = onAnswerStream,
                            allowThinkingConfig = allowThinkingConfig,
                            allowSystemInstruction = false
                        )
                    }
                }
                return AiChatResult(success = false, errorMessage = "Gemini: $errMsg")
            }

            if (contentType.contains("text/event-stream")) {
                val streamBody = resp.body ?: return AiChatResult(success = false, errorMessage = "Empty stream from Gemini")
                val thinkingBuf = StringBuilder()
                val answerBuf = StringBuilder()
                var finishReason = ""
                var blockReason = ""
                BufferedReader(InputStreamReader(streamBody.byteStream())).use { reader ->
                    var line: String?
                    while (reader.readLine().also { line = it } != null) {
                        val trimmed = line?.trim().orEmpty()
                        if (!trimmed.startsWith("data:")) continue
                        val payload = trimmed.removePrefix("data:").trim()
                        if (payload.isBlank() || payload == "[DONE]") continue
                        val obj = runCatching { JSONObject(payload) }.getOrNull() ?: continue
                        val observedBlock = obj.optJSONObject("promptFeedback")?.optString("blockReason", "").orEmpty()
                        if (observedBlock.isNotBlank() && observedBlock != "null") {
                            blockReason = observedBlock
                        }
                        val errObj = obj.optJSONObject("error")
                        if (errObj != null) {
                            return AiChatResult(
                                success = false,
                                text = answerBuf.toString().trim(),
                                reasoningText = thinkingBuf.toString().trim(),
                                errorMessage = "Gemini: ${errObj.optString("message", "Stream error")}"
                            )
                        }
                        val candidate = obj.optJSONArray("candidates")?.optJSONObject(0)
                        val observedFinishReason = candidate?.optString("finishReason", "").orEmpty()
                        if (observedFinishReason.isNotBlank() && observedFinishReason != "null") {
                            finishReason = observedFinishReason
                        }
                        val parts = candidate
                            ?.optJSONObject("content")
                            ?.optJSONArray("parts")
                            ?: continue
                        for (i in 0 until parts.length()) {
                            val part = parts.optJSONObject(i) ?: continue
                            val txt = part.optString("text", "")
                            if (txt.isEmpty()) continue
                            if (part.optBoolean("thought", false)) {
                                thinkingBuf.append(txt)
                                onReasoningStream?.invoke(thinkingBuf.toString())
                            } else {
                                answerBuf.append(txt)
                                onAnswerStream?.invoke(answerBuf.toString())
                            }
                        }
                    }
                }
                val finalAnswer = answerBuf.toString().trim()
                val finalReasoning = thinkingBuf.toString().trim()
                if (finalAnswer.isBlank()) {
                    val reasonNote = when {
                        blockReason.isNotBlank() -> "Gemini blocked the request ($blockReason)"
                        finishReason.equals("SAFETY", true) || finishReason.equals("PROHIBITED_CONTENT", true) || finishReason.equals("RECITATION", true) ->
                            "Gemini blocked the response ($finishReason)"
                        finishReason.equals("MAX_TOKENS", true) -> "The model reached its output limit before producing text (max_tokens)."
                        else -> "Empty response from Gemini"
                    }
                    return AiChatResult(
                        success = false,
                        reasoningText = finalReasoning,
                        errorMessage = reasonNote,
                        finishReason = finishReason
                    )
                }
                val truncated = finishReason.equals("MAX_TOKENS", true)
                return AiChatResult(
                    success = !truncated,
                    text = finalAnswer,
                    reasoningText = finalReasoning,
                    errorMessage = if (truncated) "The model reached its output limit before completing the response." else null,
                    finishReason = finishReason
                )
            } else {
                val raw = resp.body?.string().orEmpty()
                val json = runCatching { JSONObject(raw) }.getOrNull()
                    ?: return AiChatResult(success = false, errorMessage = "Invalid JSON response from Gemini")
                val blockReason = json.optJSONObject("promptFeedback")?.optString("blockReason", "").orEmpty()
                val candidate = json.optJSONArray("candidates")?.optJSONObject(0)
                val finishReason = candidate?.optString("finishReason", "").orEmpty()
                val parts = candidate
                    ?.optJSONObject("content")
                    ?.optJSONArray("parts")
                val thinkingBuf = StringBuilder()
                val answerBuf = StringBuilder()
                if (parts != null) {
                    for (i in 0 until parts.length()) {
                        val part = parts.optJSONObject(i) ?: continue
                        val txt = part.optString("text", "")
                        if (txt.isEmpty()) continue
                        if (part.optBoolean("thought", false)) thinkingBuf.append(txt)
                        else answerBuf.append(txt)
                    }
                }
                val text = answerBuf.toString().trim()
                val reasoning = thinkingBuf.toString().trim()
                if (reasoning.isNotBlank()) onReasoningStream?.invoke(reasoning)
                if (text.isNotBlank()) onAnswerStream?.invoke(text)
                if (text.isBlank()) {
                    val reasonNote = when {
                        blockReason.isNotBlank() -> "Gemini blocked the request ($blockReason)"
                        finishReason.equals("SAFETY", true) || finishReason.equals("PROHIBITED_CONTENT", true) || finishReason.equals("RECITATION", true) ->
                            "Gemini blocked the response ($finishReason)"
                        finishReason.equals("MAX_TOKENS", true) -> "The model reached its output limit before producing text (max_tokens)."
                        else -> "Empty response from Gemini"
                    }
                    return AiChatResult(
                        success = false,
                        reasoningText = reasoning,
                        errorMessage = reasonNote,
                        finishReason = finishReason
                    )
                }
                val truncated = finishReason.equals("MAX_TOKENS", true)
                return AiChatResult(
                    success = !truncated,
                    text = text,
                    reasoningText = reasoning,
                    errorMessage = if (truncated) "The model reached its output limit before completing the response." else null,
                    finishReason = finishReason
                )
            }
        }
    }

    private fun splitThinkTags(input: String): Pair<String, String> {
        val regex = Regex("<think>(.*?)</think>", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
        val thoughts = regex.findAll(input).joinToString("\n") { it.groupValues[1].trim() }.trim()
        val answer = regex.replace(input, "").trim()
        return thoughts to answer
    }

    private class ThinkTagStreamSplitter {
        private val pending = StringBuilder()
        private var inThink = false

        fun feed(chunk: String): Pair<String, String> {
            pending.append(chunk)
            val thoughtOut = StringBuilder()
            val answerOut = StringBuilder()

            while (true) {
                if (!inThink) {
                    val startIdx = pending.indexOf("<think>", ignoreCase = true)
                    if (startIdx >= 0) {
                        answerOut.append(pending.substring(0, startIdx))
                        pending.delete(0, startIdx + "<think>".length)
                        inThink = true
                    } else {
                        val safeLen = maxOf(0, pending.length - 8)
                        if (safeLen > 0) {
                            answerOut.append(pending.substring(0, safeLen))
                            pending.delete(0, safeLen)
                        }
                        break
                    }
                } else {
                    val endIdx = pending.indexOf("</think>", ignoreCase = true)
                    if (endIdx >= 0) {
                        thoughtOut.append(pending.substring(0, endIdx))
                        pending.delete(0, endIdx + "</think>".length)
                        inThink = false
                    } else {
                        val safeLen = maxOf(0, pending.length - 9)
                        if (safeLen > 0) {
                            thoughtOut.append(pending.substring(0, safeLen))
                            pending.delete(0, safeLen)
                        }
                        break
                    }
                }
            }
            return thoughtOut.toString() to answerOut.toString()
        }

        fun flush(): Pair<String, String> {
            val rest = pending.toString()
            pending.clear()
            return if (inThink) rest to "" else "" to rest
        }
    }

    private fun parseErrorMessage(raw: String, fallback: String): String {
        return runCatching {
            val obj = JSONObject(raw)
            when {
                obj.has("error") -> {
                    val err = obj.get("error")
                    if (err is JSONObject) err.optString("message", fallback) else err.toString()
                }
                obj.has("message") -> obj.optString("message", fallback)
                else -> fallback
            }
        }.getOrDefault(fallback)
    }
}
