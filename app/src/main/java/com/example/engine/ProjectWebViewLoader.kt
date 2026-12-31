package com.example.engine

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebStorage
import androidx.webkit.WebViewCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

data class ProjectPreflightResult(
    val ok: Boolean,
    val manifest: VfsManifest?,
    val projectRoot: File?,
    val launchUrl: String = "",
    val errors: List<String> = emptyList(),
    val warnings: List<String> = emptyList(),
    val allowedPermissions: Set<String> = emptySet(),
    val lastWorkingRevision: Int? = null
)

data class ParsedByteRange(
    val start: Long,
    val end: Long,
    val totalLength: Long
) {
    val contentLength: Long get() = (end - start + 1L).coerceAtLeast(0L)
}

/**
 * Multi-file Project Loader serving `/projects/<slug>/` cleanly at per-project HTTPS origin
 * `https://p-<slug>.aio.local/` via WebView `shouldInterceptRequest`.
 *
 * Implements Update 4 Loader Requirements:
 * - Dedicated per-project origin (`https://p-<slug>.aio.local/`) isolating storage & IndexedDB
 * - Complete MIME table (including `text/javascript` for `.js` / `.mjs` ES modules)
 * - Streaming HTTP `206 Partial Content` byte-range responses without full-file RAM buffering
 * - Exact case-sensitive file resolution with near-miss case-mismatch diagnostics
 * - `dist/` prebuilt fallback for bundle targets
 * - Revision `ETag` + `Cache-Control: no-cache` cache invalidation
 * - Strict path-traversal guard (`403 Forbidden`)
 * - Pre-flight `project.aio` + `requires` validation & permission scoping
 * - Last working revision tracking & one-tap rollback support
 */
