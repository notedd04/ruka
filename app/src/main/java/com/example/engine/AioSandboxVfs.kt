package com.example.engine

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

data class DuskQuotaStatus(
    val usedBytes: Long,
    val maxBytes: Long = AioSandboxVfs.DUSK_MAX_CONTAINER_BYTES,
    val projectCount: Int,
    val fileCount: Int,
    val snapshotCount: Int,
    val prunedSnapshots: Int = 0
) {
    val remainingBytes: Long
        get() = (maxBytes - usedBytes).coerceAtLeast(0L)

    val usedPercent: Float
        get() = ((usedBytes.toDouble() / maxBytes.coerceAtLeast(1L).toDouble()) * 100.0)
            .toFloat()
            .coerceIn(0f, 100f)

    fun formattedUsed(): String = formatBytes(usedBytes)
    fun formattedMax(): String = formatBytes(maxBytes)
    fun formattedRemaining(): String = formatBytes(remainingBytes)

    companion object {
        fun formatBytes(bytes: Long): String {
            val safe = bytes.coerceAtLeast(0L)
            return when {
                safe >= 1024L * 1024L * 1024L -> String.format(Locale.US, "%.2f GB", safe / (1024.0 * 1024.0 * 1024.0))
                safe >= 1024L * 1024L -> String.format(Locale.US, "%.2f MB", safe / (1024.0 * 1024.0))
                safe >= 1024L -> String.format(Locale.US, "%.1f KB", safe / 1024.0)
                else -> "$safe B"
            }
        }
    }
}

data class DuskFileEntry(
    val relativePath: String,
    val sizeBytes: Long,
    val lineCount: Int,
    val sha256: String,
    val language: String,
    val updatedAtMillis: Long
)

data class VfsSnapshotRecord(
    val id: String,
    val relativePath: String,
    val backupFileName: String,
    val contentHash: String,
    val reason: String,
    val createdAtMillis: Long
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("relativePath", relativePath)
        put("backupFileName", backupFileName)
        put("contentHash", contentHash)
        put("reason", reason)
        put("createdAtMillis", createdAtMillis)
    }

    companion object {
        fun fromJson(obj: JSONObject?): VfsSnapshotRecord? {
            if (obj == null) return null
            val id = obj.optString("id").trim()
            val rel = obj.optString("relativePath").trim()
            val backup = obj.optString("backupFileName").trim()
            if (id.isBlank() || rel.isBlank() || backup.isBlank()) return null
            return VfsSnapshotRecord(
                id = id,
                relativePath = rel,
                backupFileName = backup,
                contentHash = obj.optString("contentHash"),
                reason = obj.optString("reason", "snapshot"),
                createdAtMillis = obj.optLong("createdAtMillis", 0L)
            )
        }
    }
}

/**
 * Manifest-driven `project.aio` model (capped at 8 KB, atomic write, forward-compatible).
 */
data class VfsManifest(
    val projectId: String,
    val slug: String,
    val title: String,
    val currentRevision: Int,
    val patchCount: Int,
    val activeHash: String,
    val entryPath: String,
    val category: String,
    val createdAtMillis: Long,
    val updatedAtMillis: Long,
    val storageBackend: String = "github",
    val remoteRef: String = "",
    val movedToProjectId: String = "",
    val movedNote: String = "",
    val format: Int = 1,
    val description: String = "",
    val iconPath: String = "assets/icon.png",
    val thumbnailPath: String = ".aio/thumb.jpg",
    val tags: List<String> = emptyList(),
    val favorite: Boolean = false,
    val runtime: String = "webview",
    val orientation: String = "portrait",
    val themeColor: String = "#121212",
    val bridgeVersion: String = ">=1.0",
    val permissions: List<String> = emptyList(),
    val webviewVersion: String = ">=90",
    val scripts: Map<String, String> = mapOf("check" to "scripts/check.dsh", "test" to "scripts/test.dsh"),
    val hooks: Map<String, String> = emptyMap(),
    val parentProjectId: String = "",
    val status: String = "active",
    val androidPackageId: String = "",
    val androidVersionCode: Int = 1,
    val androidMinSdk: Int = 26,
    val androidSigningAlias: String = "",
    val activePointId: String = "",
    val extraUnknownJson: Map<String, Any> = emptyMap()
) {
    fun projectOriginHost(): String {
        val safeSlug = slug.lowercase().replace(Regex("[^a-z0-9-]"), "").trim('-').take(36)
        val hostPart = safeSlug.ifBlank { projectId.lowercase().replace(Regex("[^a-z0-9-]"), "").take(16).ifBlank { "default" } }
        return "p-$hostPart.aio.local"
    }

    fun projectOriginBaseUrl(): String = "https://${projectOriginHost()}/"

    fun normalizedMainPath(): String = AioSandboxVfs.stripResPrefix(entryPath).ifBlank { "src/index.html" }

    fun toJson(): JSONObject {
        val iso = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }.format(Date(updatedAtMillis))

        return JSONObject().apply {
            // Preserve unknown keys for forward compatibility (PM3)
            extraUnknownJson.forEach { (k, v) -> put(k, v) }

            put("format", format.coerceAtLeast(1))
            put("id", projectId)
            put("slug", slug)
            put("name", title)
            put("description", description)
            put("type", category)
            put("version", JSONObject().apply {
                put("revision", currentRevision.coerceAtLeast(1))
                put("patchCount", patchCount.coerceAtLeast(0))
                put("updated", iso)
                put("updatedAtMillis", updatedAtMillis)
                put("createdAtMillis", createdAtMillis)
                if (activeHash.isNotBlank()) put("activeHash", activeHash)
            })
            put("icon", iconPath)
            put("thumbnail", thumbnailPath)
            put("tags", JSONArray(tags))
            put("favorite", favorite)
            put("starred", favorite)
            put("run", JSONObject().apply {
                put("runtime", runtime.ifBlank { "webview" })
                put("main", normalizedMainPath())
                put("orientation", orientation.ifBlank { "portrait" })
                put("theme_color", themeColor.ifBlank { "#121212" })
            })
            put("requires", JSONObject().apply {
                put("bridge", bridgeVersion.ifBlank { ">=1.0" })
                put("permissions", JSONArray(permissions))
                put("webview", webviewVersion.ifBlank { ">=90" })
            })
            put("scripts", JSONObject().apply {
                scripts.forEach { (k, v) -> put(k, v) }
            })
            if (hooks.isNotEmpty()) {
                put("hooks", JSONObject().apply {
                    hooks.forEach { (k, v) -> put(k, v) }
                })
            }
            put("origin", JSONObject().apply {
                put("backend", storageBackend.ifBlank { "github" })
                if (remoteRef.isNotBlank()) put("remote", remoteRef)
                put("parent", if (parentProjectId.isNotBlank()) parentProjectId else JSONObject.NULL)
            })
            put("status", status.ifBlank { "active" })
            if (movedToProjectId.isNotBlank()) put("movedToProjectId", movedToProjectId)
            if (movedNote.isNotBlank()) put("movedNote", movedNote)
            if (activePointId.isNotBlank()) put("activePointId", activePointId)
            if (androidPackageId.isNotBlank() || category == "android-app" || category == "android_app") {
                put("android", JSONObject().apply {
                    put("packageId", androidPackageId.ifBlank { "com.dusk.${slug.replace(Regex("[^a-z0-9]"), "").take(16).ifBlank { "app" }}" })
                    put("versionCode", androidVersionCode.coerceAtLeast(1))
                    put("minSdk", androidMinSdk.coerceAtLeast(24))
                    if (androidSigningAlias.isNotBlank()) put("signingAlias", androidSigningAlias)
                })
            }
        }
    }

    companion object {
        private val KNOWN_TOP_KEYS = setOf(
            "format", "id", "projectId", "slug", "name", "title", "description", "type", "category",
            "version", "currentRevision", "patchCount", "activeHash", "createdAtMillis", "updatedAtMillis",
            "icon", "thumbnail", "tags", "favorite", "starred", "run", "entryPath", "requires",
            "scripts", "hooks", "origin", "storageBackend", "remoteRef", "status", "movedToProjectId",
            "movedNote", "activePointId", "android"
        )

        fun fromJson(raw: String): VfsManifest? = runCatching {
            val obj = JSONObject(raw)
            val versionObj = obj.optJSONObject("version")
            val runObj = obj.optJSONObject("run")
            val reqObj = obj.optJSONObject("requires")
            val originObj = obj.optJSONObject("origin")
            val androidObj = obj.optJSONObject("android")
            val scriptsObj = obj.optJSONObject("scripts")
            val hooksObj = obj.optJSONObject("hooks")

            val id = obj.optString("id").ifBlank { obj.optString("projectId") }.trim()
            val slug = obj.optString("slug").trim()
            val name = obj.optString("name").ifBlank { obj.optString("title", "AIO Project") }.trim()
            val type = obj.optString("type").ifBlank { obj.optString("category", "web-app") }.trim()
            val rev = versionObj?.optInt("revision", 0)?.takeIf { it > 0 }
                ?: obj.optInt("currentRevision", 1).coerceAtLeast(1)
            val patches = versionObj?.optInt("patchCount", 0)?.takeIf { it >= 0 }
                ?: obj.optInt("patchCount", 0).coerceAtLeast(0)
            val now = System.currentTimeMillis()
            val createdMs = versionObj?.optLong("createdAtMillis", 0L)?.takeIf { it > 0L }
                ?: obj.optLong("createdAtMillis", now)
            val updatedMs = versionObj?.optLong("updatedAtMillis", 0L)?.takeIf { it > 0L }
                ?: obj.optLong("updatedAtMillis", now)
            val hash = versionObj?.optString("activeHash").orEmpty().ifBlank { obj.optString("activeHash") }
            val rawMain = runObj?.optString("main").orEmpty().ifBlank { obj.optString("entryPath", "src/index.html") }
            val fav = obj.optBoolean("favorite", obj.optBoolean("starred", false))

            val tagsList = buildList {
                val arr = obj.optJSONArray("tags")
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val t = arr.optString(i).trim()
                        if (t.isNotBlank()) add(t)
                    }
                }
            }
            val permList = buildList {
                val arr = reqObj?.optJSONArray("permissions")
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val p = arr.optString(i).trim()
                        if (p.isNotBlank()) add(p)
                    }
                }
            }
            val scriptsMap = linkedMapOf<String, String>()
            scriptsObj?.keys()?.forEach { k -> scriptsMap[k] = scriptsObj.optString(k) }
            if (scriptsMap.isEmpty()) {
                scriptsMap["check"] = "scripts/check.dsh"
                scriptsMap["test"] = "scripts/test.dsh"
            }
            val hooksMap = linkedMapOf<String, String>()
            hooksObj?.keys()?.forEach { k -> hooksMap[k] = hooksObj.optString(k) }

            val unknown = linkedMapOf<String, Any>()
            obj.keys().forEach { k ->
                if (k !in KNOWN_TOP_KEYS) {
                    obj.opt(k)?.let { unknown[k] = it }
                }
            }

            VfsManifest(
                projectId = id.ifBlank { slug.ifBlank { UUID.randomUUID().toString() } },
                slug = slug.ifBlank { id.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').ifBlank { "project" } },
                title = name.ifBlank { "AIO Project" },
                currentRevision = rev,
                patchCount = patches,
                activeHash = hash,
                entryPath = AioSandboxVfs.stripResPrefix(rawMain).ifBlank { "src/index.html" },
                category = type.ifBlank { "web-app" },
                createdAtMillis = createdMs,
                updatedAtMillis = updatedMs,
                storageBackend = originObj?.optString("backend").orEmpty()
                    .ifBlank { obj.optString("storageBackend", "github") }.ifBlank { "github" },
                remoteRef = originObj?.optString("remote").orEmpty().ifBlank { obj.optString("remoteRef", "") },
                movedToProjectId = obj.optString("movedToProjectId", ""),
                movedNote = obj.optString("movedNote", ""),
                format = obj.optInt("format", 1).coerceAtLeast(1),
                description = obj.optString("description", ""),
                iconPath = obj.optString("icon", "assets/icon.png").let { AioSandboxVfs.stripResPrefix(it) },
                thumbnailPath = obj.optString("thumbnail", ".aio/thumb.jpg").let { AioSandboxVfs.stripResPrefix(it) },
                tags = tagsList,
                favorite = fav,
                runtime = runObj?.optString("runtime", "webview").orEmpty().ifBlank { "webview" },
                orientation = runObj?.optString("orientation", "portrait").orEmpty().ifBlank { "portrait" },
                themeColor = runObj?.optString("theme_color", "#121212").orEmpty().ifBlank { "#121212" },
                bridgeVersion = reqObj?.optString("bridge", ">=1.0").orEmpty().ifBlank { ">=1.0" },
                permissions = permList,
                webviewVersion = reqObj?.optString("webview", ">=90").orEmpty().ifBlank { ">=90" },
                scripts = scriptsMap,
                hooks = hooksMap,
                parentProjectId = originObj?.optString("parent").orEmpty().takeIf { it != "null" }.orEmpty(),
                status = obj.optString("status", "active").ifBlank { "active" },
                androidPackageId = androidObj?.optString("packageId", "").orEmpty(),
                androidVersionCode = androidObj?.optInt("versionCode", 1) ?: 1,
                androidMinSdk = androidObj?.optInt("minSdk", 26) ?: 26,
                androidSigningAlias = androidObj?.optString("signingAlias", "").orEmpty(),
                activePointId = obj.optString("activePointId", ""),
                extraUnknownJson = unknown
            )
        }.getOrNull()
    }
}

