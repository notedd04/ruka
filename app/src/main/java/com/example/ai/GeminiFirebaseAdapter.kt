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
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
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
import java.io.IOException
import java.io.InputStreamReader
import java.io.InterruptedIOException
import java.net.SocketTimeoutException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

private const val TAG = "GeminiFirebaseAdapter"

private class StreamIdleTimeoutException(
    val phase: String,
    val timeoutMs: Long
) : Exception("$phase timed out after ${(timeoutMs / 1000L).coerceAtLeast(1L)}s")

class GeminiFirebaseAdapter(
    private val keyVault: EncryptedKeyVault? = null,
    private val baseClient: OkHttpClient? = null,
    private val apiKeyOverride: (() -> String)? = null
) : ProviderAdapter {

    override val providerId: ProviderId = ProviderId.GEMINI

    @Volatile
    private var discoveredCatalog: List<CatalogModel>? = null

    @Volatile
    private var lastVerifiedCount: Int = 0

    @Volatile
    private var lastAppCheckActive: Boolean = false

    fun invalidateCatalogCache() {
        discoveredCatalog = null
        lastVerifiedCount = 0
    }

    private fun resolveAi(): com.google.firebase.ai.FirebaseAI? = runCatching {
        com.google.firebase.FirebaseApp.getInstance()
        Firebase.ai(backend = GenerativeBackend.googleAI())
    }.getOrNull()

    private val ai: com.google.firebase.ai.FirebaseAI?
        get() = resolveAi()

    private fun requireAi(): com.google.firebase.ai.FirebaseAI {
        return ai ?: throw IllegalStateException("Firebase AI Logic is not initialized for this build.")
    }

    private fun personalKey(): String {
        if (apiKeyOverride != null) return apiKeyOverride.invoke().trim()
        return keyVault?.getKey(SecretProviderKey.GEMINI).orEmpty().trim()
    }

    fun accountKeyHash(): String = ProviderTelemetryUtils.hashAccountKey(personalKey().ifBlank { "firebase" })

    private fun isVertexExpressKey(key: String): Boolean = key.startsWith("AQ.", ignoreCase = false)

    private val restClient: OkHttpClient by lazy {
        (baseClient?.newBuilder() ?: OkHttpClient.Builder())
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(90, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    private val geminiCatalog = listOf(
        CatalogModel(
            id = "gemini-4-helium",
            providerId = ProviderId.GEMINI,
            displayName = "Gemini 4 Helium",
            description = "Next-gen Gemini 4 model — high-speed multimodal reasoning, coding, creative media, and 1M context.",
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
            notes = "Discovered dynamically when available on your Gemini account or API key."
        ),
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
            id = "gemini-2.5-flash",
            providerId = ProviderId.GEMINI,
            displayName = "Gemini 2.5 Flash",
            description = "Stable production multimodal model across Firebase AI Logic and Google AI Studio.",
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
                ModelCapability.REASONING,
                ModelCapability.FAST
            ),
            providerBadge = "Firebase AI",
            notes = "Reliable verified Firebase AI Logic model."
        ),
        CatalogModel(
            id = "gemini-2.5-pro",
            providerId = ProviderId.GEMINI,
            displayName = "Gemini 2.5 Pro",
            description = "High-precision reasoning and coding model for complex projects.",
            contextLength = 1_000_000,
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
            providerBadge = "Firebase AI",
            notes = "Deep reasoning & coding via Firebase AI Logic or Google AI Studio."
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
        val availableCount = if (!isConfigured) {
            0
        } else {
            activeCatalog.count { it.isAvailable }.coerceAtLeast(if (hasByok) restByokFallbackCatalog().size else 0)
        }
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
        return geminiCatalog.filter {
            ModelCapability.TEXT in it.capabilities
        }.map { model ->
            model.copy(
                isAvailable = true,
                providerBadge = if (model.id.startsWith("gemini-4")) "Gemini 4 · $badge" else badge,
                notes = "Served directly with your saved Gemini API key."
            )
        }.distinctBy { it.id }
    }

    private fun modelRank(id: String): Int = when (id.lowercase()) {
        "gemini-4-helium" -> 102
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
            val isFast = lower.contains("helium") || lower.contains("hydrogen") || lower.contains("neon") || lower.contains("flash") || lower.contains("lite")
            val isReasoning = lower.contains("helium") || lower.contains("hydrogen") || lower.contains("carbon") || lower.contains("argon") ||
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

        // 3. Fall back to Vertex Express catalog ONLY for AQ. keys whose listing endpoint requires IAM OAuth.
        if (fetched.isEmpty() && isAq) {
            restByokFallbackCatalog(isAqKey = true).forEach { curated ->
                fetched.putIfAbsent(curated.id, curated)
            }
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
                    lastVerifiedCount = restCatalog.count { it.providerBadge.contains("Live") }
                    discoveredCatalog = restCatalog
                    return@withContext Result.success(restCatalog)
                }
                lastVerifiedCount = 0
                discoveredCatalog = emptyList()
                return@withContext Result.success(emptyList())
            }

            // Verify Firebase App Check readiness without failing offline cold starts
            lastAppCheckActive = runCatching {
                val tokenResult = withTimeoutOrNull(2500L) {
                    FirebaseAppCheck.getInstance().getAppCheckToken(false).await()
                }
                tokenResult?.token?.isNotBlank() == true
            }.getOrDefault(false)

            val configuredCatalog = geminiCatalog.map { candidate ->
                if (ModelCapability.LIVE_VOICE in candidate.capabilities) {
                    val liveReady = runCatching { firebaseAi.liveModel(candidate.id) }.isSuccess
                    candidate.copy(
                        isAvailable = liveReady,
                        providerBadge = "Firebase AI Live",
                        notes = if (liveReady) {
                            "Configured for Firebase AI Live (verified on connect)."
                        } else {
                            "Live session currently unavailable; Continuous VAD fallback ready."
                        }
                    )
                } else {
                    val configured = runCatching { firebaseAi.generativeModel(candidate.id) }.isSuccess
                    candidate.copy(
                        isAvailable = configured,
                        providerBadge = if (configured) "Firebase AI" else "Unavailable",
                        notes = candidate.notes.ifBlank { "Configured via Firebase AI Logic (verified on first turn)." }
                    )
                }
            }

            // If user ALSO connected a personal Gemini key (AQ. or AIza), merge live REST-discovered models too
            val mergedMap = LinkedHashMap<String, CatalogModel>()
            var liveCount = 0
            if (byokKey.isNotBlank()) {
                val restModels = discoverModelsViaRestKey(byokKey)
                liveCount = restModels.count { it.providerBadge.contains("Live") }
                restModels.forEach { m -> mergedMap[m.id] = m }
            }
            configuredCatalog.forEach { m ->
                val existing = mergedMap[m.id]
                if (existing == null) {
                    mergedMap[m.id] = m
                }
            }

            lastVerifiedCount = liveCount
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

        val startMs = System.currentTimeMillis()
        val thinkingSplitter = ThinkTagStreamSplitter()
        val accumulated = StringBuilder()
        val reasoningAcc = StringBuilder()
        val citations = mutableListOf<GroundingCitation>()
        val capturedToolCalls = mutableListOf<StructuredToolCall>()
        val seenToolCallIds = hashSetOf<String>()
        var finishReasonStr = ""
        var searchEntryHtml: String? = null
        var thoughtTokens = 0
        var promptTokens = 0
        var cachedTokens = 0
        var outputTokens = 0

        fun resolvedThinkingLevelName(targetId: String): String =
            resolveThinkingLevelForModel(
                modelId = targetId,
                overrideLevel = request.thinkingLevelOverride,
                useHighThinking = useHighThinking,
                forceDisableReasoning = request.forceDisableReasoning
            )

        fun thinkingLevelFor(targetId: String): ThinkingLevel? {
            return when (resolvedThinkingLevelName(targetId)) {
                "MINIMAL" -> ThinkingLevel.MINIMAL
                "HIGH" -> ThinkingLevel.HIGH
                "MEDIUM" -> ThinkingLevel.MEDIUM
                "LOW" -> ThinkingLevel.LOW
                else -> null
            }
        }

        val firebaseFunctionDeclarations = rememberFunctionDeclarations(request.toolsSchemaJson)

        fun buildFirebaseModel(targetId: String, allowSearchWithTools: Boolean = true): com.google.firebase.ai.GenerativeModel {
            val level = thinkingLevelFor(targetId)
            val isGemini4 = targetId.startsWith("gemini-4", ignoreCase = true)
            val config = generationConfig {
                if (!isGemini4) {
                    request.temperature?.let { temperature = it }
                }
                request.maxOutputTokens?.takeIf { it > 0 }?.let { maxOutputTokens = it }
                if (level != null) {
                    thinkingConfig = thinkingConfig {
                        thinkingLevel = level
                    }
                }
            }
            val tools = buildList {
                if (firebaseFunctionDeclarations.isNotEmpty()) {
                    add(Tool.functionDeclarations(firebaseFunctionDeclarations))
                }
                if (useSearch && (firebaseFunctionDeclarations.isEmpty() || allowSearchWithTools)) {
                    add(Tool.googleSearch())
                }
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

        val sanitizedTurns = sanitizeTurnsForGemini(request.messages, request.attachments.isNotEmpty())
        if (sanitizedTurns.isEmpty()) {
            emit(NormalizedStreamEvent.Error("Cannot send an empty prompt to Gemini.", errorKind = ProviderErrorKind.BAD_REQUEST))
            return@flow
        }

        fun buildTurnContent(turn: ChatTurn, isLastTurn: Boolean): com.google.firebase.ai.type.Content {
            val roleName = when {
                turn.role.equals("assistant", ignoreCase = true) || turn.role.equals("model", ignoreCase = true) -> "model"
                turn.role.equals("tool", ignoreCase = true) || turn.toolResults.isNotEmpty() -> "function"
                else -> "user"
            }
            return content(role = roleName) {
                if (roleName == "function" && turn.toolResults.isNotEmpty()) {
                    turn.toolResults.forEach { tr ->
                        val respJson = runCatching {
                            val obj = JSONObject()
                            obj.put("output", tr.content)
                            obj.put("is_error", tr.isError)
                            kotlinx.serialization.json.Json.parseToJsonElement(obj.toString())
                        }.getOrNull()
                        if (respJson is kotlinx.serialization.json.JsonObject) {
                            part(com.google.firebase.ai.type.FunctionResponsePart(tr.name.ifBlank { "tool" }, respJson))
                        } else {
                            text("[Tool ${tr.name} result]: ${tr.content}")
                        }
                    }
                    if (turn.content.isNotBlank()) text(turn.content)
                } else if (roleName == "model" && turn.toolCalls.isNotEmpty()) {
                    if (turn.content.isNotBlank()) text(turn.content)
                    turn.toolCalls.forEach { tc ->
                        val argsEl = runCatching {
                            kotlinx.serialization.json.Json.parseToJsonElement(tc.argumentsJson.ifBlank { "{}" })
                        }.getOrNull()
                        if (argsEl is kotlinx.serialization.json.JsonObject) {
                            part(com.google.firebase.ai.type.FunctionCallPart(tc.name, argsEl))
                        }
                    }
                } else {
                    if (isLastTurn && roleName == "user") {
                        var addedContent = false
                        request.attachments.forEach { att ->
                            when {
                                att.bitmap != null -> {
                                    image(att.bitmap)
                                    addedContent = true
                                }
                                att.bytes != null && att.bytes.size <= 19 * 1024 * 1024 -> {
                                    inlineData(att.bytes, att.mimeType)
                                    addedContent = true
                                }
                                !att.textSnippet.isNullOrBlank() -> {
                                    text("[Attached File: ${att.name}]\n${att.textSnippet}")
                                    addedContent = true
                                }
                            }
                        }
                        if (turn.content.isNotBlank()) {
                            text(turn.content)
                            addedContent = true
                        }
                        if (!addedContent) {
                            text("(See attached context.)")
                        }
                    } else {
                        text(turn.content.ifBlank { " " })
                    }
                }
            }
        }

        suspend fun runFirebaseAttempt(
            targetId: String,
            firstChunkTimeoutMs: Long,
            idleChunkTimeoutMs: Long,
            allowSearchWithTools: Boolean = true
        ) {
            val model = buildFirebaseModel(targetId, allowSearchWithTools = allowSearchWithTools)
            val allContents = sanitizedTurns.mapIndexed { idx, turn ->
                buildTurnContent(turn, isLastTurn = idx == sanitizedTurns.lastIndex)
            }
            val historyContents = allContents.dropLast(1)
            val promptContent = allContents.last()

            val attemptStartMs = System.currentTimeMillis()
            val lastActivityMs = AtomicLong(attemptStartMs)
            val receivedAnyChunk = AtomicBoolean(false)
            val maxStreamDurationMs = 600_000L

            coroutineScope {
                val collectJob = launch {
                    val stream = if (historyContents.isNotEmpty() && promptContent.role == "user") {
                        val chat = model.startChat(history = historyContents)
                        chat.sendMessageStream(promptContent)
                    } else {
                        model.generateContentStream(allContents)
                    }

                    stream.collect { chunk ->
                        receivedAnyChunk.set(true)
                        lastActivityMs.set(System.currentTimeMillis())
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
                            val rawCallId = runCatching { call.id }.getOrNull().orEmpty()
                            val callId = rawCallId.ifBlank { "${call.name}_${capturedToolCalls.size + idx}" }
                            val dedupeKey = if (rawCallId.isNotBlank()) rawCallId else "${call.name}:$argsStr:#$idx"
                            if (seenToolCallIds.add(dedupeKey)) {
                                capturedToolCalls.add(
                                    StructuredToolCall(
                                        id = callId,
                                        name = call.name,
                                        argumentsJson = argsStr
                                    )
                                )
                            }
                        }
                        val candidate = chunk.candidates.firstOrNull()
                        candidate?.finishReason?.let { fr ->
                            val name = fr.name.trim()
                            if (name.isNotBlank()) finishReasonStr = name
                        }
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
                        chunk.usageMetadata?.let { um ->
                            if (um.promptTokenCount > 0) promptTokens = um.promptTokenCount
                            um.candidatesTokenCount?.let { if (it > 0) outputTokens = it }
                            if (um.thoughtsTokenCount > 0) thoughtTokens = um.thoughtsTokenCount
                            runCatching {
                                val m = um.javaClass.methods.firstOrNull { it.name == "getCachedContentTokenCount" }
                                (m?.invoke(um) as? Int)?.let { if (it > 0) cachedTokens = it }
                            }
                        }
                    }
                }

                val watchdogJob = launch {
                    while (collectJob.isActive) {
                        delay(2_000L)
                        val now = System.currentTimeMillis()
                        val idleFor = now - lastActivityMs.get()
                        val elapsed = now - attemptStartMs
                        val limit = if (receivedAnyChunk.get()) idleChunkTimeoutMs else firstChunkTimeoutMs
                        if (idleFor >= limit) {
                            val phase = if (receivedAnyChunk.get()) "Stream idle" else "First response"
                            collectJob.cancel(CancellationException("IDLE_TIMEOUT:$phase"))
                            throw StreamIdleTimeoutException(phase, limit)
                        }
                        if (elapsed >= maxStreamDurationMs) {
                            collectJob.cancel(CancellationException("MAX_STREAM_DURATION"))
                            throw StreamIdleTimeoutException("Stream duration", maxStreamDurationMs)
                        }
                    }
                }

                collectJob.join()
                watchdogJob.cancel()
            }
        }

        val canFailoverToFlashLite = !modelId.equals(FAST_FALLBACK_MODEL_ID, ignoreCase = true)
        val primaryFirstChunkTimeoutMs = when {
            canFailoverToFlashLite && !useHighThinking -> PRIMARY_FAILOVER_TIMEOUT_MS
            useHighThinking -> 45_000L
            else -> FALLBACK_FAILOVER_TIMEOUT_MS
        }
        val idleChunkTimeoutMs = 45_000L
        var actualModelUsed = modelId
        var firebaseError: Exception? = null
        fun isAppCheck403Failure(e: Exception): Boolean {
            val msg = e.message.orEmpty().lowercase()
            return "app check" in msg ||
                "appcheck" in msg ||
                "attestation" in msg ||
                Regex("\\b403\\b").containsMatchIn(msg)
        }

        try {
            runFirebaseAttempt(modelId, primaryFirstChunkTimeoutMs, idleChunkTimeoutMs)
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            firebaseError = e
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Firebase Gemini path failed for $modelId: ${e.localizedMessage}")
            firebaseError = e
            val noOutputYet = accumulated.isEmpty() && capturedToolCalls.isEmpty()
            if (noOutputYet && isAppCheck403Failure(e)) {
                Log.w(TAG, "Detected 403/App Check failure; force-refreshing App Check token (3s bound) for $modelId.")
                val tokenRefreshed = withTimeoutOrNull(3_000L) {
                    runCatching {
                        FirebaseAppCheck.getInstance().getAppCheckToken(true).await()
                        true
                    }.getOrDefault(false)
                } ?: false
                if (tokenRefreshed) {
                    try {
                        runFirebaseAttempt(modelId, primaryFirstChunkTimeoutMs, idleChunkTimeoutMs)
                        if (accumulated.isNotBlank() || capturedToolCalls.isNotEmpty()) {
                            firebaseError = null
                        }
                    } catch (eRetry: CancellationException) {
                        throw eRetry
                    } catch (eRetry: Exception) {
                        firebaseError = eRetry
                    }
                }
            }
        }

        // Split-timeout transient OR 404 model-unavailable failover (never 400/401/403/cancellation)
        val initialErr = firebaseError
        val noOutputYet = accumulated.isEmpty() && capturedToolCalls.isEmpty()
        val shouldFailover = noOutputYet && initialErr != null &&
            (isTransientFirebaseFailure(initialErr) || isModelUnavailableOnFirebase(initialErr))
        if (shouldFailover && initialErr != null) {
            val isModelMissing = isModelUnavailableOnFirebase(initialErr)
            val fallbackCandidates = buildList {
                if (isModelMissing) {
                    add("gemini-3.8-flash")
                    add("gemini-2.5-flash")
                }
                add(FAST_FALLBACK_MODEL_ID)
                if (!isModelMissing) {
                    add("gemini-2.5-flash")
                }
            }.distinct().filter { !it.equals(modelId, ignoreCase = true) }

            for (fallbackId in fallbackCandidates) {
                if (accumulated.isNotBlank() || capturedToolCalls.isNotEmpty()) break
                currentCoroutineContext().ensureActive()
                Log.w(TAG, "Failing over from $modelId to $fallbackId (missing=$isModelMissing).")
                emit(
                    NormalizedStreamEvent.Status(
                        phase = "FAILOVER",
                        message = if (isModelMissing) {
                            "$modelId unavailable on this backend — switching to $fallbackId…"
                        } else {
                            "High demand — switching to $fallbackId…"
                        }
                    )
                )
                actualModelUsed = fallbackId
                try {
                    runFirebaseAttempt(
                        targetId = fallbackId,
                        firstChunkTimeoutMs = FALLBACK_FAILOVER_TIMEOUT_MS,
                        idleChunkTimeoutMs = idleChunkTimeoutMs
                    )
                    if (accumulated.isNotBlank() || capturedToolCalls.isNotEmpty()) {
                        firebaseError = null
                        break
                    }
                } catch (eFallback: TimeoutCancellationException) {
                    currentCoroutineContext().ensureActive()
                    firebaseError = eFallback
                } catch (eFallback: CancellationException) {
                    throw eFallback
                } catch (eFallback: Exception) {
                    firebaseError = eFallback
                    if (!isTransientFirebaseFailure(eFallback) && !isModelUnavailableOnFirebase(eFallback)) {
                        break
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

        val levelUsed = resolvedThinkingLevelName(actualModelUsed)
        val latencyMs = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)

        if (accumulated.isNotBlank() || capturedToolCalls.isNotEmpty()) {
            emit(
                NormalizedStreamEvent.Completed(
                    fullText = accumulated.toString(),
                    reasoningTrace = reasoningAcc.toString().trim(),
                    citations = citations,
                    searchEntryHtml = searchEntryHtml,
                    stopReason = finishReasonStr,
                    estimatedTokens = (outputTokens + thoughtTokens).takeIf { it > 0 }
                        ?: ((accumulated.length / 4) + thoughtTokens),
                    toolCalls = capturedToolCalls.toList(),
                    actualModelId = actualModelUsed,
                    providerId = ProviderId.GEMINI.id,
                    routePath = if (actualModelUsed != modelId) "firebase_ai_failover" else "firebase_ai",
                    thinkingLevelUsed = levelUsed,
                    statusCode = 200,
                    promptTokens = promptTokens,
                    cachedTokens = cachedTokens,
                    outputTokens = outputTokens,
                    latencyMs = latencyMs
                )
            )
            return@flow
        }

        // Same-model fallback to Personal Gemini AI Studio API Key via REST SSE when configured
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
            Regex("\\b403\\b").containsMatchIn(lowerErr)
        val isRateLimitErr = firebaseError is QuotaExceededException ||
            lowerErr.contains("429") ||
            lowerErr.contains("quota") ||
            lowerErr.contains("rate limit") ||
            lowerErr.contains("resource_exhausted") ||
            lowerErr.contains("resource exhausted")
        val isTimeoutErr = firebaseError is StreamIdleTimeoutException ||
            firebaseError is RequestTimeoutException ||
            firebaseError is TimeoutCancellationException ||
            firebaseError is SocketTimeoutException ||
            lowerErr.contains("timed out") ||
            lowerErr.contains("timeout")
        val statusCode = when {
            isRateLimitErr -> 429
            isTokenOrAppCheckError -> 403
            isTimeoutErr -> 504
            Regex("\\b(400|401|403|404|500|502|503|504)\\b").containsMatchIn(lowerErr) ->
                Regex("\\b(400|401|403|404|500|502|503|504)\\b").find(lowerErr)?.value?.toIntOrNull() ?: 500
            else -> 0
        }
        val retryAfterMs = if (isRateLimitErr) {
            com.example.engine.CrashRecoveryCoordinator.parseRetryAfterMillis(null, rawErr, defaultMs = 45_000L)
        } else null
        val errMsg = when {
            firebaseError is StreamIdleTimeoutException ->
                "$modelId ${firebaseError.phase.lowercase()} timed out after ${(firebaseError.timeoutMs / 1000L).coerceAtLeast(1L)}s. Please retry."
            isTimeoutErr -> "$modelId timed out waiting for a response. Please retry."
            firebaseError == null -> "$modelId returned an empty response."
            isTokenOrAppCheckError -> "Firebase App Check attestation rejected (403). Add a personal Gemini key or retry."
            else -> rawErr.ifBlank { "Firebase AI Logic inference failed for $modelId." }
        }
        val errKind = when {
            isRateLimitErr -> ProviderErrorKind.RATE_LIMIT
            isTokenOrAppCheckError -> ProviderErrorKind.AUTH_EXPIRED
            isTimeoutErr -> ProviderErrorKind.TIMEOUT
            statusCode == 404 -> ProviderErrorKind.MODEL_NOT_FOUND
            statusCode in 500..599 -> ProviderErrorKind.UNAVAILABLE
            else -> ProviderErrorKind.UNKNOWN
        }
        emit(
            NormalizedStreamEvent.Error(
                message = errMsg,
                errorKind = errKind,
                isRateLimit = isRateLimitErr,
                isUnavailable = isTimeoutErr || statusCode in listOf(404, 500, 502, 503, 504),
                statusCode = statusCode,
                retryAfterMs = retryAfterMs,
                routePath = "firebase_ai",
                thinkingLevelUsed = levelUsed,
                isTimeout = isTimeoutErr
            )
        )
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
            val sanitizedTurns = sanitizeTurnsForGemini(request.messages, request.attachments.isNotEmpty())
            if (sanitizedTurns.isEmpty()) {
                emitErr(NormalizedStreamEvent.Error("Cannot send an empty prompt to Gemini.", routePath = "rest_ai_studio"))
                return
            }
            val contentsArr = JSONArray()
            sanitizedTurns.forEachIndexed { idx, turn ->
                val parts = JSONArray()
                val geminiRole = when {
                    turn.role.equals("assistant", ignoreCase = true) || turn.role.equals("model", ignoreCase = true) -> "model"
                    turn.role.equals("tool", ignoreCase = true) || turn.toolResults.isNotEmpty() -> "function"
                    else -> "user"
                }
                if (geminiRole == "function" && turn.toolResults.isNotEmpty()) {
                    turn.toolResults.forEach { tr ->
                        parts.put(JSONObject().apply {
                            put("functionResponse", JSONObject().apply {
                                put("name", tr.name.ifBlank { "tool" })
                                put("response", JSONObject().apply {
                                    put("output", tr.content)
                                    put("is_error", tr.isError)
                                })
                            })
                        })
                    }
                    if (turn.content.isNotBlank()) parts.put(JSONObject().put("text", turn.content))
                } else if (geminiRole == "model" && turn.toolCalls.isNotEmpty()) {
                    if (turn.content.isNotBlank()) parts.put(JSONObject().put("text", turn.content))
                    turn.toolCalls.forEach { tc ->
                        val fcPart = JSONObject().apply {
                            val argsObj = runCatching { JSONObject(tc.argumentsJson.ifBlank { "{}" }) }.getOrDefault(JSONObject())
                            put("functionCall", JSONObject().apply {
                                put("name", tc.name)
                                put("args", argsObj)
                            })
                            tc.thoughtSignature?.takeIf { it.isNotBlank() }?.let { put("thoughtSignature", it) }
                        }
                        parts.put(fcPart)
                    }
                } else {
                    if (idx == sanitizedTurns.lastIndex && geminiRole == "user") {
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
                }
                if (parts.length() == 0) {
                    parts.put(JSONObject().put("text", "(See attached context.)"))
                }
                contentsArr.put(JSONObject().apply {
                    put("role", geminiRole)
                    put("parts", parts)
                })
            }

            val startMs = System.currentTimeMillis()
            val cleanModelLower = modelId.lowercase()
            val isGemini4 = cleanModelLower.startsWith("gemini-4")
            val overrideLevel = request.thinkingLevelOverride?.trim()?.uppercase().orEmpty()
            val resolvedRestThinkingLevel = when {
                request.forceDisableReasoning -> "MINIMAL"
                cleanModelLower == "gemini-3.5-flash-lite" -> "MINIMAL"
                overrideLevel in setOf("LOW", "MEDIUM", "HIGH") &&
                    (isGemini4 || cleanModelLower == "gemini-3.8-flash") -> overrideLevel
                (request.enableHighThinking || cleanModelLower == "gemini-4-argon") &&
                    (isGemini4 || cleanModelLower == "gemini-3.8-flash") -> "HIGH"
                request.taskIntent.equals("coding", ignoreCase = true) &&
                    (isGemini4 || cleanModelLower == "gemini-3.8-flash") -> "MEDIUM"
                isGemini4 || cleanModelLower == "gemini-3.8-flash" -> "LOW"
                else -> ""
            }
            val payload = JSONObject().apply {
                put("contents", contentsArr)
                if (request.systemPrompt.isNotBlank()) {
                    put("systemInstruction", JSONObject().apply {
                        put("parts", JSONArray().put(JSONObject().put("text", request.systemPrompt)))
                    })
                }
                val functionDecls = com.example.engine.AioToolRegistry.toGeminiFunctionDeclarationsJson(request.toolsSchemaJson)
                val toolsArr = JSONArray()
                if (functionDecls.length() > 0) {
                    toolsArr.put(JSONObject().put("function_declarations", functionDecls))
                }
                if (useSearch) {
                    toolsArr.put(JSONObject().put("google_search", JSONObject()))
                }
                if (toolsArr.length() > 0) {
                    put("tools", toolsArr)
                }
                val wantsThoughts = !request.forceDisableReasoning && (
                    resolvedRestThinkingLevel.isNotEmpty() ||
                        request.enableHighThinking ||
                        cleanModelLower.contains("gemini-3") ||
                        cleanModelLower.contains("gemini-4") ||
                        cleanModelLower.contains("thinking")
                    )
                val genConfig = JSONObject().apply {
                    if (!isGemini4) {
                        request.temperature?.let { temp -> put("temperature", temp.toDouble()) }
                    }
                    request.maxOutputTokens?.takeIf { it > 0 }?.let { maxOut -> put("maxOutputTokens", maxOut) }
                    if (wantsThoughts) {
                        put("thinkingConfig", JSONObject().apply {
                            put("includeThoughts", true)
                            if (resolvedRestThinkingLevel.isNotEmpty()) {
                                put("thinkingLevel", resolvedRestThinkingLevel)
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
            var lastStatusCode = 0
            var lastRetryAfterMs: Long? = null
            var lastSourceHeader = ""
            var lastRoutePath = if (isAq) "rest_vertex" else "rest_ai_studio"

            for (targetModel in candidateModels) {
                val endpoints = if (isAq) {
                    listOf(
                        Triple("https://aiplatform.googleapis.com/v1/publishers/google/models/$targetModel:streamGenerateContent?alt=sse&key=$encodedKey", false, "rest_vertex"),
                        Triple("https://aiplatform.googleapis.com/v1beta1/publishers/google/models/$targetModel:streamGenerateContent?alt=sse&key=$encodedKey", false, "rest_vertex"),
                        Triple("https://generativelanguage.googleapis.com/v1beta/models/$targetModel:streamGenerateContent?alt=sse", true, "rest_ai_studio")
                    )
                } else {
                    listOf(
                        Triple("https://generativelanguage.googleapis.com/v1beta/models/$targetModel:streamGenerateContent?alt=sse", true, "rest_ai_studio"),
                        Triple("https://aiplatform.googleapis.com/v1beta1/publishers/google/models/$targetModel:streamGenerateContent?alt=sse&key=$encodedKey", false, "rest_vertex"),
                        Triple("https://aiplatform.googleapis.com/v1/publishers/google/models/$targetModel:streamGenerateContent?alt=sse&key=$encodedKey", false, "rest_vertex")
                    )
                }

                var sawNotFoundOnAll = true
                for ((endpointUrl, useHeaderOnly, routeLabel) in endpoints) {
                    currentCoroutineContext().ensureActive()
                    lastRoutePath = routeLabel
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
                    var strippedSearchWithTools = false
                    var transientRetried = false

                    val fullText = StringBuilder()
                    val fullReasoning = StringBuilder()
                    val citations = mutableListOf<GroundingCitation>()
                    val toolCalls = mutableListOf<StructuredToolCall>()
                    val usageCounters = IntArray(4) // [prompt, cached, output, thoughts]
                    val finishReasonBuf = StringBuilder()
                    var retryNextEndpoint = false

                    while (true) {
                        var retrySameWithoutThinking = false
                        var retryTransient = false
                        try {
                            restClient.newCall(buildRequest(activePayload)).execute().use { resp ->
                                if (!resp.isSuccessful) {
                                    val errBody = resp.body?.string().orEmpty()
                                    val readable = extractGoogleApiError(errBody).ifBlank { resp.message }
                                    if (resp.code == 400 && !strippedSearchWithTools &&
                                        (errBody.contains("google_search", ignoreCase = true) ||
                                            errBody.contains("Tool use with function calling", ignoreCase = true) ||
                                            errBody.contains("Search Grounding", ignoreCase = true))
                                    ) {
                                        val existingTools = activePayload.optJSONArray("tools")
                                        if (existingTools != null && existingTools.length() > 1) {
                                            strippedSearchWithTools = true
                                            val cloned = JSONObject(activePayload.toString())
                                            val filtered = JSONArray()
                                            val origTools = cloned.optJSONArray("tools")
                                            if (origTools != null) {
                                                for (ti in 0 until origTools.length()) {
                                                    val item = origTools.optJSONObject(ti) ?: continue
                                                    if (!item.has("google_search")) filtered.put(item)
                                                }
                                            }
                                            if (filtered.length() > 0) cloned.put("tools", filtered) else cloned.remove("tools")
                                            activePayload = cloned
                                            retrySameWithoutThinking = true
                                            return@use
                                        }
                                    }
                                    if (resp.code == 400 && !strippedThinking &&
                                        (errBody.contains("thinkingConfig", ignoreCase = true) ||
                                            errBody.contains("includeThoughts", ignoreCase = true) ||
                                            errBody.contains("thinkingLevel", ignoreCase = true) ||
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
                                    if (!transientRetried && resp.code in listOf(502, 503, 504)) {
                                        transientRetried = true
                                        retryTransient = true
                                        return@use
                                    }
                                    val retryHeader = resp.header("Retry-After").orEmpty()
                                    val retryMs = com.example.engine.CrashRecoveryCoordinator.parseRetryAfterMillis(
                                        retryHeader.ifBlank { null },
                                        errBody
                                    )
                                    val retrySec = (retryMs / 1000L).coerceAtLeast(1L)
                                    lastStatusCode = resp.code
                                    lastSourceHeader = if (retryHeader.isNotBlank()) "Retry-After: $retryHeader" else ""
                                    lastRetryAfterMs = if (resp.code == 429) retryMs else null
                                    lastErrorMsg = if (resp.code == 429) {
                                        "Gemini API HTTP 429 ($targetModel, retry in ${retrySec}s): $readable"
                                    } else {
                                        "Gemini API HTTP ${resp.code} ($targetModel): $readable"
                                    }
                                    if (resp.code != 404) sawNotFoundOnAll = false
                                    val shouldTryAlternateEndpoint = resp.code == 400 ||
                                        resp.code == 404 ||
                                        (isAq && resp.code in listOf(401, 403))
                                    if (shouldTryAlternateEndpoint) {
                                        retryNextEndpoint = true
                                        return@use
                                    }
                                    emitErr(
                                        NormalizedStreamEvent.Error(
                                            message = lastErrorMsg,
                                            isRateLimit = resp.code == 429,
                                            isUnavailable = resp.code in listOf(404, 500, 502, 503, 504),
                                            statusCode = resp.code,
                                            retryAfterMs = lastRetryAfterMs,
                                            sourceHeader = lastSourceHeader,
                                            routePath = routeLabel,
                                            thinkingLevelUsed = resolvedRestThinkingLevel,
                                            isTimeout = resp.code == 504
                                        )
                                    )
                                    return
                                }
                                val body = resp.body ?: run {
                                    lastErrorMsg = "Gemini REST returned empty body."
                                    retryNextEndpoint = true
                                    return@use
                                }
                                val nonSseBuffer = StringBuilder()
                                var streamErrorMsg: String? = null
                                BufferedReader(InputStreamReader(body.byteStream())).use { reader ->
                                    while (true) {
                                        currentCoroutineContext().ensureActive()
                                        val line = reader.readLine() ?: break
                                        if (line.startsWith("data:")) {
                                            val data = line.removePrefix("data:").trim()
                                            if (data.isBlank() || data == "[DONE]") continue
                                            val err = parseGeminiChunkJson(data, fullText, fullReasoning, citations, toolCalls, usageCounters, finishReasonBuf) { d, r ->
                                                emitDelta(d, r)
                                            }
                                            if (err != null) {
                                                streamErrorMsg = err
                                                break
                                            }
                                        } else if (fullText.isEmpty() && fullReasoning.isEmpty() && line.isNotBlank()) {
                                            nonSseBuffer.append(line)
                                        }
                                    }
                                }
                                if (streamErrorMsg == null && fullText.isEmpty() && fullReasoning.isEmpty() && toolCalls.isEmpty() && nonSseBuffer.isNotEmpty()) {
                                    val raw = nonSseBuffer.toString().trim()
                                    runCatching {
                                        if (raw.startsWith("[")) {
                                            val arr = JSONArray(raw)
                                            for (i in 0 until arr.length()) {
                                                val obj = arr.optJSONObject(i) ?: continue
                                                val err = parseGeminiChunkJson(obj.toString(), fullText, fullReasoning, citations, toolCalls, usageCounters, finishReasonBuf) { d, r ->
                                                    emitDelta(d, r)
                                                }
                                                if (err != null) {
                                                    streamErrorMsg = err
                                                    break
                                                }
                                            }
                                        } else if (raw.startsWith("{")) {
                                            streamErrorMsg = parseGeminiChunkJson(raw, fullText, fullReasoning, citations, toolCalls, usageCounters, finishReasonBuf) { d, r ->
                                                emitDelta(d, r)
                                            }
                                        }
                                    }
                                }
                                if (streamErrorMsg != null && fullText.isEmpty() && toolCalls.isEmpty()) {
                                    lastErrorMsg = "Gemini API ($targetModel): $streamErrorMsg"
                                    sawNotFoundOnAll = false
                                    retryNextEndpoint = false
                                }
                            }
                        } catch (io: IOException) {
                            val noOutputYet = fullText.isEmpty() && fullReasoning.isEmpty() && toolCalls.isEmpty()
                            if (noOutputYet && !transientRetried) {
                                transientRetried = true
                                retryTransient = true
                            } else {
                                throw io
                            }
                        }
                        if (retryTransient) {
                            delay(650L)
                            continue
                        }
                        if (!retrySameWithoutThinking) break
                    }

                    // NEVER promote internal fullReasoning into visible finalAnswer
                    val finalAnswer = fullText.toString()
                    val latencyMs = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
                    if (finalAnswer.isNotBlank() || toolCalls.isNotEmpty()) {
                        emitDone(
                            NormalizedStreamEvent.Completed(
                                fullText = finalAnswer,
                                reasoningTrace = fullReasoning.toString(),
                                citations = citations,
                                estimatedTokens = (usageCounters[2] + usageCounters[3]).takeIf { it > 0 }
                                    ?: ((finalAnswer.length + fullReasoning.length) / 4).coerceAtLeast(1),
                                toolCalls = toolCalls.toList(),
                                stopReason = finishReasonBuf.toString(),
                                actualModelId = targetModel,
                                providerId = ProviderId.GEMINI.id,
                                routePath = routeLabel,
                                thinkingLevelUsed = resolvedRestThinkingLevel,
                                statusCode = 200,
                                promptTokens = usageCounters[0],
                                cachedTokens = usageCounters[1],
                                outputTokens = usageCounters[2],
                                latencyMs = latencyMs
                            )
                        )
                        return
                    }
                    if (!retryNextEndpoint && lastErrorMsg == "Gemini API request failed.") {
                        lastErrorMsg = "$targetModel returned an empty visible response."
                        sawNotFoundOnAll = false
                    }
                }
                // Only probe exact -preview suffix when the chosen model actually returned HTTP 404
                if (!sawNotFoundOnAll) break
            }
            emitErr(
                NormalizedStreamEvent.Error(
                    message = lastErrorMsg,
                    isRateLimit = lastStatusCode == 429,
                    isUnavailable = lastStatusCode in listOf(404, 500, 502, 503, 504),
                    statusCode = lastStatusCode,
                    retryAfterMs = lastRetryAfterMs,
                    sourceHeader = lastSourceHeader,
                    routePath = lastRoutePath,
                    thinkingLevelUsed = resolvedRestThinkingLevel,
                    isTimeout = lastStatusCode == 504
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: SocketTimeoutException) {
            emitErr(
                NormalizedStreamEvent.Error(
                    message = "$modelId connection/stream timed out waiting for Gemini.",
                    isUnavailable = true,
                    statusCode = 504,
                    routePath = "rest_ai_studio",
                    isTimeout = true
                )
            )
        } catch (e: InterruptedIOException) {
            emitErr(
                NormalizedStreamEvent.Error(
                    message = "$modelId stream timed out waiting for next token.",
                    isUnavailable = true,
                    statusCode = 504,
                    routePath = "rest_ai_studio",
                    isTimeout = true
                )
            )
        } catch (e: Exception) {
            emitErr(
                NormalizedStreamEvent.Error(
                    message = e.localizedMessage ?: "Personal Gemini API request failed.",
                    routePath = "rest_ai_studio"
                )
            )
        }
    }

    private suspend fun parseGeminiChunkJson(
        data: String,
        fullText: StringBuilder,
        fullReasoning: StringBuilder,
        citations: MutableList<GroundingCitation>,
        toolCalls: MutableList<StructuredToolCall>,
        usageCounters: IntArray,
        finishReasonBuf: StringBuilder? = null,
        emitDelta: suspend (String, String) -> Unit
    ): String? {
        val json = runCatching { JSONObject(data) }.getOrNull() ?: return null
        extractInlineGeminiStreamError(json)?.let { return it }
        json.optJSONObject("usageMetadata")?.let { um ->
            val pTok = um.optInt("promptTokenCount", 0)
            val cTok = um.optInt("cachedContentTokenCount", 0)
            val oTok = um.optInt("candidatesTokenCount", 0)
            val tTok = um.optInt("thoughtsTokenCount", 0)
            if (pTok > 0) usageCounters[0] = pTok
            if (cTok > 0) usageCounters[1] = cTok
            if (oTok > 0) usageCounters[2] = oTok
            if (tTok > 0) usageCounters[3] = tTok
        }
        val candidates = json.optJSONArray("candidates") ?: return null
        val c0 = candidates.optJSONObject(0) ?: return null
        val parts = c0.optJSONObject("content")?.optJSONArray("parts")
        if (parts != null) {
            for (i in 0 until parts.length()) {
                val p = parts.optJSONObject(i) ?: continue
                val partThoughtSig = p.optString("thoughtSignature", "").takeIf { it.isNotBlank() && it != "null" }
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
                        val explicitId = fc.optString("id", "").takeIf { it.isNotBlank() && it != "null" }
                        val stc = StructuredToolCall(
                            id = explicitId ?: "${fnName}_${toolCalls.size}",
                            name = fnName,
                            argumentsJson = fnArgs,
                            thoughtSignature = partThoughtSig
                        )
                        val alreadySeen = if (explicitId != null) {
                            toolCalls.any { it.id == explicitId }
                        } else {
                            false
                        }
                        if (!alreadySeen) {
                            toolCalls.add(stc)
                        }
                    }
                }
            }
        }
        val finishReason = c0.optString("finishReason", "").trim().uppercase()
        if (finishReason.isNotBlank() && finishReason != "NULL" && finishReasonBuf != null) {
            finishReasonBuf.setLength(0)
            finishReasonBuf.append(finishReason)
        }
        if (finishReason in setOf("SAFETY", "RECITATION", "PROHIBITED_CONTENT", "SPII", "BLOCKLIST", "MALFORMED_FUNCTION_CALL") &&
            fullText.isEmpty() && toolCalls.isEmpty()
        ) {
            return "Generation stopped by Gemini ($finishReason)."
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
        return null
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
            "number", "float", "double" -> Schema.double(desc)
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
                val subReqArr = prop.optJSONArray("required")
                val subReqSet = hashSetOf<String>()
                if (subReqArr != null) {
                    for (ri in 0 until subReqArr.length()) {
                        subReqArr.optString(ri).takeIf { it.isNotBlank() }?.let { subReqSet.add(it) }
                    }
                }
                val subMap = linkedMapOf<String, Schema>()
                val subOpt = mutableListOf<String>()
                if (subProps != null) {
                    val keys = subProps.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        val sp = subProps.optJSONObject(k) ?: continue
                        val sDesc = sp.optString("description").ifBlank { k }
                        subMap[k] = jsonPropToFirebaseSchema(sp, sDesc)
                        if (k !in subReqSet) {
                            subOpt.add(k)
                        }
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
        return if (clean.startsWith("gemini-4") && !clean.endsWith("-preview")) {
            listOf(clean, "$clean-preview")
        } else {
            listOf(clean)
        }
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
            val candidateModels = listOf(modelName, "gemini-nano-banana-2.1", "gemini-3-pro-image").distinct()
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
            val candidateFirebaseModels = listOf("gemini-3.1-flash-tts-preview", "gemini-2.5-flash-preview-tts")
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
            com.google.firebase.FirebaseApp.getInstance()
            true
        } catch (_: IllegalStateException) {
            false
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
                "gemini-3.1-flash-tts-preview",
                "gemini-2.5-flash-preview-tts"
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
            val model = requireAi().generativeModel("gemini-3.8-flash")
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
                "gemini-3.8-flash",
                "gemini-3.5-flash-lite"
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

        const val FAST_FALLBACK_MODEL_ID = "gemini-3.5-flash-lite"
        const val PRIMARY_FAILOVER_TIMEOUT_MS = 25_000L
        const val FALLBACK_FAILOVER_TIMEOUT_MS = 35_000L

        private val TRANSIENT_HTTP_REGEX = Regex("\\b(?:429|503|504)\\b")
        private val NON_TRANSIENT_HTTP_REGEX = Regex("\\b(?:400|401|403)\\b")
        private val TRANSIENT_PHRASES = listOf(
            "unavailable",
            "overloaded",
            "high demand",
            "resource exhausted",
            "resource_exhausted",
            "quota",
            "rate limit",
            "too many requests",
            "deadline exceeded",
            "timed out",
            "connection reset"
        )

        fun resolveThinkingLevelForModel(
            modelId: String,
            overrideLevel: String? = null,
            useHighThinking: Boolean = false,
            forceDisableReasoning: Boolean = false
        ): String {
            val lower = modelId.trim().lowercase()
            val cleanOverride = overrideLevel?.trim()?.uppercase().orEmpty()
            return when {
                lower == FAST_FALLBACK_MODEL_ID -> when {
                    forceDisableReasoning -> "MINIMAL"
                    cleanOverride in setOf("MINIMAL", "LOW", "MEDIUM", "HIGH") -> cleanOverride
                    else -> "MINIMAL"
                }
                lower.contains("nano-banana") -> when {
                    forceDisableReasoning -> "MINIMAL"
                    cleanOverride in setOf("MINIMAL", "MEDIUM", "HIGH") -> cleanOverride
                    else -> "MEDIUM"
                }
                lower.startsWith("gemini-4") || lower == "gemini-3.8-flash" -> when {
                    // These models reject MINIMAL with HTTP 400; clamp safely to LOW.
                    forceDisableReasoning || cleanOverride == "MINIMAL" -> "LOW"
                    cleanOverride in setOf("LOW", "MEDIUM", "HIGH") -> cleanOverride
                    useHighThinking -> "HIGH"
                    else -> "LOW"
                }
                else -> ""
            }
        }

        fun isModelUnavailableOnFirebase(e: Throwable): Boolean {
            if (e is CancellationException) return false
            val msg = e.message.orEmpty().lowercase()
            if ("app check" in msg || "appcheck" in msg || "attestation" in msg || NON_TRANSIENT_HTTP_REGEX.containsMatchIn(msg)) {
                return false
            }
            return Regex("\\b404\\b").containsMatchIn(msg) ||
                "not found" in msg ||
                "is not supported" in msg ||
                "does not exist" in msg ||
                "unrecognized model" in msg ||
                "publisher model" in msg
        }

        fun isTransientFirebaseFailure(e: Throwable): Boolean {
            if (e is CancellationException && e !is TimeoutCancellationException) return false
            if (e is TimeoutCancellationException ||
                e is StreamIdleTimeoutException ||
                e is RequestTimeoutException ||
                e is QuotaExceededException ||
                e is IOException
            ) {
                return true
            }
            val msg = e.message.orEmpty().lowercase()
            if ("app check" in msg || "appcheck" in msg || "attestation" in msg || NON_TRANSIENT_HTTP_REGEX.containsMatchIn(msg)) {
                return false
            }
            return TRANSIENT_HTTP_REGEX.containsMatchIn(msg) || TRANSIENT_PHRASES.any { it in msg }
        }

        fun normalizeLegacyModelId(id: String): String = when (id.trim().removePrefix("models/")) {
            // Preserve live Gemini 4 family IDs untouched so users can select helium/hydrogen/neon/carbon/argon
            "gemini-4-helium", "gemini-helium", "helium" -> "gemini-4-helium"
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

        /**
         * Normalizes conversation history for Gemini `startChat` / `contents`:
         * - Drops blank intermediate turns (preserving the final user turn when attachments are present)
         * - Merges adjacent same-role turns so roles strictly alternate user/assistant
         * - Strips leading assistant turns so history always begins with a user turn
         * - Ensures the final turn is a user turn
         */
        fun sanitizeTurnsForGemini(messages: List<ChatTurn>, hasAttachments: Boolean): List<ChatTurn> {
            val cleaned = mutableListOf<ChatTurn>()
            messages.forEachIndexed { idx, turn ->
                val isToolTurn = turn.role.equals("tool", ignoreCase = true) || turn.toolResults.isNotEmpty()
                val role = when {
                    isToolTurn -> "tool"
                    turn.role.equals("assistant", ignoreCase = true) || turn.role.equals("model", ignoreCase = true) -> "assistant"
                    else -> "user"
                }
                val isFinalUser = idx == messages.lastIndex && role == "user"
                val hasStructured = turn.toolCalls.isNotEmpty() || turn.toolResults.isNotEmpty()
                if (turn.content.isBlank() && !hasStructured && !(isFinalUser && hasAttachments)) {
                    return@forEachIndexed
                }
                val last = cleaned.lastOrNull()
                if (last != null && last.role == role && !hasStructured && last.toolCalls.isEmpty() && last.toolResults.isEmpty()) {
                    val combined = listOf(last.content, turn.content)
                        .filter { it.isNotBlank() }
                        .joinToString("\n\n")
                    cleaned[cleaned.lastIndex] = last.copy(content = combined)
                } else {
                    cleaned.add(turn.copy(role = role))
                }
            }
            val startsWithUser = cleaned.dropWhile { it.role != "user" }.toMutableList()
            if (startsWithUser.isEmpty()) {
                return if (hasAttachments) listOf(ChatTurn(role = "user", content = "")) else emptyList()
            }
            if (startsWithUser.last().role == "assistant") {
                startsWithUser.add(ChatTurn(role = "user", content = if (hasAttachments) "" else "Continue."))
            }
            return startsWithUser
        }

        internal fun extractInlineGeminiStreamError(json: JSONObject): String? {
            json.optJSONObject("error")?.let { errObj ->
                val msg = errObj.optString("message", "").trim()
                val status = errObj.optString("status", "").trim()
                return when {
                    msg.isNotBlank() -> msg
                    status.isNotBlank() -> "Upstream error: $status"
                    else -> "Gemini stream returned an error payload."
                }
            }
            val blockReason = json.optJSONObject("promptFeedback")?.optString("blockReason", "").orEmpty().trim()
            if (blockReason.isNotBlank() && blockReason != "null") {
                return "Prompt blocked by Gemini safety filter ($blockReason)."
            }
            return null
        }
    }
}