class ProjectWebViewLoader(
    private val context: Context,
    private val vfs: AioSandboxVfs = AioSandboxVfs(context)
) {
    private val pathIndexCache = ConcurrentHashMap<String, Map<String, String>>()

    companion object {
        fun corsHeadersForOrigin(origin: String?): Map<String, String> = buildMap {
            if (!origin.isNullOrBlank()) {
                put("Access-Control-Allow-Origin", origin)
            }
            put("Vary", "Origin")
            put("Access-Control-Allow-Methods", "GET, POST, OPTIONS")
            put("Access-Control-Allow-Headers", "*")
        }

        fun corsHeadersForSlug(slug: String?): Map<String, String> {
            val clean = slug?.trim()?.lowercase(Locale.US)?.takeIf { it.isNotBlank() }
            val origin = clean?.let { "https://p-$it.aio.local" }
            return corsHeadersForOrigin(origin)
        }

        /**
         * Public, credential-free bundled static vendor JS assets (e.g. `muse-motion.js`, `three.module.min.js`)
         * must expose `Access-Control-Allow-Origin: *` so Chromium allows ES module imports across
         * `https://aio.ark.local/`, `https://p-<slug>.aio.local/`, and `loadDataWithBaseURL` origins.
         */
        fun corsHeadersForVendorAsset(): Map<String, String> = mapOf(
            "Access-Control-Allow-Origin" to "*",
            "Access-Control-Allow-Methods" to "GET, OPTIONS",
            "Access-Control-Allow-Headers" to "*",
            "Cache-Control" to "public, max-age=3600"
        )

        fun mimeTypeForPath(path: String): String {
            val clean = path.substringBefore('?').substringBefore('#').lowercase(Locale.US)
            return when {
                clean.endsWith(".html") || clean.endsWith(".htm") -> "text/html"
                clean.endsWith(".css") -> "text/css"
                clean.endsWith(".js") || clean.endsWith(".mjs") -> "text/javascript"
                clean.endsWith(".json") || clean.endsWith(".aio") || clean.endsWith(".map") -> "application/json"
                clean.endsWith(".svg") -> "image/svg+xml"
                clean.endsWith(".png") -> "image/png"
                clean.endsWith(".jpg") || clean.endsWith(".jpeg") -> "image/jpeg"
                clean.endsWith(".webp") -> "image/webp"
                clean.endsWith(".gif") -> "image/gif"
                clean.endsWith(".ico") -> "image/x-icon"
                clean.endsWith(".woff2") -> "font/woff2"
                clean.endsWith(".woff") -> "font/woff"
                clean.endsWith(".ttf") -> "font/ttf"
                clean.endsWith(".otf") -> "font/otf"
                clean.endsWith(".mp3") -> "audio/mpeg"
                clean.endsWith(".m4a") -> "audio/mp4"
                clean.endsWith(".ogg") -> "audio/ogg"
                clean.endsWith(".wav") -> "audio/wav"
                clean.endsWith(".mp4") -> "video/mp4"
                clean.endsWith(".webm") -> "video/webm"
                clean.endsWith(".wasm") -> "application/wasm"
                clean.endsWith(".md") || clean.endsWith(".txt") || clean.endsWith(".csv") -> "text/plain"
                else -> "application/octet-stream"
            }
        }

        fun isBinaryOrMediaMime(mime: String): Boolean {
            return mime.startsWith("audio/") ||
                mime.startsWith("video/") ||
                mime.startsWith("image/") ||
                mime.startsWith("font/") ||
                mime == "application/wasm" ||
                mime == "application/octet-stream"
        }

        /**
         * Parses HTTP `Range: bytes=start-end` header safely against [totalLength].
         * Returns `null` if no Range header, or a [Result] failure if the range is invalid/unsatisfiable.
         */
        fun parseByteRangeHeader(rangeHeader: String?, totalLength: Long): Result<ParsedByteRange>? {
            val raw = rangeHeader?.trim()?.takeIf { it.startsWith("bytes=", ignoreCase = true) } ?: return null
            if (totalLength <= 0L) return Result.failure(IllegalArgumentException("Empty resource"))
            val spec = raw.substring(6).substringBefore(',').trim()
            val dash = spec.indexOf('-')
            if (dash < 0) return Result.failure(IllegalArgumentException("Malformed Range"))

            val left = spec.substring(0, dash).trim()
            val right = spec.substring(dash + 1).trim()

            return runCatching {
                val start: Long
                val end: Long
                if (left.isEmpty()) {
                    val suffix = right.toLongOrNull() ?: error("Invalid suffix")
                    if (suffix <= 0L) error("Zero suffix")
                    start = (totalLength - suffix).coerceAtLeast(0L)
                    end = totalLength - 1L
                } else {
                    start = left.toLongOrNull() ?: error("Invalid start")
                    end = if (right.isEmpty()) totalLength - 1L else (right.toLongOrNull() ?: error("Invalid end")).coerceAtMost(totalLength - 1L)
                }
                if (start < 0L || start >= totalLength || end < start) {
                    error("Range out of bounds: $start-$end / $totalLength")
                }
                ParsedByteRange(start = start, end = end, totalLength = totalLength)
            }
        }

        fun resolveHostSlug(uri: Uri?): String? {
            val host = uri?.host?.lowercase(Locale.US)?.trim().orEmpty()
            if (!host.startsWith("p-") || !host.endsWith(".aio.local")) return null
            return host.removePrefix("p-").removeSuffix(".aio.local").takeIf { it.isNotBlank() }
        }

        fun clearOriginStorage(context: Context, manifest: VfsManifest) {
            val originUrl = manifest.projectOriginBaseUrl()
            val runClear = {
                runCatching { WebStorage.getInstance().deleteOrigin(originUrl) }
            }
            if (Looper.myLooper() == Looper.getMainLooper()) {
                runClear()
            } else {
                Handler(Looper.getMainLooper()).post { runClear() }
            }
        }
    }

    suspend fun preflightProject(projectIdOrSlug: String): ProjectPreflightResult = withContext(Dispatchers.IO) {
        val resolvedSlug = vfs.findProjectSlugByIdOrSlug(projectIdOrSlug) ?: vfs.resolveProjectSlug(projectIdOrSlug)
        val root = File(vfs.workRoot, resolvedSlug)
        if (!root.exists()) {
            return@withContext ProjectPreflightResult(
                ok = false,
                manifest = null,
                projectRoot = null,
                errors = listOf("Project directory not found: /projects/$resolvedSlug/")
            )
        }
        val manifest = vfs.readManifest(projectIdOrSlug)
            ?: return@withContext ProjectPreflightResult(
                ok = false,
                manifest = null,
                projectRoot = root,
                errors = listOf("Missing or corrupt project.aio manifest in /projects/$resolvedSlug/")
            )

        val (valid, validationIssues) = vfs.validateProject(manifest.projectId)
        val errors = validationIssues.toMutableList()
        val warnings = mutableListOf<String>()

        // Check run.main (or dist/ fallback)
        val mainRel = manifest.normalizedMainPath()
        val mainFile = vfs.resolveSafePath(root, mainRel)
        val distFallback = if (mainRel.startsWith("src/")) {
            vfs.resolveSafePath(root, "dist/" + mainRel.removePrefix("src/"))
        } else null
        if ((mainFile == null || !mainFile.exists()) && (distFallback == null || !distFallback.exists())) {
            if (!errors.any { it.contains("run.main") }) {
                errors += "Entry file missing: $mainRel"
            }
        } else {
            errors.removeAll { it.startsWith("run.main points to missing file") && distFallback?.exists() == true }
        }

        // Check requires.webview version if available
        val reqWebViewMin = Regex("""(\d+)""").find(manifest.webviewVersion)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 90
        val currentWvVer = runCatching {
            val pkg = WebViewCompat.getCurrentWebViewPackage(context)
            pkg?.versionName?.substringBefore('.')?.toIntOrNull()
        }.getOrNull()
        if (currentWvVer != null && currentWvVer < reqWebViewMin) {
            warnings += "Project requires WebView >= $reqWebViewMin (device has $currentWvVer)"
        }

        val lastWorking = readLastWorkingRevision(root)
        val launchUrl = manifest.projectOriginBaseUrl() + mainRel.trimStart('/')

        ProjectPreflightResult(
            ok = valid || (errors.isEmpty() && (mainFile?.exists() == true || distFallback?.exists() == true)),
            manifest = manifest,
            projectRoot = root,
            launchUrl = launchUrl,
            errors = errors,
            warnings = warnings,
            allowedPermissions = manifest.permissions.map { it.lowercase(Locale.US) }.toSet(),
            lastWorkingRevision = lastWorking
        )
    }

    /**
     * Marks the current revision of [projectIdOrSlug] as known-good after passing startup checks.
     */
    suspend fun markRevisionHealthy(projectIdOrSlug: String, revision: Int) = withContext(Dispatchers.IO) {
        val slug = vfs.findProjectSlugByIdOrSlug(projectIdOrSlug) ?: return@withContext
        val root = File(vfs.workRoot, slug)
        val marker = File(root, ".aio/last_working_rev.json").apply { parentFile?.mkdirs() }
        runCatching {
            val obj = JSONObject().apply {
                put("revision", revision.coerceAtLeast(1))
                put("verifiedAtMillis", System.currentTimeMillis())
            }
            marker.writeText(obj.toString())
        }
    }

    fun readLastWorkingRevision(projectRoot: File): Int? {
        val marker = File(projectRoot, ".aio/last_working_rev.json")
        if (!marker.exists()) return null
        return runCatching {
            JSONObject(marker.readText()).optInt("revision", 0).takeIf { it > 0 }
        }.getOrNull()
    }

    suspend fun restoreLastWorkingRevision(projectId: String): Result<String> = withContext(Dispatchers.IO) {
        val history = vfs.listHistory(projectId, 25)
        val latestSnap = history.firstOrNull()
            ?: return@withContext Result.failure(IllegalStateException("No previous working snapshot available."))
        val pair = vfs.readSnapshotContent(projectId, latestSnap.id)
            ?: return@withContext Result.failure(IllegalStateException("Snapshot backup missing on disk."))
        val (rec, oldContent) = pair
        vfs.syncSourceFileToVfs(
            projectId = projectId,
            rawPath = rec.relativePath,
            content = oldContent,
            advancePatchCounter = false,
            advanceRevision = true
        )
        Result.success("Restored ${rec.relativePath} from snapshot ${rec.id}")
    }

    /**
     * Synchronous request interceptor for WebView's background IO thread (`shouldInterceptRequest`).
     * Supports exact file serving, HTTP 206 streaming Range requests, ETag revision cache busting,
     * case-sensitivity near-miss errors, path-traversal protection, and `dist/` fallback.
     */
    fun interceptRequest(
        request: WebResourceRequest?,
        expectedProjectSlug: String? = null,
        expectedRevision: Int = 1,
        mainEntryHtmlTransform: ((String) -> String)? = null,
        onDiagnosticError: ((String) -> Unit)? = null
    ): WebResourceResponse? {
        val reqUri = request?.url ?: return null
        val method = request.method?.uppercase(Locale.US) ?: "GET"
        val hostSlug = resolveHostSlug(reqUri)
        val expectedSlug = expectedProjectSlug?.trim()?.takeIf { it.isNotBlank() }
        val corsHeaders = corsHeadersForSlug(expectedSlug ?: hostSlug)

        if (expectedSlug != null && hostSlug != null && !hostSlug.equals(expectedSlug, ignoreCase = true)) {
            onDiagnosticError?.invoke("Blocked cross-project request to p-$hostSlug.aio.local from project $expectedSlug")
            return textErrorResponse(
                403,
                "Forbidden",
                "403 Forbidden: cross-project access from $expectedSlug to $hostSlug is blocked",
                corsHeaders
            )
        }

        if (method == "OPTIONS") {
            return WebResourceResponse("text/plain", "UTF-8", 204, "No Content", corsHeaders, ByteArrayInputStream(ByteArray(0)))
        }

        // Handle bundled vendor libraries (e.g. Three.js & Muse Motion offline assets)
        val bundledPath = com.example.GameWindowActivity.resolveBundledVendorAssetPath(reqUri)
        if (bundledPath != null) {
            val mime = mimeTypeForPath(bundledPath)
            val stream = runCatching { context.applicationContext.assets.open(bundledPath) }.getOrNull()
            if (stream != null) {
                return WebResourceResponse(mime, "UTF-8", 200, "OK", corsHeadersForVendorAsset(), stream)
            }
        }

        tryServeAioMedia(request)?.let { return it }

        val effectiveHostSlug = hostSlug ?: return null
        val targetSlug = expectedSlug ?: effectiveHostSlug
        val projectRoot = File(vfs.workRoot, targetSlug)
        if (!projectRoot.exists()) {
            return textErrorResponse(404, "Not Found", "Project root missing: /projects/$targetSlug/", corsHeaders)
        }

        val rawPath = reqUri.encodedPath.orEmpty()
        val decodedPath = runCatching { Uri.decode(rawPath) }.getOrDefault(rawPath)

        // Favicon auto-empty 200 to prevent noisy browser console errors unless a custom file exists
        val normalizedSub = decodedPath.trimStart('/')
        if (normalizedSub.isBlank()) {
            val manifest = vfs.readManifestFileCompat(projectRoot)
            val entry = manifest?.normalizedMainPath() ?: "src/index.html"
            return serveRelativePath(
                projectRoot = projectRoot,
                manifest = manifest,
                relPath = entry,
                revision = manifest?.currentRevision ?: expectedRevision,
                corsHeaders = corsHeaders,
                rangeHeader = request.requestHeaders?.entries?.firstOrNull { it.key.equals("Range", true) }?.value,
                mainEntryHtmlTransform = mainEntryHtmlTransform,
                onDiagnosticError = onDiagnosticError
            )
        }

        // Check path traversal explicitly (LD7), including backslashes, null bytes, and double-encoding
        if (decodedPath.contains("..") ||
            decodedPath.contains('\\') ||
            decodedPath.contains('\u0000') ||
            rawPath.contains("%2e%2e", ignoreCase = true) ||
            rawPath.contains("%252e", ignoreCase = true) ||
            normalizedSub.startsWith("/")
        ) {
            onDiagnosticError?.invoke("Blocked path traversal attempt: $decodedPath")
            return textErrorResponse(403, "Forbidden", "403 Forbidden: path traversal outside project root is blocked ($decodedPath)", corsHeaders)
        }

        val manifest = vfs.readManifestFileCompat(projectRoot)
        if ((normalizedSub.equals("favicon.ico", true) || normalizedSub.equals("favicon.png", true)) &&
            !File(projectRoot, normalizedSub).exists()
        ) {
            return WebResourceResponse("image/x-icon", "UTF-8", 200, "OK", corsHeaders, ByteArrayInputStream(ByteArray(0)))
        }

        val rangeHeader = request.requestHeaders?.entries?.firstOrNull { it.key.equals("Range", true) }?.value
        return serveRelativePath(
            projectRoot = projectRoot,
            manifest = manifest,
            relPath = normalizedSub,
            revision = manifest?.currentRevision ?: expectedRevision,
            corsHeaders = corsHeaders,
            rangeHeader = rangeHeader,
            mainEntryHtmlTransform = mainEntryHtmlTransform,
            onDiagnosticError = onDiagnosticError
        )
    }

    private fun getOrBuildPathIndex(projectRoot: File, revision: Int): Map<String, String> {
        val cacheKey = "${projectRoot.absolutePath}::$revision"
        pathIndexCache[cacheKey]?.let { return it }
        val built = buildMap {
            projectRoot.walkTopDown()
                .filter { f ->
                    if (!f.isFile) return@filter false
                    val r = f.relativeTo(projectRoot).path.replace('\\', '/')
                    !r.startsWith(".history/")
                }
                .forEach { f ->
                    val r = f.relativeTo(projectRoot).path.replace('\\', '/')
                    put(r.lowercase(Locale.US), r)
                }
        }
        if (pathIndexCache.size > 32) pathIndexCache.clear()
        pathIndexCache[cacheKey] = built
        return built
    }

    private fun serveRelativePath(
        projectRoot: File,
        manifest: VfsManifest?,
        relPath: String,
        revision: Int,
        corsHeaders: Map<String, String>,
        rangeHeader: String?,
        mainEntryHtmlTransform: ((String) -> String)?,
        onDiagnosticError: ((String) -> Unit)?
    ): WebResourceResponse {
        val cleanRel = AioSandboxVfs.stripResPrefix(relPath).removePrefix("./")
        val candidate = vfs.resolveSafePath(projectRoot, cleanRel)
            ?: run {
                onDiagnosticError?.invoke("Forbidden path outside project sandbox: $cleanRel")
                return textErrorResponse(403, "Forbidden", "403 Forbidden: $cleanRel", corsHeaders)
            }

        var resolvedFile: File? = when {
            candidate.exists() && candidate.isFile -> candidate
            cleanRel.startsWith("src/") -> {
                val distAlt = vfs.resolveSafePath(projectRoot, "dist/" + cleanRel.removePrefix("src/"))
                if (distAlt != null && distAlt.exists() && distAlt.isFile) distAlt else null
            }
            !cleanRel.contains('/') -> {
                // Support relative requests like `./styles.css` resolving from `src/` when main is `src/index.html`
                val mainDir = manifest?.normalizedMainPath()?.substringBeforeLast('/', "")?.takeIf { it.isNotBlank() }
                val scoped = if (mainDir != null) vfs.resolveSafePath(projectRoot, "$mainDir/$cleanRel") else null
                if (scoped != null && scoped.exists() && scoped.isFile) scoped else null
            }
            else -> null
        }

        // Also resolve sibling assets relative to main entry directory if requested cleanly
        if (resolvedFile == null) {
            val mainDir = manifest?.normalizedMainPath()?.substringBeforeLast('/', "")?.takeIf { it.isNotBlank() }
            if (mainDir != null && !cleanRel.startsWith("$mainDir/")) {
                val nested = vfs.resolveSafePath(projectRoot, "$mainDir/$cleanRel")
                if (nested != null && nested.exists() && nested.isFile) {
                    resolvedFile = nested
                }
            }
        }

        if (resolvedFile == null) {
            // Exact case check & near-miss error via cached index (no repeated disk walks on 404)
            val index = getOrBuildPathIndex(projectRoot, revision)
            val actualRel = index[cleanRel.lowercase(Locale.US)]
                ?: index["src/$cleanRel".lowercase(Locale.US)]
            if (actualRel != null) {
                val msg = "Case-sensitivity mismatch: you wrote '$cleanRel', the file is '$actualRel'"
                onDiagnosticError?.invoke(msg)
                return textErrorResponse(404, "Not Found", msg, corsHeaders)
            }
            val msg = "404 Not Found: '$cleanRel' does not exist in /projects/${projectRoot.name}/"
            onDiagnosticError?.invoke(msg)
            return textErrorResponse(404, "Not Found", msg, corsHeaders)
        }

        val mime = mimeTypeForPath(resolvedFile.name)
        val totalLength = resolvedFile.length()
        val etag = "\"r${revision}-${resolvedFile.lastModified()}-${totalLength}\""

        // Optional HTML bridge injection for entry HTML file
        val actualRel = resolvedFile.relativeTo(projectRoot).path.replace('\\', '/')
        val isMainEntry = manifest != null &&
            (actualRel == manifest.normalizedMainPath() || actualRel == "dist/" + manifest.normalizedMainPath().removePrefix("src/"))
        if (isMainEntry && mime == "text/html" && mainEntryHtmlTransform != null) {
            val rawHtml = runCatching { resolvedFile.readText(Charsets.UTF_8) }.getOrDefault("")
            val transformed = mainEntryHtmlTransform(rawHtml).toByteArray(Charsets.UTF_8)
            val headers = buildMap {
                putAll(corsHeaders)
                put("ETag", etag)
                put("Cache-Control", "no-cache")
                put("Accept-Ranges", "bytes")
                put("Content-Length", transformed.size.toString())
            }
            return WebResourceResponse("text/html", "UTF-8", 200, "OK", headers, ByteArrayInputStream(transformed))
        }

        // Handle HTTP 206 Partial Content streaming for audio/video seeking & media (LD2)
        val parsedRangeResult = parseByteRangeHeader(rangeHeader, totalLength)
        if (parsedRangeResult != null) {
            val range = parsedRangeResult.getOrNull()
                ?: return WebResourceResponse(
                    "text/plain",
                    "UTF-8",
                    416,
                    "Range Not Satisfiable",
                    corsHeaders + mapOf("Content-Range" to "bytes */$totalLength"),
                    ByteArrayInputStream(ByteArray(0))
                )
            val fis = FileInputStream(resolvedFile)
            try {
                skipFully(fis, range.start)
            } catch (t: Throwable) {
                runCatching { fis.close() }
                throw t
            }
            val bounded = BoundedFileRangeInputStream(fis, range.contentLength)
            val headers = buildMap {
                putAll(corsHeaders)
                put("ETag", etag)
                put("Cache-Control", "no-cache")
                put("Accept-Ranges", "bytes")
                put("Content-Range", "bytes ${range.start}-${range.end}/${range.totalLength}")
                put("Content-Length", range.contentLength.toString())
            }
            val encoding = if (isBinaryOrMediaMime(mime)) null else "UTF-8"
            return WebResourceResponse(mime, encoding, 206, "Partial Content", headers, bounded)
        }

        val headers = buildMap {
            putAll(corsHeaders)
            put("ETag", etag)
            put("Cache-Control", "no-cache")
            put("Accept-Ranges", "bytes")
            put("Content-Length", totalLength.toString())
        }
        val encoding = if (isBinaryOrMediaMime(mime)) null else "UTF-8"
        return WebResourceResponse(mime, encoding, 200, "OK", headers, FileInputStream(resolvedFile))
    }

    fun tryServeAioMedia(request: WebResourceRequest?): WebResourceResponse? {
        val reqUri = request?.url ?: return null
        val scheme = reqUri.scheme?.lowercase(Locale.US).orEmpty()
        val host = reqUri.host?.lowercase(Locale.US).orEmpty()
        val path = reqUri.path.orEmpty()
        val candidateName: String? = when {
            (scheme == "https" || scheme == "http") &&
                (host == "aio.ark.local" || (host.startsWith("p-") && host.endsWith(".aio.local"))) &&
                path.startsWith("/aio-media/") -> path.removePrefix("/aio-media/")
            scheme == "aio-media" || scheme == "aio-audio" -> path.ifBlank { reqUri.schemeSpecificPart }.substringAfterLast('/')
            else -> null
        }
        val cleanName = candidateName?.trim()?.substringBefore('?')?.substringBefore('#')?.takeIf {
            it.isNotBlank() &&
                !it.contains('/') &&
                !it.contains('\\') &&
                !it.contains("..") &&
                !it.contains('\u0000')
        } ?: return null

        val allowedRoots = listOf(
            File(context.applicationContext.filesDir, "creative_assets"),
            File(context.applicationContext.filesDir, "aio_saved_media")
        )
        val targetFile = allowedRoots.firstNotNullOfOrNull { root ->
            runCatching {
                val rootCanon = root.canonicalFile
                val candidate = File(rootCanon, cleanName).canonicalFile
                if (candidate.path.startsWith(rootCanon.path + File.separator) && candidate.isFile && candidate.exists()) {
                    candidate
                } else null
            }.getOrNull()
        } ?: return null

        val mediaCors = corsHeadersForVendorAsset()
        if (request.method.equals("OPTIONS", ignoreCase = true)) {
            return WebResourceResponse("text/plain", "UTF-8", 204, "No Content", mediaCors, ByteArrayInputStream(ByteArray(0)))
        }
        val mime = mimeTypeForPath(targetFile.name)
        val totalLength = targetFile.length()
        val rangeHeader = request.requestHeaders?.entries?.firstOrNull { it.key.equals("Range", true) }?.value
        val parsedRange = parseByteRangeHeader(rangeHeader, totalLength)
        if (parsedRange != null) {
            val range = parsedRange.getOrNull() ?: return WebResourceResponse(
                "text/plain",
                "UTF-8",
                416,
                "Range Not Satisfiable",
                mediaCors + mapOf("Content-Range" to "bytes */$totalLength"),
                ByteArrayInputStream(ByteArray(0))
            )
            val fis = FileInputStream(targetFile)
            try {
                skipFully(fis, range.start)
            } catch (t: Throwable) {
                runCatching { fis.close() }
                throw t
            }
            val headers = mediaCors + mapOf(
                "Accept-Ranges" to "bytes",
                "Content-Range" to "bytes ${range.start}-${range.end}/${range.totalLength}",
                "Content-Length" to range.contentLength.toString()
            )
            val encoding = if (isBinaryOrMediaMime(mime)) null else "UTF-8"
            return WebResourceResponse(mime, encoding, 206, "Partial Content", headers, BoundedFileRangeInputStream(fis, range.contentLength))
        }
        val headers = mediaCors + mapOf(
            "Accept-Ranges" to "bytes",
            "Content-Length" to totalLength.toString()
        )
        val encoding = if (isBinaryOrMediaMime(mime)) null else "UTF-8"
        return WebResourceResponse(mime, encoding, 200, "OK", headers, FileInputStream(targetFile))
    }

    private fun skipFully(stream: InputStream, bytesToSkip: Long) {
        var remaining = bytesToSkip
        while (remaining > 0L) {
            val skipped = stream.skip(remaining)
            if (skipped > 0L) {
                remaining -= skipped
            } else {
                if (stream.read() < 0) break
                remaining--
            }
        }
    }

    private fun textErrorResponse(
        status: Int,
        reason: String,
        body: String,
        corsHeaders: Map<String, String> = corsHeadersForSlug(null)
    ): WebResourceResponse {
        val bytes = body.toByteArray(Charsets.UTF_8)
        return WebResourceResponse(
            "text/plain",
            "UTF-8",
            status,
            reason,
            corsHeaders + mapOf("Cache-Control" to "no-store", "Content-Length" to bytes.size.toString()),
            ByteArrayInputStream(bytes)
        )
    }

    private class BoundedFileRangeInputStream(
        private val inner: InputStream,
        private var remaining: Long
    ) : InputStream() {
        override fun read(): Int {
            if (remaining <= 0L) return -1
            val b = inner.read()
            if (b >= 0) remaining--
            return b
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (remaining <= 0L) return -1
            val toRead = minOf(len.toLong(), remaining).toInt()
            val n = inner.read(b, off, toRead)
            if (n > 0) remaining -= n.toLong()
            return n
        }

        override fun close() {
            inner.close()
        }
    }
}

private fun AioSandboxVfs.readManifestFileCompat(dir: File): VfsManifest? {
    val f = File(dir, AioSandboxVfs.MANIFEST_FILENAME).takeIf { it.exists() }
        ?: File(dir, AioSandboxVfs.LEGACY_MANIFEST_FILENAME).takeIf { it.exists() }
        ?: return null
    return VfsManifest.fromJson(runCatching { f.readText() }.getOrDefault(""))
}
