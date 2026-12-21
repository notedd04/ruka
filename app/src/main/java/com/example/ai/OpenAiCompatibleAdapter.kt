package com.example.ai

import com.example.core.security.EncryptedKeyVault
import com.example.core.security.SecretProviderKey
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.concurrent.TimeUnit

class OpenAiCompatibleAdapter(
    override val providerId: ProviderId,
    private val baseUrl: String,
    private val secretKey: SecretProviderKey?,
    private val keyVault: EncryptedKeyVault,
    private val seedModels: List<CatalogModel>,
    private val customBearerOverride: (() -> String)? = null,
    private val dynamicBaseUrlOverride: (() -> String?)? = null,
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(25, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()
) : ProviderAdapter {

    @Volatile
    private var cachedModels: List<CatalogModel> = emptyList()

    fun invalidateCatalogCache() {
        cachedModels = emptyList()
    }

    private fun resolveApiKey(): String {
        if (customBearerOverride != null) return customBearerOverride.invoke().trim()
        return secretKey?.let { keyVault.getKey(it) }.orEmpty()
    }

    private fun resolveBaseUrl(): String {
        val dynamic = dynamicBaseUrlOverride?.invoke()?.trim().orEmpty()
        return dynamic.ifBlank { baseUrl }.trimEnd('/')
    }

    override suspend fun checkHealth(): ProviderHealth {
        val key = resolveApiKey()
        val resolvedUrl = resolveBaseUrl()
        val isReady = key.isNotBlank() && resolvedUrl.isNotBlank() && !resolvedUrl.contains("{account_id}")
        val count = if (isReady) cachedModels.size else 0
        return ProviderHealth(
            providerId = providerId,
            configured = isReady,
            availableModelCount = count,
            statusMessage = when {
                isReady && count > 0 -> "Connected ($count live models)"
                isReady -> "API key configured — tap Refresh to discover models"
                key.isNotBlank() && resolvedUrl.contains("{account_id}") ->
                    "Use ACCOUNT_ID:API_TOKEN format for ${providerId.displayName}"
                else -> "Requires official ${providerId.displayName} API key in Settings or Secrets"
            }
        )
    }

    override suspend fun discoverModels(forceRefresh: Boolean): Result<List<CatalogModel>> =
        withContext(Dispatchers.IO) {
            val apiKey = resolveApiKey()
            val resolvedUrl = resolveBaseUrl()
            if (apiKey.isBlank() || resolvedUrl.isBlank() || resolvedUrl.contains("{account_id}") || !providerId.supportsDynamicDiscovery) {
                cachedModels = emptyList()
                return@withContext Result.success(emptyList())
            }
            if (!forceRefresh && cachedModels.isNotEmpty()) {
                return@withContext Result.success(cachedModels)
            }
            try {
                val req = Request.Builder()
                    .url("$resolvedUrl/models")
                    .header("Authorization", "Bearer $apiKey")
                    .header("Accept", "application/json")
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        return@withContext Result.success(cachedModels)
                    }
                    val body = resp.body?.string().orEmpty()
                    val data = JSONObject(body).optJSONArray("data") ?: JSONArray()
                    if (data.length() == 0) {
                        cachedModels = emptyList()
                        return@withContext Result.success(emptyList())
                    }

                    val discovered = (0 until data.length()).mapNotNull { i ->
                        val obj = data.optJSONObject(i) ?: return@mapNotNull null
                        val id = obj.optString("id").takeIf { it.isNotBlank() } ?: return@mapNotNull null
                        // Use seedModels ONLY to enrich metadata of live-returned IDs; never add unverified ghost models
                        val existing = seedModels.firstOrNull { it.id == id }
                        existing?.copy(isAvailable = true) ?: CatalogModel(
                            id = id,
                            providerId = providerId,
                            displayName = id,
                            description = "Discovered live via ${providerId.displayName} /models API",
                            contextLength = 128_000,
                            promptPricePerMillion = null,
                            completionPricePerMillion = null,
                            isFree = false,
                            isAvailable = true,
                            capabilities = inferCapabilities(id)
                        )
                    }.distinctBy { it.id }
                    cachedModels = discovered
                    Result.success(discovered)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                Result.success(cachedModels)
            }
        }

    override fun streamChat(request: NormalizedChatRequest): Flow<NormalizedStreamEvent> = flow {
        val apiKey = resolveApiKey()
        if (apiKey.isBlank()) {
            emit(
                NormalizedStreamEvent.Error(
                    "${providerId.displayName} API key is missing. Consumer subscriptions do not supply API credentials; configure an official key in Settings > API Key Vault."
                )
            )
            return@flow
        }

        val messagesJson = JSONArray()
        if (request.systemPrompt.isNotBlank()) {
            messagesJson.put(JSONObject().apply {
                put("role", "system")
                put("content", request.systemPrompt)
            })
        }
        val compacted = ConversationContextCompactor.compactForRequest(
            messages = request.messages,
            systemPrompt = request.systemPrompt,
            model = request.model
        )
        val imageAttachments = request.attachments.filter { it.bitmap != null }
        val lastUserIdx = compacted.turns.indexOfLast { it.role == "user" }
        compacted.turns.forEachIndexed { idx, turn ->
            val isLast = idx == lastUserIdx && turn.role == "user"
            val bodyText = if (isLast && request.attachments.any { !it.textSnippet.isNullOrBlank() }) {
                buildString {
                    append(turn.content)
                    request.attachments.filter { !it.textSnippet.isNullOrBlank() }.forEach {
                        append("\n\n[Attached: ${it.name}]\n${it.textSnippet}")
                    }
                }
            } else {
                turn.content
            }
            messagesJson.put(JSONObject().apply {
                put("role", turn.role)
                if (isLast && imageAttachments.isNotEmpty()) {
                    val parts = JSONArray()
                    parts.put(JSONObject().apply {
                        put("type", "text")
                        put("text", bodyText.ifBlank { "Inspect and analyze the attached image(s)." })
                    })
                    imageAttachments.forEach { att ->
                        val bmp = att.bitmap ?: return@forEach
                        val dataUrl = AttachmentMediaEncoder.toDataUrl(bmp)
                        parts.put(JSONObject().apply {
                            put("type", "image_url")
                            put("image_url", JSONObject().put("url", dataUrl))
                        })
                    }
                    put("content", parts)
                } else {
                    put("content", bodyText)
                }
            })
        }

        val parsedToolsArray = request.toolsSchemaJson?.takeIf { it.isNotBlank() }?.let {
            runCatching { JSONArray(it) }.getOrNull()?.takeIf { arr -> arr.length() > 0 }
        }
        val supportsReasoningEffort = request.enableHighThinking &&
            ModelCapability.REASONING in request.model.capabilities &&
            providerId != ProviderId.DEEPSEEK &&
            !request.model.id.contains("deepseek", ignoreCase = true)
        val isOpenAiReasoning = providerId == ProviderId.OPENAI && isOpenAiReasoningModel(request.model.id)
        val maxOutputTokens = ConversationContextCompactor.recommendedMaxOutputTokens(request.model, compacted.estimatedInputTokens)

        fun buildPayload(
            includeReasoningEffort: Boolean,
            includeTools: Boolean,
            useMaxCompletionTokens: Boolean,
            includeTemperature: Boolean
        ): JSONObject = JSONObject().apply {
            put("model", request.model.id)
            put("messages", messagesJson)
            put("stream", true)
            if (useMaxCompletionTokens) {
                put("max_completion_tokens", maxOutputTokens)
            } else {
                put("max_tokens", maxOutputTokens)
            }
            if (includeReasoningEffort) {
                put("reasoning_effort", "high")
            }
            if (includeTools && parsedToolsArray != null) {
                put("tools", parsedToolsArray)
            }
            if (includeTemperature) {
                request.temperature?.let { put("temperature", it.toDouble()) }
            }
        }

        val resolvedUrl = resolveBaseUrl()
        if (resolvedUrl.isBlank() || resolvedUrl.contains("{account_id}")) {
            emit(
                NormalizedStreamEvent.Error(
                    "${providerId.displayName} endpoint needs ACCOUNT_ID:API_TOKEN saved in Settings > Providers."
                )
            )
            return@flow
        }

        val textAcc = StringBuilder()
        val reasonAcc = StringBuilder()
        val toolCallIds = mutableMapOf<Int, String>()
        val toolCallNames = mutableMapOf<Int, StringBuilder>()
        val toolCallArgs = mutableMapOf<Int, StringBuilder>()
        var promptTokens = 0
        var cachedTokens = 0
        var outputTokens = 0
        var includeReasoningEffort = supportsReasoningEffort
        var includeTools = parsedToolsArray != null && request.model.supportsTools
        var useMaxCompletionTokens = isOpenAiReasoning
        var includeTemperature = !isOpenAiReasoning
        val startMs = System.currentTimeMillis()

        try {
            for (attemptIdx in 0..2) {
                val httpReq = Request.Builder()
                    .url("$resolvedUrl/chat/completions")
                    .header("Authorization", "Bearer $apiKey")
                    .header("Content-Type", "application/json")
                    .post(
                        buildPayload(
                            includeReasoningEffort = includeReasoningEffort,
                            includeTools = includeTools,
                            useMaxCompletionTokens = useMaxCompletionTokens,
                            includeTemperature = includeTemperature
                        ).toString().toRequestBody("application/json".toMediaType())
                    )
                    .build()

                var retryWithoutOptionalField = false
                client.newCall(httpReq).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        val err = resp.body?.string().orEmpty()
                        if (attemptIdx < 2 && (resp.code == 400 || resp.code == 422)) {
                            if (!useMaxCompletionTokens && err.contains("max_completion_tokens", ignoreCase = true)) {
                                useMaxCompletionTokens = true
                                retryWithoutOptionalField = true
                                return@use
                            }
                            if (includeTemperature && err.contains("temperature", ignoreCase = true)) {
                                includeTemperature = false
                                retryWithoutOptionalField = true
                                return@use
                            }
                            if (includeTools && (err.contains("tool", ignoreCase = true) || err.contains("function", ignoreCase = true))) {
                                includeTools = false
                                retryWithoutOptionalField = true
                                return@use
                            }
                            if (includeReasoningEffort && (err.contains("reasoning_effort", ignoreCase = true) ||
                                    err.contains("unsupported", ignoreCase = true) ||
                                    err.contains("unknown", ignoreCase = true))
                            ) {
                                includeReasoningEffort = false
                                retryWithoutOptionalField = true
                                return@use
                            }
                        }
                        val retryHdr = resp.header("Retry-After").orEmpty()
                        val retryMs = if (resp.code == 429) {
                            com.example.engine.CrashRecoveryCoordinator.parseRetryAfterMillis(retryHdr.ifBlank { null }, err)
                        } else null
                        emit(
                            NormalizedStreamEvent.Error(
                                message = ProviderTelemetryUtils.sanitizeHttpErrorBody(resp.code, err, providerId.displayName, request.model.displayName),
                                isRateLimit = resp.code == 429,
                                isUnavailable = resp.code in listOf(404, 500, 502, 503, 504),
                                statusCode = resp.code,
                                retryAfterMs = retryMs,
                                sourceHeader = if (retryHdr.isNotBlank()) "Retry-After: $retryHdr" else "",
                                routePath = "${providerId.id}_sse",
                                isTimeout = resp.code == 504
                            )
                        )
                        return@flow
                    }

                    val stream = resp.body?.byteStream() ?: run {
                        emit(NormalizedStreamEvent.Error("Empty response stream."))
                        return@flow
                    }
                    BufferedReader(InputStreamReader(stream)).use { reader ->
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val line = reader.readLine() ?: break
                            if (!line.startsWith("data:")) continue
                            val data = line.removePrefix("data:").trim()
                            if (data == "[DONE]" || data.isBlank()) continue
                            val json = try {
                                JSONObject(data)
                            } catch (_: Exception) {
                                continue
                            }
                            val errorObj = json.optJSONObject("error")
                            if (errorObj != null) {
                                val errCode = errorObj.opt("code")?.toString()?.toIntOrNull() ?: 0
                                val rawMsg = optStringNonNull(errorObj, "message").ifBlank { "${providerId.displayName} stream error." }
                                emit(
                                    NormalizedStreamEvent.Error(
                                        message = rawMsg,
                                        isRateLimit = errCode == 429 || rawMsg.contains("rate limit", ignoreCase = true),
                                        isUnavailable = errCode in listOf(404, 500, 502, 503, 504),
                                        statusCode = errCode.takeIf { it in 400..599 } ?: 0,
                                        routePath = "${providerId.id}_sse",
                                        isTimeout = errCode == 504
                                    )
                                )
                                return@flow
                            }
                            json.optJSONObject("usage")?.let { usage ->
                                val p = usage.optInt("prompt_tokens", 0)
                                val c = usage.optInt("completion_tokens", 0)
                                val cached = usage.optJSONObject("prompt_tokens_details")?.optInt("cached_tokens", 0) ?: 0
                                if (p > 0) promptTokens = p
                                if (c > 0) outputTokens = c
                                if (cached > 0) cachedTokens = cached
                            }
                            val delta = json.optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("delta")
                                ?: continue
                            val textDelta = optStringNonNull(delta, "content")
                            val reasonDelta = optStringNonNull(delta, "reasoning_content")
                                .ifEmpty { optStringNonNull(delta, "reasoning") }
                            val tcArr = delta.optJSONArray("tool_calls")
                            if (tcArr != null) {
                                for (i in 0 until tcArr.length()) {
                                    val tc = tcArr.optJSONObject(i) ?: continue
                                    val idx = tc.optInt("index", i)
                                    val id = optStringNonNull(tc, "id")
                                    if (id.isNotBlank()) toolCallIds[idx] = id
                                    val fn = tc.optJSONObject("function") ?: continue
                                    val fnName = optStringNonNull(fn, "name")
                                    if (fnName.isNotEmpty()) toolCallNames.getOrPut(idx) { StringBuilder() }.append(fnName)
                                    val fnArgs = optStringNonNull(fn, "arguments")
                                    if (fnArgs.isNotEmpty()) toolCallArgs.getOrPut(idx) { StringBuilder() }.append(fnArgs)
                                }
                            }
                            if (textDelta.isNotEmpty() || reasonDelta.isNotEmpty()) {
                                textAcc.append(textDelta)
                                reasonAcc.append(reasonDelta)
                                emit(NormalizedStreamEvent.Delta(textDelta, reasonDelta))
                            }
                        }
                    }
                }
                if (!retryWithoutOptionalField) break
            }
            val parsedCalls = toolCallNames.keys.sorted().mapNotNull { idx ->
                val fnName = toolCallNames[idx]?.toString()?.trim().orEmpty()
                if (fnName.isBlank()) null
                else StructuredToolCall(
                    id = toolCallIds[idx].orEmpty(),
                    name = fnName,
                    argumentsJson = toolCallArgs[idx]?.toString().orEmpty().ifBlank { "{}" }
                )
            }
            // NEVER promote internal reasoning into visible finalText
            val finalText = textAcc.toString()
            if (finalText.isBlank() && parsedCalls.isEmpty()) {
                emit(
                    NormalizedStreamEvent.Error(
                        message = "${providerId.displayName} returned an empty visible response. Please retry.",
                        routePath = "${providerId.id}_sse"
                    )
                )
            } else {
                emit(
                    NormalizedStreamEvent.Completed(
                        fullText = finalText,
                        reasoningTrace = reasonAcc.toString(),
                        estimatedTokens = outputTokens.takeIf { it > 0 } ?: (finalText.length / 4).coerceAtLeast(1),
                        toolCalls = parsedCalls,
                        actualModelId = request.model.id,
                        providerId = providerId.id,
                        routePath = "${providerId.id}_sse",
                        statusCode = 200,
                        promptTokens = promptTokens,
                        cachedTokens = cachedTokens,
                        outputTokens = outputTokens,
                        latencyMs = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
                    )
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            emit(NormalizedStreamEvent.Error(e.localizedMessage ?: "${providerId.displayName} request failed"))
        }
    }.flowOn(Dispatchers.IO)

    private fun inferCapabilities(id: String): Set<ModelCapability> {
        val lower = id.lowercase()
        val caps = mutableSetOf(ModelCapability.TEXT, ModelCapability.STREAMING)
        if ("reason" in lower || "r1" in lower || "o1" in lower || "o3" in lower || "grok-3" in lower) {
            caps.add(ModelCapability.REASONING)
        }
        if ("coder" in lower || "code" in lower || "chat" in lower || "gpt-4" in lower) {
            caps.add(ModelCapability.CODING)
        }
        if ("vision" in lower || "4o" in lower || "grok-2-vision" in lower) {
            caps.add(ModelCapability.VISION)
        }
        return caps
    }

    suspend fun transcribeAudioWithOpenAi(audioWavBytes: ByteArray): Result<String> = withContext(Dispatchers.IO) {
        val apiKey = resolveApiKey()
        if (apiKey.isBlank()) {
            return@withContext Result.failure(IllegalStateException("OpenAI API key is not configured."))
        }
        try {
            val body = MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart(
                    "file",
                    "speech.wav",
                    audioWavBytes.toRequestBody("audio/wav".toMediaType())
                )
                .addFormDataPart("model", "whisper-1")
                .build()
            val req = Request.Builder()
                .url("${resolveBaseUrl()}/audio/transcriptions")
                .header("Authorization", "Bearer $apiKey")
                .post(body)
                .build()
            client.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(IllegalStateException("Whisper HTTP ${resp.code}: ${raw.take(180)}"))
                }
                val text = optStringNonNull(JSONObject(raw), "text").trim()
                if (text.isNotBlank()) Result.success(text)
                else Result.failure(IllegalStateException("Whisper returned an empty transcript."))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun synthesizeSpeechWithOpenAi(text: String, voice: String = "nova"): Result<ByteArray> =
        withContext(Dispatchers.IO) {
            val apiKey = resolveApiKey()
            if (apiKey.isBlank()) {
                return@withContext Result.failure(IllegalStateException("OpenAI API key is not configured."))
            }
            try {
                val payload = JSONObject().apply {
                    put("model", "tts-1")
                    put("input", text.take(4000))
                    put("voice", voice)
                    put("response_format", "mp3")
                }
                val req = Request.Builder()
                    .url("${resolveBaseUrl()}/audio/speech")
                    .header("Authorization", "Bearer $apiKey")
                    .header("Content-Type", "application/json")
                    .post(payload.toString().toRequestBody("application/json".toMediaType()))
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        val err = resp.body?.string().orEmpty()
                        return@withContext Result.failure(IllegalStateException("OpenAI TTS HTTP ${resp.code}: ${err.take(180)}"))
                    }
                    val bytes = resp.body?.bytes() ?: ByteArray(0)
                    if (bytes.isNotEmpty()) Result.success(bytes)
                    else Result.failure(IllegalStateException("OpenAI TTS returned empty audio."))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    private fun optStringNonNull(obj: JSONObject, key: String): String {
        if (obj.isNull(key)) return ""
        val v = obj.optString(key, "")
        return if (v == "null") "" else v
    }

    companion object {
        internal fun isOpenAiReasoningModel(modelId: String): Boolean {
            val lower = modelId.trim().lowercase()
            return lower == "o1" ||
                lower.startsWith("o1-") ||
                lower.startsWith("o3") ||
                lower.startsWith("o4") ||
                lower.startsWith("gpt-5")
        }
    }
}

class AnthropicAdapter(
    private val keyVault: EncryptedKeyVault,
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(25, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()
) : ProviderAdapter {

    override val providerId: ProviderId = ProviderId.ANTHROPIC

    private val models = listOf(
        CatalogModel(
            id = "claude-sonnet-4-20250514",
            providerId = ProviderId.ANTHROPIC,
            displayName = "Claude Sonnet 4",
            description = "Official Anthropic API — balanced coding, architecture, and analysis.",
            contextLength = 200_000,
            promptPricePerMillion = 3.0,
            completionPricePerMillion = 15.0,
            isFree = false,
            capabilities = setOf(ModelCapability.TEXT, ModelCapability.STREAMING, ModelCapability.CODING, ModelCapability.REASONING, ModelCapability.VISION)
        ),
        CatalogModel(
            id = "claude-3-7-sonnet-20250219",
            providerId = ProviderId.ANTHROPIC,
            displayName = "Claude 3.7 Sonnet",
            description = "Official Anthropic API — hybrid reasoning and software engineering.",
            contextLength = 200_000,
            promptPricePerMillion = 3.0,
            completionPricePerMillion = 15.0,
            isFree = false,
            capabilities = setOf(ModelCapability.TEXT, ModelCapability.STREAMING, ModelCapability.CODING, ModelCapability.REASONING)
        ),
        CatalogModel(
            id = "claude-3-5-haiku-20241022",
            providerId = ProviderId.ANTHROPIC,
            displayName = "Claude 3.5 Haiku",
            description = "Official Anthropic API — low-latency fast assistant.",
            contextLength = 200_000,
            promptPricePerMillion = 0.8,
            completionPricePerMillion = 4.0,
            isFree = false,
            capabilities = setOf(ModelCapability.TEXT, ModelCapability.STREAMING, ModelCapability.FAST)
        )
    )

    @Volatile
    private var cachedModels: List<CatalogModel> = emptyList()

    override suspend fun checkHealth(): ProviderHealth {
        val hasKey = keyVault.getKey(SecretProviderKey.ANTHROPIC).isNotBlank()
        val count = if (hasKey) cachedModels.size else 0
        return ProviderHealth(
            providerId = ProviderId.ANTHROPIC,
            configured = hasKey,
            availableModelCount = count,
            statusMessage = when {
                hasKey && count > 0 -> "Anthropic connected ($count live models)"
                hasKey -> "Anthropic API key configured — tap Refresh to discover models"
                else -> "Add official Anthropic API key in Settings"
            }
        )
    }

    override suspend fun discoverModels(forceRefresh: Boolean): Result<List<CatalogModel>> =
        withContext(Dispatchers.IO) {
            val apiKey = keyVault.getKey(SecretProviderKey.ANTHROPIC).trim()
            if (apiKey.isBlank()) {
                cachedModels = emptyList()
                return@withContext Result.success(emptyList())
            }
            if (!forceRefresh && cachedModels.isNotEmpty()) {
                return@withContext Result.success(cachedModels)
            }
            try {
                val req = Request.Builder()
                    .url("https://api.anthropic.com/v1/models")
                    .header("x-api-key", apiKey)
                    .header("anthropic-version", "2023-06-01")
                    .header("Accept", "application/json")
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        return@withContext Result.success(cachedModels)
                    }
                    val body = resp.body?.string().orEmpty()
                    val data = JSONObject(body).optJSONArray("data") ?: JSONArray()
                    val discovered = (0 until data.length()).mapNotNull { i ->
                        val obj = data.optJSONObject(i) ?: return@mapNotNull null
                        val id = obj.optString("id").takeIf { it.isNotBlank() } ?: return@mapNotNull null
                        val display = obj.optString("display_name", id).ifBlank { id }
                        val existing = models.firstOrNull { it.id == id }
                        existing?.copy(isAvailable = true) ?: CatalogModel(
                            id = id,
                            providerId = ProviderId.ANTHROPIC,
                            displayName = display,
                            description = "Discovered live via Anthropic /v1/models API.",
                            contextLength = 200_000,
                            promptPricePerMillion = null,
                            completionPricePerMillion = null,
                            isFree = false,
                            isAvailable = true,
                            capabilities = setOf(
                                ModelCapability.TEXT,
                                ModelCapability.STREAMING,
                                ModelCapability.CODING,
                                ModelCapability.REASONING,
                                ModelCapability.VISION
                            )
                        )
                    }.distinctBy { it.id }
                    cachedModels = discovered
                    Result.success(discovered)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                Result.success(cachedModels)
            }
        }

    override fun streamChat(request: NormalizedChatRequest): Flow<NormalizedStreamEvent> = flow {
        val apiKey = keyVault.getKey(SecretProviderKey.ANTHROPIC)
        if (apiKey.isBlank()) {
            emit(NormalizedStreamEvent.Error("Anthropic API key missing. Add ANTHROPIC_API_KEY in Settings > API Key Vault."))
            return@flow
        }

        val msgs = JSONArray()
        val imageAtts = request.attachments.filter { it.bitmap != null }
        val textAtts = request.attachments.filter { !it.textSnippet.isNullOrBlank() }
        val sanitizedTurns = sanitizeTurnsForAnthropic(request.messages, hasImages = imageAtts.isNotEmpty())
        val lastUserIdx = sanitizedTurns.indexOfLast { it.role == "user" }
        sanitizedTurns.forEachIndexed { idx, turn ->
            val isLastUser = idx == lastUserIdx && turn.role == "user"
            val fullText = if (isLastUser && textAtts.isNotEmpty()) {
                buildString {
                    append(turn.content)
                    textAtts.forEach { append("\n\n[Attached: ${it.name}]\n${it.textSnippet}") }
                }
            } else turn.content
            msgs.put(JSONObject().apply {
                put("role", turn.role)
                if (isLastUser && imageAtts.isNotEmpty()) {
                    val contentArr = JSONArray()
                    imageAtts.forEach { att ->
                        val bmp = att.bitmap ?: return@forEach
                        val b64 = AttachmentMediaEncoder.encodeBitmapToJpegBase64(bmp)
                        contentArr.put(JSONObject().apply {
                            put("type", "image")
                            put("source", JSONObject().apply {
                                put("type", "base64")
                                put("media_type", "image/jpeg")
                                put("data", b64)
                            })
                        })
                    }
                    contentArr.put(JSONObject().apply {
                        put("type", "text")
                        put("text", fullText.ifBlank { "Inspect and analyze the attached image(s)." })
                    })
                    put("content", contentArr)
                } else {
                    put("content", fullText)
                }
            })
        }

        val anthropicTools = request.toolsSchemaJson?.takeIf { it.isNotBlank() }?.let { raw ->
            runCatching {
                val openAiArr = JSONArray(raw)
                JSONArray().apply {
                    for (i in 0 until openAiArr.length()) {
                        val fn = openAiArr.optJSONObject(i)?.optJSONObject("function") ?: continue
                        val name = fn.optString("name").trim()
                        if (name.isBlank()) continue
                        put(JSONObject().apply {
                            put("name", name)
                            put("description", fn.optString("description").trim())
                            put(
                                "input_schema",
                                fn.optJSONObject("parameters") ?: JSONObject().put("type", "object").put("properties", JSONObject())
                            )
                        })
                    }
                }.takeIf { it.length() > 0 }
            }.getOrNull()
        }

        val payload = JSONObject().apply {
            put("model", request.model.id)
            put("max_tokens", 8192)
            put("stream", true)
            if (request.systemPrompt.isNotBlank()) put("system", request.systemPrompt)
            put("messages", msgs)
            if (anthropicTools != null) put("tools", anthropicTools)
        }

        val req = Request.Builder()
            .url("https://api.anthropic.com/v1/messages")
            .header("x-api-key", apiKey)
            .header("anthropic-version", "2023-06-01")
            .header("Content-Type", "application/json")
            .post(payload.toString().toRequestBody("application/json".toMediaType()))
            .build()

        val textAcc = StringBuilder()
        val reasonAcc = StringBuilder()
        val toolCallIds = mutableMapOf<Int, String>()
        val toolCallNames = mutableMapOf<Int, String>()
        val toolCallArgs = mutableMapOf<Int, StringBuilder>()
        var inputTokens = 0
        var cachedTokens = 0
        var outputTokens = 0
        val startMs = System.currentTimeMillis()
        try {
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    val err = resp.body?.string().orEmpty()
                    val retryHdr = resp.header("Retry-After").orEmpty()
                    emit(
                        NormalizedStreamEvent.Error(
                            message = ProviderTelemetryUtils.sanitizeHttpErrorBody(resp.code, err, "Anthropic", request.model.displayName),
                            isRateLimit = resp.code == 429,
                            isUnavailable = resp.code in listOf(404, 500, 502, 503, 504, 529),
                            statusCode = resp.code,
                            retryAfterMs = if (resp.code == 429) {
                                com.example.engine.CrashRecoveryCoordinator.parseRetryAfterMillis(retryHdr.ifBlank { null }, err)
                            } else null,
                            sourceHeader = if (retryHdr.isNotBlank()) "Retry-After: $retryHdr" else "",
                            routePath = "anthropic_sse",
                            isTimeout = resp.code == 504
                        )
                    )
                    return@flow
                }
                val stream = resp.body?.byteStream() ?: run {
                    emit(NormalizedStreamEvent.Error("Empty stream from Anthropic."))
                    return@flow
                }
                BufferedReader(InputStreamReader(stream)).use { reader ->
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val line = reader.readLine() ?: break
                        if (!line.startsWith("data:")) continue
                        val data = line.removePrefix("data:").trim()
                        if (data.isBlank()) continue
                        val obj = try {
                            JSONObject(data)
                        } catch (_: Exception) {
                            continue
                        }
                        when (obj.optString("type")) {
                            "message_start" -> {
                                obj.optJSONObject("message")?.optJSONObject("usage")?.let { u ->
                                    val iTok = u.optInt("input_tokens", 0)
                                    val cTok = u.optInt("cache_read_input_tokens", 0)
                                    val oTok = u.optInt("output_tokens", 0)
                                    if (iTok > 0) inputTokens = iTok
                                    if (cTok > 0) cachedTokens = cTok
                                    if (oTok > 0) outputTokens = oTok
                                }
                            }
                            "message_delta" -> {
                                obj.optJSONObject("usage")?.let { u ->
                                    val oTok = u.optInt("output_tokens", 0)
                                    if (oTok > 0) outputTokens = oTok
                                }
                            }
                            "content_block_start" -> {
                                val idx = obj.optInt("index", -1)
                                val block = obj.optJSONObject("content_block")
                                if (idx >= 0 && block?.optString("type") == "tool_use") {
                                    val tcId = block.optString("id")
                                    val tcName = block.optString("name")
                                    if (tcName.isNotBlank()) {
                                        toolCallIds[idx] = tcId
                                        toolCallNames[idx] = tcName
                                        val initialInput = block.optJSONObject("input")?.takeIf { it.length() > 0 }?.toString().orEmpty()
                                        toolCallArgs[idx] = StringBuilder(initialInput)
                                    }
                                }
                            }
                            "content_block_delta" -> {
                                val idx = obj.optInt("index", -1)
                                val delta = obj.optJSONObject("delta")
                                when (delta?.optString("type")) {
                                    "thinking_delta" -> {
                                        val thinkingText = delta.optString("thinking", "")
                                        if (thinkingText.isNotEmpty()) {
                                            reasonAcc.append(thinkingText)
                                            emit(NormalizedStreamEvent.Delta("", thinkingText))
                                        }
                                    }
                                    "input_json_delta" -> {
                                        val partial = delta.optString("partial_json", "")
                                        if (partial.isNotEmpty() && idx >= 0) {
                                            toolCallArgs.getOrPut(idx) { StringBuilder() }.append(partial)
                                        }
                                    }
                                    else -> {
                                        val deltaText = delta?.optString("text", "").orEmpty()
                                        if (deltaText.isNotEmpty()) {
                                            textAcc.append(deltaText)
                                            emit(NormalizedStreamEvent.Delta(deltaText))
                                        }
                                    }
                                }
                            }
                            "error" -> {
                                val errObj = obj.optJSONObject("error")
                                val errType = errObj?.optString("type").orEmpty().lowercase()
                                val errMsg = errObj?.optString("message").orEmpty()
                                    .ifBlank { "Anthropic stream error." }
                                val code = when (errType) {
                                    "rate_limit_error" -> 429
                                    "overloaded_error" -> 529
                                    "authentication_error" -> 401
                                    "permission_error" -> 403
                                    "invalid_request_error" -> 400
                                    "api_error" -> 500
                                    else -> 0
                                }
                                emit(
                                    NormalizedStreamEvent.Error(
                                        message = errMsg,
                                        isRateLimit = code == 429,
                                        isUnavailable = code in listOf(500, 529),
                                        statusCode = code,
                                        routePath = "anthropic_sse"
                                    )
                                )
                                return@flow
                            }
                        }
                    }
                }
            }
            val parsedCalls = toolCallNames.keys.sorted().mapNotNull { idx ->
                val name = toolCallNames[idx]?.trim().orEmpty()
                if (name.isBlank()) null
                else StructuredToolCall(
                    id = toolCallIds[idx].orEmpty(),
                    name = name,
                    argumentsJson = toolCallArgs[idx]?.toString().orEmpty().ifBlank { "{}" }
                )
            }
            if (textAcc.isBlank() && parsedCalls.isEmpty()) {
                emit(NormalizedStreamEvent.Error("Anthropic returned an empty response. Please retry."))
            } else {
                emit(
                    NormalizedStreamEvent.Completed(
                        fullText = textAcc.toString(),
                        reasoningTrace = reasonAcc.toString(),
                        estimatedTokens = outputTokens.takeIf { it > 0 } ?: (textAcc.length / 4).coerceAtLeast(1),
                        toolCalls = parsedCalls,
                        actualModelId = request.model.id,
                        providerId = ProviderId.ANTHROPIC.id,
                        routePath = "anthropic_sse",
                        statusCode = 200,
                        promptTokens = inputTokens,
                        cachedTokens = cachedTokens,
                        outputTokens = outputTokens,
                        latencyMs = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
                    )
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            emit(NormalizedStreamEvent.Error(e.localizedMessage ?: "Anthropic request failed"))
        }
    }.flowOn(Dispatchers.IO)

    companion object {
        internal fun sanitizeTurnsForAnthropic(
            messages: List<ChatTurn>,
            hasImages: Boolean = false
        ): List<ChatTurn> {
            val cleaned = mutableListOf<ChatTurn>()
            val lastUserInputIdx = messages.indexOfLast { it.role != "assistant" }
            messages.forEachIndexed { idx, turn ->
                val role = if (turn.role == "assistant") "assistant" else "user"
                val content = turn.content.trim()
                val keepEmptyForImage = hasImages && idx == lastUserInputIdx && role == "user"
                if (content.isBlank() && !keepEmptyForImage) return@forEachIndexed
                if (cleaned.isEmpty() && role == "assistant") return@forEachIndexed
                if (cleaned.isNotEmpty() && cleaned.last().role == role) {
                    val prev = cleaned.removeAt(cleaned.lastIndex)
                    val merged = listOf(prev.content, content).filter { it.isNotBlank() }.joinToString("\n\n")
                    cleaned.add(ChatTurn(role, merged))
                } else {
                    cleaned.add(ChatTurn(role, if (content.isBlank() && keepEmptyForImage) "Analyze attached image(s)." else content))
                }
            }
            return cleaned
        }
    }
}