data class VfsWriteOutcome(
    val success: Boolean,
    val relativePath: String,
    val newHash: String = "",
    val snapshotId: String = "",
    val revision: Int = 1,
    val errorCode: String? = null,
    val message: String = ""
)

data class VfsMigrationResult(
    val migratedCount: Int,
    val projectIds: List<String>
)

sealed class DuskVirtualPathTarget {
    data class ProjectFile(val projectId: String, val slug: String, val projectRoot: File, val relativePath: String, val physicalFile: File) : DuskVirtualPathTarget()
    data class SystemReadOnlyFile(val virtualPath: String, val physicalFile: File) : DuskVirtualPathTarget()
    data class ElevatedRequired(val virtualPath: String, val reason: String) : DuskVirtualPathTarget()
}

/**
 * Dusk 4 GB Sparse Virtual OS rooted at `/projects/<slug>/` (with `/home/dusk/`, `/usr/share/dusk/`, `/tmp/`, `/var/cache/dusk/`):
 * - Manifest-driven `project.aio` architecture (atomic writes, <= 8 KB hard cap, JSON Schema check, forward-compatible)
 * - Fast manifest index cache at `/var/cache/dusk/projects.idx` so listing 300+ projects runs in < 100 ms
 * - Automatic migration of legacy `/dusk/home/projects/`, `/rooms/`, `aio.json`, and monolithic single-file creations
 * - Portable `.aiop` project export/import and Clean Architecture scaffolding
 */
