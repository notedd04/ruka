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
import com.example.data.local.DevFileEntity
import com.example.data.local.deleteKnowledgeNodeCascade
import com.example.data.local.KnowledgeEdgeEntity
import com.example.data.local.KnowledgeNodeEntity
import com.example.data.local.MessageEntity
import com.example.data.local.WorkflowEntity
import com.example.engine.ArkAuditEngine
import com.example.engine.ArkAuditReport
import com.example.engine.BundledFileSpec
import com.example.engine.ArkSdkCatalog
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
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Backfills creations authored in older chats into the unified Creations gallery
    val creationCandidateMessages: StateFlow<List<MessageEntity>> = container.database.messageDao()
        .observeCreationCandidateMessages()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val starredCreationIds: StateFlow<Set<String>> = container.database.devFileDao()
        .observeStarredIds()
        .map { it.toSet() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptySet())

    val creationCheckpoints: StateFlow<Map<String, List<CreationCheckpointEntity>>> =
        container.database.creationCheckpointDao()
            .observeRecent()
            .map { list -> list.groupBy { it.creationId } }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    private val _lastCleanupNotice = MutableStateFlow<String?>(null)
    val lastCleanupNotice: StateFlow<String?> = _lastCleanupNotice.asStateFlow()

    private val _pendingRetentionCleanup = MutableStateFlow<PendingRetentionCleanup?>(null)
    val pendingRetentionCleanup: StateFlow<PendingRetentionCleanup?> = _pendingRetentionCleanup.asStateFlow()

    private val _requestedFileId = MutableStateFlow<String?>(null)
    val requestedFileId: StateFlow<String?> = _requestedFileId.asStateFlow()

    init {
        refreshPendingRetentionCleanup()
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

    private val _devAuditReport = MutableStateFlow<ArkAuditReport?>(null)
    val devAuditReport: StateFlow<ArkAuditReport?> = _devAuditReport.asStateFlow()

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

    fun upsertDevFiles(workspaceId: String, specs: List<BundledFileSpec>) {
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
            container.database.devFileDao().deleteById(id)
            container.database.creationCheckpointDao().deleteByCreationId(id)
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

    fun toggleStarDevFile(id: String) {
        viewModelScope.launch {
            val current = container.database.devFileDao().getById(id) ?: return@launch
            container.database.devFileDao().setStarred(id, !current.isStarred)
            refreshPendingRetentionCleanup()
        }
    }

    /**
     * Toggles permanent favourite state for a creation card (from Chat or Creations gallery).
     * If not yet saved in dev_files, saves it first so the full source is permanently preserved.
     */
    fun toggleStarCreation(
        workspaceId: String,
        contentHash: String,
        title: String,
        rawSource: String,
        language: String = "html"
    ) {
        viewModelScope.launch {
            val dao = container.database.devFileDao()
            val storageId = "creation_$contentHash"
            val existing = dao.getById(storageId)
            if (existing != null) {
                dao.setStarred(storageId, !existing.isStarred)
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
                        isStarred = true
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
            val summary = CreationRetentionManager.sweepAllUnstarred(
                context = container.appContext,
                db = container.database
            )
            _pendingRetentionCleanup.value = null
            _lastCleanupNotice.value = if (summary.totalRemovedItems == 0 && summary.removedCacheFiles == 0) {
                "Nothing to wipe — all unstarred slots are already clean."
            } else {
                "Removed ${summary.totalRemovedItems} unstarred item${if (summary.totalRemovedItems == 1) "" else "s"} · freed ${CreationRetentionManager.formatBytes(summary.freedBytes)}. Starred favourites untouched."
            }
        }
    }

    fun dismissCleanupNotice() {
        _lastCleanupNotice.value = null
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
            _devAuditReport.value = null
            _devHealAttempt.value = 0
            try {
                val adapter = container.providerRegistry.get(model.providerId) ?: container.geminiAdapter
                val systemPrompt = buildString {
                    append("You are a senior software and creation engineer inside AIO Mobile. ")
                    append("Hold every creation to shipped Studio Bar quality — original art direction, complete screens/states, responsive touch controls, offline Web Audio/storage, and zero placeholder stubs.\n\n")
                    val dm = container.appContext.resources.displayMetrics
                    val dpr = dm.density.coerceAtLeast(1f)
                    val wCss = (dm.widthPixels / dpr).toInt().coerceAtLeast(320)
                    val hCss = (dm.heightPixels / dpr).toInt().coerceAtLeast(480)
                    val shortSide = minOf(wCss, hCss)
                    val longSide = maxOf(wCss, hCss)
                    val dprLabel = String.format(java.util.Locale.US, "%.2f", dpr)
                    append(com.example.engine.AioCreationCatalog.creationPrompt("${shortSide}x${longSide} CSS px portrait (${longSide}x${shortSide} landscape), DPR $dprLabel"))
                    append("\n\nOnly when the user is editing an existing multi-file TypeScript workspace project (or explicitly asks for multi-file TypeScript), emit ```file:src/name.ts blocks.")
                }

                val initialUserPrompt = buildString {
                    append(prompt)
                    if (activeFile != null) {
                        append("\n\nActive File (${activeFile.path} [${activeFile.language}]):\n```\n${activeFile.content}\n```")
                    }
                }

                suspend fun runSinglePass(userPrompt: String): String {
                    _devAiResponse.value = ""
                    val acc = StringBuilder()
                    adapter.streamChat(
                        NormalizedChatRequest(
                            model = model,
                            messages = listOf(ChatTurn("user", userPrompt)),
                            systemPrompt = systemPrompt,
                            enableHighThinking = model.id == "gemini-4-argon"
                        )
                    ).collect { ev ->
                        when (ev) {
                            is NormalizedStreamEvent.Delta -> {
                                acc.append(ev.textDelta)
                                _devAiResponse.value = acc.toString()
                            }
                            is NormalizedStreamEvent.Completed -> {
                                if (acc.isBlank()) {
                                    acc.append(ev.fullText)
                                    _devAiResponse.value = ev.fullText
                                }
                            }
                            is NormalizedStreamEvent.Error -> {
                                _devAiResponse.value = "Error: ${ev.message}"
                            }
                        }
                    }
                    return _devAiResponse.value
                }

                var currentResponse = runSinglePass(initialUserPrompt)
                var candidate = extractTypeScriptCandidate(currentResponse, activeFile)
                val workspacePaths = devFiles.value.map { it.path }.toSet()

                if (candidate != null) {
                    var audit = ArkAuditEngine.auditTypeScript(candidate, workspacePaths)
                    var attempts = 0
                    while (!audit.passed && attempts < MAX_SELF_HEAL_ATTEMPTS) {
                        attempts++
                        _devHealAttempt.value = attempts
                        val repairPrompt = buildString {
                            append("The TypeScript code failed automated in-app audit (attempt $attempts/$MAX_SELF_HEAL_ATTEMPTS).\n")
                            append("Fix ONLY the reported issues and return a complete clean ```ts block:\n")
                            append(audit.formatDiagnostics())
                            append("\n\nPrevious code:\n```ts\n")
                            append(candidate)
                            append("\n```")
                        }
                        currentResponse = runSinglePass(repairPrompt)
                        candidate = extractTypeScriptCandidate(currentResponse, activeFile) ?: break
                        audit = ArkAuditEngine.auditTypeScript(candidate, workspacePaths)
                    }
                    _devAuditReport.value = audit.copy(repairAttemptsUsed = attempts)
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
            if (code.isNotEmpty() && (lang.equals("ts", true) || ArkAuditEngine.looksLikeTypeScriptOrSdk(code))) {
                return code
            }
        }

        val genericRegex = Regex("```[a-zA-Z0-9_-]*\\s*([\\s\\S]*?)```")
        val generic = genericRegex.find(response)?.groupValues?.getOrNull(1)?.trim().orEmpty()
        if (generic.isNotEmpty() && (activeFile?.language.equals("ts", true) || ArkAuditEngine.looksLikeTypeScriptOrSdk(generic))) {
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
            _researchReport.value = ""
            _researchCitations.value = emptyList()
            try {
                val adapter = container.providerRegistry.get(model.providerId) ?: container.geminiAdapter
                val prompt = """
                    Investigate the following research question rigorously:
                    "$question"

                    Structure your response into clear sections distinguishing:
                    1. Directly Observed / Grounded Source Claims (never fabricate sources)
                    2. Model Interpretations
                    3. Open Hypotheses & Next Experiments
                """.trimIndent()

                val acc = StringBuilder()
                adapter.streamChat(
                    NormalizedChatRequest(
                        model = model,
                        messages = listOf(ChatTurn("user", prompt)),
                        enableSearchGrounding = true
                    )
                ).collect { ev ->
                    when (ev) {
                        is NormalizedStreamEvent.Delta -> {
                            acc.append(ev.textDelta)
                            _researchReport.value = acc.toString()
                        }
                        is NormalizedStreamEvent.Completed -> {
                            if (acc.isBlank()) {
                                acc.append(ev.fullText)
                                _researchReport.value = ev.fullText
                            }
                            _researchCitations.value = ev.citations
                        }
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
