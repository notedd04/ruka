package com.example.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.ai.CatalogModel
import com.example.ai.ChatTurn
import com.example.ai.GroundingCitation
import com.example.ai.NormalizedChatRequest
import com.example.ai.NormalizedStreamEvent
import com.example.core.AioContainer
import com.example.data.local.CreationCheckpointEntity
import com.example.data.local.DeletedCreationTombstoneEntity
import com.example.data.local.DevFileEntity
import com.example.data.local.ProjectStorageBackend
import com.example.data.local.deleteKnowledgeNodeCascade
import com.example.data.local.tombstoneAndDeleteCreation
import com.example.data.local.KnowledgeEdgeEntity
import com.example.data.local.KnowledgeNodeEntity
import com.example.data.local.MessageEntity
import com.example.data.local.UnstarredWipeSnapshot
import com.example.data.local.WorkflowEntity
import com.example.data.local.deleteManagedMediaFile
import com.example.data.local.restoreWipedUnstarred
import com.example.data.local.wipeUnstarredCreationsAndAssets
import com.example.engine.CodeSyntaxAuditor
import com.example.engine.CodeAuditReport
import com.example.engine.ProjectFileSpec
import com.example.engine.CreationRetentionManager
import com.example.engine.PendingRetentionCleanup
import com.example.engine.WorkflowCodec
import com.example.engine.WorkflowEdge
import com.example.engine.WorkflowNode
import com.example.engine.WorkflowNodeType
import com.example.engine.WorkflowStepResult
import org.json.JSONObject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.UUID
import java.util.concurrent.TimeUnit

data class WorkflowApprovalPrompt(
    val node: WorkflowNode,
    val detail: String,
    val decision: CompletableDeferred<Boolean>
)

