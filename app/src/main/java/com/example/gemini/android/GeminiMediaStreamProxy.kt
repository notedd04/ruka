package com.example.gemini.android

import android.content.Context
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.BufferedOutputStream
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.concurrent.Executors

/**
 * Local 127.0.0.1 loopback streaming proxy for Gemini media (Spec v2 Section 7.1):
 * - Injects session cookies natively via OkHttp so players/WebViews never hold cookies.
 * - Forwards HTTP Range / 206 Partial Content for stream-first audio/music/podcast playback.
 * - Maintains a configurable capped LRU cache (nothing written permanently until user taps Save).
 */
class GeminiMediaStreamProxy(
    context: Context,
    private val webClient: GeminiWebClient
) {
    private val cacheDir = File(context.applicationContext.cacheDir, "gemini_media_lru").apply { mkdirs() }
    private val savedDir = File(context.applicationContext.filesDir, "saved_gemini_media").apply { mkdirs() }
    private val executor = Executors.newCachedThreadPool()

    @Volatile
    private var serverSocket: ServerSocket? = null

    @Volatile
    private var port: Int = -1

    @Volatile
    var maxCacheBytes: Long = 64L * 1024L * 1024L

    fun ensureStarted(): Int {
        if (port > 0 && serverSocket?.isClosed == false) return port
        synchronized(this) {
            if (port > 0 && serverSocket?.isClosed == false) return port
            val socket = ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"))
            serverSocket = socket
            port = socket.localPort
            executor.submit { acceptLoop(socket) }
            return port
        }
    }

    fun buildProxyUrl(accountId: String, remoteUrl: String): String {
        val localPort = ensureStarted()
        val encodedUrl = URLEncoder.encode(remoteUrl, StandardCharsets.UTF_8.name())
        val encodedAcct = URLEncoder.encode(accountId, StandardCharsets.UTF_8.name())
        return "http://127.0.0.1:$localPort/media?acct=$encodedAcct&url=$encodedUrl"
    }

    fun cacheUsageBytes(): Long =
        cacheDir.listFiles()?.sumOf { it.length() } ?: 0L

    fun savedUsageBytes(): Long =
        savedDir.listFiles()?.sumOf { it.length() } ?: 0L

    fun clearCache(): Long {
        val freed = cacheUsageBytes()
        cacheDir.listFiles()?.forEach { runCatching { it.delete() } }
        return freed
    }

    suspend fun saveMediaPermanently(
        accountId: String,
        remoteUrl: String,
        suggestedName: String
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val safeName = suggestedName.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank {
                "gemini_media_${System.currentTimeMillis()}"
            }
            val dest = File(savedDir, safeName)
            val cached = cacheFileFor(remoteUrl)
            if (cached.exists() && cached.length() > 0L) {
                cached.copyTo(dest, overwrite = true)
                return@runCatching dest
            }
            val cookieHeader = webClient.buildCookieHeaderForAccount(accountId)
            val req = Request.Builder()
                .url(remoteUrl)
                .apply {
                    if (cookieHeader.isNotBlank()) header("Cookie", cookieHeader)
                    header("User-Agent", GeminiWebClient.CHROME_USER_AGENT)
                }
                .build()
            webClient.getOkHttpClient().newCall(req).execute().use { resp ->
                check(resp.isSuccessful) { "Download failed (HTTP ${resp.code})" }
                resp.body?.byteStream()?.use { input ->
                    dest.outputStream().use { out -> input.copyTo(out) }
                } ?: error("Empty media body")
            }
            dest
        }
    }

    fun shutdown() {
        runCatching { serverSocket?.close() }
        serverSocket = null
        port = -1
        executor.shutdownNow()
    }

    private fun acceptLoop(server: ServerSocket) {
        while (!server.isClosed) {
            val client = runCatching { server.accept() }.getOrNull() ?: break
            executor.submit { handleClient(client) }
        }
    }

    private fun handleClient(socket: Socket) {
        socket.use { sock ->
            runCatching {
                val reader = BufferedReader(InputStreamReader(sock.getInputStream(), Charsets.UTF_8))
                val requestLine = reader.readLine() ?: return
                val parts = requestLine.split(" ")
                if (parts.size < 2) return
                val pathAndQuery = parts[1]
                var rangeHeader: String? = null
                while (true) {
                    val line = reader.readLine() ?: break
                    if (line.isBlank()) break
                    if (line.startsWith("Range:", ignoreCase = true)) {
                        rangeHeader = line.substringAfter(':').trim()
                    }
                }

                val query = pathAndQuery.substringAfter('?', "")
                val params = query.split('&').mapNotNull { kv ->
                    val eq = kv.indexOf('=')
                    if (eq <= 0) null
                    else kv.substring(0, eq) to URLDecoder.decode(kv.substring(eq + 1), StandardCharsets.UTF_8.name())
                }.toMap()
                val acctId = params["acct"].orEmpty()
                val targetUrl = params["url"].orEmpty()
                val out = BufferedOutputStream(sock.getOutputStream())
                if (!targetUrl.startsWith("https://")) {
                    out.write("HTTP/1.1 400 Bad Request\r\nContent-Length: 0\r\n\r\n".toByteArray())
                    out.flush()
                    return
                }

                val cookieHeader = webClient.buildCookieHeaderForAccount(acctId)
                val reqBuilder = Request.Builder()
                    .url(targetUrl)
                    .header("User-Agent", GeminiWebClient.CHROME_USER_AGENT)
                if (cookieHeader.isNotBlank()) reqBuilder.header("Cookie", cookieHeader)
                if (!rangeHeader.isNullOrBlank()) reqBuilder.header("Range", rangeHeader)

                webClient.getOkHttpClient().newCall(reqBuilder.build()).execute().use { resp ->
                    val statusLine = if (resp.code == 206) "HTTP/1.1 206 Partial Content" else "HTTP/1.1 ${resp.code} ${resp.message}"
                    val contentType = resp.header("Content-Type") ?: "application/octet-stream"
                    val contentLength = resp.header("Content-Length")
                    val contentRange = resp.header("Content-Range")
                    val acceptRanges = resp.header("Accept-Ranges") ?: "bytes"

                    val headers = buildString {
                        append(statusLine).append("\r\n")
                        append("Content-Type: ").append(contentType).append("\r\n")
                        append("Accept-Ranges: ").append(acceptRanges).append("\r\n")
                        if (!contentLength.isNullOrBlank()) append("Content-Length: ").append(contentLength).append("\r\n")
                        if (!contentRange.isNullOrBlank()) append("Content-Range: ").append(contentRange).append("\r\n")
                        append("Connection: close\r\n\r\n")
                    }
                    out.write(headers.toByteArray(Charsets.UTF_8))

                    val shouldCacheFull = resp.code == 200 && (rangeHeader == null)
                    val cacheFile = if (shouldCacheFull) cacheFileFor(targetUrl) else null
                    val cacheTemp = cacheFile?.let { File(it.parentFile, "${it.name}.tmp") }
                    val cacheOut = cacheTemp?.let { runCatching { it.outputStream() }.getOrNull() }

                    resp.body?.byteStream()?.use { input ->
                        val buf = ByteArray(16 * 1024)
                        while (true) {
                            val n = input.read(buf)
                            if (n <= 0) break
                            out.write(buf, 0, n)
                            cacheOut?.write(buf, 0, n)
                        }
                    }
                    out.flush()
                    if (cacheOut != null && cacheTemp != null && cacheFile != null) {
                        runCatching {
                            cacheOut.close()
                            cacheTemp.renameTo(cacheFile)
                            trimCacheIfNeeded()
                        }.onFailure { runCatching { cacheTemp.delete() } }
                    }
                }
            }
        }
    }

    private fun cacheFileFor(url: String): File {
        val digest = MessageDigest.getInstance("SHA-256").digest(url.toByteArray(Charsets.UTF_8))
        val key = Base64.encodeToString(digest, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING).take(24)
        return File(cacheDir, "$key.bin")
    }

    private fun trimCacheIfNeeded() {
        val files = cacheDir.listFiles()?.sortedBy { it.lastModified() }?.toMutableList() ?: return
        var total = files.sumOf { it.length() }
        while (total > maxCacheBytes && files.isNotEmpty()) {
            val oldest = files.removeAt(0)
            total -= oldest.length()
            runCatching { oldest.delete() }
        }
    }
}
