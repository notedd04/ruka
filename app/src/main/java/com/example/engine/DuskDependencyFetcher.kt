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
 * Fetches approved ES/CDN dependencies into Dusk's local cache with SHA-256 verification.
 * Preserves real file extensions (.js, .mjs, .css, .json), runs on Dispatchers.IO,
 * enforces a 25 MB total LRU cache cap, and refuses non-HTTPS or disallowed hosts.
 */
class DuskDependencyFetcher(
    context: Context,
    private val httpClient: OkHttpClient
) {
    private val depsRoot = File(context.applicationContext.filesDir, "dusk_deps_cache").apply { mkdirs() }
    private val maxCacheBytes = 25L * 1024L * 1024L

    private val allowedHosts = setOf(
        "cdn.jsdelivr.net",
        "unpkg.com",
        "esm.sh",
        "cdnjs.cloudflare.com"
    )

    private val noRedirectClient: OkHttpClient by lazy {
        httpClient.newBuilder()
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
    }

    suspend fun fetchPackage(packageSpec: String): Result<FetchedDependency> = withContext(Dispatchers.IO) {
        runCatching {
            val clean = packageSpec.trim()
            require(clean.isNotEmpty() && !clean.contains("..")) { "Invalid package spec." }
            val initialUrl = if (clean.startsWith("https://")) {
                clean
            } else {
                "https://cdn.jsdelivr.net/npm/$clean"
            }
            validateAllowedHttpsUrl(initialUrl)

            val ext = inferExtension(initialUrl)
            val key = sha256Hex(initialUrl.toByteArray(Charsets.UTF_8)).take(20)
            val target = File(depsRoot, "$key.$ext")
            if (target.exists() && target.length() > 0L) {
                target.setLastModified(System.currentTimeMillis())
                val bytes = target.readBytes()
                return@runCatching FetchedDependency(
                    spec = clean,
                    cachedFile = target,
                    sha256 = sha256Hex(bytes),
                    sizeBytes = bytes.size.toLong()
                )
            }

            var currentUrl = initialUrl
            var bytes: ByteArray? = null
            val maxRedirects = 3
            for (hop in 0..maxRedirects) {
                validateAllowedHttpsUrl(currentUrl)
                val req = Request.Builder()
                    .url(currentUrl)
                    .header("Accept", "application/javascript, text/javascript, text/css, application/json, */*")
                    .build()
                val redirectNext: String? = noRedirectClient.newCall(req).execute().use { resp ->
                    if (resp.code in setOf(301, 302, 303, 307, 308)) {
                        val loc = resp.header("Location")?.trim().orEmpty()
                        require(loc.isNotBlank()) { "Redirect missing Location header from $currentUrl" }
                        val resolved = java.net.URI(currentUrl).resolve(loc).toString()
                        validateAllowedHttpsUrl(resolved)
                        resolved
                    } else {
                        check(resp.isSuccessful) { "Dependency fetch failed (HTTP ${resp.code}) for $clean" }
                        bytes = resp.body?.bytes() ?: error("Empty dependency response for $clean")
                        null
                    }
                }
                if (redirectNext == null) break
                if (hop == maxRedirects) {
                    error("Too many redirects (> $maxRedirects) while fetching $clean")
                }
                currentUrl = redirectNext
            }

            val finalBytes = bytes ?: error("Empty dependency response for $clean")
            check(finalBytes.size <= 5 * 1024 * 1024) { "Dependency exceeds 5 MB safety cap." }
            val tmp = File(depsRoot, "$key.tmp")
            tmp.writeBytes(finalBytes)
            val moved = if (tmp.renameTo(target)) {
                true
            } else {
                runCatching {
                    java.nio.file.Files.move(
                        tmp.toPath(),
                        target.toPath(),
                        java.nio.file.StandardCopyOption.REPLACE_EXISTING
                    )
                    true
                }.getOrDefault(false)
            }
            if (!moved || !target.exists()) {
                runCatching { tmp.delete() }
                error("Failed to commit dependency cache file for $clean")
            }
            enforceCacheCap()
            FetchedDependency(
                spec = clean,
                cachedFile = target,
                sha256 = sha256Hex(finalBytes),
                sizeBytes = finalBytes.size.toLong()
            )
        }
    }

    private fun validateAllowedHttpsUrl(rawUrl: String) {
        val uri = java.net.URI(rawUrl)
        require(uri.scheme.equals("https", ignoreCase = true)) {
            "Blocked non-HTTPS dependency scheme: ${uri.scheme}"
        }
        val host = uri.host?.lowercase()?.trimEnd('.').orEmpty()
        require(host.isNotBlank() && !isUnsafeHost(host)) {
            "Blocked unsafe dependency host: $host"
        }
        require(host in allowedHosts) {
            "Blocked untrusted dependency host: $host"
        }
    }

    private fun isUnsafeHost(host: String): Boolean {
        val lower = host.lowercase()
        if (lower == "localhost" || lower.endsWith(".localhost") || lower == "::1" || lower == "0.0.0.0") {
            return true
        }
        if (lower.startsWith("127.") || lower.startsWith("10.") || lower.startsWith("169.254.") ||
            lower.startsWith("192.168.") || lower.startsWith("fc") || lower.startsWith("fd") || lower.startsWith("fe80")
        ) {
            return true
        }
        val m172 = Regex("""^172\.(\d{1,3})\.""").find(lower)
        if (m172 != null) {
            val second = m172.groupValues[1].toIntOrNull() ?: 0
            if (second in 16..31) return true
        }
        return false
    }

    private fun inferExtension(url: String): String {
        val cleanPath = url.substringBefore('?').substringBefore('#').lowercase()
        return when {
            cleanPath.endsWith(".css") -> "css"
            cleanPath.endsWith(".mjs") -> "mjs"
            cleanPath.endsWith(".json") -> "json"
            else -> "js"
        }
    }

    private fun enforceCacheCap() {
        val files = depsRoot.listFiles()
            ?.filter { it.isFile && !it.name.endsWith(".tmp") }
            ?.sortedByDescending { it.lastModified() }
            ?: return
        var total = files.sumOf { it.length() }
        for (file in files.asReversed()) {
            if (total <= maxCacheBytes) break
            val sz = file.length()
            if (runCatching { file.delete() }.getOrDefault(false)) {
                total = (total - sz).coerceAtLeast(0L)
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