object DefaultSeedCatalogs {
    val deepSeek = listOf(
        CatalogModel(
            id = "deepseek-chat",
            providerId = ProviderId.DEEPSEEK,
            displayName = "DeepSeek V3 (Chat)",
            description = "Official DeepSeek API — high-efficiency general and coding model.",
            contextLength = 64_000,
            promptPricePerMillion = 0.27,
            completionPricePerMillion = 1.10,
            isFree = false,
            capabilities = setOf(ModelCapability.TEXT, ModelCapability.STREAMING, ModelCapability.CODING, ModelCapability.FAST)
        ),
        CatalogModel(
            id = "deepseek-reasoner",
            providerId = ProviderId.DEEPSEEK,
            displayName = "DeepSeek R1 (Reasoner)",
            description = "Official DeepSeek API — explicit reasoning trace and deep mathematical/code synthesis.",
            contextLength = 64_000,
            promptPricePerMillion = 0.55,
            completionPricePerMillion = 2.19,
            isFree = false,
            capabilities = setOf(ModelCapability.TEXT, ModelCapability.STREAMING, ModelCapability.REASONING, ModelCapability.CODING)
        )
    )

    val xaiGrok = listOf(
        CatalogModel(
            id = "grok-3",
            providerId = ProviderId.XAI,
            displayName = "Grok 3 (xAI API)",
            description = "Official xAI API — reasoning and synthesis. Requires xAI API key (separate from X consumer plan).",
            contextLength = 131_072,
            promptPricePerMillion = 3.0,
            completionPricePerMillion = 15.0,
            isFree = false,
            capabilities = setOf(ModelCapability.TEXT, ModelCapability.STREAMING, ModelCapability.REASONING, ModelCapability.CODING)
        ),
        CatalogModel(
            id = "grok-3-mini",
            providerId = ProviderId.XAI,
            displayName = "Grok 3 Mini (xAI API)",
            description = "Official xAI API — fast reasoning model.",
            contextLength = 131_072,
            promptPricePerMillion = 0.30,
            completionPricePerMillion = 0.50,
            isFree = false,
            capabilities = setOf(ModelCapability.TEXT, ModelCapability.STREAMING, ModelCapability.FAST, ModelCapability.REASONING)
        )
    )

