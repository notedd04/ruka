package com.example.engine

import com.example.data.local.AioDatabase
import com.example.data.local.DevFileEntity
import com.example.data.local.PatchRecordEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

enum class CheckpointVerifyStatus {
    PENDING,
    PASSED,
    FAILED,
    ROLLED_BACK
}

data class TurnCheckpointSummary(
    val checkpointId: String,
    val projectId: String,
    val turnId: String,
    val promptSummary: String,
    val createdAtMillis: Long,
    val preTurnFileCount: Int,
    val modifiedFiles: List<String> = emptyList(),
    val verifyStatus: CheckpointVerifyStatus = CheckpointVerifyStatus.PENDING,
    val verifySummary: String = ""
) {
    val canRollback: Boolean
        get() = verifyStatus != CheckpointVerifyStatus.ROLLED_BACK &&
            (modifiedFiles.isNotEmpty() || preTurnFileCount > 0)
}

data class RollbackTurnOutcome(
    val success: Boolean,
    val checkpointId: String,
    val restoredCount: Int,
    val deletedNewFilesCount: Int,
    val message: String,
    val restoredEntryContent: String? = null
)

/**
 * Turn-level Auto-Checkpoint & Atomic Rollback Coordinator.
 *
 * Captures the complete pre-turn project state (all source files + project.aio manifest +
 * DevFileEntity fallback) before the first write of any turn, tracks modified paths during
 * the turn, records build/runtime check outcomes, and supports 1-tap atomic rollback.
 */
