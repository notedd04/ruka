package com.example.ai

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.example.core.security.EncryptedKeyVault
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
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

class PollinationsAdapter(
    @Suppress("UNUSED_PARAMETER")
    private val keyVault: EncryptedKeyVault,
    baseClient: OkHttpClient? = null
) : ProviderAdapter {

    private val client: OkHttpClient = (baseClient?.newBuilder() ?: OkHttpClient.Builder())
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(28, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .callTimeout(45, TimeUnit.SECONDS)
        .build()

    override val providerId: ProviderId = ProviderId.POLLINATIONS

    private val seedModels = listOf(
        CatalogModel(
            id = "openai",
            providerId = ProviderId.POLLINATIONS,
            displayName = "OpenAI GPT-4o",
            description = "Keyless OpenAI GPT-4o gateway via Pollinations.ai.",
            contextLength = 128_000,
            promptPricePerMillion = 0.0,
            completionPricePerMillion = 0.0,
            isFree = true,
            capabilities = setOf(ModelCapability.TEXT, ModelCapability.STREAMING, ModelCapability.CODING, ModelCapability.REASONING),
            providerBadge = "Pollinations",
            notes = "Zero-key public tier via Pollinations."
        ),
        CatalogModel(
            id = "deepseek",
            providerId = ProviderId.POLLINATIONS,
            displayName = "DeepSeek V3 / R1",
            description = "Keyless DeepSeek reasoning & coding gateway via Pollinations.ai.",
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
            displayName = "Flux.1 Image",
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
            displayName = "Kling Video",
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

    override suspend fun checkHealth(): ProviderHealth {
        return ProviderHealth(
            providerId = providerId,
            configured = true,
            availableModelCount = seedModels.size,
            statusMessage = "Pollinations public gateway active (zero-key)"
        )
    }

    override suspend fun discoverModels(forceRefresh: Boolean): Result<List<CatalogModel>> =
        Result.success(seedModels)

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
        compacted.turns.forEach { turn ->
            messagesJson.put(JSONObject().apply {
                put("role", turn.role)
                put("content", turn.content)
            })
        }

        // Security note: Never forward OpenAI/OpenRouter keys to Pollinations public endpoints.
        val randomSession = java.util.UUID.randomUUID().toString()
        val randomSeed = (Math.random() * 1_000_000).toInt()
        val endpoints = listOf(
            "https://text.pollinations.ai/openai?seed=$randomSeed" to true,
            "https://gen.pollinations.ai/v1/chat/completions" to true,
            "https://text.pollinations.ai/openai" to false
        )

        var lastError = "Pollinations did not return a response."
        for ((url, useStream) in endpoints) {
            currentCoroutineContext().ensureActive()
            val payload = JSONObject().apply {
                put("model", request.model.id)
                put("messages", messagesJson)
                put("stream", useStream)
                put("private", true)
                put("seed", randomSeed)
                request.temperature?.let { put("temperature", it.toDouble()) }
            }

            val httpReq = Request.Builder()
                .url(url)
                .header("Content-Type", "application/json")
                .header("Accept", if (useStream) "text/event-stream, application/json" else "application/json")
                .header("X-Session-ID", randomSession)
                .header("X-Request-Source", "AIO-Mobile-Android")
                .post(payload.toString().toRequestBody("application/json".toMediaType()))
                .build()

            val textAcc = StringBuilder()
            try {
                client.newCall(httpReq).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        val err = resp.body?.string().orEmpty().trim()
                        lastError = "Pollinations HTTP ${resp.code}: ${err.take(160).ifBlank { resp.message }}"
                        return@use
                    }
                    val respBody = resp.body ?: run {
                        lastError = "Pollinations returned an empty response body."
                        return@use
                    }
                    val contentType = resp.header("Content-Type").orEmpty().lowercase()
                    if (!useStream || contentType.contains("application/json")) {
                        val raw = respBody.string().trim()
                        val extracted = extractNonStreamingText(raw)
                        if (extracted.isNotBlank()) {
                            textAcc.append(extracted)
                            emit(NormalizedStreamEvent.Delta(extracted))
                        } else {
                            lastError = "Pollinations returned an empty JSON reply."
                        }
                    } else {
                        val nonSseBuffer = StringBuilder()
                        BufferedReader(InputStreamReader(respBody.byteStream())).use { reader ->
                            while (true) {
                                currentCoroutineContext().ensureActive()
                                val line = reader.readLine() ?: break
                                if (line.startsWith("data:")) {
                                    val data = line.removePrefix("data:").trim()
                                    if (data == "[DONE]" || data.isBlank()) continue
                                    runCatching {
                                        val json = JSONObject(data)
                                        val choice = json.optJSONArray("choices")?.optJSONObject(0) ?: return@runCatching
                                        val deltaText = choice.optJSONObject("delta")?.optString("content", "").orEmpty()
                                        val msgText = choice.optJSONObject("message")?.optString("content", "").orEmpty()
                                        val chunk = when {
                                            deltaText.isNotEmpty() && deltaText != "null" -> deltaText
                                            msgText.isNotEmpty() && msgText != "null" -> msgText
                                            else -> ""
                                        }
                                        if (chunk.isNotEmpty()) {
                                            textAcc.append(chunk)
                                            emit(NormalizedStreamEvent.Delta(chunk))
                                        }
                                    }
                                } else if (line.isNotBlank() && !line.startsWith(":") && !line.startsWith("event:")) {
                                    nonSseBuffer.append(line)
                                }
                            }
                        }
                        if (textAcc.isEmpty() && nonSseBuffer.isNotBlank()) {
                            val fallbackText = extractNonStreamingText(nonSseBuffer.toString().trim())
                            if (fallbackText.isNotBlank()) {
                                textAcc.append(fallbackText)
                                emit(NormalizedStreamEvent.Delta(fallbackText))
                            }
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                lastError = "Pollinations unreachable: ${e.localizedMessage ?: e.javaClass.simpleName}"
            }

            if (textAcc.isNotBlank()) {
                val full = textAcc.toString()
                emit(
                    NormalizedStreamEvent.Completed(
                        fullText = full,
                        estimatedTokens = (full.length / 4).coerceAtLeast(1)
                    )
                )
                return@flow
            }
        }

        emit(NormalizedStreamEvent.Error("$lastError Try switching models or adding a Gemini/OpenRouter key in Settings."))
    }.flowOn(Dispatchers.IO)

    private fun extractNonStreamingText(raw: String): String {
        if (raw.isBlank()) return ""
        return runCatching {
            val json = JSONObject(raw)
            val choice = json.optJSONArray("choices")?.optJSONObject(0)
            val msg = choice?.optJSONObject("message")?.optString("content", "").orEmpty()
            val text = choice?.optString("text", "").orEmpty()
            when {
                msg.isNotBlank() && msg != "null" -> msg
                text.isNotBlank() && text != "null" -> text
                else -> ""
            }
        }.getOrElse {
            if (!raw.startsWith("<") && raw.length <= 16_000) raw else ""
        }
    }

    suspend fun generateImage(prompt: String, model: String = "flux"): Result<Bitmap> = withContext(Dispatchers.IO) {
        val encodedPrompt = URLEncoder.encode(prompt, "UTF-8")
        val urls = listOf(
            "https://image.pollinations.ai/prompt/$encodedPrompt?model=$model&nologo=true&private=true",
            "https://gen.pollinations.ai/image/$encodedPrompt?model=$model&nologo=true&private=true"
        )
        var lastErr: Throwable = IllegalStateException("Pollinations image generation failed.")
        for (url in urls) {
            try {
                val req = Request.Builder().url(url).build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        lastErr = IllegalStateException("Pollinations image generation failed (HTTP ${resp.code})")
                        return@use
                    }
                    val bytes = resp.body?.bytes() ?: return@use
                    val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                    if (bmp != null) return@withContext Result.success(bmp)
                    lastErr = IllegalStateException("Failed to decode Pollinations image response.")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                lastErr = e
            }
        }
        Result.failure(lastErr)
    }
}
