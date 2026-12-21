package com.example.gemini.android

import android.content.Context
import com.example.core.stability.MemoryPressureRegistry
import com.example.gemini.protocol.GeminiMediaItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.BufferedReader
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/**
 * Localhost HTTP/1.1 streaming proxy (`http://127.0.0.1:<port>/stream/<token>`) supporting HTTP
 * Range requests through the session-authenticated OkHttpClient, paired with a size-capped LRU
 * temporary cache. Cookies NEVER leave the vault/transport layer and permanent storage is only
 * written when the user explicitly taps Save.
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

    private data class RegisteredMedia(
        val accountId: String,
        val item: GeminiMediaItem
    )

    private val registry = ConcurrentHashMap<String, RegisteredMedia>()
    private val executor = Executors.newCachedThreadPool { r ->
        Thread(r, "aio-media-proxy").apply { isDaemon = true }
    }

    @Volatile
    private var serverSocket: ServerSocket? = null

    @Volatile
    private var port: Int = -1

    init {
        MemoryPressureRegistry.register {
            trimCacheTo(maxCacheBytes / 2)
        }
    }

    fun updateCacheCapMb(capMb: Int) {
        maxCacheBytes = capMb.coerceIn(16, 512) * 1024L * 1024L
        trimCacheTo(maxCacheBytes)
    }

    /** Registers a media reference and returns a local localhost URL safe for players & WebViews. */
    @Synchronized
    fun registerPlayableUrl(accountId: String, item: GeminiMediaItem): String {
        if (item.url.startsWith("http://127.0.0.1:") || item.url.startsWith("aio-audio://") || item.url.startsWith("aio-media://")) {
            return item.url
        }
        ensureStarted()
        val token = "${item.id}_${UUID.randomUUID().toString().take(6)}"
        registry[token] = RegisteredMedia(accountId, item)
        return "http://127.0.0.1:$port/stream/$token"
    }

    fun cacheUsedBytes(): Long =
        cacheDir.listFiles()?.filter { it.isFile }?.sumOf { it.length() } ?: 0L

    fun savedUsedBytes(): Long =
        savedDir.listFiles()?.filter { it.isFile }?.sumOf { it.length() } ?: 0L

    fun clearCache() {
        cacheDir.listFiles()?.forEach { runCatching { it.delete() } }
    }

    /** Explicitly downloads or copies a media item into permanent storage ONLY on user Save tap. */
    suspend fun saveMediaToProjectOrDownloads(
        accountId: String,
        item: GeminiMediaItem,
        targetDir: File = savedDir
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            targetDir.mkdirs()
            val token = if (item.url.contains("/stream/")) {
                item.url.substringAfter("/stream/").substringBefore('?').substringBefore('#').trim()
            } else ""
            val reg = if (token.isNotBlank()) registry[token] else null
            val effectiveItem = reg?.item ?: item
            val effectiveAccountId = if (reg != null && reg.accountId.isNotBlank()) reg.accountId else accountId
            val ext = guessExtension(effectiveItem)
            val safeName = effectiveItem.title.replace(Regex("[^A-Za-z0-9._-]"), "_")
                .ifBlank { "gemini_${effectiveItem.id}" }
            val outFile = File(targetDir, if (safeName.endsWith(".$ext")) safeName else "$safeName.$ext")

            if (effectiveItem.url.startsWith("data:", ignoreCase = true)) {
                val b64Part = effectiveItem.url.substringAfter("base64,", "")
                val decoded = android.util.Base64.decode(b64Part, android.util.Base64.DEFAULT)
                outFile.writeBytes(decoded)
                return@runCatching outFile
            }

            val cached = File(cacheDir, "${effectiveItem.id}.bin")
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
        runCatching { serverSocket?.close() }
        serverSocket = null
        port = -1
    }

    private fun ensureStarted() {
        if (serverSocket != null && port > 0 && serverSocket?.isClosed == false) return
        val ss = ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"))
        serverSocket = ss
        port = ss.localPort
        Thread({
            while (!ss.isClosed) {
                val clientSock = runCatching { ss.accept() }.getOrNull() ?: break
                executor.execute { handleClientSocket(clientSock) }
            }
        }, "aio-media-proxy-accept").apply {
            isDaemon = true
            start()
        }
    }

    private fun handleClientSocket(socket: Socket) {
        socket.use { sock ->
            runCatching { sock.soTimeout = 15_000 }
            var responseOut: BufferedOutputStream? = null
            var wroteHeaders = false
            try {
                val reader = BufferedReader(InputStreamReader(BufferedInputStream(sock.getInputStream()), Charsets.UTF_8))
                val requestLine = reader.readLine() ?: return
                val parts = requestLine.split(' ')
                if (parts.size < 2) return
                val path = parts[1].substringBefore('?')
                val token = path.removePrefix("/stream/").trim()

                var rangeHeader: String? = null
                while (true) {
                    val h = reader.readLine() ?: break
                    if (h.isBlank()) break
                    if (h.startsWith("Range:", ignoreCase = true)) {
                        rangeHeader = h.substringAfter(':').trim()
                    }
                }

                val out = BufferedOutputStream(sock.getOutputStream())
                responseOut = out
                val reg = registry[token]
                if (reg == null) {
                    wroteHeaders = true
                    out.write("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
                    out.flush()
                    return
                }

                val cached = File(cacheDir, "${reg.item.id}.bin")
                if (cached.exists() && cached.length() > 0L) {
                    val len = cached.length()
                    val mime = reg.item.mimeType.ifBlank { "application/octet-stream" }
                    if (rangeHeader != null && rangeHeader.startsWith("bytes=", ignoreCase = true)) {
                        val spec = rangeHeader.substringAfter('=').substringBefore(',').trim()
                        val dashIdx = spec.indexOf('-')
                        val start = if (dashIdx > 0) spec.substring(0, dashIdx).toLongOrNull() ?: 0L else 0L
                        val endRaw = if (dashIdx >= 0 && dashIdx + 1 < spec.length) spec.substring(dashIdx + 1).toLongOrNull() else null
                        val safeStart = start.coerceIn(0L, (len - 1L).coerceAtLeast(0L))
                        val safeEnd = (endRaw ?: (len - 1L)).coerceIn(safeStart, (len - 1L).coerceAtLeast(0L))
                        val chunkLen = safeEnd - safeStart + 1L
                        val hdr = buildString {
                            append("HTTP/1.1 206 Partial Content\r\n")
                            append("Content-Type: $mime\r\n")
                            append("Content-Range: bytes $safeStart-$safeEnd/$len\r\n")
                            append("Content-Length: $chunkLen\r\n")
                            append("Accept-Ranges: bytes\r\n")
                            append("Connection: close\r\n\r\n")
                        }
                        wroteHeaders = true
                        out.write(hdr.toByteArray())
                        FileInputStream(cached).use { fis ->
                            var toSkip = safeStart
                            while (toSkip > 0L) {
                                val skipped = fis.skip(toSkip)
                                if (skipped <= 0L) break
                                toSkip -= skipped
                            }
                            var remaining = chunkLen
                            val buf = ByteArray(16 * 1024)
                            while (remaining > 0L) {
                                val n = fis.read(buf, 0, minOf(buf.size.toLong(), remaining).toInt())
                                if (n < 0) break
                                out.write(buf, 0, n)
                                remaining -= n
                            }
                        }
                        out.flush()
                        return
                    }
                    val hdr = buildString {
                        append("HTTP/1.1 200 OK\r\n")
                        append("Content-Type: $mime\r\n")
                        append("Content-Length: $len\r\n")
                        append("Accept-Ranges: bytes\r\n")
                        append("Connection: close\r\n\r\n")
                    }
                    wroteHeaders = true
                    out.write(hdr.toByteArray())
                    FileInputStream(cached).use { it.copyTo(out) }
                    out.flush()
                    return
                }

                if (reg.item.url.startsWith("data:", ignoreCase = true)) {
                    val mime = reg.item.url.substringAfter("data:").substringBefore(';').ifBlank {
                        reg.item.mimeType.ifBlank { "application/octet-stream" }
                    }
                    val b64 = reg.item.url.substringAfter("base64,", "")
                    val decoded = android.util.Base64.decode(b64, android.util.Base64.DEFAULT)
                    val hdr = buildString {
                        append("HTTP/1.1 200 OK\r\n")
                        append("Content-Type: $mime\r\n")
                        append("Content-Length: ${decoded.size}\r\n")
                        append("Connection: close\r\n\r\n")
                    }
                    out.write(hdr.toByteArray())
                    out.write(decoded)
                    out.flush()
                    return
                }

                val client = webClient.httpClientForAccount(reg.accountId)
                val reqBuilder = Request.Builder().url(reg.item.url).get()
                if (!rangeHeader.isNullOrBlank()) {
                    reqBuilder.header("Range", rangeHeader)
                }
                client.newCall(reqBuilder.build()).execute().use { resp ->
                    val status = resp.code
                    val rawContentType = resp.header("Content-Type") ?: reg.item.mimeType.ifBlank { "application/octet-stream" }
                    // Reject HTML auth-redirect pages so image/audio players show Fetch Failed — Retry cleanly
                    if (rawContentType.lowercase().startsWith("text/html") && reg.item.kind.name != "UNKNOWN") {
                        val body = "Upstream returned HTML auth.".toByteArray(Charsets.UTF_8)
                        wroteHeaders = true
                        out.write("HTTP/1.1 502 Bad Gateway\r\nContent-Type: text/plain\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n".toByteArray())
                        out.write(body)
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

                    val bodyStream = resp.body?.byteStream()
                    if (bodyStream != null) {
                        val shouldCacheFull = status == 200 && rangeHeader == null
                        val tmpCache = if (shouldCacheFull) File(cacheDir, "${reg.item.id}.bin.tmp") else null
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
}
