package com.example.ai

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.example.core.security.EncryptedKeyVault
import com.example.core.security.SecretProviderKey
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.ConnectionPool
import okhttp3.CookieJar
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import java.util.concurrent.ThreadLocalRandom
import java.util.concurrent.TimeUnit

/**
 * Shared request coordinator for Pollinations endpoints:
 * - Bounds concurrent in-flight calls via [Semaphore] so rapid triggers don't flood public gateways.
 * - Honors server `Retry-After` headers honestly per endpoint without rotating spoofed sessions.
 * - Deduplicates identical concurrent image requests and applies bounded jittered backoff on transient 5xx.
 */
object PollinationsRequestCoordinator {
    const val ENDPOINT_TEXT_PRIMARY = "pollinations:text:primary"
    const val ENDPOINT_TEXT_FALLBACK = "pollinations:text:gen"
    const val ENDPOINT_IMAGE_PRIMARY = "pollinations:image"

    private const val MAX_COOLDOWN_MS = 120_000L
    private const val DEFAULT_429_COOLDOWN_MS = 4_000L
    private const val PAYMENT_REQUIRED_BLOCK_MS = 15 * 60_000L

    private val semaphore = Semaphore(permits = 2)
    private val cooldownMutex = Mutex()
    private val cooldownUntilMs = HashMap<String, Long>()
    @Volatile
    private var paymentBlockedUntilMs: Long = 0L

    private val imageDedupMutex = Mutex()
    private val inFlightImages = HashMap<String, CompletableDeferred<Result<ByteArray>>>()

    fun isPaymentBlocked(nowMs: Long = System.currentTimeMillis()): Boolean = nowMs < paymentBlockedUntilMs

    fun recordPaymentRequired(nowMs: Long = System.currentTimeMillis()) {
        paymentBlockedUntilMs = nowMs + PAYMENT_REQUIRED_BLOCK_MS
    }

    fun clearPaymentBlock() {
        paymentBlockedUntilMs = 0L
    }

    suspend fun <T> withPermit(block: suspend () -> T): T = semaphore.withPermit { block() }

    /** Parses integer seconds or IMF-fixdate `Retry-After` values cleanly for API 24+. */
    fun parseRetryAfterMillis(
        headerValue: String?,
        nowMs: Long = System.currentTimeMillis()
    ): Long {
        val raw = headerValue?.trim().orEmpty()
        if (raw.isEmpty()) return DEFAULT_429_COOLDOWN_MS
        raw.toLongOrNull()?.let { seconds ->
            return (seconds * 1_000L).coerceIn(1_000L, MAX_COOLDOWN_MS)
        }
        val parsedDateMs = runCatching {
            val fmt = SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss zzz", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("GMT")
            }
            fmt.parse(raw)?.time
        }.getOrNull()
        if (parsedDateMs != null) {
            return (parsedDateMs - nowMs).coerceIn(1_000L, MAX_COOLDOWN_MS)
        }
        return DEFAULT_429_COOLDOWN_MS
    }

    suspend fun recordRateLimit(
        endpointKey: String,
        retryAfterHeader: String?,
        nowMs: Long = System.currentTimeMillis()
    ): Long {
        val waitMs = parseRetryAfterMillis(retryAfterHeader, nowMs)
        cooldownMutex.withLock {
            val existing = cooldownUntilMs[endpointKey] ?: 0L
            cooldownUntilMs[endpointKey] = maxOf(existing, nowMs + waitMs)
        }
        return waitMs
    }

    suspend fun remainingCooldownMs(
        endpointKey: String,
        nowMs: Long = System.currentTimeMillis()
    ): Long = cooldownMutex.withLock {
        val until = cooldownUntilMs[endpointKey] ?: 0L
        (until - nowMs).coerceAtLeast(0L)
    }

    suspend fun activeCooldownSummary(nowMs: Long = System.currentTimeMillis()): Long = cooldownMutex.withLock {
        cooldownUntilMs.values.maxOfOrNull { (it - nowMs).coerceAtLeast(0L) } ?: 0L
    }

    suspend fun clearCooldown(endpointKey: String) {
        cooldownMutex.withLock { cooldownUntilMs.remove(endpointKey) }
    }

    suspend fun resetForTests() {
        paymentBlockedUntilMs = 0L
        cooldownMutex.withLock { cooldownUntilMs.clear() }
        imageDedupMutex.withLock { inFlightImages.clear() }
    }

    /** Bounded exponential backoff + small jitter for transient 5xx/network hiccups only. */
    fun transientBackoffMs(attemptIdx: Int): Long {
        val base = (900L * (1L shl attemptIdx.coerceIn(0, 3))).coerceAtMost(5_000L)
        val jitter = ThreadLocalRandom.current().nextLong(120L, 480L)
        return base + jitter
    }

    /** Deduplicates identical simultaneous image generation calls to conserve public rate limit budget. */
    suspend fun deduplicateImageBytes(
        dedupKey: String,
        fetcher: suspend () -> Result<ByteArray>
    ): Result<ByteArray> {
        var isOwner = false
        val deferred = imageDedupMutex.withLock {
            val existing = inFlightImages[dedupKey]
            if (existing != null && !existing.isCompleted) {
                existing
            } else {
                isOwner = true
                CompletableDeferred<Result<ByteArray>>().also { inFlightImages[dedupKey] = it }
            }
        }
        if (!isOwner) return deferred.await()
        return try {
            val res = fetcher()
            deferred.complete(res)
            res
        } catch (t: Throwable) {
            if (t is CancellationException) {
                deferred.cancel(t)
                throw t
            }
            val fail = Result.failure<ByteArray>(t)
            deferred.complete(fail)
            fail
        } finally {
            imageDedupMutex.withLock {
                if (inFlightImages[dedupKey] === deferred) {
                    inFlightImages.remove(dedupKey)
                }
            }
        }
    }
}