    val openAi = listOf(
        CatalogModel(
            id = "gpt-4.1",
            providerId = ProviderId.OPENAI,
            displayName = "GPT-4.1",
            description = "Official OpenAI API — flagship coding and instruction adherence.",
            contextLength = 1_047_576,
            promptPricePerMillion = 2.0,
            completionPricePerMillion = 8.0,
            isFree = false,
            capabilities = setOf(ModelCapability.TEXT, ModelCapability.STREAMING, ModelCapability.CODING, ModelCapability.VISION)
        ),
        CatalogModel(
            id = "o4-mini",
            providerId = ProviderId.OPENAI,
            displayName = "o4-mini",
            description = "Official OpenAI API — fast STEM and coding reasoning.",
            contextLength = 200_000,
            promptPricePerMillion = 1.1,
            completionPricePerMillion = 4.4,
            isFree = false,
            capabilities = setOf(ModelCapability.TEXT, ModelCapability.STREAMING, ModelCapability.REASONING, ModelCapability.CODING)
        )
    )

    val groq = listOf(
        CatalogModel(
            id = "llama-3.3-70b-versatile",
            providerId = ProviderId.GROQ,
            displayName = "Llama 3.3 70B Versatile (Groq)",
            description = "Groq LPU free-tier rate-limited inference — ultra-fast general and coding model.",
            contextLength = 128_000,
            promptPricePerMillion = 0.0,
            completionPricePerMillion = 0.0,
            isFree = true,
            capabilities = setOf(ModelCapability.TEXT, ModelCapability.STREAMING, ModelCapability.CODING, ModelCapability.FAST)
        ),
        CatalogModel(
            id = "qwen-qwq-32b",
            providerId = ProviderId.GROQ,
            displayName = "Qwen QwQ 32B (Groq)",
            description = "Groq LPU free-tier reasoning model for TypeScript Ark & multi-step logic.",
            contextLength = 128_000,
            promptPricePerMillion = 0.0,
            completionPricePerMillion = 0.0,
            isFree = true,
            capabilities = setOf(ModelCapability.TEXT, ModelCapability.STREAMING, ModelCapability.REASONING, ModelCapability.CODING, ModelCapability.FAST)
        ),
        CatalogModel(
            id = "llama-3.1-8b-instant",
            providerId = ProviderId.GROQ,
            displayName = "Llama 3.1 8B Instant (Groq)",
            description = "Groq LPU free-tier instant model for voice calls and snappy edits.",
            contextLength = 128_000,
            promptPricePerMillion = 0.0,
            completionPricePerMillion = 0.0,
            isFree = true,
            capabilities = setOf(ModelCapability.TEXT, ModelCapability.STREAMING, ModelCapability.FAST)
        )
    )

