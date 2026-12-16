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
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.concurrent.TimeUnit

class OpenRouterAdapter(
    private val keyVault: EncryptedKeyVault,
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(25, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()
) : ProviderAdapter {

    override val providerId: ProviderId = ProviderId.OPENROUTER

    @Volatile
    private var cachedModels: List<CatalogModel> = defaultFallbackFreeAnchor()

    override suspend fun checkHealth(): ProviderHealth {
        val hasKey = keyVault.getKey(SecretProviderKey.OPENROUTER).isNotBlank()
        return ProviderHealth(
            providerId = ProviderId.OPENROUTER,
            configured = hasKey,
            availableModelCount = cachedModels.size,
            statusMessage = if (hasKey) {
                "Catalog live (${cachedModels.count { it.isFree }} free models); API key ready"
            } else {
                "Catalog live (${cachedModels.count { it.isFree }} free models); API key needed to chat"
            }
        )
    }

    override suspend fun discoverModels(forceRefresh: Boolean): Result<List<CatalogModel>> =
        withContext(Dispatchers.IO) {
            if (!forceRefresh && cachedModels.size > 2) {
                return@withContext Result.success(cachedModels)
            }
            try {
                val req = Request.Builder()
                    .url("https://openrouter.ai/api/v1/models")
                    .header("Accept", "application/json")
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        return@withContext Result.failure(
                            IllegalStateException("OpenRouter catalog HTTP ${resp.code}")
                        )
                    }
                    val body = resp.body?.string().orEmpty()
                    val root = JSONObject(body)
                    val data = root.optJSONArray("data") ?: JSONArray()
                    val parsed = ArrayList<CatalogModel>(data.length() + 1)

                    parsed.add(
                        CatalogModel(
                            id = "openrouter/free",
                            providerId = ProviderId.OPENROUTER,
                            displayName = "OpenRouter Free Router",
                            description = "Official dynamic zero-cost router across currently available :free models.",
                            contextLength = 128_000,
                            promptPricePerMillion = 0.0,
                            completionPricePerMillion = 0.0,
                            isFree = true,
                            isAvailable = true,
                            capabilities = setOf(
                                ModelCapability.TEXT,
                                ModelCapability.STREAMING,
                                ModelCapability.FAST
                            ),
                            providerBadge = "OpenRouter Router",
                            notes = "Zero-cost routing; never falls back to paid models."
                        )
                    )

                    for (i in 0 until data.length()) {
                        val obj = data.optJSONObject(i) ?: continue
                        val id = optStringNonNull(obj, "id").takeIf { it.isNotBlank() } ?: continue
                        val name = optStringNonNull(obj, "name").ifBlank { id }
                        val desc = optStringNonNull(obj, "description")
                        val contextLen = obj.optInt("context_length", 32_768)
                        val pricing = obj.optJSONObject("pricing")
                        val promptPrice = pricing?.let { optStringNonNull(it, "prompt") }?.toDoubleOrNull()?.times(1_000_000.0)
                        val completionPrice = pricing?.let { optStringNonNull(it, "completion") }?.toDoubleOrNull()?.times(1_000_000.0)
                        val isFreeModel = id.endsWith(":free") ||
                            id == "openrouter/free" ||
                            ((promptPrice ?: 1.0) == 0.0 && (completionPrice ?: 1.0) == 0.0)

                        val arch = obj.optJSONObject("architecture")
                        val modality = arch?.let { optStringNonNull(it, "modality") }.orEmpty().lowercase()
                        val inputModalities = arch?.optJSONArray("input_modalities")?.let { arr ->
                            (0 until arr.length()).map { arr.optString(it).lowercase() }
                        } ?: emptyList()

                        val lowerId = id.lowercase()
                        val caps = mutableSetOf(ModelCapability.TEXT, ModelCapability.STREAMING)
                        if ("image" in modality || "image" in inputModalities ||
                            "-vl" in lowerId || "vision" in lowerId || "pixtral" in lowerId ||
                            "gemma-3" in lowerId || "gemini" in lowerId
                        ) {
                            caps.add(ModelCapability.VISION)
                        }
                        if ("coder" in lowerId || "code" in lowerId || "deepseek" in lowerId ||
                            "qwen" in lowerId || "llama-3.3" in lowerId || "mistral" in lowerId
                        ) {
                            caps.add(ModelCapability.CODING)
                        }
                        if ("r1" in lowerId || "reason" in lowerId || "think" in lowerId ||
                            "flint" in lowerId || "o3" in lowerId
                        ) {
                            caps.add(ModelCapability.REASONING)
                        }
                        if ("flash" in lowerId || "mini" in lowerId || "lite" in lowerId || "8b" in lowerId) {
                            caps.add(ModelCapability.FAST)
                        }

                        parsed.add(
                            CatalogModel(
                                id = id,
                                providerId = ProviderId.OPENROUTER,
                                displayName = name,
                                description = desc.ifBlank { "OpenRouter hosted model ($id)" },
                                contextLength = contextLen,
                                promptPricePerMillion = promptPrice,
                                completionPricePerMillion = completionPrice,
                                isFree = isFreeModel,
                                isAvailable = true,
                                capabilities = caps,
                                providerBadge = id.substringBefore("/", "OpenRouter"),
                                notes = if (isFreeModel) "Free tier (:free) — subject to dynamic rate limits." else "Paid per-token OpenRouter endpoint."
                            )
                        )
                    }

                    val sorted = parsed.distinctBy { it.id }.sortedWith(
                        compareByDescending<CatalogModel> { it.id == "openrouter/free" }
                            .thenByDescending { it.isFree }
                            .thenByDescending { !RefusalDetector.isOverRefusalNanoModel(it) }
                            .thenBy { it.displayName }
                    )
                    cachedModels = sorted
                    Result.success(sorted)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    override fun streamChat(request: NormalizedChatRequest): Flow<NormalizedStreamEvent> = flow {
        val apiKey = keyVault.getKey(SecretProviderKey.OPENROUTER)
        if (apiKey.isBlank()) {
            emit(
                NormalizedStreamEvent.Error(
                    "OpenRouter API key not configured. Open Model Library > Setup OpenRouter to add your key."
                )
            )
            return@flow
        }

        if (request.model.isFree && !request.allowPaidFallback) {
            val id = request.model.id
            if (id != "openrouter/free" && !id.endsWith(":free") && (request.model.promptPricePerMillion ?: 0.0) > 0.0) {
                emit(NormalizedStreamEvent.Error("Blocked silent paid fallback for ${request.model.displayName}."))
                return@flow
            }
        }

        val combinedText = StringBuilder()
        val combinedReason = StringBuilder()
        var currentRequest = request
        var ultraCompact = false
        var continuationPasses = 0

        val startMs = System.currentTimeMillis()
        while (true) {
            val attempt = executeOpenRouterStream(
                apiKey = apiKey,
                request = currentRequest,
                ultraCompact = ultraCompact,
                emitDelta = { delta, reason -> emit(NormalizedStreamEvent.Delta(delta, reason)) }
            )

            when (attempt) {
                is AttemptOutcome.Success -> {
                    combinedText.append(attempt.fullText)
                    if (attempt.reasoningTrace.isNotBlank()) {
                        if (combinedReason.isNotEmpty()) combinedReason.append("\n")
                        combinedReason.append(attempt.reasoningTrace)
                    }

                    // Auto-continue if finish_reason == "length" cut off reasoning or mid-answer
                    val hitLengthCutoff = attempt.finishReason == "length" && attempt.toolCalls.isEmpty()
                    if (hitLengthCutoff && continuationPasses < 2) {
                        continuationPasses++
                        val partialSoFar = combinedText.toString().ifBlank { "Continue directly with the final answer." }
                        val continuationTurns = currentRequest.messages + listOf(
                            ChatTurn("assistant", partialSoFar),
                            ChatTurn("user", "Continue seamlessly and deliver your complete final answer now without repeating prior reasoning.")
                        )
                        currentRequest = currentRequest.copy(messages = continuationTurns)
                        continue
                    }

                    // NEVER promote internal reasoningTrace into visible fullText
                    val finalText = combinedText.toString()
                    if (finalText.isBlank() && attempt.toolCalls.isEmpty()) {
                        emit(
                            NormalizedStreamEvent.Error(
                                message = "${request.model.displayName} returned an empty visible response. Please retry.",
                                routePath = "openrouter_sse"
                            )
                        )
                    } else {
                        emit(
                            NormalizedStreamEvent.Completed(
                                fullText = finalText,
                                reasoningTrace = combinedReason.toString(),
                                estimatedTokens = (finalText.length / 4).coerceAtLeast(1),
                                toolCalls = attempt.toolCalls,
                                actualModelId = request.model.id,
                                providerId = ProviderId.OPENROUTER.id,
                                routePath = "openrouter_sse",
                                statusCode = 200,
                                latencyMs = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
                            )
                        )
                    }
                    break
                }
                is AttemptOutcome.ContextOverflowRetryable -> {
                    if (!ultraCompact) {
                        ultraCompact = true
                        continue
                    }
                    emit(
                        NormalizedStreamEvent.Error(
                            message = attempt.message,
                            statusCode = 413,
                            routePath = "openrouter_sse"
                        )
                    )
                    break
                }
                is AttemptOutcome.Failure -> {
                    emit(
                        NormalizedStreamEvent.Error(
                            message = attempt.message,
                            isRateLimit = attempt.isRateLimit,
                            isUnavailable = attempt.isUnavailable,
                            statusCode = attempt.statusCode,
                            retryAfterMs = attempt.retryAfterMs,
                            sourceHeader = attempt.sourceHeader,
                            routePath = "openrouter_sse"
                        )
                    )
                    break
                }
            }
        }
    }.flowOn(Dispatchers.IO)

    private sealed interface AttemptOutcome {
        data class Success(
            val fullText: String,
            val reasoningTrace: String,
            val finishReason: String,
            val toolCalls: List<StructuredToolCall> = emptyList()
        ) : AttemptOutcome

        data class ContextOverflowRetryable(val message: String) : AttemptOutcome
        data class Failure(
            val message: String,
            val isRateLimit: Boolean = false,
            val isUnavailable: Boolean = false,
            val statusCode: Int = 0,
            val retryAfterMs: Long? = null,
            val sourceHeader: String = ""
        ) : AttemptOutcome
    }

    private suspend fun executeOpenRouterStream(
        apiKey: String,
        request: NormalizedChatRequest,
        ultraCompact: Boolean,
        emitDelta: suspend (String, String) -> Unit
    ): AttemptOutcome {
        val compacted = ConversationContextCompactor.compactForRequest(
            messages = request.messages,
            systemPrompt = request.systemPrompt,
            model = request.model,
            maxRecentTurns = if (ultraCompact) 4 else 8,
            ultraCompact = ultraCompact
        )

        val messagesJson = JSONArray()
        val effectiveSystem = if (ultraCompact) request.systemPrompt.take(700) else request.systemPrompt
        if (effectiveSystem.isNotBlank()) {
            messagesJson.put(JSONObject().apply {
                put("role", "system")
                put("content", effectiveSystem)
            })
        }

        val imageAttachments = request.attachments.filter { it.bitmap != null }
        val lastUserIdx = compacted.turns.indexOfLast { it.role == "user" }
        compacted.turns.forEachIndexed { idx, turn ->
            val isLastUser = idx == lastUserIdx && turn.role == "user"
            val textBody = if (isLastUser && request.attachments.any { !it.textSnippet.isNullOrBlank() }) {
                buildString {
                    append(turn.content)
                    request.attachments.filter { !it.textSnippet.isNullOrBlank() }.forEach { att ->
                        append("\n\n[Attached File: ${att.name}]\n")
                        append(att.textSnippet)
                    }
                }
            } else {
                turn.content
            }
            messagesJson.put(JSONObject().apply {
                put("role", turn.role)
                if (isLastUser && imageAttachments.isNotEmpty()) {
                    val parts = JSONArray()
                    parts.put(JSONObject().apply {
                        put("type", "text")
                        put("text", textBody.ifBlank { "Inspect and answer questions about the attached image(s)." })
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
                    put("content", textBody)
                }
            })
        }

        val maxOutputTokens = ConversationContextCompactor.recommendedMaxOutputTokens(
            model = request.model,
            estimatedInputTokens = compacted.estimatedInputTokens
        )

        val parsedToolsArray = request.toolsSchemaJson?.takeIf { it.isNotBlank() }?.let {
            runCatching { JSONArray(it) }.getOrNull()?.takeIf { arr -> arr.length() > 0 }
        }
        val wantsReasoningEffort = request.enableHighThinking || ModelCapability.REASONING in request.model.capabilities
        fun buildPayload(includeReasoning: Boolean, includeTools: Boolean): JSONObject = JSONObject().apply {
            put("model", request.model.id)
            put("messages", messagesJson)
            put("stream", true)
            put("max_tokens", maxOutputTokens)
            if (request.model.isFree) {
                put("provider", JSONObject().apply {
                    put("allow_fallbacks", false)
                })
            }
            if (includeReasoning) {
                put("reasoning", JSONObject().apply {
                    put("effort", if (request.enableHighThinking) "high" else "medium")
                    put("exclude", false)
                })
            }
            if (includeTools && parsedToolsArray != null) {
                put("tools", parsedToolsArray)
            }
            request.temperature?.let { put("temperature", it.toDouble()) }
        }

        val textAcc = StringBuilder()
        val reasonAcc = StringBuilder()
        val toolCallIds = mutableMapOf<Int, String>()
        val toolCallNames = mutableMapOf<Int, StringBuilder>()
        val toolCallArgs = mutableMapOf<Int, StringBuilder>()
        var finishReason = ""
        var includeReasoning = wantsReasoningEffort
        var includeTools = parsedToolsArray != null

        return try {
            for (attemptIdx in 0..2) {
                val httpReq = Request.Builder()
                    .url("https://openrouter.ai/api/v1/chat/completions")
                    .header("Authorization", "Bearer $apiKey")
                    .header("Content-Type", "application/json")
                    .header("HTTP-Referer", "https://aio-mobile.app")
                    .header("X-Title", "AIO Mobile")
                    .post(buildPayload(includeReasoning, includeTools).toString().toRequestBody("application/json".toMediaType()))
                    .build()

                var retryWithoutOptionalField = false
                client.newCall(httpReq).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        val errText = resp.body?.string().orEmpty()
                        if (attemptIdx < 2 && (resp.code == 400 || resp.code == 422 || resp.code == 404)) {
                            if (includeTools && (errText.contains("tool", ignoreCase = true) ||
                                    errText.contains("function", ignoreCase = true) ||
                                    errText.contains("support tool use", ignoreCase = true))
                            ) {
                                includeTools = false
                                retryWithoutOptionalField = true
                                return@use
                            }
                            if (includeReasoning && (errText.contains("reasoning", ignoreCase = true) ||
                                    errText.contains("unsupported", ignoreCase = true) ||
                                    errText.contains("unknown field", ignoreCase = true))
                            ) {
                                includeReasoning = false
                                retryWithoutOptionalField = true
                                return@use
                            }
                        }
                        if (!ultraCompact && isContextLengthError(resp.code, errText)) {
                            return AttemptOutcome.ContextOverflowRetryable(
                                "OpenRouter context limit hit; compacting thread history…"
                            )
                        }
                        val retryAfterHeader = resp.header("Retry-After").orEmpty()
                        val retryMs = com.example.engine.CrashRecoveryCoordinator.parseRetryAfterMillis(
                            retryAfterHeader.ifBlank { null },
                            errText
                        )
                        val waitSec = (retryMs / 1000L).coerceAtLeast(1L)
                        val msg = when (resp.code) {
                            429 -> "OpenRouter rate limit reached for ${request.model.displayName} (retry in ${waitSec}s)."
                            else -> ProviderTelemetryUtils.sanitizeHttpErrorBody(resp.code, errText, "OpenRouter", request.model.displayName)
                        }
                        return AttemptOutcome.Failure(
                            message = msg,
                            isRateLimit = resp.code == 429,
                            isUnavailable = resp.code == 404 || resp.code == 503,
                            statusCode = resp.code,
                            retryAfterMs = if (resp.code == 429) retryMs else null,
                            sourceHeader = if (retryAfterHeader.isNotBlank()) "Retry-After: $retryAfterHeader" else ""
                        )
                    }

                    val body = resp.body ?: return AttemptOutcome.Failure("Empty response stream from OpenRouter.")

                    BufferedReader(InputStreamReader(body.byteStream())).use { reader ->
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val line = reader.readLine() ?: break
                            if (!line.startsWith("data:")) continue
                            val data = line.removePrefix("data:").trim()
                            if (data == "[DONE]" || data.isBlank()) continue
                            try {
                                val obj = JSONObject(data)
                                val errorObj = obj.optJSONObject("error")
                                if (errorObj != null) {
                                    val errMsg = optStringNonNull(errorObj, "message").ifBlank { "OpenRouter stream error" }
                                    if (!ultraCompact && textAcc.isEmpty() && isContextLengthError(400, errMsg)) {
                                        return AttemptOutcome.ContextOverflowRetryable(errMsg)
                                    }
                                    return AttemptOutcome.Failure(errMsg)
                                }
                                val choices = obj.optJSONArray("choices") ?: continue
                                val firstChoice = choices.optJSONObject(0) ?: continue
                                val fr = optStringNonNull(firstChoice, "finish_reason")
                                if (fr.isNotBlank()) finishReason = fr

                                val delta = firstChoice.optJSONObject("delta") ?: firstChoice.optJSONObject("message") ?: continue
                                val contentDelta = optStringNonNull(delta, "content")
                                val reasoningDelta = extractReasoningDelta(delta)
                                val tcArr = delta.optJSONArray("tool_calls")
                                if (tcArr != null) {
                                    for (i in 0 until tcArr.length()) {
                                        val tc = tcArr.optJSONObject(i) ?: continue
                                        val idx = tc.optInt("index", i)
                                        val id = optStringNonNull(tc, "id")
                                        if (id.isNotBlank()) toolCallIds[idx] = id
                                        val fn = tc.optJSONObject("function") ?: continue
                                        val fnName = optStringNonNull(fn, "name")
                                        if (fnName.isNotEmpty()) {
                                            toolCallNames.getOrPut(idx) { StringBuilder() }.append(fnName)
                                        }
                                        val fnArgs = optStringNonNull(fn, "arguments")
                                        if (fnArgs.isNotEmpty()) {
                                            toolCallArgs.getOrPut(idx) { StringBuilder() }.append(fnArgs)
                                        }
                                    }
                                }
                                if (contentDelta.isNotEmpty() || reasoningDelta.isNotEmpty()) {
                                    textAcc.append(contentDelta)
                                    reasonAcc.append(reasoningDelta)
                                    emitDelta(contentDelta, reasoningDelta)
                                }
                            } catch (_: Exception) {
                                // Ignore keepalive / partial SSE comments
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

            if (finishReason == "length" && textAcc.isEmpty() && reasonAcc.isEmpty() && parsedCalls.isEmpty() && !ultraCompact) {
                return AttemptOutcome.ContextOverflowRetryable("OpenRouter hit output length limit before replying.")
            }

            AttemptOutcome.Success(
                fullText = textAcc.toString(),
                reasoningTrace = reasonAcc.toString(),
                finishReason = finishReason,
                toolCalls = parsedCalls
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AttemptOutcome.Failure(e.localizedMessage ?: "OpenRouter request failed")
        }
    }

    private fun extractReasoningDelta(delta: JSONObject): String {
        val direct = optStringNonNull(delta, "reasoning").ifEmpty { optStringNonNull(delta, "reasoning_content") }
        if (direct.isNotEmpty()) return direct
        val details = delta.optJSONArray("reasoning_details") ?: return ""
        return buildString {
            for (i in 0 until details.length()) {
                val item = details.optJSONObject(i) ?: continue
                val t = optStringNonNull(item, "text").ifEmpty { optStringNonNull(item, "summary") }
                if (t.isNotEmpty()) append(t)
            }
        }
    }

    private fun isContextLengthError(httpCode: Int, rawError: String): Boolean {
        if (httpCode != 400 && httpCode != 413 && httpCode != 422) return false
        val lower = rawError.lowercase()
        return "context" in lower ||
            "length" in lower ||
            "token" in lower ||
            "too long" in lower ||
            "maximum" in lower
    }

    private fun defaultFallbackFreeAnchor(): List<CatalogModel> = listOf(
        CatalogModel(
            id = "openrouter/free",
            providerId = ProviderId.OPENROUTER,
            displayName = "OpenRouter Free Router",
            description = "Dynamic free-model meta-router. Refresh catalog to browse all live OpenRouter models.",
            contextLength = 128_000,
            promptPricePerMillion = 0.0,
            completionPricePerMillion = 0.0,
            isFree = true,
            isAvailable = true,
            capabilities = setOf(ModelCapability.TEXT, ModelCapability.STREAMING, ModelCapability.FAST)
        )
    )

    companion object {
        internal fun optStringNonNull(obj: JSONObject, key: String): String {
            if (!obj.has(key) || obj.isNull(key)) return ""
            val value = obj.opt(key) ?: return ""
            if (value == JSONObject.NULL) return ""
            return value.toString()
        }
    }
}
