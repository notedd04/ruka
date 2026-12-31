package com.example.gemini.android

import com.example.gemini.protocol.AccountRef
import com.example.gemini.protocol.AttachmentRef
import com.example.gemini.protocol.BootstrapParseResult
import com.example.gemini.protocol.BootstrapParser
import com.example.gemini.protocol.BootstrapTokens
import com.example.gemini.protocol.ConnectedAppStatus
import com.example.gemini.protocol.ConversationHandle
import com.example.gemini.protocol.FramedStreamParser
import com.example.gemini.protocol.GeminiCapability
import com.example.gemini.protocol.GeminiClient
import com.example.gemini.protocol.GeminiErrorCode
import com.example.gemini.protocol.GeminiEvent
import com.example.gemini.protocol.GeminiMediaItem
import com.example.gemini.protocol.GeminiProtocolConstants
import com.example.gemini.protocol.GeminiTextSanitizer
import com.example.gemini.protocol.HealthReport
import com.example.gemini.protocol.LibraryMediaSummary
import com.example.gemini.protocol.ModelInfo
import com.example.gemini.protocol.ModelRegistryStore
import com.example.gemini.protocol.ParsedStreamItem
import com.example.gemini.protocol.ProtocolRedactor
import com.example.gemini.protocol.RemoteChatSummary
import com.example.gemini.protocol.RemoteChatTurn
import com.example.gemini.protocol.RemoteNotebookSummary
import com.example.gemini.protocol.RemoteSkillSummary
import com.example.gemini.protocol.ScheduledTaskSummary
import com.example.gemini.protocol.SendRequest
import com.example.gemini.protocol.StreamGenerateRequestBuilder
import com.example.gemini.protocol.StreamPhase
import com.example.gemini.protocol.UsagePageParser
import com.example.gemini.protocol.UsageSnapshot
import com.example.gemini.protocol.WebAccountState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.launch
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
import java.io.InputStreamReader
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.math.min
import kotlin.random.Random

/**
 * Pooled HTTP/2 Android implementation of [GeminiClient] for authenticated Gemini Web sessions.
 * - Uses one pooled HTTP/2 client per account.
 * - Sequentially queues requests per account with visible phase updates.
 * - Throttles text/thought delta emissions to ~30ms so Compose never thrashes.
 * - Rotates `__Secure-1PSIDTS` in background and saves updated cookies immediately into [WebSessionVault].
 * - Never logs raw cookies or unredacted response frames.
 */