    val cerebras = listOf(
        CatalogModel(
            id = "llama-3.3-70b",
            providerId = ProviderId.CEREBRAS,
            displayName = "Llama 3.3 70B (Cerebras)",
            description = "Cerebras Wafer-Scale free-tier inference — extreme throughput for code & chat.",
            contextLength = 128_000,
            promptPricePerMillion = 0.0,
            completionPricePerMillion = 0.0,
            isFree = true,
            capabilities = setOf(ModelCapability.TEXT, ModelCapability.STREAMING, ModelCapability.CODING, ModelCapability.FAST)
        ),
        CatalogModel(
            id = "qwen-3-32b",
            providerId = ProviderId.CEREBRAS,
            displayName = "Qwen 3 32B (Cerebras)",
            description = "Cerebras Wafer-Scale free-tier reasoning & TypeScript generation.",
            contextLength = 128_000,
            promptPricePerMillion = 0.0,
            completionPricePerMillion = 0.0,
            isFree = true,
            capabilities = setOf(ModelCapability.TEXT, ModelCapability.STREAMING, ModelCapability.REASONING, ModelCapability.CODING, ModelCapability.FAST)
        )
    )

    val cloudflare = listOf(
        CatalogModel(
            id = "@cf/meta/llama-3.3-70b-instruct-fp8-fast",
            providerId = ProviderId.CLOUDFLARE,
            displayName = "Llama 3.3 70B Fast (Cloudflare)",
            description = "Cloudflare Workers AI OpenAI-compatible endpoint (10k free daily neurons).",
            contextLength = 64_000,
            promptPricePerMillion = 0.0,
            completionPricePerMillion = 0.0,
            isFree = true,
            capabilities = setOf(ModelCapability.TEXT, ModelCapability.STREAMING, ModelCapability.CODING, ModelCapability.FAST)
        ),
        CatalogModel(
            id = "@cf/qwen/qwen2.5-coder-32b-instruct",
            providerId = ProviderId.CLOUDFLARE,
            displayName = "Qwen 2.5 Coder 32B (Cloudflare)",
            description = "Cloudflare Workers AI coding specialist for TypeScript & Ark scenes.",
            contextLength = 32_768,
            promptPricePerMillion = 0.0,
            completionPricePerMillion = 0.0,
            isFree = true,
            capabilities = setOf(ModelCapability.TEXT, ModelCapability.STREAMING, ModelCapability.CODING)
        )
    )
}
