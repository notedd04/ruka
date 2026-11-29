package com.example.data.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import kotlin.math.abs

class PollinationsImageService {

    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    fun buildImageUrl(
        prompt: String,
        width: Int = 1024,
        height: Int = 576,
        seed: Int = abs(System.nanoTime().toInt() % 999999),
        enhance: Boolean = true
    ): String {
        val cleanPrompt = prompt.trim().ifBlank { "discord aesthetic abstract cyber neon banner" }
        val encoded = URLEncoder.encode(cleanPrompt, "UTF-8").replace("+", "%20")
        return "https://image.pollinations.ai/prompt/$encoded?width=$width&height=$height&seed=$seed&nologo=true&enhance=$enhance"
    }

    suspend fun generateAndVerifyImage(
        prompt: String,
        width: Int = 1024,
        height: Int = 576
    ): Result<String> = withContext(Dispatchers.IO) {
        val clean = prompt.trim()
        if (clean.isBlank()) return@withContext Result.failure(IllegalArgumentException("Image prompt is empty"))

        val baseSeed = abs((clean.hashCode() xor System.currentTimeMillis().toInt()) % 999999).coerceAtLeast(1)
        val candidates = listOf(
            buildImageUrl(clean, width, height, seed = baseSeed, enhance = true),
            buildImageUrl(clean, width, height, seed = baseSeed + 17, enhance = false)
        )

        var lastError: String? = null
        for (url in candidates) {
            val attempt = runCatching {
                val req = Request.Builder()
                    .url(url)
                    .get()
                    .header("User-Agent", "RukaCompanion/1.0")
                    .build()
                client.newCall(req).execute().use { resp ->
                    val contentType = resp.header("Content-Type").orEmpty().lowercase()
                    val bodyBytes = resp.body?.bytes()
                    if (resp.isSuccessful && contentType.startsWith("image/") && (bodyBytes?.size ?: 0) > 256) {
                        url
                    } else {
                        error("Pollinations returned HTTP ${resp.code} ($contentType)")
                    }
                }
            }
            if (attempt.isSuccess) return@withContext attempt
            lastError = attempt.exceptionOrNull()?.message
        }

        Result.failure(IllegalStateException(lastError ?: "Pollinations image generation failed"))
    }
}