class JamCheckpointCoordinator(
    private val db: AioDatabase,
    private val fileCache: ProjectFileCacheRepository,
    private val vfs: AioSandboxVfs,
    private val memoryBank: ProjectMemoryBank? = null
) {
    private val _latestByProject = MutableStateFlow<Map<String, TurnCheckpointSummary>>(emptyMap())
    val latestByProject: StateFlow<Map<String, TurnCheckpointSummary>> = _latestByProject.asStateFlow()

    fun latestSummaryFor(projectId: String): TurnCheckpointSummary? = _latestByProject.value[projectId]

    suspend fun beginTurnCheckpoint(
        projectId: String,
        turnId: String,
        promptSummary: String
    ): TurnCheckpointSummary = withContext(Dispatchers.IO) {
        val safeProj = projectId.ifBlank { "default_workspace" }
        val cpId = "cp_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}"
        val now = System.currentTimeMillis()

        val preFiles = linkedMapOf<String, String>()
        // 1. Collect from VFS disk first
        vfs.readTextFilesForCompile(safeProj).forEach { (rel, txt) ->
            preFiles[vfs.normalizeToVfsRelativePath(rel)] = txt
        }
        // 2. Overlay any cached files not yet flushed to VFS
        fileCache.listProjectFiles(safeProj).forEach { fc ->
            val normPath = vfs.normalizeToVfsRelativePath(fc.path)
            if (!preFiles.containsKey(normPath)) {
                preFiles[normPath] = fc.content
            }
        }
        // 3. Fallback to DevFileEntity if workspace wasn't materialized into VFS yet
        if (preFiles.isEmpty()) {
            val dev = db.devFileDao().listAll().firstOrNull { it.projectId == safeProj }
            if (dev != null && dev.content.isNotBlank()) {
                val p = vfs.normalizeToVfsRelativePath(dev.path.ifBlank { "src/index.html" })
                preFiles[p] = dev.content
            }
        }

        val projDir = vfs.projectDir(safeProj)
        val manifestFile = File(projDir, "project.aio")
        val manifestRaw = manifestFile.takeIf { it.exists() }?.let { runCatching { it.readText() }.getOrNull() }

        val summary = TurnCheckpointSummary(
            checkpointId = cpId,
            projectId = safeProj,
            turnId = turnId,
            promptSummary = promptSummary.trim().take(180),
            createdAtMillis = now,
            preTurnFileCount = preFiles.size,
            modifiedFiles = emptyList(),
            verifyStatus = CheckpointVerifyStatus.PENDING,
            verifySummary = ""
        )

        persistCheckpointLocked(safeProj, summary, preFiles, manifestRaw)
        pruneOldCheckpointsLocked(safeProj, keepCount = 12)
        publishSummary(summary)
        summary
    }

    suspend fun recordModifiedFile(
        projectId: String,
        checkpointId: String,
        filePath: String
    ) = withContext(Dispatchers.IO) {
        if (checkpointId.isBlank() || filePath.isBlank()) return@withContext
        val normPath = vfs.normalizeToVfsRelativePath(filePath)
        val existing = loadCheckpointSummary(projectId, checkpointId) ?: return@withContext
        if (normPath in existing.modifiedFiles) return@withContext
        val updated = existing.copy(modifiedFiles = existing.modifiedFiles + normPath)
        persistSummaryOnlyLocked(projectId, updated)
        publishSummary(updated)
    }

    suspend fun markVerificationOutcome(
        projectId: String,
        checkpointId: String,
        passed: Boolean,
        summary: String
    ) = withContext(Dispatchers.IO) {
        if (checkpointId.isBlank()) return@withContext
        val existing = loadCheckpointSummary(projectId, checkpointId) ?: return@withContext
        if (existing.verifyStatus == CheckpointVerifyStatus.ROLLED_BACK) return@withContext
        val updated = existing.copy(
            verifyStatus = if (passed) CheckpointVerifyStatus.PASSED else CheckpointVerifyStatus.FAILED,
            verifySummary = summary.trim().take(240)
        )
        persistSummaryOnlyLocked(projectId, updated)
        publishSummary(updated)
    }

    suspend fun listCheckpoints(projectId: String): List<TurnCheckpointSummary> = withContext(Dispatchers.IO) {
        val dir = checkpointsRoot(projectId)
        if (!dir.exists()) return@withContext emptyList()
        dir.listFiles().orEmpty()
            .filter { it.isDirectory }
            .mapNotNull { cpDir -> readSummaryFile(File(cpDir, "meta.json")) }
            .sortedByDescending { it.createdAtMillis }
    }

    suspend fun rollbackTurnCheckpoint(
        projectId: String,
        checkpointId: String
    ): RollbackTurnOutcome = withContext(Dispatchers.IO) {
        val cpDir = checkpointDir(projectId, checkpointId)
        val meta = readSummaryFile(File(cpDir, "meta.json"))
            ?: return@withContext RollbackTurnOutcome(
                success = false,
                checkpointId = checkpointId,
                restoredCount = 0,
                deletedNewFilesCount = 0,
                message = "Checkpoint $checkpointId not found."
            )

        val snapshotFile = File(cpDir, "files.json")
        val preTurnFiles = linkedMapOf<String, String>()
        if (snapshotFile.exists()) {
            runCatching {
                val arr = JSONArray(snapshotFile.readText())
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val p = obj.optString("path").trim()
                    val c = obj.optString("content", "")
                    if (p.isNotBlank()) preTurnFiles[p] = c
                }
            }
        }

        val now = System.currentTimeMillis()
        var restoredCount = 0
        var deletedNewFiles = 0

        // 1. Delete files created exclusively during/after this turn
        val currentVfsFiles = vfs.readTextFilesForCompile(projectId).keys.map { vfs.normalizeToVfsRelativePath(it) }.toSet()
        val currentCachedFiles = fileCache.listProjectFiles(projectId).map { vfs.normalizeToVfsRelativePath(it.path) }.toSet()
        val allCurrentPaths = (currentVfsFiles + currentCachedFiles)
        allCurrentPaths.filterNot { it in preTurnFiles.keys }.forEach { createdPath ->
            runCatching { vfs.deleteFileInVfs(projectId, createdPath, reason = "rollback_turn:$checkpointId") }
            runCatching { db.fileCacheDao().deleteByProjectAndPath(projectId, createdPath) }
            deletedNewFiles++
        }

        // 2. Restore every pre-turn file into VFS + FileCache
        preTurnFiles.forEach { (relPath, oldContent) ->
            fileCache.cacheFile(projectId, relPath, oldContent, markRead = true, nowMillis = now)
            vfs.syncSourceFileToVfs(
                projectId = projectId,
                rawPath = relPath,
                content = oldContent,
                advancePatchCounter = true,
                advanceRevision = true
            )
            restoredCount++
        }

        // 3. Restore project.aio manifest if captured
        val manifestSnap = File(cpDir, "project.aio.bak")
        if (manifestSnap.exists()) {
            runCatching {
                val targetManifest = File(vfs.projectDir(projectId), "project.aio")
                targetManifest.writeText(manifestSnap.readText())
            }
        }

        // 4. Synchronize DevFileEntity & RepoMap snapshot so UI & previews match restored state
        val entryEntry = preTurnFiles.entries.firstOrNull {
            it.key.endsWith("index.html", true)
        } ?: preTurnFiles.entries.firstOrNull {
            it.key.endsWith(".html", true)
        } ?: preTurnFiles.entries.firstOrNull {
            it.key.endsWith(".aio", true) && !it.key.equals("project.aio", true)
        } ?: preTurnFiles.entries.firstOrNull {
            !it.key.equals("project.aio", true)
        } ?: preTurnFiles.entries.firstOrNull()

        runCatching {
            val allCached = db.fileCacheDao().listByProject(projectId)
            val renderedMap = RepoMapBuilder.renderRepoMap(allCached, focusPath = entryEntry?.key)
            memoryBank?.saveRepoMapSnapshot(projectId, renderedMap, allCached.size)

            val devDao = db.devFileDao()
            val existingDev = devDao.listAll().firstOrNull { it.projectId == projectId }
            if (existingDev != null && entryEntry != null) {
                devDao.upsert(
                    existingDev.copy(
                        path = entryEntry.key,
                        content = entryEntry.value,
                        language = RepoMapBuilder.inferLanguage(entryEntry.key, entryEntry.value),
                        updatedAtMillis = now,
                        approvalState = "APPROVED",
                        identityHash = ProjectFileCacheRepository.sha256Hex(entryEntry.value).take(12)
                    )
                )
            }
        }

        db.patchJournalDao().insert(
            PatchRecordEntity(
                id = "patch_${UUID.randomUUID().toString().take(10)}",
                projectId = projectId,
                filePath = entryEntry?.key ?: "project",
                oldHash = "",
                newHash = entryEntry?.value?.let { ProjectFileCacheRepository.sha256Hex(it) }.orEmpty(),
                oldString = "",
                newString = "",
                unifiedDiff = "",
                reason = "turn_rollback:$checkpointId",
                syntaxOk = true,
                createdAt = now
            )
        )

        val updatedMeta = meta.copy(
            verifyStatus = CheckpointVerifyStatus.ROLLED_BACK,
            verifySummary = "Rolled back $restoredCount file(s), removed $deletedNewFiles new file(s)"
        )
        persistSummaryOnlyLocked(projectId, updatedMeta)
        publishSummary(updatedMeta)

        RollbackTurnOutcome(
            success = true,
            checkpointId = checkpointId,
            restoredCount = restoredCount,
            deletedNewFilesCount = deletedNewFiles,
            message = "Restored $restoredCount file(s) and removed $deletedNewFiles new file(s) cleanly.",
            restoredEntryContent = entryEntry?.value
        )
    }

    private fun checkpointsRoot(projectId: String): File =
        File(vfs.projectDir(projectId), ".aio/turn_checkpoints")

    private fun checkpointDir(projectId: String, checkpointId: String): File =
        File(checkpointsRoot(projectId), checkpointId)

    private fun persistCheckpointLocked(
        projectId: String,
        summary: TurnCheckpointSummary,
        preTurnFiles: Map<String, String>,
        manifestRaw: String?
    ) {
        val dir = checkpointDir(projectId, summary.checkpointId)
        if (!dir.exists()) dir.mkdirs()

        val filesArr = JSONArray().apply {
            preTurnFiles.forEach { (path, content) ->
                put(
                    JSONObject().apply {
                        put("path", path)
                        put("content", content)
                    }
                )
            }
        }
        File(dir, "files.json").writeText(filesArr.toString())
        if (!manifestRaw.isNullOrBlank()) {
            File(dir, "project.aio.bak").writeText(manifestRaw)
        }
        persistSummaryOnlyLocked(projectId, summary)
    }

    private fun persistSummaryOnlyLocked(projectId: String, summary: TurnCheckpointSummary) {
        val dir = checkpointDir(projectId, summary.checkpointId)
        if (!dir.exists()) dir.mkdirs()
        val obj = JSONObject().apply {
            put("checkpointId", summary.checkpointId)
            put("projectId", summary.projectId)
            put("turnId", summary.turnId)
            put("promptSummary", summary.promptSummary)
            put("createdAtMillis", summary.createdAtMillis)
            put("preTurnFileCount", summary.preTurnFileCount)
            put("modifiedFiles", JSONArray(summary.modifiedFiles))
            put("verifyStatus", summary.verifyStatus.name)
            put("verifySummary", summary.verifySummary)
        }
        File(dir, "meta.json").writeText(obj.toString())
    }

    private fun loadCheckpointSummary(projectId: String, checkpointId: String): TurnCheckpointSummary? =
        readSummaryFile(File(checkpointDir(projectId, checkpointId), "meta.json"))

    private fun readSummaryFile(file: File): TurnCheckpointSummary? {
        if (!file.exists()) return null
        return runCatching {
            val obj = JSONObject(file.readText())
            val mods = buildList {
                val arr = obj.optJSONArray("modifiedFiles")
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val s = arr.optString(i).trim()
                        if (s.isNotBlank()) add(s)
                    }
                }
            }
            val statusStr = obj.optString("verifyStatus", CheckpointVerifyStatus.PENDING.name)
            val status = runCatching { CheckpointVerifyStatus.valueOf(statusStr) }
                .getOrDefault(CheckpointVerifyStatus.PENDING)
            TurnCheckpointSummary(
                checkpointId = obj.getString("checkpointId"),
                projectId = obj.getString("projectId"),
                turnId = obj.optString("turnId", ""),
                promptSummary = obj.optString("promptSummary", ""),
                createdAtMillis = obj.optLong("createdAtMillis", 0L),
                preTurnFileCount = obj.optInt("preTurnFileCount", 0),
                modifiedFiles = mods,
                verifyStatus = status,
                verifySummary = obj.optString("verifySummary", "")
            )
        }.getOrNull()
    }

    private fun pruneOldCheckpointsLocked(projectId: String, keepCount: Int) {
        val root = checkpointsRoot(projectId)
        val dirs = root.listFiles().orEmpty().filter { it.isDirectory }
        if (dirs.size <= keepCount) return
        val sorted = dirs.mapNotNull { d ->
            readSummaryFile(File(d, "meta.json"))?.let { it.createdAtMillis to d }
        }.sortedByDescending { it.first }
        sorted.drop(keepCount).forEach { (_, oldDir) ->
            runCatching { oldDir.deleteRecursively() }
        }
    }

    private fun publishSummary(summary: TurnCheckpointSummary) {
        _latestByProject.value = _latestByProject.value + (summary.projectId to summary)
    }
}
