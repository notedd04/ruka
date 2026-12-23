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
        .build(),
    private val customBearerOverride: (() -> String)? = null
) : ProviderAdapter {

    private fun resolveApiKey(): String {
        if (customBearerOverride != null) return customBearerOverride.invoke().trim()
        return keyVault.getKey(SecretProviderKey.OPENROUTER).trim()
    }

    override val providerId: ProviderId = ProviderId.OPENROUTER

    @Volatile
    private var cachedModels: List<CatalogModel> = emptyList()

    fun invalidateCatalogCache() {
        cachedModels = emptyList()
    }

    override suspend fun checkHealth(): ProviderHealth {
        val hasKey = resolveApiKey().isNotBlank()
        val count = if (hasKey) cachedModels.size else 0
        return ProviderHealth(
            providerId = ProviderId.OPENROUTER,
            configured = hasKey,
            availableModelCount = count,
            statusMessage = when {
                hasKey && count > 0 -> "Connected ($count live models, ${cachedModels.count { it.isFree }} free)"
                hasKey -> "API key ready — tap Refresh to discover models"
                else -> "Add an OpenRouter API key in Settings to discover models"
            }
        )
    }

    override suspend fun discoverModels(forceRefresh: Boolean): Result<List<CatalogModel>> =
        withContext(Dispatchers.IO) {
            val apiKey = resolveApiKey()
            if (apiKey.isBlank()) {
                cachedModels = emptyList()
                return@withContext Result.success(emptyList())
            }
            if (!forceRefresh && cachedModels.isNotEmpty()) {
                return@withContext Result.success(cachedModels)
            }
            try {
                val req = Request.Builder()
                    .url("https://openrouter.ai/api/v1/models")
                    .header("Authorization", "Bearer $apiKey")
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
                            notes = "Zero-cost routing; never falls back to paid models.",
                            supportsTools = true
                        )
                    )

                    for (i in 0 until data.length()) {
                        val obj = data.optJSONObject(i) ?: continue
                        val parsedModel = parseOpenRouterModelEntry(obj) ?: continue
                        parsed.add(parsedModel)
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
        val apiKey = resolveApiKey()
        if (apiKey.isBlank()) {
            emit(
                NormalizedStreamEvent.Error(
                    message = "OpenRouter API key not configured. Open Model Library > Setup OpenRouter to add your key.",
                    statusCode = 401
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
        val combinedReasoningBlocks = mutableListOf<ReasoningBlock>()
        var currentRequest = request
        var ultraCompact = false
        var forceDisableReasoning = request.forceDisableReasoning
        var continuationPasses = 0
        var lastPromptTokens = 0
        var lastCachedTokens = 0
        var totalOutputTokens = 0

        val startMs = System.currentTimeMillis()
        while (true) {
            val attempt = executeOpenRouterStream(
                apiKey = apiKey,
                request = currentRequest,
                ultraCompact = ultraCompact,
                forceDisableReasoning = forceDisableReasoning,
                emitDelta = { delta, reason -> emit(NormalizedStreamEvent.Delta(delta, reason)) }
            )

            when (attempt) {
                is AttemptOutcome.Success -> {
                    combinedText.append(attempt.fullText)
                    if (attempt.reasoningTrace.isNotBlank()) {
                        if (combinedReason.isNotEmpty()) combinedReason.append("\n")
                        combinedReason.append(attempt.reasoningTrace)
                    }
                    if (attempt.reasoningBlocks.isNotEmpty()) {
                        combinedReasoningBlocks.addAll(attempt.reasoningBlocks)
                    }
                    if (attempt.promptTokens > 0) lastPromptTokens = attempt.promptTokens
                    if (attempt.cachedTokens > 0) lastCachedTokens = attempt.cachedTokens
                    if (attempt.outputTokens > 0) totalOutputTokens += attempt.outputTokens

                    // Auto-continue if finish_reason == "length" cut off reasoning or mid-answer
                    val hitLengthCutoff = attempt.finishReason == "length" && attempt.toolCalls.isEmpty()
                    if (hitLengthCutoff && continuationPasses < 2) {
                        continuationPasses++
                        val continuationTurns = if (combinedText.isNotBlank()) {
                            currentRequest.messages + listOf(
                                ChatTurn("assistant", combinedText.toString(), reasoningBlocks = combinedReasoningBlocks.toList()),
                                ChatTurn("user", "Continue seamlessly and deliver your complete final answer now without repeating prior content.")
                            )
                        } else {
                            forceDisableReasoning = true
                            currentRequest.messages + ChatTurn(
                                "user",
                                "Respond concisely with only your final visible answer now (skip extended internal thinking)."
                            )
                        }
                        currentRequest = currentRequest.copy(messages = continuationTurns)
                        continue
                    }

                    // NEVER promote internal reasoningTrace into visible fullText
                    val finalText = combinedText.toString()
                    if (finalText.isBlank() && attempt.toolCalls.isEmpty()) {
                        val reasonHint = if (combinedReason.isNotBlank()) {
                            "${request.model.displayName} exhausted output tokens in internal reasoning without a visible answer. Please retry or lower thinking effort."
                        } else {
                            "${request.model.displayName} returned an empty visible response. Please retry."
                        }
                        emit(
                            NormalizedStreamEvent.Error(
                                message = reasonHint,
                                errorKind = if (attempt.finishReason == "length") ProviderErrorKind.CONTEXT_OVERFLOW else ProviderErrorKind.UNKNOWN,
                                routePath = "openrouter_sse"
                            )
                        )
                    } else {
                        emit(
                            NormalizedStreamEvent.Completed(
                                fullText = finalText,
                                reasoningTrace = combinedReason.toString(),
                                reasoningBlocks = combinedReasoningBlocks.toList(),
                                stopReason = attempt.finishReason,
                                estimatedTokens = totalOutputTokens.takeIf { it > 0 }
                                    ?: (finalText.length / 4).coerceAtLeast(1),
                                toolCalls = attempt.toolCalls,
                                actualModelId = request.model.id,
                                providerId = ProviderId.OPENROUTER.id,
                                routePath = "openrouter_sse",
                                statusCode = 200,
                                promptTokens = lastPromptTokens,
                                cachedTokens = lastCachedTokens,
                                outputTokens = totalOutputTokens,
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
                            errorKind = ProviderErrorKind.CONTEXT_OVERFLOW,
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
                            errorKind = attempt.errorKind,
                            isRateLimit = attempt.isRateLimit,
                            isUnavailable = attempt.isUnavailable,
                            statusCode = attempt.statusCode,
                            retryAfterMs = attempt.retryAfterMs,
                            sourceHeader = attempt.sourceHeader,
                            routePath = "openrouter_sse",
                            isTimeout = attempt.isTimeout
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
            val toolCalls: List<StructuredToolCall> = emptyList(),
            val reasoningBlocks: List<ReasoningBlock> = emptyList(),
            val promptTokens: Int = 0,
            val cachedTokens: Int = 0,
            val outputTokens: Int = 0
        ) : AttemptOutcome

        data class ContextOverflowRetryable(val message: String) : AttemptOutcome
        data class Failure(
            val message: String,
            val errorKind: ProviderErrorKind = ProviderErrorKind.UNKNOWN,
            val isRateLimit: Boolean = false,
            val isUnavailable: Boolean = false,
            val statusCode: Int = 0,
            val retryAfterMs: Long? = null,
            val sourceHeader: String = "",
            val isTimeout: Boolean = false
        ) : AttemptOutcome
    }

    private suspend fun executeOpenRouterStream(
        apiKey: String,
        request: NormalizedChatRequest,
        ultraCompact: Boolean,
        forceDisableReasoning: Boolean,
        emitDelta: suspend (String, String) -> Unit
    ): AttemptOutcome {
        val rawEstTokens = (request.systemPrompt.length + request.messages.sumOf {
            it.content.length + it.toolResults.sumOf { tr -> tr.content.length }
        }) / 3 + 256
        val compacted = if (!ultraCompact &&
            request.messages.size <= 12 &&
            rawEstTokens < (request.model.contextLength * 0.40).toInt().coerceIn(3_600, 32_000)
        ) {
            ConversationContextCompactor.CompactedHistory(
                turns = request.messages,
                summarizedTurnCount = 0,
                estimatedInputTokens = rawEstTokens
            )
        } else {
            ConversationContextCompactor.compactForRequest(
                messages = request.messages,
                systemPrompt = request.systemPrompt,
                model = request.model,
                maxRecentTurns = if (ultraCompact) 4 else 8,
                ultraCompact = ultraCompact
            )
        }

        val messagesJson = JSONArray()
        val effectiveSystem = if (ultraCompact) request.systemPrompt.take(700) else request.systemPrompt
        if (effectiveSystem.isNotBlank()) {
            messagesJson.put(JSONObject().apply {
                put("role", "system")
                put("content", effectiveSystem)
            })
        }

        val imageAttachments = request.attachments.filter { it.bitmap != null }
        val unsupportedBinaryAttachments = request.attachments.filter {
            it.bitmap == null && it.textSnippet.isNullOrBlank() && it.bytes != null
        }
        val lastUserIdx = compacted.turns.indexOfLast { it.role == "user" }
        compacted.turns.forEachIndexed { idx, turn ->
            when (turn.role) {
                "tool" -> {
                    if (turn.toolResults.isNotEmpty()) {
                        turn.toolResults.forEach { tr ->
                            messagesJson.put(JSONObject().apply {
                                put("role", "tool")
                                put("tool_call_id", tr.toolCallId)
                                if (tr.name.isNotBlank()) put("name", tr.name)
                                put("content", tr.content)
                            })
                        }
                    }
                    if (turn.content.isNotBlank()) {
                        messagesJson.put(JSONObject().apply {
                            put("role", "user")
                            put("content", turn.content)
                        })
                    }
                }
                "assistant" -> {
                    messagesJson.put(JSONObject().apply {
                        put("role", "assistant")
                        if (turn.toolCalls.isNotEmpty()) {
                            put("content", if (turn.content.isBlank()) JSONObject.NULL else turn.content)
                            put("tool_calls", JSONArray().apply {
                                turn.toolCalls.forEachIndexed { tcIdx, tc ->
                                    put(JSONObject().apply {
                                        put("id", tc.id.ifBlank { "call_${idx}_$tcIdx" })
                                        put("type", "function")
                                        put("function", JSONObject().apply {
                                            put("name", tc.name)
                                            put("arguments", tc.argumentsJson.ifBlank { "{}" })
                                        })
                                    })
                                }
                            })
                        } else {
                            put("content", turn.content)
                        }
                        val details = turn.reasoningBlocks.mapNotNull { blk ->
                            blk.rawJson?.let { runCatching { JSONObject(it) }.getOrNull() }
                        }
                        if (details.isNotEmpty()) {
                            put("reasoning_details", JSONArray(details))
                        }
                    })
                }
                else -> {
                    val isLastUser = idx == lastUserIdx && turn.role == "user"
                    val textBody = if (isLastUser && (request.attachments.any { !it.textSnippet.isNullOrBlank() } || unsupportedBinaryAttachments.isNotEmpty())) {
                        buildString {
                            append(turn.content)
                            request.attachments.filter { !it.textSnippet.isNullOrBlank() }.forEach { att ->
                                append("\n\n[Attached File: ${att.name}]\n")
                                append(att.textSnippet)
                            }
                            unsupportedBinaryAttachments.forEach { att ->
                                append("\n\n[Attachment Note: Binary attachment \"${att.name}\" (${att.mimeType}) is not directly supported as inline media on OpenRouter and was omitted.]")
                            }
                        }
                    } else {
                        turn.content
                    }
                    messagesJson.put(JSONObject().apply {
                        put("role", "user")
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
            }
        }

        val maxOutputTokens = ConversationContextCompactor.recommendedMaxOutputTokens(
            model = request.model,
            estimatedInputTokens = compacted.estimatedInputTokens
        )

        val parsedToolsArray = request.toolsSchemaJson?.takeIf { it.isNotBlank() }?.let {
            runCatching { JSONArray(it) }.getOrNull()?.takeIf { arr -> arr.length() > 0 }
        }
        val wantsHighReasoning = request.enableHighThinking && !forceDisableReasoning && !request.forceDisableReasoning
        val strippedFields = mutableSetOf<String>()
        val includeTools = parsedToolsArray != null && request.model.supportsTools

        fun buildPayload(): JSONObject = JSONObject().apply {
            put("model", request.model.id)
            put("messages", messagesJson)
            put("stream", true)
            if ("stream_options" !in strippedFields) {
                put("stream_options", JSONObject().put("include_usage", true))
            }
            put("max_tokens", maxOutputTokens)
            if (request.model.isFree) {
                put("provider", JSONObject().apply {
                    put("allow_fallbacks", false)
                })
            }
            if ("reasoning" !in strippedFields) {
                if (wantsHighReasoning) {
                    put("reasoning", JSONObject().apply {
                        put("effort", "high")
                        put("exclude", false)
                    })
                } else if (forceDisableReasoning || request.forceDisableReasoning) {
                    put("reasoning", JSONObject().apply {
                        put("effort", "low")
                        put("exclude", true)
                    })
                }
            }
            if (includeTools) {
                put("tools", parsedToolsArray)
            }
            request.temperature?.let { put("temperature", it.toDouble()) }
        }

        val textAcc = StringBuilder()
        val reasonAcc = StringBuilder()
        val reasoningDetailBlocks = mutableListOf<ReasoningBlock>()
        val toolCallIds = mutableMapOf<Int, String>()
        val toolCallNames = mutableMapOf<Int, StringBuilder>()
        val toolCallArgs = mutableMapOf<Int, StringBuilder>()
        var finishReason = ""
        var promptTokens = 0
        var cachedTokens = 0
        var outputTokens = 0

        return try {
            for (attemptIdx in 0..3) {
                val httpReq = Request.Builder()
                    .url("https://openrouter.ai/api/v1/chat/completions")
                    .header("Authorization", "Bearer $apiKey")
                    .header("Content-Type", "application/json")
                    .header("HTTP-Referer", "https://aio-mobile.app")
                    .header("X-Title", "AIO Mobile")
                    .post(buildPayload().toString().toRequestBody("application/json".toMediaType()))
                    .build()

                var retryWithoutOptionalField = false
                client.newCall(httpReq).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        val errText = resp.body?.string().orEmpty()
                        if (attemptIdx < 3 && (resp.code == 400 || resp.code == 422)) {
                            if ("stream_options" !in strippedFields && errText.contains("stream_options", ignoreCase = true)) {
                                strippedFields += "stream_options"
                                retryWithoutOptionalField = true
                                return@use
                            }
                            if ("reasoning" !in strippedFields && (errText.contains("reasoning", ignoreCase = true) ||
                                    errText.contains("unknown field", ignoreCase = true))
                            ) {
                                strippedFields += "reasoning"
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
                        val kind = when (resp.code) {
                            401, 403 -> ProviderErrorKind.AUTH_EXPIRED
                            402 -> ProviderErrorKind.PAYMENT_REQUIRED
                            404 -> ProviderErrorKind.MODEL_NOT_FOUND
                            413 -> ProviderErrorKind.CONTEXT_OVERFLOW
                            429 -> ProviderErrorKind.RATE_LIMIT
                            504 -> ProviderErrorKind.TIMEOUT
                            400, 422 -> ProviderErrorKind.BAD_REQUEST
                            in 500..599 -> ProviderErrorKind.UNAVAILABLE
                            else -> ProviderErrorKind.UNKNOWN
                        }
                        return AttemptOutcome.Failure(
                            message = msg,
                            errorKind = kind,
                            isRateLimit = resp.code == 429,
                            isUnavailable = resp.code in listOf(404, 500, 502, 503, 504),
                            statusCode = resp.code,
                            retryAfterMs = if (resp.code == 429) retryMs else null,
                            sourceHeader = if (retryAfterHeader.isNotBlank()) "Retry-After: $retryAfterHeader" else "",
                            isTimeout = resp.code == 504
                        )
                    }

                    val body = resp.body ?: return AttemptOutcome.Failure(
                        message = "Empty response stream from OpenRouter.",
                        errorKind = ProviderErrorKind.UNAVAILABLE
                    )

                    BufferedReader(InputStreamReader(body.byteStream())).use { reader ->
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val line = reader.readLine() ?: break
                            if (!line.startsWith("data:")) continue
                            val data = line.removePrefix("data:").trim()
                            if (data == "[DONE]" || data.isBlank()) continue
                            val obj = try {
                                JSONObject(data)
                            } catch (_: Exception) {
                                continue
                            }
                            val errorObj = obj.optJSONObject("error")
                            if (errorObj != null) {
                                val parsedErr = classifyOpenRouterSseError(errorObj, request.model.displayName)
                                if (!ultraCompact && textAcc.isEmpty() && isContextLengthError(parsedErr.statusCode.takeIf { it > 0 } ?: 400, parsedErr.message)) {
                                    return AttemptOutcome.ContextOverflowRetryable(parsedErr.message)
                                }
                                val kind = when {
                                    parsedErr.isRateLimit -> ProviderErrorKind.RATE_LIMIT
                                    parsedErr.isTimeout -> ProviderErrorKind.TIMEOUT
                                    parsedErr.statusCode in listOf(401, 403) -> ProviderErrorKind.AUTH_EXPIRED
                                    parsedErr.statusCode == 402 -> ProviderErrorKind.PAYMENT_REQUIRED
                                    parsedErr.statusCode == 404 -> ProviderErrorKind.MODEL_NOT_FOUND
                                    parsedErr.isUnavailable -> ProviderErrorKind.UNAVAILABLE
                                    else -> ProviderErrorKind.UNKNOWN
                                }
                                return AttemptOutcome.Failure(
                                    message = parsedErr.message,
                                    errorKind = kind,
                                    isRateLimit = parsedErr.isRateLimit,
                                    isUnavailable = parsedErr.isUnavailable,
                                    statusCode = parsedErr.statusCode,
                                    retryAfterMs = parsedErr.retryAfterMs,
                                    isTimeout = parsedErr.isTimeout
                                )
                            }
                            obj.optJSONObject("usage")?.let { usage ->
                                val p = usage.optInt("prompt_tokens", 0)
                                val c = usage.optInt("completion_tokens", 0)
                                val cached = usage.optJSONObject("prompt_tokens_details")?.optInt("cached_tokens", 0) ?: 0
                                if (p > 0) promptTokens = p
                                if (c > 0) outputTokens = c
                                if (cached > 0) cachedTokens = cached
                            }
                            val choices = obj.optJSONArray("choices") ?: continue
                            val firstChoice = choices.optJSONObject(0) ?: continue
                            val fr = optStringNonNull(firstChoice, "finish_reason")
                            if (fr.isNotBlank()) finishReason = fr

                            val delta = firstChoice.optJSONObject("delta") ?: firstChoice.optJSONObject("message") ?: continue
                            val contentDelta = optStringNonNull(delta, "content")
                            val reasoningDelta = extractReasoningDelta(delta, reasoningDetailBlocks)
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
                        }
                    }
                }
                if (!retryWithoutOptionalField) break
            }

            val parsedCalls = toolCallNames.keys.sorted().mapNotNull { idx ->
                val fnName = toolCallNames[idx]?.toString()?.trim().orEmpty()
                if (fnName.isBlank()) null
                else StructuredToolCall(
                    id = toolCallIds[idx].orEmpty().ifBlank { "call_$idx" },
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
                toolCalls = parsedCalls,
                reasoningBlocks = reasoningDetailBlocks,
                promptTokens = promptTokens,
                cachedTokens = cachedTokens,
                outputTokens = outputTokens
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: java.net.SocketTimeoutException) {
            AttemptOutcome.Failure(
                message = "OpenRouter stream timed out waiting for ${request.model.displayName}.",
                errorKind = ProviderErrorKind.TIMEOUT,
                isUnavailable = true,
                statusCode = 504,
                isTimeout = true
            )
        } catch (e: java.io.InterruptedIOException) {
            AttemptOutcome.Failure(
                message = "OpenRouter stream interrupted waiting for next token.",
                errorKind = ProviderErrorKind.TIMEOUT,
                isUnavailable = true,
                statusCode = 504,
                isTimeout = true
            )
        } catch (e: Exception) {
            AttemptOutcome.Failure(
                message = e.localizedMessage ?: "OpenRouter request failed",
                errorKind = ProviderErrorKind.NETWORK
            )
        }
    }

    private fun extractReasoningDelta(
        delta: JSONObject,
        reasoningDetailBlocks: MutableList<ReasoningBlock>
    ): String {
        val details = delta.optJSONArray("reasoning_details")
        if (details != null) {
            for (i in 0 until details.length()) {
                val item = details.optJSONObject(i) ?: continue
                val t = optStringNonNull(item, "text").ifEmpty { optStringNonNull(item, "summary") }
                reasoningDetailBlocks.add(
                    ReasoningBlock(
                        type = optStringNonNull(item, "type").ifBlank { "reasoning" },
                        text = t,
                        signature = optStringNonNull(item, "signature").ifBlank { null },
                        data = optStringNonNull(item, "data").ifBlank { null },
                        rawJson = item.toString()
                    )
                )
            }
        }
        val direct = optStringNonNull(delta, "reasoning").ifEmpty { optStringNonNull(delta, "reasoning_content") }
        if (direct.isNotEmpty()) return direct
        if (details == null) return ""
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
        internal data class ParsedSseError(
            val message: String,
            val statusCode: Int,
            val isRateLimit: Boolean,
            val isUnavailable: Boolean,
            val isTimeout: Boolean,
            val retryAfterMs: Long?
        )

        internal fun parseOpenRouterModelEntry(obj: JSONObject): CatalogModel? {
            val id = optStringNonNull(obj, "id").takeIf { it.isNotBlank() } ?: return null
            val name = optStringNonNull(obj, "name").ifBlank { id }
            val desc = optStringNonNull(obj, "description")
            val contextLen = obj.optInt("context_length", 32_768).coerceAtLeast(1_024)
            val pricing = obj.optJSONObject("pricing")
            val promptRaw = pricing?.let { optStringNonNull(it, "prompt") }?.toDoubleOrNull()
            val completionRaw = pricing?.let { optStringNonNull(it, "completion") }?.toDoubleOrNull()
            val promptPrice = promptRaw?.takeIf { it >= 0.0 }?.times(1_000_000.0)
            val completionPrice = completionRaw?.takeIf { it >= 0.0 }?.times(1_000_000.0)
            val isFreeModel = id.endsWith(":free") ||
                id == "openrouter/free" ||
                (promptPrice == 0.0 && completionPrice == 0.0)

            val supportedParams = obj.optJSONArray("supported_parameters")?.let { arr ->
                (0 until arr.length()).map { arr.optString(it).lowercase() }.toSet()
            }
            val supportsTools = supportedParams?.let { "tools" in it } ?: true
            val maxCompletionTokens = obj.optJSONObject("top_provider")
                ?.optInt("max_completion_tokens", 0)
                ?.takeIf { it > 0 }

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
            if (supportedParams?.any { it == "reasoning" || it == "include_reasoning" } == true ||
                "r1" in lowerId || "reason" in lowerId || "think" in lowerId ||
                "flint" in lowerId || "o3" in lowerId || "o4" in lowerId
            ) {
                caps.add(ModelCapability.REASONING)
            }
            if ("flash" in lowerId || "mini" in lowerId || "lite" in lowerId || "8b" in lowerId) {
                caps.add(ModelCapability.FAST)
            }

            val notes = when {
                id == "openrouter/auto" -> "Dynamic router billed at selected model rates."
                isFreeModel -> "Free tier (:free) — subject to dynamic rate limits."
                else -> "Paid per-token OpenRouter endpoint."
            }

            return CatalogModel(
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
                notes = notes,
                supportsTools = supportsTools,
                maxCompletionTokens = maxCompletionTokens
            )
        }

        internal fun classifyOpenRouterSseError(
            errorObj: JSONObject,
            modelDisplayName: String
        ): ParsedSseError {
            val rawCode = errorObj.opt("code")?.toString()?.toIntOrNull() ?: 0
            val baseMsg = optStringNonNull(errorObj, "message").ifBlank { "OpenRouter stream error" }
            val meta = errorObj.optJSONObject("metadata")
            val upstreamProvider = meta?.let { optStringNonNull(it, "provider_name") }.orEmpty()
            val rawDetail = meta?.let { optStringNonNull(it, "raw") }.orEmpty()
            val cleanRaw = rawDetail.trim().let { raw ->
                if (raw.startsWith("{")) {
                    runCatching {
                        val j = JSONObject(raw)
                        optStringNonNull(j.optJSONObject("error") ?: j, "message")
                    }.getOrDefault("")
                } else {
                    raw
                }
            }.replace(Regex("\\s+"), " ").take(140).trim()

            val combinedHay = "$baseMsg $cleanRaw".lowercase()
            val isRateLimit = rawCode == 429 ||
                "rate limit" in combinedHay ||
                "too many requests" in combinedHay ||
                "quota" in combinedHay
            val isTimeout = rawCode == 504 || "timed out" in combinedHay || "timeout" in combinedHay
            val isUnavailable = rawCode in listOf(404, 500, 502, 503, 504) ||
                "overloaded" in combinedHay ||
                "no instances" in combinedHay
            val effectiveCode = when {
                rawCode in 400..599 -> rawCode
                isRateLimit -> 429
                isTimeout -> 504
                else -> 0
            }
            val retryMs = if (isRateLimit) {
                com.example.engine.CrashRecoveryCoordinator.parseRetryAfterMillis(null, "$baseMsg $rawDetail")
            } else null

            val providerPrefix = if (upstreamProvider.isNotBlank()) "[$upstreamProvider] " else ""
            val detailSuffix = if (cleanRaw.isNotBlank() && !cleanRaw.equals(baseMsg, ignoreCase = true)) {
                " ($cleanRaw)"
            } else ""
            val displayMsg = when (effectiveCode) {
                429 -> "OpenRouter rate limit for $modelDisplayName: $providerPrefix$baseMsg$detailSuffix".take(220)
                402 -> "OpenRouter credits required (HTTP 402): $baseMsg$detailSuffix".take(220)
                401, 403 -> "OpenRouter authentication rejected (HTTP $effectiveCode): $baseMsg$detailSuffix".take(220)
                else -> "$providerPrefix$baseMsg$detailSuffix".trim().take(220)
            }

            return ParsedSseError(
                message = displayMsg,
                statusCode = effectiveCode,
                isRateLimit = isRateLimit,
                isUnavailable = isUnavailable,
                isTimeout = isTimeout,
                retryAfterMs = retryMs
            )
        }

        internal fun optStringNonNull(obj: JSONObject, key: String): String {
            if (!obj.has(key) || obj.isNull(key)) return ""
            val value = obj.opt(key) ?: return ""
            if (value == JSONObject.NULL) return ""
            return value.toString()
        }
    }
}
