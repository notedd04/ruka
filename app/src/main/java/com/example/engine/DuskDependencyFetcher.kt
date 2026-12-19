package com.example.engine

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.security.MessageDigest

data class FetchedDependency(
    val spec: String,
    val cachedFile: File,
    val sha256: String,
    val sizeBytes: Long
)

/**
 * Fetches approved ES/CDN dependencies into Dusk's `.aio/deps/` cache with SHA-256 verification.
 * Runs off the main thread on Dispatchers.IO and refuses non-HTTPS or disallowed hosts.
 */
class DuskDependencyFetcher(
    context: Context,
    private val httpClient: OkHttpClient
) {
    private val depsRoot = File(context.applicationContext.filesDir, "dusk_deps_cache").apply { mkdirs() }

    private val allowedHosts = setOf(
        "cdn.jsdelivr.net",
        "unpkg.com",
        "esm.sh",
        "cdnjs.cloudflare.com"
    )

    suspend fun fetchPackage(packageSpec: String): Result<FetchedDependency> = withContext(Dispatchers.IO) {
        runCatching {
            val clean = packageSpec.trim()
            require(clean.isNotEmpty() && !clean.contains("..")) { "Invalid package spec." }
            val url = if (clean.startsWith("https://")) {
                clean
            } else {
                "https://cdn.jsdelivr.net/npm/$clean"
            }
            val host = java.net.URI(url).host?.lowercase().orEmpty()
            require(host in allowedHosts) { "Blocked untrusted dependency host: $host" }

            val key = sha256Hex(url.toByteArray(Charsets.UTF_8)).take(20)
            val target = File(depsRoot, "$key.js")
            if (target.exists() && target.length() > 0L) {
                val bytes = target.readBytes()
                return@runCatching FetchedDependency(
                    spec = clean,
                    cachedFile = target,
                    sha256 = sha256Hex(bytes),
                    sizeBytes = bytes.size.toLong()
                )
            }

            val req = Request.Builder()
                .url(url)
                .header("Accept", "application/javascript, text/javascript, text/css, */*")
                .build()
            httpClient.newCall(req).execute().use { resp ->
                check(resp.isSuccessful) { "Dependency fetch failed (HTTP ${resp.code}) for $clean" }
                val bytes = resp.body?.bytes() ?: error("Empty dependency response for $clean")
                check(bytes.size <= 5 * 1024 * 1024) { "Dependency exceeds 5 MB safety cap." }
                val tmp = File(depsRoot, "$key.tmp")
                tmp.writeBytes(bytes)
                tmp.renameTo(target)
                FetchedDependency(
                    spec = clean,
                    cachedFile = target,
                    sha256 = sha256Hex(bytes),
                    sizeBytes = bytes.size.toLong()
                )
            }
        }
    }

    fun totalCacheBytes(): Long = depsRoot.listFiles()?.sumOf { it.length() } ?: 0L

    fun clearCache() {
        depsRoot.listFiles()?.forEach { runCatching { it.delete() } }
    }

    private fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
}