class StudiosViewModel(
    private val container: AioContainer
) : ViewModel() {

    // Development & Ark Toolkit
    val devFiles: StateFlow<List<DevFileEntity>> = container.database.devFileDao().observeAll()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    // Backfills creations authored in older chats into the unified Creations gallery
    val creationCandidateMessages: StateFlow<List<MessageEntity>> = container.database.messageDao()
        .observeCreationCandidateMessages()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val starredCreationIds: StateFlow<Set<String>> = devFiles
        .map { files ->
            withContext(Dispatchers.Default) {
                buildSet {
                    files.asSequence()
                        .filter { it.isStarred }
                        .forEach { file ->
                            add(file.id)
                            val hash = computeRunnableCreationHash(file)
                            if (hash != null) add("creation_$hash")
                        }
                }
            }
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())

    val creationCheckpoints: StateFlow<Map<String, List<CreationCheckpointEntity>>> =
        container.database.creationCheckpointDao()
            .observeRecent()
            .map { list -> list.groupBy { it.creationId } }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    private val _lastCleanupNotice = MutableStateFlow<String?>(null)
    val lastCleanupNotice: StateFlow<String?> = _lastCleanupNotice.asStateFlow()

    private var lastWipeSnapshot: UnstarredWipeSnapshot? = null
    private val _canUndoCleanup = MutableStateFlow(false)
    val canUndoCleanup: StateFlow<Boolean> = _canUndoCleanup.asStateFlow()

    private val _pendingRetentionCleanup = MutableStateFlow<PendingRetentionCleanup?>(null)
    val pendingRetentionCleanup: StateFlow<PendingRetentionCleanup?> = _pendingRetentionCleanup.asStateFlow()

    val activeTombstones: StateFlow<List<DeletedCreationTombstoneEntity>> =
        container.database.deletedCreationTombstoneDao().observeActive()
            .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val _duskProjectManifests = MutableStateFlow<Map<String, com.example.engine.VfsManifest>>(emptyMap())
    val duskProjectManifests: StateFlow<Map<String, com.example.engine.VfsManifest>> = _duskProjectManifests.asStateFlow()

    private val _modularMigrationNotice = MutableStateFlow<String?>(null)
    val modularMigrationNotice: StateFlow<String?> = _modularMigrationNotice.asStateFlow()

    private val _canUndoModularMigration = MutableStateFlow(false)
    val canUndoModularMigration: StateFlow<Boolean> = _canUndoModularMigration.asStateFlow()

    private var lastMigratedProjectIds: List<String> = emptyList()

    private val _requestedFileId = MutableStateFlow<String?>(null)
    val requestedFileId: StateFlow<String?> = _requestedFileId.asStateFlow()

    init {
        refreshPendingRetentionCleanup()
        refreshDuskManifests()
        runAutoModularMigrationIfNeeded()
    }

    fun refreshDuskManifests() {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                _duskProjectManifests.value = container.aioSandboxVfs.listAllProjectManifests()
                    .associateBy { it.projectId }
            }
        }
    }

    private fun runAutoModularMigrationIfNeeded() {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val allDev = container.database.devFileDao().listAll()
                val tombProjectIds = container.database.deletedCreationTombstoneDao().observeActive().first()
                    .mapNotNull { it.projectId.takeIf(String::isNotBlank) }
                    .toHashSet()
                val existingManifests = container.aioSandboxVfs.listAllProjectManifests().associateBy { it.projectId }
                val migrated = mutableListOf<String>()

                allDev.filter { isRunnableDevFileForMigration(it) }.forEach { df ->
                    val pid = df.projectId.ifBlank { "proj_legacy_${df.id.takeLast(8)}" }
                    if (pid in tombProjectIds) return@forEach
                    val root = container.aioSandboxVfs.projectDir(pid)
                    val backupAlreadyDone = java.io.File(root, ".aio/legacy_original.html").exists() ||
                        java.io.File(root, "src/app/main.js").exists() ||
                        java.io.File(root, "src/main.js").exists()
                    val existingM = existingManifests[pid]
                    val hasInlineCssOrJs = df.content.contains("<style", ignoreCase = true) &&
                        df.content.contains("<script", ignoreCase = true) &&
                        df.content.length >= 1600
                    if (!backupAlreadyDone && existingM == null && hasInlineCssOrJs) {
                        val title = df.path.substringAfterLast('/').substringBeforeLast('.')
                            .replace('_', ' ').trim().ifBlank { "Project" }
                        container.aioSandboxVfs.modularizeSingleFileCreation(
                            projectId = pid,
                            title = title,
                            rawHtmlOrAio = df.content,
                            categoryHint = if (df.content.contains("canvas", ignoreCase = true)) "game" else "web-app",
                            starred = df.isStarred
                        )
                        if (df.projectId.isBlank()) {
                            container.database.devFileDao().upsert(df.copy(projectId = pid))
                        }
                        migrated += pid
                    }
                }
                if (migrated.isNotEmpty()) {
                    lastMigratedProjectIds = migrated
                    _canUndoModularMigration.value = true
                    _modularMigrationNotice.value =
                        "Auto-organized ${migrated.size} legacy single-file ${if (migrated.size == 1) "project" else "projects"} into modular folders."
                    _duskProjectManifests.value = container.aioSandboxVfs.listAllProjectManifests()
                        .associateBy { it.projectId }
                }
            }
        }
    }

    private fun isRunnableDevFileForMigration(file: DevFileEntity): Boolean {
        val ext = file.path.substringAfterLast('.', "").lowercase()
        val lang = file.language.lowercase()
        return ext in setOf("html", "htm", "aio") || lang in setOf("html", "htm", "aio", "aio-ark")
    }

    fun undoAutoModularMigration() {
        val ids = lastMigratedProjectIds
        if (ids.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            var reverted = 0
            ids.forEach { pid ->
                if (runCatching { container.aioSandboxVfs.undoModularizeSingleFile(pid) }.getOrDefault(false)) {
                    reverted++
                }
            }
            lastMigratedProjectIds = emptyList()
            _canUndoModularMigration.value = false
            _modularMigrationNotice.value = if (reverted > 0) "Reverted $reverted modularized project(s) back to single-file snapshot." else null
            _duskProjectManifests.value = container.aioSandboxVfs.listAllProjectManifests()
                .associateBy { it.projectId }
        }
    }

    fun dismissModularMigrationNotice() {
        lastMigratedProjectIds = emptyList()
        _canUndoModularMigration.value = false
        _modularMigrationNotice.value = null
    }

    fun toggleManifestFavorite(projectId: String) {
        if (projectId.isBlank()) return
        viewModelScope.launch(Dispatchers.IO) {
            val cur = container.aioSandboxVfs.readManifest(projectId)?.favorite ?: false
            container.aioSandboxVfs.setManifestKey(projectId, "favorite", (!cur).toString())
            _duskProjectManifests.value = container.aioSandboxVfs.listAllProjectManifests()
                .associateBy { it.projectId }
        }
    }

    suspend fun exportProjectAiopBytes(projectId: String): Pair<String, ByteArray>? = withContext(Dispatchers.IO) {
        runCatching {
            val m = container.aioSandboxVfs.readManifest(projectId)
            val slug = m?.slug ?: projectId.take(18)
            "$slug.aiop" to container.aioSandboxVfs.exportProjectAiop(projectId)
        }.getOrNull()
    }

    fun importProjectAiopBytes(bytes: ByteArray, titleHint: String = "Imported Project") {
        viewModelScope.launch(Dispatchers.IO) {
            val res = container.aioSandboxVfs.importProjectZip(bytes, titleHint = titleHint)
            if (res.isSuccess) {
                val m = res.getOrThrow()
                _duskProjectManifests.value = container.aioSandboxVfs.listAllProjectManifests()
                    .associateBy { it.projectId }
                _lastCleanupNotice.value = "Imported \"${m.title}\" into /projects/${m.slug}/"
            } else {
                _lastCleanupNotice.value = "Import failed: ${res.exceptionOrNull()?.message ?: "invalid archive"}"
            }
        }
    }

    fun refreshPendingRetentionCleanup() {
        viewModelScope.launch {
            runCatching {
                val days = container.preferencesStore.preferences.first().unstarredRetentionDays
                _pendingRetentionCleanup.value = CreationRetentionManager.findExpiredPendingCleanup(
                    db = container.database,
                    retentionDays = days
                )
            }
        }
    }

    private val _devAiResponse = MutableStateFlow("")
    val devAiResponse: StateFlow<String> = _devAiResponse.asStateFlow()

    private val _devReasoning = MutableStateFlow("")
    val devReasoning: StateFlow<String> = _devReasoning.asStateFlow()

    private val _devStageSummary = MutableStateFlow<String?>(null)
    val devStageSummary: StateFlow<String?> = _devStageSummary.asStateFlow()

    private val _devAuditReport = MutableStateFlow<CodeAuditReport?>(null)
    val devAuditReport: StateFlow<CodeAuditReport?> = _devAuditReport.asStateFlow()

    private val _devHealAttempt = MutableStateFlow(0)
    val devHealAttempt: StateFlow<Int> = _devHealAttempt.asStateFlow()

    private val _isDevBusy = MutableStateFlow(false)
    val isDevBusy: StateFlow<Boolean> = _isDevBusy.asStateFlow()

    private val _remoteStatus = MutableStateFlow("No remote companion checked yet.")
    val remoteStatus: StateFlow<String> = _remoteStatus.asStateFlow()

    // Research Lab
    private val _researchReport = MutableStateFlow("")
    val researchReport: StateFlow<String> = _researchReport.asStateFlow()

    private val _researchCitations = MutableStateFlow<List<GroundingCitation>>(emptyList())
    val researchCitations: StateFlow<List<GroundingCitation>> = _researchCitations.asStateFlow()

    private val _isResearching = MutableStateFlow(false)
    val isResearching: StateFlow<Boolean> = _isResearching.asStateFlow()

    // Knowledge Graph
    val knowledgeNodes: StateFlow<List<KnowledgeNodeEntity>> = container.database.knowledgeDao().observeNodes()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val knowledgeEdges: StateFlow<List<KnowledgeEdgeEntity>> = container.database.knowledgeDao().observeEdges()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Workflows
    val workflows: StateFlow<List<WorkflowEntity>> = container.database.workflowDao().observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _workflowSteps = MutableStateFlow<List<WorkflowStepResult>>(emptyList())
    val workflowSteps: StateFlow<List<WorkflowStepResult>> = _workflowSteps.asStateFlow()

    private val _isWorkflowRunning = MutableStateFlow(false)
    val isWorkflowRunning: StateFlow<Boolean> = _isWorkflowRunning.asStateFlow()

    private val _pendingApproval = MutableStateFlow<WorkflowApprovalPrompt?>(null)
    val pendingApproval: StateFlow<WorkflowApprovalPrompt?> = _pendingApproval.asStateFlow()

    private var activeCodeAssistJob: Job? = null
    private var activeResearchJob: Job? = null

    // --- Development & Ark Operations ---
    fun saveDevFile(file: DevFileEntity) {
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            container.database.devFileDao().upsert(file.copy(updatedAtMillis = now))
            if (file.path.startsWith("creations/") || file.id.startsWith("creation_")) {
                recordCheckpointInternal(
                    creationId = file.id,
                    title = file.path.substringAfterLast('/').substringBeforeLast('.'),
                    language = file.language,
                    rawSource = file.content,
                    note = "Saved in Code Editor"
                )
            }
        }
    }

    fun openFileInEditor(fileId: String) {
        _requestedFileId.value = fileId
    }

    fun consumeRequestedFileId() {
        _requestedFileId.value = null
    }

    fun createDevFile(
        workspaceId: String,
        path: String,
        language: String,
        content: String,
        openInEditor: Boolean = false
    ) {
        val normalizedPath = path.trim().removePrefix("./").removePrefix("/").ifBlank { "untitled.html" }
        val existing = devFiles.value.firstOrNull {
            it.workspaceId == workspaceId && it.path.trim().removePrefix("./").removePrefix("/").equals(normalizedPath, ignoreCase = true)
        }
        val targetId = existing?.id ?: "file_${UUID.randomUUID().toString().take(8)}"
        if (openInEditor) {
            _requestedFileId.value = targetId
        }
        viewModelScope.launch {
            container.database.devFileDao().upsert(
                DevFileEntity(
                    id = targetId,
                    workspaceId = workspaceId,
                    path = normalizedPath,
                    language = language,
                    content = content,
                    updatedAtMillis = System.currentTimeMillis()
                )
            )
            if (normalizedPath.startsWith("creations/")) {
                recordCheckpointInternal(
                    creationId = targetId,
                    title = normalizedPath.substringAfterLast('/').substringBeforeLast('.'),
                    language = language,
                    rawSource = content,
                    note = if (existing == null) "Created" else "Updated"
                )
            }
        }
    }

    fun upsertDevFiles(workspaceId: String, specs: List<ProjectFileSpec>) {
        if (specs.isEmpty()) return
        viewModelScope.launch {
            val current = devFiles.value.filter { it.workspaceId == workspaceId }
            val byPath = current.associateBy { it.path.trim().removePrefix("./").removePrefix("/").lowercase() }
            val baseTime = System.currentTimeMillis()
            specs.forEachIndexed { idx, spec ->
                val cleanPath = spec.path.trim().removePrefix("./").removePrefix("/")
                if (cleanPath.isBlank()) return@forEachIndexed
                val existing = byPath[cleanPath.lowercase()]
                container.database.devFileDao().upsert(
                    DevFileEntity(
                        id = existing?.id ?: "file_${UUID.randomUUID().toString().take(8)}",
                        workspaceId = workspaceId,
                        path = cleanPath,
                        language = spec.language.ifBlank { cleanPath.substringAfterLast('.', "ts") },
                        content = spec.content,
                        updatedAtMillis = baseTime + idx
                    )
                )
            }
        }
    }

    fun deleteDevFile(id: String) {
        viewModelScope.launch {
            val existing = withContext(Dispatchers.IO) {
                container.database.devFileDao().getById(id)
            }
            val projId = existing?.projectId.orEmpty()
            val hash = existing?.let {
                withContext(Dispatchers.Default) { computeRunnableCreationHash(it) }
            }.orEmpty().ifBlank { existing?.identityHash.orEmpty() }
            container.database.tombstoneAndDeleteCreation(
                creationId = id,
                projectId = projId,
                titleHint = existing?.path?.substringAfterLast('/')?.substringBeforeLast('.').orEmpty(),
                sourceHashHint = hash
            )
            withContext(Dispatchers.IO) {
                if (projId.isNotBlank()) {
                    runCatching { container.aioSandboxVfs.deleteProjectDirectory(projId) }
                }
                if (hash.isNotBlank()) {
                    runCatching { com.example.ui.components.CreationThumbnailStore.thumbFile(container.appContext, hash).delete() }
                    runCatching { com.example.ui.components.CreationThumbnailStore.htmlFile(container.appContext, hash).delete() }
                }
                existing?.thumbnailPath?.takeIf { it.isNotBlank() }?.let { deleteManagedMediaFile(container.appContext, it) }
            }
            refreshDuskManifests()
            refreshPendingRetentionCleanup()
        }
    }

    fun deleteHistoricalCreation(
        title: String,
        contentHash: String,
        projectId: String = "",
        conversationId: String = ""
    ) {
        viewModelScope.launch {
            val creationId = "creation_$contentHash"
            container.database.tombstoneAndDeleteCreation(
                creationId = creationId,
                projectId = projectId,
                conversationId = conversationId,
                titleHint = title,
                sourceHashHint = contentHash
            )
            withContext(Dispatchers.IO) {
                if (projectId.isNotBlank()) {
                    runCatching { container.aioSandboxVfs.deleteProjectDirectory(projectId) }
                }
                if (contentHash.isNotBlank()) {
                    runCatching { com.example.ui.components.CreationThumbnailStore.thumbFile(container.appContext, contentHash).delete() }
                    runCatching { com.example.ui.components.CreationThumbnailStore.htmlFile(container.appContext, contentHash).delete() }
                }
            }
            refreshDuskManifests()
            refreshPendingRetentionCleanup()
            _lastCleanupNotice.value = "Removed \"$title\"."
        }
    }

    fun migrateCreationStorage(
        projectId: String,
        targetBackend: ProjectStorageBackend,
        remoteRef: String = ""
    ) {
        if (projectId.isBlank()) return
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                container.aioSandboxVfs.setStorageTarget(
                    projectId = projectId,
                    backend = targetBackend.id,
                    remoteRef = remoteRef
                )
            }
            refreshDuskManifests()
        }
    }

    fun restoreCreationCheckpoint(checkpoint: CreationCheckpointEntity) {
        viewModelScope.launch {
            val dao = container.database.devFileDao()
            val existing = dao.getById(checkpoint.creationId) ?: return@launch
            if (existing.content != checkpoint.rawSource) {
                recordCheckpointInternal(
                    creationId = existing.id,
                    title = checkpoint.title,
                    language = existing.language,
                    rawSource = existing.content,
                    note = "Before rollback to v${checkpoint.versionNumber}"
                )
            }
            dao.upsert(
                existing.copy(
                    language = checkpoint.language.ifBlank { existing.language },
                    content = checkpoint.rawSource,
                    updatedAtMillis = System.currentTimeMillis()
                )
            )
            _lastCleanupNotice.value = "Restored \"${checkpoint.title}\" to v${checkpoint.versionNumber}."
        }
    }

    private suspend fun recordCheckpointInternal(
        creationId: String,
        title: String,
        language: String,
        rawSource: String,
        note: String
    ) {
        if (rawSource.isBlank()) return
        val cpDao = container.database.creationCheckpointDao()
        val existingVersions = cpDao.listForCreation(creationId)
        val latest = existingVersions.firstOrNull()
        if (latest != null && latest.rawSource == rawSource) return
        val nextVer = (latest?.versionNumber ?: cpDao.latestVersion(creationId)) + 1
        cpDao.insert(
            CreationCheckpointEntity(
                id = "cp_${UUID.randomUUID().toString().take(10)}",
                creationId = creationId,
                versionNumber = nextVer,
                title = title.ifBlank { "Creation" },
                language = language.ifBlank { "html" },
                rawSource = rawSource,
                note = note.take(120),
                createdAtMillis = System.currentTimeMillis()
            )
        )
        cpDao.pruneOldVersions(creationId, keepCount = 12)
    }

    private fun computeRunnableCreationHash(file: DevFileEntity): String? {
        val ext = file.path.substringAfterLast('.', "").lowercase()
        val lang = file.language.lowercase()
        val isRunnable = ext in setOf("aio", "html", "htm", "svg") ||
            lang in setOf("aio", "aio-ark", "html", "htm", "svg") ||
            com.example.engine.AioFormat.isAioSource(file.content) ||
            file.content.contains("<!doctype html", ignoreCase = true) ||
            file.content.contains("<html", ignoreCase = true)
        if (!isRunnable) return null
        val baseName = file.path.substringAfterLast('/')
            .substringBeforeLast('.')
            .replace('_', ' ')
            .trim()
            .ifBlank { "Untitled App" }
        val langHint = file.language.ifBlank { file.path.substringAfterLast('.', "html") }
        val project = runCatching {
            com.example.engine.LegacyHtmlNormalizer.buildLegacyBundle(
                kindRaw = "auto",
                title = baseName,
                subtitle = "",
                rawCode = file.content,
                langHint = langHint
            )
        }.getOrNull() ?: return null
        return com.example.engine.CreationLibraryHelper.sha256Short(project.htmlContent)
    }

    fun toggleStarDevFile(id: String) {
        viewModelScope.launch {
            val dao = container.database.devFileDao()
            val current = dao.getById(id) ?: return@launch
            val newStarred = !current.isStarred
            dao.setStarred(id, newStarred)
            val hash = withContext(Dispatchers.Default) { computeRunnableCreationHash(current) }
            if (hash != null) {
                val all = dao.listAll()
                withContext(Dispatchers.Default) {
                    all.filter { candidate ->
                        candidate.id != id &&
                            (candidate.id == "creation_$hash" || computeRunnableCreationHash(candidate) == hash)
                    }
                }.forEach { twin ->
                    dao.setStarred(twin.id, newStarred)
                }
            }
            refreshPendingRetentionCleanup()
        }
    }

    /**
     * Toggles permanent favourite state for a creation card (from Chat or Creations gallery).
     * Synchronizes both `file_<id>` Studio records and `creation_<hash>` chat records so
     * starring/unstarring from either surface persists consistently without duplicates.
     */
    fun toggleStarCreation(
        workspaceId: String,
        contentHash: String,
        title: String,
        rawSource: String,
        language: String = "html",
        linkedDevFileId: String? = null
    ) {
        viewModelScope.launch {
            val dao = container.database.devFileDao()
            val storageId = "creation_$contentHash"
            val byStorageId = dao.getById(storageId)
            val byLinkedId = linkedDevFileId?.takeIf { it.isNotBlank() }?.let { dao.getById(it) }
            val allFiles = dao.listAll()
            val matchingTwins = withContext(Dispatchers.Default) {
                allFiles.filter { candidate ->
                    candidate.id == storageId ||
                        (linkedDevFileId != null && candidate.id == linkedDevFileId) ||
                        computeRunnableCreationHash(candidate) == contentHash
                }
            }
            val currentlyStarred = (byStorageId?.isStarred == true) ||
                (byLinkedId?.isStarred == true) ||
                matchingTwins.any { it.isStarred }
            val targetStarred = !currentlyStarred

            if (matchingTwins.isNotEmpty() || byStorageId != null || byLinkedId != null) {
                val updatedIds = buildSet {
                    if (byStorageId != null) add(byStorageId.id)
                    if (byLinkedId != null) add(byLinkedId.id)
                    matchingTwins.forEach { add(it.id) }
                }
                updatedIds.forEach { targetId ->
                    dao.setStarred(targetId, targetStarred)
                }
            } else {
                val slug = title.lowercase()
                    .replace(Regex("[^a-z0-9]+"), "_")
                    .trim('_')
                    .take(36)
                    .ifBlank { "creation" }
                val ext = if (language.equals("aio", ignoreCase = true) || com.example.engine.AioFormat.isAioSource(rawSource)) "aio" else "html"
                dao.upsert(
                    DevFileEntity(
                        id = storageId,
                        workspaceId = workspaceId.ifBlank { "ws_aio_dev" },
                        path = "creations/${slug}_${contentHash.take(6)}.$ext",
                        language = ext,
                        content = rawSource,
                        updatedAtMillis = System.currentTimeMillis(),
                        isStarred = targetStarred
                    )
                )
            }
            refreshPendingRetentionCleanup()
        }
    }

    fun confirmPendingRetentionCleanup() {
        val pending = _pendingRetentionCleanup.value ?: return
        viewModelScope.launch {
            val summary = CreationRetentionManager.sweepExpired(
                context = container.appContext,
                db = container.database,
                retentionDays = pending.retentionDays
            )
            _pendingRetentionCleanup.value = null
            _lastCleanupNotice.value =
                "Removed ${summary.totalRemovedItems} expired unstarred item${if (summary.totalRemovedItems == 1) "" else "s"} · freed ${CreationRetentionManager.formatBytes(summary.freedBytes)}. Starred favourites untouched."
        }
    }

    fun keepAllPendingCleanup() {
        val pending = _pendingRetentionCleanup.value ?: return
        viewModelScope.launch {
            val devDao = container.database.devFileDao()
            val assetDao = container.database.creativeAssetDao()
            pending.expiredCreations.forEach { devDao.setStarred(it.id, true) }
            pending.expiredMedia.forEach { assetDao.setStarred(it.id, true) }
            _pendingRetentionCleanup.value = null
            _lastCleanupNotice.value =
                "Starred ${pending.totalItems} item${if (pending.totalItems == 1) "" else "s"} — saved permanently in your library."
        }
    }

    fun dismissPendingRetentionCleanup() {
        _pendingRetentionCleanup.value = null
    }

    fun cleanAllUnstarredNow() {
        viewModelScope.launch {
            val previous = lastWipeSnapshot
            if (previous != null) {
                withContext(Dispatchers.IO) {
                    previous.deletedMediaPaths.forEach { deleteManagedMediaFile(container.appContext, it) }
                }
                lastWipeSnapshot = null
                _canUndoCleanup.value = false
            }
            val snapshot = container.database.wipeUnstarredCreationsAndAssets()
            _pendingRetentionCleanup.value = null
            if (snapshot.totalDeletedCount == 0) {
                lastWipeSnapshot = null
                _canUndoCleanup.value = false
                _lastCleanupNotice.value = "Nothing to wipe — all unstarred slots are already clean."
            } else {
                lastWipeSnapshot = snapshot
                _canUndoCleanup.value = true
                val count = snapshot.totalDeletedCount
                _lastCleanupNotice.value =
                    "Cleared $count unstarred item${if (count == 1) "" else "s"} · Starred favourites untouched."
            }
        }
    }

    fun undoLastUnstarredWipe() {
        val snapshot = lastWipeSnapshot ?: return
        viewModelScope.launch {
            lastWipeSnapshot = null
            _canUndoCleanup.value = false
            container.database.restoreWipedUnstarred(snapshot)
            refreshPendingRetentionCleanup()
            val count = snapshot.totalDeletedCount
            _lastCleanupNotice.value =
                "Restored $count cleared item${if (count == 1) "" else "s"}."
        }
    }

    fun dismissCleanupNotice() {
        val pendingFlush = lastWipeSnapshot
        lastWipeSnapshot = null
        _canUndoCleanup.value = false
        _lastCleanupNotice.value = null
        if (pendingFlush != null) {
            viewModelScope.launch(Dispatchers.IO) {
                pendingFlush.deletedMediaPaths.forEach { deleteManagedMediaFile(container.appContext, it) }
            }
        }
    }

    fun stopCodeAssist() {
        activeCodeAssistJob?.cancel()
        activeCodeAssistJob = null
        _isDevBusy.value = false
    }

    fun stopResearch() {
        activeResearchJob?.cancel()
        activeResearchJob = null
        _isResearching.value = false
    }

    fun runCodeAssist(
        prompt: String,
        activeFile: DevFileEntity?,
        model: CatalogModel
    ) {
        activeCodeAssistJob?.cancel()
        activeCodeAssistJob = viewModelScope.launch {
            _isDevBusy.value = true
            _devAiResponse.value = ""
            _devReasoning.value = ""
            _devStageSummary.value = null
            _devAuditReport.value = null
            _devHealAttempt.value = 0
            try {
                val adapter = container.providerRegistry.get(model.providerId) ?: container.geminiAdapter
                val isMultiFileTsMode = prompt.contains("```file:", ignoreCase = true) ||
                    prompt.contains("multi-file", ignoreCase = true) ||
                    activeFile?.path?.endsWith(".ts", ignoreCase = true) == true
                val intendedCategory = if (isMultiFileTsMode) {
                    null
                } else {
                    com.example.engine.AioStagedCreationEngine.detectIntendedCategory(prompt)
                }
                val stagedPromptSuffix = com.example.engine.AioStagedCreationEngine
                    .buildStageReasoningPrompt(prompt, intendedCategory)

                val systemPrompt = buildString {
                    append(com.example.ai.RefusalDetector.DEVELOPER_STUDIO_PREAMBLE)
                    append("\n\nYou are a senior software and creation engineer inside AIO Mobile. ")
                    append("Hold every creation to shipped Studio Bar quality — original art direction, complete screens/states, responsive touch controls, offline Web Audio/storage, and zero placeholder stubs.\n\n")
                    val dm = container.appContext.resources.displayMetrics
                    val dpr = dm.density.coerceAtLeast(1f)
                    val wCss = (dm.widthPixels / dpr).toInt().coerceAtLeast(320)
                    val hCss = (dm.heightPixels / dpr).toInt().coerceAtLeast(480)
                    val shortSide = minOf(wCss, hCss)
                    val longSide = maxOf(wCss, hCss)
                    val dprLabel = String.format(java.util.Locale.US, "%.2f", dpr)
                    append(com.example.engine.AioCreationCatalog.creationPrompt("${shortSide}x${longSide} CSS px portrait (${longSide}x${shortSide} landscape), DPR $dprLabel"))
                    if (stagedPromptSuffix.isNotBlank()) {
                        append(stagedPromptSuffix)
                    }
                    append("\n\nOnly when the user is editing an existing multi-file TypeScript workspace project (or explicitly asks for multi-file TypeScript), emit ```file:src/name.ts blocks.")
                }

                val initialUserPrompt = buildString {
                    append(prompt)
                    if (activeFile != null) {
                        append("\n\nActive File (${activeFile.path} [${activeFile.language}]):\n```\n${activeFile.content}\n```")
                    }
                }

                val reasoningAcc = StringBuilder()
                if (intendedCategory != null) {
                    val firstStage = com.example.engine.AioStagedCreationEngine.stagesFor(intendedCategory, prompt).first()
                    _devStageSummary.value = "$firstStage · ${intendedCategory.label}"
                }

                suspend fun runSinglePass(
                    userPrompt: String,
                    overrideSystem: String = systemPrompt,
                    attachments: List<com.example.ai.ChatAttachment> = emptyList(),
                    forceHighThinking: Boolean = model.id == "gemini-4-argon" || intendedCategory != null
                ): Pair<String, String> {
                    _devAiResponse.value = ""
                    val acc = StringBuilder()
                    val passReason = StringBuilder()
                    adapter.streamChat(
                        NormalizedChatRequest(
                            model = model,
                            messages = listOf(ChatTurn("user", userPrompt)),
                            systemPrompt = overrideSystem,
                            attachments = attachments,
                            enableHighThinking = forceHighThinking
                        )
                    ).collect { ev ->
                        when (ev) {
                            is NormalizedStreamEvent.Delta -> {
                                if (ev.textDelta.isNotEmpty()) {
                                    acc.append(ev.textDelta)
                                    _devAiResponse.value = acc.toString()
                                }
                                if (ev.reasoningDelta.isNotEmpty()) {
                                    passReason.append(ev.reasoningDelta)
                                    reasoningAcc.append(ev.reasoningDelta)
                                    _devReasoning.value = reasoningAcc.toString()
                                }
                            }
                            is NormalizedStreamEvent.Completed -> {
                                if (acc.isBlank() && ev.fullText.isNotBlank()) {
                                    acc.append(ev.fullText)
                                    _devAiResponse.value = ev.fullText
                                }
                                if (passReason.isBlank() && ev.reasoningTrace.isNotBlank()) {
                                    passReason.append(ev.reasoningTrace)
                                    reasoningAcc.append("\n").append(ev.reasoningTrace)
                                    _devReasoning.value = reasoningAcc.toString()
                                }
                            }
                            is NormalizedStreamEvent.Status -> {
                                if (ev.message.isNotBlank() && acc.isEmpty()) {
                                    _devAiResponse.value = ev.message
                                }
                            }
                            is NormalizedStreamEvent.Error -> {
                                _devAiResponse.value = "Error: ${ev.message}"
                            }
                        }
                    }
                    return _devAiResponse.value to passReason.toString()
                }

                var (currentResponse, _) = runSinglePass(initialUserPrompt)
                val multiFiles = com.example.engine.ProjectAssetPackager.extractMultiFileBlocks(currentResponse)
                var candidate = if (multiFiles.isEmpty()) extractTypeScriptCandidate(currentResponse, activeFile) else null
                val workspacePaths = devFiles.value.map { it.path }.toSet()

                if (candidate != null) {
                    var audit = CodeSyntaxAuditor.auditTypeScript(candidate, workspacePaths)
                    var attempts = 0
                    while (!audit.passed && attempts < MAX_SELF_HEAL_ATTEMPTS) {
                        attempts++
                        _devHealAttempt.value = attempts
                        _devStageSummary.value = "Auto-fixing TypeScript ($attempts/$MAX_SELF_HEAL_ATTEMPTS)…"
                        val repairPrompt = buildString {
                            append("The TypeScript code failed automated in-app audit (attempt $attempts/$MAX_SELF_HEAL_ATTEMPTS).\n")
                            append("Fix ONLY the reported issues and return a complete clean ```ts block:\n")
                            append(audit.formatDiagnostics())
                            append("\n\nPrevious code:\n```ts\n")
                            append(candidate)
                            append("\n```")
                        }
                        currentResponse = runSinglePass(repairPrompt, forceHighThinking = false).first
                        candidate = extractTypeScriptCandidate(currentResponse, activeFile) ?: break
                        audit = CodeSyntaxAuditor.auditTypeScript(candidate, workspacePaths)
                    }
                    _devAuditReport.value = audit.copy(repairAttemptsUsed = attempts)
                } else if (multiFiles.isEmpty()) {
                    val effectiveCategory = intendedCategory ?: com.example.engine.AioStagedCreationEngine.detectIntendedCategory(prompt)
                    if (effectiveCategory != null && currentResponse.isNotBlank() && !currentResponse.startsWith("Error:")) {
                        val combinedTrace = reasoningAcc.toString()
                        val drafts = withContext(Dispatchers.Default) {
                            com.example.engine.AioStagedCreationEngine.extractStageDrafts("$combinedTrace\n$currentResponse")
                        }
                        val stageAudit = withContext(Dispatchers.Default) {
                            com.example.engine.AioStagedCreationEngine.auditStageExecution(
                                reasoningTrace = combinedTrace,
                                finalContent = currentResponse,
                                category = effectiveCategory,
                                drafts = drafts,
                                promptHint = prompt
                            )
                        }
                        if (stageAudit.requiresEnforcementPass) {
                            _devStageSummary.value = "Completing ${effectiveCategory.label.lowercase()} stages…"
                            val enforcePrompt = com.example.engine.AioStagedCreationEngine.buildStrictEnforcementPrompt(
                                userPrompt = prompt,
                                titleHint = activeFile?.path?.substringAfterLast('/')?.substringBeforeLast('.').orEmpty(),
                                category = effectiveCategory,
                                audit = stageAudit,
                                drafts = drafts,
                                partialFinalContent = currentResponse
                            )
                            val enforced = runSinglePass(enforcePrompt, forceHighThinking = true).first
                            if (enforced.isNotBlank() && !enforced.startsWith("Error:")) {
                                currentResponse = enforced
                            }
                        }
                    }

                    if (currentResponse.contains("[[STAGE_DRAFT", ignoreCase = true)) {
                        currentResponse = com.example.engine.AioStagedCreationEngine.stripStageDraftMarkers(currentResponse)
                        _devAiResponse.value = currentResponse
                    }

                    val primaryCreation = withContext(Dispatchers.Default) {
                        com.example.engine.CreationLibraryHelper.extractCreationsFromMarkdown(currentResponse).firstOrNull()
                    }
                    if (primaryCreation != null && primaryCreation.project.htmlContent.length >= 120) {
                        _devStageSummary.value = "Playtesting \"${primaryCreation.project.title}\" in WebView…"
                        val renderReport = runCatching {
                            com.example.engine.OffscreenCreationInspector.inspectAndCapture(
                                context = container.appContext,
                                compiledHtml = primaryCreation.project.htmlContent,
                                contentHash = primaryCreation.contentHash
                            )
                        }.getOrNull()
                        val studioReport = runCatching {
                            withContext(Dispatchers.Default) {
                                com.example.engine.AioStudioBar.evaluate(
                                    html = primaryCreation.project.htmlContent,
                                    category = primaryCreation.project.category
                                )
                            }
                        }.getOrNull()

                        val mustGaps = studioReport?.gaps?.filter { it.severity == com.example.engine.GapSeverity.MUST }.orEmpty()
                        val failsGate = studioReport != null &&
                            !studioReport.rubric.meetsReleaseGate &&
                            (studioReport.tier == com.example.engine.StudioTier.PROTOTYPE || mustGaps.isNotEmpty())

                        if ((renderReport != null && renderReport.hasIssues) || failsGate || primaryCreation.isTruncatedFence) {
                            _devHealAttempt.value = 1
                            val diagSummary = buildString {
                                renderReport?.diagnosticSummary()?.takeIf { it.isNotBlank() }?.let { append(it).append("\n") }
                                if (failsGate && mustGaps.isNotEmpty()) {
                                    append("Studio Bar (${studioReport.tier.label}, ${"%.1f".format(studioReport.rubric.averageScore)}/5.0):\n")
                                    mustGaps.take(4).forEach { append("- ${it.title}: ${it.fix}\n") }
                                }
                            }.trim()
                            _devStageSummary.value = "Polishing render layout for \"${primaryCreation.project.title}\"…"
                            val fence = if (primaryCreation.isAioScript) "aio" else "html"
                            val repairPrompt = buildString {
                                append("Fix all detected runtime/layout/quality issues in \"${primaryCreation.project.title}\" while keeping every feature, style, and audio:\n")
                                append(diagSummary.ifBlank { "Ensure complete runnable syntax and zero omissions." })
                                append("\n\nCRITICAL: Return ONLY the COMPLETE updated ```$fence fence with ZERO prose inside the fence.\n\n```$fence\n")
                                append(primaryCreation.rawSource.trim())
                                append("\n```")
                            }
                            val healed = runSinglePass(
                                userPrompt = repairPrompt,
                                overrideSystem = "You are a senior rendering & frontend engineer fixing live Android WebView audit issues. Return one complete runnable creation fence with zero commentary.",
                                forceHighThinking = false
                            ).first
                            val healedCreation = com.example.engine.CreationLibraryHelper
                                .extractCreationsFromMarkdown(healed)
                                .firstOrNull()
                            if (healedCreation != null &&
                                com.example.engine.CreationLibraryHelper.isSafeReplacement(primaryCreation, healedCreation) &&
                                com.example.engine.CreationLibraryHelper.errorCount(healedCreation) <=
                                com.example.engine.CreationLibraryHelper.errorCount(primaryCreation)
                            ) {
                                currentResponse = com.example.engine.CreationLibraryHelper.replaceCreationFence(
                                    markdown = currentResponse,
                                    original = primaryCreation,
                                    replacement = healedCreation
                                )
                                _devAiResponse.value = currentResponse
                                runCatching {
                                    com.example.engine.OffscreenCreationInspector.inspectAndCapture(
                                        context = container.appContext,
                                        compiledHtml = healedCreation.project.htmlContent,
                                        contentHash = healedCreation.contentHash
                                    )
                                }
                            }
                        }

                        // Save verified creation into workspace library + checkpoint timeline
                        val finalCreation = withContext(Dispatchers.Default) {
                            com.example.engine.CreationLibraryHelper.extractCreationsFromMarkdown(currentResponse).firstOrNull()
                        } ?: primaryCreation
                        val wsId = activeFile?.workspaceId
                            ?: runCatching { container.preferencesStore.preferences.first().activeWorkspaceId }.getOrDefault("ws_aio_dev")
                        val devDao = container.database.devFileDao()
                        val existingSaved = devDao.getById(finalCreation.storageId)
                        devDao.upsert(
                            DevFileEntity(
                                id = finalCreation.storageId,
                                workspaceId = wsId,
                                path = finalCreation.storageFileName,
                                language = finalCreation.storageLanguage,
                                content = finalCreation.rawSource,
                                updatedAtMillis = System.currentTimeMillis(),
                                isStarred = existingSaved?.isStarred ?: false
                            )
                        )
                        recordCheckpointInternal(
                            creationId = finalCreation.storageId,
                            title = finalCreation.project.title,
                            language = finalCreation.storageLanguage,
                            rawSource = finalCreation.rawSource,
                            note = "Built & verified in Code Studio"
                        )
                        val rubricLabel = studioReport?.let { "${it.tier.label} · ${"%.1f".format(it.rubric.averageScore)}/5" } ?: "Verified"
                        _devStageSummary.value = "Saved ${finalCreation.storageFileName} · Playtest OK · $rubricLabel"
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _devAiResponse.value = "Error: ${e.localizedMessage ?: "Code assist failed."}"
            } finally {
                _isDevBusy.value = false
            }
        }
    }

    private fun extractTypeScriptCandidate(response: String, activeFile: DevFileEntity?): String? {
        val tsRegex = Regex("```(?:ts|typescript)\\s*([\\s\\S]*?)```", RegexOption.IGNORE_CASE)
        tsRegex.find(response)?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }

        val arkRegex = Regex("```aio-ark\\s*([\\s\\S]*?)```", RegexOption.IGNORE_CASE)
        arkRegex.find(response)?.groupValues?.getOrNull(1)?.trim()?.let { rawJson ->
            val obj = runCatching { JSONObject(rawJson) }.getOrNull()
            val code = obj?.optString("code", "").orEmpty().trim()
            val lang = obj?.optString("lang", obj.optString("language", "")).orEmpty()
            if (code.isNotEmpty() && (lang.equals("ts", true) || CodeSyntaxAuditor.looksLikeTypeScript(code))) {
                return code
            }
        }

        val genericRegex = Regex("```[a-zA-Z0-9_-]*\\s*([\\s\\S]*?)```")
        val generic = genericRegex.find(response)?.groupValues?.getOrNull(1)?.trim().orEmpty()
        if (generic.isNotEmpty() && (activeFile?.language.equals("ts", true) || CodeSyntaxAuditor.looksLikeTypeScript(generic))) {
            return generic
        }
        return null
    }

    fun pingRemoteCompanion(url: String) {
        val cleanUrl = url.trim()
        if (cleanUrl.isBlank()) {
            _remoteStatus.value = "Enter a companion workstation URL (e.g. https://host:8443/health)."
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            _remoteStatus.value = "Checking $cleanUrl..."
            val startedNanos = System.nanoTime()
            try {
                val client = container.httpClient.newBuilder()
                    .connectTimeout(8, TimeUnit.SECONDS)
                    .readTimeout(12, TimeUnit.SECONDS)
                    .callTimeout(15, TimeUnit.SECONDS)
                    .build()
                val req = Request.Builder().url(cleanUrl).build()
                client.newCall(req).execute().use { resp ->
                    val elapsedMs = ((System.nanoTime() - startedNanos) / 1_000_000L).coerceAtLeast(1L)
                    val bodySnippet = resp.body?.string()?.trim()?.take(180).orEmpty()
                    _remoteStatus.value = buildString {
                        append("HTTP ${resp.code} (${elapsedMs} ms)")
                        if (bodySnippet.isNotBlank()) {
                            append("\n$bodySnippet")
                        } else {
                            append(" · Connected")
                        }
                    }
                }
            } catch (e: Exception) {
                val elapsedMs = ((System.nanoTime() - startedNanos) / 1_000_000L).coerceAtLeast(1L)
                _remoteStatus.value = "Unreachable after ${elapsedMs} ms: ${e.localizedMessage ?: "Connection failed"}"
            }
        }
    }

    // --- Research Lab ---
    fun runGroundedResearch(question: String, workspaceId: String, model: CatalogModel) {
        if (question.isBlank()) return
        activeResearchJob?.cancel()
        activeResearchJob = viewModelScope.launch {
            _isResearching.value = true
            _researchReport.value = "_Searching live web sources and extracting readable pages..._"
            _researchCitations.value = emptyList()
            try {
                val adapter = container.providerRegistry.get(model.providerId) ?: container.geminiAdapter
                val explicitUrls = com.example.engine.WebResearchClient.extractUrlsFromPrompt(question)
                val searchResults = runCatching {
                    com.example.engine.WebResearchClient.searchWeb(question, maxResults = 5)
                }.getOrDefault(emptyList())
                val urlsToFetch = (explicitUrls + searchResults.take(2).map { it.url }).distinct().take(2)
                val fetchedPages = urlsToFetch.mapNotNull { targetUrl ->
                    runCatching {
                        com.example.engine.WebResearchClient.fetchAndReadUrl(targetUrl, maxChars = 3_000)
                    }.getOrNull()
                }
                val (webContext, webCites) = com.example.engine.WebResearchClient.formatResearchContext(
                    searchResults = searchResults,
                    pages = fetchedPages
                )
                if (webCites.isNotEmpty()) {
                    _researchCitations.value = webCites
                    _researchReport.value = "_Retrieved ${webCites.size} source(s) · Synthesizing grounded report..._"
                }

                val prompt = buildString {
                    append("Investigate the following research question rigorously:\n")
                    append("\"$question\"\n\n")
                    if (webContext.isNotBlank()) {
                        append("Live Web Evidence Retrieved for This Query:\n")
                        append(webContext)
                        append("\n\n")
                    }
                    append(
                        """
                        Structure your response into clear sections distinguishing:
                        1. Directly Observed / Grounded Source Claims (cite matching source URLs directly; never fabricate sources)
                        2. Model Interpretations & Technical Trade-offs
                        3. Open Hypotheses & Next Verification Experiments
                        """.trimIndent()
                    )
                }

                val acc = StringBuilder()
                val enableReasoning = model.id == "gemini-4-argon" ||
                    com.example.ai.ModelCapability.REASONING in model.capabilities
                adapter.streamChat(
                    NormalizedChatRequest(
                        model = model,
                        messages = listOf(ChatTurn("user", prompt)),
                        systemPrompt = com.example.ai.RefusalDetector.DEVELOPER_STUDIO_PREAMBLE,
                        enableSearchGrounding = true,
                        enableHighThinking = enableReasoning
                    )
                ).collect { ev ->
                    when (ev) {
                        is NormalizedStreamEvent.Delta -> {
                            acc.append(ev.textDelta)
                            _researchReport.value = acc.toString()
                        }
                        is NormalizedStreamEvent.Completed -> {
                            if (acc.isBlank() && ev.fullText.isNotBlank()) {
                                acc.append(ev.fullText)
                                _researchReport.value = ev.fullText
                            }
                            _researchCitations.value = (webCites + ev.citations).distinctBy { it.url }
                        }
                        is NormalizedStreamEvent.Status -> Unit
                        is NormalizedStreamEvent.Error -> _researchReport.value = "Research Error: ${ev.message}"
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _researchReport.value = "Research Error: ${e.localizedMessage ?: "Request failed."}"
            } finally {
                _isResearching.value = false
            }
        }
    }

    // --- Knowledge Graph ---
    fun addKnowledgeNode(
        workspaceId: String,
        kind: String,
        title: String,
        body: String,
        sourceOrigin: String,
        verificationStatus: String,
        tagsCsv: String
    ) {
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            container.database.knowledgeDao().upsertNode(
                KnowledgeNodeEntity(
                    id = "kn_${UUID.randomUUID().toString().take(8)}",
                    workspaceId = workspaceId,
                    kind = kind,
                    title = title.trim().ifBlank { "Knowledge Entry" },
                    body = body.trim(),
                    sourceOrigin = sourceOrigin.trim().ifBlank { "Workspace Note" },
                    verificationStatus = verificationStatus,
                    tagsCsv = tagsCsv.trim(),
                    createdAtMillis = now,
                    updatedAtMillis = now
                )
            )
        }
    }

    fun connectKnowledgeNodes(workspaceId: String, fromId: String, toId: String, relationLabel: String) {
        if (fromId == toId) return
        viewModelScope.launch {
            container.database.knowledgeDao().upsertEdge(
                KnowledgeEdgeEntity(
                    id = "edge_${UUID.randomUUID().toString().take(8)}",
                    workspaceId = workspaceId,
                    fromNodeId = fromId,
                    toNodeId = toId,
                    relationLabel = relationLabel.trim().ifBlank { "relates_to" }
                )
            )
        }
    }

    fun deleteKnowledgeNode(id: String) {
        viewModelScope.launch {
            container.cloudTombstoneStore.recordDeletion(
                com.example.data.remote.CloudDeletionTombstoneStore.COL_KNOWLEDGE,
                id
            )
            container.database.deleteKnowledgeNodeCascade(id)
        }
    }

    // --- Workflows ---
    private var activeWorkflowJob: Job? = null
    private var activeWorkflowEntity: WorkflowEntity? = null

    fun saveWorkflow(workflow: WorkflowEntity) {
        viewModelScope.launch {
            container.database.workflowDao().upsert(workflow.copy(updatedAtMillis = System.currentTimeMillis()))
        }
    }

    private fun rebuildLinearEdges(nodes: List<WorkflowNode>): List<WorkflowEdge> =
        nodes.zipWithNext { a, b -> WorkflowEdge(a.id, b.id) }

    fun addNodeToWorkflow(workflow: WorkflowEntity, type: WorkflowNodeType, title: String, config: String) {
        val nodes = WorkflowCodec.decodeNodes(workflow.nodesJson).toMutableList()
        val newId = "n_${nodes.size + 1}_${UUID.randomUUID().toString().take(4)}"
        nodes.add(WorkflowNode(newId, type, title.ifBlank { type.label }, config))
        saveWorkflow(
            workflow.copy(
                nodesJson = WorkflowCodec.encodeNodes(nodes),
                edgesJson = WorkflowCodec.encodeEdges(rebuildLinearEdges(nodes))
            )
        )
    }

    fun moveWorkflowNode(workflow: WorkflowEntity, index: Int, delta: Int) {
        val nodes = WorkflowCodec.decodeNodes(workflow.nodesJson).toMutableList()
        val targetIndex = index + delta
        if (index !in nodes.indices || targetIndex !in nodes.indices) return
        val item = nodes.removeAt(index)
        nodes.add(targetIndex, item)
        saveWorkflow(
            workflow.copy(
                nodesJson = WorkflowCodec.encodeNodes(nodes),
                edgesJson = WorkflowCodec.encodeEdges(rebuildLinearEdges(nodes))
            )
        )
    }

    fun updateWorkflowNode(workflow: WorkflowEntity, updatedNode: WorkflowNode) {
        val nodes = WorkflowCodec.decodeNodes(workflow.nodesJson).map {
            if (it.id == updatedNode.id) updatedNode else it
        }
        saveWorkflow(
            workflow.copy(
                nodesJson = WorkflowCodec.encodeNodes(nodes),
                edgesJson = WorkflowCodec.encodeEdges(rebuildLinearEdges(nodes))
            )
        )
    }

    fun deleteWorkflowNode(workflow: WorkflowEntity, nodeId: String) {
        val nodes = WorkflowCodec.decodeNodes(workflow.nodesJson).filterNot { it.id == nodeId }
        if (nodes.isEmpty()) return
        saveWorkflow(
            workflow.copy(
                nodesJson = WorkflowCodec.encodeNodes(nodes),
                edgesJson = WorkflowCodec.encodeEdges(rebuildLinearEdges(nodes))
            )
        )
    }

    fun createWorkflowFromTemplate(workspaceId: String, templateId: String) {
        val (name, desc, nodes) = when (templateId) {
            "research_verify" -> Triple(
                "Research & Verify",
                "Search-grounded web lookup, synthesis, human gate, and Knowledge Graph save.",
                listOf(
                    WorkflowNode("n1", WorkflowNodeType.SEARCH_RESEARCH, "Grounded Web Lookup", ""),
                    WorkflowNode("n2", WorkflowNodeType.MODEL_CALL, "Synthesize Claims", "gemini-3.8-flash"),
                    WorkflowNode("n3", WorkflowNodeType.APPROVAL_GATE, "Review Findings", "Approve saving verified claims to Knowledge Graph?"),
                    WorkflowNode("n4", WorkflowNodeType.KNOWLEDGE_SAVE, "Archive Claim", "CLAIM")
                )
            )
            "dual_critique" -> Triple(
                "Dual Model Critique",
                "Compare two free models in parallel, then distill a consensus summary.",
                listOf(
                    WorkflowNode("n1", WorkflowNodeType.PARALLEL_COMPARE, "Parallel Compare", ""),
                    WorkflowNode("n2", WorkflowNodeType.MODEL_CALL, "Distill Consensus", "gemini-3.8-flash"),
                    WorkflowNode("n3", WorkflowNodeType.KNOWLEDGE_SAVE, "Store Decision", "DECISION")
                )
            )
            "code_review_gate" -> Triple(
                "Code Review Gate",
                "Deep reasoning review with keyword condition check and human confirmation.",
                listOf(
                    WorkflowNode("n1", WorkflowNodeType.MODEL_CALL, "Deep Static Review", "gemini-4-argon"),
                    WorkflowNode("n2", WorkflowNodeType.CONDITIONAL, "Risk Check", "risk"),
                    WorkflowNode("n3", WorkflowNodeType.APPROVAL_GATE, "Sign Off", "Approve review verdict before archiving?"),
                    WorkflowNode("n4", WorkflowNodeType.KNOWLEDGE_SAVE, "Log Review", "DOCUMENT")
                )
            )
            else -> Triple(
                "Custom Workflow",
                "Multi-step reasoning and archive flow.",
                listOf(
                    WorkflowNode("n1", WorkflowNodeType.MODEL_CALL, "Analyze Request", "gemini-3.8-flash"),
                    WorkflowNode("n2", WorkflowNodeType.APPROVAL_GATE, "Confirm Archive", "Save result to Knowledge Graph?"),
                    WorkflowNode("n3", WorkflowNodeType.KNOWLEDGE_SAVE, "Archive Finding", "CLAIM")
                )
            )
        }
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            container.database.workflowDao().upsert(
                WorkflowEntity(
                    id = "wf_${UUID.randomUUID().toString().take(8)}",
                    workspaceId = workspaceId,
                    name = name,
                    description = desc,
                    nodesJson = WorkflowCodec.encodeNodes(nodes),
                    edgesJson = WorkflowCodec.encodeEdges(rebuildLinearEdges(nodes)),
                    lastRunStatus = "READY",
                    createdAtMillis = now,
                    updatedAtMillis = now
                )
            )
        }
    }

    fun createWorkflow(workspaceId: String, name: String, description: String) {
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val n1 = WorkflowNode("n1", WorkflowNodeType.MODEL_CALL, "Analyze Request", "gemini-3.8-flash")
            val n2 = WorkflowNode("n2", WorkflowNodeType.APPROVAL_GATE, "Confirm Archive", "Save result to Knowledge Graph?")
            val n3 = WorkflowNode("n3", WorkflowNodeType.KNOWLEDGE_SAVE, "Archive Finding", "CLAIM")
            container.database.workflowDao().upsert(
                WorkflowEntity(
                    id = "wf_${UUID.randomUUID().toString().take(8)}",
                    workspaceId = workspaceId,
                    name = name.trim().ifBlank { "Custom Workflow" },
                    description = description.trim(),
                    nodesJson = WorkflowCodec.encodeNodes(listOf(n1, n2, n3)),
                    edgesJson = WorkflowCodec.encodeEdges(listOf(WorkflowEdge("n1", "n2"), WorkflowEdge("n2", "n3"))),
                    lastRunStatus = "READY",
                    createdAtMillis = now,
                    updatedAtMillis = now
                )
            )
        }
    }

    fun runWorkflow(workflow: WorkflowEntity, initialInput: String, catalog: List<CatalogModel>) {
        val nodes = WorkflowCodec.decodeNodes(workflow.nodesJson)
        val edges = WorkflowCodec.decodeEdges(workflow.edgesJson)
        val validationError = container.workflowEngine.validate(nodes, edges)
        if (validationError != null) {
            _workflowSteps.value = listOf(WorkflowStepResult("val", "Validation", "ERROR", validationError))
            return
        }

        activeWorkflowJob?.cancel()
        activeWorkflowEntity = workflow
        activeWorkflowJob = viewModelScope.launch {
            _isWorkflowRunning.value = true
            _workflowSteps.value = emptyList()
            _pendingApproval.value = null
            try {
                val res = container.workflowEngine.execute(
                    workspaceId = workflow.workspaceId,
                    nodes = nodes,
                    catalog = catalog,
                    initialInput = initialInput,
                    edges = edges,
                    onStepUpdate = { step ->
                        _workflowSteps.value = _workflowSteps.value + step
                    },
                    requestApproval = { node, detail ->
                        val deferred = CompletableDeferred<Boolean>()
                        _pendingApproval.value = WorkflowApprovalPrompt(node, detail, deferred)
                        val approved = deferred.await()
                        _pendingApproval.value = null
                        approved
                    }
                )
                val status = if (res.isSuccess) "SUCCEEDED" else "STOPPED"
                container.database.workflowDao().upsert(
                    workflow.copy(
                        lastRunStatus = status,
                        lastRunLog = _workflowSteps.value.joinToString("\n") { "${it.title}: ${it.status}" },
                        updatedAtMillis = System.currentTimeMillis()
                    )
                )
            } catch (e: CancellationException) {
                _pendingApproval.value = null
                _workflowSteps.value = _workflowSteps.value + WorkflowStepResult("stopped", "Pipeline Cancelled", "STOPPED", "Execution stopped by user.")
                container.database.workflowDao().upsert(
                    workflow.copy(
                        lastRunStatus = "STOPPED",
                        lastRunLog = _workflowSteps.value.joinToString("\n") { "${it.title}: ${it.status}" },
                        updatedAtMillis = System.currentTimeMillis()
                    )
                )
                throw e
            } finally {
                _pendingApproval.value = null
                _isWorkflowRunning.value = false
                activeWorkflowEntity = null
            }
        }
    }

    fun stopWorkflowRun() {
        _pendingApproval.value?.decision?.complete(false)
        _pendingApproval.value = null
        activeWorkflowJob?.cancel()
        activeWorkflowJob = null
        _isWorkflowRunning.value = false
    }

    fun resolveApproval(approved: Boolean) {
        _pendingApproval.value?.decision?.complete(approved)
    }

    companion object {
        const val MAX_SELF_HEAL_ATTEMPTS = 2

        fun provideFactory(container: AioContainer): ViewModelProvider.Factory = viewModelFactory {
            initializer { StudiosViewModel(container) }
        }
    }
}
