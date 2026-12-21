package com.example.ai

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.example.core.security.EncryptedKeyVault
import com.example.core.security.SecretProviderKey
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.CookieJar
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import java.util.concurrent.ThreadLocalRandom
import java.util.concurrent.TimeUnit

/**
 * Request coordinator for optional Pollinations Flux image generation fallback.
 * Text/chat/video models have been removed per architecture specification.
 */
object PollinationsRequestCoordinator {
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

    suspend fun clearCooldown(endpointKey: String) {
        cooldownMutex.withLock { cooldownUntilMs.remove(endpointKey) }
    }

    suspend fun resetForTests() {
        paymentBlockedUntilMs = 0L
        cooldownMutex.withLock { cooldownUntilMs.clear() }
        imageDedupMutex.withLock { inFlightImages.clear() }
    }

    fun transientBackoffMs(attemptIdx: Int): Long {
        val base = (900L * (1L shl attemptIdx.coerceIn(0, 3))).coerceAtMost(5_000L)
        val jitter = ThreadLocalRandom.current().nextLong(120L, 480L)
        return base + jitter
    }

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

/**
 * Image-only Flux fallback adapter via Pollinations.
 * All Pollinations text, chat, reasoning, and video models have been completely removed.
 */
class PollinationsAdapter(
    private val keyVault: EncryptedKeyVault,
    baseClient: OkHttpClient? = null
) : ProviderAdapter {

    private val imageClient: OkHttpClient = (baseClient?.newBuilder() ?: OkHttpClient.Builder())
        .cookieJar(CookieJar.NO_COOKIES)
        .connectTimeout(16, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .callTimeout(120, TimeUnit.SECONDS)
        .build()

    override val providerId: ProviderId = ProviderId.POLLINATIONS

    private fun optionalPollinationsToken(): String =
        keyVault.getKey(SecretProviderKey.POLLINATIONS).trim()

    override suspend fun checkHealth(): ProviderHealth {
        val hasToken = optionalPollinationsToken().isNotBlank()
        val status = if (hasToken) {
            "Flux image fallback ready (text models removed)"
        } else {
            "Optional Flux image fallback only (no text models)"
        }
        return ProviderHealth(
            providerId = providerId,
            configured = false,
            availableModelCount = 0,
            statusMessage = status
        )
    }

    override suspend fun discoverModels(forceRefresh: Boolean): Result<List<CatalogModel>> =
        Result.success(emptyList())

    override fun streamChat(request: NormalizedChatRequest): Flow<NormalizedStreamEvent> = flow {
        emit(
            NormalizedStreamEvent.Error(
                message = "Pollinations text models have been removed. Connect Gemini or another configured provider to chat.",
                isUnavailable = true,
                statusCode = 410
            )
        )
    }

    private fun buildImageRequest(url: String): Request.Builder {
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
                        val req = buildImageRequest(url)
                            .header("Accept", "image/webp,image/png,image/jpeg")
                            .get()
                            .build()
                        imageClient.newCall(req).execute().use { resp ->
                            if (!resp.isSuccessful) {
                                if (resp.code == 402) {
                                    PollinationsRequestCoordinator.recordPaymentRequired()
                                    return@withPermit Result.failure(
                                        IllegalStateException("Pollinations Flux requires a token (HTTP 402).")
                                    )
                                }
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
 * Splits inline `<think>...</think>` blocks into separate (visibleText, reasoningText) chunks
 * cleanly across arbitrary streaming boundaries.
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