class PollinationsAdapter(
    private val keyVault: EncryptedKeyVault,
    baseClient: OkHttpClient? = null
) : ProviderAdapter {

    @Volatile
    private var cachedDiscoveredModels: List<CatalogModel>? = null

    /**
     * Stateless, zero-cookie HTTP client with bounded connection pool lifetime.
     */
    private val client: OkHttpClient = (baseClient?.newBuilder() ?: OkHttpClient.Builder())
        .cookieJar(CookieJar.NO_COOKIES)
        .connectionPool(ConnectionPool(4, 15, TimeUnit.SECONDS))
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    private val imageClient: OkHttpClient = (baseClient?.newBuilder() ?: OkHttpClient.Builder())
        .cookieJar(CookieJar.NO_COOKIES)
        .connectTimeout(16, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .callTimeout(120, TimeUnit.SECONDS)
        .build()

    override val providerId: ProviderId = ProviderId.POLLINATIONS

    private val seedModels = listOf(
        CatalogModel(
            id = "openai",
            providerId = ProviderId.POLLINATIONS,
            displayName = "OpenAI GPT-4o (Pollinations)",
            description = "Keyless OpenAI gateway via Pollinations.ai. Auto-chunks large pastes safely.",
            contextLength = 16_000,
            promptPricePerMillion = 0.0,
            completionPricePerMillion = 0.0,
            isFree = true,
            capabilities = setOf(ModelCapability.TEXT, ModelCapability.STREAMING, ModelCapability.CODING, ModelCapability.REASONING, ModelCapability.VISION),
            providerBadge = "Pollinations",
            notes = "Public anonymous tier via Pollinations (optional token supported in Settings)."
        ),
        CatalogModel(
            id = "deepseek",
            providerId = ProviderId.POLLINATIONS,
            displayName = "DeepSeek V3 / R1",
            description = "DeepSeek reasoning & coding gateway via Pollinations.ai with section-by-section reading.",
            contextLength = 12_000,
            promptPricePerMillion = 0.0,
            completionPricePerMillion = 0.0,
            isFree = true,
            capabilities = setOf(ModelCapability.TEXT, ModelCapability.STREAMING, ModelCapability.CODING, ModelCapability.REASONING),
            providerBadge = "Pollinations",
            notes = "Small context window — AIO automatically splits large code into progressive reading sections."
        ),
        CatalogModel(
            id = "deepseek-reasoning",
            providerId = ProviderId.POLLINATIONS,
            displayName = "DeepSeek R1 Reasoning",
            description = "Chain-of-thought DeepSeek R1 via Pollinations.ai with live thinking headings.",
            contextLength = 12_000,
            promptPricePerMillion = 0.0,
            completionPricePerMillion = 0.0,
            isFree = true,
            capabilities = setOf(ModelCapability.TEXT, ModelCapability.STREAMING, ModelCapability.CODING, ModelCapability.REASONING),
            providerBadge = "Pollinations",
            notes = "Streams reasoning steps directly into the collapsed activity header."
        ),
        CatalogModel(
            id = "mistral",
            providerId = ProviderId.POLLINATIONS,
            displayName = "Mistral Small 3",
            description = "Fast keyless Mistral model via Pollinations.ai.",
            contextLength = 16_000,
            promptPricePerMillion = 0.0,
            completionPricePerMillion = 0.0,
            isFree = true,
            capabilities = setOf(ModelCapability.TEXT, ModelCapability.STREAMING, ModelCapability.FAST, ModelCapability.CODING),
            providerBadge = "Pollinations",
            notes = "Public fast gateway."
        ),
        CatalogModel(
            id = "qwen-coder",
            providerId = ProviderId.POLLINATIONS,
            displayName = "Qwen 2.5 Coder 32B",
            description = "Dedicated coding & web creation model via Pollinations.ai.",
            contextLength = 16_000,
            promptPricePerMillion = 0.0,
            completionPricePerMillion = 0.0,
            isFree = true,
            capabilities = setOf(ModelCapability.TEXT, ModelCapability.STREAMING, ModelCapability.CODING),
            providerBadge = "Pollinations",
            notes = "Code specialist."
        ),
        CatalogModel(
            id = "flux",
            providerId = ProviderId.POLLINATIONS,
            displayName = "Flux.1 Image",
            description = "Flux diffusion image generation without watermarks via Pollinations.",
            contextLength = 8_000,
            promptPricePerMillion = 0.0,
            completionPricePerMillion = 0.0,
            isFree = true,
            capabilities = setOf(ModelCapability.IMAGE_GEN),
            providerBadge = "Pollinations Image",
            notes = "Zero-key image generation without watermarks."
        ),
        CatalogModel(
            id = "kling",
            providerId = ProviderId.POLLINATIONS,
            displayName = "Kling Video",
            description = "Cinematic video generation via Pollinations.ai unified endpoint.",
            contextLength = 8_000,
            promptPricePerMillion = 0.0,
            completionPricePerMillion = 0.0,
            isFree = true,
            capabilities = setOf(ModelCapability.VIDEO_GEN),
            providerBadge = "Pollinations Video",
            notes = "Cinematic video generation."
        )
    )

    private fun optionalPollinationsToken(): String =
        keyVault.getKey(SecretProviderKey.POLLINATIONS).trim()

    override suspend fun checkHealth(): ProviderHealth {
        val count = cachedDiscoveredModels?.size ?: seedModels.size
        val hasToken = optionalPollinationsToken().isNotBlank()
        val cooldownMs = PollinationsRequestCoordinator.activeCooldownSummary()
        val status = buildString {
            append(if (hasToken) "Pollinations authenticated tier active" else "Pollinations keyless tier active")
            append(" ($count models)")
            if (cooldownMs > 500L) {
                append(" · Cooling down ${(cooldownMs / 1000L).coerceAtLeast(1)}s")
            }
        }
        return ProviderHealth(
            providerId = providerId,
            configured = true,
            availableModelCount = count,
            statusMessage = status
        )
    }

    override suspend fun discoverModels(forceRefresh: Boolean): Result<List<CatalogModel>> = withContext(Dispatchers.IO) {
        if (!forceRefresh) {
            cachedDiscoveredModels?.let { return@withContext Result.success(it) }
        }
        val fetched = runCatching {
            val req = buildPollinationsRequest("https://text.pollinations.ai/models")
                .header("Accept", "application/json")
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching null
                val raw = resp.body?.string().orEmpty().trim()
                if (!raw.startsWith("[")) return@runCatching null
                val arr = JSONArray(raw)
                val out = mutableListOf<CatalogModel>()
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optString("name", "").trim()
                    if (id.isBlank()) continue
                    if (obj.optBoolean("audio", false) && !id.contains("openai")) continue
                    val desc = obj.optString("description", "").ifBlank { "$id via Pollinations.ai" }
                    val isReasoning = obj.optBoolean("reasoning", false) ||
                        id.contains("reason", ignoreCase = true) ||
                        id.contains("deepseek", ignoreCase = true) ||
                        id.contains("r1", ignoreCase = true)
                    val isVision = obj.optBoolean("vision", false)
                    val maxInputChars = obj.optInt("maxInputChars", 0)
                    val reportedCtx = obj.optInt("context_length", obj.optInt("contextLength", 0))
                    val safeCtxTokens = when {
                        maxInputChars > 1000 -> (maxInputChars / 3.6).toInt().coerceIn(4_000, 64_000)
                        reportedCtx > 1000 -> reportedCtx.coerceIn(4_000, 64_000)
                        isReasoning -> 12_000
                        else -> 16_000
                    }
                    val caps = mutableSetOf(ModelCapability.TEXT, ModelCapability.STREAMING)
                    if (isReasoning) caps += ModelCapability.REASONING
                    if (isVision) caps += ModelCapability.VISION
                    if (id.contains("coder", true) || id.contains("deepseek", true) || id.contains("openai", true) || id.contains("claude", true)) {
                        caps += ModelCapability.CODING
                    }
                    out += CatalogModel(
                        id = id,
                        providerId = ProviderId.POLLINATIONS,
                        displayName = desc.take(40).ifBlank { id },
                        description = desc,
                        contextLength = safeCtxTokens,
                        promptPricePerMillion = 0.0,
                        completionPricePerMillion = 0.0,
                        isFree = true,
                        capabilities = caps,
                        providerBadge = "Pollinations",
                        notes = if (maxInputChars > 0) "Detected input cap ~${maxInputChars / 1000}K chars · auto section-reader enabled." else "Keyless public tier."
                    )
                }
                if (out.isEmpty()) null else out
            }
        }.getOrNull()

        val merged = if (fetched != null) {
            val byId = LinkedHashMap<String, CatalogModel>()
            fetched.forEach { byId[it.id] = it }
            seedModels.forEach { seed ->
                byId.putIfAbsent(seed.id, seed)
            }
            byId.values.toList()
        } else {
            seedModels
        }
        cachedDiscoveredModels = merged
        Result.success(merged)
    }

    private data class GatewayRoute(
        val endpointKey: String,
        val url: String,
        val useStream: Boolean,
        val label: String
    )

    override fun streamChat(request: NormalizedChatRequest): Flow<NormalizedStreamEvent> = flow {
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
        val textAttachments = request.attachments.filter { !it.textSnippet.isNullOrBlank() }
        val imageAttachments = request.attachments.filter { it.bitmap != null }
        val lastUserIdx = compacted.turns.indexOfLast { it.role == "user" }
        compacted.turns.forEachIndexed { idx, turn ->
            val isLast = idx == lastUserIdx && turn.role == "user"
            val contentText = if (isLast && textAttachments.isNotEmpty()) {
                buildString {
                    append(turn.content)
                    textAttachments.forEach { att ->
                        append("\n\n[Attached: ${att.name}]\n")
                        append(att.textSnippet)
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
                        put("text", contentText.ifBlank { "Inspect and describe the attached image(s)." })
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
                    put("content", contentText)
                }
            })
        }

        val parsedToolsArray = request.toolsSchemaJson?.takeIf { it.isNotBlank() }?.let {
            runCatching { JSONArray(it) }.getOrNull()?.takeIf { arr -> arr.length() > 0 }
        }
        val fitted = fitMessagesForCharBudget(
            messagesJson = messagesJson,
            toolsArray = parsedToolsArray,
            maxTotalChars = MAX_SAFE_REQUEST_CHARS
        )

        // Fixed deterministic order; respects requested model verbatim and endpoint cooldowns cleanly.
        val routes = listOf(
            GatewayRoute(
                endpointKey = PollinationsRequestCoordinator.ENDPOINT_TEXT_PRIMARY,
                url = "https://text.pollinations.ai/openai",
                useStream = true,
                label = "text-sse"
            ),
            GatewayRoute(
                endpointKey = PollinationsRequestCoordinator.ENDPOINT_TEXT_FALLBACK,
                url = "https://gen.pollinations.ai/v1/chat/completions",
                useStream = true,
                label = "gen-sse"
            ),
            GatewayRoute(
                endpointKey = PollinationsRequestCoordinator.ENDPOINT_TEXT_PRIMARY,
                url = "https://text.pollinations.ai/openai",
                useStream = false,
                label = "text-json"
            )
        )

        val startMs = System.currentTimeMillis()
        var lastError = "Pollinations did not return a response."
        var sawRateLimit = false
        var sawContextLimit = false
        var maxWaitMs = 0L
        var lastStatusCode = 0
        var lastSourceHeader = ""
        var lastRouteLabel = ""
        var terminalEmitted = false
        var includeTools = fitted.second != null

        val hasPollinationsKey = keyVault.getKey(SecretProviderKey.POLLINATIONS).isNotBlank()
        if (!hasPollinationsKey && PollinationsRequestCoordinator.isPaymentBlocked()) {
            emit(
                NormalizedStreamEvent.Error(
                    message = "Pollinations requires a paid API key (HTTP 402). Add a key in Models & Keys or choose another provider.",
                    statusCode = 402,
                    isUnavailable = true
                )
            )
            return@flow
        }

        PollinationsRequestCoordinator.withPermit {
            for ((attemptIdx, route) in routes.withIndex()) {
                currentCoroutineContext().ensureActive()

                val cooldownLeft = PollinationsRequestCoordinator.remainingCooldownMs(route.endpointKey)
                if (cooldownLeft > 0L) {
                    if (cooldownLeft <= 3_500L) {
                        delay(cooldownLeft)
                    } else {
                        sawRateLimit = true
                        maxWaitMs = maxOf(maxWaitMs, cooldownLeft)
                        lastError = "Pollinations cooldown active (${(cooldownLeft / 1000L).coerceAtLeast(1)}s remaining on ${route.label})."
                        continue
                    }
                }

                // Honor the user's exact model selection — never silently substitute a smaller model.
                val requestedModelId = request.model.id
                val payload = JSONObject().apply {
                    put("model", requestedModelId)
                    put("messages", fitted.first)
                    put("private", true)
                    put("nofeed", true)
                    put("stream", route.useStream)
                    if (includeTools && fitted.second != null) {
                        put("tools", fitted.second)
                    }
                    request.temperature?.let { put("temperature", it.toDouble()) }
                }

                val httpReq = buildPollinationsRequest(route.url)
                    .header("Content-Type", "application/json")
                    .header("Accept", if (route.useStream) "text/event-stream, application/json" else "application/json, text/plain")
                    .post(payload.toString().toRequestBody("application/json".toMediaType()))
                    .build()

                val textAcc = StringBuilder()
                val reasoningAcc = StringBuilder()
                val toolCallIds = mutableMapOf<Int, String>()
                val toolCallNames = mutableMapOf<Int, StringBuilder>()
                val toolCallArgs = mutableMapOf<Int, StringBuilder>()
                val thinkState = ThinkTagStreamSplitter()
                var transientFailure = false

                try {
                    client.newCall(httpReq).execute().use { resp ->
                        lastRouteLabel = route.label
                        if (!resp.isSuccessful) {
                            val err = resp.body?.string().orEmpty().trim()
                            val errLower = err.lowercase()
                            lastStatusCode = resp.code
                            val retryHdr = resp.header("Retry-After").orEmpty()
                            when {
                                resp.code == 402 -> {
                                    PollinationsRequestCoordinator.recordPaymentRequired()
                                    lastError = "Pollinations requires a paid API key (HTTP 402). Add a key in Models & Keys or choose another provider."
                                }
                                resp.code == 429 -> {
                                    sawRateLimit = true
                                    val waitMs = PollinationsRequestCoordinator.recordRateLimit(
                                        endpointKey = route.endpointKey,
                                        retryAfterHeader = retryHdr.ifBlank { null }
                                    )
                                    maxWaitMs = maxOf(maxWaitMs, waitMs)
                                    if (retryHdr.isNotBlank()) lastSourceHeader = "Retry-After: $retryHdr"
                                    val waitSec = (waitMs / 1000L).coerceAtLeast(1L)
                                    lastError = "Pollinations rate limit (HTTP 429) on ${route.label} — retry in ${waitSec}s."
                                }
                                resp.code in listOf(400, 413, 422) && includeTools &&
                                    (errLower.contains("tool") || errLower.contains("function") || resp.code == 413) -> {
                                    includeTools = false
                                    transientFailure = true
                                    lastError = "Pollinations rejected tool schema (retrying plain request)…"
                                }
                                resp.code in listOf(400, 413, 422) && ProgressiveContextReader.looksLikeContextOverflow(errLower) -> {
                                    sawContextLimit = true
                                    lastError = ProviderTelemetryUtils.sanitizeHttpErrorBody(resp.code, err, "Pollinations", request.model.id)
                                }
                                resp.code >= 500 -> {
                                    transientFailure = true
                                    lastError = ProviderTelemetryUtils.sanitizeHttpErrorBody(resp.code, err, "Pollinations", request.model.id)
                                }
                                else -> {
                                    lastError = ProviderTelemetryUtils.sanitizeHttpErrorBody(resp.code, err, "Pollinations", request.model.id)
                                }
                            }
                            return@use
                        }
                        PollinationsRequestCoordinator.clearCooldown(route.endpointKey)
                        val respBody = resp.body ?: run {
                            transientFailure = true
                            lastError = "Pollinations returned an empty response body."
                            return@use
                        }
                        val contentType = resp.header("Content-Type").orEmpty().lowercase()
                        if (!route.useStream || contentType.contains("application/json") || contentType.contains("text/plain")) {
                            val raw = respBody.string().trim()
                            val parsedNonStream = extractNonStreamingResponse(raw)
                            if (parsedNonStream.reasoning.isNotBlank()) {
                                reasoningAcc.append(parsedNonStream.reasoning)
                                emit(NormalizedStreamEvent.Delta(reasoningDelta = parsedNonStream.reasoning))
                            }
                            parsedNonStream.toolCalls.forEachIndexed { idx, tc ->
                                toolCallIds[idx] = tc.id
                                toolCallNames.getOrPut(idx) { StringBuilder() }.append(tc.name)
                                toolCallArgs.getOrPut(idx) { StringBuilder() }.append(tc.argumentsJson)
                            }
                            if (parsedNonStream.errorMessage.isNotBlank()) {
                                lastError = parsedNonStream.errorMessage
                                if (parsedNonStream.errorCode > 0) lastStatusCode = parsedNonStream.errorCode
                                if (parsedNonStream.errorCode == 429) sawRateLimit = true
                                if (parsedNonStream.errorCode >= 500) transientFailure = true
                            } else if (parsedNonStream.text.isNotBlank()) {
                                val (vis, thk) = thinkState.push(parsedNonStream.text)
                                val (visF, thkF) = thinkState.flush()
                                val allThk = thk + thkF
                                val allVis = vis + visF
                                if (allThk.isNotEmpty()) {
                                    reasoningAcc.append(allThk)
                                    emit(NormalizedStreamEvent.Delta(reasoningDelta = allThk))
                                }
                                if (allVis.isNotEmpty()) {
                                    textAcc.append(allVis)
                                    emit(NormalizedStreamEvent.Delta(textDelta = allVis))
                                }
                            } else if (toolCallNames.isEmpty()) {
                                transientFailure = true
                                lastError = "Pollinations returned an empty reply."
                            }
                        } else {
                            val nonSseBuffer = StringBuilder()
                            var sseFatalError = false
                            BufferedReader(InputStreamReader(respBody.byteStream())).use { reader ->
                                while (true) {
                                    currentCoroutineContext().ensureActive()
                                    val line = reader.readLine() ?: break
                                    if (line.startsWith("data:")) {
                                        val data = line.removePrefix("data:").trim()
                                        if (data == "[DONE]" || data.isBlank()) continue
                                        val parsedSseJson = runCatching { JSONObject(data) }.getOrNull() ?: continue
                                        val inlineErr = extractPollinationsJsonError(parsedSseJson)
                                        if (inlineErr != null) {
                                            lastError = inlineErr.first
                                            if (inlineErr.second > 0) lastStatusCode = inlineErr.second
                                            if (inlineErr.second == 429) sawRateLimit = true
                                            if (inlineErr.second == 400 || inlineErr.second == 413 || inlineErr.second == 422) {
                                                if (ProgressiveContextReader.looksLikeContextOverflow(inlineErr.first.lowercase())) {
                                                    sawContextLimit = true
                                                }
                                            }
                                            if (inlineErr.second >= 500 || inlineErr.second == 0) transientFailure = true
                                            sseFatalError = true
                                            break
                                        }
                                        val choice = parsedSseJson.optJSONArray("choices")?.optJSONObject(0) ?: continue
                                        val delta = choice.optJSONObject("delta")
                                        val msg = choice.optJSONObject("message")
                                        val reasonChunk = listOf(
                                            delta?.optString("reasoning_content", "").orEmpty(),
                                            delta?.optString("reasoning", "").orEmpty(),
                                            msg?.optString("reasoning_content", "").orEmpty()
                                        ).firstOrNull { it.isNotEmpty() && it != "null" }.orEmpty()
                                        if (reasonChunk.isNotEmpty()) {
                                            reasoningAcc.append(reasonChunk)
                                            emit(NormalizedStreamEvent.Delta(reasoningDelta = reasonChunk))
                                        }
                                        val tcArr = delta?.optJSONArray("tool_calls") ?: msg?.optJSONArray("tool_calls")
                                        if (tcArr != null) {
                                            for (i in 0 until tcArr.length()) {
                                                val tc = tcArr.optJSONObject(i) ?: continue
                                                val idx = tc.optInt("index", i)
                                                val id = tc.optString("id", "").takeIf { it.isNotBlank() && it != "null" }
                                                if (id != null) toolCallIds[idx] = id
                                                val fn = tc.optJSONObject("function")
                                                val fnName = fn?.optString("name", "")?.takeIf { it.isNotBlank() && it != "null" }
                                                if (fnName != null) toolCallNames.getOrPut(idx) { StringBuilder() }.append(fnName)
                                                val fnArgs = fn?.optString("arguments", "")?.takeIf { it.isNotBlank() && it != "null" }
                                                if (fnArgs != null) toolCallArgs.getOrPut(idx) { StringBuilder() }.append(fnArgs)
                                            }
                                        }
                                        val deltaText = delta?.optString("content", "").orEmpty()
                                        val msgText = msg?.optString("content", "").orEmpty()
                                        val chunk = when {
                                            deltaText.isNotEmpty() && deltaText != "null" -> deltaText
                                            msgText.isNotEmpty() && msgText != "null" -> msgText
                                            else -> ""
                                        }
                                        if (chunk.isNotEmpty()) {
                                            val (vis, thk) = thinkState.push(chunk)
                                            if (thk.isNotEmpty()) {
                                                reasoningAcc.append(thk)
                                                emit(NormalizedStreamEvent.Delta(reasoningDelta = thk))
                                            }
                                            if (vis.isNotEmpty()) {
                                                textAcc.append(vis)
                                                emit(NormalizedStreamEvent.Delta(textDelta = vis))
                                            }
                                        }
                                    } else if (line.isNotBlank() && !line.startsWith(":") && !line.startsWith("event:")) {
                                        nonSseBuffer.append(line)
                                    }
                                }
                            }
                            if (!sseFatalError) {
                                val (visFlush, thkFlush) = thinkState.flush()
                                if (thkFlush.isNotEmpty()) {
                                    reasoningAcc.append(thkFlush)
                                    emit(NormalizedStreamEvent.Delta(reasoningDelta = thkFlush))
                                }
                                if (visFlush.isNotEmpty()) {
                                    textAcc.append(visFlush)
                                    emit(NormalizedStreamEvent.Delta(textDelta = visFlush))
                                }
                            }
                            if (!sseFatalError && textAcc.isEmpty() && toolCallNames.isEmpty() && nonSseBuffer.isNotBlank()) {
                                val fallbackParsed = extractNonStreamingResponse(nonSseBuffer.toString().trim())
                                if (fallbackParsed.errorMessage.isNotBlank()) {
                                    lastError = fallbackParsed.errorMessage
                                    if (fallbackParsed.errorCode > 0) lastStatusCode = fallbackParsed.errorCode
                                    if (fallbackParsed.errorCode == 429) sawRateLimit = true
                                    if (fallbackParsed.errorCode >= 500) transientFailure = true
                                } else {
                                    if (fallbackParsed.reasoning.isNotBlank()) {
                                        reasoningAcc.append(fallbackParsed.reasoning)
                                        emit(NormalizedStreamEvent.Delta(reasoningDelta = fallbackParsed.reasoning))
                                    }
                                    fallbackParsed.toolCalls.forEachIndexed { idx, tc ->
                                        toolCallIds[idx] = tc.id
                                        toolCallNames.getOrPut(idx) { StringBuilder() }.append(tc.name)
                                        toolCallArgs.getOrPut(idx) { StringBuilder() }.append(tc.argumentsJson)
                                    }
                                    if (fallbackParsed.text.isNotBlank()) {
                                        textAcc.append(fallbackParsed.text)
                                        emit(NormalizedStreamEvent.Delta(textDelta = fallbackParsed.text))
                                    }
                                }
                            }
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    transientFailure = true
                    lastError = "Pollinations unreachable: ${e.localizedMessage ?: e.javaClass.simpleName}"
                }

                val resolvedToolCalls = toolCallNames.keys.sorted().mapNotNull { idx ->
                    val name = toolCallNames[idx]?.toString()?.trim().orEmpty()
                    if (name.isBlank()) null else StructuredToolCall(
                        id = toolCallIds[idx] ?: "call_$idx",
                        name = name,
                        argumentsJson = toolCallArgs[idx]?.toString().orEmpty().ifBlank { "{}" }
                    )
                }
                if (textAcc.isNotBlank() || resolvedToolCalls.isNotEmpty()) {
                    val full = textAcc.toString()
                    emit(
                        NormalizedStreamEvent.Completed(
                            fullText = full,
                            reasoningTrace = reasoningAcc.toString().trim(),
                            toolCalls = resolvedToolCalls,
                            estimatedTokens = (full.length / 4).coerceAtLeast(1),
                            actualModelId = request.model.id,
                            providerId = ProviderId.POLLINATIONS.id,
                            routePath = lastRouteLabel.ifBlank { route.label },
                            statusCode = 200,
                            latencyMs = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
                        )
                    )
                    terminalEmitted = true
                    break
                }

                // Immediately hand off to ProgressiveContextReader on context overflow
                if (sawContextLimit) {
                    emit(
                        NormalizedStreamEvent.Error(
                            message = lastError,
                            isRateLimit = false,
                            statusCode = lastStatusCode,
                            routePath = lastRouteLabel.ifBlank { route.label }
                        )
                    )
                    terminalEmitted = true
                    break
                }

                if (transientFailure && attemptIdx < routes.lastIndex) {
                    delay(PollinationsRequestCoordinator.transientBackoffMs(attemptIdx))
                }
            }
        }

        if (!terminalEmitted) {
            val hint = if (sawRateLimit) {
                val waitHint = if (maxWaitMs > 1_000L) " Wait ~${(maxWaitMs / 1000L).coerceAtLeast(1)}s" else " Wait a moment"
                "$waitHint, add an optional Pollinations token in Settings, or switch models."
            } else {
                ""
            }
            emit(
                NormalizedStreamEvent.Error(
                    message = "$lastError$hint",
                    isRateLimit = sawRateLimit,
                    isUnavailable = lastStatusCode in listOf(404, 500, 502, 503, 504),
                    statusCode = lastStatusCode,
                    retryAfterMs = maxWaitMs.takeIf { it > 0L },
                    sourceHeader = lastSourceHeader,
                    routePath = lastRouteLabel,
                    isTimeout = lastStatusCode == 504
                )
            )
        }
    }.flowOn(Dispatchers.IO)

    private fun buildPollinationsRequest(url: String): Request.Builder {
        val reqId = UUID.randomUUID().toString()
        val token = optionalPollinationsToken()
        return Request.Builder()
            .url(url)
            .header("User-Agent", "AIO-Mobile/2.0 (Android)")
            .header("X-Request-Id", reqId)
            .header("Cache-Control", "no-cache")
            .apply {
                if (token.isNotBlank()) {
                    header("Authorization", "Bearer $token")
                }
            }
    }

    internal data class NonStreamingParsed(
        val text: String,
        val reasoning: String,
        val toolCalls: List<StructuredToolCall> = emptyList(),
        val errorMessage: String = "",
        val errorCode: Int = 0
    )

    internal fun extractPollinationsJsonError(json: JSONObject): Pair<String, Int>? {
        val errObj = json.optJSONObject("error")
        if (errObj != null) {
            val code = errObj.opt("code")?.toString()?.toIntOrNull()
                ?: json.opt("status")?.toString()?.toIntOrNull()
                ?: 0
            val msg = errObj.optString("message", "").trim()
                .ifBlank { errObj.optString("detail", "").trim() }
                .ifBlank { json.optString("message", "").trim() }
                .ifBlank { "Pollinations upstream error." }
            return msg to code
        }
        if (json.has("error") && !json.isNull("error")) {
            val rawErr = json.opt("error")?.toString()?.trim().orEmpty()
            if (rawErr.isNotBlank() && rawErr != "null" && rawErr != "false") {
                val code = json.opt("status")?.toString()?.toIntOrNull() ?: 0
                return rawErr to code
            }
        }
        return null
    }

    internal fun extractNonStreamingResponse(raw: String): NonStreamingParsed {
        if (raw.isBlank()) return NonStreamingParsed("", "")
        return runCatching {
            val json = JSONObject(raw)
            val errPair = extractPollinationsJsonError(json)
            if (errPair != null) {
                return NonStreamingParsed("", "", errorMessage = errPair.first, errorCode = errPair.second)
            }
            val choice = json.optJSONArray("choices")?.optJSONObject(0)
            val msgObj = choice?.optJSONObject("message")
            val msg = msgObj?.optString("content", "").orEmpty()
            val reason = listOf(
                msgObj?.optString("reasoning_content", "").orEmpty(),
                msgObj?.optString("reasoning", "").orEmpty()
            ).firstOrNull { it.isNotBlank() && it != "null" }.orEmpty()
            val tcArr = msgObj?.optJSONArray("tool_calls")
            val parsedTools = buildList {
                if (tcArr != null) {
                    for (i in 0 until tcArr.length()) {
                        val tc = tcArr.optJSONObject(i) ?: continue
                        val fn = tc.optJSONObject("function") ?: continue
                        val name = fn.optString("name", "").trim()
                        if (name.isBlank()) continue
                        add(
                            StructuredToolCall(
                                id = tc.optString("id", "").ifBlank { "call_$i" },
                                name = name,
                                argumentsJson = fn.optString("arguments", "{}").ifBlank { "{}" }
                            )
                        )
                    }
                }
            }
            val text = choice?.optString("text", "").orEmpty()
            val resolvedText = when {
                msg.isNotBlank() && msg != "null" -> msg
                text.isNotBlank() && text != "null" -> text
                else -> ""
            }
            NonStreamingParsed(resolvedText, reason, parsedTools)
        }.getOrElse {
            val plain = if (!raw.startsWith("<") && raw.length <= 64_000) raw else ""
            NonStreamingParsed(plain, "")
        }
    }

    companion object {
        const val MAX_SAFE_REQUEST_CHARS = 14_500

        /**
         * Ensures the serialized Pollinations `messages` + `tools` JSON fits comfortably below the
         * public gateway's HTTP 413 body limit by trimming oldest non-final turns, capping long
         * system/turn text proportionally, and dropping bulky tool schemas only if text still crowds the cap.
         */
        fun fitMessagesForCharBudget(
            messagesJson: JSONArray,
            toolsArray: JSONArray? = null,
            maxTotalChars: Int = MAX_SAFE_REQUEST_CHARS
        ): Pair<JSONArray, JSONArray?> {
            val cloned = JSONArray(messagesJson.toString())
            var currentTools: JSONArray? = toolsArray?.let { JSONArray(it.toString()) }

            fun totalSize(): Int = cloned.toString().length + (currentTools?.toString()?.length ?: 0)

            // 1. Drop oldest non-system history turns until last user message remains
            while (totalSize() > maxTotalChars && cloned.length() > 2) {
                val firstRole = cloned.optJSONObject(0)?.optString("role")
                val dropIdx = if (firstRole == "system") 1 else 0
                if (dropIdx < cloned.length() - 1) {
                    cloned.remove(dropIdx)
                } else break
            }

            // 2. If still oversized, narrow tools down to compact v19 core coding/memory/web tools first
            if (totalSize() > maxTotalChars && currentTools != null && currentTools.length() > 9) {
                val coreNames = setOf(
                    "read_file", "apply_patch", "apply_patch_hunks",
                    "save_memory", "read_memory", "search_memory", "get_repo_map",
                    "web_search", "read_url"
                )
                val narrowed = JSONArray()
                for (i in 0 until currentTools.length()) {
                    val item = currentTools.optJSONObject(i) ?: continue
                    val fnName = item.optJSONObject("function")?.optString("name")?.trim().orEmpty()
                    if (fnName in coreNames) narrowed.put(item)
                }
                currentTools = if (narrowed.length() > 0) narrowed else null
            }
            if (totalSize() > maxTotalChars && currentTools != null) {
                currentTools = null
            }

            // 3. Trim system prompt and longest text message if still over cap
            if (totalSize() > maxTotalChars && cloned.length() > 0) {
                val firstObj = cloned.optJSONObject(0)
                if (firstObj?.optString("role") == "system") {
                    val sysText = firstObj.optString("content")
                    if (sysText.length > 2_400) {
                        firstObj.put("content", sysText.take(2_400) + "\n...[condensed]")
                    }
                }
            }
            while (totalSize() > maxTotalChars && cloned.length() > 0) {
                var longestIdx = -1
                var longestLen = 0
                var longestIsArray = false
                for (i in 0 until cloned.length()) {
                    val msgObj = cloned.optJSONObject(i) ?: continue
                    val rawVal = msgObj.opt("content")
                    when (rawVal) {
                        is String -> if (rawVal.length > longestLen) {
                            longestLen = rawVal.length
                            longestIdx = i
                            longestIsArray = false
                        }
                        is JSONArray -> {
                            val arrLen = rawVal.toString().length
                            if (arrLen > longestLen) {
                                longestLen = arrLen
                                longestIdx = i
                                longestIsArray = true
                            }
                        }
                    }
                }
                if (longestIdx < 0 || longestLen <= 600) break
                val targetObj = cloned.getJSONObject(longestIdx)
                if (longestIsArray) {
                    val partsArr = targetObj.getJSONArray("content")
                    var shrankPart = false
                    // First trim large text parts inside multimodal messages
                    var largestTextPartIdx = -1
                    var largestTextPartLen = 0
                    var firstImagePartIdx = -1
                    for (p in 0 until partsArr.length()) {
                        val part = partsArr.optJSONObject(p) ?: continue
                        when (part.optString("type")) {
                            "text" -> {
                                val tLen = part.optString("text").length
                                if (tLen > largestTextPartLen) {
                                    largestTextPartLen = tLen
                                    largestTextPartIdx = p
                                }
                            }
                            "image_url" -> if (firstImagePartIdx < 0) firstImagePartIdx = p
                        }
                    }
                    if (largestTextPartIdx >= 0 && largestTextPartLen > 450) {
                        val tp = partsArr.getJSONObject(largestTextPartIdx)
                        val oldTxt = tp.optString("text")
                        val overage = (totalSize() - maxTotalChars).coerceAtLeast(250)
                        val keepLen = (oldTxt.length - overage - 48).coerceAtLeast(350)
                        tp.put("text", oldTxt.take(keepLen) + "\n...[trimmed for gateway limit]")
                        shrankPart = true
                    } else if (firstImagePartIdx >= 0) {
                        // Drop bulky base64 image data URL when payload still exceeds HTTP 413 gateway limit
                        partsArr.remove(firstImagePartIdx)
                        partsArr.put(JSONObject().apply {
                            put("type", "text")
                            put("text", "[Image attachment omitted because payload exceeded Pollinations 14.5KB limit]")
                        })
                        shrankPart = true
                    }
                    if (!shrankPart) break
                } else {
                    val targetStr = targetObj.getString("content")
                    val overage = (totalSize() - maxTotalChars).coerceAtLeast(250)
                    val keepLen = (targetStr.length - overage - 48).coerceAtLeast(450)
                    targetObj.put("content", targetStr.take(keepLen) + "\n...[trimmed for gateway limit]")
                }
            }

            return cloned to currentTools
        }
    }

    suspend fun generateImage(prompt: String, model: String = "flux"): Result<Bitmap> = withContext(Dispatchers.IO) {
        val trimmedPrompt = prompt.trim()
        val cleanModel = model.trim().ifBlank { "flux" }
        val dedupKey = "$cleanModel::$trimmedPrompt"
        val encodedPrompt = URLEncoder.encode(trimmedPrompt, "UTF-8")

        val bytesResult = PollinationsRequestCoordinator.deduplicateImageBytes(dedupKey) {
            PollinationsRequestCoordinator.withPermit {
                val cooldownLeft = PollinationsRequestCoordinator.remainingCooldownMs(
                    PollinationsRequestCoordinator.ENDPOINT_IMAGE_PRIMARY
                )
                if (cooldownLeft > 3_500L) {
                    val waitSec = (cooldownLeft / 1000L).coerceAtLeast(1L)
                    return@withPermit Result.failure(
                        IllegalStateException("Pollinations image endpoint is cooling down (${waitSec}s remaining).")
                    )
                } else if (cooldownLeft > 0L) {
                    delay(cooldownLeft)
                }

                val urls = listOf(
                    "https://image.pollinations.ai/prompt/$encodedPrompt?model=$cleanModel&width=1024&height=1024&nologo=true&private=true&enhance=true",
                    "https://gen.pollinations.ai/image/$encodedPrompt?model=$cleanModel&width=1024&height=1024&nologo=true&private=true"
                )
                var lastErr: Throwable = IllegalStateException("Pollinations image generation failed.")
                for ((idx, url) in urls.withIndex()) {
                    try {
                        val req = buildPollinationsRequest(url)
                            .header("Accept", "image/webp,image/png,image/jpeg")
                            .get()
                            .build()
                        imageClient.newCall(req).execute().use { resp ->
                            if (!resp.isSuccessful) {
                                if (resp.code == 429) {
                                    val waitMs = PollinationsRequestCoordinator.recordRateLimit(
                                        PollinationsRequestCoordinator.ENDPOINT_IMAGE_PRIMARY,
                                        resp.header("Retry-After")
                                    )
                                    val waitSec = (waitMs / 1000L).coerceAtLeast(1L)
                                    return@withPermit Result.failure(
                                        IllegalStateException("Pollinations image rate limit (HTTP 429) — retry in ${waitSec}s.")
                                    )
                                }
                                lastErr = IllegalStateException("Pollinations image generation failed (HTTP ${resp.code})")
                                return@use
                            }
                            val ctype = resp.header("Content-Type").orEmpty().lowercase()
                            if (!ctype.startsWith("image/")) {
                                lastErr = IllegalStateException("Pollinations returned non-image response ($ctype).")
                                return@use
                            }
                            val bytes = resp.body?.bytes() ?: return@use
                            if (bytes.size < 512) {
                                lastErr = IllegalStateException("Pollinations returned an empty image payload.")
                                return@use
                            }
                            PollinationsRequestCoordinator.clearCooldown(PollinationsRequestCoordinator.ENDPOINT_IMAGE_PRIMARY)
                            return@withPermit Result.success(bytes)
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        lastErr = e
                    }
                    if (idx < urls.lastIndex) {
                        delay(PollinationsRequestCoordinator.transientBackoffMs(idx))
                    }
                }
                Result.failure(lastErr)
            }
        }

        bytesResult.mapCatching { bytes ->
            val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                ?: throw IllegalStateException("Failed to decode Pollinations image bytes.")
            if (bmp.width < 32 || bmp.height < 32) {
                bmp.recycle()
                throw IllegalStateException("Decoded image was smaller than minimum 32x32 resolution.")
            }
            bmp
        }
    }
}

/**
 * Splits inline `<think>...</think>` blocks emitted by DeepSeek R1 into separate
 * (visibleText, reasoningText) chunks cleanly across arbitrary streaming boundaries.
 */
internal class ThinkTagStreamSplitter {
    private var inThink = false
    private val pending = StringBuilder()

    fun push(chunk: String): Pair<String, String> {
        if (chunk.isEmpty()) return "" to ""
        pending.append(chunk)
        val visible = StringBuilder()
        val thinking = StringBuilder()

        while (pending.isNotEmpty()) {
            val tag = if (inThink) "</think>" else "<think>"
            val idx = pending.indexOf(tag, ignoreCase = true)
            if (idx >= 0) {
                val before = pending.substring(0, idx)
                if (inThink) thinking.append(before) else visible.append(before)
                pending.delete(0, idx + tag.length)
                inThink = !inThink
            } else {
                val keep = (tag.length - 1).coerceAtMost(pending.length)
                val safeEnd = pending.length - keep
                if (safeEnd > 0) {
                    val safe = pending.substring(0, safeEnd)
                    if (inThink) thinking.append(safe) else visible.append(safe)
                    pending.delete(0, safeEnd)
                }
                break
            }
        }
        return visible.toString() to thinking.toString()
    }

    fun flush(): Pair<String, String> {
        if (pending.isEmpty()) return "" to ""
        val rest = pending.toString()
        pending.clear()
        return if (inThink) "" to rest else rest to ""
    }
}
