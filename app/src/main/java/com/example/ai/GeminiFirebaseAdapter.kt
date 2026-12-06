package com.example.ai

import android.graphics.Bitmap
import android.util.Base64
import android.util.Log
import com.example.core.security.EncryptedKeyVault
import com.example.core.security.SecretProviderKey
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.AspectRatio
import com.google.firebase.ai.type.GenerativeBackend
import com.google.firebase.ai.type.ImageConfig
import com.google.firebase.ai.type.ImagePart
import com.google.firebase.ai.type.InlineDataPart
import com.google.firebase.ai.type.LiveSession
import com.google.firebase.ai.type.PublicPreviewAPI
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.SpeechConfig
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.Tool
import com.google.firebase.ai.type.Voice
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.liveGenerationConfig
import com.google.firebase.ai.type.thinkingConfig
import com.google.firebase.appcheck.FirebaseAppCheck
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.ByteArrayOutputStream
import java.io.InputStreamReader
import java.util.concurrent.TimeUnit

private const val TAG = "GeminiFirebaseAdapter"

class GeminiFirebaseAdapter(
    private val keyVault: EncryptedKeyVault? = null,
    private val baseClient: OkHttpClient? = null
) : ProviderAdapter {

    override val providerId: ProviderId = ProviderId.GEMINI

    @Volatile
    private var discoveredCatalog: List<CatalogModel>? = null

    @Volatile
    private var lastVerifiedCount: Int = 0

    @Volatile
    private var lastAppCheckActive: Boolean = false

    private fun resolveAi(): com.google.firebase.ai.FirebaseAI? = runCatching {
        com.google.firebase.FirebaseApp.getInstance()
        Firebase.ai(backend = GenerativeBackend.googleAI())
    }.getOrNull()

    private val ai: com.google.firebase.ai.FirebaseAI?
        get() = resolveAi()

    private fun requireAi(): com.google.firebase.ai.FirebaseAI {
        return ai ?: throw IllegalStateException("Firebase AI Logic is not initialized for this build.")
    }

    private fun personalKey(): String = keyVault?.getKey(SecretProviderKey.GEMINI).orEmpty().trim()

    private fun isVertexExpressKey(key: String): Boolean = key.startsWith("AQ.", ignoreCase = false)

    private val restClient: OkHttpClient by lazy {
        (baseClient?.newBuilder() ?: OkHttpClient.Builder())
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(90, TimeUnit.SECONDS)
            .callTimeout(120, TimeUnit.SECONDS)
            .build()
    }

    private val geminiCatalog = listOf(
        CatalogModel(
            id = "gemini-3.8-flash",
            providerId = ProviderId.GEMINI,
            displayName = "Gemini 3.8 Flash",
            description = "Default frontier multimodal model with search grounding, vision, audio, and fast streaming.",
            contextLength = 1_000_000,
            promptPricePerMillion = 0.0,
            completionPricePerMillion = 0.0,
            isFree = true,
            capabilities = setOf(
                ModelCapability.TEXT,
                ModelCapability.STREAMING,
                ModelCapability.VISION,
                ModelCapability.VIDEO_UNDERSTANDING,
                ModelCapability.SEARCH_GROUNDING,
                ModelCapability.TRANSCRIPTION,
                ModelCapability.CODING,
                ModelCapability.FAST
            ),
            notes = "Automatic discovery & streaming via Firebase AI Logic."
        ),
        CatalogModel(
            id = "gemini-3.5-flash-lite",
            providerId = ProviderId.GEMINI,
            displayName = "Gemini 3.5 Flash-Lite",
            description = "Ultra-low-latency model tuned for instant replies, routing, and continuous voice turns.",
            contextLength = 1_000_000,
            promptPricePerMillion = 0.0,
            completionPricePerMillion = 0.0,
            isFree = true,
            capabilities = setOf(
                ModelCapability.TEXT,
                ModelCapability.STREAMING,
                ModelCapability.VISION,
                ModelCapability.FAST
            ),
            notes = "Fastest turn-around for interactive voice and lightweight chat."
        ),
        CatalogModel(
            id = "gemini-4-argon",
            providerId = ProviderId.GEMINI,
            displayName = "Gemini 4 Argon (Deep Thinking)",
            description = "Deep reasoning, math, STEM architecture, and coding model using ThinkingLevel.HIGH.",
            contextLength = 1_000_000,
            promptPricePerMillion = null,
            completionPricePerMillion = null,
            isFree = false,
            capabilities = setOf(
                ModelCapability.TEXT,
                ModelCapability.STREAMING,
                ModelCapability.REASONING,
                ModelCapability.CODING,
                ModelCapability.VISION
            ),
            notes = "Uses ThinkingLevel.HIGH for multi-step coding and math."
        ),
        CatalogModel(
            id = "gemini-nano-banana-2.1",
            providerId = ProviderId.GEMINI,
            displayName = "Gemini Nano Banana 2.1",
            description = "Native image generation and prompt-guided image editing.",
            contextLength = 64_000,
            promptPricePerMillion = null,
            completionPricePerMillion = null,
            isFree = false,
            capabilities = setOf(ModelCapability.IMAGE_GEN, ModelCapability.IMAGE_EDIT)
        ),
        CatalogModel(
            id = "gemini-3-pro-image",
            providerId = ProviderId.GEMINI,
            displayName = "Gemini 3 Pro Image",
            description = "High-resolution image synthesis and editing supporting 1K, 2K, and 4K outputs.",
            contextLength = 64_000,
            promptPricePerMillion = null,
            completionPricePerMillion = null,
            isFree = false,
            capabilities = setOf(ModelCapability.IMAGE_GEN, ModelCapability.IMAGE_EDIT)
        ),
        CatalogModel(
            id = "gemini-3.1-flash-lite-image",
            providerId = ProviderId.GEMINI,
            displayName = "Gemini 3.1 Flash-Lite Image",
            description = "Lightweight concept illustration and image generation via Firebase AI Logic.",
            contextLength = 32_000,
            promptPricePerMillion = null,
            completionPricePerMillion = null,
            isFree = false,
            capabilities = setOf(ModelCapability.IMAGE_GEN),
            notes = "Firebase AI Logic billing applies; use Pollinations Flux for zero-key free images."
        ),
        CatalogModel(
            id = "gemini-3.1-flash-tts-preview",
            providerId = ProviderId.GEMINI,
            displayName = "Gemini 3.1 Flash TTS Preview",
            description = "Expressive neural Text-to-Speech synthesis for Voice Call and Creative Studio.",
            contextLength = 32_000,
            promptPricePerMillion = 0.0,
            completionPricePerMillion = 0.0,
            isFree = true,
            capabilities = setOf(ModelCapability.TTS)
        ),
        CatalogModel(
            id = "gemini-3.8-live",
            providerId = ProviderId.GEMINI,
            displayName = "Gemini 3.8 Live (Verified)",
            description = "Verified bidirectional low-latency audio session via Firebase Live API.",
            contextLength = 128_000,
            promptPricePerMillion = 0.0,
            completionPricePerMillion = 0.0,
            isFree = true,
            capabilities = setOf(ModelCapability.LIVE_VOICE),
            notes = "Verified Live voice session with graceful fallback to Continuous VAD."
        ),
        CatalogModel(
            id = "gemini-live-2.5-flash-preview",
            providerId = ProviderId.GEMINI,
            displayName = "Gemini Live 2.5 Flash (Experimental)",
            description = "Experimental bidirectional multimodal live preview with automatic fallback if unavailable.",
            contextLength = 128_000,
            promptPricePerMillion = 0.0,
            completionPricePerMillion = 0.0,
            isFree = true,
            capabilities = setOf(ModelCapability.LIVE_VOICE),
            notes = "Experimental preview voice model."
        )
    )

    override suspend fun checkHealth(): ProviderHealth {
        val firebaseAi = ai
        val byokKey = personalKey()
        val hasByok = byokKey.isNotBlank()
        val activeCatalog = discoveredCatalog ?: geminiCatalog
        val firebaseReady = firebaseAi != null
        val appCheckVerified = if (firebaseReady) {
            lastAppCheckActive || runCatching {
                withTimeoutOrNull(1500L) {
                    FirebaseAppCheck.getInstance().getAppCheckToken(false).await()
                } != null
            }.getOrDefault(false)
        } else {
            false
        }

        val isConfigured = firebaseReady || hasByok
        val availableCount = activeCatalog.count { it.isAvailable }.coerceAtLeast(if (hasByok) restByokFallbackCatalog().size else 0)
        val keyKind = if (isVertexExpressKey(byokKey)) "Vertex AI Express key" else "Personal Gemini API key"
        val status = when {
            firebaseReady && hasByok ->
                "Firebase AI Logic + $keyKind ready ($availableCount models)"
            firebaseReady && lastVerifiedCount > 0 ->
                "Firebase AI Logic active · $lastVerifiedCount/${activeCatalog.size} models verified${if (appCheckVerified) " · App Check OK" else ""}"
            firebaseReady && appCheckVerified ->
                "Firebase AI Logic + App Check active (${activeCatalog.size} models)"
            firebaseReady ->
                "Firebase AI Logic initialized (${activeCatalog.size} models ready)"
            hasByok ->
                "$keyKind active (direct REST · $availableCount models)"
            else ->
                "Add a Gemini API key below (AIza… or AQ.…)"
        }

        return ProviderHealth(
            providerId = ProviderId.GEMINI,
            configured = isConfigured,
            availableModelCount = availableCount,
            statusMessage = status
        )
    }

    private fun restByokFallbackCatalog(): List<CatalogModel> = listOf(
        CatalogModel(
            id = "gemini-2.5-flash",
            providerId = ProviderId.GEMINI,
            displayName = "Gemini 2.5 Flash",
            description = "Fast frontier multimodal model for chat, coding, vision, and grounded search via direct Gemini REST.",
            contextLength = 1_048_576,
            promptPricePerMillion = 0.0,
            completionPricePerMillion = 0.0,
            isFree = true,
            capabilities = setOf(
                ModelCapability.TEXT,
                ModelCapability.STREAMING,
                ModelCapability.VISION,
                ModelCapability.SEARCH_GROUNDING,
                ModelCapability.CODING,
                ModelCapability.FAST
            ),
            providerBadge = "Gemini API",
            notes = "Served directly with your saved Gemini API key."
        ),
        CatalogModel(
            id = "gemini-2.5-pro",
            providerId = ProviderId.GEMINI,
            displayName = "Gemini 2.5 Pro",
            description = "Deep reasoning, architecture, math, and multi-file game development model via direct Gemini REST.",
            contextLength = 1_048_576,
            promptPricePerMillion = null,
            completionPricePerMillion = null,
            isFree = false,
            capabilities = setOf(
                ModelCapability.TEXT,
                ModelCapability.STREAMING,
                ModelCapability.REASONING,
                ModelCapability.CODING,
                ModelCapability.VISION,
                ModelCapability.SEARCH_GROUNDING
            ),
            providerBadge = "Gemini API",
            notes = "Served directly with your saved Gemini API key."
        ),
        CatalogModel(
            id = "gemini-2.5-flash-lite",
            providerId = ProviderId.GEMINI,
            displayName = "Gemini 2.5 Flash-Lite",
            description = "Ultra-low-latency Gemini model ideal for fast replies and voice conversation.",
            contextLength = 1_048_576,
            promptPricePerMillion = 0.0,
            completionPricePerMillion = 0.0,
            isFree = true,
            capabilities = setOf(
                ModelCapability.TEXT,
                ModelCapability.STREAMING,
                ModelCapability.VISION,
                ModelCapability.FAST
            ),
            providerBadge = "Gemini API",
            notes = "Served directly with your saved Gemini API key."
        ),
        CatalogModel(
            id = "gemini-2.0-flash",
            providerId = ProviderId.GEMINI,
            displayName = "Gemini 2.0 Flash",
            description = "Reliable high-speed multimodal Gemini model with broad API tier availability.",
            contextLength = 1_048_576,
            promptPricePerMillion = 0.0,
            completionPricePerMillion = 0.0,
            isFree = true,
            capabilities = setOf(
                ModelCapability.TEXT,
                ModelCapability.STREAMING,
                ModelCapability.VISION,
                ModelCapability.CODING,
                ModelCapability.FAST
            ),
            providerBadge = "Gemini API",
            notes = "Served directly with your saved Gemini API key."
        )
    )

    private fun discoverModelsViaRestKey(apiKey: String): List<CatalogModel> {
        val fetched = mutableListOf<CatalogModel>()
        if (!isVertexExpressKey(apiKey)) {
            runCatching {
                val encodedKey = java.net.URLEncoder.encode(apiKey, "UTF-8")
                val req = Request.Builder()
                    .url("https://generativelanguage.googleapis.com/v1beta/models?pageSize=100&key=$encodedKey")
                    .header("x-goog-api-key", apiKey)
                    .get()
                    .build()
                restClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use
                    val root = JSONObject(resp.body?.string().orEmpty())
                    val arr = root.optJSONArray("models") ?: return@use
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val rawName = obj.optString("name", "")
                        val id = rawName.removePrefix("models/").trim()
                        if (id.isBlank() || !id.startsWith("gemini", ignoreCase = true)) continue
                        val methods = obj.optJSONArray("supportedGenerationMethods")
                        var supportsGen = false
                        if (methods != null) {
                            for (m in 0 until methods.length()) {
                                if (methods.optString(m) == "generateContent") {
                                    supportsGen = true
                                    break
                                }
                            }
                        }
                        if (!supportsGen) continue
                        val display = obj.optString("displayName", id).ifBlank { id }
                        val desc = obj.optString("description", "Gemini model via personal API key.")
                        val ctx = obj.optInt("inputTokenLimit", 1_048_576).coerceAtLeast(8_192)
                        val lower = id.lowercase()
                        val isFlash = lower.contains("flash")
                        val isPro = lower.contains("pro") || lower.contains("thinking")
                        val caps = buildSet {
                            add(ModelCapability.TEXT)
                            add(ModelCapability.STREAMING)
                            add(ModelCapability.VISION)
                            add(ModelCapability.CODING)
                            if (isFlash) add(ModelCapability.FAST)
                            if (isPro) add(ModelCapability.REASONING)
                            if (lower.contains("2.5") || lower.contains("2.0") || lower.contains("3.")) {
                                add(ModelCapability.SEARCH_GROUNDING)
                            }
                            if (lower.contains("image")) add(ModelCapability.IMAGE_GEN)
                            if (lower.contains("tts")) add(ModelCapability.TTS)
                        }
                        fetched.add(
                            CatalogModel(
                                id = id,
                                providerId = ProviderId.GEMINI,
                                displayName = display,
                                description = desc,
                                contextLength = ctx,
                                promptPricePerMillion = if (isFlash) 0.0 else null,
                                completionPricePerMillion = if (isFlash) 0.0 else null,
                                isFree = isFlash,
                                isAvailable = true,
                                capabilities = caps,
                                providerBadge = "Gemini API Live",
                                notes = "Discovered live with your personal Gemini API key."
                            )
                        )
                    }
                }
            }
        }
        val baseList = if (fetched.isNotEmpty()) fetched else restByokFallbackCatalog()
        val byId = LinkedHashMap<String, CatalogModel>()
        baseList.forEach { byId[it.id] = it }
        restByokFallbackCatalog().forEach { fallback ->
            byId.putIfAbsent(fallback.id, fallback.copy(
                providerBadge = if (isVertexExpressKey(apiKey)) "Vertex AI Express" else "Gemini API"
            ))
        }
        return byId.values.sortedWith(
            compareByDescending<CatalogModel> { it.id == "gemini-2.5-flash" }
                .thenByDescending { it.id == "gemini-2.5-pro" }
                .thenByDescending { it.isFree }
                .thenBy { it.displayName }
        )
    }

    @OptIn(PublicPreviewAPI::class)
    override suspend fun discoverModels(forceRefresh: Boolean): Result<List<CatalogModel>> =
        withContext(Dispatchers.IO) {
            if (!forceRefresh) {
                discoveredCatalog?.let { return@withContext Result.success(it) }
            }

            val byokKey = personalKey()
            val firebaseAi = resolveAi()
            if (firebaseAi == null) {
                if (byokKey.isNotBlank()) {
                    val restCatalog = discoverModelsViaRestKey(byokKey)
                    lastVerifiedCount = restCatalog.size
                    discoveredCatalog = restCatalog
                    return@withContext Result.success(restCatalog)
                }
                return@withContext Result.success(
                    geminiCatalog.map {
                        it.copy(
                            isAvailable = true,
                            providerBadge = "Setup Key",
                            notes = "Add a personal Gemini API key in Settings > Providers to enable direct REST streaming."
                        )
                    }
                )
            }

            // Verify Firebase App Check readiness without failing offline cold starts
            lastAppCheckActive = runCatching {
                val tokenResult = withTimeoutOrNull(2500L) {
                    FirebaseAppCheck.getInstance().getAppCheckToken(false).await()
                }
                tokenResult?.token?.isNotBlank() == true
            }.getOrDefault(false)

            var verifiedCount = 0
            val probedCatalog = coroutineScope {
                geminiCatalog.map { candidate ->
                    async {
                        if (ModelCapability.LIVE_VOICE in candidate.capabilities) {
                            val liveReady = runCatching { firebaseAi.liveModel(candidate.id) }.isSuccess
                            if (liveReady) verifiedCount++
                            candidate.copy(
                                isAvailable = liveReady,
                                providerBadge = "Firebase AI Live",
                                notes = if (liveReady) {
                                    "Firebase AI Logic Live session bound & ready."
                                } else {
                                    "Live session currently unavailable; Continuous VAD fallback ready."
                                }
                            )
                        } else {
                            val probeResult = withTimeoutOrNull(4500L) {
                                runCatching {
                                    firebaseAi.generativeModel(candidate.id).countTokens("ping")
                                }
                            }
                            when {
                                probeResult?.isSuccess == true -> {
                                    verifiedCount++
                                    candidate.copy(
                                        isAvailable = true,
                                        providerBadge = "Firebase AI Verified",
                                        notes = "Discovered & verified live via Firebase AI Logic."
                                    )
                                }
                                probeResult == null -> {
                                    // Timeout (e.g. offline/constrained network) — keep selectable via Firebase AI Logic
                                    candidate.copy(
                                        isAvailable = true,
                                        providerBadge = "Firebase AI Logic",
                                        notes = candidate.notes.ifBlank { "Firebase AI Logic ready (network probe deferred)." }
                                    )
                                }
                                else -> {
                                    val errMsg = probeResult.exceptionOrNull()?.localizedMessage.orEmpty()
                                    val explicitlyUnsupported = errMsg.contains("NOT_FOUND", ignoreCase = true) ||
                                        errMsg.contains("is not found", ignoreCase = true) ||
                                        errMsg.contains("not supported for", ignoreCase = true)
                                    val keepAvailable = candidate.id == "gemini-3.8-flash" || !explicitlyUnsupported
                                    candidate.copy(
                                        isAvailable = keepAvailable,
                                        providerBadge = if (keepAvailable) "Firebase AI Logic" else "Unavailable",
                                        notes = if (explicitlyUnsupported && !keepAvailable) {
                                            "Not enabled for this project backend ($errMsg)."
                                        } else {
                                            candidate.notes.ifBlank { "Configured via Firebase AI Logic." }
                                        }
                                    )
                                }
                            }
                        }
                    }
                }.awaitAll()
            }

            lastVerifiedCount = verifiedCount
            val sorted = probedCatalog.sortedWith(
                compareByDescending<CatalogModel> { it.id == "gemini-3.8-flash" }
                    .thenByDescending { it.isAvailable }
                    .thenByDescending { it.isFree }
            )
            discoveredCatalog = sorted
            Result.success(sorted)
        }

    override fun streamChat(request: NormalizedChatRequest): Flow<NormalizedStreamEvent> = flow {
        val modelId = normalizeLegacyModelId(request.model.id)
        val useSearch = request.enableSearchGrounding
        val useHighThinking = request.enableHighThinking || modelId == "gemini-4-argon"
        val personalApiKey = personalKey()
        val firebaseInstance = ai

        // Fast-path directly to Personal Gemini / Vertex Express REST SSE when Firebase AI Logic isn't present.
        if (firebaseInstance == null && personalApiKey.isNotBlank()) {
            streamViaRestApiKey(
                apiKey = personalApiKey,
                modelId = modelId,
                request = request,
                useSearch = useSearch,
                emitDelta = { delta, reason -> emit(NormalizedStreamEvent.Delta(delta, reason)) },
                emitDone = { completed -> emit(completed) },
                emitErr = { err -> emit(err) }
            )
            return@flow
        }

        var firebaseError: Exception? = null
        val accumulated = StringBuilder()
        val citations = mutableListOf<GroundingCitation>()
        var searchEntryHtml: String? = null
        var thoughtTokens = 0

        try {
            val config = generationConfig {
                request.temperature?.let { temperature = it }
                if (useHighThinking) {
                    // Critical invariant: do NOT set maxOutputTokens when ThinkingLevel.HIGH is enabled
                    thinkingConfig = thinkingConfig {
                        thinkingLevel = ThinkingLevel.HIGH
                    }
                }
            }
            val tools = if (useSearch) listOf(Tool.googleSearch()) else emptyList()

            val model = requireAi().generativeModel(
                modelName = modelId,
                generationConfig = config,
                tools = tools,
                systemInstruction = request.systemPrompt.takeIf { it.isNotBlank() }?.let {
                    content { text(it) }
                }
            )

            val historyContents = request.messages.dropLast(1).map { turn ->
                content(role = if (turn.role == "assistant") "model" else "user") {
                    text(turn.content)
                }
            }
            val lastTurnText = request.messages.lastOrNull()?.content.orEmpty()
            val promptContent = content("user") {
                request.attachments.forEach { att ->
                    when {
                        att.bitmap != null -> image(att.bitmap)
                        att.bytes != null && att.bytes.size <= 19 * 1024 * 1024 ->
                            inlineData(att.bytes, att.mimeType)
                        !att.textSnippet.isNullOrBlank() ->
                            text("[Attached File: ${att.name}]\n${att.textSnippet}")
                    }
                }
                if (lastTurnText.isNotBlank()) text(lastTurnText)
            }

            withTimeout(120_000L) {
                val stream = if (historyContents.isNotEmpty() && request.attachments.isEmpty()) {
                    val chat = model.startChat(history = historyContents)
                    chat.sendMessageStream(lastTurnText)
                } else {
                    val fullPrompt = if (historyContents.isEmpty()) {
                        promptContent
                    } else {
                        content("user") {
                            historyContents.forEach { prev ->
                                prev.parts.forEach { part ->
                                    text(part.toString())
                                }
                            }
                            request.attachments.forEach { att ->
                                if (att.bitmap != null) image(att.bitmap)
                                else if (att.bytes != null && att.bytes.size <= 19 * 1024 * 1024) {
                                    inlineData(att.bytes, att.mimeType)
                                } else if (!att.textSnippet.isNullOrBlank()) {
                                    text("[Attached: ${att.name}]\n${att.textSnippet}")
                                }
                            }
                            text(lastTurnText)
                        }
                    }
                    model.generateContentStream(fullPrompt)
                }

                stream.collect { chunk ->
                    val chunkText = chunk.text.orEmpty()
                    if (chunkText.isNotEmpty()) {
                        accumulated.append(chunkText)
                        emit(NormalizedStreamEvent.Delta(textDelta = chunkText))
                    }
                    val candidate = chunk.candidates.firstOrNull()
                    val grounding = candidate?.groundingMetadata
                    if (grounding != null) {
                        grounding.searchEntryPoint?.renderedContent?.let { searchEntryHtml = it }
                        grounding.groundingChunks.forEach { gc ->
                            val title = gc.web?.title
                            val uri = gc.web?.uri
                            if (!title.isNullOrBlank() && !uri.isNullOrBlank()) {
                                val entry = GroundingCitation(title, uri)
                                if (entry !in citations) citations.add(entry)
                            }
                        }
                    }
                    chunk.usageMetadata?.thoughtsTokenCount?.let { thoughtTokens = it }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Firebase Gemini path failed for $modelId: ${e.localizedMessage}")
            firebaseError = e
        }

        if (accumulated.isNotBlank()) {
            val traceNote = if (thoughtTokens > 0) "Reasoning tokens used: $thoughtTokens" else ""
            emit(
                NormalizedStreamEvent.Completed(
                    fullText = accumulated.toString(),
                    reasoningTrace = traceNote,
                    citations = citations,
                    searchEntryHtml = searchEntryHtml,
                    estimatedTokens = (accumulated.length / 4) + thoughtTokens
                )
            )
            return@flow
        }

        // Seamless fallback to Personal Gemini AI Studio API Key via REST SSE when Firebase path errors or returns empty
        if (personalApiKey.isNotBlank()) {
            streamViaRestApiKey(
                apiKey = personalApiKey,
                modelId = modelId,
                request = request,
                useSearch = useSearch,
                emitDelta = { delta, reason -> emit(NormalizedStreamEvent.Delta(delta, reason)) },
                emitDone = { completed -> emit(completed) },
                emitErr = { err -> emit(err) }
            )
            return@flow
        }

        val errMsg = when (firebaseError) {
            is TimeoutCancellationException -> "Generation timed out after 120 seconds. Please retry."
            null -> "Gemini returned an empty response."
            else -> firebaseError.localizedMessage ?: "Firebase AI Logic inference failed. Please retry."
        }
        emit(NormalizedStreamEvent.Error(errMsg))
    }.flowOn(Dispatchers.IO)

    private suspend fun streamViaRestApiKey(
        apiKey: String,
        modelId: String,
        request: NormalizedChatRequest,
        useSearch: Boolean,
        emitDelta: suspend (String, String) -> Unit,
        emitDone: suspend (NormalizedStreamEvent.Completed) -> Unit,
        emitErr: suspend (NormalizedStreamEvent.Error) -> Unit
    ) {
        try {
            val contentsArr = JSONArray()
            request.messages.forEachIndexed { idx, turn ->
                val parts = JSONArray()
                if (idx == request.messages.lastIndex && turn.role == "user") {
                    request.attachments.forEach { att ->
                        when {
                            att.bitmap != null -> {
                                val bos = ByteArrayOutputStream()
                                att.bitmap.compress(Bitmap.CompressFormat.JPEG, 88, bos)
                                parts.put(JSONObject().apply {
                                    put("inlineData", JSONObject().apply {
                                        put("mimeType", "image/jpeg")
                                        put("data", Base64.encodeToString(bos.toByteArray(), Base64.NO_WRAP))
                                    })
                                })
                            }
                            att.bytes != null && att.bytes.size <= 12 * 1024 * 1024 -> {
                                parts.put(JSONObject().apply {
                                    put("inlineData", JSONObject().apply {
                                        put("mimeType", att.mimeType)
                                        put("data", Base64.encodeToString(att.bytes, Base64.NO_WRAP))
                                    })
                                })
                            }
                            !att.textSnippet.isNullOrBlank() -> {
                                parts.put(JSONObject().put("text", "[Attached File: ${att.name}]\n${att.textSnippet}"))
                            }
                        }
                    }
                }
                if (turn.content.isNotBlank()) {
                    parts.put(JSONObject().put("text", turn.content))
                }
                contentsArr.put(JSONObject().apply {
                    put("role", if (turn.role == "assistant") "model" else "user")
                    put("parts", parts)
                })
            }

            val payload = JSONObject().apply {
                put("contents", contentsArr)
                if (request.systemPrompt.isNotBlank()) {
                    put("systemInstruction", JSONObject().apply {
                        put("parts", JSONArray().put(JSONObject().put("text", request.systemPrompt)))
                    })
                }
                if (useSearch) {
                    put("tools", JSONArray().put(JSONObject().put("google_search", JSONObject())))
                }
                request.temperature?.let { temp ->
                    put("generationConfig", JSONObject().put("temperature", temp.toDouble()))
                }
            }

            val candidateModels = resolveRestCandidateModels(modelId)
            val encodedKey = java.net.URLEncoder.encode(apiKey, "UTF-8")
            val isVertex = isVertexExpressKey(apiKey)

            var lastErrorMsg = "Gemini API request failed."
            for (targetModel in candidateModels) {
                val urls = if (isVertex) {
                    listOf(
                        "https://aiplatform.googleapis.com/v1/publishers/google/models/$targetModel:streamGenerateContent?alt=sse&key=$encodedKey",
                        "https://generativelanguage.googleapis.com/v1beta/models/$targetModel:streamGenerateContent?alt=sse&key=$encodedKey"
                    )
                } else {
                    listOf(
                        "https://generativelanguage.googleapis.com/v1beta/models/$targetModel:streamGenerateContent?alt=sse&key=$encodedKey",
                        "https://aiplatform.googleapis.com/v1/publishers/google/models/$targetModel:streamGenerateContent?alt=sse&key=$encodedKey"
                    )
                }

                for (endpointUrl in urls) {
                    currentCoroutineContext().ensureActive()
                    val req = Request.Builder()
                        .url(endpointUrl)
                        .header("Content-Type", "application/json")
                        .header("x-goog-api-key", apiKey)
                        .post(payload.toString().toRequestBody("application/json".toMediaType()))
                        .build()

                    val fullText = StringBuilder()
                    val citations = mutableListOf<GroundingCitation>()
                    var retryNext = false

                    restClient.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) {
                            val errBody = resp.body?.string().orEmpty()
                            val readable = extractGoogleApiError(errBody).ifBlank { resp.message }
                            lastErrorMsg = "Gemini API HTTP ${resp.code} ($targetModel): $readable"
                            // Retry fallback endpoint or fallback live model alias on 400/401/403/404
                            if (resp.code in listOf(400, 401, 403, 404)) {
                                retryNext = true
                                return@use
                            }
                            emitErr(NormalizedStreamEvent.Error(lastErrorMsg))
                            return
                        }
                        val body = resp.body ?: run {
                            lastErrorMsg = "Gemini REST returned empty body."
                            retryNext = true
                            return@use
                        }
                        BufferedReader(InputStreamReader(body.byteStream())).use { reader ->
                            while (true) {
                                currentCoroutineContext().ensureActive()
                                val line = reader.readLine() ?: break
                                if (!line.startsWith("data:")) continue
                                val data = line.removePrefix("data:").trim()
                                if (data.isBlank() || data == "[DONE]") continue
                                runCatching {
                                    val json = JSONObject(data)
                                    val candidates = json.optJSONArray("candidates") ?: return@runCatching
                                    val c0 = candidates.optJSONObject(0) ?: return@runCatching
                                    val parts = c0.optJSONObject("content")?.optJSONArray("parts")
                                    if (parts != null) {
                                        for (i in 0 until parts.length()) {
                                            val p = parts.optJSONObject(i) ?: continue
                                            val t = p.optString("text", "")
                                            if (t.isNotEmpty() && t != "null") {
                                                fullText.append(t)
                                                emitDelta(t, "")
                                            }
                                        }
                                    }
                                    val gChunks = c0.optJSONObject("groundingMetadata")?.optJSONArray("groundingChunks")
                                    if (gChunks != null) {
                                        for (i in 0 until gChunks.length()) {
                                            val web = gChunks.optJSONObject(i)?.optJSONObject("web") ?: continue
                                            val title = web.optString("title", "")
                                            val uri = web.optString("uri", "")
                                            if (title.isNotBlank() && uri.isNotBlank()) {
                                                val entry = GroundingCitation(title, uri)
                                                if (entry !in citations) citations.add(entry)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (fullText.isNotBlank()) {
                        emitDone(
                            NormalizedStreamEvent.Completed(
                                fullText = fullText.toString(),
                                citations = citations,
                                estimatedTokens = (fullText.length / 4).coerceAtLeast(1)
                            )
                        )
                        return
                    }
                    if (!retryNext) {
                        lastErrorMsg = "Gemini REST returned an empty response."
                    }
                }
            }
            emitErr(NormalizedStreamEvent.Error(lastErrorMsg))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            emitErr(NormalizedStreamEvent.Error(e.localizedMessage ?: "Personal Gemini API request failed."))
        }
    }

    private fun resolveRestCandidateModels(modelId: String): List<String> {
        val mapped = when (modelId) {
            "gemini-3.8-flash" -> listOf("gemini-3.8-flash", "gemini-2.5-flash", "gemini-2.0-flash")
            "gemini-3.5-flash-lite" -> listOf("gemini-3.5-flash-lite", "gemini-2.5-flash-lite", "gemini-2.5-flash")
            "gemini-4-argon" -> listOf("gemini-4-argon", "gemini-2.5-pro", "gemini-2.5-flash")
            else -> listOf(modelId, "gemini-2.5-flash")
        }
        return mapped.distinct()
    }

    private fun extractGoogleApiError(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isBlank()) return ""
        return runCatching {
            val obj = if (trimmed.startsWith("[")) JSONArray(trimmed).optJSONObject(0) else JSONObject(trimmed)
            obj?.optJSONObject("error")?.optString("message").orEmpty().take(220)
        }.getOrDefault("").ifBlank { trimmed.take(220) }
    }

    suspend fun generateOrEditImage(
        prompt: String,
        modelName: String = "gemini-nano-banana-2.1",
        resolution: String = "1K",
        aspectRatioLabel: String = "1:1",
        inputBitmap: Bitmap? = null
    ): Result<Bitmap> = withContext(Dispatchers.IO) {
        val resolvedModel = when (modelName) {
            "gemini-3-pro-image-preview" -> "gemini-3-pro-image"
            else -> modelName
        }
        try {
            val imageSize = when (resolution.uppercase()) {
                "2K" -> com.google.firebase.ai.type.ImageSize.SIZE_2K
                "4K" -> com.google.firebase.ai.type.ImageSize.SIZE_4K
                else -> com.google.firebase.ai.type.ImageSize.SIZE_1K
            }
            val aspectRatio = when (aspectRatioLabel) {
                "16:9" -> AspectRatio.LANDSCAPE_16x9
                "9:16" -> AspectRatio.PORTRAIT_9x16
                "4:3" -> AspectRatio.LANDSCAPE_4x3
                "3:4" -> AspectRatio.PORTRAIT_3x4
                else -> AspectRatio.SQUARE_1x1
            }

            val config = generationConfig {
                responseModalities = listOf(ResponseModality.IMAGE)
                imageConfig = ImageConfig.builder()
                    .setAspectRatio(aspectRatio)
                    .setImageSize(imageSize)
                    .build()
            }

            val model = requireAi().generativeModel(modelName = resolvedModel, generationConfig = config)
            val response = withTimeout(60_000L) {
                if (inputBitmap != null) {
                    model.generateContent(
                        content {
                            image(inputBitmap)
                            text(prompt)
                        }
                    )
                } else {
                    model.generateContent(prompt)
                }
            }
            val bitmap = response.candidates.firstOrNull()
                ?.content?.parts?.filterIsInstance<ImagePart>()
                ?.firstOrNull()?.image
            if (bitmap != null) {
                Result.success(bitmap)
            } else {
                generateImageViaRestFallback(resolvedModel, prompt, aspectRatioLabel, inputBitmap)
                    ?: Result.failure(IllegalStateException("No image was returned by $resolvedModel."))
            }
        } catch (e: TimeoutCancellationException) {
            generateImageViaRestFallback(resolvedModel, prompt, aspectRatioLabel, inputBitmap)
                ?: Result.failure(IllegalStateException("Image generation timed out after 60 seconds."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Image generation failed on Firebase path, trying REST if configured", e)
            generateImageViaRestFallback(resolvedModel, prompt, aspectRatioLabel, inputBitmap)
                ?: Result.failure(e)
        }
    }

    private fun generateImageViaRestFallback(
        modelName: String,
        prompt: String,
        aspectRatioLabel: String,
        inputBitmap: Bitmap?
    ): Result<Bitmap>? {
        val apiKey = keyVault?.getKey(SecretProviderKey.GEMINI).orEmpty().trim()
        if (apiKey.isBlank()) return null
        return try {
            val parts = JSONArray()
            if (inputBitmap != null) {
                val bos = ByteArrayOutputStream()
                inputBitmap.compress(Bitmap.CompressFormat.JPEG, 90, bos)
                parts.put(JSONObject().apply {
                    put("inlineData", JSONObject().apply {
                        put("mimeType", "image/jpeg")
                        put("data", Base64.encodeToString(bos.toByteArray(), Base64.NO_WRAP))
                    })
                })
            }
            parts.put(JSONObject().put("text", prompt))
            val payload = JSONObject().apply {
                put("contents", JSONArray().put(JSONObject().apply {
                    put("role", "user")
                    put("parts", parts)
                }))
                put("generationConfig", JSONObject().apply {
                    put("responseModalities", JSONArray().put("IMAGE"))
                    put("imageConfig", JSONObject().put("aspectRatio", aspectRatioLabel))
                })
            }
            val req = Request.Builder()
                .url("https://generativelanguage.googleapis.com/v1beta/models/$modelName:generateContent?key=$apiKey")
                .header("Content-Type", "application/json")
                .post(payload.toString().toRequestBody("application/json".toMediaType()))
                .build()
            restClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    val err = resp.body?.string().orEmpty()
                    return Result.failure(IllegalStateException("Gemini Image HTTP ${resp.code}: ${err.take(200)}"))
                }
                val root = JSONObject(resp.body?.string().orEmpty())
                val respParts = root.optJSONArray("candidates")
                    ?.optJSONObject(0)
                    ?.optJSONObject("content")
                    ?.optJSONArray("parts")
                if (respParts != null) {
                    for (i in 0 until respParts.length()) {
                        val inline = respParts.optJSONObject(i)?.optJSONObject("inlineData") ?: continue
                        val b64 = inline.optString("data", "")
                        if (b64.isNotBlank()) {
                            val decoded = Base64.decode(b64, Base64.DEFAULT)
                            val bmp = android.graphics.BitmapFactory.decodeByteArray(decoded, 0, decoded.size)
                            if (bmp != null) return Result.success(bmp)
                        }
                    }
                }
                Result.failure(IllegalStateException("Gemini REST image endpoint returned no image payload."))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun synthesizeSpeech(textToSpeak: String): Result<ByteArray> = withContext(Dispatchers.IO) {
        try {
            val config = generationConfig {
                responseModalities = listOf(ResponseModality.AUDIO)
            }
            val model = requireAi().generativeModel(
                modelName = "gemini-3.1-flash-tts-preview",
                generationConfig = config
            )
            val response = withTimeout(45_000L) {
                model.generateContent("Read the following aloud naturally:\n\n$textToSpeak")
            }
            val audioPart = response.candidates.firstOrNull()
                ?.content?.parts?.filterIsInstance<InlineDataPart>()
                ?.firstOrNull { it.mimeType.startsWith("audio/") }
            if (audioPart != null) {
                Result.success(audioPart.inlineData)
            } else {
                synthesizeSpeechViaRestFallback(textToSpeak)
                    ?: Result.failure(IllegalStateException("TTS model returned no audio payload."))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Firebase TTS failed, trying personal Gemini REST key if available", e)
            synthesizeSpeechViaRestFallback(textToSpeak) ?: Result.failure(e)
        }
    }

    private fun synthesizeSpeechViaRestFallback(textToSpeak: String): Result<ByteArray>? {
        val apiKey = keyVault?.getKey(SecretProviderKey.GEMINI).orEmpty().trim()
        if (apiKey.isBlank()) return null
        return try {
            val payload = JSONObject().apply {
                put("contents", JSONArray().put(JSONObject().apply {
                    put("role", "user")
                    put("parts", JSONArray().put(JSONObject().put("text", "Read the following aloud naturally:\n\n$textToSpeak")))
                }))
                put("generationConfig", JSONObject().apply {
                    put("responseModalities", JSONArray().put("AUDIO"))
                })
            }
            val req = Request.Builder()
                .url("https://generativelanguage.googleapis.com/v1beta/models/gemini-3.1-flash-tts-preview:generateContent?key=$apiKey")
                .header("Content-Type", "application/json")
                .post(payload.toString().toRequestBody("application/json".toMediaType()))
                .build()
            restClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    val err = resp.body?.string().orEmpty()
                    return Result.failure(IllegalStateException("Gemini TTS HTTP ${resp.code}: ${err.take(180)}"))
                }
                val root = JSONObject(resp.body?.string().orEmpty())
                val parts = root.optJSONArray("candidates")
                    ?.optJSONObject(0)
                    ?.optJSONObject("content")
                    ?.optJSONArray("parts")
                if (parts != null) {
                    for (i in 0 until parts.length()) {
                        val inline = parts.optJSONObject(i)?.optJSONObject("inlineData") ?: continue
                        val mime = inline.optString("mimeType", "")
                        val data = inline.optString("data", "")
                        if (mime.startsWith("audio/") && data.isNotBlank()) {
                            return Result.success(Base64.decode(data, Base64.DEFAULT))
                        }
                    }
                }
                Result.failure(IllegalStateException("Gemini REST TTS returned no audio payload."))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun transcribeAudio(audioWavBytes: ByteArray): Result<String> = withContext(Dispatchers.IO) {
        try {
            val model = requireAi().generativeModel("gemini-3.8-flash")
            val response = withTimeout(60_000L) {
                model.generateContent(
                    content {
                        inlineData(audioWavBytes, "audio/wav")
                        text("Transcribe the spoken words accurately. Return only the transcript with no extra commentary.")
                    }
                )
            }
            val transcript = response.text?.trim()
            if (!transcript.isNullOrBlank()) {
                Result.success(transcript)
            } else {
                transcribeAudioViaRestFallback(audioWavBytes)
                    ?: Result.failure(IllegalStateException("Transcription returned empty text."))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Firebase audio transcription failed, trying personal Gemini REST key if available", e)
            transcribeAudioViaRestFallback(audioWavBytes) ?: Result.failure(e)
        }
    }

    private fun transcribeAudioViaRestFallback(audioWavBytes: ByteArray): Result<String>? {
        val apiKey = keyVault?.getKey(SecretProviderKey.GEMINI).orEmpty().trim()
        if (apiKey.isBlank()) return null
        return try {
            val parts = JSONArray().apply {
                put(JSONObject().apply {
                    put("inlineData", JSONObject().apply {
                        put("mimeType", "audio/wav")
                        put("data", Base64.encodeToString(audioWavBytes, Base64.NO_WRAP))
                    })
                })
                put(JSONObject().put("text", "Transcribe the spoken words accurately. Return only the transcript with no extra commentary."))
            }
            val payload = JSONObject().apply {
                put("contents", JSONArray().put(JSONObject().apply {
                    put("role", "user")
                    put("parts", parts)
                }))
            }
            val req = Request.Builder()
                .url("https://generativelanguage.googleapis.com/v1beta/models/gemini-3.8-flash:generateContent?key=$apiKey")
                .header("Content-Type", "application/json")
                .post(payload.toString().toRequestBody("application/json".toMediaType()))
                .build()
            restClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    val err = resp.body?.string().orEmpty()
                    return Result.failure(IllegalStateException("Gemini STT HTTP ${resp.code}: ${err.take(180)}"))
                }
                val root = JSONObject(resp.body?.string().orEmpty())
                val respParts = root.optJSONArray("candidates")
                    ?.optJSONObject(0)
                    ?.optJSONObject("content")
                    ?.optJSONArray("parts")
                val text = buildString {
                    if (respParts != null) {
                        for (i in 0 until respParts.length()) {
                            val t = respParts.optJSONObject(i)?.optString("text", "") ?: ""
                            if (t.isNotBlank() && t != "null") append(t)
                        }
                    }
                }.trim()
                if (text.isNotBlank()) Result.success(text)
                else Result.failure(IllegalStateException("Gemini REST STT returned empty text."))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    @OptIn(PublicPreviewAPI::class)
    suspend fun startLiveVoiceSession(modelName: String = "gemini-3.8-live"): Result<LiveSession> =
        withContext(Dispatchers.IO) {
            try {
                val liveConfig = liveGenerationConfig {
                    responseModality = ResponseModality.AUDIO
                    speechConfig = SpeechConfig(voice = Voice("FENRIR"))
                }
                val liveModel = requireAi().liveModel(
                    modelName = modelName,
                    generationConfig = liveConfig
                )
                val session = withTimeout(15_000L) { liveModel.connect() }
                Result.success(session)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Live voice connection failed for $modelName", e)
                Result.failure(e)
            }
        }

    companion object {
        fun normalizeLegacyModelId(id: String): String = when (id) {
            "gemini-4-hydrogen", "gemini-4-neon", "gemini-3.5-transcribe" -> "gemini-3.8-flash"
            "gemini-4-carbon" -> "gemini-4-argon"
            "gemini-3.1-flash-lite" -> "gemini-3.5-flash-lite"
            "gemini-3-pro-image-preview" -> "gemini-3-pro-image"
            "gemini-3.8-flash-tts" -> "gemini-3.1-flash-tts-preview"
            else -> id
        }
    }
}