class WebSessionGeminiClient(
    private val baseHttpClient: OkHttpClient,
    private val vault: WebSessionVault,
    private val diagnostics: DiagnosticsLogger,
    private val journalStore: RequestJournalStore,
    private val modelRegistry: ModelRegistryStore = ModelRegistryStore(),
    private val isSafeMode: () -> Boolean = { false },
    private val isDeveloperMode: () -> Boolean = { false }
) : GeminiClient {

    private val bgScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val clientsByAccount = ConcurrentHashMap<String, OkHttpClient>()
    private val tokensByAccount = ConcurrentHashMap<String, BootstrapTokens>()
    private val tokenMutexByAccount = ConcurrentHashMap<String, Mutex>()
    private val lastUsageRefreshMsByAccount = ConcurrentHashMap<String, Long>()
    private val mutexByAccount = ConcurrentHashMap<String, Mutex>()
    private val reqCounter = java.util.concurrent.atomic.AtomicInteger(100_000)

    @Volatile
    private var activeAccount: AccountRef = AccountRef(id = "", label = "Account 1")

    fun setActiveAccount(account: AccountRef) {
        activeAccount = account
    }

    override suspend fun init(account: AccountRef) {
        activeAccount = account
        if (account.id.isNotBlank() && !isSafeMode()) {
            health()
        }
    }

    private fun isAllowedAuthOrMediaHost(host: String): Boolean {
        val h = host.lowercase()
        return h == "gemini.google.com" || h.endsWith(".gemini.google.com") ||
            h == "accounts.google.com" || h.endsWith(".accounts.google.com") ||
            h == "myaccount.google.com" || h.endsWith(".myaccount.google.com") ||
            h == "consent.google.com" ||
            h == "accounts.youtube.com" ||
            h == "drive.google.com" || h == "docs.google.com" ||
            h == "google.com" || h == "www.google.com" ||
            (h.startsWith("lh") && h.endsWith(".google.com")) ||
            h == "googleusercontent.com" || h.endsWith(".googleusercontent.com") ||
            h == "usercontent.google.com" || h.endsWith(".usercontent.google.com") ||
            h == "ggpht.com" || h.endsWith(".ggpht.com")
    }

    /** Returns an OkHttpClient configured with session cookies for proxy / downloader reuse. */
    fun httpClientForAccount(accountId: String): OkHttpClient {
        return clientsByAccount.getOrPut(accountId) {
            baseHttpClient.newBuilder()
                .protocols(listOf(Protocol.HTTP_2, Protocol.HTTP_1_1))
                .connectionPool(ConnectionPool(4, 5, TimeUnit.MINUTES))
                .connectTimeout(20, TimeUnit.SECONDS)
                .readTimeout(90, TimeUnit.SECONDS)
                .writeTimeout(30, TimeUnit.SECONDS)
                .followRedirects(true)
                .addNetworkInterceptor { chain ->
                    val orig = chain.request()
                    val builder = orig.newBuilder()
                    val host = orig.url.host.lowercase()
                    if (orig.header("User-Agent") == null) {
                        builder.header("User-Agent", GeminiProtocolConstants.CHROME_BROWSER_USER_AGENT)
                    }
                    if (host == "gemini.google.com" || host.endsWith(".gemini.google.com")) {
                        GeminiProtocolConstants.baseBrowserHeaders().forEach { (k, v) ->
                            if (orig.header(k) == null) builder.header(k, v)
                        }
                    } else if (isAllowedAuthOrMediaHost(host)) {
                        if (orig.header("Referer") == null) {
                            builder.header("Referer", "${GeminiProtocolConstants.HOST_GEMINI}/")
                        }
                    }
                    if (isAllowedAuthOrMediaHost(host)) {
                        val cookieHeader = vault.getDecryptedCookieHeader(accountId)
                        if (!cookieHeader.isNullOrBlank()) {
                            builder.header("Cookie", cookieHeader)
                        }
                    }
                    val response = chain.proceed(builder.build())
                    captureRotatedSetCookies(accountId, response.headers("Set-Cookie"))
                    response
                }
                .build()
        }
    }

    override suspend fun health(): HealthReport = withContext(Dispatchers.IO) {
        val acct = activeAccount
        if (acct.id.isBlank() || !vault.hasCookies(acct.id)) {
            return@withContext HealthReport(
                ok = false,
                state = WebAccountState.NEEDS_REAUTH,
                message = "No Gemini Web session saved for this account.",
                errorCode = GeminiErrorCode.AUTH_EXPIRED
            )
        }
        val t0 = System.currentTimeMillis()
        when (val res = fetchBootstrapTokens(acct.id, forceRefresh = true)) {
            is BootstrapParseResult.Success -> {
                val latency = System.currentTimeMillis() - t0
                diagnostics.recordBootstrapMs(latency)
                vault.updateAccountState(acct.id, WebAccountState.ACTIVE)
                if (res.discoveredModels.isNotEmpty()) {
                    modelRegistry.mergeDiscovered(res.discoveredModels)
                    vault.updateModelsAndCapabilities(
                        acct.id,
                        models = modelRegistry.all(),
                        capabilities = res.discoveredModels.flatMap { it.capabilities }.toSet()
                    )
                }
                HealthReport(
                    ok = true,
                    state = WebAccountState.ACTIVE,
                    message = "Connected (${latency}ms)",
                    latencyMs = latency,
                    bootstrapTokens = res.tokens
                )
            }
            is BootstrapParseResult.Failure -> {
                val nextState = when (res.code) {
                    GeminiErrorCode.AUTH_EXPIRED -> {
                        // Spec §6.3: try cookie rotation once before marking EXPIRED
                        val rotated = rotateCookies(acct.id)
                        if (rotated) {
                            val retryBoot = fetchBootstrapTokens(acct.id, forceRefresh = true)
                            if (retryBoot is BootstrapParseResult.Success) {
                                vault.updateAccountState(acct.id, WebAccountState.ACTIVE)
                                return@withContext HealthReport(
                                    ok = true,
                                    state = WebAccountState.ACTIVE,
                                    message = "Connected after session refresh",
                                    latencyMs = System.currentTimeMillis() - t0,
                                    bootstrapTokens = retryBoot.tokens
                                )
                            }
                        }
                        WebAccountState.EXPIRED
                    }
                    GeminiErrorCode.RATE_LIMITED -> WebAccountState.ACTIVE
                    else -> WebAccountState.NEEDS_REAUTH
                }
                vault.updateAccountState(acct.id, nextState)
                diagnostics.recordFailure(res.code)
                HealthReport(
                    ok = false,
                    state = nextState,
                    message = res.message,
                    latencyMs = System.currentTimeMillis() - t0,
                    errorCode = res.code
                )
            }
        }
    }

    data class VerifySessionOutcome(
        val result: BootstrapParseResult,
        val mergedCookieHeader: String
    )

    /**
     * Tests raw cookie header directly during Sign-In/Paste/Manual Entry before committing to vault.
     * Captures any Set-Cookie rotation returned by Google across every redirect hop during bootstrap
     * so post-login verification succeeds even when Google redirects through accounts/myaccount.
     */
    suspend fun verifyRawCookies(cookieHeader: String): VerifySessionOutcome = withContext(Dispatchers.IO) {
        val clean = WebSessionVault.sanitizeCookieHeader(cookieHeader)
        val mergedMap = WebSessionVault.parseCookiePairs(clean).toMutableMap()
        val tempClient = baseHttpClient.newBuilder()
            .protocols(listOf(Protocol.HTTP_2, Protocol.HTTP_1_1))
            .followRedirects(true)
            .addNetworkInterceptor { chain ->
                val orig = chain.request()
                val builder = orig.newBuilder()
                val host = orig.url.host.lowercase()
                if (orig.header("User-Agent") == null) {
                    builder.header("User-Agent", GeminiProtocolConstants.CHROME_BROWSER_USER_AGENT)
                }
                if (host == "gemini.google.com" || host.endsWith(".gemini.google.com")) {
                    GeminiProtocolConstants.baseBrowserHeaders().forEach { (k, v) ->
                        if (orig.header(k) == null) builder.header(k, v)
                    }
                }
                if (isAllowedAuthOrMediaHost(host)) {
                    val liveCookies = synchronized(mergedMap) {
                        mergedMap.entries.joinToString("; ") { "${it.key}=${it.value}" }
                    }
                    if (liveCookies.isNotBlank()) {
                        builder.header("Cookie", liveCookies)
                    }
                }
                val resp = chain.proceed(builder.build())
                val rotated = extractSetCookiePairs(resp.headers("Set-Cookie"))
                if (rotated.isNotEmpty()) {
                    synchronized(mergedMap) {
                        rotated.forEach { (k, v) -> mergedMap[k] = v }
                    }
                }
                resp
            }
            .build()
        val req = Request.Builder()
            .url(GeminiProtocolConstants.ENDPOINT_APP)
            .get()
            .build()
        runCatching {
            tempClient.newCall(req).execute().use { resp ->
                val html = resp.body?.string().orEmpty()
                val mergedHeader = synchronized(mergedMap) {
                    mergedMap.entries.joinToString("; ") { "${it.key}=${it.value}" }
                }
                VerifySessionOutcome(
                    result = BootstrapParser.parse(html, resp.request.url.toString()),
                    mergedCookieHeader = mergedHeader.ifBlank { clean }
                )
            }
        }.getOrElse { err ->
            VerifySessionOutcome(
                result = BootstrapParseResult.Failure(
                    code = GeminiErrorCode.NETWORK,
                    message = "Could not verify cookies: ${err.message ?: "network error"}",
                    redactedSample = ProtocolRedactor.redact(err.message.orEmpty())
                ),
                mergedCookieHeader = clean
            )
        }
    }

    private fun extractSetCookiePairs(setCookieHeaders: List<String>): Map<String, String> {
        if (setCookieHeaders.isEmpty()) return emptyMap()
        val updates = LinkedHashMap<String, String>()
        setCookieHeaders.forEach { line ->
            val firstPair = line.substringBefore(';').trim()
            val eq = firstPair.indexOf('=')
            if (eq > 0) {
                val name = firstPair.substring(0, eq).trim()
                val value = firstPair.substring(eq + 1).trim()
                if (value.isNotBlank() && (name.startsWith("__Secure-1PSID") || name == "NID" || name == "SIDCC")) {
                    updates[name] = value
                }
            }
        }
        return updates
    }

    override suspend fun models(): List<ModelInfo> {
        val acct = vault.findAccount(activeAccount.id)
        val stored = acct?.modelsOffered.orEmpty()
        return if (stored.isNotEmpty()) stored else modelRegistry.all()
    }

    suspend fun rotateCookies(accountId: String = activeAccount.id): Boolean = withContext(Dispatchers.IO) {
        if (accountId.isBlank() || !vault.hasCookies(accountId)) return@withContext false
        val client = httpClientForAccount(accountId)
        val body = GeminiProtocolConstants.rotateCookiesBody()
            .toRequestBody("application/json; charset=utf-8".toMediaType())
        val req = Request.Builder()
            .url(GeminiProtocolConstants.ENDPOINT_ROTATE_COOKIES)
            .post(body)
            .header("Content-Type", "application/json")
            .header("Origin", GeminiProtocolConstants.HOST_ACCOUNTS)
            .build()
        val ok = runCatching {
            client.newCall(req).execute().use { resp ->
                captureRotatedSetCookies(accountId, resp.headers("Set-Cookie"))
                resp.isSuccessful
            }
        }.getOrDefault(false)
        diagnostics.logEvent("rotate", "Cookie rotation ${if (ok) "ok" else "non-fatal miss"} for $accountId", isDeveloperMode())
        ok
    }

    override fun send(req: SendRequest): Flow<GeminiEvent> = channelFlow {
        val acctId = req.accountId.ifBlank { activeAccount.id }
        if (acctId.isBlank() || !vault.hasCookies(acctId)) {
            send(GeminiEvent.Error(GeminiErrorCode.AUTH_EXPIRED, "No connected Gemini account. Connect in Settings."))
            return@channelFlow
        }

        val queueMutex = mutexByAccount.getOrPut(acctId) { Mutex() }
        if (queueMutex.isLocked) {
            send(GeminiEvent.Status(StreamPhase.QUEUED, "Waiting for previous Gemini message…"))
        }

        queueMutex.withLock {
            val turnStartMs = System.currentTimeMillis()
            var busyAttempt = 0
            var tokenRetried = false
            var authRetried = false
            var stallRetried = false
            var deliveredDone = false
            var latestPartialText = ""
            var latestPartialThought = ""
            var latestHandle = req.conversation ?: ConversationHandle()

            while (!deliveredDone) {
                try {
                    val elapsedMs = System.currentTimeMillis() - turnStartMs
                    send(GeminiEvent.Status(StreamPhase.CONNECTING, "Connecting to Gemini…", elapsedMs))

                    val tokens = ensureTokens(acctId)
                    if (tokens == null) {
                        val healthRep = health()
                        send(
                            GeminiEvent.Error(
                                code = healthRep.errorCode ?: GeminiErrorCode.AUTH_EXPIRED,
                                message = healthRep.message
                            )
                        )
                        return@withLock
                    }

                    val nextId = reqCounter.addAndGet(100_000)
                    val built = StreamGenerateRequestBuilder.buildGenerate(
                        req = req,
                        tokens = tokens,
                        modelRegistry = modelRegistry,
                        reqIdCounter = nextId
                    )
                    val httpReq = Request.Builder()
                        .url(built.url)
                        .post(built.encodedBody.toRequestBody("application/x-www-form-urlencoded;charset=utf-8".toMediaType()))
                        .apply {
                            built.headers.forEach { (k, v) -> header(k, v) }
                        }
                        .build()

                    val client = httpClientForAccount(acctId).newBuilder()
                        .readTimeout(120, TimeUnit.SECONDS) // Allow long planning/thinking pauses before timing out
                        .build()

                    send(GeminiEvent.Status(StreamPhase.GENERATING, "Waiting for Gemini…", System.currentTimeMillis() - turnStartMs))

                    val call = client.newCall(httpReq)
                    val parser = FramedStreamParser()
                    var currentHandle = req.conversation ?: ConversationHandle()
                    val collectedMedia = mutableListOf<GeminiMediaItem>()
                    var firstTokenMs: Long? = null
                    var bytesRead = 0L
                    var lastUiEmitMs = 0L
                    var lastStatusSent = ""
                    val pendingTextBuf = StringBuilder(512)
                    val pendingThoughtBuf = StringBuilder(256)
                    var hasTextUpdatePending = false
                    var lastJournalFlushMs = 0L
                    var retryDirective: GeminiErrorCode? = null
                    var terminalError: GeminiEvent.Error? = null

                    suspend fun emitLiveStatus(label: String, phase: StreamPhase = StreamPhase.GENERATING) {
                        val clean = label.trim()
                        if (clean.isNotEmpty() && clean != lastStatusSent) {
                            lastStatusSent = clean
                            send(GeminiEvent.Status(phase, clean, System.currentTimeMillis() - turnStartMs))
                        }
                    }

                    suspend fun recordMediaItem(item: GeminiMediaItem) {
                        val existingIdx = collectedMedia.indexOfFirst {
                            it.id == item.id || it.url.substringBefore('?').substringBefore('#')
                                .equals(item.url.substringBefore('?').substringBefore('#'), ignoreCase = true)
                        }
                        if (existingIdx < 0) {
                            collectedMedia += item
                            send(GeminiEvent.Media(item))
                            return
                        }
                        val existing = collectedMedia[existingIdx]
                        val upgradeKind = existing.kind == com.example.gemini.protocol.GeminiMediaKind.IMAGE &&
                            item.kind != com.example.gemini.protocol.GeminiMediaKind.IMAGE
                        val addCover = existing.coverArtUrl.isBlank() && item.coverArtUrl.isNotBlank() &&
                            item.coverArtUrl != existing.url
                        val upgradeTitle = (existing.title.isBlank() || existing.title.equals(existing.kind.name, ignoreCase = true)) &&
                            item.title.isNotBlank() && !item.title.equals(item.kind.name, ignoreCase = true)
                        if (upgradeKind || addCover || upgradeTitle) {
                            val merged = existing.copy(
                                kind = if (upgradeKind) item.kind else existing.kind,
                                mimeType = if (upgradeKind && item.mimeType.isNotBlank()) item.mimeType else existing.mimeType,
                                coverArtUrl = if (addCover) item.coverArtUrl else existing.coverArtUrl,
                                title = if (upgradeTitle) item.title else existing.title
                            )
                            if (merged != existing) {
                                collectedMedia[existingIdx] = merged
                                send(GeminiEvent.Media(merged))
                            }
                        }
                    }

                    withContext(Dispatchers.IO) {
                        call.execute().use { resp ->
                            if (!resp.isSuccessful) {
                                val errBody = runCatching { resp.body?.string().orEmpty() }.getOrDefault("")
                                val parsedErr = FramedStreamParser.classifyHttpFailure(
                                    resp.code,
                                    errBody,
                                    resp.header("Retry-After")
                                )
                                diagnostics.recordFailure(parsedErr.code)
                                terminalError = GeminiEvent.Error(
                                    code = parsedErr.code,
                                    message = parsedErr.message,
                                    retryAfterSeconds = parsedErr.retryAfterSeconds,
                                    redactedSample = parsedErr.redactedSample
                                )
                                return@use
                            }

                            emitLiveStatus("Generating response…", StreamPhase.GENERATING)

                            val source = resp.body?.byteStream()
                            if (source == null) {
                                terminalError = GeminiEvent.Error(GeminiErrorCode.BUSY, "Empty stream body.")
                                return@use
                            }

                            BufferedReader(InputStreamReader(source, Charsets.UTF_8), 16_384).use { reader ->
                                val charBuf = CharArray(8192)
                                while (true) {
                                    val count = reader.read(charBuf)
                                    if (count < 0) break
                                    val chunk = String(charBuf, 0, count)
                                    bytesRead += count.toLong()
                                    if (isDeveloperMode()) {
                                        diagnostics.recordRawFrameSample("stream_chunk", chunk, developerMode = true)
                                    }

                                    val items = parser.feedChunk(chunk)
                                    for (item in items) {
                                        when (item) {
                                            is ParsedStreamItem.HandleUpdate -> {
                                                currentHandle = item.handle
                                                send(GeminiEvent.ConversationUpdated(currentHandle))
                                            }
                                            is ParsedStreamItem.StatusUpdate -> {
                                                emitLiveStatus(item.label)
                                            }
                                            is ParsedStreamItem.TextUpdate -> {
                                                if (firstTokenMs == null) {
                                                    firstTokenMs = System.currentTimeMillis() - turnStartMs
                                                }
                                                if (item.delta.isNotEmpty()) pendingTextBuf.append(item.delta)
                                                hasTextUpdatePending = true
                                            }
                                            is ParsedStreamItem.ThoughtUpdate -> {
                                                if (item.delta.isNotEmpty()) pendingThoughtBuf.append(item.delta)
                                            }
                                            is ParsedStreamItem.MediaFound -> {
                                                recordMediaItem(item.item)
                                            }
                                            is ParsedStreamItem.ProtocolError -> {
                                                diagnostics.recordFailure(item.code)
                                                if (item.code == GeminiErrorCode.TOKEN_STALE && !tokenRetried) {
                                                    retryDirective = GeminiErrorCode.TOKEN_STALE
                                                } else if (item.code == GeminiErrorCode.BUSY && busyAttempt < 3) {
                                                    retryDirective = GeminiErrorCode.BUSY
                                                } else {
                                                    terminalError = GeminiEvent.Error(
                                                        code = item.code,
                                                        message = item.message,
                                                        retryAfterSeconds = item.retryAfterSeconds,
                                                        redactedSample = item.redactedSample
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    if (terminalError != null || retryDirective != null) break

                                    val now = System.currentTimeMillis()
                                    latestPartialText = parser.currentText()
                                    latestPartialThought = parser.currentThought()
                                    latestHandle = currentHandle
                                    val emitIntervalMs = if (latestPartialText.length > 8_000) 65L else 38L
                                    if ((hasTextUpdatePending || pendingTextBuf.isNotEmpty() || pendingThoughtBuf.isNotEmpty()) &&
                                        (lastUiEmitMs == 0L || now - lastUiEmitMs >= emitIntervalMs)
                                    ) {
                                        if (pendingThoughtBuf.isNotEmpty()) {
                                            send(GeminiEvent.Thought(pendingThoughtBuf.toString(), latestPartialThought))
                                            pendingThoughtBuf.setLength(0)
                                        }
                                        if (hasTextUpdatePending || pendingTextBuf.isNotEmpty()) {
                                            send(GeminiEvent.TextDelta(pendingTextBuf.toString(), latestPartialText))
                                            pendingTextBuf.setLength(0)
                                            hasTextUpdatePending = false
                                        }
                                        lastUiEmitMs = now
                                    }

                                    if (now - lastJournalFlushMs >= 1_200L) {
                                        lastJournalFlushMs = now
                                        val jEntry = RequestJournalEntry(
                                            requestId = req.requestId,
                                            accountId = acctId,
                                            conversationId = latestHandle.conversationId.ifBlank { req.conversation?.conversationId.orEmpty() },
                                            localConversationId = req.localConversationId,
                                            prompt = req.prompt,
                                            state = "RUNNING",
                                            partialText = latestPartialText,
                                            partialThought = latestPartialThought,
                                            modelId = req.modelId,
                                            updatedAtMillis = now
                                        )
                                        bgScope.launch { runCatching { journalStore.upsert(jEntry) } }
                                    }
                                }
                            }

                            // Drain tail
                            parser.finish().forEach { item ->
                                when (item) {
                                    is ParsedStreamItem.HandleUpdate -> {
                                        currentHandle = item.handle
                                        send(GeminiEvent.ConversationUpdated(currentHandle))
                                    }
                                    is ParsedStreamItem.StatusUpdate -> {
                                        emitLiveStatus(item.label)
                                    }
                                    is ParsedStreamItem.TextUpdate -> {
                                        if (item.delta.isNotEmpty()) pendingTextBuf.append(item.delta)
                                        hasTextUpdatePending = true
                                    }
                                    is ParsedStreamItem.ThoughtUpdate -> {
                                        if (item.delta.isNotEmpty()) pendingThoughtBuf.append(item.delta)
                                    }
                                    is ParsedStreamItem.MediaFound -> {
                                        recordMediaItem(item.item)
                                    }
                                    is ParsedStreamItem.ProtocolError -> {
                                        if (terminalError == null && retryDirective == null && parser.currentText().isBlank()) {
                                            terminalError = GeminiEvent.Error(
                                                code = item.code,
                                                message = item.message,
                                                retryAfterSeconds = item.retryAfterSeconds,
                                                redactedSample = item.redactedSample
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Flush remaining buffered deltas
                    if (pendingThoughtBuf.isNotEmpty()) {
                        send(GeminiEvent.Thought(pendingThoughtBuf.toString(), parser.currentThought()))
                        pendingThoughtBuf.setLength(0)
                    }
                    if (hasTextUpdatePending || pendingTextBuf.isNotEmpty()) {
                        send(GeminiEvent.TextDelta(pendingTextBuf.toString(), GeminiTextSanitizer.sanitizeFinalText(parser.currentText())))
                        pendingTextBuf.setLength(0)
                    }

                    if (retryDirective == GeminiErrorCode.TOKEN_STALE && !tokenRetried) {
                        tokenRetried = true
                        tokensByAccount.remove(acctId)
                        continue
                    }
                    if (retryDirective == GeminiErrorCode.BUSY && busyAttempt < 3) {
                        busyAttempt++
                        val waitSec = min(16, (1 shl busyAttempt) + Random.nextInt(1, 3))
                        for (sec in waitSec downTo 1) {
                            send(GeminiEvent.Status(StreamPhase.CONNECTING, "Gemini is busy, retrying in ${sec}s…"))
                            delay(1_000L)
                        }
                        continue
                    }

                    var finalText = GeminiTextSanitizer.sanitizeFinalText(parser.currentText())
                    val err = terminalError
                    val shouldReconcileFromHistory = currentHandle.conversationId.isNotBlank() && (
                        parser.sawNonFatalTrailerWarning() ||
                            (err != null && (err.code == GeminiErrorCode.PROTOCOL_CHANGED || err.code == GeminiErrorCode.EMPTY_RESPONSE)) ||
                            (collectedMedia.isEmpty() && textPromisesGeneratedMedia(finalText))
                        )
                    if (shouldReconcileFromHistory) {
                        emitLiveStatus("Fetching final media from Gemini…", StreamPhase.FINISHING)
                        val reconciled = reconcileTurnFromRemoteHistory(
                            conversationId = currentHandle.conversationId,
                            accountId = acctId,
                            currentText = finalText,
                            needsMedia = collectedMedia.isEmpty()
                        )
                        if (reconciled != null) {
                            val (remoteText, remoteMedia) = reconciled
                            if (remoteText.length > finalText.length || (finalText.isBlank() && remoteText.isNotBlank())) {
                                finalText = remoteText
                                send(GeminiEvent.TextDelta("", finalText))
                            }
                            remoteMedia.forEach { item -> recordMediaItem(item) }
                            if (err != null && err.code == GeminiErrorCode.PROTOCOL_CHANGED && (finalText.isNotBlank() || collectedMedia.isNotEmpty())) {
                                // Successfully recovered the real completed turn from Gemini history!
                                terminalError = null
                            }
                        }
                    }
                    if (parser.sawNonFatalTrailerWarning() && terminalError?.code == GeminiErrorCode.PROTOCOL_CHANGED &&
                        (finalText.isNotBlank() || collectedMedia.isNotEmpty())
                    ) {
                        terminalError = null
                    }

                    val effectiveErr = terminalError
                    if (effectiveErr != null) {
                        if (effectiveErr.code == GeminiErrorCode.BUSY && busyAttempt < 3) {
                            busyAttempt++
                            val waitSec = min(16, (1 shl busyAttempt) + Random.nextInt(1, 3))
                            for (sec in waitSec downTo 1) {
                                send(GeminiEvent.Status(StreamPhase.CONNECTING, "Gemini is busy, retrying in ${sec}s…"))
                                delay(1_000L)
                            }
                            continue
                        }
                        if (effectiveErr.code == GeminiErrorCode.AUTH_EXPIRED) {
                            if (!authRetried) {
                                authRetried = true
                                send(GeminiEvent.Status(StreamPhase.CONNECTING, "Refreshing Gemini session…"))
                                val rotated = rotateCookies(acctId)
                                tokensByAccount.remove(acctId)
                                if (rotated || fetchBootstrapTokens(acctId, forceRefresh = true) is BootstrapParseResult.Success) {
                                    continue
                                }
                            }
                            vault.updateAccountState(acctId, WebAccountState.EXPIRED)
                        }
                        // Rate limits are tracked strictly per (providerId, modelId, accountKeyHash)
                        // in Room so always-available models (Helium/Hydrogen/Flash) stay unlocked.
                        send(effectiveErr)
                        return@withLock
                    }

                    val totalDurMs = (System.currentTimeMillis() - turnStartMs).coerceAtLeast(1L)
                    val approxTokens = (finalText.length / 4f).coerceAtLeast(1f)
                    val tokPerSec = approxTokens / (totalDurMs / 1000f)
                    diagnostics.recordTurnPerformance(
                        ttftMs = firstTokenMs ?: totalDurMs,
                        tokensPerSec = tokPerSec,
                        bytes = bytesRead
                    )

                    if (finalText.isBlank() && collectedMedia.isEmpty()) {
                        send(GeminiEvent.Error(GeminiErrorCode.EMPTY_RESPONSE, "Gemini returned an empty response."))
                        return@withLock
                    }

                    if (!hasStructurallyCompleteReply(finalText)) {
                        diagnostics.logEvent(
                            "stream",
                            "Reply ended with unclosed markdown fence or plan tag (${finalText.length} chars) for $acctId",
                            isDeveloperMode()
                        )
                    }

                    send(GeminiEvent.Status(StreamPhase.FINISHING, "Finishing…", totalDurMs))
                    journalStore.delete(req.requestId)
                    vault.updateAccountState(acctId, WebAccountState.ACTIVE)
                    send(
                        GeminiEvent.Done(
                            finalText = finalText,
                            fullThought = parser.currentThought(),
                            handle = currentHandle,
                            modelUsed = req.modelId.ifBlank { models().firstOrNull()?.id ?: "gemini-4-hydrogen" },
                            media = collectedMedia
                        )
                    )
                    deliveredDone = true

                    // Non-blocking throttled usage snapshot refresh after turn finishes (Spec §7.2)
                    val lastUsageAt = lastUsageRefreshMsByAccount[acctId] ?: 0L
                    if (System.currentTimeMillis() - lastUsageAt >= USAGE_REFRESH_COOLDOWN_MS) {
                        lastUsageRefreshMsByAccount[acctId] = System.currentTimeMillis()
                        bgScope.launch {
                            runCatching { usage() }
                        }
                    }
                } catch (ce: CancellationException) {
                    val soFar = GeminiTextSanitizer.sanitizeFinalText(latestPartialText)
                    if (soFar.isNotBlank()) {
                        journalStore.upsert(
                            RequestJournalEntry(
                                requestId = req.requestId,
                                accountId = acctId,
                                conversationId = latestHandle.conversationId.ifBlank { req.conversation?.conversationId.orEmpty() },
                                localConversationId = req.localConversationId,
                                prompt = req.prompt,
                                state = "INTERRUPTED",
                                partialText = soFar,
                                partialThought = latestPartialThought,
                                modelId = req.modelId,
                                updatedAtMillis = System.currentTimeMillis()
                            )
                        )
                    } else {
                        journalStore.delete(req.requestId)
                    }
                    send(GeminiEvent.Cancelled)
                    throw ce
                } catch (io: java.net.SocketTimeoutException) {
                    val salvaged = GeminiTextSanitizer.sanitizeFinalText(latestPartialText)
                    if (!stallRetried && salvaged.isBlank()) {
                        stallRetried = true
                        send(GeminiEvent.Status(StreamPhase.CONNECTING, "Connection stalled; retrying once…"))
                        continue
                    }
                    if (salvaged.isNotBlank()) {
                        journalStore.upsert(
                            RequestJournalEntry(
                                requestId = req.requestId,
                                accountId = acctId,
                                conversationId = latestHandle.conversationId.ifBlank { req.conversation?.conversationId.orEmpty() },
                                localConversationId = req.localConversationId,
                                prompt = req.prompt,
                                state = "INTERRUPTED",
                                partialText = salvaged,
                                partialThought = latestPartialThought,
                                modelId = req.modelId,
                                updatedAtMillis = System.currentTimeMillis()
                            )
                        )
                    }
                    diagnostics.recordFailure(GeminiErrorCode.NETWORK)
                    send(
                        GeminiEvent.Error(
                            code = GeminiErrorCode.NETWORK,
                            message = "Connection stalled waiting for Gemini (${io.message ?: "timeout"}).",
                            isTimeout = true
                        )
                    )
                    return@withLock
                } catch (t: Throwable) {
                    val salvaged = GeminiTextSanitizer.sanitizeFinalText(latestPartialText)
                    val isIoTimeout = t is java.io.InterruptedIOException || t is java.net.SocketTimeoutException
                    if (t is java.io.IOException && salvaged.isBlank() && !stallRetried) {
                        stallRetried = true
                        send(GeminiEvent.Status(StreamPhase.CONNECTING, "Reconnecting to Gemini…"))
                        delay(700L)
                        continue
                    }
                    if (salvaged.isNotBlank()) {
                        journalStore.upsert(
                            RequestJournalEntry(
                                requestId = req.requestId,
                                accountId = acctId,
                                conversationId = latestHandle.conversationId.ifBlank { req.conversation?.conversationId.orEmpty() },
                                localConversationId = req.localConversationId,
                                prompt = req.prompt,
                                state = "INTERRUPTED",
                                partialText = salvaged,
                                partialThought = latestPartialThought,
                                modelId = req.modelId,
                                updatedAtMillis = System.currentTimeMillis()
                            )
                        )
                    }
                    diagnostics.recordFailure(GeminiErrorCode.NETWORK)
                    send(
                        GeminiEvent.Error(
                            code = GeminiErrorCode.NETWORK,
                            message = "Connection interrupted: ${t.message ?: "network error"}",
                            redactedSample = ProtocolRedactor.redact(t.stackTraceToString().take(800)),
                            isTimeout = isIoTimeout
                        )
                    )
                    return@withLock
                }
            }
        }
    }

    private fun hasStructurallyCompleteReply(text: String): Boolean {
        val fenceCount = Regex("""```""").findAll(text).count()
        if (fenceCount % 2 == 1) return false
        val hasOpenPlan = text.contains("<aio_plan", ignoreCase = true)
        val hasClosedPlan = text.contains("</aio_plan>", ignoreCase = true)
        if (hasOpenPlan && !hasClosedPlan) return false
        return true
    }

    private fun textPromisesGeneratedMedia(text: String): Boolean {
        if (text.isBlank()) return false
        val lower = text.lowercase()
        return lower.contains("ready to play") ||
            lower.contains("here is your track") ||
            lower.contains("here's your track") ||
            lower.contains("here is your song") ||
            lower.contains("here's your song") ||
            lower.contains("here is your music") ||
            lower.contains("here's your music") ||
            lower.contains("here is your image") ||
            lower.contains("here's your image") ||
            lower.contains("here is your audio") ||
            lower.contains("here's your audio") ||
            lower.contains("here is your podcast") ||
            lower.contains("here's your podcast") ||
            lower.contains("here is your video") ||
            lower.contains("here's your video") ||
            (lower.contains("generated") && (
                lower.contains("track") || lower.contains("song") || lower.contains("music") ||
                    lower.contains("audio") || lower.contains("podcast") || lower.contains("voiceover") ||
                    lower.contains("image") || lower.contains("video")
                ))
    }

    private suspend fun reconcileTurnFromRemoteHistory(
        conversationId: String,
        accountId: String,
        currentText: String,
        needsMedia: Boolean
    ): Pair<String, List<GeminiMediaItem>>? {
        val attempts = if (needsMedia) 2 else 1
        var bestText = currentText
        var bestMedia: List<GeminiMediaItem> = emptyList()
        repeat(attempts) { attempt ->
            if (attempt > 0) delay(1_200L)
            val turns = runCatching {
                fetchRemoteChatHistory(conversationId = conversationId, accountId = accountId, limit = 6)
            }.getOrDefault(emptyList())
            val latestAssistant = turns.lastOrNull { !it.isUser } ?: return@repeat
            val cleanRemote = GeminiTextSanitizer.sanitizeFinalText(latestAssistant.text)
            if (cleanRemote.length > bestText.length || (bestText.isBlank() && cleanRemote.isNotBlank())) {
                bestText = cleanRemote
            }
            if (latestAssistant.mediaItems.isNotEmpty()) {
                bestMedia = latestAssistant.mediaItems
                return bestText to bestMedia
            }
        }
        return if (bestText != currentText || bestMedia.isNotEmpty()) bestText to bestMedia else null
    }

    override suspend fun usage(): UsageSnapshot? = withContext(Dispatchers.IO) {
        val acctId = activeAccount.id
        if (acctId.isBlank() || !vault.hasCookies(acctId)) return@withContext null
        val client = httpClientForAccount(acctId)
        val req = Request.Builder()
            .url(GeminiProtocolConstants.ENDPOINT_USAGE)
            .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
            .get()
            .build()
        var body = runCatching {
            client.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) resp.body?.string().orEmpty() else ""
            }
        }.getOrDefault("")
        var parsed = UsagePageParser.parseUsageHtmlOrJson(body)
        if (parsed == null && body.contains("ServiceLogin", ignoreCase = true)) {
            if (rotateCookies(acctId)) {
                body = runCatching {
                    client.newCall(req).execute().use { resp ->
                        if (resp.isSuccessful) resp.body?.string().orEmpty() else ""
                    }
                }.getOrDefault("")
                parsed = UsagePageParser.parseUsageHtmlOrJson(body)
            }
        }
        if (parsed == null) {
            val appReq = Request.Builder()
                .url(GeminiProtocolConstants.ENDPOINT_APP)
                .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                .get()
                .build()
            val appHtml = runCatching {
                client.newCall(appReq).execute().use { resp ->
                    if (resp.isSuccessful) resp.body?.string().orEmpty() else ""
                }
            }.getOrDefault("")
            parsed = UsagePageParser.parseUsageHtmlOrJson(appHtml)
        }
        if (parsed != null) {
            vault.updateUsageSnapshot(acctId, parsed)
        }
        parsed
    }

    /** Lists existing conversations from the connected Gemini account (batchexecute MaZiqc). */
    suspend fun fetchRemoteChats(accountId: String = activeAccount.id, limit: Int = 25): List<RemoteChatSummary> =
        withContext(Dispatchers.IO) {
            val body = executeBatchRpc(
                accountId = accountId,
                rpcId = GeminiProtocolConstants.RPC_LIST_CHATS,
                payloadJson = "[$limit,null,[0,null,1]]"
            ) ?: return@withContext emptyList()
            UsagePageParser.parseChatListBatchResponse(body)
        }

    /** Fetches full remote history for a Gemini chat so missing turns appear on cross-check. */
    suspend fun fetchRemoteChatHistory(
        conversationId: String,
        accountId: String = activeAccount.id,
        limit: Int = 30
    ): List<RemoteChatTurn> = withContext(Dispatchers.IO) {
        if (conversationId.isBlank()) return@withContext emptyList()
        val body = executeBatchRpc(
            accountId = accountId,
            rpcId = GeminiProtocolConstants.RPC_READ_CHAT,
            payloadJson = "[\"$conversationId\",$limit,null,1,[0],[4],null,1]"
        ) ?: return@withContext emptyList()
        UsagePageParser.parseChatHistoryBatchResponse(body)
    }

    suspend fun deleteRemoteChat(conversationId: String, accountId: String = activeAccount.id): Boolean =
        withContext(Dispatchers.IO) {
            if (conversationId.isBlank()) return@withContext false
            executeBatchRpc(
                accountId = accountId,
                rpcId = GeminiProtocolConstants.RPC_DELETE_CHAT,
                payloadJson = "[\"$conversationId\"]"
            ) != null
        }

    suspend fun renameRemoteChat(
        conversationId: String,
        newTitle: String,
        accountId: String = activeAccount.id
    ): Boolean = withContext(Dispatchers.IO) {
        if (conversationId.isBlank() || newTitle.isBlank()) {
            return@withContext false
        }
        val cleanTitle = org.json.JSONObject.quote(newTitle.trim().take(100))
        executeBatchRpc(
            accountId = accountId,
            rpcId = GeminiProtocolConstants.RPC_RENAME_CHAT,
            payloadJson = "[\"$conversationId\",$cleanTitle]"
        ) != null
    }

    /** Uploads a local file/image once to Gemini content-push so the resource ID can be reused across turns. */
    suspend fun uploadFileForChat(
        fileName: String,
        mimeType: String,
        bytes: ByteArray,
        accountId: String = activeAccount.id
    ): AttachmentRef? = withContext(Dispatchers.IO) {
        if (bytes.isEmpty() || accountId.isBlank() || !vault.hasCookies(accountId)) return@withContext null
        val client = httpClientForAccount(accountId)
        val req = Request.Builder()
            .url(GeminiProtocolConstants.ENDPOINT_UPLOAD)
            .header("Push-ID", "feeds/mcudyrk2a4khkz")
            .header("X-Goog-Upload-File-Name", fileName.take(120))
            .header("Content-Type", mimeType.ifBlank { "application/octet-stream" })
            .post(bytes.toRequestBody((mimeType.ifBlank { "application/octet-stream" }).toMediaType()))
            .build()
        runCatching {
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val remoteId = resp.body?.string()?.trim().orEmpty()
                if (remoteId.isBlank()) null
                else AttachmentRef(
                    id = "att_${remoteId.hashCode().toUInt()}",
                    mimeType = mimeType,
                    fileName = fileName,
                    remoteResourceId = remoteId,
                    byteSize = bytes.size.toLong()
                )
            }
        }.getOrNull()
    }

    /** Lists Gemini skills if the account exposes batchexecute CNgdBe; returns empty otherwise (never mocked). */
    suspend fun fetchSkills(accountId: String = activeAccount.id): List<RemoteSkillSummary> =
        withContext(Dispatchers.IO) {
            val body = executeBatchRpc(
                accountId = accountId,
                rpcId = GeminiProtocolConstants.RPC_READ_SKILLS,
                payloadJson = "[3,[\"en\"],0]"
            ) ?: return@withContext emptyList()
            UsagePageParser.parseSkillsBatchResponse(body)
        }

    suspend fun fetchNotebooks(accountId: String = activeAccount.id): List<RemoteNotebookSummary> =
        emptyList()

    suspend fun fetchConnectedAppsStatus(accountId: String = activeAccount.id): List<ConnectedAppStatus> =
        withContext(Dispatchers.IO) {
            val acct = vault.findAccount(accountId) ?: return@withContext emptyList()
            val hasExt = com.example.gemini.protocol.GeminiCapability.EXTENSIONS in acct.capabilities
            listOf(
                ConnectedAppStatus(
                    id = "google_workspace",
                    name = "Google Workspace (Gmail, Calendar, Drive)",
                    category = "From Google",
                    connected = hasExt,
                    detail = if (hasExt) "Enabled on Gemini site" else "Switch on at gemini.google.com/apps"
                ),
                ConnectedAppStatus(
                    id = "youtube_music",
                    name = "YouTube Music",
                    category = "Media & streaming",
                    connected = hasExt,
                    detail = "Managed on gemini.google.com/apps"
                ),
                ConnectedAppStatus(
                    id = "dropbox",
                    name = "Dropbox",
                    category = "Files & cloud",
                    connected = false,
                    detail = "Connect on gemini.google.com/apps"
                )
            )
        }

    suspend fun fetchScheduledActions(accountId: String = activeAccount.id): List<ScheduledTaskSummary> =
        emptyList()

    suspend fun fetchLibraryMedia(accountId: String = activeAccount.id): List<LibraryMediaSummary> =
        emptyList()

    private suspend fun executeBatchRpc(
        accountId: String,
        rpcId: String,
        payloadJson: String
    ): String? {
        if (accountId.isBlank() || !vault.hasCookies(accountId)) return null
        val tokens = ensureTokens(accountId) ?: return null
        val built = StreamGenerateRequestBuilder.buildBatchExecute(
            rpcId = rpcId,
            payloadJson = payloadJson,
            tokens = tokens,
            reqIdCounter = reqCounter.incrementAndGet()
        )
        val first = executeBatchPost(accountId, built)
        if (first != null && !first.startsWith("<!") && !first.startsWith("<html", ignoreCase = true)) {
            return first
        }
        tokensByAccount.remove(accountId)
        val refreshed = when (val res = fetchBootstrapTokens(accountId, forceRefresh = true)) {
            is BootstrapParseResult.Success -> res.tokens
            else -> return null
        }
        val rebuilt = StreamGenerateRequestBuilder.buildBatchExecute(
            rpcId = rpcId,
            payloadJson = payloadJson,
            tokens = refreshed,
            reqIdCounter = reqCounter.incrementAndGet()
        )
        return executeBatchPost(accountId, rebuilt)
            ?.takeUnless { it.startsWith("<!") || it.startsWith("<html", ignoreCase = true) }
    }

    private fun executeBatchPost(accountId: String, built: com.example.gemini.protocol.BuiltStreamRequest): String? {
        val client = httpClientForAccount(accountId)
        val req = Request.Builder()
            .url(built.url)
            .post(built.encodedBody.toRequestBody("application/x-www-form-urlencoded;charset=utf-8".toMediaType()))
            .apply { built.headers.forEach { (k, v) -> header(k, v) } }
            .build()
        return runCatching {
            client.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) resp.body?.string() else null
            }
        }.getOrNull()
    }

    override fun close() {
        tokensByAccount.clear()
        clientsByAccount.values.forEach { c ->
            runCatching { c.dispatcher.cancelAll() }
            runCatching { c.connectionPool.evictAll() }
        }
        clientsByAccount.clear()
    }

    private suspend fun ensureTokens(accountId: String): BootstrapTokens? {
        val mutex = tokenMutexByAccount.getOrPut(accountId) { Mutex() }
        return mutex.withLock {
            val cached = tokensByAccount[accountId]
            if (cached != null && System.currentTimeMillis() - cached.fetchedAtMillis < 30 * 60_000L) {
                return@withLock cached
            }
            when (val res = fetchBootstrapTokens(accountId, forceRefresh = true)) {
                is BootstrapParseResult.Success -> res.tokens
                else -> null
            }
        }
    }

    private fun fetchBootstrapTokens(accountId: String, forceRefresh: Boolean): BootstrapParseResult {
        if (!forceRefresh) {
            tokensByAccount[accountId]?.let { return BootstrapParseResult.Success(it) }
        }
        val client = httpClientForAccount(accountId).newBuilder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .build()
        val req = Request.Builder().url(GeminiProtocolConstants.ENDPOINT_APP).get().build()
        return runCatching {
            client.newCall(req).execute().use { resp ->
                val html = resp.body?.string().orEmpty()
                val parsed = BootstrapParser.parse(html, resp.request.url.toString())
                if (parsed is BootstrapParseResult.Success) {
                    tokensByAccount[accountId] = parsed.tokens
                }
                parsed
            }
        }.getOrElse { err ->
            BootstrapParseResult.Failure(
                code = GeminiErrorCode.NETWORK,
                message = "Could not reach gemini.google.com: ${err.message ?: "network error"}",
                redactedSample = ProtocolRedactor.redact(err.message.orEmpty())
            )
        }
    }

    private fun captureRotatedSetCookies(accountId: String, setCookieHeaders: List<String>) {
        val updates = extractSetCookiePairs(setCookieHeaders)
        if (updates.isNotEmpty()) {
            vault.mergeRotatedCookies(accountId, updates)
        }
    }

    companion object {
        private const val USAGE_REFRESH_COOLDOWN_MS = 90_000L
    }
}
