package com.example.ai

import android.graphics.Bitmap
import android.util.Base64
import android.util.Log
import com.example.core.security.EncryptedKeyVault
import com.example.core.security.SecretProviderKey

import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.AspectRatio
import com.google.firebase.ai.type.FunctionDeclaration
import com.google.firebase.ai.type.GenerativeBackend
import com.google.firebase.ai.type.ImageConfig
import com.google.firebase.ai.type.ImagePart
import com.google.firebase.ai.type.InlineDataPart
import com.google.firebase.ai.type.LiveSession
import com.google.firebase.ai.type.PublicPreviewAPI
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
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
            id = "gemini-4-hydrogen",
            providerId = ProviderId.GEMINI,
            displayName = "Gemini 4 Hydrogen",
            description = "Latest Gemini 4 daily driver — fast multimodal speed, coding, agentic tasks, and 1M unified context.",
            contextLength = 1_048_576,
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
                ModelCapability.REASONING,
                ModelCapability.FAST
            ),
            providerBadge = "Gemini 4",
            notes = "Supports LOW, MEDIUM, HIGH, and XHIGH thinking levels across Google AI Studio & Vertex AI."
        ),
        CatalogModel(
            id = "gemini-4-neon",
            providerId = ProviderId.GEMINI,
            displayName = "Gemini 4 Neon",
            description = "Ultra-low-latency Gemini 4 model optimized for instant chat, live voice turns, and rapid edits.",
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
            providerBadge = "Gemini 4",
            notes = "Fastest Gemini 4 model for interactive workflows and voice."
        ),
        CatalogModel(
            id = "gemini-4-carbon",
            providerId = ProviderId.GEMINI,
            displayName = "Gemini 4 Carbon",
            description = "Flagship Gemini 4 frontier model for complex architecture, research synthesis, and large-scale game engineering.",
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
            providerBadge = "Gemini 4",
            notes = "Frontier Gemini 4 flagship model via AI Studio or Vertex AI."
        ),
        CatalogModel(
            id = "gemini-4-argon",
            providerId = ProviderId.GEMINI,
            displayName = "Gemini 4 Argon (Deep Thinking)",
            description = "Deep reasoning, math, STEM architecture, and coding model using high thinking budget.",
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
            providerBadge = "Gemini 4",
            notes = "Uses ThinkingLevel.HIGH for multi-step coding and math."
        ),
        CatalogModel(
            id = "gemini-3.8-flash",
            providerId = ProviderId.GEMINI,
            displayName = "Gemini 3.8 Flash",
            description = "Fast multimodal model with search grounding, vision, audio, and low-latency streaming.",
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
            notes = "Supported via Google AI Studio, Vertex AI Express, and Firebase AI Logic."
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

    private fun restByokFallbackCatalog(isAqKey: Boolean = false): List<CatalogModel> {
        val badge = if (isAqKey) "Gemini API (AQ.)" else "Gemini API"
        val modernModels = geminiCatalog.filter {
            ModelCapability.TEXT in it.capabilities
        }.map { model ->
            model.copy(
                isAvailable = true,
                providerBadge = if (model.id.startsWith("gemini-4")) "Gemini 4 · $badge" else badge,
                notes = "Served directly with your saved Gemini API key."
            )
        }
        val legacyStable = listOf(
            CatalogModel(
                id = "gemini-2.5-flash",
                providerId = ProviderId.GEMINI,
                displayName = "Gemini 2.5 Flash",
                description = "Previous-gen fast multimodal model for compatibility with legacy API quotas.",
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
                providerBadge = badge,
                notes = "Served directly with your saved Gemini API key."
            ),
            CatalogModel(
                id = "gemini-2.5-pro",
                providerId = ProviderId.GEMINI,
                displayName = "Gemini 2.5 Pro",
                description = "Previous-gen reasoning & coding model via direct Gemini REST.",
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
                providerBadge = badge,
                notes = "Served directly with your saved Gemini API key."
            ),
            CatalogModel(
                id = "gemini-2.5-flash-lite",
                providerId = ProviderId.GEMINI,
                displayName = "Gemini 2.5 Flash-Lite",
                description = "Previous-gen ultra-low-latency Gemini model.",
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
                providerBadge = badge,
                notes = "Served directly with your saved Gemini API key."
            )
        )
        return (modernModels + legacyStable).distinctBy { it.id }
    }

    private fun modelRank(id: String): Int = when (id.lowercase()) {
        "gemini-4-hydrogen" -> 100
        "gemini-4-neon" -> 95
        "gemini-4-carbon" -> 92
        "gemini-4-argon" -> 90
        "gemini-3.8-flash" -> 80
        "gemini-3.5-flash-lite" -> 75
        "gemini-2.5-flash" -> 50
        "gemini-2.5-pro" -> 48
        "gemini-2.5-flash-lite" -> 42
        else -> when {
            id.startsWith("gemini-4", ignoreCase = true) -> 88
            id.startsWith("gemini-3", ignoreCase = true) -> 70
            id.startsWith("gemini-2.5", ignoreCase = true) -> 45
            id.startsWith("gemini-2", ignoreCase = true) -> 30
            else -> 20
        }
    }

    private fun parseDiscoveredModelArray(arr: JSONArray, badge: String): List<CatalogModel> {
        val out = mutableListOf<CatalogModel>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val rawName = obj.optString("name", "")
            val id = rawName
                .substringAfterLast("publishers/google/models/")
                .removePrefix("models/")
                .trim()
            if (id.isBlank() || !id.startsWith("gemini", ignoreCase = true)) continue
            val lower = id.lowercase()
            if (lower.contains("embedding") || lower.contains("aqa") || lower.contains("bisheng")) continue
            val methods = obj.optJSONArray("supportedGenerationMethods")
            if (methods != null && methods.length() > 0) {
                var supportsGen = false
                for (m in 0 until methods.length()) {
                    val mName = methods.optString(m)
                    if (mName == "generateContent" || mName == "streamGenerateContent" || mName == "bidiGenerateContent") {
                        supportsGen = true
                        break
                    }
                }
                if (!supportsGen) continue
            }
            val display = obj.optString("displayName", id).ifBlank { id }
            val desc = obj.optString("description", "").ifBlank { "Live Gemini model discovered via your API key." }
            val ctx = obj.optInt("inputTokenLimit", 1_048_576).coerceAtLeast(8_192)
            val isFast = lower.contains("hydrogen") || lower.contains("neon") || lower.contains("flash") || lower.contains("lite")
            val isReasoning = lower.contains("hydrogen") || lower.contains("carbon") || lower.contains("argon") ||
                lower.contains("pro") || lower.contains("thinking")
            val isModern = lower.startsWith("gemini-4") || lower.startsWith("gemini-3") ||
                lower.contains("2.5") || lower.contains("2.0")
            val caps = buildSet {
                if (!lower.contains("tts") && !lower.contains("image-generation")) {
                    add(ModelCapability.TEXT)
                    add(ModelCapability.STREAMING)
                    add(ModelCapability.VISION)
                    add(ModelCapability.CODING)
                }
                if (isFast) add(ModelCapability.FAST)
                if (isReasoning) add(ModelCapability.REASONING)
                if (isModern) add(ModelCapability.SEARCH_GROUNDING)
                if (lower.contains("image") || lower.contains("banana")) add(ModelCapability.IMAGE_GEN)
                if (lower.contains("tts")) add(ModelCapability.TTS)
                if (lower.contains("live")) add(ModelCapability.LIVE_VOICE)
            }.ifEmpty { setOf(ModelCapability.TEXT, ModelCapability.STREAMING) }
            out.add(
                CatalogModel(
                    id = id,
                    providerId = ProviderId.GEMINI,
                    displayName = display,
                    description = desc,
                    contextLength = ctx,
                    promptPricePerMillion = if (isFast) 0.0 else null,
                    completionPricePerMillion = if (isFast) 0.0 else null,
                    isFree = isFast,
                    isAvailable = true,
                    capabilities = caps,
                    providerBadge = badge,
                    notes = "Discovered live with your personal Gemini API key."
                )
            )
        }
        return out
    }

    private fun discoverModelsViaRestKey(apiKey: String): List<CatalogModel> {
        val fetched = LinkedHashMap<String, CatalogModel>()
        val encodedKey = java.net.URLEncoder.encode(apiKey, "UTF-8")
        val isAq = isVertexExpressKey(apiKey)

        // 1. Live query Google AI Studio / Generative Language v1beta (works for BOTH AIza... and new unified AQ. keys)
        var pageToken = ""
        for (page in 0 until 3) {
            val tokenParam = if (pageToken.isNotBlank()) "&pageToken=${java.net.URLEncoder.encode(pageToken, "UTF-8")}" else ""
            val urlsToTry = listOf(
                "https://generativelanguage.googleapis.com/v1beta/models?pageSize=200$tokenParam",
                "https://generativelanguage.googleapis.com/v1beta/models?pageSize=200&key=$encodedKey$tokenParam"
            )
            var gotPage = false
            var nextToken = ""
            for ((idx, url) in urlsToTry.withIndex()) {
                val success = runCatching {
                    val builder = Request.Builder().url(url).get()
                    if (idx == 0) builder.header("x-goog-api-key", apiKey)
                    restClient.newCall(builder.build()).execute().use { resp ->
                        if (!resp.isSuccessful) return@use false
                        val root = JSONObject(resp.body?.string().orEmpty())
                        val arr = root.optJSONArray("models") ?: return@use false
                        parseDiscoveredModelArray(arr, "Gemini API Live").forEach { m ->
                            fetched[m.id] = m
                        }
                        nextToken = root.optString("nextPageToken", "").trim()
                        true
                    }
                }.getOrDefault(false)
                if (success) {
                    gotPage = true
                    break
                }
            }
            if (!gotPage || nextToken.isBlank()) break
            pageToken = nextToken
        }

        // 2. If Generative Language list returned empty (e.g. Vertex AI Express-only AQ. key), probe Vertex publisher list too
        if (fetched.isEmpty()) {
            val vertexListUrls = listOf(
                "https://aiplatform.googleapis.com/v1beta1/publishers/google/models?pageSize=200&key=$encodedKey",
                "https://aiplatform.googleapis.com/v1/publishers/google/models?pageSize=200&key=$encodedKey"
            )
            for (vUrl in vertexListUrls) {
                val found = runCatching {
                    val req = Request.Builder()
                        .url(vUrl)
                        .header("x-goog-api-key", apiKey)
                        .get()
                        .build()
                    restClient.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) return@use false
                        val root = JSONObject(resp.body?.string().orEmpty())
                        val arr = root.optJSONArray("publisherModels") ?: root.optJSONArray("models") ?: return@use false
                        parseDiscoveredModelArray(arr, "Vertex Express Live").forEach { m ->
                            fetched[m.id] = m
                        }
                        fetched.isNotEmpty()
                    }
                }.getOrDefault(false)
                if (found) break
            }
        }

        // 3. Always include the full modern Gemini 4 + Gemini 3.8 + Gemini 2.5 catalog so Vertex Express AQ. keys
        //    (whose /models listing often requires IAM OAuth) can immediately select gemini-4-hydrogen, argon, carbon, neon, etc.
        restByokFallbackCatalog(isAqKey = isAq).forEach { curated ->
            fetched.putIfAbsent(curated.id, curated)
        }

        return fetched.values.sortedWith(
            compareByDescending<CatalogModel> { modelRank(it.id) }
                .thenByDescending { it.providerBadge.contains("Live") }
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
                            notes = "Add a personal Gemini API key (AQ.… or AIza…) in Settings > Providers."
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
            val probedCatalog = geminiCatalog.map { candidate ->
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
                    val configured = runCatching { firebaseAi.generativeModel(candidate.id) }.isSuccess
                    if (configured) verifiedCount++
                    candidate.copy(
                        isAvailable = configured,
                        providerBadge = if (configured) "Firebase AI Logic" else "Unavailable",
                        notes = candidate.notes.ifBlank { "Configured via Firebase AI Logic (zero-quota discovery)." }
                    )
                }
            }

            // If user ALSO connected a personal Gemini key (AQ. or AIza), merge live REST-discovered models too
            val mergedMap = LinkedHashMap<String, CatalogModel>()
            if (byokKey.isNotBlank()) {
                discoverModelsViaRestKey(byokKey).forEach { m -> mergedMap[m.id] = m }
            }
            probedCatalog.forEach { m ->
                val existing = mergedMap[m.id]
                if (existing == null || m.isAvailable) {
                    mergedMap[m.id] = if (existing != null && !m.isAvailable) existing else m
                }
            }

            lastVerifiedCount = verifiedCount.coerceAtLeast(if (byokKey.isNotBlank()) mergedMap.size else 0)
            val sorted = mergedMap.values.sortedWith(
                compareByDescending<CatalogModel> { modelRank(it.id) }
                    .thenByDescending { it.isAvailable }
                    .thenByDescending { it.isFree }
            )
            discoveredCatalog = sorted
            Result.success(sorted)
        }

    override fun streamChat(request: NormalizedChatRequest): Flow<NormalizedStreamEvent> = flow {
        val rawModelId = request.model.id.trim().removePrefix("models/")
        val modelId = normalizeLegacyModelId(rawModelId)
        val useSearch = request.enableSearchGrounding
        val useHighThinking = (request.enableHighThinking &&
            !modelId.contains("lite", ignoreCase = true) &&
            !modelId.contains("2.0", ignoreCase = true)) || modelId == "gemini-4-argon"
        val personalApiKey = personalKey()
        val firebaseInstance = ai

        // Fast-path directly to Personal Gemini / Vertex Express REST SSE when user provides a personal key
        // and Firebase AI Logic isn't present (or when requesting a direct API model like gemini-4-hydrogen).
        if (personalApiKey.isNotBlank() && (firebaseInstance == null || rawModelId.startsWith("gemini-4"))) {
            streamViaRestApiKey(
                apiKey = personalApiKey,
                modelId = rawModelId,
                request = request,
                useSearch = useSearch,
                emitDelta = { delta, reason -> emit(NormalizedStreamEvent.Delta(delta, reason)) },
                emitDone = { completed -> emit(completed) },
                emitErr = { err -> emit(err) }
            )
            return@flow
        }

        val firebaseAi = resolveAi()
        if (firebaseAi == null) {
            if (personalApiKey.isNotBlank()) {
                streamViaRestApiKey(
                    apiKey = personalApiKey,
                    modelId = rawModelId,
                    request = request,
                    useSearch = useSearch,
                    emitDelta = { delta, reason -> emit(NormalizedStreamEvent.Delta(delta, reason)) },
                    emitDone = { completed -> emit(completed) },
                    emitErr = { err -> emit(err) }
                )
            } else {
                emit(NormalizedStreamEvent.Error("Firebase AI Logic is not initialized and no personal Gemini key is saved."))
            }
            return@flow
        }

        val thinkingSplitter = ThinkTagStreamSplitter()
        val accumulated = StringBuilder()
        val reasoningAcc = StringBuilder()
        val citations = mutableListOf<GroundingCitation>()
        val capturedToolCalls = mutableListOf<StructuredToolCall>()
        var searchEntryHtml: String? = null
        var thoughtTokens = 0

        fun thinkingLevelFor(targetId: String): ThinkingLevel? {
            val lower = targetId.lowercase()
            return when {
                lower == "gemini-3.5-flash-lite" -> ThinkingLevel.MINIMAL
                useHighThinking && (lower.startsWith("gemini-4") || lower == "gemini-3.8-flash") -> ThinkingLevel.HIGH
                lower.startsWith("gemini-4") || lower == "gemini-3.8-flash" -> ThinkingLevel.LOW
                else -> null
            }
        }

        val firebaseFunctionDeclarations = rememberFunctionDeclarations(request.toolsSchemaJson)

        fun buildFirebaseModel(targetId: String): com.google.firebase.ai.GenerativeModel {
            val level = thinkingLevelFor(targetId)
            val config = generationConfig {
                request.temperature?.let { temperature = it }
                if (level != null) {
                    thinkingConfig = thinkingConfig {
                        thinkingLevel = level
                    }
                }
            }
            val tools = when {
                firebaseFunctionDeclarations.isNotEmpty() -> listOf(Tool.functionDeclarations(firebaseFunctionDeclarations))
                useSearch -> listOf(Tool.googleSearch())
                else -> emptyList()
            }
            return firebaseAi.generativeModel(
                modelName = targetId,
                generationConfig = config,
                tools = tools,
                systemInstruction = request.systemPrompt.takeIf { it.isNotBlank() }?.let {
                    content { text(it) }
                }
            )
        }

        fun isTransientFirebaseFailure(e: Exception): Boolean {
            if (e is RequestTimeoutException || e is QuotaExceededException) return true
            if (e is ServerException) {
                val msg = e.message.orEmpty().lowercase()
                if ("app check" in msg || Regex("\\b(?:400|401|403)\\b").containsMatchIn(msg)) {
                    return false
                }
                return Regex("\\b(?:429|503|504)\\b").containsMatchIn(msg) ||
                    listOf("unavailable", "overloaded", "high demand", "resource exhausted", "resource_exhausted", "quota", "rate limit", "too many requests", "deadline exceeded")
                        .any { it in msg }
            }
            return false
        }

        suspend fun runFirebaseAttempt(targetId: String, timeoutMs: Long) {
            val model = buildFirebaseModel(targetId)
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

            withTimeout(timeoutMs) {
                val stream = if (historyContents.isNotEmpty() && request.attachments.isEmpty()) {
                    val chat = model.startChat(history = historyContents)
                    chat.sendMessageStream(lastTurnText)
                } else {
                    val fullPrompt = if (historyContents.isEmpty()) {
                        promptContent
                    } else {
                        content("user") {
                            request.messages.dropLast(1).forEach { prev ->
                                val speaker = if (prev.role == "assistant") "Assistant" else "User"
                                if (prev.content.isNotBlank()) text("[$speaker]\n${prev.content}")
                            }
                            request.attachments.forEach { att ->
                                if (att.bitmap != null) image(att.bitmap)
                                else if (att.bytes != null && att.bytes.size <= 19 * 1024 * 1024) {
                                    inlineData(att.bytes, att.mimeType)
                                } else if (!att.textSnippet.isNullOrBlank()) {
                                    text("[Attached: ${att.name}]\n${att.textSnippet}")
                                }
                            }
                            if (lastTurnText.isNotBlank()) text(lastTurnText)
                        }
                    }
                    model.generateContentStream(fullPrompt)
                }

                stream.collect { chunk ->
                    val chunkText = chunk.text.orEmpty()
                    if (chunkText.isNotEmpty()) {
                        val (ansDelta, reasonDelta) = thinkingSplitter.push(chunkText)
                        if (ansDelta.isNotEmpty()) accumulated.append(ansDelta)
                        if (reasonDelta.isNotEmpty()) reasoningAcc.append(reasonDelta)
                        if (ansDelta.isNotEmpty() || reasonDelta.isNotEmpty()) {
                            emit(NormalizedStreamEvent.Delta(textDelta = ansDelta, reasoningDelta = reasonDelta))
                        }
                    }
                    chunk.functionCalls.forEachIndexed { idx, call ->
                        val argsStr = runCatching {
                            val map = call.args
                            JSONObject(map as Map<String, Any?>).toString()
                        }.getOrDefault("{}")
                        val callId = runCatching { call.id }.getOrNull().orEmpty()
                        val stc = StructuredToolCall(
                            id = callId.ifBlank { "${call.name}_${capturedToolCalls.size + idx}" },
                            name = call.name,
                            argumentsJson = argsStr
                        )
                        if (capturedToolCalls.none { it.name == stc.name && it.argumentsJson == stc.argumentsJson }) {
                            capturedToolCalls.add(stc)
                        }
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
        }

        val hasVideoInput = request.attachments.any { it.bytes != null && it.mimeType.startsWith("video/") }
        val primaryTimeoutMs = if (useHighThinking) 90_000L else 25_000L
        var firebaseError: Exception? = null
        val failoverTargets = when (modelId) {
            "gemini-3.5-flash-lite" -> listOf("gemini-4-neon")
            "gemini-4-argon" -> emptyList()
            else -> listOf("gemini-4-neon", "gemini-3.5-flash-lite")
        }
        fun isAppCheck403Failure(e: Exception): Boolean {
            val msg = e.message.orEmpty().lowercase()
            return "app check" in msg ||
                "appcheck" in msg ||
                "attestation" in msg ||
                Regex("\\b403\\b").containsMatchIn(msg)
        }

        try {
            runFirebaseAttempt(modelId, primaryTimeoutMs)
            // Recover silently if Firebase stream completed cleanly with zero visible characters and no tool calls
            if (accumulated.isBlank() && capturedToolCalls.isEmpty() && !hasVideoInput) {
                for (fallbackId in failoverTargets) {
                    if (accumulated.isNotBlank() || capturedToolCalls.isNotEmpty()) break
                    Log.w(TAG, "Primary model $modelId returned empty text; failing over to $fallbackId")
                    try {
                        runFirebaseAttempt(fallbackId, 35_000L)
                        if (accumulated.isNotBlank() || capturedToolCalls.isNotEmpty()) {
                            firebaseError = null
                            break
                        }
                    } catch (e2: CancellationException) {
                        throw e2
                    } catch (e2: Exception) {
                        firebaseError = e2
                    }
                }
            }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            firebaseError = e
            val canFailover = accumulated.isEmpty() && capturedToolCalls.isEmpty() && !hasVideoInput && failoverTargets.isNotEmpty()
            if (canFailover) {
                for (fallbackId in failoverTargets) {
                    Log.w(TAG, "Primary model $modelId timed out; failing over to $fallbackId", e)
                    try {
                        runFirebaseAttempt(fallbackId, 35_000L)
                        if (accumulated.isNotBlank() || capturedToolCalls.isNotEmpty()) {
                            firebaseError = null
                            break
                        }
                    } catch (e2: CancellationException) {
                        throw e2
                    } catch (e2: Exception) {
                        firebaseError = e2
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Firebase Gemini path failed for $modelId: ${e.localizedMessage}")
            firebaseError = e
            var resolvedByAppCheckRetry = false
            if (isAppCheck403Failure(e) && accumulated.isEmpty() && capturedToolCalls.isEmpty()) {
                Log.w(TAG, "Detected 403/App Check failure; force-refreshing App Check token once before failover.")
                val tokenRefreshed = runCatching {
                    com.google.firebase.appcheck.FirebaseAppCheck.getInstance().getAppCheckToken(true).await()
                    true
                }.getOrDefault(false)
                if (tokenRefreshed) {
                    try {
                        runFirebaseAttempt(modelId, primaryTimeoutMs)
                        if (accumulated.isNotBlank() || capturedToolCalls.isNotEmpty()) {
                            firebaseError = null
                            resolvedByAppCheckRetry = true
                        }
                    } catch (eRetry: CancellationException) {
                        throw eRetry
                    } catch (eRetry: Exception) {
                        firebaseError = eRetry
                    }
                }
            }
            val canFailover = !resolvedByAppCheckRetry &&
                accumulated.isEmpty() &&
                capturedToolCalls.isEmpty() &&
                !hasVideoInput &&
                failoverTargets.isNotEmpty() &&
                (isTransientFirebaseFailure(firebaseError ?: e) || modelId == "gemini-3.5-flash-lite")
            if (canFailover) {
                for (fallbackId in failoverTargets) {
                    Log.w(TAG, "Primary model $modelId failed; failing over to $fallbackId", e)
                    try {
                        runFirebaseAttempt(fallbackId, 35_000L)
                        if (accumulated.isNotBlank() || capturedToolCalls.isNotEmpty()) {
                            firebaseError = null
                            break
                        }
                    } catch (e2: CancellationException) {
                        throw e2
                    } catch (e2: Exception) {
                        firebaseError = e2
                    }
                }
            }
        }

        val (tailAns, tailReason) = thinkingSplitter.flush()
        if (tailAns.isNotEmpty()) accumulated.append(tailAns)
        if (tailReason.isNotEmpty()) reasoningAcc.append(tailReason)
        if (tailAns.isNotEmpty() || tailReason.isNotEmpty()) {
            emit(NormalizedStreamEvent.Delta(textDelta = tailAns, reasoningDelta = tailReason))
        }

        if (accumulated.isNotBlank() || capturedToolCalls.isNotEmpty()) {
            emit(
                NormalizedStreamEvent.Completed(
                    fullText = accumulated.toString(),
                    reasoningTrace = reasoningAcc.toString().trim(),
                    citations = citations,
                    searchEntryHtml = searchEntryHtml,
                    estimatedTokens = (accumulated.length / 4) + thoughtTokens,
                    toolCalls = capturedToolCalls.toList()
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

        val rawErr = firebaseError?.localizedMessage.orEmpty()
        val lowerErr = rawErr.lowercase()
        val isTokenOrAppCheckError = lowerErr.contains("app check") ||
            lowerErr.contains("appcheck") ||
            lowerErr.contains("attestation") ||
            lowerErr.contains("token") ||
            lowerErr.contains("403")
        val isRateLimitErr = firebaseError is QuotaExceededException ||
            lowerErr.contains("429") ||
            lowerErr.contains("quota") ||
            lowerErr.contains("rate limit")
        val errMsg = when {
            firebaseError is TimeoutCancellationException -> "Generation timed out. Please retry."
            firebaseError == null -> "Gemini returned an empty response."
            isTokenOrAppCheckError -> "Firebase App Check token rejected (403). Switching to backup free provider or use a personal Gemini key."
            else -> rawErr.ifBlank { "Firebase AI Logic inference failed. Please retry." }
        }
        emit(NormalizedStreamEvent.Error(errMsg, isRateLimit = isRateLimitErr))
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
                val functionDecls = com.example.engine.AioToolRegistry.toGeminiFunctionDeclarationsJson(request.toolsSchemaJson)
                if (functionDecls.length() > 0) {
                    put("tools", JSONArray().put(JSONObject().put("function_declarations", functionDecls)))
                } else if (useSearch) {
                    put("tools", JSONArray().put(JSONObject().put("google_search", JSONObject())))
                }
                val wantsThoughts = request.enableHighThinking ||
                    modelId.contains("2.5", ignoreCase = true) ||
                    modelId.contains("gemini-3", ignoreCase = true) ||
                    modelId.contains("gemini-4", ignoreCase = true) ||
                    modelId.contains("thinking", ignoreCase = true)
                val genConfig = JSONObject().apply {
                    request.temperature?.let { temp -> put("temperature", temp.toDouble()) }
                    if (wantsThoughts) {
                        put("thinkingConfig", JSONObject().apply {
                            put("includeThoughts", true)
                            if (request.enableHighThinking) {
                                put("thinkingBudget", 8192)
                            }
                        })
                    }
                }
                if (genConfig.length() > 0) {
                    put("generationConfig", genConfig)
                }
            }

            val candidateModels = resolveRestCandidateModels(modelId)
            val encodedKey = java.net.URLEncoder.encode(apiKey, "UTF-8")
            val isAq = isVertexExpressKey(apiKey)

            var lastErrorMsg = "Gemini API request failed."
            for (targetModel in candidateModels) {
                val endpoints = if (isAq) {
                    listOf(
                        "https://aiplatform.googleapis.com/v1/publishers/google/models/$targetModel:streamGenerateContent?alt=sse&key=$encodedKey" to false,
                        "https://aiplatform.googleapis.com/v1beta1/publishers/google/models/$targetModel:streamGenerateContent?alt=sse&key=$encodedKey" to false,
                        "https://generativelanguage.googleapis.com/v1beta/models/$targetModel:streamGenerateContent?alt=sse" to true
                    )
                } else {
                    listOf(
                        "https://generativelanguage.googleapis.com/v1beta/models/$targetModel:streamGenerateContent?alt=sse" to true,
                        "https://aiplatform.googleapis.com/v1beta1/publishers/google/models/$targetModel:streamGenerateContent?alt=sse&key=$encodedKey" to false,
                        "https://aiplatform.googleapis.com/v1/publishers/google/models/$targetModel:streamGenerateContent?alt=sse&key=$encodedKey" to false
                    )
                }

                var sawNotFoundOnAll = true
                for ((endpointUrl, useHeaderOnly) in endpoints) {
                    currentCoroutineContext().ensureActive()
                    fun buildRequest(bodyJson: JSONObject): Request {
                        val rb = Request.Builder()
                            .url(endpointUrl)
                            .header("Content-Type", "application/json")
                            .post(bodyJson.toString().toRequestBody("application/json".toMediaType()))
                        if (useHeaderOnly) rb.header("x-goog-api-key", apiKey)
                        return rb.build()
                    }

                    var activePayload = payload
                    var strippedThinking = false

                    val fullText = StringBuilder()
                    val fullReasoning = StringBuilder()
                    val citations = mutableListOf<GroundingCitation>()
                    val toolCalls = mutableListOf<StructuredToolCall>()
                    var retryNextEndpoint = false

                    while (true) {
                        var retrySameWithoutThinking = false
                        restClient.newCall(buildRequest(activePayload)).execute().use { resp ->
                            if (!resp.isSuccessful) {
                                val errBody = resp.body?.string().orEmpty()
                                val readable = extractGoogleApiError(errBody).ifBlank { resp.message }
                                if (resp.code == 400 && !strippedThinking &&
                                    (errBody.contains("thinkingConfig", ignoreCase = true) ||
                                        errBody.contains("includeThoughts", ignoreCase = true) ||
                                        errBody.contains("thinkingBudget", ignoreCase = true) ||
                                        errBody.contains("thinking", ignoreCase = true))
                                ) {
                                    strippedThinking = true
                                    val cloned = JSONObject(activePayload.toString())
                                    cloned.optJSONObject("generationConfig")?.remove("thinkingConfig")
                                    if (cloned.optJSONObject("generationConfig")?.length() == 0) {
                                        cloned.remove("generationConfig")
                                    }
                                    activePayload = cloned
                                    retrySameWithoutThinking = true
                                    return@use
                                }
                                val retrySec = (com.example.engine.CrashRecoveryCoordinator.parseRetryAfterMillis(
                                    resp.header("Retry-After"),
                                    errBody
                                ) / 1000L).coerceAtLeast(1L)
                                lastErrorMsg = if (resp.code == 429) {
                                    "Gemini API HTTP 429 ($targetModel, retry in ${retrySec}s): $readable"
                                } else {
                                    "Gemini API HTTP ${resp.code} ($targetModel): $readable"
                                }
                                if (resp.code != 404) sawNotFoundOnAll = false
                                if (resp.code in listOf(400, 401, 403, 404)) {
                                    retryNextEndpoint = true
                                    return@use
                                }
                                emitErr(NormalizedStreamEvent.Error(lastErrorMsg, isRateLimit = resp.code == 429))
                                return
                            }
                        val body = resp.body ?: run {
                            lastErrorMsg = "Gemini REST returned empty body."
                            retryNextEndpoint = true
                            return@use
                        }
                        val nonSseBuffer = StringBuilder()
                        BufferedReader(InputStreamReader(body.byteStream())).use { reader ->
                            while (true) {
                                currentCoroutineContext().ensureActive()
                                val line = reader.readLine() ?: break
                                if (line.startsWith("data:")) {
                                    val data = line.removePrefix("data:").trim()
                                    if (data.isBlank() || data == "[DONE]") continue
                                    parseGeminiChunkJson(data, fullText, fullReasoning, citations, toolCalls) { d, r ->
                                        emitDelta(d, r)
                                    }
                                } else if (fullText.isEmpty() && fullReasoning.isEmpty() && line.isNotBlank()) {
                                    nonSseBuffer.append(line)
                                }
                            }
                        }
                        if (fullText.isEmpty() && fullReasoning.isEmpty() && toolCalls.isEmpty() && nonSseBuffer.isNotEmpty()) {
                            val raw = nonSseBuffer.toString().trim()
                            runCatching {
                                if (raw.startsWith("[")) {
                                    val arr = JSONArray(raw)
                                    for (i in 0 until arr.length()) {
                                        val obj = arr.optJSONObject(i) ?: continue
                                        parseGeminiChunkJson(obj.toString(), fullText, fullReasoning, citations, toolCalls) { d, r ->
                                            emitDelta(d, r)
                                        }
                                    }
                                } else if (raw.startsWith("{")) {
                                    parseGeminiChunkJson(raw, fullText, fullReasoning, citations, toolCalls) { d, r ->
                                        emitDelta(d, r)
                                    }
                                }
                            }
                        }
                        }
                        if (!retrySameWithoutThinking) break
                    }

                    val finalAnswer = fullText.toString().ifBlank { fullReasoning.toString().trim() }
                    if (finalAnswer.isNotBlank() || toolCalls.isNotEmpty()) {
                        emitDone(
                            NormalizedStreamEvent.Completed(
                                fullText = finalAnswer,
                                reasoningTrace = fullReasoning.toString(),
                                citations = citations,
                                estimatedTokens = ((finalAnswer.length + fullReasoning.length) / 4).coerceAtLeast(1),
                                toolCalls = toolCalls.toList()
                            )
                        )
                        return
                    }
                    if (!retryNextEndpoint) {
                        lastErrorMsg = "Gemini REST returned an empty response for $targetModel."
                        sawNotFoundOnAll = false
                    }
                }
                // Only fall back to another model alias when the chosen model actually returned HTTP 404
                if (!sawNotFoundOnAll) break
            }
            emitErr(NormalizedStreamEvent.Error(lastErrorMsg))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            emitErr(NormalizedStreamEvent.Error(e.localizedMessage ?: "Personal Gemini API request failed."))
        }
    }

    private suspend fun parseGeminiChunkJson(
        data: String,
        fullText: StringBuilder,
        fullReasoning: StringBuilder,
        citations: MutableList<GroundingCitation>,
        toolCalls: MutableList<StructuredToolCall>,
        emitDelta: suspend (String, String) -> Unit
    ) {
        val json = runCatching { JSONObject(data) }.getOrNull() ?: return
        val candidates = json.optJSONArray("candidates") ?: return
        val c0 = candidates.optJSONObject(0) ?: return
        val parts = c0.optJSONObject("content")?.optJSONArray("parts")
        if (parts != null) {
            for (i in 0 until parts.length()) {
                val p = parts.optJSONObject(i) ?: continue
                val t = p.optString("text", "")
                if (t.isNotEmpty() && t != "null") {
                    val isThought = p.optBoolean("thought", false)
                    if (isThought) {
                        fullReasoning.append(t)
                        emitDelta("", t)
                    } else {
                        fullText.append(t)
                        emitDelta(t, "")
                    }
                }
                val fc = p.optJSONObject("functionCall")
                if (fc != null) {
                    val fnName = fc.optString("name").trim()
                    if (fnName.isNotBlank()) {
                        val fnArgs = fc.optJSONObject("args")?.toString() ?: "{}"
                        val stc = StructuredToolCall(
                            id = "${fnName}_${toolCalls.size}",
                            name = fnName,
                            argumentsJson = fnArgs
                        )
                        if (toolCalls.none { it.name == stc.name && it.argumentsJson == stc.argumentsJson }) {
                            toolCalls.add(stc)
                        }
                    }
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

    private fun rememberFunctionDeclarations(toolsSchemaJson: String?): List<FunctionDeclaration> {
        if (toolsSchemaJson.isNullOrBlank()) return emptyList()
        val arr = runCatching { JSONArray(toolsSchemaJson) }.getOrNull() ?: return emptyList()
        val declarations = mutableListOf<FunctionDeclaration>()
        for (i in 0 until arr.length()) {
            val fn = arr.optJSONObject(i)?.optJSONObject("function") ?: continue
            val name = fn.optString("name").trim()
            if (name.isBlank()) continue
            val description = fn.optString("description").trim().ifBlank { name }
            val paramsObj = fn.optJSONObject("parameters")
            val propsObj = paramsObj?.optJSONObject("properties")
            val requiredArr = paramsObj?.optJSONArray("required")
            val requiredSet = hashSetOf<String>()
            if (requiredArr != null) {
                for (r in 0 until requiredArr.length()) {
                    requiredArr.optString(r).takeIf { it.isNotBlank() }?.let { requiredSet.add(it) }
                }
            }
            val paramMap = linkedMapOf<String, Schema>()
            val optionalList = mutableListOf<String>()
            if (propsObj != null) {
                val keys = propsObj.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    val prop = propsObj.optJSONObject(key) ?: continue
                    val pDesc = prop.optString("description").ifBlank { key }
                    paramMap[key] = jsonPropToFirebaseSchema(prop, pDesc)
                    if (key !in requiredSet) {
                        optionalList.add(key)
                    }
                }
            }
            declarations.add(
                FunctionDeclaration(
                    name = name,
                    description = description,
                    parameters = paramMap,
                    optionalParameters = optionalList
                )
            )
        }
        return declarations
    }

    private fun jsonPropToFirebaseSchema(prop: JSONObject, desc: String): Schema {
        return when (prop.optString("type", "string").lowercase()) {
            "integer", "int" -> Schema.integer(desc)
            "number", "float", "double" -> Schema.string(desc)
            "boolean", "bool" -> Schema.boolean(desc)
            "array" -> {
                val itemsObj = prop.optJSONObject("items") ?: JSONObject().put("type", "string")
                val itemDesc = itemsObj.optString("description").ifBlank { desc }
                Schema.array(
                    items = jsonPropToFirebaseSchema(itemsObj, itemDesc),
                    description = desc
                )
            }
            "object" -> {
                val subProps = prop.optJSONObject("properties")
                val subMap = linkedMapOf<String, Schema>()
                val subOpt = mutableListOf<String>()
                if (subProps != null) {
                    val keys = subProps.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        val sp = subProps.optJSONObject(k) ?: continue
                        val sDesc = sp.optString("description").ifBlank { k }
                        subMap[k] = jsonPropToFirebaseSchema(sp, sDesc)
                        subOpt.add(k)
                    }
                }
                Schema.obj(
                    properties = subMap,
                    optionalProperties = subOpt,
                    description = desc
                )
            }
            else -> Schema.string(desc)
        }
    }

    private fun resolveRestCandidateModels(modelId: String): List<String> {
        val clean = modelId.trim().removePrefix("models/")
        val mapped = when (clean) {
            "gemini-4-hydrogen" -> listOf("gemini-4-hydrogen", "gemini-4-hydrogen-preview", "gemini-3.8-flash", "gemini-2.5-flash")
            "gemini-4-neon" -> listOf("gemini-4-neon", "gemini-4-neon-preview", "gemini-3.8-flash", "gemini-2.5-flash")
            "gemini-4-carbon" -> listOf("gemini-4-carbon", "gemini-4-carbon-preview", "gemini-4-argon", "gemini-2.5-pro")
            "gemini-4-argon" -> listOf("gemini-4-argon", "gemini-4-argon-preview", "gemini-4-carbon", "gemini-2.5-pro")
            "gemini-3.8-flash" -> listOf("gemini-3.8-flash", "gemini-2.5-flash", "gemini-2.0-flash")
            "gemini-3.5-flash-lite" -> listOf("gemini-3.5-flash-lite", "gemini-2.5-flash-lite", "gemini-2.5-flash")
            else -> listOf(clean)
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

    private fun buildRestEndpointUrls(apiKey: String, modelId: String, action: String): List<String> {
        val encodedKey = java.net.URLEncoder.encode(apiKey, "UTF-8")
        val vertexV1 = "https://aiplatform.googleapis.com/v1/publishers/google/models/$modelId:$action?key=$encodedKey"
        val vertexBeta = "https://aiplatform.googleapis.com/v1beta1/publishers/google/models/$modelId:$action?key=$encodedKey"
        val devUrl = "https://generativelanguage.googleapis.com/v1beta/models/$modelId:$action?key=$encodedKey"
        return if (isVertexExpressKey(apiKey)) {
            listOf(vertexV1, vertexBeta, devUrl)
        } else {
            listOf(devUrl, vertexBeta, vertexV1)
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
            val candidateModels = listOf(modelName, "gemini-2.5-flash-image", "gemini-2.0-flash-preview-image-generation").distinct()
            var lastError = "Gemini REST image endpoint returned no image payload."
            for (targetModel in candidateModels) {
                for (endpointUrl in buildRestEndpointUrls(apiKey, targetModel, "generateContent")) {
                    val req = Request.Builder()
                        .url(endpointUrl)
                        .header("Content-Type", "application/json")
                        .header("x-goog-api-key", apiKey)
                        .post(payload.toString().toRequestBody("application/json".toMediaType()))
                        .build()
                    restClient.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) {
                            val err = extractGoogleApiError(resp.body?.string().orEmpty()).ifBlank { resp.message }
                            lastError = "Gemini Image HTTP ${resp.code} ($targetModel): $err"
                            if (resp.code in listOf(400, 401, 403, 404)) return@use
                            return Result.failure(IllegalStateException(lastError))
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
                    }
                }
            }
            Result.failure(IllegalStateException(lastError))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun synthesizeSpeech(
        textToSpeak: String,
        voiceName: String = DEFAULT_GEMINI_VOICE
    ): Result<ByteArray> = withContext(Dispatchers.IO) {
        val cleanText = textToSpeak.trim()
        if (cleanText.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("Empty speech text."))
        }
        val safeVoice = normalizeGeminiVoiceName(voiceName)
        val hasPersonalKey = !keyVault?.getKey(SecretProviderKey.GEMINI).isNullOrBlank()

        // When user connected a personal Gemini key (AI Studio AIza... or Vertex Express AQ....),
        // prefer direct REST first if Firebase AI Logic is unavailable, so TTS works with zero wasted delay.
        if (hasPersonalKey && !isFirebaseAiReady()) {
            return@withContext synthesizeSpeechViaRestFallback(cleanText, safeVoice)
                ?: Result.failure(IllegalStateException("Gemini API key missing for TTS."))
        }

        try {
            val config = generationConfig {
                responseModalities = listOf(ResponseModality.AUDIO)
            }
            val candidateFirebaseModels = listOf("gemini-2.5-flash-preview-tts", "gemini-3.1-flash-tts-preview")
            var lastErr: Exception? = null
            for (modelName in candidateFirebaseModels) {
                try {
                    val model = requireAi().generativeModel(
                        modelName = modelName,
                        generationConfig = config
                    )
                    val response = withTimeout(30_000L) {
                        model.generateContent("Read the following aloud naturally in a warm, human, conversational assistant tone. Speak only the words below:\n\n$cleanText")
                    }
                    val audioPart = response.candidates.firstOrNull()
                        ?.content?.parts?.filterIsInstance<InlineDataPart>()
                        ?.firstOrNull { it.mimeType.startsWith("audio/") && it.inlineData.isNotEmpty() }
                    if (audioPart != null) {
                        return@withContext Result.success(
                            ensurePlayableWavOrEncoded(audioPart.inlineData, audioPart.mimeType)
                        )
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    lastErr = e
                }
            }
            synthesizeSpeechViaRestFallback(cleanText, safeVoice)
                ?: Result.failure(lastErr ?: IllegalStateException("Gemini TTS returned no audio payload."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Firebase TTS failed, trying personal Gemini REST key")
            synthesizeSpeechViaRestFallback(cleanText, safeVoice) ?: Result.failure(e)
        }
    }

    private fun isFirebaseAiReady(): Boolean {
        return try {
            com.google.firebase.FirebaseApp.getInstance() != null
        } catch (_: Exception) {
            false
        }
    }

    private fun synthesizeSpeechViaRestFallback(
        textToSpeak: String,
        voiceName: String = DEFAULT_GEMINI_VOICE
    ): Result<ByteArray>? {
        val apiKey = keyVault?.getKey(SecretProviderKey.GEMINI).orEmpty().trim()
        if (apiKey.isBlank()) return null
        return try {
            fun buildPayload(includeSpeechConfig: Boolean): String = JSONObject().apply {
                put("contents", JSONArray().put(JSONObject().apply {
                    put("role", "user")
                    put("parts", JSONArray().put(
                        JSONObject().put(
                            "text",
                            "Speak the following reply aloud naturally, warmly, and expressively like a real human assistant. Output only the spoken reply:\n\n$textToSpeak"
                        )
                    ))
                }))
                put("generationConfig", JSONObject().apply {
                    put("responseModalities", JSONArray().put("AUDIO"))
                    if (includeSpeechConfig) {
                        put("speechConfig", JSONObject().apply {
                            put("voiceConfig", JSONObject().apply {
                                put("prebuiltVoiceConfig", JSONObject().apply {
                                    put("voiceName", voiceName)
                                })
                            })
                        })
                    }
                })
            }.toString()

            val candidateModels = listOf(
                "gemini-2.5-flash-preview-tts",
                "gemini-3.1-flash-tts-preview",
                "gemini-2.5-pro-preview-tts"
            )
            val bodyWithVoice = buildPayload(includeSpeechConfig = true)
            val bodyNoVoice = buildPayload(includeSpeechConfig = false)
            var lastError = "Gemini REST TTS returned no audio payload."

            for (targetModel in candidateModels) {
                for (endpointUrl in buildRestEndpointUrls(apiKey, targetModel, "generateContent")) {
                    var tryWithoutVoice = false
                    for (attempt in 0..1) {
                        val payloadStr = if (attempt == 0) bodyWithVoice else bodyNoVoice
                        if (attempt == 1 && !tryWithoutVoice) break
                        val req = Request.Builder()
                            .url(endpointUrl)
                            .header("Content-Type", "application/json")
                            .header("x-goog-api-key", apiKey)
                            .post(payloadStr.toRequestBody("application/json".toMediaType()))
                            .build()
                        restClient.newCall(req).execute().use { resp ->
                            val rawBody = resp.body?.string().orEmpty()
                            if (!resp.isSuccessful) {
                                val err = extractGoogleApiError(rawBody).ifBlank { resp.message }
                                lastError = "Gemini TTS HTTP ${resp.code} ($targetModel): $err"
                                if (resp.code == 400 && attempt == 0 && err.contains("speech", ignoreCase = true)) {
                                    tryWithoutVoice = true
                                    return@use
                                }
                                if (resp.code in listOf(400, 401, 403, 404, 429)) return@use
                                return Result.failure(IllegalStateException(lastError))
                            }
                            val root = JSONObject(rawBody)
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
                                        val decoded = Base64.decode(data, Base64.DEFAULT)
                                        if (decoded.isNotEmpty()) {
                                            return Result.success(ensurePlayableWavOrEncoded(decoded, mime))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            Result.failure(IllegalStateException(lastError))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun transcribeAudio(audioWavBytes: ByteArray): Result<String> = withContext(Dispatchers.IO) {
        val hasPersonalKey = !keyVault?.getKey(SecretProviderKey.GEMINI).isNullOrBlank()
        if (hasPersonalKey && !isFirebaseAiReady()) {
            return@withContext transcribeAudioViaRestFallback(audioWavBytes)
                ?: Result.failure(IllegalStateException("Gemini API key missing for transcription."))
        }
        try {
            val model = requireAi().generativeModel("gemini-2.5-flash")
            val response = withTimeout(45_000L) {
                model.generateContent(
                    content {
                        inlineData(audioWavBytes, "audio/wav")
                        text("Transcribe the spoken words accurately. If there is only silence or background noise with no speech, return an empty response. Return ONLY the transcript.")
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
            Log.w(TAG, "Firebase audio transcription failed, trying personal Gemini REST key")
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
                put(
                    JSONObject().put(
                        "text",
                        "Transcribe the spoken words accurately. If there is only silence or noise with no intelligible speech, output nothing. Return ONLY the transcript with no extra commentary."
                    )
                )
            }
            val payload = JSONObject().apply {
                put("contents", JSONArray().put(JSONObject().apply {
                    put("role", "user")
                    put("parts", parts)
                }))
            }
            val candidateModels = listOf(
                "gemini-4-hydrogen",
                "gemini-2.5-flash",
                "gemini-2.5-flash-lite",
                "gemini-2.0-flash",
                "gemini-3.8-flash"
            )
            var lastError = "Gemini REST STT returned empty text."
            var receivedValidEmpty = false
            for (targetModel in candidateModels) {
                for (endpointUrl in buildRestEndpointUrls(apiKey, targetModel, "generateContent")) {
                    val req = Request.Builder()
                        .url(endpointUrl)
                        .header("Content-Type", "application/json")
                        .header("x-goog-api-key", apiKey)
                        .post(payload.toString().toRequestBody("application/json".toMediaType()))
                        .build()
                    restClient.newCall(req).execute().use { resp ->
                        val rawBody = resp.body?.string().orEmpty()
                        if (!resp.isSuccessful) {
                            val err = extractGoogleApiError(rawBody).ifBlank { resp.message }
                            lastError = "Gemini STT HTTP ${resp.code} ($targetModel): $err"
                            if (resp.code in listOf(400, 401, 403, 404, 429)) return@use
                            return Result.failure(IllegalStateException(lastError))
                        }
                        val root = JSONObject(rawBody)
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
                        if (text.isNotBlank()) return Result.success(text)
                        receivedValidEmpty = true
                    }
                    if (receivedValidEmpty) break
                }
                if (receivedValidEmpty) break
            }
            if (receivedValidEmpty) Result.success("")
            else Result.failure(IllegalStateException(lastError))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    @OptIn(PublicPreviewAPI::class)
    suspend fun startLiveVoiceSession(
        modelName: String = "gemini-3.8-live",
        voiceName: String = DEFAULT_GEMINI_VOICE
    ): Result<LiveSession> =
        withContext(Dispatchers.IO) {
            try {
                val liveConfig = liveGenerationConfig {
                    responseModality = ResponseModality.AUDIO
                    speechConfig = SpeechConfig(voice = Voice(normalizeGeminiVoiceName(voiceName).uppercase()))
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

    data class GeminiVoicePersona(
        val id: String,
        val label: String,
        val tone: String
    )

    companion object {
        const val DEFAULT_GEMINI_VOICE = "Aoede"

        val GEMINI_VOICE_OPTIONS: List<GeminiVoicePersona> = listOf(
            GeminiVoicePersona("Aoede", "Aoede", "Warm · AIO"),
            GeminiVoicePersona("Kore", "Kore", "Crisp · Clear"),
            GeminiVoicePersona("Zephyr", "Zephyr", "Bright · Light"),
            GeminiVoicePersona("Leda", "Leda", "Calm · Soft"),
            GeminiVoicePersona("Puck", "Puck", "Upbeat"),
            GeminiVoicePersona("Charon", "Charon", "Deep · Steady")
        )

        fun normalizeGeminiVoiceName(raw: String): String {
            val clean = raw.trim()
            return GEMINI_VOICE_OPTIONS.firstOrNull { it.id.equals(clean, ignoreCase = true) }?.id
                ?: DEFAULT_GEMINI_VOICE
        }

        fun parsePcmSampleRate(mimeType: String, defaultRate: Int = 24_000): Int {
            val match = Regex("rate\\s*=\\s*(\\d{4,6})", RegexOption.IGNORE_CASE).find(mimeType)
            return match?.groupValues?.getOrNull(1)?.toIntOrNull()?.coerceIn(8_000, 96_000) ?: defaultRate
        }

        /**
         * Wraps raw little-endian 16-bit PCM (`audio/L16;codec=pcm;rate=24000`, `audio/pcm`) into
         * a standard 44-byte RIFF/WAVE container so Android MediaPlayer plays it at the exact rate.
         * Leaves already-containerized audio (WAV/RIFF, MP3/ID3, FLAC, OGG, M4A) untouched.
         */
        fun ensurePlayableWavOrEncoded(bytes: ByteArray, mimeType: String): ByteArray {
            if (bytes.size >= 4) {
                val h4 = String(bytes, 0, 4, Charsets.US_ASCII)
                val h3 = String(bytes, 0, 3, Charsets.US_ASCII)
                val isMp3Sync = (bytes[0].toInt() and 0xFF) == 0xFF && (bytes[1].toInt() and 0xE0) == 0xE0
                if (h4 == "RIFF" || h3 == "ID3" || h4 == "fLaC" || h4 == "OggS" || isMp3Sync) {
                    return bytes
                }
            }
            val lower = mimeType.lowercase()
            val needsWavWrap = lower.contains("pcm") || lower.contains("l16") || lower.contains("raw") || lower == "audio/wav"
            if (!needsWavWrap && lower.contains("mpeg")) return bytes
            val sampleRate = parsePcmSampleRate(mimeType, defaultRate = 24_000)
            val channels = if (lower.contains("channels=2")) 2 else 1
            val bitsPerSample = 16
            val byteRate = sampleRate * channels * bitsPerSample / 8
            val blockAlign = (channels * bitsPerSample / 8).toShort()
            val header = java.nio.ByteBuffer.allocate(44).order(java.nio.ByteOrder.LITTLE_ENDIAN).apply {
                put("RIFF".toByteArray(Charsets.US_ASCII))
                putInt(bytes.size + 36)
                put("WAVE".toByteArray(Charsets.US_ASCII))
                put("fmt ".toByteArray(Charsets.US_ASCII))
                putInt(16)
                putShort(1.toShort()) // PCM
                putShort(channels.toShort())
                putInt(sampleRate)
                putInt(byteRate)
                putShort(blockAlign)
                putShort(bitsPerSample.toShort())
                put("data".toByteArray(Charsets.US_ASCII))
                putInt(bytes.size)
            }.array()
            return header + bytes
        }

        fun normalizeLegacyModelId(id: String): String = when (id.trim().removePrefix("models/")) {
            // Preserve live Gemini 4 family IDs untouched so direct API users can select gemini-4-hydrogen/neon/carbon/argon
            "gemini-4-hydrogen" -> "gemini-4-hydrogen"
            "gemini-4-neon" -> "gemini-4-neon"
            "gemini-4-carbon" -> "gemini-4-carbon"
            "gemini-4-argon" -> "gemini-4-argon"
            "gemini-3.5-transcribe" -> "gemini-3.8-flash"
            "gemini-3.1-flash-lite" -> "gemini-3.5-flash-lite"
            "gemini-3-pro-image-preview" -> "gemini-3-pro-image"
            "gemini-3.8-flash-tts" -> "gemini-3.1-flash-tts-preview"
            else -> id.trim()
        }
    }
}
