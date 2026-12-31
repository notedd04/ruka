package com.example.gemini.android

import android.content.Context
import android.net.Uri
import android.util.Base64
import android.util.Base64InputStream
import com.example.core.stability.MemoryPressureRegistry
import com.example.gemini.protocol.GeminiMediaItem
import com.example.gemini.protocol.GeminiMediaKind
import com.example.gemini.protocol.GeminiTextSanitizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.BufferedReader
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/**
 * Localhost HTTP/1.1 streaming proxy (`http://127.0.0.1:<port>/stream/<token>`) supporting HTTP
 * Range requests through the session-authenticated OkHttpClient, paired with a size-capped LRU
 * temporary cache, durable `aio-media-ref://` metadata persistence across restarts, and strict
 * per-account cache scoping.
 */
class LocalMediaStreamingProxy(
    context: Context,
    private val webClient: WebSessionGeminiClient,
    private val diagnostics: DiagnosticsLogger,
    private var maxCacheBytes: Long = 64L * 1024L * 1024L
) {
    private val appContext = context.applicationContext
    private val cacheDir = File(appContext.cacheDir, "aio_web_media").apply { mkdirs() }
    private val savedDir = File(appContext.filesDir, "aio_saved_media").apply { mkdirs() }
    private val durableRefsFile = File(appContext.filesDir, "aio_media_refs.json")

    private data class RegisteredMedia(
        val accountId: String,
        val item: GeminiMediaItem,
        val registeredAtMillis: Long = System.currentTimeMillis()
    )

    internal sealed interface ByteRangeResult {
        data class Partial(val start: Long, val end: Long) : ByteRangeResult
        data object Unsatisfiable : ByteRangeResult
    }

    private val registryLock = Any()
    private val registry = object : LinkedHashMap<String, RegisteredMedia>(256, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, RegisteredMedia>?): Boolean {
            return size > MAX_REGISTRY_ENTRIES
        }
    }

    private val durableRefsLock = Any()
    private val durableRefs = LinkedHashMap<String, RegisteredMedia>()
    private val durableTokens = LinkedHashMap<String, String>() // token -> "$accountId::$mediaId"
    private var lastDurableRefsModified = -1L
    private var lastDurableRefsLength = -1L

    private val inFlightFetches = ConcurrentHashMap<String, CompletableFuture<File>>()

    private val serverLock = Any()
    private val executor = Executors.newCachedThreadPool { r ->
        Thread(r, "aio-media-proxy").apply { isDaemon = true }
    }

    @Volatile
    private var serverSocket: ServerSocket? = null

    @Volatile
    private var acceptThread: Thread? = null

    @Volatile
    private var port: Int = -1

    init {
        loadDurableRefsFromDisk()
        MemoryPressureRegistry.register {
            trimCacheTo(maxCacheBytes / 2)
        }
    }

    fun updateCacheCapMb(capMb: Int) {
        maxCacheBytes = capMb.coerceIn(16, 512) * 1024L * 1024L
        trimCacheTo(maxCacheBytes)
    }

    /**
     * Returns a stable durable reference URI (`aio-media-ref://<accountId>/<mediaId>`)
     * that can re-bind cleanly to a fresh localhost proxy token after process restart.
     */
    fun buildDurableRef(accountId: String, mediaId: String): String {
        val acc = Uri.encode(accountId.ifBlank { "default" })
        val mid = Uri.encode(mediaId)
        return "aio-media-ref://$acc/$mid"
    }

    /**
     * Re-binds a dead/cross-process `http://127.0.0.1:<oldPort>/stream/<token>`, `http://localhost:...`,
     * or `aio-media-ref://` URI from markdown onto the current process's active proxy server.
     */
    fun resolvePlayableUrlFromMarkdown(sourceUrl: String, accountIdHint: String = ""): String {
        val trimmed = sourceUrl.trim()
        if (trimmed.isEmpty()) return trimmed
        if (trimmed.startsWith("aio-audio://") || trimmed.startsWith("aio-media://") ||
            trimmed.startsWith("file://") || trimmed.startsWith("/")
        ) {
            return trimmed
        }
        val isLocal = isLoopbackProxyUrl(trimmed)
        val isRef = trimmed.startsWith("aio-media-ref://")
        if (!isLocal && !isRef) return trimmed

        if (isLocal) {
            val activePort = port
            val urlPort = extractLoopbackPort(trimmed)
            val token = extractStreamToken(trimmed)
            if (activePort > 0 && urlPort == activePort && token.isNotBlank() && lookupRegisteredMedia(token) != null) {
                return trimmed
            }
            val durable = if (token.isNotBlank()) findDurableByToken(token) else null
            if (durable != null) {
                return registerLiveToken(durable.accountId, durable.item, persistTokenMapping = false)
            }
        } else {
            val durable = resolveDurableRef(trimmed)
            if (durable != null) {
                return registerLiveToken(durable.accountId, durable.item, persistTokenMapping = false)
            }
        }
        return if (accountIdHint.isNotBlank() && isLocal) trimmed else trimmed
    }

    /** Registers a media reference and returns a live localhost URL safe for players & WebViews. */
    fun registerPlayableUrl(
        accountId: String,
        item: GeminiMediaItem,
        invalidateCache: Boolean = false
    ): String {
        val normUrl = GeminiTextSanitizer.normalizeCandidateMediaUrl(item.url)
        val normItem = if (normUrl != item.url && normUrl.isNotBlank()) item.copy(url = normUrl) else item
        if (normItem.url.startsWith("aio-audio://") || normItem.url.startsWith("aio-media://")) {
            return normItem.url
        }

        // Handle stale localhost URLs from a prior/worker process or durable aio-media-ref:// URIs.
        val (effectiveAccount, resolvedItem) = resolveAccountAndItem(accountId, normItem)

        if (invalidateCache) {
            runCatching { accountCacheFile(effectiveAccount, resolvedItem.id).delete() }
            runCatching { accountMimeFile(effectiveAccount, resolvedItem.id).delete() }
        }

        if (isLoopbackProxyUrl(normItem.url)) {
            val activePort = port
            val urlPort = extractLoopbackPort(normItem.url)
            val existingTok = extractStreamToken(normItem.url)
            if (activePort > 0 && urlPort == activePort && existingTok.isNotBlank() &&
                lookupRegisteredMedia(existingTok) != null && !invalidateCache
            ) {
                return normItem.url
            }
        }

        if (isLoopbackProxyUrl(resolvedItem.url)) {
            val cached = accountCacheFile(effectiveAccount, resolvedItem.id)
            if (!cached.exists() || cached.length() <= 0L) {
                val durableFallback = findDurableEntryAnyAccount(effectiveAccount, resolvedItem.id)
                if (durableFallback != null && !isLoopbackProxyUrl(durableFallback.item.url)) {
                    return registerLiveToken(durableFallback.accountId, durableFallback.item)
                }
            }
            // Do not persist a dead loopback URL back into durable refs or wrap it with a new random token.
            return registerLiveToken(effectiveAccount, resolvedItem, persistTokenMapping = false)
        }

        if (!isLoopbackProxyUrl(resolvedItem.url) && !resolvedItem.url.startsWith("aio-media-ref://")) {
            persistDurableEntry(effectiveAccount, resolvedItem)
        }
        return registerLiveToken(effectiveAccount, resolvedItem)
    }

    /** Resolves and materializes remote/proxy/durable media to a cached local File using single-flight coalescing. */
    suspend fun ensureMediaCached(
        accountId: String,
        item: GeminiMediaItem,
        forceRefresh: Boolean = false
    ): Result<File> =
        withContext(Dispatchers.IO) {
            runCatching {
                val normUrl = GeminiTextSanitizer.normalizeCandidateMediaUrl(item.url)
                val normItem = if (normUrl != item.url && normUrl.isNotBlank()) item.copy(url = normUrl) else item
                val (effectiveAccount, resolvedItem) = resolveAccountAndItem(accountId, normItem)
                if (forceRefresh) {
                    runCatching { accountCacheFile(effectiveAccount, resolvedItem.id).delete() }
                    runCatching { accountMimeFile(effectiveAccount, resolvedItem.id).delete() }
                }
                if (!isLoopbackProxyUrl(resolvedItem.url) && !resolvedItem.url.startsWith("aio-media-ref://")) {
                    persistDurableEntry(effectiveAccount, resolvedItem)
                }
                materializeToCacheSingleFlight(effectiveAccount, resolvedItem)
            }
        }

    /** Non-blocking lookup for an already cached file on disk if present. */
    fun resolveCachedMediaFile(accountId: String, urlOrRef: String, mediaIdHint: String = ""): File? {
        val dummy = GeminiMediaItem(
            id = mediaIdHint.ifBlank { "media_${urlOrRef.hashCode().toUInt()}" },
            kind = GeminiMediaKind.AUDIO,
            url = urlOrRef
        )
        val (effectiveAccount, resolvedItem) = resolveAccountAndItem(accountId, dummy)
        val candidate = accountCacheFile(effectiveAccount, resolvedItem.id)
        return candidate.takeIf { it.exists() && it.length() > 0L }
    }

    private fun resolveAccountAndItem(accountId: String, item: GeminiMediaItem): Pair<String, GeminiMediaItem> {
        var resolvedAccount = accountId.trim()
        val resolvedItem: GeminiMediaItem = when {
            item.url.startsWith("aio-media-ref://") -> {
                val dur = resolveDurableRef(item.url)
                if (dur != null) {
                    if (resolvedAccount.isBlank()) resolvedAccount = dur.accountId
                    dur.item
                } else item
            }
            isLoopbackProxyUrl(item.url) -> {
                val token = extractStreamToken(item.url)
                val existing = if (token.isNotBlank()) lookupRegisteredMedia(token) else null
                if (existing != null && !isLoopbackProxyUrl(existing.item.url)) {
                    if (resolvedAccount.isBlank()) resolvedAccount = existing.accountId
                    existing.item
                } else {
                    val fromToken = if (token.isNotBlank()) findDurableByToken(token) else null
                    val fromDurable = fromToken ?: findDurableEntryAnyAccount(resolvedAccount, item.id)
                    if (fromDurable != null) {
                        if (resolvedAccount.isBlank()) resolvedAccount = fromDurable.accountId
                        fromDurable.item
                    } else item
                }
            }
            else -> item
        }
        return resolvedAccount.ifBlank { "default" } to resolvedItem
    }

    private fun stableTokenFor(accountId: String, item: GeminiMediaItem): String =
        sha256Hex("${accountId.ifBlank { "default" }}::${item.id}").take(32)

    private fun registerLiveToken(
        accountId: String,
        item: GeminiMediaItem,
        persistTokenMapping: Boolean = true
    ): String {
        val currentPort = ensureStarted()
        val token = if (!isLoopbackProxyUrl(item.url) && !item.url.startsWith("aio-media-ref://") && item.id.isNotBlank()) {
            stableTokenFor(accountId, item)
        } else {
            val incomingTok = extractStreamToken(item.url)
            incomingTok.ifBlank { stableTokenFor(accountId, item) }
        }
        val now = System.currentTimeMillis()
        synchronized(registryLock) {
            pruneExpiredLocked(now)
            registry[token] = RegisteredMedia(accountId, item, now)
        }
        if (persistTokenMapping && !isLoopbackProxyUrl(item.url) && !item.url.startsWith("aio-media-ref://")) {
            persistTokenMapping(token, "$accountId::${item.id}")
        }
        return "http://127.0.0.1:$currentPort/stream/$token"
    }

    private fun lookupRegisteredMedia(token: String): RegisteredMedia? {
        val now = System.currentTimeMillis()
        synchronized(registryLock) {
            pruneExpiredLocked(now)
            val entry = registry[token] ?: return null
            if (now - entry.registeredAtMillis > TOKEN_TTL_MS) {
                registry.remove(token)
                return null
            }
            return entry
        }
    }

    private fun pruneExpiredLocked(nowMillis: Long) {
        val iter = registry.entries.iterator()
        while (iter.hasNext()) {
            val e = iter.next()
            if (nowMillis - e.value.registeredAtMillis > TOKEN_TTL_MS) {
                iter.remove()
            }
        }
    }

    fun cacheUsedBytes(): Long =
        cacheDir.listFiles()?.filter { it.isFile }?.sumOf { it.length() } ?: 0L

    fun savedUsedBytes(): Long =
        savedDir.listFiles()?.filter { it.isFile }?.sumOf { it.length() } ?: 0L

    fun clearCache() {
        synchronized(registryLock) {
            registry.clear()
        }
        cacheDir.listFiles()?.forEach { runCatching { it.delete() } }
    }

    fun clearForAccount(accountId: String) {
        val normalized = accountId.ifBlank { "default" }
        val accPrefix = "${accountHash(normalized)}_"
        synchronized(registryLock) {
            val it = registry.entries.iterator()
            while (it.hasNext()) {
                if (it.next().value.accountId == normalized) {
                    it.remove()
                }
            }
        }
        synchronized(durableRefsLock) {
            val prefix = "$normalized::"
            val keysToRemove = durableRefs.keys.filter { it.startsWith(prefix) }
            if (keysToRemove.isNotEmpty()) {
                keysToRemove.forEach { durableRefs.remove(it) }
                writeDurableRefsToDiskLocked()
            }
        }
        cacheDir.listFiles()?.forEach { file ->
            if (file.isFile && file.name.startsWith(accPrefix)) {
                runCatching { file.delete() }
            }
        }
    }

    fun clearAllForSignOut() {
        clearCache()
        synchronized(durableRefsLock) {
            durableRefs.clear()
            runCatching { durableRefsFile.delete() }
        }
    }

    /** Explicitly downloads or copies a media item into permanent storage ONLY on user Save tap. */
    suspend fun saveMediaToProjectOrDownloads(
        accountId: String,
        item: GeminiMediaItem,
        targetDir: File = savedDir
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            targetDir.mkdirs()
            val token = extractStreamToken(item.url)
            val reg = when {
                token.isNotBlank() -> lookupRegisteredMedia(token) ?: findDurableByToken(token)
                item.url.startsWith("aio-media-ref://") -> resolveDurableRef(item.url)
                else -> findDurableEntryAnyAccount(accountId.trim(), item.id)
            }
            val effectiveItem = reg?.item ?: item
            val effectiveAccountId = (reg?.accountId?.takeIf { it.isNotBlank() } ?: accountId).ifBlank { "default" }
            val ext = guessExtension(effectiveItem)
            val safeName = effectiveItem.title.replace(Regex("[^A-Za-z0-9._-]"), "_")
                .ifBlank { "gemini_${effectiveItem.id}" }
            val outFile = File(targetDir, if (safeName.endsWith(".$ext")) safeName else "$safeName.$ext")

            if (effectiveItem.url.startsWith("data:", ignoreCase = true)) {
                val b64Part = effectiveItem.url.substringAfter("base64,", "")
                val tmp = File(targetDir, "${outFile.name}.tmp")
                var totalDecoded = 0L
                Base64InputStream(ByteArrayInputStream(b64Part.toByteArray(Charsets.US_ASCII)), Base64.DEFAULT).use { decIn ->
                    FileOutputStream(tmp).use { fos ->
                        val buf = ByteArray(16 * 1024)
                        while (true) {
                            val n = decIn.read(buf)
                            if (n < 0) break
                            totalDecoded += n
                            if (totalDecoded > MAX_DATA_URI_DECODED_BYTES) {
                                error("Decoded data URI exceeds ${MAX_DATA_URI_DECODED_BYTES / (1024 * 1024)} MB safety cap")
                            }
                            fos.write(buf, 0, n)
                        }
                        fos.flush()
                        runCatching { fos.fd.sync() }
                    }
                }
                if (!tmp.renameTo(outFile)) {
                    tmp.copyTo(outFile, overwrite = true)
                    tmp.delete()
                }
                return@runCatching outFile
            }

            val cached = accountCacheFile(effectiveAccountId, effectiveItem.id)
            if (cached.exists() && cached.length() > 0L) {
                val tmp = File(targetDir, "${outFile.name}.tmp")
                FileInputStream(cached).use { input ->
                    FileOutputStream(tmp).use { fos ->
                        input.copyTo(fos)
                        fos.flush()
                        runCatching { fos.fd.sync() }
                    }
                }
                if (!tmp.renameTo(outFile)) {
                    tmp.copyTo(outFile, overwrite = true)
                    tmp.delete()
                }
            } else {
                val normalizedUrl = GeminiTextSanitizer.normalizeCandidateMediaUrl(effectiveItem.url)
                if (!normalizedUrl.startsWith("http://") && !normalizedUrl.startsWith("https://")) {
                    error("Media source is not a valid network link")
                }
                val client = webClient.httpClientForAccount(effectiveAccountId)
                var lastError: Throwable? = null
                var succeeded = false
                for (attempt in 0 until 2) {
                    val tmp = File(targetDir, "${outFile.name}.tmp")
                    try {
                        val req = Request.Builder().url(normalizedUrl).get().build()
                        client.newCall(req).execute().use { resp ->
                            if (resp.code == 401 || resp.code == 403) {
                                error("Auth expired (HTTP ${resp.code})")
                            }
                            if (!resp.isSuccessful) error("HTTP ${resp.code}")
                            val cType = resp.header("Content-Type").orEmpty().lowercase()
                            if (cType.startsWith("text/html")) {
                                error("Session expired or auth redirect received (HTML response)")
                            }
                            val body = resp.body ?: error("Empty media body")
                            var total = 0L
                            val sample = ByteArray(256)
                            var sampleLen = 0
                            FileOutputStream(tmp).use { fos ->
                                body.byteStream().use { input ->
                                    val buf = ByteArray(16 * 1024)
                                    while (true) {
                                        val n = input.read(buf)
                                        if (n < 0) break
                                        if (sampleLen < sample.size) {
                                            val cp = minOf(n, sample.size - sampleLen)
                                            System.arraycopy(buf, 0, sample, sampleLen, cp)
                                            sampleLen += cp
                                        }
                                        fos.write(buf, 0, n)
                                        total += n
                                    }
                                    diagnostics.recordBytesTransferred(total)
                                }
                                fos.flush()
                                runCatching { fos.fd.sync() }
                            }
                            if (total <= 0L) error("Downloaded media file was empty")
                            val prefix = String(sample, 0, sampleLen, Charsets.UTF_8).trimStart().lowercase()
                            if (prefix.startsWith("<!doctype html") || prefix.startsWith("<html") || prefix.startsWith(")]}'")) {
                                error("Upstream returned HTML or error payload")
                            }
                        }
                        if (!tmp.renameTo(outFile)) {
                            tmp.copyTo(outFile, overwrite = true)
                            tmp.delete()
                        }
                        succeeded = true
                        break
                    } catch (t: Throwable) {
                        lastError = t
                        runCatching { tmp.delete() }
                        if (attempt == 0 && effectiveAccountId != "default") {
                            runCatching { webClient.rotateCookies(effectiveAccountId) }
                        }
                    }
                }
                if (!succeeded) throw lastError ?: IllegalStateException("Media fetch failed")
            }
            outFile
        }
    }

    fun shutdown() {
        synchronized(serverLock) {
            runCatching { serverSocket?.close() }
            serverSocket = null
            port = -1
            acceptThread = null
        }
    }

    private fun ensureStarted(): Int {
        synchronized(serverLock) {
            val existing = serverSocket
            val existingPort = port
            if (existing != null && !existing.isClosed && existingPort > 0) {
                return existingPort
            }
            val ss = ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"))
            val localPort = ss.localPort
            serverSocket = ss
            port = localPort
            val t = Thread({
                while (!ss.isClosed) {
                    val clientSock = runCatching { ss.accept() }.getOrNull() ?: break
                    executor.execute { handleClientSocket(clientSock, localPort) }
                }
            }, "aio-media-proxy-accept").apply {
                isDaemon = true
                start()
            }
            acceptThread = t
            return localPort
        }
    }

    private fun handleClientSocket(socket: Socket, expectedPort: Int) {
        socket.use { sock ->
            runCatching { sock.soTimeout = 45_000 }
            var responseOut: BufferedOutputStream? = null
            var wroteHeaders = false
            try {
                val reader = BufferedReader(InputStreamReader(BufferedInputStream(sock.getInputStream()), Charsets.UTF_8))
                val requestLine = reader.readLine() ?: return
                val parts = requestLine.split(' ')
                if (parts.size < 2) return
                val method = parts[0].trim().uppercase()
                val path = parts[1].substringBefore('?')
                val token = path.removePrefix("/stream/").trim()

                var rangeHeader: String? = null
                var hostHeader: String? = null
                while (true) {
                    val h = reader.readLine() ?: break
                    if (h.isBlank()) break
                    when {
                        h.startsWith("Range:", ignoreCase = true) -> rangeHeader = h.substringAfter(':').trim()
                        h.startsWith("Host:", ignoreCase = true) -> hostHeader = h.substringAfter(':').trim()
                    }
                }

                val out = BufferedOutputStream(sock.getOutputStream())
                responseOut = out

                if (method != "GET" && method != "HEAD") {
                    wroteHeaders = true
                    out.write("HTTP/1.1 405 Method Not Allowed\r\nAllow: GET, HEAD\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
                    out.flush()
                    return
                }
                val isHead = method == "HEAD"

                if (!isAllowedLocalHost(hostHeader, expectedPort)) {
                    wroteHeaders = true
                    out.write("HTTP/1.1 403 Forbidden\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
                    out.flush()
                    return
                }

                if (!path.startsWith("/stream/") || token.isBlank()) {
                    wroteHeaders = true
                    out.write("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
                    out.flush()
                    return
                }

                val reg = lookupRegisteredMedia(token) ?: findDurableByToken(token)
                if (reg == null) {
                    wroteHeaders = true
                    out.write("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
                    out.flush()
                    return
                }

                val (effectiveAccount, resolvedItem) = resolveAccountAndItem(reg.accountId, reg.item)
                val cached = materializeToCacheSingleFlight(effectiveAccount, resolvedItem)
                val sniffedMime = readCachedMime(effectiveAccount, resolvedItem.id)
                val mime = when {
                    !sniffedMime.isNullOrBlank() -> sniffedMime
                    resolvedItem.url.startsWith("data:", ignoreCase = true) ->
                        resolvedItem.url.substringAfter("data:").substringBefore(';').ifBlank {
                            resolvedItem.mimeType.ifBlank { "application/octet-stream" }
                        }
                    else -> resolvedItem.mimeType.ifBlank { "application/octet-stream" }
                }
                serveCachedFile(out, cached, mime, rangeHeader, isHead) {
                    wroteHeaders = true
                }
            } catch (t: Throwable) {
                if (!wroteHeaders) {
                    runCatching {
                        val isTooLarge = t is PayloadTooLargeException
                        val statusLine = if (isTooLarge) "HTTP/1.1 413 Payload Too Large" else "HTTP/1.1 502 Bad Gateway"
                        val body = (t.message ?: "Media proxy fetch failed.").toByteArray(Charsets.UTF_8)
                        responseOut?.write("$statusLine\r\nContent-Type: text/plain\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n".toByteArray())
                        responseOut?.write(body)
                        responseOut?.flush()
                    }
                }
            }
        }
    }

    private class PayloadTooLargeException(message: String) : IllegalStateException(message)

    /**
     * Downloads or decodes a media item to disk once using single-flight coalescing so
     * concurrent Range/HEAD requests share one upstream HTTP fetch and broken client sockets
     * never abort cache writes.
     */
    internal fun materializeToCacheSingleFlight(accountId: String, item: GeminiMediaItem): File {
        val effectiveAccount = accountId.ifBlank { "default" }
        val cached = accountCacheFile(effectiveAccount, item.id)
        if (cached.exists() && cached.length() > 0L) {
            return cached
        }

        val flightKey = "$effectiveAccount::${item.id}"
        while (true) {
            val existing = inFlightFetches[flightKey]
            if (existing != null) {
                return existing.get()
            }
            val promise = CompletableFuture<File>()
            val racer = inFlightFetches.putIfAbsent(flightKey, promise)
            if (racer != null) {
                return racer.get()
            }
            try {
                if (cached.exists() && cached.length() > 0L) {
                    promise.complete(cached)
                    return cached
                }
                val file = downloadOrDecodeToCacheFile(effectiveAccount, item, cached)
                promise.complete(file)
                return file
            } catch (t: Throwable) {
                promise.completeExceptionally(t)
                throw t
            } finally {
                inFlightFetches.remove(flightKey, promise)
            }
        }
    }

    private fun downloadOrDecodeToCacheFile(accountId: String, item: GeminiMediaItem, cached: File): File {
        cacheDir.mkdirs()
        if (item.url.startsWith("data:", ignoreCase = true)) {
            val b64 = item.url.substringAfter("base64,", "")
            val tmpCache = File(cacheDir, "${cached.name}.${UUID.randomUUID().toString().take(8)}.tmp")
            var decodedBytes = 0L
            try {
                Base64InputStream(ByteArrayInputStream(b64.toByteArray(Charsets.US_ASCII)), Base64.DEFAULT).use { decIn ->
                    FileOutputStream(tmpCache).use { fos ->
                        val buf = ByteArray(16 * 1024)
                        while (true) {
                            val n = decIn.read(buf)
                            if (n < 0) break
                            decodedBytes += n
                            if (decodedBytes > MAX_DATA_URI_DECODED_BYTES) {
                                throw PayloadTooLargeException("Media payload exceeds 25 MB limit.")
                            }
                            fos.write(buf, 0, n)
                        }
                        fos.flush()
                    }
                }
                if (decodedBytes <= 0L) error("Decoded data URI was empty")
                promoteTempToCache(tmpCache, cached)
                return cached
            } catch (t: Throwable) {
                runCatching { tmpCache.delete() }
                throw t
            }
        }

        val normalizedUrl = GeminiTextSanitizer.normalizeCandidateMediaUrl(item.url)
        if (isLoopbackProxyUrl(normalizedUrl) || normalizedUrl.startsWith("aio-media-ref://") ||
            (!normalizedUrl.startsWith("http://") && !normalizedUrl.startsWith("https://"))
        ) {
            error("Media source is not a valid network link")
        }

        val client = webClient.httpClientForAccount(accountId)
        var lastError: Throwable? = null
        var detectedMime: String? = null
        for (attempt in 0 until 2) {
            val tmpCache = File(cacheDir, "${cached.name}.${UUID.randomUUID().toString().take(8)}.tmp")
            try {
                val req = Request.Builder().url(normalizedUrl).get().build()
                client.newCall(req).execute().use { resp ->
                    if (resp.code == 401 || resp.code == 403) {
                        error("Auth expired (HTTP ${resp.code})")
                    }
                    if (!resp.isSuccessful) error("HTTP ${resp.code}")
                    val rawContentType = resp.header("Content-Type").orEmpty().substringBefore(';').trim().lowercase()
                    if (rawContentType.startsWith("text/html")) {
                        error("Upstream returned HTML auth.")
                    }
                    val bodyStream = resp.body?.byteStream() ?: error("Empty media body")
                    var transferred = 0L
                    val buf = ByteArray(16 * 1024)
                    val headerSample = ByteArray(256)
                    var headerSampleLen = 0
                    try {
                        FileOutputStream(tmpCache).use { fos ->
                            while (true) {
                                val n = bodyStream.read(buf)
                                if (n < 0) break
                                if (headerSampleLen < headerSample.size) {
                                    val copyLen = minOf(n, headerSample.size - headerSampleLen)
                                    System.arraycopy(buf, 0, headerSample, headerSampleLen, copyLen)
                                    headerSampleLen += copyLen
                                }
                                fos.write(buf, 0, n)
                                transferred += n
                            }
                            fos.flush()
                        }
                    } finally {
                        diagnostics.recordBytesTransferred(transferred)
                    }
                    if (transferred <= 0L) error("Downloaded media file was empty")
                    val prefixText = String(headerSample, 0, headerSampleLen, Charsets.UTF_8).trimStart().lowercase()
                    if (prefixText.startsWith("<!doctype html") ||
                        prefixText.startsWith("<html") ||
                        prefixText.startsWith(")]}'")
                    ) {
                        error("Upstream returned HTML error page.")
                    }
                    if ((rawContentType.startsWith("application/json") || rawContentType.startsWith("text/plain")) &&
                        (prefixText.startsWith("{") || prefixText.startsWith("[") || prefixText.contains("unauthorized"))
                    ) {
                        error("Upstream returned non-media text response.")
                    }
                    detectedMime = sniffMimeFromHeaderAndBytes(rawContentType, headerSample, headerSampleLen)
                    val expectsAudio = item.kind == GeminiMediaKind.AUDIO ||
                        item.kind == GeminiMediaKind.MUSIC ||
                        item.kind == GeminiMediaKind.VOICEOVER ||
                        item.kind == GeminiMediaKind.PODCAST
                    if (expectsAudio && detectedMime?.startsWith("image/") == true) {
                        error("Expected audio stream but received image (${detectedMime})")
                    }
                    if (item.kind == GeminiMediaKind.IMAGE && (detectedMime?.startsWith("audio/") == true || detectedMime?.startsWith("video/") == true)) {
                        error("Expected image but received ${detectedMime}")
                    }
                }
                promoteTempToCache(tmpCache, cached)
                if (!detectedMime.isNullOrBlank()) {
                    writeCachedMime(accountId, item.id, detectedMime)
                }
                return cached
            } catch (t: Throwable) {
                lastError = t
                runCatching { tmpCache.delete() }
                val isMismatch = t.message?.startsWith("Expected ") == true
                if (isMismatch) break
                if (attempt == 0 && accountId != "default") {
                    runBlocking { runCatching { webClient.rotateCookies(accountId) } }
                }
            }
        }
        throw lastError ?: IllegalStateException("Media fetch failed")
    }

    private fun promoteTempToCache(tmpCache: File, cached: File) {
        if (cached.exists()) runCatching { cached.delete() }
        if (!tmpCache.renameTo(cached)) {
            tmpCache.copyTo(cached, overwrite = true)
            runCatching { tmpCache.delete() }
        }
        trimCacheTo(maxCacheBytes)
    }

    private fun serveCachedFile(
        out: BufferedOutputStream,
        cached: File,
        mime: String,
        rangeHeader: String?,
        isHead: Boolean,
        markHeadersWritten: () -> Unit
    ) {
        val len = cached.length()
        if (!rangeHeader.isNullOrBlank()) {
            when (val parsed = parseByteRangeHeader(rangeHeader, len)) {
                is ByteRangeResult.Unsatisfiable -> {
                    val hdr = buildString {
                        append("HTTP/1.1 416 Range Not Satisfiable\r\n")
                        append("Content-Range: bytes */$len\r\n")
                        append("Content-Length: 0\r\n")
                        append("Accept-Ranges: bytes\r\n")
                        append("Connection: close\r\n\r\n")
                    }
                    markHeadersWritten()
                    out.write(hdr.toByteArray())
                    out.flush()
                    return
                }
                is ByteRangeResult.Partial -> {
                    val chunkLen = parsed.end - parsed.start + 1L
                    val hdr = buildString {
                        append("HTTP/1.1 206 Partial Content\r\n")
                        append("Content-Type: $mime\r\n")
                        append("Content-Range: bytes ${parsed.start}-${parsed.end}/$len\r\n")
                        append("Content-Length: $chunkLen\r\n")
                        append("Accept-Ranges: bytes\r\n")
                        append("Connection: close\r\n\r\n")
                    }
                    markHeadersWritten()
                    out.write(hdr.toByteArray())
                    if (!isHead) {
                        FileInputStream(cached).use { fis ->
                            skipExact(fis, parsed.start)
                            var remaining = chunkLen
                            val buf = ByteArray(16 * 1024)
                            while (remaining > 0L) {
                                val n = fis.read(buf, 0, minOf(buf.size.toLong(), remaining).toInt())
                                if (n < 0) break
                                out.write(buf, 0, n)
                                remaining -= n
                            }
                        }
                    }
                    out.flush()
                    return
                }
            }
        }

        val hdr = buildString {
            append("HTTP/1.1 200 OK\r\n")
            append("Content-Type: $mime\r\n")
            append("Content-Length: $len\r\n")
            append("Accept-Ranges: bytes\r\n")
            append("Connection: close\r\n\r\n")
        }
        markHeadersWritten()
        out.write(hdr.toByteArray())
        if (!isHead) {
            FileInputStream(cached).use { it.copyTo(out) }
        }
        out.flush()
    }

    internal fun accountCacheFile(accountId: String, mediaId: String): File {
        val accHash = accountHash(accountId)
        val itemHash = sha256Hex("${accountId.ifBlank { "default" }}:$mediaId").take(32)
        return File(cacheDir, "${accHash}_${itemHash}.bin")
    }

    private fun accountMimeFile(accountId: String, mediaId: String): File {
        val accHash = accountHash(accountId)
        val itemHash = sha256Hex("${accountId.ifBlank { "default" }}:$mediaId").take(32)
        return File(cacheDir, "${accHash}_${itemHash}.mime")
    }

    private fun readCachedMime(accountId: String, mediaId: String): String? = runCatching {
        val f = accountMimeFile(accountId, mediaId)
        if (f.exists()) f.readText(Charsets.UTF_8).trim().takeIf { it.isNotBlank() } else null
    }.getOrNull()

    private fun writeCachedMime(accountId: String, mediaId: String, mime: String) {
        runCatching {
            accountMimeFile(accountId, mediaId).writeText(mime, Charsets.UTF_8)
        }
    }

    private fun sniffMimeFromHeaderAndBytes(headerMime: String, sample: ByteArray, len: Int): String? {
        if (headerMime.startsWith("image/") || headerMime.startsWith("audio/") || headerMime.startsWith("video/")) {
            return headerMime
        }
        if (len >= 12) {
            if (sample[0] == 'R'.code.toByte() && sample[1] == 'I'.code.toByte() &&
                sample[2] == 'F'.code.toByte() && sample[3] == 'F'.code.toByte()
            ) {
                val sub = String(sample, 8, 4, Charsets.US_ASCII)
                if (sub == "WAVE") return "audio/wav"
                if (sub == "WEBP") return "image/webp"
            }
            if (sample[4] == 'f'.code.toByte() && sample[5] == 't'.code.toByte() &&
                sample[6] == 'y'.code.toByte() && sample[7] == 'p'.code.toByte()
            ) {
                val brand = String(sample, 8, 4, Charsets.US_ASCII)
                return if (brand.startsWith("M4A", ignoreCase = true) || brand.startsWith("M4B", ignoreCase = true)) {
                    "audio/mp4"
                } else {
                    "video/mp4"
                }
            }
        }
        if (len >= 6) {
            val sig6 = String(sample, 0, 6, Charsets.US_ASCII)
            if (sig6 == "GIF87a" || sig6 == "GIF89a") return "image/gif"
        }
        if (len >= 4) {
            if (sample[0] == 'O'.code.toByte() && sample[1] == 'g'.code.toByte() &&
                sample[2] == 'g'.code.toByte() && sample[3] == 'S'.code.toByte()
            ) return "audio/ogg"
            if (sample[0] == 'f'.code.toByte() && sample[1] == 'L'.code.toByte() &&
                sample[2] == 'a'.code.toByte() && sample[3] == 'C'.code.toByte()
            ) return "audio/flac"
            if (sample[0] == 0x89.toByte() && sample[1] == 0x50.toByte() &&
                sample[2] == 0x4E.toByte() && sample[3] == 0x47.toByte()
            ) return "image/png"
        }
        if (len >= 3) {
            if (sample[0] == 'I'.code.toByte() && sample[1] == 'D'.code.toByte() && sample[2] == '3'.code.toByte()) {
                return "audio/mpeg"
            }
            if (sample[0] == 0xFF.toByte() && sample[1] == 0xD8.toByte() && sample[2] == 0xFF.toByte()) {
                return "image/jpeg"
            }
        }
        if (len >= 2 && sample[0] == 0xFF.toByte()) {
            val b1 = sample[1].toInt() and 0xFF
            if ((b1 and 0xF6) == 0xF0) return "audio/aac"
            if ((b1 and 0xE0) == 0xE0) return "audio/mpeg"
        }
        return null
    }

    private fun accountHash(accountId: String): String =
        sha256Hex(accountId.ifBlank { "default" }).take(16)

    private fun persistDurableEntry(accountId: String, item: GeminiMediaItem) {
        val key = "$accountId::${item.id}"
        synchronized(durableRefsLock) {
            ensureDurableRefsFreshLocked()
            val prev = durableRefs[key]
            if (prev != null && prev.item == item && prev.accountId == accountId && durableRefsFile.exists()) {
                return
            }
            if (durableRefs.size >= MAX_DURABLE_REFS && !durableRefs.containsKey(key)) {
                val oldestKey = durableRefs.keys.firstOrNull()
                if (oldestKey != null) durableRefs.remove(oldestKey)
            }
            durableRefs[key] = RegisteredMedia(accountId, item)
            writeDurableRefsToDiskLocked()
        }
    }

    private fun persistTokenMapping(token: String, refKey: String) {
        if (token.isBlank() || refKey.isBlank()) return
        synchronized(durableRefsLock) {
            ensureDurableRefsFreshLocked()
            if (durableTokens[token] == refKey && durableRefsFile.exists()) {
                return
            }
            if (durableTokens.size >= MAX_DURABLE_TOKENS && !durableTokens.containsKey(token)) {
                val oldest = durableTokens.keys.firstOrNull()
                if (oldest != null) durableTokens.remove(oldest)
            }
            durableTokens[token] = refKey
            writeDurableRefsToDiskLocked()
        }
    }

    private fun findDurableEntry(accountId: String, mediaId: String): RegisteredMedia? {
        synchronized(durableRefsLock) {
            ensureDurableRefsFreshLocked()
            val key = "$accountId::$mediaId"
            durableRefs[key]?.let { return it }
            loadDurableRefsFromDiskLocked(mergeWithInMemory = true)
            return durableRefs[key]
        }
    }

    private fun findDurableEntryAnyAccount(accountId: String, mediaId: String): RegisteredMedia? {
        synchronized(durableRefsLock) {
            ensureDurableRefsFreshLocked()
            fun lookupInMemory(): RegisteredMedia? {
                if (accountId.isNotBlank()) {
                    durableRefs["$accountId::$mediaId"]?.let { return it }
                }
                if (mediaId.isBlank()) return null
                val suffix = "::$mediaId"
                return durableRefs.entries.firstOrNull { it.key.endsWith(suffix) }?.value
            }
            lookupInMemory()?.let { return it }
            loadDurableRefsFromDiskLocked(mergeWithInMemory = true)
            return lookupInMemory()
        }
    }

    private fun findDurableByToken(token: String): RegisteredMedia? {
        synchronized(durableRefsLock) {
            ensureDurableRefsFreshLocked()
            val existingRefKey = durableTokens[token]
            val existing = existingRefKey?.let { durableRefs[it] }
            if (existing != null) return existing
            loadDurableRefsFromDiskLocked(mergeWithInMemory = true)
            val refreshedKey = durableTokens[token] ?: return null
            return durableRefs[refreshedKey]
        }
    }

    private fun resolveDurableRef(uri: String): RegisteredMedia? {
        val stripped = uri.removePrefix("aio-media-ref://")
        val acc = Uri.decode(stripped.substringBefore('/'))
        val mid = Uri.decode(stripped.substringAfter('/', ""))
        if (acc.isBlank() || mid.isBlank()) return null
        return findDurableEntry(acc, mid) ?: findDurableEntryAnyAccount("", mid)
    }

    private fun ensureDurableRefsFreshLocked() {
        if (!durableRefsFile.exists()) return
        val curMod = durableRefsFile.lastModified()
        val curLen = durableRefsFile.length()
        if (curMod != lastDurableRefsModified || curLen != lastDurableRefsLength) {
            loadDurableRefsFromDiskLocked(mergeWithInMemory = true)
        }
    }

    private fun loadDurableRefsFromDisk() {
        synchronized(durableRefsLock) {
            loadDurableRefsFromDiskLocked(mergeWithInMemory = false)
        }
    }

    private fun loadDurableRefsFromDiskLocked(mergeWithInMemory: Boolean = false) {
        if (!durableRefsFile.exists()) return
        runCatching {
            val root = JSONObject(durableRefsFile.readText(Charsets.UTF_8))
            val refsObj = root.optJSONObject("refs") ?: root
            val tokensObj = root.optJSONObject("tokens")
            val nextRefs = LinkedHashMap<String, RegisteredMedia>()
            val keys = refsObj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                if (k == "refs" || k == "tokens") continue
                val obj = refsObj.optJSONObject(k) ?: continue
                val acc = obj.optString("accountId").ifBlank { "default" }
                val id = obj.optString("id")
                val url = obj.optString("url")
                if (id.isNotBlank() && url.isNotBlank()) {
                    val kind = runCatching { GeminiMediaKind.valueOf(obj.optString("kind", GeminiMediaKind.IMAGE.name)) }
                        .getOrDefault(GeminiMediaKind.IMAGE)
                    nextRefs[k] = RegisteredMedia(
                        accountId = acc,
                        item = GeminiMediaItem(
                            id = id,
                            kind = kind,
                            url = url,
                            title = obj.optString("title"),
                            mimeType = obj.optString("mimeType"),
                            coverArtUrl = obj.optString("coverArtUrl"),
                            altText = obj.optString("altText")
                        ),
                        registeredAtMillis = obj.optLong("registeredAtMillis", System.currentTimeMillis())
                    )
                }
            }
            if (mergeWithInMemory) {
                nextRefs.forEach { (k, v) -> durableRefs.putIfAbsent(k, v) }
            } else {
                durableRefs.clear()
                durableRefs.putAll(nextRefs)
            }
            if (tokensObj != null) {
                if (!mergeWithInMemory) durableTokens.clear()
                val tKeys = tokensObj.keys()
                while (tKeys.hasNext()) {
                    val tok = tKeys.next()
                    val refKey = tokensObj.optString(tok, "")
                    if (tok.isNotBlank() && refKey.isNotBlank()) {
                        if (mergeWithInMemory) durableTokens.putIfAbsent(tok, refKey)
                        else durableTokens[tok] = refKey
                    }
                }
            }
            lastDurableRefsModified = durableRefsFile.lastModified()
            lastDurableRefsLength = durableRefsFile.length()
        }
    }

    private fun writeDurableRefsToDiskLocked() {
        runCatching {
            durableRefsFile.parentFile?.mkdirs()
            val lockFile = File(durableRefsFile.parentFile, "${durableRefsFile.name}.lock")
            java.io.RandomAccessFile(lockFile, "rw").use { raf ->
                val channel = raf.channel
                val fileLock = runCatching { channel.lock() }.getOrNull()
                try {
                    // Merge any entries written concurrently by :workstation_engine before saving.
                    if (durableRefsFile.exists()) {
                        loadDurableRefsFromDiskLocked(mergeWithInMemory = true)
                    }
                    val refsObj = JSONObject()
                    durableRefs.forEach { (k, reg) ->
                        refsObj.put(k, JSONObject().apply {
                            put("accountId", reg.accountId)
                            put("id", reg.item.id)
                            put("kind", reg.item.kind.name)
                            put("url", reg.item.url)
                            put("title", reg.item.title)
                            put("mimeType", reg.item.mimeType)
                            put("coverArtUrl", reg.item.coverArtUrl)
                            put("altText", reg.item.altText)
                            put("registeredAtMillis", reg.registeredAtMillis)
                        })
                    }
                    val tokensObj = JSONObject()
                    durableTokens.forEach { (tok, refKey) ->
                        tokensObj.put(tok, refKey)
                    }
                    val root = JSONObject().apply {
                        put("refs", refsObj)
                        put("tokens", tokensObj)
                    }
                    val uniqueSuffix = "${android.os.Process.myPid()}_${Thread.currentThread().id}_${System.nanoTime()}"
                    val tmp = File(durableRefsFile.parentFile, "${durableRefsFile.name}.$uniqueSuffix.tmp")
                    FileOutputStream(tmp).use { fos ->
                        fos.write(root.toString().toByteArray(Charsets.UTF_8))
                        fos.flush()
                        runCatching { fos.fd.sync() }
                    }
                    if (!tmp.renameTo(durableRefsFile)) {
                        tmp.copyTo(durableRefsFile, overwrite = true)
                        tmp.delete()
                    }
                    lastDurableRefsModified = durableRefsFile.lastModified()
                    lastDurableRefsLength = durableRefsFile.length()
                } finally {
                    runCatching { fileLock?.release() }
                }
            }
        }
    }

    private fun isLoopbackProxyUrl(url: String): Boolean {
        val low = url.trim().lowercase()
        return (low.startsWith("http://127.0.0.1:") || low.startsWith("http://localhost:")) &&
            low.contains("/stream/")
    }

    private fun extractLoopbackPort(url: String): Int? {
        val lower = url.trim().lowercase()
        return when {
            lower.startsWith("http://127.0.0.1:") -> url.substringAfter("http://127.0.0.1:").substringBefore('/').toIntOrNull()
            lower.startsWith("http://localhost:") -> url.substringAfter("http://localhost:").substringBefore('/').toIntOrNull()
            else -> null
        }
    }

    private fun extractStreamToken(url: String): String {
        if (!url.contains("/stream/")) return ""
        return url.substringAfter("/stream/", "").substringBefore('?').substringBefore('#').trim()
    }

    private fun trimCacheTo(limitBytes: Long) {
        val files = cacheDir.listFiles()?.filter { it.isFile }?.sortedBy { it.lastModified() } ?: return
        var total = files.sumOf { it.length() }
        for (f in files) {
            if (total <= limitBytes) break
            val sz = f.length()
            if (f.delete()) total -= sz
        }
    }

    private fun guessExtension(item: GeminiMediaItem): String {
        val m = item.mimeType.lowercase()
        return when {
            "png" in m -> "png"
            "webp" in m -> "webp"
            "jpeg" in m || "jpg" in m -> "jpg"
            "mp4" in m -> "mp4"
            "wav" in m -> "wav"
            "ogg" in m -> "ogg"
            "mp3" in m || "mpeg" in m -> "mp3"
            else -> "bin"
        }
    }

    companion object {
        const val MAX_REGISTRY_ENTRIES = 256
        const val MAX_DURABLE_REFS = 256
        const val MAX_DURABLE_TOKENS = 512
        const val TOKEN_TTL_MS = 2L * 60L * 60L * 1000L
        const val MAX_DATA_URI_DECODED_BYTES = 25L * 1024L * 1024L

        internal fun isAllowedLocalHost(hostHeader: String?, expectedPort: Int): Boolean {
            if (hostHeader.isNullOrBlank()) return false
            val norm = hostHeader.trim().lowercase()
            return norm == "127.0.0.1:$expectedPort" || norm == "localhost:$expectedPort"
        }

        internal fun parseByteRangeHeader(rangeHeader: String, totalLength: Long): ByteRangeResult {
            if (totalLength <= 0L) return ByteRangeResult.Unsatisfiable
            val trimmed = rangeHeader.trim()
            if (!trimmed.startsWith("bytes=", ignoreCase = true)) return ByteRangeResult.Unsatisfiable
            val spec = trimmed.substringAfter('=').substringBefore(',').trim()
            val dashIdx = spec.indexOf('-')
            if (dashIdx < 0 || spec.indexOf('-', dashIdx + 1) >= 0) return ByteRangeResult.Unsatisfiable

            val startStr = spec.substring(0, dashIdx).trim()
            val endStr = spec.substring(dashIdx + 1).trim()

            return when {
                startStr.isEmpty() && endStr.isEmpty() -> ByteRangeResult.Unsatisfiable
                startStr.isEmpty() -> {
                    // RFC 7233 suffix-byte-range-spec: bytes=-N
                    val suffixLen = endStr.toLongOrNull() ?: return ByteRangeResult.Unsatisfiable
                    if (suffixLen <= 0L) return ByteRangeResult.Unsatisfiable
                    val start = (totalLength - suffixLen).coerceAtLeast(0L)
                    ByteRangeResult.Partial(start, totalLength - 1L)
                }
                endStr.isEmpty() -> {
                    val start = startStr.toLongOrNull() ?: return ByteRangeResult.Unsatisfiable
                    if (start < 0L || start >= totalLength) return ByteRangeResult.Unsatisfiable
                    ByteRangeResult.Partial(start, totalLength - 1L)
                }
                else -> {
                    val start = startStr.toLongOrNull() ?: return ByteRangeResult.Unsatisfiable
                    val end = endStr.toLongOrNull() ?: return ByteRangeResult.Unsatisfiable
                    if (start < 0L || start >= totalLength || end < start) return ByteRangeResult.Unsatisfiable
                    ByteRangeResult.Partial(start, end.coerceAtMost(totalLength - 1L))
                }
            }
        }

        internal fun skipExact(fis: FileInputStream, bytesToSkip: Long) {
            var remaining = bytesToSkip
            while (remaining > 0L) {
                val skipped = fis.skip(remaining)
                if (skipped <= 0L) {
                    if (fis.read() < 0) break
                    remaining--
                } else {
                    remaining -= skipped
                }
            }
        }

        private fun sha256Hex(value: String): String {
            val bytes = MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
            return bytes.joinToString("") { "%02x".format(it) }
        }
    }
}
