package com.example.gemini.android

import android.content.Context
import android.net.Uri
import android.util.Base64
import android.util.Base64InputStream
import com.example.core.stability.MemoryPressureRegistry
import com.example.gemini.protocol.GeminiMediaItem
import com.example.gemini.protocol.GeminiMediaKind
import kotlinx.coroutines.Dispatchers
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
    fun registerPlayableUrl(accountId: String, item: GeminiMediaItem): String {
        if (item.url.startsWith("aio-audio://") || item.url.startsWith("aio-media://")) {
            return item.url
        }

        // Handle stale localhost URLs from a prior/worker process or durable aio-media-ref:// URIs.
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
                val activePort = port
                val urlPort = extractLoopbackPort(item.url)
                val token = extractStreamToken(item.url)
                val existing = if (token.isNotBlank()) lookupRegisteredMedia(token) else null
                if (activePort > 0 && urlPort == activePort && existing != null) {
                    return item.url
                }
                val fromToken = if (token.isNotBlank()) findDurableByToken(token) else null
                val fromDurable = fromToken ?: findDurableEntryAnyAccount(resolvedAccount, item.id)
                if (fromDurable != null) {
                    if (resolvedAccount.isBlank()) resolvedAccount = fromDurable.accountId
                    fromDurable.item
                } else item
            }
            else -> item
        }
        val effectiveAccount = resolvedAccount.ifBlank { "default" }

        if (isLoopbackProxyUrl(resolvedItem.url)) {
            val cached = accountCacheFile(effectiveAccount, resolvedItem.id)
            if (!cached.exists() || cached.length() <= 0L) {
                val durableFallback = findDurableEntryAnyAccount(effectiveAccount, resolvedItem.id)
                if (durableFallback != null && !isLoopbackProxyUrl(durableFallback.item.url)) {
                    return registerLiveToken(durableFallback.accountId, durableFallback.item)
                }
            }
        }

        if (!isLoopbackProxyUrl(resolvedItem.url) && !resolvedItem.url.startsWith("aio-media-ref://")) {
            persistDurableEntry(effectiveAccount, resolvedItem)
        }
        return registerLiveToken(effectiveAccount, resolvedItem)
    }

    private fun registerLiveToken(
        accountId: String,
        item: GeminiMediaItem,
        persistTokenMapping: Boolean = true
    ): String {
        val currentPort = ensureStarted()
        val token = UUID.randomUUID().toString()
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
                val client = webClient.httpClientForAccount(effectiveAccountId)
                val targetUrl = effectiveItem.url
                var lastError: Throwable? = null
                var succeeded = false
                for (attempt in 0 until 2) {
                    val tmp = File(targetDir, "${outFile.name}.tmp")
                    try {
                        val req = Request.Builder().url(targetUrl).get().build()
                        client.newCall(req).execute().use { resp ->
                            if (!resp.isSuccessful) error("HTTP ${resp.code}")
                            val cType = resp.header("Content-Type").orEmpty().lowercase()
                            if (cType.startsWith("text/html")) {
                                error("Session expired or auth redirect received (HTML response)")
                            }
                            val body = resp.body ?: error("Empty media body")
                            var total = 0L
                            FileOutputStream(tmp).use { fos ->
                                body.byteStream().use { input ->
                                    total = input.copyTo(fos)
                                    diagnostics.recordBytesTransferred(total)
                                }
                                fos.flush()
                                runCatching { fos.fd.sync() }
                            }
                            if (total <= 0L) error("Downloaded media file was empty")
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
            runCatching { sock.soTimeout = 15_000 }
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

                val reg = lookupRegisteredMedia(token)
                if (reg == null) {
                    wroteHeaders = true
                    out.write("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
                    out.flush()
                    return
                }

                val cached = accountCacheFile(reg.accountId, reg.item.id)
                if (cached.exists() && cached.length() > 0L) {
                    serveCachedFile(out, cached, reg.item.mimeType.ifBlank { "application/octet-stream" }, rangeHeader, isHead) {
                        wroteHeaders = true
                    }
                    return
                }

                if (reg.item.url.startsWith("data:", ignoreCase = true)) {
                    val mime = reg.item.url.substringAfter("data:").substringBefore(';').ifBlank {
                        reg.item.mimeType.ifBlank { "application/octet-stream" }
                    }
                    val b64 = reg.item.url.substringAfter("base64,", "")
                    val tmpCache = File(cacheDir, "${cached.name}.tmp")
                    var decodedBytes = 0L
                    var tooLarge = false
                    Base64InputStream(ByteArrayInputStream(b64.toByteArray(Charsets.US_ASCII)), Base64.DEFAULT).use { decIn ->
                        FileOutputStream(tmpCache).use { fos ->
                            val buf = ByteArray(16 * 1024)
                            while (true) {
                                val n = decIn.read(buf)
                                if (n < 0) break
                                decodedBytes += n
                                if (decodedBytes > MAX_DATA_URI_DECODED_BYTES) {
                                    tooLarge = true
                                    break
                                }
                                fos.write(buf, 0, n)
                            }
                            fos.flush()
                            runCatching { fos.fd.sync() }
                        }
                    }
                    if (tooLarge) {
                        runCatching { tmpCache.delete() }
                        val body = "Media payload exceeds 25 MB limit.".toByteArray(Charsets.UTF_8)
                        wroteHeaders = true
                        out.write("HTTP/1.1 413 Payload Too Large\r\nContent-Type: text/plain\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n".toByteArray())
                        if (!isHead) out.write(body)
                        out.flush()
                        return
                    }
                    if (cached.exists()) runCatching { cached.delete() }
                    if (!tmpCache.renameTo(cached)) {
                        runCatching { tmpCache.copyTo(cached, overwrite = true) }
                        runCatching { tmpCache.delete() }
                    }
                    trimCacheTo(maxCacheBytes)
                    serveCachedFile(out, cached, mime, rangeHeader, isHead) {
                        wroteHeaders = true
                    }
                    return
                }

                val client = webClient.httpClientForAccount(reg.accountId)
                val reqBuilder = Request.Builder().url(reg.item.url).apply {
                    if (isHead && rangeHeader.isNullOrBlank()) head() else get()
                }
                if (!rangeHeader.isNullOrBlank()) {
                    reqBuilder.header("Range", rangeHeader)
                }
                client.newCall(reqBuilder.build()).execute().use { resp ->
                    val status = resp.code
                    val rawContentType = resp.header("Content-Type") ?: reg.item.mimeType.ifBlank { "application/octet-stream" }
                    // Reject HTML auth-redirect pages so image/audio players show Fetch Failed — Retry cleanly
                    if (rawContentType.lowercase().startsWith("text/html")) {
                        val body = "Upstream returned HTML auth.".toByteArray(Charsets.UTF_8)
                        wroteHeaders = true
                        out.write("HTTP/1.1 502 Bad Gateway\r\nContent-Type: text/plain\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n".toByteArray())
                        if (!isHead) out.write(body)
                        out.flush()
                        return
                    }
                    val statusMsg = if (status == 206) "Partial Content" else resp.message.ifBlank { "OK" }
                    val contentLen = resp.header("Content-Length")
                    val contentRange = resp.header("Content-Range")

                    val hdr = buildString {
                        append("HTTP/1.1 $status $statusMsg\r\n")
                        append("Content-Type: $rawContentType\r\n")
                        append("Accept-Ranges: bytes\r\n")
                        if (!contentRange.isNullOrBlank()) append("Content-Range: $contentRange\r\n")
                        if (!contentLen.isNullOrBlank()) append("Content-Length: $contentLen\r\n")
                        append("Connection: close\r\n\r\n")
                    }
                    wroteHeaders = true
                    out.write(hdr.toByteArray())

                    if (isHead) {
                        out.flush()
                        return
                    }

                    val bodyStream = resp.body?.byteStream()
                    if (bodyStream != null) {
                        val shouldCacheFull = status == 200 && rangeHeader == null
                        val tmpCache = if (shouldCacheFull) File(cacheDir, "${cached.name}.tmp") else null
                        val cacheFos = tmpCache?.let { FileOutputStream(it) }
                        var transferred = 0L
                        val buf = ByteArray(16 * 1024)
                        try {
                            while (true) {
                                val n = bodyStream.read(buf)
                                if (n < 0) break
                                out.write(buf, 0, n)
                                cacheFos?.write(buf, 0, n)
                                transferred += n
                            }
                            out.flush()
                        } finally {
                            runCatching {
                                cacheFos?.flush()
                                cacheFos?.fd?.sync()
                            }
                            runCatching { cacheFos?.close() }
                            diagnostics.recordBytesTransferred(transferred)
                        }
                        if (tmpCache != null && tmpCache.exists() && transferred > 0L) {
                            if (cached.exists()) runCatching { cached.delete() }
                            if (!tmpCache.renameTo(cached)) {
                                runCatching { tmpCache.copyTo(cached, overwrite = true) }
                                runCatching { tmpCache.delete() }
                            }
                            trimCacheTo(maxCacheBytes)
                        } else if (tmpCache != null && tmpCache.exists()) {
                            runCatching { tmpCache.delete() }
                        }
                    } else {
                        out.flush()
                    }
                }
            } catch (_: Throwable) {
                if (!wroteHeaders) {
                    runCatching {
                        val body = "Media proxy fetch failed.".toByteArray(Charsets.UTF_8)
                        responseOut?.write("HTTP/1.1 502 Bad Gateway\r\nContent-Type: text/plain\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n".toByteArray())
                        responseOut?.write(body)
                        responseOut?.flush()
                    }
                }
            }
        }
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

    private fun accountHash(accountId: String): String =
        sha256Hex(accountId.ifBlank { "default" }).take(16)

    private fun persistDurableEntry(accountId: String, item: GeminiMediaItem) {
        val key = "$accountId::${item.id}"
        synchronized(durableRefsLock) {
            ensureDurableRefsFreshLocked()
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
            return durableRefs["$accountId::$mediaId"]
        }
    }

    private fun findDurableEntryAnyAccount(accountId: String, mediaId: String): RegisteredMedia? {
        synchronized(durableRefsLock) {
            ensureDurableRefsFreshLocked()
            if (accountId.isNotBlank()) {
                durableRefs["$accountId::$mediaId"]?.let { return it }
            }
            if (mediaId.isBlank()) return null
            val suffix = "::$mediaId"
            return durableRefs.entries.firstOrNull { it.key.endsWith(suffix) }?.value
        }
    }

    private fun findDurableByToken(token: String): RegisteredMedia? {
        synchronized(durableRefsLock) {
            ensureDurableRefsFreshLocked()
            val refKey = durableTokens[token] ?: return null
            return durableRefs[refKey]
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
        val curMod = if (durableRefsFile.exists()) durableRefsFile.lastModified() else -1L
        if (curMod > 0L && curMod != lastDurableRefsModified) {
            loadDurableRefsFromDiskLocked()
        }
    }

    private fun loadDurableRefsFromDisk() {
        synchronized(durableRefsLock) {
            loadDurableRefsFromDiskLocked()
        }
    }

    private fun loadDurableRefsFromDiskLocked() {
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
            durableRefs.clear()
            durableRefs.putAll(nextRefs)
            if (tokensObj != null) {
                durableTokens.clear()
                val tKeys = tokensObj.keys()
                while (tKeys.hasNext()) {
                    val tok = tKeys.next()
                    val refKey = tokensObj.optString(tok, "")
                    if (tok.isNotBlank() && refKey.isNotBlank()) {
                        durableTokens[tok] = refKey
                    }
                }
            }
            lastDurableRefsModified = durableRefsFile.lastModified()
        }
    }

    private fun writeDurableRefsToDiskLocked() {
        runCatching {
            durableRefsFile.parentFile?.mkdirs()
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
            val tmp = File(durableRefsFile.parentFile, "${durableRefsFile.name}.tmp")
            tmp.writeText(root.toString(), Charsets.UTF_8)
            if (!tmp.renameTo(durableRefsFile)) {
                tmp.copyTo(durableRefsFile, overwrite = true)
                tmp.delete()
            }
            lastDurableRefsModified = durableRefsFile.lastModified()
        }
    }

    private fun isLoopbackProxyUrl(url: String): Boolean {
        val low = url.trim().lowercase()
        return low.startsWith("http://127.0.0.1:") || low.startsWith("http://localhost:")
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
