package com.example.gemini.android

import com.example.core.stability.AioDiagnosticsLogger
import com.example.core.stability.CrashLoopGuard
import com.example.gemini.protocol.AccountRef
import com.example.gemini.protocol.BootstrapTokens
import com.example.gemini.protocol.GeminiAccountState
import com.example.gemini.protocol.GeminiClient
import com.example.gemini.protocol.GeminiErrorCode
import com.example.gemini.protocol.GeminiEvent
import com.example.gemini.protocol.GeminiWebProtocol
import com.example.gemini.protocol.HealthReport
import com.example.gemini.protocol.ModelInfo
import com.example.gemini.protocol.SendRequest
import com.example.gemini.protocol.TurnPhase
import com.example.gemini.protocol.UsageSnapshot
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.ConnectionPool
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.BufferedReader
import java.io.IOException
import java.io.InputStreamReader
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.random.Random

/**
 * Native Kotlin OkHttp HTTP/2 implementation of [GeminiClient] talking to the user's
 * signed-in Gemini web session (Spec v2 Sections 4, 6, 8, 9).
 */
class GeminiWebClient(
    private val vault: GeminiWebAccountVault
) : GeminiClient {

    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .protocols(listOf(Protocol.HTTP_2, Protocol.HTTP_1_1))
        .connectionPool(ConnectionPool(4, 5, TimeUnit.MINUTES))
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS) // Idle-stall timeout ~60s; no hard total cap
        .writeTimeout(20, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val tokensCache = ConcurrentHashMap<String, BootstrapTokens>()
    private val accountQueues = ConcurrentHashMap<String, Mutex>()
    private val reqCounter = AtomicInteger(100_000 + Random.nextInt(10_000))
    private val localTurnCounts = ConcurrentHashMap<String, AtomicInteger>()

    @Volatile
    private var activeAccountId: String = ""

    @Volatile
    var developerFrameLoggingEnabled: Boolean = false

    fun getOkHttpClient(): OkHttpClient = httpClient

    fun buildCookieHeaderForAccount(accountId: String): String {
        val cookies = vault.getCookies(accountId)
        return GeminiWebProtocol.formatCookieHeader(cookies)
    }

    override suspend fun init(account: AccountRef) {
        activeAccountId = account.id
        if (CrashLoopGuard.safeModeActive.value) {
            AioDiagnosticsLogger.log("WARN", "GeminiWebClient", "Safe mode active; skipping auto-bootstrap for ${account.id}")
            return
        }
        bootstrapAccount(account.id, forceRefresh = false)
    }

    suspend fun bootstrapAccount(accountId: String, forceRefresh: Boolean = true): Result<BootstrapTokens> =
        withContext(Dispatchers.IO) {
            if (!forceRefresh) {
                tokensCache[accountId]?.let { return@withContext Result.success(it) }
            }
            val cookies = vault.getCookies(accountId)
            if (!GeminiWebProtocol.hasMinimumAuthCookie(cookies)) {
                vault.updateState(accountId, GeminiAccountState.NEEDS_REAUTH)
                return@withContext Result.failure(IllegalStateException("Missing ${GeminiWebProtocol.COOKIE_1PSID} cookie."))
            }
            val cookieHeader = GeminiWebProtocol.formatCookieHeader(cookies)
            val req = Request.Builder()
                .url(GeminiWebProtocol.URL_APP)
                .header("Cookie", cookieHeader)
                .header("User-Agent", CHROME_USER_AGENT)
                .header("Accept", "text/html,application/xhtml+xml")
                .build()

            try {
                httpClient.newCall(req).execute().use { resp ->
                    captureSetCookies(accountId, resp.headers("Set-Cookie"))
                    val html = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        val code = GeminiWebProtocol.classifyHttpOrFrameError(resp.code, html.take(400))
                        if (code == GeminiErrorCode.AUTH_EXPIRED) {
                            vault.updateState(accountId, GeminiAccountState.EXPIRED)
                        }
                        return@withContext Result.failure(GeminiProtocolException(code, "Bootstrap failed (HTTP ${resp.code})."))
                    }
                    val pageIssue = GeminiWebProtocol.isSignInOrConsentPage(html)
                    val tokens = GeminiWebProtocol.extractBootstrapTokens(html)
                    if (tokens == null) {
                        val code = pageIssue ?: GeminiErrorCode.AUTH_EXPIRED
                        if (code == GeminiErrorCode.AUTH_EXPIRED) {
                            vault.updateState(accountId, GeminiAccountState.EXPIRED)
                        }
                        return@withContext Result.failure(
                            GeminiProtocolException(
                                code,
                                if (code == GeminiErrorCode.CONSENT_OR_REGION) {
                                    "Google consent or region page returned. Open Gemini in your browser to clear it."
                                } else {
                                    "Session expired — reconnect this account."
                                }
                            )
                        )
                    }
                    tokensCache[accountId] = tokens
                    vault.updateState(accountId, GeminiAccountState.ACTIVE, markGoodNow = true)
                    AioDiagnosticsLogger.log("INFO", "GeminiWebClient", "Bootstrap OK for $accountId (bl=${tokens.buildLabel.take(24)})")
                    Result.success(tokens)
                }
            } catch (e: IOException) {
                Result.failure(GeminiProtocolException(GeminiErrorCode.NETWORK, "Network error connecting to Gemini: ${e.message.orEmpty()}"))
            }
        }

    suspend fun rotateCookies(accountId: String): Boolean = withContext(Dispatchers.IO) {
        val cookies = vault.getCookies(accountId)
        if (!GeminiWebProtocol.hasMinimumAuthCookie(cookies)) return@withContext false
        val req = Request.Builder()
            .url(GeminiWebProtocol.URL_ROTATE_COOKIES)
            .header("Cookie", GeminiWebProtocol.formatCookieHeader(cookies))
            .header("Content-Type", "application/json")
            .header("User-Agent", CHROME_USER_AGENT)
            .post(GeminiWebProtocol.buildRotateCookiesBody().toRequestBody("application/json".toMediaType()))
            .build()
        runCatching {
            httpClient.newCall(req).execute().use { resp ->
                val updated = captureSetCookies(accountId, resp.headers("Set-Cookie"))
                resp.isSuccessful || updated.isNotEmpty()
            }
        }.getOrDefault(false)
    }

    override suspend fun health(): HealthReport = withContext(Dispatchers.IO) {
        val id = activeAccountId.ifBlank { vault.listAccounts().firstOrNull()?.id.orEmpty() }
        if (id.isBlank()) {
            return@withContext HealthReport(false, "", errorCode = GeminiErrorCode.AUTH_EXPIRED, message = "No web-session account configured.")
        }
        val start = System.currentTimeMillis()
        val res = bootstrapAccount(id, forceRefresh = true)
        val latency = System.currentTimeMillis() - start
        res.fold(
            onSuccess = {
                HealthReport(true, id, latencyMs = latency, message = "Connected", usage = usage())
            },
            onFailure = { e ->
                val code = (e as? GeminiProtocolException)?.code ?: GeminiErrorCode.NETWORK
                HealthReport(false, id, latencyMs = latency, errorCode = code, message = e.message.orEmpty())
            }
        )
    }

    override suspend fun models(): List<ModelInfo> {
        val id = activeAccountId.ifBlank { vault.listAccounts().firstOrNull()?.id.orEmpty() }
        val cached = tokensCache[id]?.discoveredModels
        return if (!cached.isNullOrEmpty()) cached else GeminiWebProtocol.DEFAULT_EDITABLE_MODELS
    }

    override suspend fun usage(): UsageSnapshot? = withContext(Dispatchers.IO) {
        val id = activeAccountId.ifBlank { vault.listAccounts().firstOrNull()?.id.orEmpty() }
        if (id.isBlank()) return@withContext null
        val stored = vault.listAccounts().firstOrNull { it.id == id }?.usage
        if (stored != null && !stored.isEstimated) return@withContext stored
        val localCount = localTurnCounts[id]?.get() ?: 0
        UsageSnapshot(
            currentPercent = stored?.currentPercent,
            currentResetsAt = stored?.currentResetsAt,
            weeklyPercent = stored?.weeklyPercent,
            weeklyResetsAt = stored?.weeklyResetsAt,
            readAtEpochMs = System.currentTimeMillis(),
            isEstimated = true
        ).also {
            if (localCount > 0) vault.updateUsage(id, it)
        }
    }

    override fun send(req: SendRequest): Flow<GeminiEvent> = flow {
        val accountId = req.accountId.ifBlank { activeAccountId }
        if (accountId.isBlank()) {
            emit(GeminiEvent.Error(GeminiErrorCode.AUTH_EXPIRED, "No Gemini web-session account selected.", recoverable = false))
            return@flow
        }
        val queue = accountQueues.getOrPut(accountId) { Mutex() }
        emit(GeminiEvent.Status(TurnPhase.QUEUED, "Waiting for account queue"))
        queue.withLock {
            var tokens = tokensCache[accountId]
            if (tokens == null) {
                emit(GeminiEvent.Status(TurnPhase.CONNECTING, "Connecting to Gemini"))
                val boot = bootstrapAccount(accountId, forceRefresh = true)
                if (boot.isFailure) {
                    val ex = boot.exceptionOrNull()
                    val code = (ex as? GeminiProtocolException)?.code ?: GeminiErrorCode.AUTH_EXPIRED
                    if (code == GeminiErrorCode.AUTH_EXPIRED) {
                        val rotated = rotateCookies(accountId)
                        if (rotated) {
                            val retryBoot = bootstrapAccount(accountId, forceRefresh = true)
                            if (retryBoot.isSuccess) {
                                tokens = retryBoot.getOrNull()
                            }
                        }
                    }
                    if (tokens == null) {
                        emit(GeminiEvent.Error(code, ex?.message ?: "Gemini session expired — reconnect this account."))
                        return@withLock
                    }
                } else {
                    tokens = boot.getOrNull()
                }
            }

            var currentTokens = tokens ?: return@withLock
            var retriedToken = false
            var busyRetries = 0
            val maxBusyRetries = 2
            var completed = false

            while (!completed) {
                currentCoroutineContext().ensureActive()
                emit(GeminiEvent.Status(TurnPhase.CONNECTING, "Sending message"))
                val cookies = vault.getCookies(accountId)
                val url = GeminiWebProtocol.buildStreamGenerateUrl(currentTokens, reqCounter.incrementAndGet())
                val formBody = GeminiWebProtocol.buildStreamGenerateFormBody(
                    prompt = req.prompt,
                    tokens = currentTokens,
                    remoteIds = req.remoteIds
                )

                val httpReqBuilder = Request.Builder()
                    .url(url)
                    .header("Cookie", GeminiWebProtocol.formatCookieHeader(cookies))
                    .header("Content-Type", "application/x-www-form-urlencoded;charset=UTF-8")
                    .header("Origin", "https://gemini.google.com")
                    .header("Referer", GeminiWebProtocol.URL_APP)
                    .header("User-Agent", CHROME_USER_AGENT)
                    .header("X-Same-Domain", "1")
                    .post(formBody.toRequestBody("application/x-www-form-urlencoded;charset=UTF-8".toMediaType()))

                if (req.modelHeaderValue.isNotBlank()) {
                    httpReqBuilder.header(GeminiWebProtocol.HEADER_MODEL, req.modelHeaderValue)
                }

                val parser = GeminiWebProtocol.StreamFrameParser()
                var frameCount = 0
                val rawBuffer = StringBuilder()
                var lastUiEmitMs = 0L
                var lastFullText = ""
                var lastThought = ""
                var lastRemoteIds = req.remoteIds
                val emittedMedia = mutableSetOf<String>()

                try {
                    httpClient.newCall(httpReqBuilder.build()).execute().use { resp ->
                        captureSetCookies(accountId, resp.headers("Set-Cookie"))
                        if (!resp.isSuccessful) {
                            val errBody = resp.body?.string().orEmpty().take(500)
                            val errCode = GeminiWebProtocol.classifyHttpOrFrameError(resp.code, errBody)
                            if (errCode == GeminiErrorCode.TOKEN_STALE && !retriedToken) {
                                retriedToken = true
                                val reBoot = bootstrapAccount(accountId, forceRefresh = true)
                                if (reBoot.isSuccess) {
                                    currentTokens = reBoot.getOrThrow()
                                    continue
                                }
                            }
                            if (errCode == GeminiErrorCode.BUSY && busyRetries < maxBusyRetries) {
                                busyRetries++
                                val backoffMs = (1_200L * busyRetries) + Random.nextLong(200L, 800L)
                                emit(GeminiEvent.Status(TurnPhase.CONNECTING, "Gemini is busy, retrying in ${(backoffMs / 1000L).coerceAtLeast(1)}s"))
                                delay(backoffMs)
                                continue
                            }
                            if (errCode == GeminiErrorCode.RATE_LIMITED) {
                                vault.updateState(accountId, GeminiAccountState.LIMITED)
                            } else if (errCode == GeminiErrorCode.AUTH_EXPIRED) {
                                vault.updateState(accountId, GeminiAccountState.EXPIRED)
                            }
                            emit(
                                GeminiEvent.Error(
                                    code = errCode,
                                    message = when (errCode) {
                                        GeminiErrorCode.RATE_LIMITED -> "This Gemini account reached its limit."
                                        GeminiErrorCode.AUTH_EXPIRED -> "Session expired — reconnect this account."
                                        GeminiErrorCode.CONSENT_OR_REGION -> "Google requires consent or region verification."
                                        GeminiErrorCode.BUSY -> "Gemini is busy right now."
                                        else -> "Gemini client needs an update (HTTP ${resp.code})."
                                    },
                                    httpStatus = resp.code
                                )
                            )
                            return@withLock
                        }

                        emit(GeminiEvent.Status(TurnPhase.GENERATING, "Gemini is generating"))
                        val bodyStream = resp.body?.byteStream() ?: run {
                            emit(GeminiEvent.Error(GeminiErrorCode.PROTOCOL_CHANGED, "Empty stream from Gemini."))
                            return@withLock
                        }
                        BufferedReader(InputStreamReader(bodyStream, Charsets.UTF_8)).use { reader ->
                            while (true) {
                                currentCoroutineContext().ensureActive()
                                val line = reader.readLine() ?: break
                                frameCount++
                                rawBuffer.append(line).append('\n')
                                if (developerFrameLoggingEnabled && line.contains("wrb.fr")) {
                                    AioDiagnosticsLogger.recordFrame(
                                        direction = "STREAM_IN",
                                        endpoint = "StreamGenerate",
                                        statusCode = resp.code,
                                        rawPayload = line.take(600)
                                    )
                                }
                                val (delta, parsed) = parser.parseChunk(rawBuffer.toString())
                                lastRemoteIds = parsed.remoteIds
                                if (parsed.errorCode != null) {
                                    if (parsed.errorCode == GeminiErrorCode.RATE_LIMITED) {
                                        vault.updateState(accountId, GeminiAccountState.LIMITED)
                                    }
                                    emit(GeminiEvent.Error(parsed.errorCode, parsed.errorMessage))
                                    return@withLock
                                }
                                if (parsed.isVideoPlanGated) {
                                    emit(GeminiEvent.Error(GeminiErrorCode.CAPABILITY_UNAVAILABLE, "Video generation is gated by your Google AI plan.", recoverable = false))
                                    return@withLock
                                }
                                parsed.media.forEach { m ->
                                    if (emittedMedia.add(m.url)) {
                                        if (m.mediaKind == "image") emit(GeminiEvent.Image(m))
                                        else emit(GeminiEvent.Audio(m))
                                    }
                                }
                                val now = System.currentTimeMillis()
                                if (delta != null && (now - lastUiEmitMs >= 30L)) {
                                    lastUiEmitMs = now
                                    lastFullText = delta.fullText
                                    emit(delta)
                                } else if (parsed.text.length > lastFullText.length) {
                                    lastFullText = parsed.text
                                }
                                if (parsed.thought.length > lastThought.length) {
                                    lastThought = parsed.thought
                                    emit(GeminiEvent.Thought(lastThought))
                                }
                            }
                        }

                        // Final flush if any text remained inside the 30ms UI throttle window
                        val (_, finalParsed) = parser.parseChunk(rawBuffer.toString())
                        if (finalParsed.text.length > lastFullText.length) {
                            val finalDelta = GeminiWebProtocol.computeTextDelta(lastFullText, finalParsed.text)
                            lastFullText = finalParsed.text
                            if (finalDelta.isNotEmpty()) {
                                emit(GeminiEvent.TextDelta(finalDelta, lastFullText))
                            }
                        }
                        emit(GeminiEvent.Status(TurnPhase.FINISHING, "Finishing"))
                        localTurnCounts.getOrPut(accountId) { AtomicInteger(0) }.incrementAndGet()
                        vault.updateState(accountId, GeminiAccountState.ACTIVE, markGoodNow = true)
                        emit(
                            GeminiEvent.Done(
                                fullText = lastFullText,
                                thoughtText = lastThought,
                                remoteIds = lastRemoteIds,
                                answeredModelId = req.modelId.ifBlank { "gemini-web-auto" },
                                rawFramesCount = frameCount,
                                media = finalParsed.media
                            )
                        )
                        completed = true
                    }
                } catch (ce: CancellationException) {
                    emit(GeminiEvent.Cancelled)
                    throw ce
                } catch (ioe: IOException) {
                    emit(
                        GeminiEvent.Error(
                            code = GeminiErrorCode.NETWORK,
                            message = if (lastFullText.isNotBlank()) {
                                "Connection dropped mid-reply. Partial text kept."
                            } else {
                                "Network error reaching Gemini: ${ioe.message.orEmpty()}"
                            }
                        )
                    )
                    return@withLock
                }
            }
        }
    }.flowOn(Dispatchers.IO)

    override fun close() {
        tokensCache.clear()
    }

    private fun captureSetCookies(accountId: String, headers: List<String>): Map<String, String> {
        if (headers.isEmpty()) return emptyMap()
        val updated = linkedMapOf<String, String>()
        headers.forEach { setCookie ->
            val firstPair = setCookie.substringBefore(';').trim()
            val eq = firstPair.indexOf('=')
            if (eq > 0) {
                val k = firstPair.substring(0, eq).trim()
                val v = firstPair.substring(eq + 1).trim()
                if (k == GeminiWebProtocol.COOKIE_1PSID || k == GeminiWebProtocol.COOKIE_1PSIDTS) {
                    if (v.isNotEmpty()) updated[k] = v
                }
            }
        }
        if (updated.isNotEmpty()) {
            vault.updateRotatedCookies(accountId, updated)
        }
        return updated
    }

    class GeminiProtocolException(val code: GeminiErrorCode, message: String) : Exception(message)

    companion object {
        // Standard Chrome mobile UA without "; wv" marker (Spec v2 Section 5.2)
        const val CHROME_USER_AGENT =
            "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
    }
}