class AioSandboxVfs(
    private val context: Context
) {
    companion object {
        const val DUSK_MAX_CONTAINER_BYTES: Long = 4L * 1024L * 1024L * 1024L
        const val DUSK_SOFT_PRUNE_THRESHOLD: Long = (DUSK_MAX_CONTAINER_BYTES * 85L) / 100L
        const val MANIFEST_FILENAME = "project.aio"
        const val LEGACY_MANIFEST_FILENAME = "aio.json"
        const val LEGACY_ROOM_MANIFEST_FILENAME = "room.json"
        const val MANIFEST_MAX_BYTES = 8 * 1024
        const val AIO_URI_PREFIX = "aio://project/"
        const val DUSK_URI_PREFIX = "dusk://project/"

        fun stripResPrefix(rawPath: String): String {
            val trimmed = rawPath.trim().replace('\\', '/')
            return if (trimmed.startsWith("res://", ignoreCase = true)) {
                trimmed.substring(6).trimStart('/')
            } else {
                trimmed.trimStart('/')
            }
        }

        fun buildAioFileUri(projectId: String, relativePath: String, revision: Int = 0): String {
            val cleanId = projectId.trim().ifBlank { "default" }
            val cleanPath = stripResPrefix(relativePath)
            return if (revision > 0) "$AIO_URI_PREFIX$cleanId/$cleanPath@r$revision" else "$AIO_URI_PREFIX$cleanId/$cleanPath"
        }

        fun buildDuskFileUri(projectId: String, relativePath: String): String =
            buildAioFileUri(projectId, relativePath)

        fun parseDuskFileUri(uri: String): Pair<String, String>? {
            val trimmed = uri.trim()
            val prefix = when {
                trimmed.startsWith(AIO_URI_PREFIX) -> AIO_URI_PREFIX
                trimmed.startsWith(DUSK_URI_PREFIX) -> DUSK_URI_PREFIX
                else -> return null
            }
            val rest = trimmed.removePrefix(prefix)
            val slashIdx = rest.indexOf('/')
            if (slashIdx <= 0 || slashIdx >= rest.lastIndex) return null
            val projectId = rest.substring(0, slashIdx)
            val rawRel = rest.substring(slashIdx + 1)
            val revIdx = rawRel.lastIndexOf("@r")
            val relPath = if (revIdx > 0 && rawRel.substring(revIdx + 2).all { it.isDigit() }) {
                rawRel.substring(0, revIdx)
            } else rawRel
            return projectId to relPath
        }

        val PROJECT_SCHEMA_JSON = """
            {
              "${'$'}schema": "https://json-schema.org/draft/2020-12/schema",
              "title": "AIO Project Manifest (project.aio)",
              "type": "object",
              "required": ["format", "id", "slug", "name", "type", "run"],
              "properties": {
                "format": { "type": "integer", "minimum": 1 },
                "id": { "type": "string", "minLength": 1 },
                "slug": { "type": "string", "minLength": 1 },
                "name": { "type": "string", "minLength": 1 },
                "description": { "type": "string" },
                "type": { "type": "string", "enum": ["web-app", "game", "game-engine", "game_engine", "site", "android-app", "android_app", "alarm_system", "docs", "scripts", "library", "app"] },
                "favorite": { "type": "boolean" },
                "status": { "type": "string", "enum": ["active", "moved-on", "archived"] },
                "run": {
                  "type": "object",
                  "required": ["runtime", "main"],
                  "properties": {
                    "runtime": { "type": "string", "enum": ["webview", "android", "script"] },
                    "main": { "type": "string", "minLength": 1 },
                    "orientation": { "type": "string" },
                    "theme_color": { "type": "string" }
                  }
                }
              }
            }
        """.trimIndent()
    }

    val duskRoot: File
        get() = File(context.filesDir, "dusk").apply {
            mkdirs()
            File(this, ".dusk").mkdirs()
            File(this, "projects").mkdirs()
            File(this, "home/dusk").mkdirs()
            File(this, "usr/share/dusk/schema").mkdirs()
            File(this, "tmp").mkdirs()
            File(this, "var/cache/dusk").mkdirs()
            val schemaFile = File(this, "usr/share/dusk/schema/project.schema.json")
            if (!schemaFile.exists()) {
                runCatching { schemaFile.writeText(PROJECT_SCHEMA_JSON) }
            }
        }

    val workRoot: File
        get() {
            val projectsDir = File(duskRoot, "projects").apply { mkdirs() }
            migrateLegacyDirectoriesIfPresent(projectsDir)
            return projectsDir
        }

    val homeDuskDir: File get() = File(duskRoot, "home/dusk").apply { mkdirs() }
    val usrShareDuskDir: File get() = File(duskRoot, "usr/share/dusk").apply { mkdirs() }
    val tmpDir: File get() = File(duskRoot, "tmp").apply { mkdirs() }
    val varCacheDuskDir: File get() = File(duskRoot, "var/cache/dusk").apply { mkdirs() }

    private val legacyWorkRoot: File get() = File(context.filesDir, "work")
    private val legacyDuskHomeProjectsRoot: File get() = File(duskRoot, "home/projects")
    private val legacyRoomsRoot: File get() = File(duskRoot, "rooms")

    private fun quotaLedgerFile(): File = File(duskRoot, ".dusk/quota.json")
    private fun slugFileMapFile(): File = File(workRoot, ".project_slugs.json")
    private fun projectIndexCacheFile(): File = File(varCacheDuskDir, "projects.idx")

    @Synchronized
    private fun migrateLegacyDirectoriesIfPresent(targetProjectsDir: File) {
        val sources = listOf(legacyDuskHomeProjectsRoot, legacyRoomsRoot, legacyWorkRoot)
        var migratedAny = false
        for (srcRoot in sources) {
            if (!srcRoot.exists() || !srcRoot.isDirectory) continue
            val children = srcRoot.listFiles().orEmpty()
            if (children.isEmpty()) continue

            val targetSlugsFile = File(targetProjectsDir, ".project_slugs.json")
            val legacySlugsFile = File(srcRoot, ".project_slugs.json")
            if (legacySlugsFile.exists()) {
                runCatching {
                    val merged = if (targetSlugsFile.exists()) JSONObject(targetSlugsFile.readText()) else JSONObject()
                    val legacyObj = JSONObject(legacySlugsFile.readText())
                    val keys = legacyObj.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        if (!merged.has(k)) merged.put(k, legacyObj.optString(k))
                    }
                    targetSlugsFile.writeText(merged.toString(2))
                }
                legacySlugsFile.delete()
            }

            children.filter { it.isDirectory && !it.name.startsWith(".") }.forEach { oldProjDir ->
                val dest = File(targetProjectsDir, oldProjDir.name)
                if (!dest.exists()) {
                    if (!oldProjDir.renameTo(dest)) {
                        runCatching {
                            oldProjDir.copyRecursively(dest, overwrite = false)
                            oldProjDir.deleteRecursively()
                        }
                    }
                    migratedAny = true
                } else if (File(dest, MANIFEST_FILENAME).exists() || File(dest, LEGACY_MANIFEST_FILENAME).exists()) {
                    oldProjDir.deleteRecursively()
                }
            }
        }

        // Migrate any aio.json / room.json -> project.aio cleanly with backup
        targetProjectsDir.listFiles().orEmpty().filter { it.isDirectory && !it.name.startsWith(".") }.forEach { projDir ->
            val projectAio = File(projDir, MANIFEST_FILENAME)
            val legacyAio = File(projDir, LEGACY_MANIFEST_FILENAME)
            val legacyRoom = File(projDir, LEGACY_ROOM_MANIFEST_FILENAME)
            if (!projectAio.exists() && (legacyAio.exists() || legacyRoom.exists())) {
                val srcFile = if (legacyAio.exists()) legacyAio else legacyRoom
                val parsed = VfsManifest.fromJson(runCatching { srcFile.readText() }.getOrDefault(""))
                if (parsed != null) {
                    val bakDir = File(projDir, ".aio/migration_backup").apply { mkdirs() }
                    runCatching { srcFile.copyTo(File(bakDir, srcFile.name), overwrite = true) }
                    writeManifestToDisk(projDir, parsed)
                    migratedAny = true
                }
            }
            // Move legacy root docs into docs/
            val docsDir = File(projDir, "docs").apply { mkdirs() }
            listOf("spec.md", "PLAN.md", "ROADMAP.md", "WALKTHROUGH.md").forEach { docName ->
                val rootDoc = File(projDir, docName)
                val targetDoc = File(docsDir, docName)
                if (rootDoc.exists() && !targetDoc.exists()) {
                    runCatching { rootDoc.renameTo(targetDoc) }
                }
            }
        }
        if (migratedAny) {
            runCatching { rebuildProjectIndexSync(targetProjectsDir) }
        }
    }

    @Synchronized
    fun resolveProjectSlug(projectId: String, titleHint: String = ""): String {
        val cleanId = projectId.trim().ifBlank { "default" }
        val mapObj = runCatching {
            val f = slugFileMapFile()
            if (f.exists()) JSONObject(f.readText()) else JSONObject()
        }.getOrElse { JSONObject() }

        val existing = mapObj.optString(cleanId).trim()
        if (existing.isNotBlank()) return existing

        val baseSlug = titleHint.lowercase()
            .replace(Regex("[^a-z0-9]+"), "-")
            .trim('-')
            .take(32)
            .ifBlank {
                cleanId.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').take(28).ifBlank { "project" }
            }
        var candidate = baseSlug
        val usedSlugs = buildSet {
            val keys = mapObj.keys()
            while (keys.hasNext()) {
                add(mapObj.optString(keys.next()))
            }
        }
        if (candidate in usedSlugs || File(workRoot, candidate).exists()) {
            val suffix = ProjectFileCacheRepository.sha256Hex(cleanId).take(5)
            candidate = "${baseSlug.take(26)}-$suffix"
        }
        mapObj.put(cleanId, candidate)
        runCatching { slugFileMapFile().writeText(mapObj.toString(2)) }
        return candidate
    }

    fun findProjectSlugByIdOrSlug(idOrSlug: String): String? {
        val clean = idOrSlug.trim()
        if (clean.isBlank()) return null
        val direct = File(workRoot, clean)
        if (direct.exists() && direct.isDirectory) return direct.name
        val mapObj = runCatching {
            val f = slugFileMapFile()
            if (f.exists()) JSONObject(f.readText()) else null
        }.getOrNull()
        val mapped = mapObj?.optString(clean)?.trim()
        if (!mapped.isNullOrBlank() && File(workRoot, mapped).exists()) return mapped
        return workRoot.listFiles().orEmpty()
            .firstOrNull { dir ->
                dir.isDirectory && !dir.name.startsWith(".") &&
                    readManifestFileInDir(dir)?.projectId == clean
            }?.name
    }

    fun projectDir(projectId: String, titleHint: String = ""): File {
        val slug = resolveProjectSlug(projectId, titleHint)
        return File(workRoot, slug).apply { mkdirs() }
    }

    fun resolveSafePath(projectDir: File, relativePath: String): File? {
        val clean = stripResPrefix(relativePath)
            .removePrefix("/")
            .removePrefix("./")
        if (clean.isBlank() || clean.contains("..")) return null
        val target = File(projectDir, clean)
        val rootCanon = projectDir.canonicalPath
        val targetCanon = target.canonicalPath
        if (targetCanon != rootCanon && !targetCanon.startsWith(rootCanon + File.separator)) {
            return null
        }
        return target
    }

    fun normalizeVirtualDisplayPath(raw: String): String {
        val norm = raw.trim().replace('\\', '/')
        return when {
            norm.startsWith("/dusk/home/projects/") -> "/projects/" + norm.removePrefix("/dusk/home/projects/")
            norm.startsWith("/dusk/projects/") -> "/projects/" + norm.removePrefix("/dusk/projects/")
            norm.startsWith("/dusk/rooms/") -> "/projects/" + norm.removePrefix("/dusk/rooms/")
            else -> norm
        }
    }

    fun normalizeToVfsRelativePath(rawPath: String, languageHint: String = ""): String {
        val clean = stripResPrefix(rawPath).removePrefix("./")
        return when {
            clean in setOf(
                MANIFEST_FILENAME, LEGACY_MANIFEST_FILENAME,
                "index.json", "settings.gradle.kts", "build.gradle.kts", "gradle.properties", "README.md"
            ) -> clean
            clean in setOf("spec.md", "ROADMAP.md", "PLAN.md", "WALKTHROUGH.md") -> "docs/$clean"
            clean.startsWith("src/") || clean.startsWith("assets/") || clean.startsWith("scripts/") ||
                clean.startsWith("tests/") || clean.startsWith("docs/") || clean.startsWith("dist/") ||
                clean.startsWith(".aio/") || clean.startsWith(".history/") ||
                clean.startsWith("app/") || clean.startsWith("domain/") ||
                clean.startsWith("data/") || clean.startsWith("ui/") ||
                clean.startsWith("preview/") || clean.startsWith(".github/") ||
                clean.startsWith("gradle/") -> clean
            clean.startsWith("creations/") -> "src/" + clean.substringAfterLast('/')
            clean.startsWith("artifacts/") -> "assets/" + clean.substringAfterLast('/')
            clean.isBlank() -> if (languageHint.equals("aio", true)) "src/app.aio" else "src/index.html"
            clean.contains('/') -> clean
            else -> "src/$clean"
        }
    }

    fun validateManifestJson(jsonStr: String): List<String> {
        val bytes = jsonStr.toByteArray(Charsets.UTF_8).size
        if (bytes > MANIFEST_MAX_BYTES) {
            return listOf("project.aio exceeds 8 KB hard cap ($bytes bytes)")
        }
        val obj = runCatching { JSONObject(jsonStr) }.getOrNull()
            ?: return listOf("Invalid JSON in project.aio")
        val errors = mutableListOf<String>()
        if (obj.optInt("format", 0) < 1) errors += "format must be >= 1"
        if (obj.optString("id").isBlank() && obj.optString("projectId").isBlank()) errors += "missing required 'id'"
        if (obj.optString("slug").isBlank()) errors += "missing required 'slug'"
        if (obj.optString("name").isBlank() && obj.optString("title").isBlank()) errors += "missing required 'name'"
        val runObj = obj.optJSONObject("run")
        if (runObj == null && obj.optString("entryPath").isBlank()) {
            errors += "missing required 'run' object"
        } else if (runObj != null && runObj.optString("main").isBlank()) {
            errors += "missing required 'run.main'"
        }
        return errors
    }

    private fun readManifestFileInDir(dir: File): VfsManifest? {
        val f = File(dir, MANIFEST_FILENAME).takeIf { it.exists() }
            ?: File(dir, LEGACY_MANIFEST_FILENAME).takeIf { it.exists() }
            ?: File(dir, LEGACY_ROOM_MANIFEST_FILENAME).takeIf { it.exists() }
            ?: return null
        return VfsManifest.fromJson(runCatching { f.readText() }.getOrDefault(""))
    }

    private fun writeManifestToDisk(projectDir: File, manifest: VfsManifest): Result<VfsManifest> {
        val normalized = ProjectFileCacheRepository.normalizeNewlines(manifest.toJson().toString(2))
        val validationErrors = validateManifestJson(normalized)
        if (validationErrors.isNotEmpty()) {
            return Result.failure(IllegalArgumentException(validationErrors.joinToString("; ")))
        }
        val target = File(projectDir, MANIFEST_FILENAME)
        val tmp = File(projectDir, ".${MANIFEST_FILENAME}.${UUID.randomUUID().toString().take(6)}.tmp")
        return try {
            tmp.writeText(normalized)
            if (!tmp.renameTo(target)) {
                target.writeText(normalized)
                tmp.delete()
            }
            // Keep legacy aio.json clean if stale
            File(projectDir, LEGACY_MANIFEST_FILENAME).takeIf { it.exists() }?.delete()
            Result.success(manifest)
        } catch (t: Throwable) {
            tmp.delete()
            Result.failure(t)
        }
    }

    suspend fun computeQuotaStatus(pruneIfNeeded: Boolean = false): DuskQuotaStatus = withContext(Dispatchers.IO) {
        val root = workRoot
        var used = 0L
        var projects = 0
        var files = 0
        var snapshots = 0
        val snapshotBackups = mutableListOf<File>()

        root.listFiles().orEmpty().filter { it.isDirectory && !it.name.startsWith(".") }.forEach { projDir ->
            projects++
            projDir.walkTopDown().filter { it.isFile }.forEach { f ->
                val len = f.length()
                used += len
                if ((f.path.contains("${File.separator}.history${File.separator}") ||
                        f.path.contains("${File.separator}.aio${File.separator}history${File.separator}")) &&
                    f.name.endsWith(".bak")
                ) {
                    snapshots++
                    snapshotBackups += f
                } else if (!f.name.startsWith(".")) {
                    files++
                }
            }
        }

        var pruned = 0
        if (pruneIfNeeded && used > DUSK_SOFT_PRUNE_THRESHOLD && snapshotBackups.size > 6) {
            val sortedOldest = snapshotBackups.sortedBy { it.lastModified() }
            val keepTail = 6
            for (i in 0 until (sortedOldest.size - keepTail)) {
                if (used <= (DUSK_SOFT_PRUNE_THRESHOLD * 80L) / 100L) break
                val victim = sortedOldest[i]
                val sz = victim.length()
                if (victim.delete()) {
                    used = (used - sz).coerceAtLeast(0L)
                    snapshots = (snapshots - 1).coerceAtLeast(0)
                    pruned++
                }
            }
        }

        val status = DuskQuotaStatus(
            usedBytes = used,
            maxBytes = DUSK_MAX_CONTAINER_BYTES,
            projectCount = projects,
            fileCount = files,
            snapshotCount = snapshots,
            prunedSnapshots = pruned
        )

        runCatching {
            val obj = JSONObject().apply {
                put("containerName", "DUSK_SYS")
                put("maxBytes", DUSK_MAX_CONTAINER_BYTES)
                put("usedBytes", status.usedBytes)
                put("remainingBytes", status.remainingBytes)
                put("projectCount", status.projectCount)
                put("fileCount", status.fileCount)
                put("snapshotCount", status.snapshotCount)
                put("updatedAtMillis", System.currentTimeMillis())
            }
            quotaLedgerFile().writeText(obj.toString(2))
        }
        status
    }

    suspend fun ensureProjectWorkspace(
        projectId: String,
        title: String = "AIO Project",
        category: String = "web-app",
        entryPath: String = "src/index.html",
        specSummary: String = "",
        storageBackend: String = ""
    ): VfsManifest = withContext(Dispatchers.IO) {
        val root = projectDir(projectId, title)
        val slug = root.name
        File(root, "src").mkdirs()
        File(root, "assets").mkdirs()
        File(root, "scripts").mkdirs()
        File(root, "tests").mkdirs()
        File(root, "docs").mkdirs()
        File(root, "dist").mkdirs()
        File(root, ".aio/work").mkdirs()
        File(root, ".history").mkdirs()

        val now = System.currentTimeMillis()
        val current = readManifestFileInDir(root)
        val manifest = if (current != null) {
            current.copy(
                title = title.ifBlank { current.title },
                category = category.ifBlank { current.category },
                entryPath = stripResPrefix(entryPath).ifBlank { current.entryPath },
                storageBackend = storageBackend.ifBlank { current.storageBackend },
                updatedAtMillis = now
            )
        } else {
            VfsManifest(
                projectId = projectId,
                slug = slug,
                title = title.ifBlank { "AIO Project" },
                currentRevision = 1,
                patchCount = 0,
                activeHash = "",
                entryPath = stripResPrefix(entryPath).ifBlank { "src/index.html" },
                category = category.ifBlank { "web-app" },
                createdAtMillis = now,
                updatedAtMillis = now,
                storageBackend = storageBackend.ifBlank { "github" },
                description = specSummary.take(180)
            )
        }
        writeManifestToDisk(root, manifest)

        val docsDir = File(root, "docs")
        val specFile = File(docsDir, "spec.md")
        if (!specFile.exists() || specFile.readText().isBlank()) {
            val initialSpec = buildString {
                append("# ").append(manifest.title).append("\n\n")
                append("- **Dusk Path**: `/projects/").append(slug).append("/`\n")
                append("- **Origin**: `").append(manifest.projectOriginBaseUrl()).append("`\n")
                append("- **Project ID**: `").append(projectId).append("`\n")
                append("- **Storage**: `").append(manifest.storageBackend).append("`\n")
                append("- **Entry (`run.main`)**: `").append(manifest.normalizedMainPath()).append("`\n")
                if (specSummary.isNotBlank()) {
                    append("\n## Specification\n").append(specSummary.trim()).append('\n')
                }
            }
            specFile.writeText(initialSpec)
        }
        val roadmapFile = File(docsDir, "ROADMAP.md")
        if (!roadmapFile.exists()) {
            roadmapFile.writeText("# Roadmap\n\n- [ ] P1 Plan architecture & modular file layout (check: aio plan show; deliverable: docs/PLAN.md)\n- [ ] P2 Implement core modules (check: aio check; deliverable: src/)\n- [ ] P3 Verify build & preview render (check: aio check; deliverable: running entry)\n")
        }
        val planFile = File(docsDir, "PLAN.md")
        if (!planFile.exists()) {
            planFile.writeText("# Implementation Plan\n\nTarget entry: `${manifest.normalizedMainPath()}`\n")
        }
        val walkthroughFile = File(docsDir, "WALKTHROUGH.md")
        if (!walkthroughFile.exists()) {
            walkthroughFile.writeText("# Verification Walkthrough\n\nPending verification.\n")
        }
        runCatching { upsertManifestInIndex(manifest) }
        manifest
    }

    suspend fun readManifest(projectId: String): VfsManifest? = withContext(Dispatchers.IO) {
        val slug = findProjectSlugByIdOrSlug(projectId) ?: resolveProjectSlug(projectId)
        val root = File(workRoot, slug)
        if (!root.exists()) return@withContext null
        readManifestFileInDir(root)
    }

    suspend fun updateManifest(projectId: String, transform: (VfsManifest) -> VfsManifest): Result<VfsManifest> =
        withContext(Dispatchers.IO) {
            val current = ensureProjectWorkspace(projectId)
            val updated = transform(current).copy(updatedAtMillis = System.currentTimeMillis())
            val root = projectDir(projectId, updated.title)
            val res = writeManifestToDisk(root, updated)
            if (res.isSuccess) {
                runCatching { upsertManifestInIndex(updated) }
            }
            res
        }

    suspend fun setManifestKey(projectId: String, key: String, value: String): Result<VfsManifest> =
        withContext(Dispatchers.IO) {
            val cleanKey = key.trim().lowercase()
            val v = value.trim()
            updateManifest(projectId) { m ->
                when (cleanKey) {
                    "name", "title" -> m.copy(title = v)
                    "description", "desc" -> m.copy(description = v)
                    "type", "category" -> m.copy(category = v)
                    "icon" -> m.copy(iconPath = stripResPrefix(v))
                    "thumbnail", "thumb" -> m.copy(thumbnailPath = stripResPrefix(v))
                    "favorite", "fav", "starred" -> m.copy(favorite = v.equals("true", true) || v == "1" || v.equals("on", true))
                    "run.main", "main", "entry" -> m.copy(entryPath = stripResPrefix(v))
                    "run.runtime", "runtime" -> m.copy(runtime = v)
                    "run.orientation", "orientation" -> m.copy(orientation = v)
                    "run.theme_color", "theme_color" -> m.copy(themeColor = v)
                    "origin.backend", "backend", "storage" -> m.copy(storageBackend = v)
                    "origin.remote", "remote" -> m.copy(remoteRef = v)
                    "status" -> m.copy(status = v)
                    "android.package", "android.packageid" -> m.copy(androidPackageId = v)
                    "tags" -> m.copy(tags = v.split(',').map { it.trim() }.filter { it.isNotBlank() })
                    else -> {
                        val nextUnknown = m.extraUnknownJson.toMutableMap()
                        nextUnknown[key.trim()] = v
                        m.copy(extraUnknownJson = nextUnknown)
                    }
                }
            }
        }

    suspend fun validateProject(projectId: String): Pair<Boolean, List<String>> = withContext(Dispatchers.IO) {
        val root = projectDir(projectId)
        val manifestFile = File(root, MANIFEST_FILENAME)
        if (!manifestFile.exists()) {
            return@withContext false to listOf("Missing project.aio in /projects/${root.name}/")
        }
        val raw = runCatching { manifestFile.readText() }.getOrDefault("")
        val schemaErrors = validateManifestJson(raw)
        if (schemaErrors.isNotEmpty()) {
            return@withContext false to schemaErrors
        }
        val manifest = VfsManifest.fromJson(raw)
            ?: return@withContext false to listOf("Could not parse project.aio")
        val issues = mutableListOf<String>()
        val mainRel = manifest.normalizedMainPath()
        val mainFile = resolveSafePath(root, mainRel)
        if (mainFile == null || !mainFile.exists()) {
            issues += "run.main points to missing file: $mainRel"
        }
        if (manifest.iconPath.isNotBlank()) {
            val iconF = resolveSafePath(root, manifest.iconPath)
            if (iconF != null && !iconF.exists() && manifest.iconPath != "assets/icon.png") {
                issues += "Declared icon missing: ${manifest.iconPath}"
            }
        }
        issues.isEmpty() to issues
    }

    /**
     * Reads `/var/cache/dusk/projects.idx` manifest-only index cleanly (<100 ms for 300+ projects).
     */
    suspend fun listAllProjectManifests(): List<VfsManifest> = withContext(Dispatchers.IO) {
        val root = workRoot
        val idxFile = projectIndexCacheFile()
        if (idxFile.exists()) {
            val cached = runCatching {
                val arr = JSONArray(idxFile.readText())
                buildList {
                    for (i in 0 until arr.length()) {
                        val item = arr.optJSONObject(i) ?: continue
                        val slug = item.optString("slug")
                        if (slug.isNotBlank() && File(root, "$slug/$MANIFEST_FILENAME").exists()) {
                            VfsManifest.fromJson(item.toString())?.let { add(it) }
                        }
                    }
                }
            }.getOrNull()
            val dirCount = root.listFiles().orEmpty().count { it.isDirectory && !it.name.startsWith(".") && File(it, MANIFEST_FILENAME).exists() }
            if (cached != null && cached.size == dirCount) {
                return@withContext cached.sortedByDescending { it.updatedAtMillis }
            }
        }
        rebuildProjectIndexSync(root)
    }

    @Synchronized
    private fun rebuildProjectIndexSync(projectsRoot: File = workRoot): List<VfsManifest> {
        val manifests = projectsRoot.listFiles().orEmpty()
            .filter { it.isDirectory && !it.name.startsWith(".") }
            .mapNotNull { dir -> readManifestFileInDir(dir) }
            .sortedByDescending { it.updatedAtMillis }
        runCatching {
            val arr = JSONArray()
            manifests.forEach { arr.put(it.toJson()) }
            projectIndexCacheFile().writeText(arr.toString())
        }
        return manifests
    }

    @Synchronized
    private fun upsertManifestInIndex(manifest: VfsManifest) {
        val idxFile = projectIndexCacheFile()
        val arr = if (idxFile.exists()) runCatching { JSONArray(idxFile.readText()) }.getOrElse { JSONArray() } else JSONArray()
        val list = mutableListOf<JSONObject>()
        var replaced = false
        val newObj = manifest.toJson()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val oid = obj.optString("id").ifBlank { obj.optString("projectId") }
            if (oid == manifest.projectId || obj.optString("slug") == manifest.slug) {
                list += newObj
                replaced = true
            } else {
                list += obj
            }
        }
        if (!replaced) list += newObj
        idxFile.writeText(JSONArray(list).toString())
    }

    suspend fun setStorageTarget(
        projectId: String,
        backend: String,
        remoteRef: String = "",
        movedToProjectId: String = "",
        movedNote: String = ""
    ): VfsManifest = updateManifest(projectId) { current ->
        current.copy(
            storageBackend = backend.ifBlank { current.storageBackend },
            remoteRef = remoteRef.ifBlank { current.remoteRef },
            movedToProjectId = movedToProjectId.ifBlank { current.movedToProjectId },
            movedNote = movedNote.ifBlank { current.movedNote },
            status = if (movedToProjectId.isNotBlank()) "moved-on" else current.status
        )
    }.getOrElse { ensureProjectWorkspace(projectId) }

    suspend fun markProjectMoved(
        oldProjectId: String,
        targetProjectId: String,
        note: String
    ) {
        updateManifest(oldProjectId) { cur ->
            cur.copy(
                movedToProjectId = targetProjectId,
                movedNote = note,
                status = "moved-on"
            )
        }
    }

    suspend fun listProjectFiles(projectId: String): List<DuskFileEntry> = withContext(Dispatchers.IO) {
        val root = projectDir(projectId)
        root.walkTopDown()
            .filter {
                it.isFile &&
                    !it.path.contains("${File.separator}.history${File.separator}") &&
                    !it.path.contains("${File.separator}.aio${File.separator}") &&
                    !it.name.startsWith(".")
            }
            .map { file ->
                val rel = file.relativeTo(root).path.replace('\\', '/')
                val isText = !rel.endsWith(".png", true) && !rel.endsWith(".jpg", true) &&
                    !rel.endsWith(".webp", true) && !rel.endsWith(".mp3", true) &&
                    !rel.endsWith(".mp4", true) && !rel.endsWith(".woff2", true) &&
                    file.length() <= 512L * 1024L
                val text = if (isText) runCatching { file.readText() }.getOrDefault("") else ""
                DuskFileEntry(
                    relativePath = rel,
                    sizeBytes = file.length(),
                    lineCount = if (text.isEmpty()) 0 else text.lines().size,
                    sha256 = if (text.isNotEmpty()) ProjectFileCacheRepository.sha256Hex(text) else "${file.length()}",
                    language = RepoMapBuilder.inferLanguage(rel, text),
                    updatedAtMillis = file.lastModified()
                )
            }
            .sortedBy { it.relativePath }
            .toList()
    }

    suspend fun readFileContent(projectId: String, relativePath: String): String? = withContext(Dispatchers.IO) {
        val root = projectDir(projectId)
        val safe = resolveSafePath(root, relativePath) ?: return@withContext null
        if (safe.exists() && safe.isFile) safe.readText() else null
    }

    suspend fun resolveFileForServing(projectIdOrSlug: String, relativePath: String): Pair<File, String?>? =
        withContext(Dispatchers.IO) {
            val slug = findProjectSlugByIdOrSlug(projectIdOrSlug) ?: return@withContext null
            val root = File(workRoot, slug)
            val safe = resolveSafePath(root, relativePath) ?: return@withContext null
            if (safe.exists() && safe.isFile) {
                return@withContext safe to null
            }
            // Case-insensitive near-miss lookup (Update 4 LD3)
            val targetRel = stripResPrefix(relativePath).removePrefix("./")
            val nearMiss = root.walkTopDown()
                .filter { it.isFile && !it.path.contains("${File.separator}.history${File.separator}") }
                .firstOrNull { f -> f.relativeTo(root).path.replace('\\', '/').equals(targetRel, ignoreCase = true) }
            val nearRel = nearMiss?.relativeTo(root)?.path?.replace('\\', '/')
            if (nearMiss != null) nearMiss to nearRel else null
        }

    suspend fun collectSyncableFiles(projectId: String): Map<String, ByteArray> = withContext(Dispatchers.IO) {
        val root = projectDir(projectId)
        val result = linkedMapOf<String, ByteArray>()
        root.walkTopDown()
            .filter {
                it.isFile &&
                    !it.path.contains("${File.separator}.history${File.separator}") &&
                    !it.path.contains("${File.separator}.aio${File.separator}") &&
                    !it.path.contains("${File.separator}dist${File.separator}") &&
                    !it.name.startsWith(".dusk")
            }
            .forEach { file ->
                val rel = file.relativeTo(root).path.replace('\\', '/')
                if (rel.isNotBlank() && file.length() <= 5L * 1024L * 1024L) {
                    result[rel] = file.readBytes()
                }
            }
        result
    }

    suspend fun writeDocFile(projectId: String, fileName: String, content: String) = withContext(Dispatchers.IO) {
        val root = projectDir(projectId)
        ensureProjectWorkspace(projectId)
        val cleanName = when (fileName.trim()) {
            "spec.md", "ROADMAP.md", "PLAN.md", "WALKTHROUGH.md" -> "docs/${fileName.trim()}"
            else -> fileName.trim()
        }
        val safeTarget = resolveSafePath(root, cleanName) ?: return@withContext
        safeTarget.parentFile?.mkdirs()
        safeTarget.writeText(ProjectFileCacheRepository.normalizeNewlines(content))
    }

    suspend fun readDocFile(projectId: String, fileName: String): String? = withContext(Dispatchers.IO) {
        val root = projectDir(projectId)
        val cleanName = when (fileName.trim()) {
            "spec.md", "ROADMAP.md", "PLAN.md", "WALKTHROUGH.md" -> "docs/${fileName.trim()}"
            else -> fileName.trim()
        }
        val primary = resolveSafePath(root, cleanName)
        if (primary != null && primary.exists() && primary.isFile) {
            return@withContext primary.readText()
        }
        val legacy = resolveSafePath(root, fileName.trim())
        if (legacy != null && legacy.exists() && legacy.isFile) legacy.readText() else null
    }

    suspend fun writeThumbnailBytes(projectId: String, jpegBytes: ByteArray): String? = withContext(Dispatchers.IO) {
        if (jpegBytes.isEmpty()) return@withContext null
        val root = projectDir(projectId)
        val thumbFile = File(root, ".aio/thumb.jpg")
        thumbFile.parentFile?.mkdirs()
        thumbFile.writeBytes(jpegBytes)
        updateManifest(projectId) { it.copy(thumbnailPath = ".aio/thumb.jpg") }
        thumbFile.absolutePath
    }

    suspend fun snapshotBeforeWrite(
        projectId: String,
        relativePath: String,
        content: String,
        reason: String
    ): VfsSnapshotRecord = withContext(Dispatchers.IO) {
        val root = projectDir(projectId)
        val historyDir = File(root, ".history").apply { mkdirs() }
        val now = System.currentTimeMillis()
        val snapId = "snap_${now}_${UUID.randomUUID().toString().take(6)}"
        val safeName = relativePath.replace(Regex("[^A-Za-z0-9._-]"), "_")
        val backupName = "${snapId}_${safeName}.bak"
        val normalized = ProjectFileCacheRepository.normalizeNewlines(content)
        File(historyDir, backupName).writeText(normalized)

        val hash = ProjectFileCacheRepository.sha256Hex(normalized)
        val rec = VfsSnapshotRecord(
            id = snapId,
            relativePath = normalizeToVfsRelativePath(relativePath),
            backupFileName = backupName,
            contentHash = hash,
            reason = reason.take(180),
            createdAtMillis = now
        )
        val indexFile = File(historyDir, "history.json")
        val arr = runCatching {
            if (indexFile.exists()) JSONArray(indexFile.readText()) else JSONArray()
        }.getOrElse { JSONArray() }
        val updated = JSONArray()
        updated.put(rec.toJson())
        for (i in 0 until minOf(arr.length(), 49)) {
            updated.put(arr.get(i))
        }
        indexFile.writeText(updated.toString(2))
        pruneHistoryAndLogs(root)
        rec
    }

    private fun pruneHistoryAndLogs(
        root: File,
        maxHistoryFiles: Int = 25,
        maxHistoryBytes: Long = 25L * 1024L * 1024L,
        maxLogFiles: Int = 20,
        maxLogBytes: Long = 10L * 1024L * 1024L
    ) {
        pruneDir(File(root, ".history"), maxHistoryFiles, maxHistoryBytes, excludeNames = setOf("history.json"))
        pruneDir(File(root, "logs"), maxLogFiles, maxLogBytes, excludeNames = emptySet())
    }

    private fun pruneDir(dir: File, maxFiles: Int, maxBytes: Long, excludeNames: Set<String>) {
        if (!dir.exists() || !dir.isDirectory) return
        val candidates = dir.listFiles()
            ?.filter { it.isFile && it.name !in excludeNames }
            ?.sortedByDescending { it.lastModified() }
            ?: return
        var totalBytes = candidates.sumOf { it.length() }
        var kept = 0
        for (file in candidates) {
            if (kept < maxFiles && totalBytes <= maxBytes) {
                kept++
            } else {
                val sz = file.length()
                if (runCatching { file.delete() }.getOrDefault(false)) {
                    totalBytes = (totalBytes - sz).coerceAtLeast(0L)
                }
            }
        }
    }

    suspend fun listHistory(projectId: String, limit: Int = 20): List<VfsSnapshotRecord> = withContext(Dispatchers.IO) {
        val historyFile = File(projectDir(projectId), ".history/history.json")
        if (!historyFile.exists()) return@withContext emptyList()
        val arr = runCatching { JSONArray(historyFile.readText()) }.getOrElse { return@withContext emptyList() }
        buildList {
            for (i in 0 until minOf(arr.length(), limit)) {
                VfsSnapshotRecord.fromJson(arr.optJSONObject(i))?.let { add(it) }
            }
        }
    }

    suspend fun readSnapshotContent(projectId: String, snapshotId: String): Pair<VfsSnapshotRecord, String>? = withContext(Dispatchers.IO) {
        val history = listHistory(projectId, 50)
        val rec = if (snapshotId.isBlank() || snapshotId == "latest") {
            history.firstOrNull()
        } else {
            history.firstOrNull { it.id == snapshotId || it.id.endsWith(snapshotId) }
        } ?: return@withContext null
        val backupFile = File(projectDir(projectId), ".history/${rec.backupFileName}")
        if (!backupFile.exists()) return@withContext null
        rec to backupFile.readText()
    }

    suspend fun syncSourceFileToVfs(
        projectId: String,
        rawPath: String,
        content: String,
        titleHint: String = "",
        advancePatchCounter: Boolean = false,
        advanceRevision: Boolean = false
    ): String = withContext(Dispatchers.IO) {
        val norm = ProjectFileCacheRepository.normalizeNewlines(content)
        val quota = computeQuotaStatus(pruneIfNeeded = true)
        val incomingBytes = norm.toByteArray(Charsets.UTF_8).size.toLong()
        if (quota.usedBytes + incomingBytes > DUSK_MAX_CONTAINER_BYTES) {
            throw IllegalStateException("Dusk 4.00 GB sparse container quota reached (${quota.formattedUsed()} / 4.00 GB). Delete unused projects or snapshots.")
        }

        val inferredTitle = titleHint.ifBlank {
            Regex("""<title>([^<]+)</title>""", RegexOption.IGNORE_CASE).find(norm)?.groupValues?.getOrNull(1)?.trim().orEmpty()
        }
        val relPath = normalizeToVfsRelativePath(rawPath, RepoMapBuilder.inferLanguage(rawPath, norm))
        val existingManifest = readManifest(projectId)
        val preferredEntry = when {
            existingManifest?.entryPath?.endsWith(".html", true) == true && !relPath.endsWith(".html", true) ->
                existingManifest.normalizedMainPath()
            relPath.endsWith(".html", true) || relPath.endsWith(".aio", true) || existingManifest == null ->
                relPath
            else -> existingManifest.normalizedMainPath()
        }
        val manifest = ensureProjectWorkspace(
            projectId = projectId,
            title = inferredTitle.ifBlank { existingManifest?.title ?: "AIO Project" },
            entryPath = preferredEntry
        )
        val root = projectDir(projectId, inferredTitle)
        val target = resolveSafePath(root, relPath) ?: File(root, "src/index.html")
        target.parentFile?.mkdirs()

        val tempFile = File(target.parentFile, ".${target.name}.${UUID.randomUUID().toString().take(6)}.tmp")
        try {
            tempFile.writeText(norm)
            if (!tempFile.renameTo(target)) {
                target.writeText(norm)
                tempFile.delete()
            }
        } catch (t: Throwable) {
            tempFile.delete()
            throw t
        }

        val hash = ProjectFileCacheRepository.sha256Hex(norm)
        val updatedManifest = manifest.copy(
            currentRevision = if (advanceRevision) manifest.currentRevision + 1 else manifest.currentRevision,
            patchCount = if (advancePatchCounter) manifest.patchCount + 1 else manifest.patchCount,
            activeHash = hash,
            entryPath = preferredEntry,
            updatedAtMillis = System.currentTimeMillis()
        )
        writeManifestToDisk(root, updatedManifest)
        runCatching { upsertManifestInIndex(updatedManifest) }

        runCatching {
            val summary = RepoMapBuilder.extractStructure(relPath, norm)
            File(root, ".aio/index.json").apply { parentFile?.mkdirs() }.writeText(RepoMapBuilder.toStructureJson(summary))
        }
        computeQuotaStatus(pruneIfNeeded = false)
        relPath
    }

    suspend fun writeTransactional(
        projectId: String,
        rawPath: String,
        newContent: String,
        rewriteReason: String? = null,
        validator: ((String, String) -> List<String>)? = null
    ): VfsWriteOutcome = withContext(Dispatchers.IO) {
        val quota = computeQuotaStatus(pruneIfNeeded = true)
        val normalizedNew = ProjectFileCacheRepository.normalizeNewlines(newContent)
        val incomingBytes = normalizedNew.toByteArray(Charsets.UTF_8).size.toLong()
        if (quota.usedBytes + incomingBytes > DUSK_MAX_CONTAINER_BYTES) {
            return@withContext VfsWriteOutcome(
                success = false,
                relativePath = rawPath,
                errorCode = "quota_exceeded",
                message = "Dusk 4.00 GB sparse limit exceeded (${quota.formattedUsed()} used). Clear older drafts first."
            )
        }

        val root = projectDir(projectId)
        ensureProjectWorkspace(projectId)
        val relPath = normalizeToVfsRelativePath(rawPath, RepoMapBuilder.inferLanguage(rawPath, normalizedNew))
        if (relPath == MANIFEST_FILENAME || relPath == LEGACY_MANIFEST_FILENAME) {
            return@withContext VfsWriteOutcome(
                success = false,
                relativePath = relPath,
                errorCode = "manifest_guard",
                message = "Use `aio project set <key> <value>` rather than overwriting project.aio directly."
            )
        }
        val target = resolveSafePath(root, relPath)
            ?: return@withContext VfsWriteOutcome(
                success = false,
                relativePath = relPath,
                errorCode = "invalid_path",
                message = "Refused path outside project sandbox: $rawPath"
            )
        val existingContent = if (target.exists()) ProjectFileCacheRepository.normalizeNewlines(target.readText()) else ""

        if (existingContent.length > 400 && normalizedNew != existingContent) {
            val diffRatio = kotlin.math.abs(normalizedNew.length - existingContent.length).toDouble() / existingContent.length.toDouble()
            val commonLines = existingContent.lines().toSet().intersect(normalizedNew.lines().toSet()).size
            val totalLines = existingContent.lines().size.coerceAtLeast(1)
            val replacedFraction = 1.0 - (commonLines.toDouble() / totalLines.toDouble())
            if ((replacedFraction > 0.45 || diffRatio > 0.45) && rewriteReason.isNullOrBlank()) {
                return@withContext VfsWriteOutcome(
                    success = false,
                    relativePath = relPath,
                    errorCode = "rewrite_guard",
                    message = "Full overwrite guard: replacing >45% of $relPath requires an explicit rewrite_reason (`--rewrite \"<reason>\"`). Use apply_patch / patch_symbol for surgical edits."
                )
            }
        }

        val errors = validator?.invoke(relPath, normalizedNew).orEmpty()
        if (errors.isNotEmpty()) {
            return@withContext VfsWriteOutcome(
                success = false,
                relativePath = relPath,
                errorCode = "syntax_error",
                message = "Write rolled back — syntax check failed: ${errors.first()}"
            )
        }

        val snapId = if (existingContent.isNotBlank()) {
            snapshotBeforeWrite(
                projectId = projectId,
                relativePath = relPath,
                content = existingContent,
                reason = rewriteReason?.takeIf { it.isNotBlank() } ?: "write_file:$relPath"
            ).id
        } else ""

        syncSourceFileToVfs(
            projectId = projectId,
            rawPath = relPath,
            content = normalizedNew,
            advancePatchCounter = true,
            advanceRevision = true
        )
        val manifest = readManifest(projectId)
        VfsWriteOutcome(
            success = true,
            relativePath = relPath,
            newHash = ProjectFileCacheRepository.sha256Hex(normalizedNew),
            snapshotId = snapId,
            revision = manifest?.currentRevision ?: 1,
            message = "Committed $relPath (${normalizedNew.lines().size} lines, snapshot=${snapId.ifBlank { "initial" }})."
        )
    }

    /**
     * Auto-migrates a legacy single-file creation blob into a multi-file `/projects/<slug>/` folder
     * with `project.aio`, extracting inline CSS & JS into `src/styles/main.css` and `src/app/main.js`,
     * while preserving Revision 1 snapshot for one-tap Undo.
     */
    suspend fun modularizeSingleFileCreation(
        projectId: String,
        title: String,
        rawHtmlOrAio: String,
        categoryHint: String = "web-app",
        starred: Boolean = false
    ): VfsManifest = withContext(Dispatchers.IO) {
        val existing = readManifest(projectId)
        if (existing != null && File(projectDir(projectId), "src").listFiles()?.isNotEmpty() == true) {
            return@withContext existing
        }
        val cleanTitle = title.trim().ifBlank { "Migrated Project" }
        val isAio = rawHtmlOrAio.contains("@kind", ignoreCase = true) || rawHtmlOrAio.contains("<ui>", ignoreCase = true)
        val resolvedType = when {
            categoryHint.contains("game", ignoreCase = true) -> "game"
            categoryHint.contains("android", ignoreCase = true) -> "android-app"
            else -> "web-app"
        }
        val manifest = ensureProjectWorkspace(
            projectId = projectId,
            title = cleanTitle,
            category = resolvedType,
            entryPath = if (isAio) "src/app.aio" else "src/index.html"
        )
        updateManifest(projectId) { it.copy(favorite = starred) }

        val root = projectDir(projectId, cleanTitle)
        // Save exact original single-file blob for one-tap Undo
        File(root, ".aio/legacy_original.html").apply { parentFile?.mkdirs() }.writeText(rawHtmlOrAio)
        snapshotBeforeWrite(projectId, "src/index.html", rawHtmlOrAio, "Legacy single-file r1 baseline")

        if (isAio) {
            syncSourceFileToVfs(projectId, "src/app.aio", rawHtmlOrAio, cleanTitle)
        } else {
            val styleMatches = Regex("""<style[^>]*>([\s\S]*?)</style>""", RegexOption.IGNORE_CASE).findAll(rawHtmlOrAio).toList()
            val scriptMatches = Regex("""<script(?![^>]*\bsrc=)([^>]*)>([\s\S]*?)</script>""", RegexOption.IGNORE_CASE).findAll(rawHtmlOrAio).toList()

            var rewrittenHtml = rawHtmlOrAio
            if (styleMatches.size == 1 && styleMatches.first().groupValues[1].trim().length >= 12) {
                val cssBody = styleMatches.first().groupValues[1].trim()
                syncSourceFileToVfs(projectId, "src/styles/main.css", cssBody, cleanTitle)
                rewrittenHtml = rewrittenHtml.replace(
                    styleMatches.first().value,
                    """<link rel="stylesheet" href="./styles/main.css" />"""
                )
            }
            if (scriptMatches.size == 1 && scriptMatches.first().groupValues[2].trim().length >= 12) {
                val attrs = scriptMatches.first().groupValues[1]
                val jsBody = scriptMatches.first().groupValues[2].trim()
                val isModule = attrs.contains("module", ignoreCase = true) || jsBody.contains("import ", ignoreCase = false)
                syncSourceFileToVfs(projectId, "src/app/main.js", jsBody, cleanTitle)
                val tag = if (isModule) """<script type="module" src="./app/main.js"></script>""" else """<script src="./app/main.js"></script>"""
                rewrittenHtml = rewrittenHtml.replace(scriptMatches.first().value, tag)
            }
            syncSourceFileToVfs(projectId, "src/index.html", rewrittenHtml, cleanTitle)
        }
        readManifest(projectId) ?: manifest
    }

    /**
     * Reverts a modularized project back to its original single-file HTML snapshot.
     */
    suspend fun undoModularizeSingleFile(projectId: String): Boolean = withContext(Dispatchers.IO) {
        val root = projectDir(projectId)
        val orig = File(root, ".aio/legacy_original.html")
        if (!orig.exists()) return@withContext false
        val raw = orig.readText()
        syncSourceFileToVfs(projectId, "src/index.html", raw)
        File(root, "src/styles/main.css").delete()
        File(root, "src/app/main.js").delete()
        orig.delete()
        true
    }

    /**
     * Exports a portable `.aiop` archive (Zip with `project.aio` first, excluding `.aio/`, `.history/`, `dist/`).
     */
    suspend fun exportProjectAiop(projectId: String): ByteArray = withContext(Dispatchers.IO) {
        val root = projectDir(projectId)
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zos ->
            val manifestFile = File(root, MANIFEST_FILENAME)
            if (manifestFile.exists()) {
                zos.putNextEntry(ZipEntry(MANIFEST_FILENAME))
                zos.write(manifestFile.readBytes())
                zos.closeEntry()
            }
            root.walkTopDown()
                .filter { file ->
                    file.isFile &&
                        file.name != MANIFEST_FILENAME &&
                        !file.path.contains("${File.separator}.history${File.separator}") &&
                        !file.path.contains("${File.separator}.aio${File.separator}") &&
                        !file.path.contains("${File.separator}dist${File.separator}") &&
                        !file.name.startsWith(".dusk")
                }
                .forEach { file ->
                    val rel = file.relativeTo(root).path.replace('\\', '/')
                    zos.putNextEntry(ZipEntry(rel))
                    zos.write(file.readBytes())
                    zos.closeEntry()
                }
        }
        out.toByteArray()
    }

    /**
     * Exports a standard portable `.zip` archive of the project (excluding `.aio/`, `.history/`, `logs/`, `dist/`, `.dusk*`).
     */
    suspend fun exportProjectZip(projectId: String): ByteArray = withContext(Dispatchers.IO) {
        val root = projectDir(projectId)
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zos ->
            root.walkTopDown()
                .filter { file ->
                    val rel = file.relativeTo(root).path.replace('\\', '/')
                    file.isFile &&
                        !rel.startsWith(".history/") &&
                        !rel.startsWith(".aio/") &&
                        !rel.startsWith("logs/") &&
                        !rel.startsWith("dist/") &&
                        !file.name.startsWith(".dusk")
                }
                .sortedBy { it.relativeTo(root).path }
                .forEach { file ->
                    val rel = file.relativeTo(root).path.replace('\\', '/')
                    zos.putNextEntry(ZipEntry(rel))
                    zos.write(file.readBytes())
                    zos.closeEntry()
                }
        }
        out.toByteArray()
    }

    /**
     * Collects text source files across a project for Dusk compilation/checks, excluding bookkeeping directories and binaries.
     */
    suspend fun readTextFilesForCompile(projectId: String): Map<String, String> = withContext(Dispatchers.IO) {
        val root = projectDir(projectId)
        if (!root.exists()) return@withContext emptyMap()
        val textExts = setOf(
            "html", "htm", "css", "js", "mjs", "ts", "tsx", "jsx",
            "json", "xml", "kt", "kts", "java", "gradle", "properties",
            "aio", "md", "txt", "yml", "yaml", "svg", "toml"
        )
        val result = linkedMapOf<String, String>()
        root.walkTopDown()
            .filter { file ->
                val rel = file.relativeTo(root).path.replace('\\', '/')
                val ext = file.extension.lowercase()
                file.isFile &&
                    file.length() <= 1_500_000L &&
                    ext in textExts &&
                    !rel.startsWith(".history/") &&
                    !rel.startsWith(".aio/") &&
                    !rel.startsWith("logs/") &&
                    !rel.startsWith("dist/") &&
                    !file.name.startsWith(".dusk")
            }
            .sortedBy { it.relativeTo(root).path }
            .forEach { file ->
                val rel = file.relativeTo(root).path.replace('\\', '/')
                runCatching { file.readText(Charsets.UTF_8) }.getOrNull()?.let { text ->
                    result[rel] = text
                }
            }
        result
    }

    /**
     * Imports a portable `.aiop` archive, validates `project.aio`, writes files safely, and updates the index.
     */
    suspend fun importProjectAiop(bytes: ByteArray): Result<VfsManifest> = withContext(Dispatchers.IO) {
        runCatching {
            val entries = linkedMapOf<String, ByteArray>()
            ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    val name = entry.name.replace('\\', '/').trimStart('/')
                    if (!entry.isDirectory && !name.contains("..") && name.isNotBlank()) {
                        entries[name] = zis.readBytes()
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }
            val manifestBytes = entries[MANIFEST_FILENAME]
                ?: throw IllegalArgumentException("Archive is not a valid .aiop package (missing project.aio)")
            val rawManifest = manifestBytes.toString(Charsets.UTF_8)
            val errors = validateManifestJson(rawManifest)
            if (errors.isNotEmpty()) {
                throw IllegalArgumentException("Invalid project.aio in archive: ${errors.first()}")
            }
            val parsed = VfsManifest.fromJson(rawManifest)
                ?: throw IllegalArgumentException("Could not parse project.aio")
            val dest = projectDir(parsed.projectId, parsed.title)
            entries.forEach { (rel, data) ->
                val safe = resolveSafePath(dest, rel) ?: return@forEach
                safe.parentFile?.mkdirs()
                safe.writeBytes(data)
            }
            writeManifestToDisk(dest, parsed)
            rebuildProjectIndexSync(workRoot)
            parsed
        }
    }

    /**
     * Scaffolds a Clean Architecture multi-file project inside `/projects/<slug>/`
     * so models edit small modular files instead of giant fragile monoliths.
     */
    suspend fun scaffoldCleanProject(
        projectId: String,
        title: String,
        templateType: String,
        storageBackend: String = "dusk_local"
    ): List<String> = withContext(Dispatchers.IO) {
        val cleanTitle = title.trim().ifBlank { "AIO Project" }
        val normalizedType = templateType.trim().lowercase()
        val slug = resolveProjectSlug(projectId, cleanTitle)
        val packageSegment = slug.replace(Regex("[^a-z0-9]"), "").take(16).ifBlank { "aioapp" }

        val files: Map<String, String>
        val entryPath: String
        val category: String

        when (normalizedType) {
            "android", "android_app", "android-app", "kotlin", "compose" -> {
                category = "android-app"
                entryPath = "preview/index.html"
                files = buildAndroidCleanArchTemplate(cleanTitle, packageSegment)
            }
            "game", "game_engine", "game-engine", "engine", "3d" -> {
                category = "game"
                entryPath = "src/index.html"
                files = buildGameEngineTemplate(cleanTitle)
            }
            "alarm", "alarm_system" -> {
                category = "web-app"
                entryPath = "src/index.html"
                files = buildAlarmSystemTemplate(cleanTitle)
            }
            else -> {
                category = "web-app"
                entryPath = "src/index.html"
                files = buildModularWebAppTemplate(cleanTitle)
            }
        }

        ensureProjectWorkspace(
            projectId = projectId,
            title = cleanTitle,
            category = category,
            entryPath = entryPath,
            storageBackend = storageBackend
        )

        val createdPaths = mutableListOf<String>()
        files.forEach { (rel, content) ->
            syncSourceFileToVfs(
                projectId = projectId,
                rawPath = rel,
                content = content,
                titleHint = cleanTitle
            )
            createdPaths += rel
        }
        createdPaths
    }

    suspend fun deleteProjectDirectory(projectId: String) = withContext(Dispatchers.IO) {
        val root = projectDir(projectId)
        val manifest = readManifestFileInDir(root)
        if (manifest != null) {
            runCatching { ProjectWebViewLoader.clearOriginStorage(context, manifest) }
        }
        if (root.exists()) {
            root.deleteRecursively()
        }
        listOf(legacyWorkRoot, legacyDuskHomeProjectsRoot, legacyRoomsRoot).forEach { legacyBase ->
            val oldDir = File(legacyBase, root.name)
            if (oldDir.exists()) oldDir.deleteRecursively()
        }
        val mapFile = slugFileMapFile()
        if (mapFile.exists()) {
            runCatching {
                val obj = JSONObject(mapFile.readText())
                obj.remove(projectId)
                mapFile.writeText(obj.toString(2))
            }
        }
        rebuildProjectIndexSync(workRoot)
        computeQuotaStatus(pruneIfNeeded = false)
    }

    private fun buildAndroidCleanArchTemplate(title: String, pkg: String): Map<String, String> = linkedMapOf(
        "settings.gradle.kts" to """
            pluginManagement {
                repositories {
                    google()
                    mavenCentral()
                    gradlePluginPortal()
                }
            }
            dependencyResolutionManagement {
                repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
                repositories {
                    google()
                    mavenCentral()
                }
            }
            rootProject.name = "${title.replace("\"", "")}"
            include(":app")
        """.trimIndent(),
        "gradle.properties" to """
            org.gradle.jvmargs=-Xmx2048m -Dfile.encoding=UTF-8
            android.useAndroidX=true
            kotlin.code.style=official
            android.nonTransitiveRClass=true
        """.trimIndent(),
        "build.gradle.kts" to """
            plugins {
                id("com.android.application") version "8.7.2" apply false
                id("org.jetbrains.kotlin.android") version "2.0.21" apply false
                id("org.jetbrains.kotlin.plugin.compose") version "2.0.21" apply false
            }
        """.trimIndent(),
        "app/build.gradle.kts" to """
            plugins {
                id("com.android.application")
                id("org.jetbrains.kotlin.android")
                id("org.jetbrains.kotlin.plugin.compose")
            }
            android {
                namespace = "com.dusk.$pkg"
                compileSdk = 35
                defaultConfig {
                    applicationId = "com.dusk.$pkg"
                    minSdk = 26
                    targetSdk = 35
                    versionCode = 1
                    versionName = "1.0.0"
                }
                buildFeatures { compose = true }
                compileOptions {
                    sourceCompatibility = JavaVersion.VERSION_17
                    targetCompatibility = JavaVersion.VERSION_17
                }
                kotlinOptions { jvmTarget = "17" }
            }
            dependencies {
                implementation(platform("androidx.compose:compose-bom:2025.01.00"))
                implementation("androidx.activity:activity-compose:1.10.0")
                implementation("androidx.compose.material3:material3")
                implementation("androidx.compose.ui:ui")
                implementation("androidx.compose.ui:ui-tooling-preview")
                implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
                implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
            }
        """.trimIndent(),
        "app/src/main/AndroidManifest.xml" to """
            <?xml version="1.0" encoding="utf-8"?>
            <manifest xmlns:android="http://schemas.android.com/apk/res/android">
                <application
                    android:allowBackup="true"
                    android:label="$title"
                    android:supportsRtl="true"
                    android:theme="@android:style/Theme.Material.Light.NoActionBar">
                    <activity
                        android:name=".MainActivity"
                        android:exported="true">
                        <intent-filter>
                            <action android:name="android.intent.action.MAIN" />
                            <category android:name="android.intent.category.LAUNCHER" />
                        </intent-filter>
                    </activity>
                </application>
            </manifest>
        """.trimIndent(),
        "app/src/main/java/com/dusk/$pkg/domain/AppModels.kt" to """
            package com.dusk.$pkg.domain

            data class WorkspaceItem(
                val id: String,
                val title: String,
                val detail: String,
                val active: Boolean = true
            )
        """.trimIndent(),
        "app/src/main/java/com/dusk/$pkg/viewmodel/AppViewModel.kt" to """
            package com.dusk.$pkg.viewmodel

            import androidx.lifecycle.ViewModel
            import com.dusk.$pkg.domain.WorkspaceItem
            import kotlinx.coroutines.flow.MutableStateFlow
            import kotlinx.coroutines.flow.StateFlow
            import kotlinx.coroutines.flow.asStateFlow
            import kotlinx.coroutines.flow.update
            import java.util.UUID

            data class AppUiState(
                val headline: String = "$title",
                val items: List<WorkspaceItem> = emptyList()
            )

            class AppViewModel : ViewModel() {
                private val _uiState = MutableStateFlow(AppUiState())
                val uiState: StateFlow<AppUiState> = _uiState.asStateFlow()

                fun addItem(title: String, detail: String) {
                    if (title.isBlank()) return
                    _uiState.update { state ->
                        state.copy(items = listOf(WorkspaceItem(UUID.randomUUID().toString(), title.trim(), detail.trim())) + state.items)
                    }
                }
            }
        """.trimIndent(),
        "app/src/main/java/com/dusk/$pkg/ui/theme/Theme.kt" to """
            package com.dusk.$pkg.ui.theme

            import androidx.compose.foundation.isSystemInDarkTheme
            import androidx.compose.material3.MaterialTheme
            import androidx.compose.material3.darkColorScheme
            import androidx.compose.material3.lightColorScheme
            import androidx.compose.runtime.Composable
            import androidx.compose.ui.graphics.Color

            private val LightColors = lightColorScheme(
                primary = Color(0xFF1A73E8),
                background = Color(0xFFFAFAFA),
                surface = Color(0xFFFFFFFF),
                onSurface = Color(0xFF1F1F1F)
            )
            private val DarkColors = darkColorScheme(
                primary = Color(0xFF8AB4F8),
                background = Color(0xFF111315),
                surface = Color(0xFF191C20),
                onSurface = Color(0xFFE3E3E3)
            )

            @Composable
            fun DuskAppTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
                MaterialTheme(
                    colorScheme = if (darkTheme) DarkColors else LightColors,
                    content = content
                )
            }
        """.trimIndent(),
        "app/src/main/java/com/dusk/$pkg/ui/screens/HomeScreen.kt" to """
            package com.dusk.$pkg.ui.screens

            import androidx.compose.foundation.layout.*
            import androidx.compose.foundation.lazy.LazyColumn
            import androidx.compose.foundation.lazy.items
            import androidx.compose.material3.*
            import androidx.compose.runtime.*
            import androidx.compose.ui.Modifier
            import androidx.compose.ui.unit.dp
            import com.dusk.$pkg.viewmodel.AppUiState

            @OptIn(ExperimentalMaterial3Api::class)
            @Composable
            fun HomeScreen(
                state: AppUiState,
                onAddItem: (String, String) -> Unit
            ) {
                var input by remember { mutableStateOf("") }
                Scaffold(
                    topBar = { TopAppBar(title = { Text(state.headline) }) }
                ) { padding ->
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(padding)
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = input,
                                onValueChange = { input = it },
                                modifier = Modifier.weight(1f),
                                placeholder = { Text("Add item") },
                                singleLine = true
                            )
                            Button(
                                onClick = {
                                    onAddItem(input, "Created in Android app")
                                    input = ""
                                }
                            ) { Text("Add") }
                        }
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(state.items, key = { it.id }) { item ->
                                OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                                    Column(Modifier.padding(14.dp)) {
                                        Text(item.title, style = MaterialTheme.typography.titleMedium)
                                        Text(item.detail, style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        """.trimIndent(),
        "app/src/main/java/com/dusk/$pkg/MainActivity.kt" to """
            package com.dusk.$pkg

            import android.os.Bundle
            import androidx.activity.ComponentActivity
            import androidx.activity.compose.setContent
            import androidx.activity.enableEdgeToEdge
            import androidx.compose.runtime.getValue
            import androidx.lifecycle.compose.collectAsStateWithLifecycle
            import androidx.lifecycle.viewmodel.compose.viewModel
            import com.dusk.$pkg.ui.screens.HomeScreen
            import com.dusk.$pkg.ui.theme.DuskAppTheme
            import com.dusk.$pkg.viewmodel.AppViewModel

            class MainActivity : ComponentActivity() {
                override fun onCreate(savedInstanceState: Bundle?) {
                    super.onCreate(savedInstanceState)
                    enableEdgeToEdge()
                    setContent {
                        val vm: AppViewModel = viewModel()
                        val state by vm.uiState.collectAsStateWithLifecycle()
                        DuskAppTheme {
                            HomeScreen(state = state, onAddItem = vm::addItem)
                        }
                    }
                }
            }
        """.trimIndent(),
        ".github/workflows/aio-android-build.yml" to WorkspaceTemplates.ANDROID_BUILD_WORKFLOW_YML,
        "preview/index.html" to """
            <!doctype html>
            <html lang="en">
            <head>
              <meta charset="utf-8" />
              <meta name="viewport" content="width=device-width,initial-scale=1,viewport-fit=cover" />
              <title>$title — Android Sandbox Preview</title>
              <style>
                :root { color-scheme: dark; font-family: system-ui, -apple-system, sans-serif; }
                body { margin: 0; background: #111315; color: #e3e3e3; padding: 20px; }
                .card { background: #191c20; border: 1px solid #2b3036; border-radius: 16px; padding: 16px; max-width: 520px; margin: 0 auto; }
                .tag { display: inline-block; padding: 4px 10px; border-radius: 999px; font-size: 12px; background: #1e2a3a; color: #8ab4f8; margin-bottom: 10px; }
              </style>
            </head>
            <body>
              <div class="card">
                <div class="tag">Android Jetpack Compose · Clean Architecture</div>
                <h2 style="margin:0 0 8px 0;">$title</h2>
                <p style="margin:0;opacity:.8;font-size:14px;">Interactive preview module ready. Edit <code>preview/index.html</code> alongside Kotlin files in <code>app/src/main/java/</code> and trigger GitHub Actions to compile the signed APK.</p>
              </div>
            </body>
            </html>
        """.trimIndent()
    )

    private fun buildGameEngineTemplate(title: String): Map<String, String> = linkedMapOf(
        "src/styles/main.css" to """
            * { box-sizing: border-box; user-select: none; -webkit-tap-highlight-color: transparent; }
            html, body { margin: 0; width: 100%; height: 100%; overflow: hidden; background: #0d1117; color: #e6edf3; font-family: system-ui, sans-serif; }
            #game-canvas { display: block; width: 100%; height: 100%; touch-action: none; }
            #hud { position: fixed; top: max(12px, env(safe-area-inset-top)); left: 12px; right: 12px; display: flex; justify-content: space-between; pointer-events: none; font-size: 14px; font-weight: 600; }
            .pill { background: rgba(17,20,26,.78); border: 1px solid rgba(255,255,255,.12); padding: 6px 12px; border-radius: 999px; pointer-events: auto; }
        """.trimIndent(),
        "src/engine/physics.js" to """
            export class PhysicsWorld {
              constructor() { this.gravity = 920; this.bodies = []; }
              step(dt) {
                const clamped = Math.min(dt, 0.05);
                for (const b of this.bodies) {
                  b.vy += (b.gravityScale ?? 1) * this.gravity * clamped;
                  b.x += b.vx * clamped;
                  b.y += b.vy * clamped;
                }
              }
            }
        """.trimIndent(),
        "src/engine/renderer.js" to """
            export class CanvasRenderer {
              constructor(canvas) { this.canvas = canvas; this.ctx = canvas.getContext('2d'); this.resize(); }
              resize() {
                const dpr = Math.min(window.devicePixelRatio || 1, 2);
                this.canvas.width = Math.floor(window.innerWidth * dpr);
                this.canvas.height = Math.floor(window.innerHeight * dpr);
                this.ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
              }
              clear() {
                this.ctx.fillStyle = '#0d1117';
                this.ctx.fillRect(0, 0, window.innerWidth, window.innerHeight);
              }
            }
        """.trimIndent(),
        "src/engine/input.js" to """
            export class InputController {
              constructor(target) {
                this.pointer = { down: false, x: 0, y: 0 };
                this.keys = new Set();
                target.addEventListener('pointerdown', (e) => { this.pointer.down = true; this.pointer.x = e.clientX; this.pointer.y = e.clientY; });
                target.addEventListener('pointermove', (e) => { this.pointer.x = e.clientX; this.pointer.y = e.clientY; });
                window.addEventListener('pointerup', () => { this.pointer.down = false; });
                window.addEventListener('keydown', (e) => this.keys.add(e.code));
                window.addEventListener('keyup', (e) => this.keys.delete(e.code));
              }
            }
        """.trimIndent(),
        "src/engine/audio.js" to """
            export class SynthAudio {
              constructor() { this.ctx = null; }
              ping(freq = 440, dur = 0.09) {
                const Ctx = window.AudioContext || window.webkitAudioContext;
                if (!Ctx) return;
                if (!this.ctx) this.ctx = new Ctx();
                const osc = this.ctx.createOscillator();
                const gain = this.ctx.createGain();
                osc.frequency.value = freq;
                gain.gain.setValueAtTime(0.08, this.ctx.currentTime);
                gain.gain.exponentialRampToValueAtTime(0.001, this.ctx.currentTime + dur);
                osc.connect(gain); gain.connect(this.ctx.destination);
                osc.start(); osc.stop(this.ctx.currentTime + dur);
              }
            }
        """.trimIndent(),
        "src/game/world.js" to """
            import { CanvasRenderer } from '../engine/renderer.js';
            import { PhysicsWorld } from '../engine/physics.js';
            import { InputController } from '../engine/input.js';
            import { SynthAudio } from '../engine/audio.js';

            const canvas = document.getElementById('game-canvas');
            const renderer = new CanvasRenderer(canvas);
            const physics = new PhysicsWorld();
            const input = new InputController(canvas);
            const audio = new SynthAudio();
            const hudScore = document.getElementById('hud-score');
            let score = 0;

            const player = { x: window.innerWidth * 0.5, y: window.innerHeight * 0.4, vx: 0, vy: 0, gravityScale: 0.45 };
            physics.bodies.push(player);
            window.addEventListener('resize', () => renderer.resize());
            canvas.addEventListener('pointerdown', () => { player.vy = -320; score += 1; hudScore.textContent = 'Score: ' + score; audio.ping(520); });

            let last = performance.now();
            function frame(now) {
              const dt = (now - last) / 1000;
              last = now;
              physics.step(dt);
              if (player.y > window.innerHeight - 28) { player.y = window.innerHeight - 28; player.vy = -Math.abs(player.vy) * 0.65; }
              if (input.pointer.down) { player.x += (input.pointer.x - player.x) * 0.14; }
              renderer.clear();
              const ctx = renderer.ctx;
              ctx.fillStyle = '#8ab4f8';
              ctx.beginPath();
              ctx.arc(player.x, player.y, 18, 0, Math.PI * 2);
              ctx.fill();
              requestAnimationFrame(frame);
            }
            requestAnimationFrame(frame);
        """.trimIndent(),
        "src/index.html" to """
            <!doctype html>
            <html lang="en">
            <head>
              <meta charset="utf-8" />
              <meta name="viewport" content="width=device-width,initial-scale=1,maximum-scale=1,user-scalable=no,viewport-fit=cover" />
              <title>$title</title>
              <link rel="stylesheet" href="./styles/main.css" />
            </head>
            <body>
              <div id="hud">
                <div class="pill">$title</div>
                <div class="pill" id="hud-score">Score: 0</div>
              </div>
              <canvas id="game-canvas"></canvas>
              <script type="module" src="./game/world.js"></script>
            </body>
            </html>
        """.trimIndent()
    )

    private fun buildAlarmSystemTemplate(title: String): Map<String, String> = linkedMapOf(
        "src/domain/alarmStore.js" to """
            export class AlarmStore {
              constructor(key = 'dusk_alarms_v1') { this.key = key; }
              list() { try { return JSON.parse(localStorage.getItem(this.key) || '[]'); } catch { return []; } }
              save(alarms) { localStorage.setItem(this.key, JSON.stringify(alarms)); }
            }
        """.trimIndent(),
        "src/ui/alarmView.js" to """
            export function renderAlarms(container, alarms, onToggle, onDelete) {
              container.innerHTML = alarms.length ? '' : '<p style="opacity:.65">No alarms scheduled yet.</p>';
              for (const a of alarms) {
                const row = document.createElement('div');
                row.className = 'alarm-row';
                row.innerHTML = '<div><strong>' + a.time + '</strong><div style="font-size:12px;opacity:.75">' + a.label + '</div></div>';
                const actions = document.createElement('div');
                const tog = document.createElement('button');
                tog.textContent = a.enabled ? 'On' : 'Off';
                tog.onclick = () => onToggle(a.id);
                const del = document.createElement('button');
                del.textContent = 'Delete';
                del.onclick = () => onDelete(a.id);
                actions.append(tog, del);
                row.append(actions);
                container.append(row);
              }
            }
        """.trimIndent(),
        "src/index.html" to """
            <!doctype html>
            <html lang="en">
            <head>
              <meta charset="utf-8" />
              <meta name="viewport" content="width=device-width,initial-scale=1,viewport-fit=cover" />
              <title>$title</title>
              <style>
                :root { color-scheme: dark; font-family: system-ui, sans-serif; }
                body { margin: 0; background: #111315; color: #e3e3e3; padding: max(16px, env(safe-area-inset-top)) 16px 24px; max-width: 560px; margin-inline: auto; }
                .card { background: #191c20; border: 1px solid #2b3036; border-radius: 14px; padding: 14px; margin-bottom: 12px; }
                .alarm-row { display: flex; justify-content: space-between; align-items: center; padding: 10px 0; border-bottom: 1px solid #252a30; }
                button { min-height: 40px; border-radius: 10px; border: 1px solid #353b42; background: #23282e; color: #fff; padding: 0 12px; margin-left: 6px; }
                input { min-height: 40px; border-radius: 10px; border: 1px solid #353b42; background: #111315; color: #fff; padding: 0 10px; }
              </style>
            </head>
            <body>
              <div class="card">
                <h2 style="margin:0 0 10px 0;">$title</h2>
                <div style="display:flex;gap:8px;flex-wrap:wrap;">
                  <input id="alarm-time" type="time" value="07:00" />
                  <input id="alarm-label" type="text" placeholder="Wake up / Reminder" style="flex:1" />
                  <button id="alarm-add">Add</button>
                </div>
              </div>
              <div class="card" id="alarm-list"></div>
              <script type="module">
                import { AlarmStore } from './domain/alarmStore.js';
                import { renderAlarms } from './ui/alarmView.js';
                const store = new AlarmStore();
                const listEl = document.getElementById('alarm-list');
                const refresh = () => renderAlarms(listEl, store.list(), (id) => {
                  store.save(store.list().map(a => a.id === id ? { ...a, enabled: !a.enabled } : a));
                  refresh();
                }, (id) => {
                  store.save(store.list().filter(a => a.id !== id));
                  refresh();
                });
                document.getElementById('alarm-add').onclick = () => {
                  const t = document.getElementById('alarm-time').value || '07:00';
                  const l = document.getElementById('alarm-label').value.trim() || 'Alarm';
                  store.save([{ id: String(Date.now()), time: t, label: l, enabled: true }, ...store.list()]);
                  document.getElementById('alarm-label').value = '';
                  refresh();
                };
                refresh();
              </script>
            </body>
            </html>
        """.trimIndent()
    )

    private fun buildModularWebAppTemplate(title: String): Map<String, String> = linkedMapOf(
        "src/styles/app.css" to """
            :root {
              --bg: #f7f6f3;
              --surface: #ffffff;
              --hairline: #e6e3dc;
              --ink: #18181b;
              --muted: #64646b;
              --accent: #37426b;
              --accent-soft: #eceff6;
              color-scheme: light dark;
              font-family: system-ui, -apple-system, sans-serif;
            }
            @media (prefers-color-scheme: dark) {
              :root {
                --bg: #111214;
                --surface: #191b1f;
                --hairline: #2a2d34;
                --ink: #f2f2f4;
                --muted: #9ca3af;
                --accent: #8fa2d6;
                --accent-soft: #242b3d;
              }
            }
            * { box-sizing: border-box; }
            body { margin: 0; background: var(--bg); color: var(--ink); padding: max(16px, env(safe-area-inset-top)) 16px 88px; }
            .shell { max-width: 680px; margin: 0 auto; display: flex; flex-direction: column; gap: 14px; }
            .header { display: flex; justify-content: space-between; align-items: center; }
            .header h1 { font-size: 20px; margin: 0; font-weight: 600; }
            .badge { background: var(--accent-soft); color: var(--accent); padding: 4px 10px; border-radius: 999px; font-size: 12px; font-weight: 500; }
            .card { background: var(--surface); border: 1px solid var(--hairline); border-radius: 16px; padding: 14px; }
            .row { display: flex; align-items: center; gap: 10px; padding: 10px 0; border-bottom: 1px solid var(--hairline); }
            .row:last-child { border-bottom: none; }
            input[type="text"] { width: 100%; background: var(--surface); color: var(--ink); border: 1px solid var(--hairline); border-radius: 12px; padding: 11px 12px; font-size: 15px; }
            button.primary { background: var(--accent); color: #fff; border: none; border-radius: 10px; padding: 10px 14px; font-size: 14px; font-weight: 500; cursor: pointer; }
            button.tab { flex: 1; background: transparent; color: var(--muted); border: none; padding: 10px; font-size: 13px; border-radius: 10px; cursor: pointer; }
            button.tab.active { background: var(--accent-soft); color: var(--accent); font-weight: 600; }
            .tabs { display: flex; gap: 6px; background: var(--surface); border: 1px solid var(--hairline); padding: 4px; border-radius: 14px; }
        """.trimIndent(),
        "src/state/store.js" to """
            export const createStore = (initial) => {
              let state = { ...initial };
              const listeners = new Set();
              return {
                get: () => state,
                set: (patch) => { state = { ...state, ...patch }; listeners.forEach((fn) => fn(state)); },
                subscribe: (fn) => { listeners.add(fn); return () => listeners.delete(fn); }
              };
            };
        """.trimIndent(),
        "src/index.html" to """
            <!doctype html>
            <html lang="en">
            <head>
              <meta charset="utf-8" />
              <meta name="viewport" content="width=device-width,initial-scale=1,viewport-fit=cover" />
              <title>$title</title>
              <link rel="stylesheet" href="./styles/app.css" />
            </head>
            <body>
              <main class="shell" id="app-root">
                <div class="header">
                  <h1>$title</h1>
                  <span class="badge" id="item-count">0 items</span>
                </div>
                <div class="tabs" role="tablist">
                  <button class="tab active" data-tab="overview">Overview</button>
                  <button class="tab" data-tab="items">Items</button>
                </div>
                <section class="card" id="composer">
                  <div style="display:flex;gap:8px">
                    <input type="text" id="entry-input" placeholder="Add a new item…" />
                    <button class="primary" id="add-btn">Add</button>
                  </div>
                </section>
                <section class="card" id="list-card"></section>
              </main>
              <script>
                const state = { tab: 'overview', items: ['Welcome note', 'Quick task'] };
                const listEl = document.getElementById('list-card');
                const countEl = document.getElementById('item-count');
                const inputEl = document.getElementById('entry-input');
                function render() {
                  countEl.textContent = state.items.length + (state.items.length === 1 ? ' item' : ' items');
                  listEl.innerHTML = '';
                  if (!state.items.length) {
                    const p = document.createElement('p');
                    p.style.color = 'var(--muted)';
                    p.textContent = 'No items yet. Add one above.';
                    listEl.appendChild(p);
                    return;
                  }
                  state.items.forEach((label, idx) => {
                    const row = document.createElement('div');
                    row.className = 'row';
                    const txt = document.createElement('span');
                    txt.style.flex = '1';
                    txt.textContent = label;
                    const del = document.createElement('button');
                    del.className = 'tab';
                    del.style.flex = '0';
                    del.textContent = 'Remove';
                    del.onclick = () => { state.items.splice(idx, 1); render(); };
                    row.appendChild(txt);
                    row.appendChild(del);
                    listEl.appendChild(row);
                  });
                }
                document.getElementById('add-btn').onclick = () => {
                  const val = inputEl.value.trim();
                  if (!val) return;
                  state.items.unshift(val);
                  inputEl.value = '';
                  render();
                };
                document.querySelectorAll('.tab[data-tab]').forEach((btn) => {
                  btn.onclick = () => {
                    state.tab = btn.dataset.tab;
                    document.querySelectorAll('.tab[data-tab]').forEach((b) => b.classList.toggle('active', b === btn));
                    render();
                  };
                });
                render();
              </script>
            </body>
            </html>
        """.trimIndent()
    )
}
