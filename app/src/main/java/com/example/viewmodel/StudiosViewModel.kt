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
import com.example.data.local.DevFileEntity
import com.example.data.local.KnowledgeEdgeEntity
import com.example.data.local.KnowledgeNodeEntity
import com.example.data.local.WorkflowEntity
import com.example.engine.AiLanguageEngine
import com.example.engine.ArkAuditEngine
import com.example.engine.ArkAuditReport
import com.example.engine.ArkSdkCatalog
import com.example.engine.LanguageExecutionState
import com.example.engine.LanguageTemplate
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

    // AIO Symbolic Language Studio (.aio)
    private val _languageSource = MutableStateFlow(AiLanguageEngine.STARTER_TEMPLATES.first().source)
    val languageSource: StateFlow<String> = _languageSource.asStateFlow()

    private val _languageInput = MutableStateFlow("Design an offline-first mobile AI voice pipeline with zero credential setup")
    val languageInput: StateFlow<String> = _languageInput.asStateFlow()

    private val _languageExecution = MutableStateFlow(LanguageExecutionState())
    val languageExecution: StateFlow<LanguageExecutionState> = _languageExecution.asStateFlow()

    private val _isLanguageRunning = MutableStateFlow(false)
    val isLanguageRunning: StateFlow<Boolean> = _isLanguageRunning.asStateFlow()

    private val _isLanguageSynthesizing = MutableStateFlow(false)
    val isLanguageSynthesizing: StateFlow<Boolean> = _isLanguageSynthesizing.asStateFlow()

    private var activeLanguageJob: Job? = null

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

    // --- Development & Ark Operations ---
    fun saveDevFile(file: DevFileEntity) {
        viewModelScope.launch {
            container.database.devFileDao().upsert(file.copy(updatedAtMillis = System.currentTimeMillis()))
        }
    }

    fun createDevFile(workspaceId: String, path: String, language: String, content: String) {
        viewModelScope.launch {
            container.database.devFileDao().upsert(
                DevFileEntity(
                    id = "file_${UUID.randomUUID().toString().take(8)}",
                    workspaceId = workspaceId,
                    path = path.trim().ifBlank { "untitled.html" },
                    language = language,
                    content = content,
                    updatedAtMillis = System.currentTimeMillis()
                )
            )
        }
    }

    fun deleteDevFile(id: String) {
        viewModelScope.launch {
            container.database.devFileDao().deleteById(id)
        }
    }

    fun runCodeAssist(
        prompt: String,
        activeFile: DevFileEntity?,
        model: CatalogModel
    ) {
        viewModelScope.launch {
            _isDevBusy.value = true
            _devAiResponse.value = ""
            _devAuditReport.value = null
            _devHealAttempt.value = 0
            try {
                val adapter = container.providerRegistry.get(model.providerId) ?: container.geminiAdapter
                val systemPrompt = buildString {
                    append("You are a senior software and interactive Ark creation engineer inside AIO Mobile. ")
                    append("Prefer clean, type-safe TypeScript using the bundled @aio/* SDK packages or self-contained HTML5/Canvas inside ```ts or ```aio-ark blocks.\n\n")
                    append(ArkSdkCatalog.ARK_TS_PROMPT_CONTRACTS)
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

                if (candidate != null) {
                    var audit = ArkAuditEngine.auditTypeScript(candidate)
                    var attempts = 0
                    while (!audit.passed && attempts < MAX_SELF_HEAL_ATTEMPTS) {
                        attempts++
                        _devHealAttempt.value = attempts
                        val repairPrompt = buildString {
                            append("The TypeScript Ark code failed automated in-app audit (attempt $attempts/$MAX_SELF_HEAL_ATTEMPTS).\n")
                            append("Fix ONLY the reported issues and return a complete clean ```ts block:\n")
                            append(audit.formatDiagnostics())
                            append("\n\nPrevious code:\n```ts\n")
                            append(candidate)
                            append("\n```")
                        }
                        currentResponse = runSinglePass(repairPrompt)
                        candidate = extractTypeScriptCandidate(currentResponse, activeFile) ?: break
                        audit = ArkAuditEngine.auditTypeScript(candidate)
                    }
                    _devAuditReport.value = audit.copy(repairAttemptsUsed = attempts)
                }
            } catch (e: CancellationException) {
                throw e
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
                val client = OkHttpClient.Builder().connectTimeout(8, TimeUnit.SECONDS).build()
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
        viewModelScope.launch {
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

                adapter.streamChat(
                    NormalizedChatRequest(
                        model = model,
                        messages = listOf(ChatTurn("user", prompt)),
                        enableSearchGrounding = true
                    )
                ).collect { ev ->
                    when (ev) {
                        is NormalizedStreamEvent.Delta -> _researchReport.value += ev.textDelta
                        is NormalizedStreamEvent.Completed -> {
                            if (_researchReport.value.isBlank()) _researchReport.value = ev.fullText
                            _researchCitations.value = ev.citations
                        }
                        is NormalizedStreamEvent.Error -> _researchReport.value = "Research Error: ${ev.message}"
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } finally {
                _isResearching.value = false
            }
        }
    }

    // --- AIO Symbolic Language Studio (.aio) ---
    fun setLanguageSource(source: String) {
        _languageSource.value = source
    }

    fun setLanguageInput(input: String) {
        _languageInput.value = input
    }

    fun loadLanguageTemplate(template: LanguageTemplate) {
        _languageSource.value = template.source
        _languageExecution.value = LanguageExecutionState()
    }

    fun openScriptInLanguage(code: String) {
        _languageSource.value = code.trim()
        _languageExecution.value = LanguageExecutionState()
    }

    fun runLanguageScript(workspaceId: String, catalog: List<CatalogModel>) {
        activeLanguageJob?.cancel()
        activeLanguageJob = viewModelScope.launch {
            _isLanguageRunning.value = true
            _languageExecution.value = LanguageExecutionState()
            try {
                AiLanguageEngine.executeStream(
                    source = _languageSource.value,
                    initialInput = _languageInput.value,
                    workspaceId = workspaceId,
                    catalog = catalog,
                    providerRegistry = container.providerRegistry,
                    database = container.database
                ).collect { state ->
                    _languageExecution.value = state
                }
            } catch (e: CancellationException) {
                throw e
            } finally {
                _isLanguageRunning.value = false
            }
        }
    }

    fun stopLanguageScript() {
        activeLanguageJob?.cancel()
        activeLanguageJob = null
        _isLanguageRunning.value = false
    }

    fun synthesizeLanguageScript(goalPrompt: String, model: CatalogModel) {
        if (goalPrompt.isBlank()) return
        viewModelScope.launch {
            _isLanguageSynthesizing.value = true
            try {
                val adapter = container.providerRegistry.get(model.providerId) ?: container.geminiAdapter
                val sys = """
                    You write concise, valid scripts in the AIO Symbolic Language (.aio).
                    Syntax primitives ONLY:
                    @flow "Flow Name"
                    #goal "Goal string"
                    @agent alias = auto:fast | auto:reasoning | auto:coding | gemini-3.8-flash | claude-sonnet-4 | deepseek-chat
                    var := @alias :: "Prompt with ${'$'}input or ${'$'}var or ${'$'}last"
                    par := <||>(@a :: "...", @b :: "...")
                    res := par |>> @alias :: "Synthesize ${'$'}last"
                    ?[contains("keyword")] -> { ... } : { ... }
                    ~loop(max: 2, until: "done") { ... }
                    #mem.pin var DECISION
                    raw := web.search("${'$'}input")
                    emit => { fieldA: String, fieldB: String }
                    Return ONLY raw .aio source code (no prose, no markdown fences).
                """.trimIndent()
                val sb = StringBuilder()
                adapter.streamChat(
                    NormalizedChatRequest(
                        model = model,
                        messages = listOf(ChatTurn("user", "Compose an .aio workflow script for: ${goalPrompt.trim()}")),
                        systemPrompt = sys
                    )
                ).collect { ev ->
                    when (ev) {
                        is NormalizedStreamEvent.Delta -> sb.append(ev.textDelta)
                        is NormalizedStreamEvent.Completed -> if (sb.isEmpty()) sb.append(ev.fullText)
                        is NormalizedStreamEvent.Error -> {
                            _languageExecution.value = LanguageExecutionState(isComplete = true, error = ev.message)
                        }
                    }
                }
                val cleaned = sb.toString()
                    .trim()
                    .removePrefix("```aio")
                    .removePrefix("```")
                    .removeSuffix("```")
                    .trim()
                if (cleaned.isNotBlank()) {
                    _languageSource.value = cleaned
                }
            } catch (e: CancellationException) {
                throw e
            } finally {
                _isLanguageSynthesizing.value = false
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
            container.database.knowledgeDao().deleteEdgesForNode(id)
            container.database.knowledgeDao().deleteNodeById(id)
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
