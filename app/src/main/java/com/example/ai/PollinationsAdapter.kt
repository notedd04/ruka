package com.example.ai

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import com.example.core.security.EncryptedKeyVault
import com.example.core.security.SecretProviderKey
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

class PollinationsAdapter(
    private val keyVault: EncryptedKeyVault,
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(25, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .build()
) : ProviderAdapter {

    override val providerId: ProviderId = ProviderId.POLLINATIONS

    private val seedModels = listOf(
        CatalogModel(
            id = "openai",
            providerId = ProviderId.POLLINATIONS,
            displayName = "Pollinations · OpenAI GPT-4o",
            description = "Keyless or credentialed OpenAI GPT-4o gateway via Pollinations.ai.",
            contextLength = 128_000,
            promptPricePerMillion = 0.0,
            completionPricePerMillion = 0.0,
            isFree = true,
            capabilities = setOf(ModelCapability.TEXT, ModelCapability.STREAMING, ModelCapability.CODING, ModelCapability.REASONING),
            providerBadge = "Pollinations",
            notes = "Keyless public tier or optional key in Settings."
        ),
        CatalogModel(
            id = "deepseek",
            providerId = ProviderId.POLLINATIONS,
            displayName = "Pollinations · DeepSeek V3 / R1",
            description = "Keyless or credentialed DeepSeek reasoning & coding gateway via Pollinations.ai.",
            contextLength = 64_000,
            promptPricePerMillion = 0.0,
            completionPricePerMillion = 0.0,
            isFree = true,
            capabilities = setOf(ModelCapability.TEXT, ModelCapability.STREAMING, ModelCapability.CODING, ModelCapability.REASONING),
            providerBadge = "Pollinations",
            notes = "Zero-key open-infrastructure routing."
        ),
        CatalogModel(
            id = "flux",
            providerId = ProviderId.POLLINATIONS,
            displayName = "Pollinations · Flux.1 Image",
            description = "Keyless Flux diffusion image generation with zero watermark via Pollinations.",
            contextLength = 32_000,
            promptPricePerMillion = 0.0,
            completionPricePerMillion = 0.0,
            isFree = true,
            capabilities = setOf(ModelCapability.IMAGE_GEN),
            providerBadge = "Pollinations Image",
            notes = "Zero-key 1K/2K image generation without watermarks."
        ),
        CatalogModel(
            id = "kling",
            providerId = ProviderId.POLLINATIONS,
            displayName = "Pollinations · Kling Video",
            description = "Cinematic video generation via Pollinations.ai unified endpoint.",
            contextLength = 32_000,
            promptPricePerMillion = 0.0,
            completionPricePerMillion = 0.0,
            isFree = true,
            capabilities = setOf(ModelCapability.VIDEO_GEN),
            providerBadge = "Pollinations Video",
            notes = "Cinematic video generation."
        )
    )

    private fun resolveKey(): String {
        return keyVault.getKey(SecretProviderKey.OPENROUTER).ifBlank {
            keyVault.getKey(SecretProviderKey.OPENAI)
        }.trim()
    }

    override suspend fun checkHealth(): ProviderHealth {
        val key = resolveKey()
        return ProviderHealth(
            providerId = providerId,
            configured = true, // Keyless anonymous fallback available
            availableModelCount = seedModels.size,
            statusMessage = if (key.isNotBlank()) "Pollinations gateway active (credentialed)" else "Pollinations gateway active (keyless public mode)"
        )
    }

    override suspend fun discoverModels(forceRefresh: Boolean): Result<List<CatalogModel>> =
        Result.success(seedModels)

    override fun streamChat(request: NormalizedChatRequest): Flow<NormalizedStreamEvent> = flow {
        val apiKey = resolveKey()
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
        compacted.turns.forEach { turn ->
            messagesJson.put(JSONObject().apply {
                put("role", turn.role)
                put("content", turn.content)
            })
        }

        val payload = JSONObject().apply {
            put("model", request.model.id)
            put("messages", messagesJson)
            put("stream", true)
            request.temperature?.let { put("temperature", it.toDouble()) }
        }

        val reqBuilder = Request.Builder()
            .url("https://gen.pollinations.ai/v1/chat/completions")
            .header("Content-Type", "application/json")
        if (apiKey.isNotBlank()) {
            reqBuilder.header("Authorization", "Bearer $apiKey")
        }

        val httpReq = reqBuilder.post(payload.toString().toRequestBody("application/json".toMediaType())).build()
        val textAcc = StringBuilder()

        try {
            client.newCall(httpReq).execute().use { resp ->
                if (!resp.isSuccessful) {
                    val err = resp.body?.string().orEmpty()
                    emit(NormalizedStreamEvent.Error("Pollinations HTTP ${resp.code}: ${err.take(200)}"))
                    return@flow
                }
                val body = resp.body?.byteStream() ?: run {
                    emit(NormalizedStreamEvent.Error("Pollinations empty stream."))
                    return@flow
                }
                BufferedReader(InputStreamReader(body)).use { reader ->
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val line = reader.readLine() ?: break
                        if (!line.startsWith("data:")) continue
                        val data = line.removePrefix("data:").trim()
                        if (data == "[DONE]" || data.isBlank()) continue
                        runCatching {
                            val json = JSONObject(data)
                            val delta = json.optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("delta") ?: return@runCatching
                            val textDelta = delta.optString("content", "")
                            if (textDelta.isNotEmpty() && textDelta != "null") {
                                textAcc.append(textDelta)
                                emit(NormalizedStreamEvent.Delta(textDelta))
                            }
                        }
                    }
                }
            }
            val full = textAcc.toString()
            emit(
                NormalizedStreamEvent.Completed(
                    fullText = full,
                    estimatedTokens = (full.length / 4).coerceAtLeast(1)
                )
            )
        } catch (e: Exception) {
            emit(NormalizedStreamEvent.Error(e.localizedMessage ?: "Pollinations request failed"))
        }
    }.flowOn(Dispatchers.IO)

    suspend fun generateImage(prompt: String, model: String = "flux"): Result<Bitmap> = withContext(Dispatchers.IO) {
        try {
            val apiKey = resolveKey()
            val encodedPrompt = java.net.URLEncoder.encode(prompt, "UTF-8")
            val urlBuilder = StringBuilder("https://gen.pollinations.ai/image/$encodedPrompt?model=$model&nologo=true&private=true")
            if (apiKey.isNotBlank()) {
                urlBuilder.append("&key=$apiKey")
            }
            val req = Request.Builder().url(urlBuilder.toString()).build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(IllegalStateException("Pollinations image generation failed (HTTP ${resp.code})"))
                }
                val bytes = resp.body?.bytes() ?: return@withContext Result.failure(IllegalStateException("Empty image body"))
                val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                    ?: return@withContext Result.failure(IllegalStateException("Failed to decode image"))
                Result.success(bmp)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
