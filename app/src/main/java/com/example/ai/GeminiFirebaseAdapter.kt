package com.example.ai

import android.content.Context
import android.graphics.Bitmap
import android.util.Base64
import android.util.Log
import com.example.core.security.EncryptedKeyVault
import com.example.core.security.GeminiAccountEntry
import com.example.core.security.isFirebaseActiveAndAuthenticated
import com.example.core.security.isFirebaseEnabled
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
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
    private val context: Context? = null
) : ProviderAdapter {

    override val providerId: ProviderId = ProviderId.GEMINI

    @Volatile
    private var discoveredCatalog: List<CatalogModel>? = null

    @Volatile
    private var lastVerifiedCount: Int = 0

    @Volatile
    private var lastAppCheckActive: Boolean = false

    private fun isFirebaseAllowed(): Boolean {
        val ctx = context ?: return runCatching { FirebaseApp.getInstance() != null }.getOrDefault(false)
        return isFirebaseActiveAndAuthenticated(ctx)
    }

    private fun resolveAi(): com.google.firebase.ai.FirebaseAI? {
        if (!isFirebaseAllowed()) return null
        return runCatching {
            FirebaseApp.getInstance()
            Firebase.ai(backend = GenerativeBackend.googleAI())
        }.getOrNull()
    }

    private val ai: com.google.firebase.ai.FirebaseAI?
        get() = resolveAi()

    private fun requireAi(): com.google.firebase.ai.FirebaseAI {
        return ai ?: throw IllegalStateException("Firebase AI Logic is disabled or user is not signed in.")
    }

    private val restClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(25, TimeUnit.SECONDS)
            .readTimeout(120, TimeUnit.SECONDS)
            .build()
    }

    private val geminiCatalog = listOf(
        CatalogModel(
            id = "gemini-4-hydrogen",
            providerId = ProviderId.GEMINI,
            displayName = "Gemini 4 Hydrogen",
            description = "Default frontier multimodal model with fast streaming, coding, search grounding, vision, and multi-key failover.",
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
            notes = "Default AIO model across multi-account Gemini API keys and opt-in Firebase AI Logic."
        ),
        CatalogModel(
            id = "gemini-3.8-flash",
            providerId = ProviderId.GEMINI,
            displayName = "Gemini 3.8 Flash",
            description = "Frontier multimodal model with search grounding, vision, audio, and fast streaming.",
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
            notes = "Fast multimodal model across Gemini REST and opt-in Firebase AI Logic."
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
            description = "Lightweight concept illustration and image generation.",
            contextLength = 32_000,
            promptPricePerMillion = null,
            completionPricePerMillion = null,
            isFree = false,
            capabilities = setOf(ModelCapability.IMAGE_GEN),
            notes = "Use Pollinations Flux for zero-key free images or Gemini personal keys."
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
            description = "Verified bidirectional low-latency audio session via opt-in Firebase Live API.",
            contextLength = 128_000,
            promptPricePerMillion = 0.0,
            completionPricePerMillion = 0.0,
            isFree = true,
            capabilities = setOf(ModelCapability.LIVE_VOICE),
            notes = "Requires Firebase opt-in + Google Sign-In; otherwise Continuous VAD is used."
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
        val accounts = keyVault?.getOrderedGeminiAccounts().orEmpty()
        val healthyCount = accounts.count { !it.isCoolingDown() }
        val firebaseAi = ai
        val activeCatalog = discoveredCatalog ?: geminiCatalog
        val appCheckVerified = if (firebaseAi != null) {
            lastAppCheckActive || runCatching {
                withTimeoutOrNull(1500L) {
                    FirebaseAppCheck.getInstance().getAppCheckToken(false).await()
                } != null
            }.getOrDefault(false)
        } else false

        val configured = accounts.isNotEmpty() || firebaseAi != null
        val availableCount = if (configured) activeCatalog.count { it.isAvailable } else 0
        val fbToggleOn = context?.let { isFirebaseEnabled(it) } ?: false

        val status = when {
            accounts.isNotEmpty() && firebaseAi != null ->
                "Gemini REST (${accounts.size} account${if (accounts.size > 1) "s" else ""}, $healthyCount ready) + Firebase active"
            accounts.isNotEmpty() ->
                "Gemini API · $healthyCount/${accounts.size} key${if (accounts.size > 1) "s" else ""} ready (auto-failover enabled)"
            firebaseAi != null && lastVerifiedCount > 0 ->
                "Opt-in Firebase active · $lastVerifiedCount/${activeCatalog.size} verified${if (appCheckVerified) " · App Check OK" else ""}"
            firebaseAi != null ->
                "Opt-in Firebase AI Logic active (${activeCatalog.size} models)"
            fbToggleOn ->
                "Firebase toggle ON · sign in with Google or add a Gemini API key"
            else ->
                "Add Gemini API key(s) in Providers, or turn Firebase ON in Settings & sign in"
        }

        return ProviderHealth(
            providerId = ProviderId.GEMINI,
            configured = configured,
            availableModelCount = availableCount,
            statusMessage = status
        )
    }

    @OptIn(PublicPreviewAPI::class)
    override suspend fun discoverModels(forceRefresh: Boolean): Result<List<CatalogModel>> =
        withContext(Dispatchers.IO) {
            val accounts = keyVault?.getOrderedGeminiAccounts().orEmpty()
            val firebaseAi = resolveAi()

            if (!forceRefresh && discoveredCatalog != null) {
                return@withContext Result.success(discoveredCatalog!!)
            }

            // Case 1: Firebase opt-in is enabled AND user is signed in
            if (firebaseAi != null) {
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
                                        "Opt-in Firebase AI Live session bound & ready."
                                    } else {
                                        "Live session unavailable; Continuous VAD fallback ready."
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
                                            providerBadge = if (accounts.isNotEmpty()) "Gemini Keys + Firebase" else "Firebase Verified",
                                            notes = "Verified via opt-in Firebase AI Logic."
                                        )
                                    }
                                    probeResult == null -> {
                                        candidate.copy(
                                            isAvailable = true,
                                            providerBadge = if (accounts.isNotEmpty()) "Gemini Keys + Firebase" else "Firebase AI",
                                            notes = candidate.notes
                                        )
                                    }
                                    else -> {
                                        val keepForKey = accounts.isNotEmpty()
                                        val errMsg = probeResult.exceptionOrNull()?.localizedMessage.orEmpty()
                                        val unsupported = errMsg.contains("NOT_FOUND", true) ||
                                            errMsg.contains("is not found", true) ||
                                            errMsg.contains("not supported", true)
                                        val keep = keepForKey || candidate.id == "gemini-4-hydrogen" || candidate.id == "gemini-3.8-flash" || !unsupported
                                        candidate.copy(
                                            isAvailable = keep,
                                            providerBadge = when {
                                                accounts.isNotEmpty() -> "Gemini API Key"
                                                keep -> "Firebase AI"
                                                else -> "Unavailable"
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }.awaitAll()
                }
                lastVerifiedCount = verifiedCount
                val sorted = sortGeminiCatalog(probedCatalog)
                discoveredCatalog = sorted
                return@withContext Result.success(sorted)
            }

            // Case 2: Personal Gemini API key(s) configured (default path without Firebase)
            if (accounts.isNotEmpty()) {
                val primaryKey = accounts.first().apiKey
                val restProbeReachable = if (forceRefresh) {
                    runCatching {
                        val probeReq = Request.Builder()
                            .url("https://generativelanguage.googleapis.com/v1beta/models?pageSize=5&key=$primaryKey")
                            .get()
                            .build()
                        restClient.newCall(probeReq).execute().use { it.isSuccessful }
                    }.getOrDefault(false)
                } else true

                val badge = if (accounts.size > 1) "Gemini Keys (${accounts.size})" else "Gemini API Key"
                val keyCatalog = geminiCatalog.map { m ->
                    val isLiveOnly = ModelCapability.LIVE_VOICE in m.capabilities
                    m.copy(
                        isAvailable = !isLiveOnly,
                        providerBadge = if (isLiveOnly) "Needs Firebase Sign-In" else badge,
                        notes = if (isLiveOnly) {
                            "Requires Firebase toggle ON + Google Sign-In; Continuous VAD works locally."
                        } else if (restProbeReachable) {
                            "Ready on ${accounts.size} saved Gemini key${if (accounts.size > 1) "s" else ""} with auto-failover."
                        } else {
                            m.notes
                        }
                    )
                }
                lastVerifiedCount = if (restProbeReachable) keyCatalog.count { it.isAvailable } else 0
                val sorted = sortGeminiCatalog(keyCatalog)
                discoveredCatalog = sorted
                return@withContext Result.success(sorted)
            }

            // Case 3: Neither personal key nor opt-in signed-in Firebase configured yet
            val unconfiguredCatalog = geminiCatalog.map { m ->
                m.copy(
                    isAvailable = m.id == "gemini-4-hydrogen",
                    providerBadge = if (m.id == "gemini-4-hydrogen") "Setup Key" else "Needs Key",
                    notes = "Add a Gemini API key (supports multiple accounts) or enable Firebase + Sign-In in Settings."
                )
            }
            discoveredCatalog = unconfiguredCatalog
            Result.success(sortGeminiCatalog(unconfiguredCatalog))
        }

    private fun sortGeminiCatalog(list: List<CatalogModel>): List<CatalogModel> =
        list.sortedWith(
            compareByDescending<CatalogModel> { it.id == "gemini-4-hydrogen" }
                .thenByDescending { it.id == "gemini-3.8-flash" }
                .thenByDescending { it.isAvailable }
                .thenByDescending { it.isFree }
        )

    private sealed interface StreamBackend {
        data class RestAccount(val account: GeminiAccountEntry, val modelId: String) : StreamBackend
        data class FirebaseOptIn(val modelId: String) : StreamBackend
    }

    override fun streamChat(request: NormalizedChatRequest): Flow<NormalizedStreamEvent> = flow {
        val primaryModelId = normalizeLegacyModelId(request.model.id)
        val useSearch = request.enableSearchGrounding
        val useHighThinking = request.enableHighThinking || primaryModelId == "gemini-4-argon"

        val accounts = keyVault?.getOrderedGeminiAccounts().orEmpty()
        val firebaseAi = resolveAi()

        if (accounts.isEmpty() && firebaseAi == null) {
            val fbOn = context?.let { isFirebaseEnabled(it) } ?: false
            val msg = if (fbOn) {
                "Firebase is enabled — please sign in with Google in Settings or add a Gemini API key to start."
            } else {
                "No Gemini API key configured. Add one or more Gemini keys in Providers (or turn Firebase ON and sign in in Settings)."
            }
            emit(NormalizedStreamEvent.Error(msg))
            return@flow
        }

        // Build ordered failover plan:
        // 1. All saved Gemini accounts on requested model (active healthy first, cooling keys last)
        // 2. Opt-in Firebase AI Logic on requested model (only if toggle ON + Google signed in)
        // 3. Fallback model tier (gemini-3.8-flash / gemini-3.5-flash-lite) if requested model rejected
        val plan = mutableListOf<StreamBackend>()
        accounts.forEach { acc -> plan += StreamBackend.RestAccount(acc, primaryModelId) }
        if (firebaseAi != null) plan += StreamBackend.FirebaseOptIn(primaryModelId)

        if (primaryModelId == "gemini-4-hydrogen") {
            accounts.forEach { acc -> plan += StreamBackend.RestAccount(acc, "gemini-3.8-flash") }
            if (firebaseAi != null) plan += StreamBackend.FirebaseOptIn("gemini-3.8-flash")
        }

        val accumulated = StringBuilder()
        val citations = mutableListOf<GroundingCitation>()
        var searchEntryHtml: String? = null
        var thoughtTokens = 0
        var lastErrorMsg: String? = null
        var completedCleanly = false

        for ((attemptIdx, backend) in plan.withIndex()) {
            currentCoroutineContext().ensureActive()
            val isContinuation = accumulated.isNotEmpty()
            val effectiveRequest = if (isContinuation) {
                buildContinuationRequest(request, accumulated.toString())
            } else {
                request
            }

            when (backend) {
                is StreamBackend.RestAccount -> {
                    val outcome = executeRestAttempt(
                        apiKey = backend.account.apiKey,
                        modelId = backend.modelId,
                        request = effectiveRequest,
                        useSearch = useSearch,
                        useHighThinking = useHighThinking,
                        existingAccumulated = accumulated.toString(),
                        isContinuation = isContinuation,
                        onDelta = { delta ->
                            accumulated.append(delta)
                            emit(NormalizedStreamEvent.Delta(textDelta = delta))
                        },
                        onCitation = { cit -> if (cit !in citations) citations.add(cit) },
                        onThoughtTokens = { tokens -> thoughtTokens += tokens }
                    )

                    if (outcome.succeeded) {
                        keyVault?.markGeminiAccountSuccess(backend.account.id)
                        completedCleanly = true
                        break
                    } else {
                        val err = outcome.errorMessage ?: "Gemini key failed"
                        lastErrorMsg = "[${backend.account.label}] $err"
                        val cooldownMs = classifyCooldownMillis(err, outcome.httpCode)
                        if (outcome.httpCode != 404) {
                            keyVault?.markGeminiAccountFailure(backend.account.id, err, cooldownMs)
                        }
                        Log.w(TAG, "Attempt ${attemptIdx + 1}/${plan.size} failed on ${backend.account.label} (${backend.modelId}): $err. Preserving ${accumulated.length} chars for seamless failover.")
                    }
                }

                is StreamBackend.FirebaseOptIn -> {
                    val fbInstance = resolveAi() ?: continue
                    val outcome = executeFirebaseAttempt(
                        firebaseAi = fbInstance,
                        modelId = backend.modelId,
                        request = effectiveRequest,
                        useSearch = useSearch,
                        useHighThinking = useHighThinking,
                        existingAccumulated = accumulated.toString(),
                        isContinuation = isContinuation,
                        onDelta = { delta ->
                            accumulated.append(delta)
                            emit(NormalizedStreamEvent.Delta(textDelta = delta))
                        },
                        onCitation = { cit -> if (cit !in citations) citations.add(cit) },
                        onSearchHtml = { html -> searchEntryHtml = html },
                        onThoughtTokens = { tokens -> thoughtTokens += tokens }
                    )
                    if (outcome.succeeded) {
                        completedCleanly = true
                        break
                    } else {
                        lastErrorMsg = outcome.errorMessage ?: "Firebase AI Logic attempt failed"
                        Log.w(TAG, "Firebase attempt failed (${backend.modelId}): $lastErrorMsg. Preserved ${accumulated.length} chars.")
                    }
                }
            }
        }

        if (completedCleanly && accumulated.isNotBlank()) {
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

        // If every single backup failed partway through after streaming substantial progress,
        // emit Completed with partial text + warning OR Error if nothing was generated.
        if (accumulated.isNotBlank()) {
            val note = lastErrorMsg ?: "All keys paused after partial output."
            val suffix = "\n\n> *[Stream paused — $note]*"
            emit(NormalizedStreamEvent.Delta(textDelta = suffix))
            accumulated.append(suffix)
            emit(
                NormalizedStreamEvent.Completed(
                    fullText = accumulated.toString(),
                    reasoningTrace = "Recovered partial output across failover",
                    citations = citations,
                    searchEntryHtml = searchEntryHtml,
                    estimatedTokens = (accumulated.length / 4) + thoughtTokens
                )
            )
            return@flow
        }

        emit(
            NormalizedStreamEvent.Error(
                lastErrorMsg ?: "All Gemini accounts/backends failed. Please check keys or quota."
            )
        )
    }.flowOn(Dispatchers.IO)

    private data class StreamAttemptOutcome(
        val succeeded: Boolean,
        val errorMessage: String? = null,
        val httpCode: Int = 0
    )

    private suspend fun executeFirebaseAttempt(
        firebaseAi: com.google.firebase.ai.FirebaseAI,
        modelId: String,
        request: NormalizedChatRequest,
        useSearch: Boolean,
        useHighThinking: Boolean,
        existingAccumulated: String,
        isContinuation: Boolean,
        onDelta: suspend (String) -> Unit,
        onCitation: (GroundingCitation) -> Unit,
        onSearchHtml: (String) -> Unit,
        onThoughtTokens: (Int) -> Unit
    ): StreamAttemptOutcome {
        var sawDelta = false
        val dedupeTail = existingAccumulated.takeLast(240)
        val pendingBuffer = StringBuilder()
        var dedupeResolved = !isContinuation

        return try {
            val config = generationConfig {
                request.temperature?.let { temperature = it }
                thinkingConfig = thinkingConfig {
                    // Critical rule: NEVER use ThinkingLevel.MINIMAL on gemini-4-hydrogen / gemini-3.8-flash
                    thinkingLevel = when {
                        useHighThinking -> ThinkingLevel.HIGH
                        modelId == "gemini-3.5-flash-lite" -> ThinkingLevel.MINIMAL
                        else -> ThinkingLevel.LOW
                    }
                }
            }
            val tools = if (useSearch) listOf(Tool.googleSearch()) else emptyList()
            val model = firebaseAi.generativeModel(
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
                } else if (historyContents.isEmpty()) {
                    model.generateContentStream(promptContent)
                } else {
                    val chat = model.startChat(history = historyContents)
                    chat.sendMessageStream(promptContent)
                }

                stream.collect { chunk ->
                    val chunkText = chunk.text.orEmpty()
                    if (chunkText.isNotEmpty()) {
                        sawDelta = true
                        emitWithContinuationDedupe(
                            chunkText = chunkText,
                            dedupeTail = dedupeTail,
                            pendingBuffer = pendingBuffer,
                            isResolved = dedupeResolved,
                            markResolved = { dedupeResolved = true },
                            onDelta = onDelta
                        )
                    }
                    val grounding = chunk.candidates.firstOrNull()?.groundingMetadata
                    if (grounding != null) {
                        grounding.searchEntryPoint?.renderedContent?.let(onSearchHtml)
                        grounding.groundingChunks.forEach { gc ->
                            val title = gc.web?.title
                            val uri = gc.web?.uri
                            if (!title.isNullOrBlank() && !uri.isNullOrBlank()) {
                                onCitation(GroundingCitation(title, uri))
                            }
                        }
                    }
                    chunk.usageMetadata?.thoughtsTokenCount?.let(onThoughtTokens)
                }
            }

            if (!dedupeResolved && pendingBuffer.isNotEmpty()) {
                val tail = stripOverlap(dedupeTail, pendingBuffer.toString())
                if (tail.isNotEmpty()) onDelta(tail)
            }

            if (sawDelta) StreamAttemptOutcome(succeeded = true)
            else StreamAttemptOutcome(succeeded = false, errorMessage = "Firebase AI returned empty response.")
        } catch (e: CancellationException) {
            throw e
        } catch (e: TimeoutCancellationException) {
            StreamAttemptOutcome(succeeded = false, errorMessage = "Firebase AI timed out after 120s.")
        } catch (e: Exception) {
            StreamAttemptOutcome(succeeded = false, errorMessage = e.localizedMessage ?: "Firebase AI failed.")
        }
    }

    private suspend fun executeRestAttempt(
        apiKey: String,
        modelId: String,
        request: NormalizedChatRequest,
        useSearch: Boolean,
        useHighThinking: Boolean,
        existingAccumulated: String,
        isContinuation: Boolean,
        onDelta: suspend (String) -> Unit,
        onCitation: (GroundingCitation) -> Unit,
        onThoughtTokens: (Int) -> Unit
    ): StreamAttemptOutcome {
        // First try with thinkingConfig; if REST rejects thinkingConfig with HTTP 400, retry once cleanly without it.
        val firstTry = runRestSseCall(
            apiKey = apiKey,
            modelId = modelId,
            request = request,
            useSearch = useSearch,
            includeThinkingConfig = true,
            useHighThinking = useHighThinking,
            existingAccumulated = existingAccumulated,
            isContinuation = isContinuation,
            onDelta = onDelta,
            onCitation = onCitation,
            onThoughtTokens = onThoughtTokens
        )
        if (!firstTry.succeeded && firstTry.httpCode == 400 &&
            (firstTry.errorMessage.orEmpty().contains("thinking", ignoreCase = true) ||
                firstTry.errorMessage.orEmpty().contains("Unknown name", ignoreCase = true))
        ) {
            return runRestSseCall(
                apiKey = apiKey,
                modelId = modelId,
                request = request,
                useSearch = useSearch,
                includeThinkingConfig = false,
                useHighThinking = useHighThinking,
                existingAccumulated = existingAccumulated,
                isContinuation = isContinuation,
                onDelta = onDelta,
                onCitation = onCitation,
                onThoughtTokens = onThoughtTokens
            )
        }
        return firstTry
    }

    private suspend fun runRestSseCall(
        apiKey: String,
        modelId: String,
        request: NormalizedChatRequest,
        useSearch: Boolean,
        includeThinkingConfig: Boolean,
        useHighThinking: Boolean,
        existingAccumulated: String,
        isContinuation: Boolean,
        onDelta: suspend (String) -> Unit,
        onCitation: (GroundingCitation) -> Unit,
        onThoughtTokens: (Int) -> Unit
    ): StreamAttemptOutcome {
        val dedupeTail = existingAccumulated.takeLast(240)
        val pendingBuffer = StringBuilder()
        var dedupeResolved = !isContinuation
        var sawDelta = false

        return try {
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

            val genConfig = JSONObject().apply {
                request.temperature?.let { put("temperature", it.toDouble()) }
                if (includeThinkingConfig) {
                    val level = when {
                        useHighThinking -> "HIGH"
                        modelId == "gemini-3.5-flash-lite" -> "MINIMAL"
                        else -> "LOW"
                    }
                    put("thinkingConfig", JSONObject().put("thinkingLevel", level))
                }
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
                if (genConfig.length() > 0) {
                    put("generationConfig", genConfig)
                }
            }

            val req = Request.Builder()
                .url("https://generativelanguage.googleapis.com/v1beta/models/$modelId:streamGenerateContent?alt=sse&key=$apiKey")
                .header("Content-Type", "application/json")
                .post(payload.toString().toRequestBody("application/json".toMediaType()))
                .build()

            var midStreamError: String? = null
            restClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    val errBody = resp.body?.string().orEmpty()
                    val parsedMsg = runCatching {
                        JSONObject(errBody).optJSONObject("error")?.optString("message")
                    }.getOrNull()?.takeIf { !it.isNullOrBlank() } ?: errBody.take(220)
                    return StreamAttemptOutcome(
                        succeeded = false,
                        errorMessage = "HTTP ${resp.code}: $parsedMsg",
                        httpCode = resp.code
                    )
                }
                val body = resp.body ?: return StreamAttemptOutcome(
                    succeeded = false,
                    errorMessage = "Gemini REST returned empty response body."
                )

                BufferedReader(InputStreamReader(body.byteStream())).use { reader ->
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val line = reader.readLine() ?: break
                        if (!line.startsWith("data:")) continue
                        val data = line.removePrefix("data:").trim()
                        if (data.isBlank() || data == "[DONE]") continue
                        val json = runCatching { JSONObject(data) }.getOrNull() ?: continue
                        val errObj = json.optJSONObject("error")
                        if (errObj != null) {
                            midStreamError = errObj.optString("message", "Mid-stream Gemini error")
                            break
                        }
                        val c0 = json.optJSONArray("candidates")?.optJSONObject(0) ?: continue
                        val finishReason = c0.optString("finishReason", "")
                        val parts = c0.optJSONObject("content")?.optJSONArray("parts")
                        if (parts != null) {
                            for (i in 0 until parts.length()) {
                                val p = parts.optJSONObject(i) ?: continue
                                // Skip thought parts so internal reasoning doesn't pollute output body
                                if (p.optBoolean("thought", false)) continue
                                val t = p.optString("text", "")
                                if (t.isNotEmpty() && t != "null") {
                                    sawDelta = true
                                    emitWithContinuationDedupe(
                                        chunkText = t,
                                        dedupeTail = dedupeTail,
                                        pendingBuffer = pendingBuffer,
                                        isResolved = dedupeResolved,
                                        markResolved = { dedupeResolved = true },
                                        onDelta = onDelta
                                    )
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
                                    onCitation(GroundingCitation(title, uri))
                                }
                            }
                        }
                        val thoughtCnt = json.optJSONObject("usageMetadata")?.optInt("thoughtsTokenCount", 0) ?: 0
                        if (thoughtCnt > 0) onThoughtTokens(thoughtCnt)
                        if (finishReason in listOf("SAFETY", "RECITATION", "ERROR")) {
                            midStreamError = "Stream interrupted ($finishReason)"
                        }
                    }
                }
            }

            if (!dedupeResolved && pendingBuffer.isNotEmpty()) {
                val tail = stripOverlap(dedupeTail, pendingBuffer.toString())
                if (tail.isNotEmpty()) onDelta(tail)
            }

            if (midStreamError != null) {
                return StreamAttemptOutcome(succeeded = false, errorMessage = midStreamError)
            }
            if (!sawDelta) {
                return StreamAttemptOutcome(succeeded = false, errorMessage = "Gemini REST returned an empty response.")
            }
            StreamAttemptOutcome(succeeded = true)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            StreamAttemptOutcome(
                succeeded = false,
                errorMessage = e.localizedMessage ?: "Personal Gemini API connection failed."
            )
        }
    }

    private suspend fun emitWithContinuationDedupe(
        chunkText: String,
        dedupeTail: String,
        pendingBuffer: StringBuilder,
        isResolved: Boolean,
        markResolved: () -> Unit,
        onDelta: suspend (String) -> Unit
    ) {
        if (isResolved) {
            onDelta(chunkText)
            return
        }
        pendingBuffer.append(chunkText)
        // Wait until we have enough characters to accurately strip any duplicated boundary overlap (up to 64 chars or first newline)
        if (pendingBuffer.length >= 64) {
            val clean = stripOverlap(dedupeTail, pendingBuffer.toString())
            markResolved()
            pendingBuffer.clear()
            if (clean.isNotEmpty()) onDelta(clean)
        }
    }

    private fun buildContinuationRequest(
        original: NormalizedChatRequest,
        accumulatedSoFar: String
    ): NormalizedChatRequest {
        val clippedSoFar = if (accumulatedSoFar.length > 6000) {
            accumulatedSoFar.takeLast(6000)
        } else {
            accumulatedSoFar
        }
        val anchor = accumulatedSoFar.takeLast(140)
        val continuationMsgs = original.messages.toMutableList()
        continuationMsgs += ChatTurn(role = "assistant", content = clippedSoFar)
        continuationMsgs += ChatTurn(
            role = "user",
            content = "Your previous response was interrupted. Seamlessly CONTINUE from the EXACT character immediately after this trailing anchor without restarting, repeating, apologizing, or adding a preamble:\n<<<ANCHOR>>>\n$anchor\n<<<END_ANCHOR>>>"
        )
        return original.copy(messages = continuationMsgs)
    }

    private fun classifyCooldownMillis(error: String, httpCode: Int): Long = when {
        httpCode == 401 || httpCode == 403 || error.contains("API_KEY_INVALID", true) -> 600_000L
        httpCode == 429 || error.contains("RESOURCE_EXHAUSTED", true) || error.contains("quota", true) -> 300_000L
        else -> 90_000L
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
        val restAttempt = generateImageViaRestFallback(resolvedModel, prompt, aspectRatioLabel, inputBitmap)
        if (restAttempt?.isSuccess == true) return@withContext restAttempt

        val fbAi = resolveAi()
        if (fbAi != null) {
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
                val model = fbAi.generativeModel(modelName = resolvedModel, generationConfig = config)
                val response = withTimeout(60_000L) {
                    if (inputBitmap != null) {
                        model.generateContent(content { image(inputBitmap); text(prompt) })
                    } else {
                        model.generateContent(prompt)
                    }
                }
                val bitmap = response.candidates.firstOrNull()
                    ?.content?.parts?.filterIsInstance<ImagePart>()
                    ?.firstOrNull()?.image
                if (bitmap != null) return@withContext Result.success(bitmap)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Firebase image gen failed", e)
                return@withContext restAttempt ?: Result.failure(e)
            }
        }
        restAttempt ?: Result.failure(
            IllegalStateException("Add a Gemini API key or enable Firebase + Sign-In for Gemini image generation.")
        )
    }

    private fun generateImageViaRestFallback(
        modelName: String,
        prompt: String,
        aspectRatioLabel: String,
        inputBitmap: Bitmap?
    ): Result<Bitmap>? {
        val accounts = keyVault?.getOrderedGeminiAccounts().orEmpty()
        if (accounts.isEmpty()) return null
        var lastErr: Result<Bitmap>? = null
        for (account in accounts) {
            val res = try {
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
                    .url("https://generativelanguage.googleapis.com/v1beta/models/$modelName:generateContent?key=${account.apiKey}")
                    .header("Content-Type", "application/json")
                    .post(payload.toString().toRequestBody("application/json".toMediaType()))
                    .build()
                restClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        val err = resp.body?.string().orEmpty()
                        keyVault?.markGeminiAccountFailure(account.id, "HTTP ${resp.code}", 120_000L)
                        Result.failure(IllegalStateException("Gemini Image HTTP ${resp.code}: ${err.take(200)}"))
                    } else {
                        val root = JSONObject(resp.body?.string().orEmpty())
                        val respParts = root.optJSONArray("candidates")
                            ?.optJSONObject(0)
                            ?.optJSONObject("content")
                            ?.optJSONArray("parts")
                        var decodedBmp: Bitmap? = null
                        if (respParts != null) {
                            for (i in 0 until respParts.length()) {
                                val inline = respParts.optJSONObject(i)?.optJSONObject("inlineData") ?: continue
                                val b64 = inline.optString("data", "")
                                if (b64.isNotBlank()) {
                                    val decoded = Base64.decode(b64, Base64.DEFAULT)
                                    decodedBmp = android.graphics.BitmapFactory.decodeByteArray(decoded, 0, decoded.size)
                                    if (decodedBmp != null) break
                                }
                            }
                        }
                        if (decodedBmp != null) {
                            keyVault?.markGeminiAccountSuccess(account.id)
                            Result.success(decodedBmp)
                        } else {
                            Result.failure(IllegalStateException("Gemini REST image endpoint returned no image payload."))
                        }
                    }
                }
            } catch (e: Exception) {
                Result.failure(e)
            }
            if (res.isSuccess) return res
            lastErr = res
        }
        return lastErr
    }

    suspend fun synthesizeSpeech(textToSpeak: String): Result<ByteArray> = withContext(Dispatchers.IO) {
        val restAttempt = synthesizeSpeechViaRestFallback(textToSpeak)
        if (restAttempt?.isSuccess == true) return@withContext restAttempt

        val fbAi = resolveAi()
        if (fbAi != null) {
            try {
                val config = generationConfig {
                    responseModalities = listOf(ResponseModality.AUDIO)
                }
                val model = fbAi.generativeModel(
                    modelName = "gemini-3.1-flash-tts-preview",
                    generationConfig = config
                )
                val response = withTimeout(45_000L) {
                    model.generateContent("Read the following aloud naturally:\n\n$textToSpeak")
                }
                val audioPart = response.candidates.firstOrNull()
                    ?.content?.parts?.filterIsInstance<InlineDataPart>()
                    ?.firstOrNull { it.mimeType.startsWith("audio/") }
                if (audioPart != null) return@withContext Result.success(audioPart.inlineData)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Firebase TTS failed", e)
                return@withContext restAttempt ?: Result.failure(e)
            }
        }
        restAttempt ?: Result.failure(
            IllegalStateException("Add a Gemini API key or enable Firebase + Sign-In for Gemini TTS.")
        )
    }

    private fun synthesizeSpeechViaRestFallback(textToSpeak: String): Result<ByteArray>? {
        val accounts = keyVault?.getOrderedGeminiAccounts().orEmpty()
        if (accounts.isEmpty()) return null
        var lastErr: Result<ByteArray>? = null
        for (account in accounts) {
            val res = try {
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
                    .url("https://generativelanguage.googleapis.com/v1beta/models/gemini-3.1-flash-tts-preview:generateContent?key=${account.apiKey}")
                    .header("Content-Type", "application/json")
                    .post(payload.toString().toRequestBody("application/json".toMediaType()))
                    .build()
                restClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        val err = resp.body?.string().orEmpty()
                        keyVault?.markGeminiAccountFailure(account.id, "HTTP ${resp.code}", 120_000L)
                        Result.failure(IllegalStateException("Gemini TTS HTTP ${resp.code}: ${err.take(180)}"))
                    } else {
                        val root = JSONObject(resp.body?.string().orEmpty())
                        val parts = root.optJSONArray("candidates")
                            ?.optJSONObject(0)
                            ?.optJSONObject("content")
                            ?.optJSONArray("parts")
                        var audioBytes: ByteArray? = null
                        if (parts != null) {
                            for (i in 0 until parts.length()) {
                                val inline = parts.optJSONObject(i)?.optJSONObject("inlineData") ?: continue
                                val mime = inline.optString("mimeType", "")
                                val data = inline.optString("data", "")
                                if (mime.startsWith("audio/") && data.isNotBlank()) {
                                    audioBytes = Base64.decode(data, Base64.DEFAULT)
                                    break
                                }
                            }
                        }
                        if (audioBytes != null) {
                            keyVault?.markGeminiAccountSuccess(account.id)
                            Result.success(audioBytes)
                        } else {
                            Result.failure(IllegalStateException("Gemini REST TTS returned no audio payload."))
                        }
                    }
                }
            } catch (e: Exception) {
                Result.failure(e)
            }
            if (res.isSuccess) return res
            lastErr = res
        }
        return lastErr
    }

    suspend fun transcribeAudio(audioWavBytes: ByteArray): Result<String> = withContext(Dispatchers.IO) {
        val restAttempt = transcribeAudioViaRestFallback(audioWavBytes)
        if (restAttempt?.isSuccess == true) return@withContext restAttempt

        val fbAi = resolveAi()
        if (fbAi != null) {
            try {
                val model = fbAi.generativeModel("gemini-4-hydrogen")
                val response = withTimeout(60_000L) {
                    model.generateContent(
                        content {
                            inlineData(audioWavBytes, "audio/wav")
                            text("Transcribe the spoken words accurately. Return only the transcript with no extra commentary.")
                        }
                    )
                }
                val transcript = response.text?.trim()
                if (!transcript.isNullOrBlank()) return@withContext Result.success(transcript)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Firebase audio transcription failed", e)
                return@withContext restAttempt ?: Result.failure(e)
            }
        }
        restAttempt ?: Result.failure(
            IllegalStateException("Add a Gemini API key or enable Firebase + Sign-In for Gemini transcription.")
        )
    }

    private fun transcribeAudioViaRestFallback(audioWavBytes: ByteArray): Result<String>? {
        val accounts = keyVault?.getOrderedGeminiAccounts().orEmpty()
        if (accounts.isEmpty()) return null
        var lastErr: Result<String>? = null
        val sttModels = listOf("gemini-4-hydrogen", "gemini-3.8-flash")
        for (account in accounts) {
            for (sttModel in sttModels) {
                val res = try {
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
                        .url("https://generativelanguage.googleapis.com/v1beta/models/$sttModel:generateContent?key=${account.apiKey}")
                        .header("Content-Type", "application/json")
                        .post(payload.toString().toRequestBody("application/json".toMediaType()))
                        .build()
                    restClient.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) {
                            val err = resp.body?.string().orEmpty()
                            if (resp.code != 404) {
                                keyVault?.markGeminiAccountFailure(account.id, "HTTP ${resp.code}", 120_000L)
                            }
                            Result.failure(IllegalStateException("Gemini STT HTTP ${resp.code}: ${err.take(180)}"))
                        } else {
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
                            if (text.isNotBlank()) {
                                keyVault?.markGeminiAccountSuccess(account.id)
                                Result.success(text)
                            } else {
                                Result.failure(IllegalStateException("Gemini REST STT returned empty text."))
                            }
                        }
                    }
                } catch (e: Exception) {
                    Result.failure(e)
                }
                if (res.isSuccess) return res
                lastErr = res
            }
        }
        return lastErr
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
            "gemini-4-neon", "gemini-3.5-transcribe" -> "gemini-3.8-flash"
            "gemini-4-carbon" -> "gemini-4-argon"
            "gemini-3.1-flash-lite" -> "gemini-3.5-flash-lite"
            "gemini-3-pro-image-preview" -> "gemini-3-pro-image"
            "gemini-3.8-flash-tts" -> "gemini-3.1-flash-tts-preview"
            else -> id
        }

        internal fun findOverlapLength(existingTail: String, incomingStart: String): Int {
            if (existingTail.isEmpty() || incomingStart.isEmpty()) return 0
            val maxCheck = minOf(existingTail.length, incomingStart.length, 200)
            for (len in maxCheck downTo 4) {
                if (existingTail.regionMatches(existingTail.length - len, incomingStart, 0, len)) {
                    return len
                }
            }
            return 0
        }

        internal fun stripOverlap(existingTail: String, incoming: String): String {
            val cleaned = incoming
                .removePrefix("<<<END_ANCHOR>>>")
                .removePrefix("<<<ANCHOR>>>")
            val overlap = findOverlapLength(existingTail, cleaned)
            return if (overlap > 0) cleaned.substring(overlap) else cleaned
        }
    }
}
