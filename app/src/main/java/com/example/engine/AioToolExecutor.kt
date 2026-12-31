package com.example.engine

import android.content.IntentSender
import android.graphics.Bitmap
import com.example.core.AioContainer
import com.example.core.security.GoogleWorkspaceClient
import com.example.core.security.GoogleWorkspaceScopes
import com.example.core.security.WorkspaceAuthOutcome
import com.example.core.security.authorizeWorkspaceScopes
import com.example.core.security.safeCurrentFirebaseUser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.text.DateFormat
import java.util.Date

import com.example.data.local.CreativeAssetEntity
import java.util.UUID

data class ToolExecResult(
    val success: Boolean,
    val summary: String,
    val outputForModel: String = "",
    val needsConsentSender: IntentSender? = null,
    val needsPermission: String? = null,
    val mediaPaths: List<String> = emptyList(),
    val audioPaths: List<String> = emptyList(),
    val offloadedTask: OffloadedTaskState? = null,
    val patchedFilePath: String? = null,
    val patchedFilePaths: List<String> = emptyList(),
    val syntaxOk: Boolean = true
)

class AioToolExecutor(
    private val container: AioContainer
) {
    val autoTodoTracker = AutoTodoTracker()

    suspend fun currentCapabilities(): ToolEnvironmentCapabilities {
        val online = container.networkMonitor.refresh().isOnline
        val user = safeCurrentFirebaseUser(container.appContext)
        val hasWorkspaceConsent = if (user != null) {
            com.example.core.security.hasCachedWorkspaceConsent(
                scopes = GoogleWorkspaceScopes.ALL_WORKSPACE_SCOPES,
                accountEmail = user.email
            )
        } else {
            false
        }
        val prefs = runCatching { container.preferencesStore.preferences.first() }.getOrNull()
        return ToolEnvironmentCapabilities(
            isOnline = online,
            isGoogleSignedIn = user != null,
            hasWorkspaceConsent = hasWorkspaceConsent,
            hasCodespaces = container.remoteComputeManager.hasGithubToken(),
            hasRemoteBridge = !prefs?.remoteCompanionUrl.isNullOrBlank(),
            workspaceRepoFullName = prefs?.workspaceRepoFullName.orEmpty()
        )
    }

    suspend fun executeOffloadTool(
        invocation: AioToolInvocation,
        conversationId: String,
        messageId: String,
        providerId: String,
        modelId: String
    ): ToolExecResult {
        if (!container.networkMonitor.refresh().isOnline) {
            return ToolExecResult(
                success = false,
                summary = "Offline — connect to internet to offload work to GitHub Codespace.",
                outputForModel = "[OFFLOAD_CODESPACE OFFLINE]: Cannot dispatch without network."
            )
        }
        if (!container.remoteComputeManager.hasGithubToken()) {
            return ToolExecResult(
                success = false,
                summary = "Connect GitHub (repo, workflow, codespace) in Settings > Compute to enable autonomous offload.",
                outputForModel = "[OFFLOAD_CODESPACE NOT_CONNECTED]: GitHub token missing."
            )
        }
        val args = runCatching { JSONObject(invocation.rawJson) }.getOrElse { JSONObject() }
        val title = args.optString("title").trim().ifBlank { "Autonomous Codespace Build" }
        val targetType = args.optString("target", args.optString("targetType", "app")).trim().ifBlank { "app" }
        val prompt = args.optString("prompt").trim().ifBlank { args.optString("spec").trim() }.ifBlank { title }
        val prefs = runCatching { container.preferencesStore.preferences.first() }.getOrNull()
        val daemonUrl = prefs?.remoteCompanionUrl.orEmpty()
        val taskId = "task_${UUID.randomUUID().toString().take(8)}"

        val dispatchRes = container.codespaceWorkspaceManager.dispatchOffloadTask(
            taskId = taskId,
            conversationId = conversationId,
            messageId = messageId,
            title = title,
            prompt = prompt,
            targetType = targetType,
            providerId = providerId,
            modelId = modelId,
            daemonBridgeUrl = daemonUrl
        )
        return dispatchRes.fold(
            onSuccess = { state ->
                container.preferencesStore.setWorkspaceRepoState(state.repoFullName, bootstrapped = true)
                container.offloadTaskCoordinator.saveTask(state)
                container.offloadTaskCoordinator.startForegroundWatcherIfNeeded()
                ToolExecResult(
                    success = true,
                    summary = "Offloaded \"$title\" to ${state.repoFullName} (${state.runnerMode.label})",
                    outputForModel = "[OFFLOAD_CODESPACE DISPATCHED taskId=${state.taskId} repo=${state.repoFullName} mode=${state.runnerMode.name}]",
                    offloadedTask = state
                )
            },
            onFailure = { err ->
                ToolExecResult(
                    success = false,
                    summary = err.localizedMessage ?: "Failed to dispatch to Codespace.",
                    outputForModel = "[OFFLOAD_CODESPACE ERROR]: ${err.localizedMessage}"
                )
            }
        )
    }

    private sealed interface GuardDecision {
        data class Allowed(val args: JSONObject) : GuardDecision
        data class Denied(val result: ToolExecResult) : GuardDecision
    }

    private suspend fun authorizeAndGuard(
        invocation: AioToolInvocation,
        projectId: String,
        isPlanRun: Boolean,
        requireReadCategory: Boolean
    ): GuardDecision {
        if (invocation.parseError != null) {
            return GuardDecision.Denied(
                ToolExecResult(
                    success = false,
                    summary = invocation.parseError,
                    outputForModel = "[TOOL_ARGS_ERROR tool=${invocation.toolName}]: ${invocation.parseError}. Re-emit valid JSON matching the tool schema.",
                    syntaxOk = false
                )
            )
        }
        val raw = invocation.rawJson.trim().ifBlank { "{}" }
        val args = try {
            JSONObject(raw)
        } catch (ex: org.json.JSONException) {
            return GuardDecision.Denied(
                ToolExecResult(
                    success = false,
                    summary = "Invalid JSON arguments for ${invocation.toolName}: ${ex.message}",
                    outputForModel = "[TOOL_ARGS_ERROR tool=${invocation.toolName}]: Invalid JSON arguments (${ex.message}). Re-emit valid JSON matching the tool schema.",
                    syntaxOk = false
                )
            )
        }

        val normName = invocation.toolName.lowercase().trim()
        if (requireReadCategory) {
            if (!AioToolRegistry.isReadTool(normName)) {
                return GuardDecision.Denied(
                    ToolExecResult(
                        success = false,
                        summary = "Tool '${invocation.toolName}' is not allowed in read-only execution path",
                        outputForModel = "[BOUNDARY_ERROR tool=${invocation.toolName}]: Mutating/external tool refused on executeReadTool path.",
                        syntaxOk = false
                    )
                )
            }
        } else if (AioToolRegistry.isReadTool(normName)) {
            return GuardDecision.Denied(
                ToolExecResult(
                    success = false,
                    summary = "Read tool '${invocation.toolName}' invoked on write path",
                    outputForModel = "[BOUNDARY_ERROR tool=${invocation.toolName}]: Read tool cannot execute on write/external path.",
                    syntaxOk = false
                )
            )
        }

        if (invocation.requiresNetwork && !container.networkMonitor.refresh().isOnline) {
            return GuardDecision.Denied(
                ToolExecResult(
                    success = false,
                    summary = "Offline — cannot run ${invocation.title}",
                    outputForModel = "[TOOL ${invocation.toolName} OFFLINE]: Internet connection is offline."
                )
            )
        }

        val targetPathOrCmd = when (normName) {
            "write_files_batch" -> {
                val filesArr = args.optJSONArray("files")
                buildString {
                    if (filesArr != null) {
                        for (i in 0 until filesArr.length()) {
                            val p = filesArr.optJSONObject(i)?.optString("path").orEmpty().trim()
                            if (p.isNotBlank()) {
                                if (isNotEmpty()) append('\n')
                                append(p)
                            }
                        }
                    }
                }
            }
            "move_file" -> args.optString("source_path").ifBlank { args.optString("dest_path") }.trim()
            else -> args.optString("path")
                .ifBlank { args.optString("file_path") }
                .ifBlank { args.optString("cmd") }
                .ifBlank { args.optString("command") }
                .trim()
        }
        val explicitPt = args.optString("point_id")
            .ifBlank { args.optString("step_id") }
            .ifBlank { if (normName == "plan_update" || normName == "plan.update") args.optString("id") else "" }
            .trim()
            .ifBlank { null }

        val guard = container.planRoadmapManager.guardToolExecution(
            projectId = projectId,
            toolName = normName,
            targetPathOrCmd = targetPathOrCmd,
            explicitTargetPointId = explicitPt,
            isPlanRun = isPlanRun
        )
        if (guard.isFailure) {
            val rejMsg = guard.exceptionOrNull()?.message ?: "Blocked by plan guard"
            return GuardDecision.Denied(
                ToolExecResult(
                    success = false,
                    summary = rejMsg.take(120),
                    outputForModel = "[GUARD_REJECTED tool=${invocation.toolName}]: $rejMsg",
                    syntaxOk = false
                )
            )
        }
        return GuardDecision.Allowed(args)
    }

    suspend fun executeReadTool(
        invocation: AioToolInvocation,
        conversationId: String = "",
        projectId: String = "ws_aio_dev",
        isPlanMode: Boolean = false
    ): ToolExecResult {
        val args = when (val decision = authorizeAndGuard(invocation, projectId, isPlanMode, requireReadCategory = true)) {
            is GuardDecision.Denied -> return decision.result
            is GuardDecision.Allowed -> decision.args
        }

        return when (invocation.toolName) {
            "web_search" -> {
                val query = args.optString("query").trim()
                val results = WebResearchClient.searchWeb(query, maxResults = 5)
                if (results.isEmpty()) {
                    ToolExecResult(
                        success = false,
                        summary = "No web results for \"$query\"",
                        outputForModel = "[WEB_SEARCH \"$query\"]: No results returned."
                    )
                } else {
                    val formatted = buildString {
                        append("[WEB_SEARCH \"$query\"]:\n")
                        results.forEachIndexed { i, r ->
                            append("${i + 1}. ${r.title} (${r.url})\n   ${r.snippet}\n")
                        }
                    }
                    ToolExecResult(true, "${results.size} web result(s)", formatted)
                }
            }


            "read_url" -> {
                val url = args.optString("url").trim()
                val outcome = WebResearchClient.fetchUrlDetailed(url, maxChars = 3_800)
                val page = outcome.extract
                if (page == null) {
                    val reason = outcome.failureReason ?: "Failed to fetch or blocked."
                    ToolExecResult(
                        success = false,
                        summary = "Could not read ${outcome.url.ifBlank { url }}",
                        outputForModel = "[FETCH_FAILED ${outcome.url.ifBlank { url }}]: $reason"
                    )
                } else {
                    ToolExecResult(
                        success = true,
                        summary = "Read ${page.title}",
                        outputForModel = "[READ_URL ${page.url} — ${page.title}]:\n${page.bodyText}"
                    )
                }
            }

            "read_local_source" -> {
                val target = args.optString("target", "active_creation_source").trim().lowercase()
                val artifactId = args.optString("artifact_id").ifBlank { args.optString("artifactId") }.trim()
                val reqStart = args.optInt("start_line", args.optInt("startLine", 1)).coerceAtLeast(1)
                val reqEnd = args.optInt("end_line", args.optInt("endLine", reqStart + 119)).coerceAtLeast(reqStart)

                val resolved: Triple<String, String, String>? = withContext(Dispatchers.IO) {
                    val artDao = container.database.localSourceArtifactDao()
                    val devDao = container.database.devFileDao()
                    val registryDao = container.database.creationRegistryDao()

                    // 0) Authoritative 1:1 CreationRegistry lookup (Spec §13.2)
                    val regMatch = runCatching {
                        if (artifactId.isNotBlank()) {
                            registryDao.getByCreationId(artifactId)
                                ?: registryDao.findSourceForTarget(artifactId)
                        } else null
                    }.getOrNull() ?: runCatching {
                        if (target.isNotBlank() && target != "pasted_text") {
                            registryDao.findSourceForTarget(target)
                        } else null
                    }.getOrNull() ?: runCatching {
                        if (projectId.isNotBlank()) {
                            registryDao.getByProjectId(projectId).firstOrNull()
                        } else null
                    }.getOrNull()
                    if (regMatch != null) {
                        runCatching {
                            val text = container.aioSandboxVfs.readFileContent(regMatch.projectId, regMatch.relativeFilePath)
                            if (!text.isNullOrBlank()) {
                                return@withContext Triple(regMatch.creationId, regMatch.relativeFilePath, text)
                            }
                        }
                    }

                    // 1) Explicit artifactId lookup across all stores
                    if (artifactId.isNotBlank()) {
                        artDao.getById(artifactId)?.let { return@withContext Triple(it.id, it.label, it.content) }
                        devDao.getById(artifactId)?.let { return@withContext Triple(it.id, it.path, it.content) }
                        val allDev = devDao.listAll()
                        allDev.firstOrNull {
                            it.projectId == artifactId ||
                                it.identityHash == artifactId ||
                                it.path.equals(artifactId, ignoreCase = true) ||
                                it.path.endsWith("/$artifactId", ignoreCase = true)
                        }?.let { return@withContext Triple(it.id, it.path, it.content) }
                        // Fallback: check Dusk VFS by projectId or slug
                        runCatching {
                            val manifest = container.aioSandboxVfs.readManifest(artifactId)
                            if (manifest != null) {
                                val entry = manifest.normalizedMainPath()
                                val text: String? = container.aioSandboxVfs.readFileContent(manifest.projectId, entry)
                                    ?: container.aioSandboxVfs.readManifest(manifest.projectId)?.toJson()?.toString()
                                if (!text.isNullOrBlank()) {
                                    return@withContext Triple(manifest.projectId, entry, text)
                                }
                            }
                        }
                    }

                    // 2) Pasted text target
                    if (target == "pasted_text" && conversationId.isNotBlank()) {
                        artDao.latestByConversation(conversationId)?.let {
                            return@withContext Triple(it.id, it.label, it.content)
                        }
                    }

                    // 3) Active project in Dusk VFS
                    if (projectId.isNotBlank()) {
                        runCatching {
                            val manifest = container.aioSandboxVfs.readManifest(projectId)
                            if (manifest != null) {
                                val entry = manifest.normalizedMainPath()
                                val text = container.aioSandboxVfs.readFileContent(manifest.projectId, entry)
                                if (!text.isNullOrBlank()) {
                                    return@withContext Triple(manifest.projectId, entry, text)
                                }
                            }
                        }
                    }

                    // 4) Latest creation extracted from conversation history
                    val fromHistory = if (conversationId.isNotBlank()) {
                        val msgs = container.database.messageDao().listByConversation(conversationId)
                            .map { com.example.ai.ChatTurn(if (it.role == "assistant") "assistant" else "user", it.content) }
                        CreationSourceTracker.findLatestInHistory(msgs)?.let {
                            Triple(it.contentHash, it.title, it.rawSource)
                        }
                    } else null
                    if (fromHistory != null) return@withContext fromHistory

                    // 5) Most recent creation devFile matching projectId or creations/
                    val allDev = devDao.listAll()
                    val byProj = if (projectId.isNotBlank()) allDev.firstOrNull { it.projectId == projectId } else null
                    (byProj ?: allDev.firstOrNull { it.path.startsWith("creations/") })
                        ?.let { Triple(it.id, it.path, it.content) }
                }

                if (resolved == null) {
                    ToolExecResult(
                        success = false,
                        summary = "No active project file found yet",
                        outputForModel = "[READ_LOCAL_SOURCE]: No saved source matched target='$target' artifact_id='$artifactId'. Use list_files or check project.aio first."
                    )
                } else {
                    val (resolvedId, label, fullContent) = resolved
                    val lines = fullContent.replace("\r\n", "\n").lines()
                    val totalLines = lines.size.coerceAtLeast(1)
                    if (reqStart > totalLines) {
                        ToolExecResult(
                            success = true,
                            summary = "Reached EOF of $label ($totalLines lines)",
                            outputForModel = "[READ_LOCAL_SOURCE id=$resolvedId label=\"$label\" totalLines=$totalLines]: Requested start_line=$reqStart is past EOF. [EOF - reached end of file at line $totalLines]"
                        )
                    } else {
                        val maxSpan = 200
                        val clampedEnd = minOf(reqEnd, reqStart + maxSpan - 1, totalLines)
                        val body = buildString {
                            append("[READ_LOCAL_SOURCE id=").append(resolvedId)
                                .append(" label=\"").append(label)
                                .append("\" lines=").append(reqStart).append('-').append(clampedEnd)
                                .append(" of ").append(totalLines).append("]:\n")
                            for (lineIdx in (reqStart - 1) until clampedEnd) {
                                append(lineIdx + 1).append(" | ").append(lines[lineIdx]).append('\n')
                            }
                            if (clampedEnd >= totalLines) {
                                append("[EOF - reached end of file at line ").append(totalLines).append("]")
                            } else {
                                append("[More lines available: L").append(clampedEnd + 1).append('-').append(totalLines).append("]")
                            }
                        }
                        ToolExecResult(
                            success = true,
                            summary = "Read $label L$reqStart–$clampedEnd/$totalLines",
                            outputForModel = body
                        )
                    }
                }
            }

            "read_file" -> {
                val path = args.optString("path").ifBlank { args.optString("file_path") }.trim()
                val knownHash = args.optString("known_hash").ifBlank { args.optString("knownHash") }.trim().ifBlank { null }
                val startLine = if (args.has("start_line") || args.has("startLine")) {
                    args.optInt("start_line", args.optInt("startLine", 1)).coerceAtLeast(1)
                } else null
                val endLine = if (args.has("end_line") || args.has("endLine")) {
                    args.optInt("end_line", args.optInt("endLine", (startLine ?: 1) + 119)).coerceAtLeast(startLine ?: 1)
                } else null
                val symbol = args.optString("symbol").trim().ifBlank { null }
                val res = container.projectFileCacheRepository.readFile(
                    projectId = projectId,
                    path = path,
                    knownHash = knownHash,
                    startLine = startLine,
                    endLine = endLine,
                    symbol = symbol
                )
                ToolExecResult(
                    success = res.status != "not_found",
                    summary = "${res.status.uppercase()} ${res.path}",
                    outputForModel = res.toModelText()
                )
            }


            "read_memory" -> {
                val title = args.optString("title").trim().ifBlank { null }
                val type = args.optString("type").trim().ifBlank { null }
                val text = container.projectMemoryBank.readMemory(projectId = projectId, title = title, type = type)
                ToolExecResult(
                    success = !text.contains("NOT_FOUND"),
                    summary = if (title != null) "Read memory \"$title\"" else "Read Project Memory",
                    outputForModel = text
                )
            }

            "search_memory" -> {
                val query = args.optString("query").trim()
                val topK = args.optInt("top_k", 5).coerceIn(1, 15)
                val text = container.projectMemoryBank.searchMemory(projectId = projectId, query = query, topK = topK)
                ToolExecResult(
                    success = true,
                    summary = "Searched memory for \"$query\"",
                    outputForModel = text
                )
            }

            "get_repo_map" -> {
                val budget = args.optInt("token_budget", 1024).coerceIn(256, 2048)
                val focusPath = args.optString("focus_path").trim().ifBlank { null }
                val files = container.projectFileCacheRepository.listProjectFiles(projectId)
                val rendered = RepoMapBuilder.renderRepoMap(
                    files = files,
                    tokenBudget = budget,
                    focusPath = focusPath,
                    openFilePaths = setOfNotNull(focusPath)
                )
                ToolExecResult(
                    success = true,
                    summary = "Built repo map (${files.size} files)",
                    outputForModel = "[REPO_MAP files=${files.size} budget=$budget]:\n$rendered"
                )
            }


            "get_index_overview" -> {
                val reqPath = args.optString("path").ifBlank { args.optString("file_path") }.trim()
                val targetFile = if (reqPath.isNotBlank()) {
                    container.projectFileCacheRepository.getCached(projectId, reqPath)
                } else {
                    container.projectFileCacheRepository.listProjectFiles(projectId).firstOrNull()
                }
                if (targetFile == null) {
                    ToolExecResult(false, "No indexed file found", "[GET_INDEX_OVERVIEW ERROR]: File not found.")
                } else {
                    val doc = AioIndexEngine.loadIndexForFile(container.database, projectId, targetFile.path, targetFile.content)
                    if (doc == null) {
                        ToolExecResult(
                            false,
                            "INDEX_MISSING for ${targetFile.path}",
                            "[GET_INDEX_OVERVIEW INDEX_MISSING path=\"${targetFile.path}\"]: Call bootstrap_index first."
                        )
                    } else {
                        val grouped = doc.entries.groupBy { it.category.substringBefore('.') }
                        val body = buildString {
                            append("[INDEX_OVERVIEW path=\"").append(targetFile.path)
                                .append("\" hash=").append(targetFile.contentHash)
                                .append(" lines=").append(targetFile.lineCount)
                                .append(" coverage=").append(doc.coveragePercent).append("% entries=").append(doc.entries.size).append("]:\n")
                            if (doc.featureContract.isNotEmpty()) {
                                append("FeatureContract: ").append(doc.featureContract.joinToString(", ")).append('\n')
                            }
                            if (doc.identityLock.appName.isNotBlank()) {
                                append("IdentityLock: ").append(doc.identityLock.appName).append(" (icon=").append(doc.identityLock.iconHash).append(")\n")
                            }
                            grouped.forEach { (root, list) ->
                                append("## ").append(root).append(".* (").append(list.size).append(")\n")
                                list.take(25).forEach { e ->
                                    append("  - [").append(e.category).append("] ").append(e.name)
                                        .append(" (L").append(e.startLine).append('-').append(e.endLine)
                                        .append(", anchor=").append(e.anchorHash).append(")\n")
                                }
                            }
                        }
                        ToolExecResult(true, "Index overview ${targetFile.path} (${doc.entries.size} entries)", body)
                    }
                }
            }

            "search_index" -> {
                val query = args.optString("query").trim()
                val categoryFilter = args.optString("category").trim().lowercase()
                val reqPath = args.optString("path").ifBlank { args.optString("file_path") }.trim()
                val files = if (reqPath.isNotBlank()) {
                    listOfNotNull(container.projectFileCacheRepository.getCached(projectId, reqPath))
                } else {
                    container.projectFileCacheRepository.listProjectFiles(projectId)
                }
                val matches = mutableListOf<Pair<String, AioIndexEntry>>()
                files.forEach { f ->
                    val doc = AioIndexEngine.loadIndexForFile(container.database, projectId, f.path, f.content)
                        ?: AioIndexEngine.buildIndex(f.path, f.content)
                    doc.entries.forEach { e ->
                        val catOk = categoryFilter.isBlank() || e.category.lowercase().startsWith(categoryFilter)
                        val qOk = query.isBlank() ||
                            e.name.contains(query, ignoreCase = true) ||
                            e.category.contains(query, ignoreCase = true) ||
                            e.summary.contains(query, ignoreCase = true) ||
                            e.anchor.contains(query, ignoreCase = true)
                        if (catOk && qOk) matches += f.path to e
                    }
                }
                val body = if (matches.isEmpty()) {
                    "[SEARCH_INDEX query=\"$query\" category=\"$categoryFilter\"]: No matching symbols."
                } else {
                    buildString {
                        append("[SEARCH_INDEX matches=").append(matches.size).append("]:\n")
                        matches.take(30).forEach { (p, e) ->
                            append("- ").append(p).append(" :: [").append(e.category).append("] ")
                                .append(e.name).append(" (L").append(e.startLine).append('-').append(e.endLine)
                                .append(") — ").append(e.summary).append('\n')
                        }
                    }
                }
                ToolExecResult(true, "${matches.size} index match(es)", body)
            }

            "read_region" -> {
                val path = args.optString("path").ifBlank { args.optString("file_path") }.trim()
                val s = args.optInt("start_line", args.optInt("startLine", 1)).coerceAtLeast(1)
                val e = args.optInt("end_line", args.optInt("endLine", s + 80)).coerceAtLeast(s)
                val res = container.projectFileCacheRepository.readFile(
                    projectId = projectId,
                    path = path,
                    startLine = s,
                    endLine = e
                )
                ToolExecResult(
                    success = res.status != "not_found",
                    summary = "READ_REGION ${res.path} L${res.startLine ?: s}-${res.endLine ?: e}",
                    outputForModel = res.toModelText()
                )
            }

            "read_symbol" -> {
                val reqPath = args.optString("path").ifBlank { args.optString("file_path") }.trim()
                val symName = args.optString("symbol").ifBlank { args.optString("name") }.trim()
                val targetFile = if (reqPath.isNotBlank()) {
                    container.projectFileCacheRepository.getCached(projectId, reqPath)
                } else {
                    container.projectFileCacheRepository.listProjectFiles(projectId).firstOrNull()
                }
                if (targetFile == null) {
                    ToolExecResult(false, "File not found for read_symbol", "[READ_SYMBOL NOT_FOUND path=\"$reqPath\"]")
                } else {
                    val doc = AioIndexEngine.loadIndexForFile(container.database, projectId, targetFile.path, targetFile.content)
                    val entry = doc?.entries?.firstOrNull {
                        it.name.equals(symName, ignoreCase = true) || it.id.equals(symName, ignoreCase = true)
                    } ?: doc?.entries?.firstOrNull {
                        it.name.contains(symName, ignoreCase = true)
                    }
                    val res = if (entry != null) {
                        container.projectFileCacheRepository.readFile(
                            projectId = projectId,
                            path = targetFile.path,
                            startLine = entry.startLine,
                            endLine = entry.endLine
                        )
                    } else {
                        container.projectFileCacheRepository.readFile(
                            projectId = projectId,
                            path = targetFile.path,
                            symbol = symName
                        )
                    }
                    ToolExecResult(
                        success = res.status != "not_found",
                        summary = "READ_SYMBOL $symName (${targetFile.path})",
                        outputForModel = res.toModelText()
                    )
                }
            }

            "read_category" -> {
                val category = args.optString("category").trim().lowercase()
                if (!AioIndexEngine.isValidCategory(category)) {
                    ToolExecResult(
                        false,
                        "CATEGORY_UNKNOWN: $category",
                        "[READ_CATEGORY ERROR code=CATEGORY_UNKNOWN]: Unsupported category '$category'. Allowed roots: ${AioIndexEngine.VALID_CATEGORY_ROOTS.joinToString()}"
                    )
                } else {
                    val reqPath = args.optString("path").ifBlank { args.optString("file_path") }.trim()
                    val includeCode = args.optBoolean("include_code", true)
                    val targetFile = if (reqPath.isNotBlank()) {
                        container.projectFileCacheRepository.getCached(projectId, reqPath)
                    } else {
                        container.projectFileCacheRepository.listProjectFiles(projectId).firstOrNull()
                    }
                    if (targetFile == null) {
                        ToolExecResult(false, "File not found", "[READ_CATEGORY ERROR]: Target file not found.")
                    } else {
                        val doc = AioIndexEngine.loadIndexForFile(container.database, projectId, targetFile.path, targetFile.content)
                            ?: AioIndexEngine.buildIndex(targetFile.path, targetFile.content)
                        val matching = doc.entries.filter {
                            it.category.lowercase() == category || it.category.lowercase().startsWith("$category.") || category.endsWith(".*") && it.category.lowercase().startsWith(category.removeSuffix("*"))
                        }
                        val lines = targetFile.content.lines()
                        val body = buildString {
                            append("[READ_CATEGORY category=\"").append(category).append("\" path=\"").append(targetFile.path)
                                .append("\" hash=").append(targetFile.contentHash).append(" matches=").append(matching.size).append("]:\n")
                            matching.take(12).forEach { e ->
                                append("- ").append(e.name).append(" [").append(e.category).append("] L")
                                    .append(e.startLine).append('-').append(e.endLine).append('\n')
                                if (includeCode) {
                                    val sliceEnd = minOf(e.endLine, e.startLine + 35, lines.size)
                                    for (ln in e.startLine.coerceAtLeast(1)..sliceEnd) {
                                        append("  ").append(ln).append(" | ").append(lines[ln - 1]).append('\n')
                                    }
                                }
                            }
                        }
                        ToolExecResult(true, "${matching.size} symbol(s) in $category", body)
                    }
                }
            }

            "read_for_task" -> {
                val task = args.optString("task").trim()
                val reqPath = args.optString("path").ifBlank { args.optString("file_path") }.trim()
                val maxSymbols = args.optInt("max_symbols", 4).coerceIn(1, 8)
                val targetFile = if (reqPath.isNotBlank()) {
                    container.projectFileCacheRepository.getCached(projectId, reqPath)
                } else {
                    container.projectFileCacheRepository.listProjectFiles(projectId).firstOrNull()
                }
                if (targetFile == null) {
                    ToolExecResult(false, "No cached file for read_for_task", "[READ_FOR_TASK ERROR]: No file cached.")
                } else {
                    val doc = AioIndexEngine.loadIndexForFile(container.database, projectId, targetFile.path, targetFile.content)
                        ?: AioIndexEngine.buildIndex(targetFile.path, targetFile.content)
                    val keywords = task.lowercase().split(Regex("[^a-z0-9_]+")).filter { it.length >= 3 }.toSet()
                    val ranked = doc.entries
                        .filter { it.category != "config.index" }
                        .map { e ->
                            val hay = "${e.name} ${e.category} ${e.summary} ${e.anchor}".lowercase()
                            val hits = keywords.count { hay.contains(it) }
                            val bonus = if (e.category.startsWith("domain.") || e.category.startsWith("ui.") || e.category.startsWith("bridge.")) 1 else 0
                            e to (hits * 10 + bonus)
                        }
                        .sortedByDescending { it.second }
                        .take(maxSymbols)
                        .map { it.first }
                    val lines = targetFile.content.lines()
                    val body = buildString {
                        append("[READ_FOR_TASK task=\"").append(task.take(60)).append("\" path=\"").append(targetFile.path)
                            .append("\" hash=").append(targetFile.contentHash).append(" selected=").append(ranked.size).append("]:\n")
                        ranked.forEach { e ->
                            append("\n## ").append(e.name).append(" [").append(e.category).append("] L")
                                .append(e.startLine).append('-').append(e.endLine).append('\n')
                            val capEnd = minOf(e.endLine, e.startLine + 60, lines.size)
                            for (ln in e.startLine.coerceAtLeast(1)..capEnd) {
                                append(ln).append(" | ").append(lines[ln - 1]).append('\n')
                            }
                        }
                    }
                    ToolExecResult(true, "Selected ${ranked.size} task-relevant symbol(s)", body)
                }
            }


            "validate_index" -> {
                val reqPath = args.optString("path").ifBlank { args.optString("file_path") }.trim()
                val targetFile = if (reqPath.isNotBlank()) {
                    container.projectFileCacheRepository.getCached(projectId, reqPath)
                } else {
                    container.projectFileCacheRepository.listProjectFiles(projectId).firstOrNull()
                }
                if (targetFile == null) {
                    ToolExecResult(false, "File not found for validate_index", "[VALIDATE_INDEX INDEX_MISSING]: No cached file.")
                } else {
                    val cachedDoc = AioIndexEngine.loadIndexForFile(container.database, projectId, targetFile.path, content = null)
                    val report = AioIndexEngine.validateIndex(targetFile.path, targetFile.content, cachedDoc)
                    ToolExecResult(
                        success = report.valid,
                        summary = if (report.valid) "Index VALID (${report.coveragePercent}%)" else "Index INVALID (${report.issues.firstOrNull()?.code})",
                        outputForModel = report.toModelText()
                    )
                }
            }

            "list_files" -> {
                val prefix = args.optString("prefix").trim().replace('\\', '/').trimStart('/')
                val filter = args.optString("filter").trim().lowercase()
                val filesMap = withContext(Dispatchers.IO) {
                    container.aioSandboxVfs.readTextFilesForCompile(projectId)
                }
                val entries = filesMap.entries
                    .filter { (path, _) ->
                        val norm = path.replace('\\', '/')
                        val prefOk = prefix.isBlank() || norm.startsWith(prefix, ignoreCase = true)
                        val fltOk = filter.isBlank() || norm.lowercase().contains(filter)
                        prefOk && fltOk
                    }
                    .sortedBy { it.key }
                if (entries.isEmpty()) {
                    ToolExecResult(
                        success = true,
                        summary = "0 matching files in workspace",
                        outputForModel = "[LIST_FILES project=$projectId prefix=\"$prefix\" filter=\"$filter\"]: No matching workspace files."
                    )
                } else {
                    val body = buildString {
                        append("[LIST_FILES project=$projectId count=${entries.size}]:\n")
                        entries.take(120).forEach { (path, content) ->
                            val lineCount = content.count { it == '\n' } + 1
                            val bytes = content.toByteArray(Charsets.UTF_8).size
                            val lang = ProjectAssetPackager.inferLanguage(path)
                            append("- ").append(path)
                                .append(" (").append(lang).append(", ")
                                .append(lineCount).append("L, ")
                                .append(bytes).append("B)\n")
                        }
                        if (entries.size > 120) append("... (${entries.size - 120} more file(s))")
                    }
                    ToolExecResult(true, "${entries.size} file(s) listed", body.trimEnd())
                }
            }

            "grep_project" -> {
                val query = args.optString("query").trim()
                val useRegex = args.optBoolean("regex", false)
                val maxHits = args.optInt("max_hits", 60).coerceIn(1, 150)
                if (query.isBlank()) {
                    ToolExecResult(false, "Missing search query", "[GREP_PROJECT ERROR]: Provide a non-empty query.")
                } else {
                    val compiledRegex = if (useRegex) {
                        runCatching { Regex(query, RegexOption.IGNORE_CASE) }.getOrNull()
                    } else null
                    if (useRegex && compiledRegex == null) {
                        ToolExecResult(false, "Invalid regex: $query", "[GREP_PROJECT ERROR]: Invalid regex pattern '$query'.")
                    } else {
                        val filesMap = withContext(Dispatchers.IO) {
                            container.aioSandboxVfs.readTextFilesForCompile(projectId)
                        }
                        val hits = mutableListOf<String>()
                        var truncated = false
                        outer@ for ((path, content) in filesMap.toSortedMap()) {
                            val lines = content.lines()
                            for ((idx, line) in lines.withIndex()) {
                                val matched = if (compiledRegex != null) {
                                    compiledRegex.containsMatchIn(line)
                                } else {
                                    line.contains(query, ignoreCase = true)
                                }
                                if (matched) {
                                    hits += "$path:${idx + 1}: ${line.trim().take(160)}"
                                    if (hits.size >= maxHits) {
                                        truncated = true
                                        break@outer
                                    }
                                }
                            }
                        }
                        val body = if (hits.isEmpty()) {
                            "[GREP_PROJECT query=\"$query\" matches=0]: No matches across ${filesMap.size} file(s)."
                        } else {
                            buildString {
                                append("[GREP_PROJECT query=\"$query\" matches=${hits.size}")
                                if (truncated) append(" (capped at $maxHits)")
                                append("]:\n")
                                hits.forEach { append(it).append('\n') }
                            }.trimEnd()
                        }
                        ToolExecResult(true, "${hits.size} match(es) for \"$query\"", body)
                    }
                }
            }

            "preview_verify" -> {
                val timeoutMs = args.optLong("timeout_ms", 5_200L).coerceIn(1_500L, 12_000L)
                val filesMap = withContext(Dispatchers.IO) {
                    container.aioSandboxVfs.readTextFilesForCompile(projectId)
                }
                if (filesMap.isEmpty()) {
                    ToolExecResult(false, "No workspace files to verify", "[PREVIEW_VERIFY ERROR]: Workspace is empty.")
                } else {
                    val compileReport = DuskProjectCompiler.compileAndCheck(
                        projectId = projectId,
                        files = filesMap,
                        isExplicitUserRetry = true
                    )
                    val bundleSpecs = filesMap.map { (path, content) ->
                        ProjectFileSpec(path = path, language = ProjectAssetPackager.inferLanguage(path), content = content)
                    }
                    val manifestTitle = runCatching { container.aioSandboxVfs.ensureProjectWorkspace(projectId).title }.getOrDefault("Preview")
                    val hasWebEntry = filesMap.keys.any { it.endsWith(".html", true) || it.endsWith(".js", true) || it.endsWith(".mjs", true) || it.endsWith(".ts", true) }
                    val candidateHtml = when {
                        compileReport.bundleHtml.isNotBlank() -> compileReport.bundleHtml
                        hasWebEntry -> ProjectAssetPackager.bundleSpecs(bundleSpecs, manifestTitle).project.htmlContent
                        else -> ""
                    }
                    if (candidateHtml.isBlank()) {
                        ToolExecResult(
                            success = compileReport.passed,
                            summary = "Static check: ${if (compileReport.passed) "PASS" else "FAIL"} (non-web project)",
                            outputForModel = "[PREVIEW_VERIFY static_only]:\n${compileReport.toCompactSummary()}",
                            syntaxOk = compileReport.passed
                        )
                    } else {
                        val inspectReport = OffscreenCreationInspector.inspectAndCapture(
                            context = container.appContext,
                            compiledHtml = candidateHtml,
                            contentHash = compileReport.contentHash,
                            timeoutMs = timeoutMs,
                            projectIdOrSlug = projectId
                        )
                        val missingDeps = inspectReport?.missingExternalDependencies.orEmpty()
                        // Full quality gate (structural + visual + game-loop heuristics)
                        val qualityReport = AioAutonomousQualityEngine.auditArtifact(
                            htmlContent = candidateHtml,
                            category = runCatching {
                                container.aioSandboxVfs.ensureProjectWorkspace(projectId).category
                            }.getOrNull().orEmpty().ifBlank { "game" }
                        )
                        val summaryText = buildString {
                            append("[PREVIEW_VERIFY compiler=").append(if (compileReport.passed) "PASS" else "FAIL")
                            append(" hash=").append(compileReport.contentHash.take(8))
                            if (inspectReport != null) {
                                append(" runtime_verified=true")
                                append(" runtime_issues=").append(if (inspectReport.hasIssues) "YES" else "NONE")
                                append(" blank=").append(inspectReport.isBlankScreen)
                                append(" collapsed_canvas=").append(inspectReport.hasCollapsedCanvas)
                                append(" overflow_px=").append(inspectReport.overflowDeltaPx)
                            } else {
                                append(" runtime_verified=false webview=UNAVAILABLE_OR_TIMEOUT")
                            }
                            append(" quality=").append(if (qualityReport.passesAllGates) "PASS" else "FAIL")
                            append(" structural=").append("%.1f".format(qualityReport.structuralScore))
                            append(" visual=").append("%.1f".format(qualityReport.visualScore))
                            append("]:\n")
                            append(compileReport.toCompactSummary())
                            if (inspectReport != null) {
                                if (inspectReport.playtestSummary.isNotBlank()) {
                                    append("\nPlaytest: ").append(inspectReport.playtestSummary)
                                }
                                val diag = inspectReport.diagnosticSummary()
                                if (diag.isNotBlank()) {
                                    append("\nRuntime Diagnostics:\n").append(diag)
                                } else {
                                    append("\nRuntime Diagnostics: Clean — zero JS errors, non-blank frame, responsive layout.")
                                }
                            } else {
                                append("\nRuntime Diagnostics: Runtime WebView verification did NOT run (offscreen WebView unavailable or timed out).")
                            }
                            if (!qualityReport.passesAllGates && qualityReport.issuesFound.isNotEmpty()) {
                                append("\nQuality Gate Issues:\n")
                                qualityReport.issuesFound.take(8).forEach { issue ->
                                    append("- ").append(issue).append('\n')
                                }
                                qualityReport.recommendedFixPrompt?.let { fix ->
                                    append("\nRecommended fix direction:\n").append(fix)
                                }
                            } else {
                                append("\nQuality Gate: PASS (structural ${"%.1f".format(qualityReport.structuralScore)}, visual ${"%.1f".format(qualityReport.visualScore)}).")
                            }
                            if (missingDeps.isNotEmpty()) {
                                append("\nBlocked External Dependencies: ").append(missingDeps.joinToString(", "))
                            }
                        }
                        val ok = compileReport.passed &&
                            inspectReport != null &&
                            !inspectReport.hasIssues &&
                            missingDeps.isEmpty() &&
                            qualityReport.passesAllGates &&
                            !(inspectReport.isBlankScreen)
                        val summaryLabel = when {
                            inspectReport == null -> "Static checks passed; runtime WebView verification did not run"
                            !qualityReport.passesAllGates -> "Quality gate failed — improve craft before shipping"
                            inspectReport.isBlankScreen -> "Blank first frame — paint a live scene immediately on load"
                            ok -> "Preview verified clean"
                            else -> "Preview found issues — inspect output"
                        }
                        ToolExecResult(
                            success = ok,
                            summary = summaryLabel,
                            outputForModel = summaryText,
                            syntaxOk = compileReport.passed
                        )
                    }
                }
            }


            "plan_show" -> {
                val st = container.planRoadmapManager.loadOrRehydrate(projectId)
                val recitation = container.planRoadmapManager.buildTailRecitation(projectId, consumeOwnerNotice = false)
                ToolExecResult(
                    success = true,
                    summary = "Plan (${st.phase.label}): ${st.points.size} point(s)",
                    outputForModel = buildString {
                        append("[PLAN_SHOW phase=").append(st.phase.name).append(" bookkeeping=").append(st.bookkeepingSharePercent).append("%]:\n")
                        append(container.planRoadmapManager.formatRoadmapForDisplay(st))
                        if (recitation.isNotBlank()) append("\n\n").append(recitation)
                    }
                )
            }

            "aio_attach" -> {
                val rawPath = args.optString("path").ifBlank { args.optString("file_path") }.trim()
                val note = args.optString("note").trim()
                val rel = AioSandboxVfs.stripResPrefix(rawPath).removePrefix("./")
                val manifest = container.aioSandboxVfs.readManifest(projectId)
                val rev = manifest?.currentRevision ?: 1
                val slugOrId = manifest?.projectId ?: projectId
                val fileContent = container.aioSandboxVfs.readFileContent(projectId, rel)
                val uri = AioSandboxVfs.buildAioFileUri(slugOrId, rel, rev)
                if (fileContent == null && rel.isNotBlank()) {
                    val root = container.aioSandboxVfs.projectDir(projectId)
                    val physical = container.aioSandboxVfs.resolveSafePath(root, rel)
                    if (physical == null || !physical.exists()) {
                        return ToolExecResult(
                            success = false,
                            summary = "Missing file for attach: $rel",
                            outputForModel = "[AIO_ATTACH ERROR]: File '$rel' does not exist in /projects/${manifest?.slug ?: projectId}/."
                        )
                    }
                }
                val marker = "[[AIO_ATTACH:$uri${if (note.isNotBlank()) "|$note" else ""}]]"
                ToolExecResult(
                    success = true,
                    summary = "Attached $rel@r$rev",
                    outputForModel = "[AIO_ATTACH OK uri=\"$uri\"]:\n$marker"
                )
            }


            "dusk_check" -> {
                val explicitRetry = args.optBoolean("retry", false)
                val compileFiles = container.aioSandboxVfs.readTextFilesForCompile(projectId)
                val report = DuskProjectCompiler.compileAndCheck(
                    projectId = projectId,
                    files = compileFiles,
                    isExplicitUserRetry = explicitRetry
                )
                ToolExecResult(
                    success = report.passed,
                    summary = if (report.passed) {
                        "Dusk check PASS (${report.projectKind}, ${compileFiles.size} file(s))"
                    } else {
                        "Dusk check FAIL (${report.findings.count { it.severity == FindingSeverity.ERROR }} error(s))"
                    },
                    outputForModel = "[DUSK_CHECK exit=${report.exitCode}]:\n${report.toCompactSummary()}",
                    syntaxOk = report.passed
                )
            }


            "device_diagnostics" -> {
                val snap = DeviceActionHelper.collectDeviceDiagnostics(container.appContext)
                ToolExecResult(
                    success = true,
                    summary = "Device diagnostics collected",
                    outputForModel = "[DEVICE_DIAGNOSTICS]:\n${snap.toDisplaySummary()}"
                )
            }

            "creations_list" -> {
                val query = args.optString("query").trim().lowercase()
                val files = runCatching { container.database.devFileDao().listAll() }.getOrDefault(emptyList())
                val filtered = if (query.isBlank()) files else files.filter {
                    it.path.lowercase().contains(query) || it.language.lowercase().contains(query)
                }
                val formatted = if (filtered.isEmpty()) {
                    "[CREATIONS_LIST]: No saved Creations found${if (query.isNotBlank()) " matching \"$query\"" else ""}."
                } else {
                    buildString {
                        append("[CREATIONS_LIST (${filtered.size} items)]:\n")
                        filtered.take(20).forEach { f ->
                            val date = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
                                .format(Date(f.updatedAtMillis))
                            append("- id=${f.id} | name=${f.path} | lang=${f.language} | starred=${f.isStarred} | updated=$date\n")
                        }
                    }
                }
                ToolExecResult(true, "Listed ${filtered.size} Creation(s)", formatted)
            }


            "drive_list" -> {
                val query = args.optString("query").trim()
                val tokenOutcome = acquireToken(listOf(GoogleWorkspaceScopes.DRIVE_METADATA_READONLY, GoogleWorkspaceScopes.DRIVE_FILE))
                when (tokenOutcome) {
                    is WorkspaceAuthOutcome.NeedsConsent -> ToolExecResult(
                        success = false,
                        summary = "Grant Google Drive access to list files",
                        outputForModel = "[DRIVE_LIST]: User needs to grant Google Drive permission.",
                        needsConsentSender = tokenOutcome.intentSender
                    )
                    is WorkspaceAuthOutcome.Unavailable -> ToolExecResult(
                        success = false,
                        summary = tokenOutcome.reason,
                        outputForModel = "[DRIVE_LIST UNAVAILABLE]: ${tokenOutcome.reason}"
                    )
                    is WorkspaceAuthOutcome.Authorized -> {
                        val res = GoogleWorkspaceClient.listDriveFiles(tokenOutcome.accessToken, container.httpClient, query, maxResults = 10)
                        res.fold(
                            onSuccess = { files ->
                                val txt = if (files.isEmpty()) {
                                    "[DRIVE_LIST]: No matching files found in Google Drive."
                                } else {
                                    buildString {
                                        append("[DRIVE_LIST (${files.size} files)]:\n")
                                        files.forEach { f ->
                                            append("- ${f.name} (id=${f.id}, type=${f.mimeType}, modified=${f.modifiedTime})\n")
                                        }
                                    }
                                }
                                ToolExecResult(true, "Found ${files.size} Drive file(s)", txt)
                            },
                            onFailure = { err ->
                                ToolExecResult(false, err.localizedMessage ?: "Drive error", "[DRIVE_LIST ERROR]: ${err.localizedMessage}")
                            }
                        )
                    }
                }
            }

            "drive_read" -> {
                val fileId = args.optString("fileId").trim()
                val tokenOutcome = acquireToken(listOf(GoogleWorkspaceScopes.DRIVE_FILE, GoogleWorkspaceScopes.DRIVE_METADATA_READONLY))
                when (tokenOutcome) {
                    is WorkspaceAuthOutcome.NeedsConsent -> ToolExecResult(
                        success = false,
                        summary = "Grant Google Drive access to read files",
                        outputForModel = "[DRIVE_READ]: User needs to grant Google Drive permission.",
                        needsConsentSender = tokenOutcome.intentSender
                    )
                    is WorkspaceAuthOutcome.Unavailable -> ToolExecResult(
                        success = false,
                        summary = tokenOutcome.reason,
                        outputForModel = "[DRIVE_READ UNAVAILABLE]: ${tokenOutcome.reason}"
                    )
                    is WorkspaceAuthOutcome.Authorized -> {
                        val res = GoogleWorkspaceClient.readDriveFilePreview(tokenOutcome.accessToken, container.httpClient, fileId)
                        res.fold(
                            onSuccess = { preview ->
                                ToolExecResult(true, "Read Drive file", "[DRIVE_READ]:\n$preview")
                            },
                            onFailure = { err ->
                                ToolExecResult(false, err.localizedMessage ?: "Drive read error", "[DRIVE_READ ERROR]: ${err.localizedMessage}")
                            }
                        )
                    }
                }
            }

            "docs_read" -> {
                val docId = args.optString("documentId")
                    .ifBlank { args.optString("docId") }
                    .ifBlank { args.optString("fileId") }
                    .trim()
                if (docId.isBlank()) {
                    ToolExecResult(false, "Missing documentId", "[DOCS_READ ERROR]: Provide Google Docs documentId or URL.")
                } else {
                    val tokenOutcome = acquireToken(GoogleWorkspaceScopes.DOCS_SCOPES)
                    when (tokenOutcome) {
                        is WorkspaceAuthOutcome.NeedsConsent -> ToolExecResult(
                            success = false,
                            summary = "Grant Google Docs access to read documents",
                            outputForModel = "[DOCS_READ]: User needs to grant Google Docs permission.",
                            needsConsentSender = tokenOutcome.intentSender
                        )
                        is WorkspaceAuthOutcome.Unavailable -> ToolExecResult(
                            success = false,
                            summary = tokenOutcome.reason,
                            outputForModel = "[DOCS_READ UNAVAILABLE]: ${tokenOutcome.reason}"
                        )
                        is WorkspaceAuthOutcome.Authorized -> {
                            GoogleWorkspaceClient.readGoogleDoc(tokenOutcome.accessToken, container.httpClient, docId).fold(
                                onSuccess = { doc ->
                                    ToolExecResult(
                                        success = true,
                                        summary = "Read \"${doc.title}\"",
                                        outputForModel = "[DOCS_READ title=\"${doc.title}\" id=${doc.id} url=${doc.webUrl}]:\n${doc.previewText}"
                                    )
                                },
                                onFailure = { err ->
                                    ToolExecResult(false, err.localizedMessage ?: "Google Docs read error", "[DOCS_READ ERROR]: ${err.localizedMessage}")
                                }
                            )
                        }
                    }
                }
            }

            "maps_search" -> {
                val query = args.optString("query")
                    .ifBlank { args.optString("place") }
                    .ifBlank { args.optString("location") }
                    .trim()
                if (query.isBlank()) {
                    ToolExecResult(false, "Missing place query", "[MAPS_SEARCH ERROR]: Provide a place name or address.")
                } else {
                    val encoded = java.net.URLEncoder.encode(query, "UTF-8")
                    val mapsUrl = "https://www.google.com/maps/search/?api=1&query=$encoded"
                    val geoResult = withContext(Dispatchers.IO) {
                        runCatching {
                            val req = okhttp3.Request.Builder()
                                .url("https://nominatim.openstreetmap.org/search?q=$encoded&format=jsonv2&limit=5")
                                .header("User-Agent", "AIO-Mobile/3.2 (Android)")
                                .get()
                                .build()
                            container.httpClient.newCall(req).execute().use { resp ->
                                if (!resp.isSuccessful) emptyList<String>() else {
                                    val arr = org.json.JSONArray(resp.body?.string().orEmpty())
                                    buildList {
                                        for (i in 0 until arr.length()) {
                                            val item = arr.optJSONObject(i) ?: continue
                                            val name = item.optString("display_name").trim()
                                            val lat = item.optString("lat").trim()
                                            val lon = item.optString("lon").trim()
                                            val kind = item.optString("type").trim()
                                            if (name.isNotBlank()) {
                                                add("- $name (${if (kind.isNotBlank()) "$kind · " else ""}lat=$lat, lon=$lon) · https://www.google.com/maps/search/?api=1&query=$lat,$lon")
                                            }
                                        }
                                    }
                                }
                            }
                        }.getOrDefault(emptyList())
                    }
                    val txt = if (geoResult.isEmpty()) {
                        "[MAPS_SEARCH \"$query\"]: Direct Google Maps link: $mapsUrl"
                    } else {
                        buildString {
                            append("[MAPS_SEARCH \"$query\" (${geoResult.size} place(s))]:\n")
                            geoResult.forEach { append(it).append('\n') }
                            append("Google Maps search URL: $mapsUrl")
                        }
                    }
                    ToolExecResult(true, "Maps lookup for $query", txt)
                }
            }

            "calendar_list" -> {
                val max = args.optInt("maxResults", 8).coerceIn(1, 20)
                val tokenOutcome = acquireToken(listOf(GoogleWorkspaceScopes.CALENDAR_EVENTS))
                when (tokenOutcome) {
                    is WorkspaceAuthOutcome.NeedsConsent -> ToolExecResult(
                        success = false,
                        summary = "Grant Google Calendar access to inspect events",
                        outputForModel = "[CALENDAR_LIST]: User needs to grant Google Calendar permission.",
                        needsConsentSender = tokenOutcome.intentSender
                    )
                    is WorkspaceAuthOutcome.Unavailable -> ToolExecResult(
                        success = false,
                        summary = tokenOutcome.reason,
                        outputForModel = "[CALENDAR_LIST UNAVAILABLE]: ${tokenOutcome.reason}"
                    )
                    is WorkspaceAuthOutcome.Authorized -> {
                        val res = GoogleWorkspaceClient.listUpcomingEvents(tokenOutcome.accessToken, container.httpClient, max)
                        res.fold(
                            onSuccess = { events ->
                                val txt = if (events.isEmpty()) {
                                    "[CALENDAR_LIST]: No upcoming events found."
                                } else {
                                    buildString {
                                        append("[CALENDAR_LIST (${events.size} upcoming)]:\n")
                                        events.forEach { ev ->
                                            append("- ${ev.summary} | start=${ev.startTime} | end=${ev.endTime}\n")
                                        }
                                    }
                                }
                                ToolExecResult(true, "Fetched ${events.size} Calendar event(s)", txt)
                            },
                            onFailure = { err ->
                                ToolExecResult(false, err.localizedMessage ?: "Calendar error", "[CALENDAR_LIST ERROR]: ${err.localizedMessage}")
                            }
                        )
                    }
                }
            }

            "gmail_list" -> {
                val query = args.optString("query").trim()
                val tokenOutcome = acquireToken(listOf(GoogleWorkspaceScopes.GMAIL_READONLY))
                when (tokenOutcome) {
                    is WorkspaceAuthOutcome.NeedsConsent -> ToolExecResult(
                        success = false,
                        summary = "Grant Gmail access to inspect messages",
                        outputForModel = "[GMAIL_LIST]: User needs to grant Gmail permission.",
                        needsConsentSender = tokenOutcome.intentSender
                    )
                    is WorkspaceAuthOutcome.Unavailable -> ToolExecResult(
                        success = false,
                        summary = tokenOutcome.reason,
                        outputForModel = "[GMAIL_LIST UNAVAILABLE]: ${tokenOutcome.reason}"
                    )
                    is WorkspaceAuthOutcome.Authorized -> {
                        val res = GoogleWorkspaceClient.listGmailMessages(tokenOutcome.accessToken, container.httpClient, query, maxResults = 6)
                        res.fold(
                            onSuccess = { msgs ->
                                val txt = if (msgs.isEmpty()) {
                                    "[GMAIL_LIST]: No recent emails matched."
                                } else {
                                    buildString {
                                        append("[GMAIL_LIST (${msgs.size} messages)]:\n")
                                        msgs.forEach { m ->
                                            append("- Subject: ${m.subject} | From: ${m.from} | Date: ${m.date}\n  Snippet: ${m.snippet}\n")
                                        }
                                    }
                                }
                                ToolExecResult(true, "Read ${msgs.size} email(s)", txt)
                            },
                            onFailure = { err ->
                                ToolExecResult(false, err.localizedMessage ?: "Gmail error", "[GMAIL_LIST ERROR]: ${err.localizedMessage}")
                            }
                        )
                    }
                }
            }

            "codespaces_list" -> {
                val res = container.remoteComputeManager.refreshCodespaces()
                res.fold(
                    onSuccess = { (user, list) ->
                        val txt = if (list.isEmpty()) {
                            "[CODESPACES_LIST]: Signed in as @$user, 0 Codespaces found."
                        } else {
                            buildString {
                                append("[CODESPACES_LIST (@$user, ${list.size})]:\n")
                                list.forEach { cs ->
                                    append("- ${cs.displayName} (name=${cs.name}, repo=${cs.repository}, branch=${cs.branch}, state=${cs.state}, machine=${cs.machineName}, web=${cs.webUrl})\n")
                                }
                            }
                        }
                        ToolExecResult(true, "Loaded ${list.size} Codespace(s)", txt)
                    },
                    onFailure = { err ->
                        ToolExecResult(false, err.localizedMessage ?: "Codespaces error", "[CODESPACES_LIST ERROR]: ${err.localizedMessage}")
                    }
                )
            }


            "codespace_inspect" -> {
                val name = args.optString("name").trim()
                val customBridge = runCatching { container.preferencesStore.preferences.first().remoteCompanionUrl }.getOrDefault("")
                if (name.isBlank()) {
                    container.remoteComputeManager.refreshCodespaces().fold(
                        onSuccess = { (user, list) ->
                            val first = list.firstOrNull()
                            if (first == null) {
                                ToolExecResult(true, "No active Codespaces", "[CODESPACE_INSPECT (@$user)]: 0 Codespaces exist yet. Call codespace_ensure to create and start one automatically.")
                            } else {
                                val (url, ok) = if (first.state.equals("Available", true)) {
                                    container.remoteComputeManager.probeCodespaceDaemon(first.name, customBridge)
                                } else "" to false
                                ToolExecResult(
                                    true,
                                    "${first.displayName} (${first.state})",
                                    "[CODESPACE_INSPECT]: name=${first.name} display=${first.displayName} repo=${first.repository} branch=${first.branch} state=${first.state} machine=${first.machineName} idleTimeout=${first.idleTimeoutMinutes}m uncommitted=${first.hasUncommittedChanges} ahead=${first.aheadCount} behind=${first.behindCount} daemonReachable=$ok daemonUrl=$url webUrl=${first.webUrl}"
                                )
                            }
                        },
                        onFailure = { err ->
                            ToolExecResult(false, err.localizedMessage ?: "Inspect failed", "[CODESPACE_INSPECT ERROR]: ${err.localizedMessage}")
                        }
                    )
                } else {
                    container.remoteComputeManager.getCodespace(name).fold(
                        onSuccess = { cs ->
                            val (url, ok) = if (cs.state.equals("Available", true)) {
                                container.remoteComputeManager.probeCodespaceDaemon(cs.name, customBridge)
                            } else "" to false
                            ToolExecResult(
                                true,
                                "${cs.displayName} (${cs.state})",
                                "[CODESPACE_INSPECT]: name=${cs.name} display=${cs.displayName} repo=${cs.repository} branch=${cs.branch} state=${cs.state} machine=${cs.machineName} idleTimeout=${cs.idleTimeoutMinutes}m uncommitted=${cs.hasUncommittedChanges} ahead=${cs.aheadCount} behind=${cs.behindCount} daemonReachable=$ok daemonUrl=$url webUrl=${cs.webUrl}"
                            )
                        },
                        onFailure = { err ->
                            ToolExecResult(false, err.localizedMessage ?: "Inspect failed", "[CODESPACE_INSPECT ERROR]: ${err.localizedMessage}")
                        }
                    )
                }
            }

            "codespace_machines" -> {
                val defaultRepo = runCatching { container.preferencesStore.preferences.first().workspaceRepoFullName }.getOrDefault("")
                val repo = args.optString("repo").trim().ifBlank { defaultRepo }
                val branch = args.optString("branch", args.optString("ref")).trim()
                if (repo.isBlank()) {
                    ToolExecResult(false, "Repository missing", "[CODESPACE_MACHINES ERROR]: Provide owner/repo.")
                } else {
                    container.remoteComputeManager.listAvailableMachines(repo, branch).fold(
                        onSuccess = { machines ->
                            val out = if (machines.isEmpty()) {
                                "[CODESPACE_MACHINES $repo]: No machine specs returned."
                            } else {
                                buildString {
                                    append("[CODESPACE_MACHINES $repo]:\n")
                                    machines.forEach { m ->
                                        append("- ${m.name} (${m.displayName}): ${m.cpus} vCPU, ${m.memoryGb}GB RAM, ${m.storageGb}GB SSD, prebuild=${m.prebuildAvailable}\n")
                                    }
                                }
                            }
                            ToolExecResult(true, "${machines.size} machine tier(s)", out)
                        },
                        onFailure = { err ->
                            ToolExecResult(false, err.localizedMessage ?: "Machines lookup failed", "[CODESPACE_MACHINES ERROR]: ${err.localizedMessage}")
                        }
                    )
                }
            }


            "codespace_task_status" -> {
                val taskId = args.optString("taskId").trim()
                val tasks = runCatching { container.database.offloadedTaskDao().listActive() }.getOrDefault(emptyList())
                val entity = if (taskId.isNotBlank()) {
                    container.database.offloadedTaskDao().getById(taskId)
                } else {
                    tasks.firstOrNull()
                }
                if (entity == null) {
                    ToolExecResult(false, "No matching offloaded task", "[CODESPACE_TASK_STATUS]: No task found${if (taskId.isNotBlank()) " for id=$taskId" else ""}.")
                } else {
                    val daemonUrl = runCatching { container.preferencesStore.preferences.first().remoteCompanionUrl }.getOrDefault("")
                    val polled = container.codespaceWorkspaceManager.pollTaskDelta(entity.toDomain(), daemonUrl).getOrNull() ?: entity.toDomain()
                    container.offloadTaskCoordinator.saveTask(polled)
                    ToolExecResult(
                        success = true,
                        summary = "${polled.title}: ${polled.phase.label}",
                        outputForModel = "[CODESPACE_TASK_STATUS id=${polled.taskId} phase=${polled.phase.name} seq=${polled.seq}]: ${polled.reasoningSummary}\nVerification: ${polled.verification.summary}",
                        offloadedTask = polled
                    )
                }
            }

            "github_repo_tree" -> {
                val defaultRepo = runCatching { container.preferencesStore.preferences.first().workspaceRepoFullName }.getOrDefault("")
                val repo = args.optString("repo").trim().ifBlank { defaultRepo }
                val branch = args.optString("branch", "main").trim().ifBlank { "main" }
                if (repo.isBlank()) {
                    ToolExecResult(false, "Repository missing", "[GITHUB_REPO_TREE ERROR]: Provide owner/repo or initialize aio-workspace first.")
                } else {
                    container.codespaceWorkspaceManager.listRepoTree(repo, branch).fold(
                        onSuccess = { tree -> ToolExecResult(true, "Listed $repo tree", "[GITHUB_REPO_TREE $repo@$branch]:\n$tree") },
                        onFailure = { err -> ToolExecResult(false, err.localizedMessage ?: "GitHub tree error", "[GITHUB_REPO_TREE ERROR]: ${err.localizedMessage}") }
                    )
                }
            }

            "github_read_file" -> {
                val defaultRepo = runCatching { container.preferencesStore.preferences.first().workspaceRepoFullName }.getOrDefault("")
                val repo = args.optString("repo").trim().ifBlank { defaultRepo }
                val path = args.optString("path").trim()
                val ref = args.optString("ref", "main").trim().ifBlank { "main" }
                val reqStart = args.optInt("start_line", 0)
                val reqEnd = args.optInt("end_line", 0)
                if (repo.isBlank() || path.isBlank()) {
                    ToolExecResult(false, "Repo or path missing", "[GITHUB_READ_FILE ERROR]: Missing repo/path.")
                } else {
                    container.codespaceWorkspaceManager.readRepoFile(repo, path, ref).fold(
                        onSuccess = { rawBody ->
                            val normalized = rawBody.replace("\r\n", "\n")
                            val lines = normalized.lines()
                            val totalLines = lines.size.coerceAtLeast(1)
                            val outputText = if (reqStart > 0 || reqEnd > 0 || normalized.length > 6_000) {
                                val s = (if (reqStart > 0) reqStart else 1).coerceIn(1, totalLines)
                                val defaultEnd = s + 249
                                val e = (if (reqEnd > 0) reqEnd else defaultEnd).coerceIn(s, minOf(totalLines, s + 249))
                                buildString {
                                    for (ln in s..e) {
                                        append(ln).append(" | ").append(lines[ln - 1]).append('\n')
                                    }
                                    if (e < totalLines) {
                                        append("[More lines: L").append(e + 1).append('-').append(totalLines)
                                            .append(" — call github_read_file with start_line=").append(e + 1).append(']')
                                    } else {
                                        append("[EOF at line ").append(totalLines).append(']')
                                    }
                                }.take(6_500)
                            } else {
                                normalized
                            }
                            ToolExecResult(true, "Read $path ($totalLines lines)", "[GITHUB_READ_FILE $repo:$path ($totalLines lines)]:\n$outputText")
                        },
                        onFailure = { err -> ToolExecResult(false, err.localizedMessage ?: "GitHub read error", "[GITHUB_READ_FILE ERROR]: ${err.localizedMessage}") }
                    )
                }
            }

            "github_search_code" -> {
                val defaultRepo = runCatching { container.preferencesStore.preferences.first().workspaceRepoFullName }.getOrDefault("")
                val repo = args.optString("repo").trim().ifBlank { defaultRepo }
                val query = args.optString("query").trim()
                if (repo.isBlank() || query.isBlank()) {
                    ToolExecResult(false, "Repo or query missing", "[GITHUB_SEARCH_CODE ERROR]: Missing repo or query.")
                } else {
                    container.codespaceWorkspaceManager.searchRepoCode(repo, query).fold(
                        onSuccess = { hits -> ToolExecResult(true, "Searched $repo", "[GITHUB_SEARCH_CODE $repo '$query']:\n$hits") },
                        onFailure = { err -> ToolExecResult(false, err.localizedMessage ?: "GitHub search error", "[GITHUB_SEARCH_CODE ERROR]: ${err.localizedMessage}") }
                    )
                }
            }

            "github_list_repos" -> {
                val limit = args.optInt("limit", 20)
                container.codespaceWorkspaceManager.listRepositories(limit).fold(
                    onSuccess = { repos ->
                        val summary = if (repos.isEmpty()) {
                            "No repositories found for this GitHub account."
                        } else {
                            repos.joinToString("\n") { r ->
                                "- ${r.fullName} (${if (r.isPrivate) "private" else "public"}, default=${r.defaultBranch}) · ${r.htmlUrl}"
                            }
                        }
                        ToolExecResult(true, "Listed ${repos.size} repos", "[GITHUB_LIST_REPOS]:\n$summary")
                    },
                    onFailure = { err ->
                        ToolExecResult(false, err.localizedMessage ?: "List repos failed", "[GITHUB_LIST_REPOS ERROR]: ${err.localizedMessage}")
                    }
                )
            }

            "github_list_releases" -> {
                val defaultRepo = runCatching { container.preferencesStore.preferences.first().workspaceRepoFullName }.getOrDefault("")
                val repo = args.optString("repo").trim().ifBlank { defaultRepo }
                if (repo.isBlank()) {
                    ToolExecResult(false, "Repository missing", "[GITHUB_LIST_RELEASES ERROR]: Provide owner/repo or connect GitHub workspace first.")
                } else {
                    container.codespaceWorkspaceManager.listReleases(repo).fold(
                        onSuccess = { releases ->
                            val summary = if (releases.isEmpty()) {
                                "No releases published yet for $repo."
                            } else {
                                releases.joinToString("\n") { rel ->
                                    "- ${rel.tagName} (${rel.name})${if (rel.draft) " [draft]" else ""}${if (rel.prerelease) " [prerelease]" else ""} · assets=${rel.assetCount} · ${rel.htmlUrl}"
                                }
                            }
                            ToolExecResult(true, "Listed ${releases.size} releases", "[GITHUB_LIST_RELEASES $repo]:\n$summary")
                        },
                        onFailure = { err ->
                            ToolExecResult(false, err.localizedMessage ?: "GitHub releases error", "[GITHUB_LIST_RELEASES ERROR]: ${err.localizedMessage}")
                        }
                    )
                }
            }

            else -> ToolExecResult(false, "Unknown read tool: ${invocation.toolName}")
        }
    }

    suspend fun executeWriteOrExternalTool(
        invocation: AioToolInvocation,
        workspaceBackupJsonProvider: suspend () -> String = { "{}" },
        projectId: String = "ws_aio_dev",
        conversationId: String = "",
        attachments: List<com.example.ai.ChatAttachment> = emptyList(),
        isPlanMode: Boolean = false
    ): ToolExecResult {
        val args = when (val decision = authorizeAndGuard(invocation, projectId, isPlanMode, requireReadCategory = false)) {
            is GuardDecision.Denied -> return decision.result
            is GuardDecision.Allowed -> decision.args
        }

        return when (invocation.toolName) {
            "write_file" -> {
                val filePath = args.optString("path").ifBlank { args.optString("file_path") }.trim()
                val content = args.optString("content")
                val expectedHash = args.optString("expected_hash").ifBlank { args.optString("expectedHash") }.trim().ifBlank { null }
                val rewriteReason = args.optString("rewrite_reason")
                    .ifBlank { args.optString("rewriteReason") }
                    .ifBlank { args.optString("reason") }
                    .trim()
                    .ifBlank { null }
                val outcome = container.aioPatchEngine.writeFile(
                    projectId = projectId,
                    filePath = filePath,
                    newContent = content,
                    expectedHash = expectedHash,
                    rewriteReason = rewriteReason
                )
                val linkSuffix = if (outcome.success) {
                    val lineCount = content.lines().size
                    val lang = RepoMapBuilder.inferLanguage(outcome.filePath, content)
                    "\n[[DUSK_FILE:$projectId:${outcome.filePath}|$lineCount|$lang]]"
                } else ""
                val writtenSingle = if (outcome.success && outcome.status != "no_op") outcome.filePath else null
                ToolExecResult(
                    success = outcome.success,
                    summary = outcome.message.take(120),
                    outputForModel = outcome.toModelText() + linkSuffix,
                    patchedFilePath = writtenSingle,
                    patchedFilePaths = listOfNotNull(writtenSingle),
                    syntaxOk = outcome.syntaxOk
                )
            }

            "write_files_batch" -> {
                val filesArr = args.optJSONArray("files")
                if (filesArr == null || filesArr.length() == 0) {
                    ToolExecResult(false, "No files supplied", "[WRITE_FILES_BATCH ERROR]: Provide non-empty files array.")
                } else {
                    val maxBatch = 50
                    val totalCount = filesArr.length()
                    val execCount = minOf(totalCount, maxBatch)
                    val written = mutableListOf<String>()
                    val writtenPaths = mutableListOf<String>()
                    val failed = mutableListOf<String>()
                    val skippedPaths = mutableListOf<String>()
                    var lastWrittenPath: String? = null
                    for (i in 0 until execCount) {
                        val item = filesArr.optJSONObject(i) ?: continue
                        val fPath = item.optString("path").ifBlank { item.optString("file_path") }.trim()
                        val fContent = item.optString("content")
                        val fReason = item.optString("rewrite_reason").ifBlank { "Modular clean-architecture update" }.trim()
                        if (fPath.isBlank()) continue
                        val out = container.aioPatchEngine.writeFile(
                            projectId = projectId,
                            filePath = fPath,
                            newContent = fContent,
                            rewriteReason = fReason
                        )
                        if (out.success) {
                            lastWrittenPath = out.filePath
                            writtenPaths += out.filePath
                            val lang = RepoMapBuilder.inferLanguage(out.filePath, fContent)
                            written += "[[DUSK_FILE:$projectId:${out.filePath}|${fContent.lines().size}|$lang]]"
                        } else {
                            failed += "${out.filePath}: ${out.message}"
                        }
                    }
                    if (totalCount > maxBatch) {
                        for (i in maxBatch until totalCount) {
                            val item = filesArr.optJSONObject(i)
                            val fPath = item?.optString("path")?.ifBlank { item.optString("file_path") }?.trim().orEmpty()
                            if (fPath.isNotBlank()) skippedPaths += fPath else skippedPaths += "index_$i"
                        }
                    }
                    val allOk = written.isNotEmpty() && failed.isEmpty() && skippedPaths.isEmpty()
                    ToolExecResult(
                        success = written.isNotEmpty(),
                        summary = when {
                            skippedPaths.isNotEmpty() -> "Committed ${written.size}; skipped ${skippedPaths.size} over cap ($maxBatch)"
                            allOk -> "Committed ${written.size} modular file(s)"
                            else -> "Committed ${written.size}, failed ${failed.size}"
                        },
                        outputForModel = buildString {
                            append("[WRITE_FILES_BATCH ok=${written.size} failed=${failed.size} skipped=${skippedPaths.size}]:\n")
                            written.forEach { append(it).append('\n') }
                            failed.forEach { append("ERR ").append(it).append('\n') }
                            if (skippedPaths.isNotEmpty()) {
                                append("WARNING: Skipped ${skippedPaths.size} file(s) over batch limit of $maxBatch: ${skippedPaths.joinToString(", ")}\n")
                            }
                        },
                        patchedFilePath = lastWrittenPath,
                        patchedFilePaths = writtenPaths,
                        syntaxOk = failed.isEmpty()
                    )
                }
            }

            "dusk_scaffold" -> {
                val title = args.optString("title").trim().ifBlank { "AIO Project" }
                val rawTemplate = args.optString("template").trim()
                // Infer template from title when omitted — never default blindly to android Clean Architecture
                val template = rawTemplate.ifBlank {
                    when {
                        Regex("""\b(?:game|arcade|platformer|3d|three)\b""", RegexOption.IGNORE_CASE)
                            .containsMatchIn(title) -> "game"
                        Regex("""\b(?:android|kotlin|compose|gradle)\b""", RegexOption.IGNORE_CASE)
                            .containsMatchIn(title) -> "android"
                        else -> "web"
                    }
                }
                val existingFiles = runCatching {
                    container.aioSandboxVfs.readTextFilesForCompile(projectId)
                }.getOrDefault(emptyMap())
                val projectIsEmpty = existingFiles.isEmpty() ||
                    existingFiles.keys.all { it.startsWith(".aio/") || it.endsWith("ROADMAP.md") || it.endsWith("PLAN.md") }
                // Gate: refuse scaffold on non-empty projects or pure single-shot game/web titles without multi-file signal
                val multiFileHint = WorkModeResolver.shouldUseDuskScaffold(
                    prompt = "$title $template ${args.optString("reason")}",
                    projectIsEmpty = projectIsEmpty
                )
                val forceAllowed = template.equals("android", true) ||
                    template.equals("kotlin", true) ||
                    template.equals("compose", true) ||
                    args.optBoolean("force", false)
                if (!projectIsEmpty && !args.optBoolean("force", false)) {
                    ToolExecResult(
                        success = false,
                        summary = "Scaffold refused — project already has files",
                        outputForModel = "[DUSK_SCAFFOLD REFUSED]: Workspace is not empty (${existingFiles.size} file(s)). " +
                            "Use write_file / write_files_batch / patch_* on existing paths, or pass force=true only if you intentionally reset structure."
                    )
                } else if (!multiFileHint && !forceAllowed && WorkModeResolver.prefersSingleShotCreation(title)) {
                    ToolExecResult(
                        success = false,
                        summary = "Scaffold unnecessary for single-shot creation",
                        outputForModel = "[DUSK_SCAFFOLD SKIPPED]: This looks like a single playable web/game/motion artifact. " +
                            "Deliver one ```aio/html fence and verify with preview_verify instead of Clean Architecture scaffolding. " +
                            "Use dusk_scaffold only for empty multi-file Android/Kotlin/backend work (or pass force=true)."
                    )
                } else {
                    val prefs = runCatching { container.preferencesStore.preferences.first() }.getOrNull()
                    val storage = args.optString("storage").trim().ifBlank {
                        prefs?.defaultStorageBackend?.id ?: "dusk_local"
                    }
                    val createdPaths = container.aioSandboxVfs.scaffoldCleanProject(
                        projectId = projectId,
                        title = title,
                        templateType = template,
                        storageBackend = storage
                    )
                    createdPaths.forEach { rel ->
                        val content = container.aioSandboxVfs.readFileContent(projectId, rel)
                        if (content != null) {
                            container.projectFileCacheRepository.cacheFile(projectId, rel, content, markRead = true)
                        }
                    }
                    val manifest = container.aioSandboxVfs.readManifest(projectId)
                    val fileLinks = createdPaths.map { rel ->
                        val text = container.aioSandboxVfs.readFileContent(projectId, rel).orEmpty()
                        val lines = text.lines().size
                        val lang = RepoMapBuilder.inferLanguage(rel, text)
                        "[[DUSK_FILE:$projectId:$rel|$lines|$lang]]"
                    }.joinToString("\n")
                    ToolExecResult(
                        success = createdPaths.isNotEmpty(),
                        summary = "Scaffolded $title ($template, ${createdPaths.size} files)",
                        outputForModel = "[DUSK_SCAFFOLD OK project=$projectId template=$template storage=$storage files=${createdPaths.size}]:\n$fileLinks",
                        patchedFilePath = manifest?.entryPath ?: createdPaths.firstOrNull(),
                        patchedFilePaths = createdPaths
                    )
                }
            }

            "delete_file" -> {
                val targetPath = args.optString("path").ifBlank { args.optString("file_path") }.trim()
                val reason = args.optString("reason").trim().ifBlank { null }
                val outcome = container.aioPatchEngine.deleteFile(
                    projectId = projectId,
                    filePath = targetPath,
                    reason = reason
                )
                ToolExecResult(
                    success = outcome.success,
                    summary = outcome.message.take(120),
                    outputForModel = outcome.toModelText(),
                    syntaxOk = outcome.syntaxOk
                )
            }

            "move_file" -> {
                val srcPath = args.optString("source_path").ifBlank { args.optString("from") }.ifBlank { args.optString("path") }.trim()
                val dstPath = args.optString("dest_path").ifBlank { args.optString("to") }.trim()
                val overwrite = args.optBoolean("overwrite", false)
                val reason = args.optString("reason").trim().ifBlank { null }
                val outcome = container.aioPatchEngine.moveFile(
                    projectId = projectId,
                    sourcePath = srcPath,
                    destPath = dstPath,
                    overwrite = overwrite,
                    reason = reason
                )
                ToolExecResult(
                    success = outcome.success,
                    summary = outcome.message.take(120),
                    outputForModel = outcome.toModelText(),
                    patchedFilePath = if (outcome.success) outcome.filePath else null,
                    syntaxOk = outcome.syntaxOk
                )
            }

            "rollback_file" -> {
                val snapId = args.optString("snapshot_id").ifBlank { args.optString("snapshotId") }.trim().ifBlank { "latest" }
                val outcome = container.aioPatchEngine.rollbackFile(projectId, snapId)
                ToolExecResult(
                    success = outcome.success,
                    summary = outcome.message.take(120),
                    outputForModel = outcome.toModelText(),
                    patchedFilePath = if (outcome.success) outcome.filePath else null,
                    syntaxOk = outcome.syntaxOk
                )
            }

            "shell" -> {
                val cmd = args.optString("cmd").ifBlank { args.optString("command") }.trim()
                val res = container.aioLocalShellEngine.execute(projectId, cmd)
                ToolExecResult(
                    success = res.exitCode == 0,
                    summary = res.summary,
                    outputForModel = "[SHELL cwd=${res.currentCwd} exit=${res.exitCode}]:\n${res.output}"
                )
            }

            "todo_write" -> {
                val updated = autoTodoTracker.replaceFromJson(invocation.rawJson)
                val summary = AutoTodoParser.formatCompactStatus(updated) ?: "Checklist cleared"
                ToolExecResult(
                    success = true,
                    summary = summary,
                    outputForModel = AutoTodoParser.formatModelReceipt(updated)
                )
            }

            "plan_create" -> {
                val title = args.optString("plan_title").ifBlank { args.optString("title") }.trim().ifBlank { "Implementation Plan" }
                val planMd = args.optString("plan_markdown").ifBlank { args.optString("plan") }.trim()
                val points = PlanRoadmapManager.parsePointsFromToolJson(args.optJSONArray("points"))
                val res = container.planRoadmapManager.createPlan(
                    projectId = projectId,
                    pointsInput = points,
                    planTitle = title,
                    planMarkdown = planMd,
                    isPlanMode = isPlanMode
                )
                ToolExecResult(
                    success = res.ok,
                    summary = if (res.ok) "Created plan (${res.state.points.size} points)" else "Plan rejected",
                    outputForModel = res.message
                )
            }

            "plan_update" -> {
                val pointId = args.optString("id").ifBlank { args.optString("point_id", "P1") }.trim()
                val action = args.optString("action", "status").trim()
                val rawStatus = args.optString("status").trim().lowercase()
                val requestedStatus = when (rawStatus) {
                    "done", "completed", "x" -> PlanPointStatus.DONE
                    "in_progress", "active", "/" -> PlanPointStatus.IN_PROGRESS
                    "blocked", "!" -> PlanPointStatus.BLOCKED
                    "skipped", "-" -> PlanPointStatus.SKIPPED
                    "pending", " " -> PlanPointStatus.PENDING
                    else -> null
                }
                val newTitle = args.optString("title").trim().ifBlank { null }
                val newCheck = args.optString("check").ifBlank { args.optString("check_hint") }.trim().ifBlank { null }
                val newDeliverable = args.optString("deliverable").trim().ifBlank { null }
                val reason = args.optString("reason").trim()
                val evidence = args.optString("evidence").trim()
                val insertAfterId = args.optString("insert_after").trim().ifBlank { null }
                val newIndex = if (args.has("index")) args.optInt("index") else null

                val res = container.planRoadmapManager.updatePlanPoint(
                    projectId = projectId,
                    pointId = pointId,
                    action = action,
                    requestedStatus = requestedStatus,
                    newTitle = newTitle,
                    newCheckHint = newCheck,
                    newDeliverable = newDeliverable,
                    reason = reason,
                    evidence = evidence,
                    insertAfterId = insertAfterId,
                    newIndex = newIndex,
                    verificationCheck = { pt ->
                        val cmdToRun = pt.checkHint.trim().ifBlank { "aio check" }
                        if (cmdToRun.lowercase().startsWith("aio plan")) {
                            false to "Recursive 'aio plan' check not allowed"
                        } else {
                            val shellCheck = container.aioLocalShellEngine.execute(projectId, cmdToRun)
                            if (shellCheck.exitCode == 0 && (evidence.isNotBlank() || shellCheck.output.isNotBlank())) {
                                true to (evidence.ifBlank { "${cmdToRun}: ${shellCheck.summary}" })
                            } else {
                                false to shellCheck.output.lineSequence().firstOrNull()?.take(180)
                                    .orEmpty().ifBlank { shellCheck.summary.ifBlank { "Check '$cmdToRun' failed" } }
                            }
                        }
                    }
                )
                ToolExecResult(
                    success = res.ok,
                    summary = res.message.take(120),
                    outputForModel = "[PLAN_UPDATE ${if (res.ok) "OK" else "REJECTED"}]: ${res.message}\n\n${container.planRoadmapManager.formatRoadmapForDisplay(res.state)}"
                )
            }

            "apply_patch" -> {
                val filePath = args.optString("file_path").ifBlank { args.optString("path") }.trim()
                val oldStr = args.optString("old_string").ifBlank { args.optString("oldString") }
                val newStr = if (args.has("new_string")) args.optString("new_string") else args.optString("newString")
                val replaceAll = args.optBoolean("replace_all", args.optBoolean("replaceAll", false))
                val expectedHash = args.optString("expected_hash").ifBlank { args.optString("expectedHash") }.trim().ifBlank { null }
                val reason = args.optString("reason").trim().ifBlank { null }
                val outcome = container.aioPatchEngine.applyPatch(
                    projectId = projectId,
                    filePath = filePath,
                    oldString = oldStr,
                    newString = newStr,
                    replaceAll = replaceAll,
                    expectedHash = expectedHash,
                    reason = reason
                )
                ToolExecResult(
                    success = outcome.success,
                    summary = outcome.message.take(120),
                    outputForModel = outcome.toModelText(),
                    patchedFilePath = if (outcome.success && outcome.status != "no_op") outcome.filePath else null,
                    syntaxOk = outcome.syntaxOk
                )
            }

            "apply_patch_hunks" -> {
                val filePath = args.optString("file_path").ifBlank { args.optString("path") }.trim()
                val hunks = AioPatchEngine.parseHunksJson(args.optJSONArray("hunks"))
                val expectedHash = args.optString("expected_hash").ifBlank { args.optString("expectedHash") }.trim().ifBlank { null }
                val dryRun = args.optBoolean("dry_run", args.optBoolean("dryRun", false))
                val reason = args.optString("reason").trim().ifBlank { null }
                val outcome = container.aioPatchEngine.applyPatchHunks(
                    projectId = projectId,
                    filePath = filePath,
                    hunks = hunks,
                    expectedHash = expectedHash,
                    dryRun = dryRun,
                    reason = reason
                )
                ToolExecResult(
                    success = outcome.success,
                    summary = outcome.message.take(120),
                    outputForModel = outcome.toModelText(),
                    patchedFilePath = if (outcome.success && !dryRun && outcome.status != "no_op") outcome.filePath else null,
                    syntaxOk = outcome.syntaxOk
                )
            }

            "patch_symbol" -> {
                val filePath = args.optString("file_path").ifBlank { args.optString("path") }.trim()
                val symbol = args.optString("symbol").trim()
                val oldStr = args.optString("old_string").ifBlank { args.optString("oldString") }
                val newStr = if (args.has("new_string")) args.optString("new_string") else args.optString("newString")
                val expectedHash = args.optString("expected_hash").ifBlank { args.optString("expectedHash") }.trim().ifBlank { null }
                val reason = args.optString("reason").trim().ifBlank { null }
                val allowIdChange = args.optBoolean("allow_identity_change", false)
                val outcome = container.aioPatchEngine.patchSymbol(
                    projectId = projectId,
                    filePath = filePath,
                    symbolName = symbol,
                    oldString = oldStr,
                    newString = newStr,
                    expectedHash = expectedHash,
                    reason = reason,
                    allowIdentityChange = allowIdChange
                )
                ToolExecResult(
                    success = outcome.success,
                    summary = outcome.message.take(120),
                    outputForModel = outcome.toModelText(),
                    patchedFilePath = if (outcome.success && outcome.status != "no_op") outcome.filePath else null,
                    syntaxOk = outcome.syntaxOk
                )
            }

            "patch_region" -> {
                val filePath = args.optString("file_path").ifBlank { args.optString("path") }.trim()
                val s = args.optInt("start_line", args.optInt("startLine", 1)).coerceAtLeast(1)
                val e = args.optInt("end_line", args.optInt("endLine", s)).coerceAtLeast(s)
                val oldStr = args.optString("old_string").ifBlank { args.optString("oldString") }
                val newStr = if (args.has("new_string")) args.optString("new_string") else args.optString("newString")
                val expectedHash = args.optString("expected_hash").ifBlank { args.optString("expectedHash") }.trim().ifBlank { null }
                val reason = args.optString("reason").trim().ifBlank { null }
                val allowIdChange = args.optBoolean("allow_identity_change", false)
                val outcome = container.aioPatchEngine.patchRegion(
                    projectId = projectId,
                    filePath = filePath,
                    startLine = s,
                    endLine = e,
                    oldString = oldStr,
                    newString = newStr,
                    expectedHash = expectedHash,
                    reason = reason,
                    allowIdentityChange = allowIdChange
                )
                ToolExecResult(
                    success = outcome.success,
                    summary = outcome.message.take(120),
                    outputForModel = outcome.toModelText(),
                    patchedFilePath = if (outcome.success && outcome.status != "no_op") outcome.filePath else null,
                    syntaxOk = outcome.syntaxOk
                )
            }

            "save_memory" -> {
                val title = args.optString("title").trim()
                val content = args.optString("content").trim()
                val type = args.optString("type", "fact").trim()
                val tagsArr = args.optJSONArray("tags")
                val tags = buildList {
                    if (tagsArr != null) {
                        for (i in 0 until tagsArr.length()) {
                            tagsArr.optString(i).trim().takeIf { it.isNotBlank() }?.let { add(it) }
                        }
                    } else {
                        args.optString("tags").split(",").map { it.trim() }.filter { it.isNotBlank() }.forEach { add(it) }
                    }
                }
                val saved = container.projectMemoryBank.saveMemory(
                    projectId = projectId,
                    title = title,
                    content = content,
                    type = type,
                    tags = tags
                )
                ToolExecResult(
                    success = true,
                    summary = "Saved memory: ${saved.title}",
                    outputForModel = "[SAVE_MEMORY OK id=${saved.id} type=${saved.type} title=\"${saved.title}\"]: Stored in Project Memory Bank and MEMORY.md index."
                )
            }

            "bootstrap_index", "update_index" -> {
                val reqPath = args.optString("path").ifBlank { args.optString("file_path") }.trim()
                val embed = args.optBoolean("embed", true)
                val targetFile = if (reqPath.isNotBlank()) {
                    container.projectFileCacheRepository.getCached(projectId, reqPath)
                } else {
                    container.projectFileCacheRepository.listProjectFiles(projectId).firstOrNull()
                }
                if (targetFile == null) {
                    ToolExecResult(false, "No cached file found for indexing", "[${invocation.toolName.uppercase()} ERROR]: Target file not found in project cache.")
                } else {
                    val prevDoc = AioIndexEngine.loadIndexForFile(container.database, projectId, targetFile.path, targetFile.content)
                    val rawCategories = args.optJSONArray("categories")
                    if (rawCategories != null) {
                        val invalidCats = buildList {
                            for (i in 0 until rawCategories.length()) {
                                val cat = rawCategories.optString(i)
                                if (!AioIndexEngine.isValidCategory(cat)) add(cat)
                            }
                        }
                        if (invalidCats.isNotEmpty()) {
                            return ToolExecResult(
                                success = false,
                                summary = "CATEGORY_UNKNOWN: ${invalidCats.joinToString()}",
                                outputForModel = "[${invocation.toolName.uppercase()} ERROR code=CATEGORY_UNKNOWN]: Unsupported category prefix(es): ${invalidCats.joinToString()}. Allowed roots: ${AioIndexEngine.VALID_CATEGORY_ROOTS.joinToString()}"
                            )
                        }
                    }

                    val initialDoc = AioIndexEngine.buildIndex(
                        filePath = targetFile.path,
                        rawContent = targetFile.content,
                        existingContract = prevDoc?.featureContract.orEmpty(),
                        existingIdentity = prevDoc?.identityLock
                    )
                    val updatedSource = if (embed) {
                        AioIndexEngine.embedIndexInSource(targetFile.path, targetFile.content, initialDoc)
                    } else {
                        targetFile.content
                    }
                    val cached = if (updatedSource != targetFile.content) {
                        container.projectFileCacheRepository.cacheFile(projectId, targetFile.path, updatedSource, markRead = true)
                    } else {
                        targetFile
                    }
                    val finalDoc = AioIndexEngine.extractEmbeddedIndex(cached.content)
                        ?: AioIndexEngine.buildIndex(
                            filePath = cached.path,
                            rawContent = cached.content,
                            existingContract = initialDoc.featureContract,
                            existingIdentity = initialDoc.identityLock
                        )
                    AioIndexEngine.persistIndexToCache(container.database, projectId, finalDoc)
                    ToolExecResult(
                        success = true,
                        summary = "Indexed ${cached.path} (${finalDoc.coveragePercent}% coverage, ${finalDoc.entries.size} entries)",
                        outputForModel = "[${invocation.toolName.uppercase()} OK path=\"${cached.path}\" hash=${cached.contentHash} coverage=${finalDoc.coveragePercent}% entries=${finalDoc.entries.size}]:\n" +
                            finalDoc.entries.take(40).joinToString("\n") { "- [${it.category}] ${it.name} (L${it.startLine}-${it.endLine}): ${it.summary}" },
                        patchedFilePath = if (updatedSource != targetFile.content) cached.path else null
                    )
                }
            }

            "generate_vector_icon", "generate_css_icon" -> {
                val iconName = args.optString("name", "app_icon").trim().ifBlank { "app_icon" }
                val iconType = args.optString("type", if (invocation.toolName == "generate_css_icon") "css" else "svg").trim().lowercase()
                val iconStyle = args.optString("style", "modern").trim()
                val iconSize = args.optString("size", "48px").trim()
                val prompt = args.optString("prompt", iconName).trim()

                val generatedCode = AioVectorIconGenerator.generate(
                    name = iconName,
                    type = iconType,
                    style = iconStyle,
                    size = iconSize,
                    prompt = prompt
                )

                ToolExecResult(
                    success = true,
                    summary = "Generated $iconType icon \"$iconName\" ($iconSize)",
                    outputForModel = "[GENERATE_VECTOR_ICON name=$iconName type=$iconType size=$iconSize prompt=\"$prompt\"]:\n$generatedCode"
                )
            }

            "generate_image", "create_image", "image_generation" -> {
                val prompt = args.optString("prompt")
                    .ifBlank { args.optString("description") }
                    .ifBlank { args.optString("query") }
                    .trim()
                if (prompt.isBlank()) {
                    ToolExecResult(
                        success = false,
                        summary = "Missing image prompt",
                        outputForModel = "[GENERATE_IMAGE ERROR]: Image prompt was empty."
                    )
                } else {
                    val aspectRatio = args.optString("aspectRatio", "1:1").ifBlank { "1:1" }
                    val prefs = runCatching { container.preferencesStore.preferences.first() }.getOrNull()
                    val isWebSession = prefs?.geminiConnectionMode == com.example.data.local.GeminiConnectionMode.WEB_SESSION
                    val allowThirdPartyFallback = prefs?.allowPollinationsImageFallback == true
                    val hasGeminiKey = container.keyVault.getKey(com.example.core.security.SecretProviderKey.GEMINI).isNotBlank()
                    val discoveredGeminiImageModel = runCatching {
                        container.geminiAdapter.discoverModels(forceRefresh = false).getOrNull()?.firstOrNull {
                            com.example.ai.ModelCapability.IMAGE_GEN in it.capabilities
                        }?.id
                    }.getOrNull()?.takeIf { it.isNotBlank() }

                    data class ImageCandidate(
                        val modelId: String,
                        val providerLabel: String,
                        val runner: suspend () -> Result<Bitmap>
                    )

                    val candidates = buildList {
                        if (!isWebSession || hasGeminiKey) {
                            val primaryModel = discoveredGeminiImageModel ?: "gemini-3-pro-image"
                            add(
                                ImageCandidate(
                                    modelId = primaryModel,
                                    providerLabel = "gemini",
                                    runner = {
                                        container.geminiAdapter.generateOrEditImage(
                                            prompt = prompt,
                                            modelName = primaryModel,
                                            resolution = "1K",
                                            aspectRatioLabel = aspectRatio
                                        )
                                    }
                                )
                            )
                        }
                        if (allowThirdPartyFallback) {
                            add(
                                ImageCandidate(
                                    modelId = "pollinations-flux",
                                    providerLabel = "pollinations.ai",
                                    runner = { container.pollinationsAdapter.generateImage(prompt = prompt, model = "flux") }
                                )
                            )
                            add(
                                ImageCandidate(
                                    modelId = "pollinations-turbo",
                                    providerLabel = "pollinations.ai",
                                    runner = { container.pollinationsAdapter.generateImage(prompt = prompt, model = "turbo") }
                                )
                            )
                        }
                    }

                    if (candidates.isEmpty()) {
                        ToolExecResult(
                            success = false,
                            summary = "No image provider configured",
                            outputForModel = "[GENERATE_IMAGE ERROR]: Web-session mode has no Gemini API image key configured and third-party Pollinations.ai fallback is disabled. Configure a Gemini API key or enable 'Third-party media fallback' in Settings > AI."
                        )
                    } else {
                        var verifiedBitmap: Bitmap? = null
                        var usedModelId = ""
                        var usedProvider = ""
                        var lastErr: Throwable? = null
                        for (candidate in candidates) {
                            val attempt = runCatching { candidate.runner() }.getOrElse { Result.failure(it) }
                            val bmp = attempt.getOrNull()
                            if (bmp != null && isVerifiedVisualBitmap(bmp)) {
                                verifiedBitmap = bmp
                                usedModelId = candidate.modelId
                                usedProvider = candidate.providerLabel
                                break
                            } else {
                                lastErr = attempt.exceptionOrNull()
                                    ?: IllegalStateException("Generated image failed visual integrity verification")
                            }
                        }

                        if (verifiedBitmap != null) {
                            val id = "img_${UUID.randomUUID().toString().take(8)}"
                            val file = withContext(Dispatchers.IO) {
                                container.audioMediaHelper.saveBitmapAsset(verifiedBitmap, id)
                            }
                            val workspaceId = prefs?.activeWorkspaceId?.ifBlank { "ws_aio_dev" } ?: "ws_aio_dev"
                            runCatching {
                                container.database.creativeAssetDao().upsert(
                                    CreativeAssetEntity(
                                        id = id,
                                        workspaceId = workspaceId,
                                        mediaType = "IMAGE",
                                        title = prompt.take(40),
                                        prompt = prompt,
                                        modelId = usedModelId,
                                        filePath = file.absolutePath,
                                        metadataJson = """{"provider":"$usedProvider","model":"$usedModelId","resolution":"1K","aspectRatio":"$aspectRatio","verified":true}"""
                                    )
                                )
                            }
                            ToolExecResult(
                                success = true,
                                summary = "Generated image via $usedProvider ($usedModelId)",
                                outputForModel = "[GENERATE_IMAGE SUCCESS provider=$usedProvider model=$usedModelId path=${file.absolutePath} webviewUrl=https://aio.ark.local/aio-media/${file.name}]: Verified visual output (${verifiedBitmap.width}x${verifiedBitmap.height}) for \"$prompt\". Use markdown `![Artwork](aio-media://${file.absolutePath})` in chat or `https://aio.ark.local/aio-media/${file.name}` inside WebView HTML/Three.js.",
                                mediaPaths = listOf(file.absolutePath)
                            )
                        } else {
                            val hint = if (!allowThirdPartyFallback) {
                                " Enable 'Third-party media fallback' in Settings > AI to allow Pollinations.ai when Gemini image generation is unavailable."
                            } else ""
                            ToolExecResult(
                                success = false,
                                summary = "Image generation unavailable",
                                outputForModel = "[GENERATE_IMAGE ERROR]: Visual generators failed (${lastErr?.message?.take(100) ?: "unavailable"}).$hint"
                            )
                        }
                    }
                }
            }

            "generate_voice_audio", "text_to_speech", "synthesize_voice" -> {
                val script = args.optString("text")
                    .ifBlank { args.optString("script") }
                    .ifBlank { args.optString("prompt") }
                    .trim()
                if (script.isBlank()) {
                    ToolExecResult(
                        success = false,
                        summary = "Missing spoken text",
                        outputForModel = "[GENERATE_VOICE_AUDIO ERROR]: Text to speak was empty."
                    )
                } else {
                    val prefs = runCatching { container.preferencesStore.preferences.first() }.getOrNull()
                    val requestedVoice = args.optString("voice").trim()
                        .ifBlank { prefs?.geminiVoiceName?.ifBlank { "Aoede" } ?: "Aoede" }
                    val id = "voice_${UUID.randomUUID().toString().take(8)}"
                    val outFile = File(container.audioMediaHelper.assetDir, "$id.wav")

                    val isWeb = prefs?.geminiConnectionMode == com.example.data.local.GeminiConnectionMode.WEB_SESSION
                    val cloudBytes = if (isWeb && container.keyVault.getKey(com.example.core.security.SecretProviderKey.GEMINI).isBlank()) {
                        null
                    } else {
                        runCatching {
                            container.geminiAdapter.synthesizeSpeech(script, requestedVoice).getOrNull()
                        }.getOrNull()
                    }
                    val validCloudBytes = cloudBytes?.takeIf { it.size > 512 }
                    val usedCloudTts = validCloudBytes != null

                    val savedOk = withContext(Dispatchers.IO) {
                        if (validCloudBytes != null) {
                            container.audioMediaHelper.saveBinaryAsset(validCloudBytes, "$id.wav")
                            outFile.exists() && outFile.length() > 512L
                        } else {
                            container.universalVoiceEngine.synthesizeToWavFile(script, outFile)
                        }
                    }

                    if (savedOk && outFile.exists() && outFile.length() > 512L) {
                        val engineName = if (usedCloudTts) "gemini_tts" else "android_local_tts"
                        val actualVoice = if (usedCloudTts) requestedVoice else "device_default"
                        val workspaceId = prefs?.activeWorkspaceId?.ifBlank { "ws_aio_dev" } ?: "ws_aio_dev"
                        runCatching {
                            container.database.creativeAssetDao().upsert(
                                CreativeAssetEntity(
                                    id = id,
                                    workspaceId = workspaceId,
                                    mediaType = "AUDIO",
                                    title = "Voice: ${script.take(32)}",
                                    prompt = script,
                                    modelId = engineName,
                                    filePath = outFile.absolutePath,
                                    metadataJson = """{"kind":"voice","engine":"$engineName","voice":"$actualVoice","requestedVoice":"$requestedVoice","verified":true}"""
                                )
                            )
                        }
                        val fallbackNote = if (usedCloudTts) {
                            "Synthesized verified voice audio (gemini_tts · $actualVoice)"
                        } else {
                            "Synthesized via on-device Android TTS fallback (android_local_tts; cloud Gemini TTS unavailable)"
                        }
                        ToolExecResult(
                            success = true,
                            summary = fallbackNote,
                            outputForModel = "[GENERATE_VOICE_AUDIO SUCCESS engine=$engineName voice=$actualVoice path=${outFile.absolutePath} webviewUrl=https://aio.ark.local/aio-media/${outFile.name}]: $fallbackNote (${outFile.length()} bytes). Use `[Voice](aio-audio://${outFile.absolutePath})` in chat or `https://aio.ark.local/aio-media/${outFile.name}` in WebView `<audio>`.",
                            audioPaths = listOf(outFile.absolutePath)
                        )
                    } else {
                        ToolExecResult(
                            success = false,
                            summary = "Voice synthesis unavailable on this device",
                            outputForModel = "[GENERATE_VOICE_AUDIO ERROR]: Could not write verified voice audio file."
                        )
                    }
                }
            }

            "generate_music_track", "compose_song", "create_song", "generate_song" -> {
                val title = args.optString("title").trim().ifBlank { "AIO Studio Track" }
                val prompt = args.optString("prompt").trim().ifBlank { title }
                val style = args.optString("style", "synthwave").trim().ifBlank { "synthwave" }
                val bpm = args.optInt("bpm", 112).coerceIn(68, 172)
                val bars = args.optInt("bars", 8).coerceIn(4, 16)
                val key = args.optString("key", "Am").trim().ifBlank { "Am" }

                val id = "song_${UUID.randomUUID().toString().take(8)}"
                val outFile = File(container.audioMediaHelper.assetDir, "$id.wav")
                val synthesized = withContext(Dispatchers.IO) {
                    runCatching {
                        AioSongSynthesizer.synthesizeTrackToFile(
                            spec = AioSongSynthesizer.SongSpec(
                                title = title,
                                prompt = prompt,
                                style = style,
                                bpm = bpm,
                                bars = bars,
                                key = key
                            ),
                            outFile = outFile
                        )
                    }.getOrNull()
                }
                val headerOk = synthesized != null && synthesized.exists() && synthesized.length() > 2048L &&
                    runCatching {
                        synthesized.inputStream().use { ins ->
                            val hdr = ByteArray(4)
                            ins.read(hdr) == 4 && String(hdr, Charsets.US_ASCII) == "RIFF"
                        }
                    }.getOrDefault(false)

                if (headerOk) {
                    val workspaceId = runCatching {
                        container.preferencesStore.preferences.first().activeWorkspaceId
                    }.getOrDefault("ws_aio_dev")
                    runCatching {
                        container.database.creativeAssetDao().upsert(
                            CreativeAssetEntity(
                                id = id,
                                workspaceId = workspaceId,
                                mediaType = "AUDIO",
                                title = title.take(44),
                                prompt = "$style · $bpm BPM · $key — $prompt",
                                modelId = "procedural_synth_wav",
                                filePath = synthesized.absolutePath,
                                metadataJson = """{"kind":"music","engine":"procedural_synth_wav","style":"$style","bpm":$bpm,"bars":$bars,"key":"$key","verified":true}"""
                            )
                        )
                    }
                    ToolExecResult(
                        success = true,
                        summary = "Synthesized procedural WAV ($bpm BPM $style, offline synth)",
                        outputForModel = "[GENERATE_MUSIC_TRACK SUCCESS engine=procedural_synth_wav path=${synthesized.absolutePath} webviewUrl=https://aio.ark.local/aio-media/${synthesized.name} title=\"$title\" bpm=$bpm style=$style key=$key]: Verified playable offline procedural WAV loop ready (AioSongSynthesizer procedural synth, not cloud AI music). Embed via `[${title}](aio-audio://${synthesized.absolutePath})` or `https://aio.ark.local/aio-media/${synthesized.name}`.",
                        audioPaths = listOf(synthesized.absolutePath)
                    )
                } else {
                    ToolExecResult(
                        success = false,
                        summary = "Music synthesis failed verification",
                        outputForModel = "[GENERATE_MUSIC_TRACK ERROR]: Generated WAV did not pass header/size verification."
                    )
                }
            }

            "codespace_ensure" -> {
                val defaultRepo = runCatching { container.preferencesStore.preferences.first().workspaceRepoFullName }.getOrDefault("")
                val repo = args.optString("repo").trim().ifBlank { defaultRepo }
                val branch = args.optString("branch", args.optString("ref")).trim()
                val machine = args.optString("machine").trim()
                val customBridge = runCatching { container.preferencesStore.preferences.first().remoteCompanionUrl }.getOrDefault("")
                container.codespaceWorkspaceManager.ensureCodespace(
                    ownerSlashRepo = repo,
                    ref = branch,
                    preferredMachine = machine,
                    autoStart = true,
                    waitMs = 12_000L,
                    customBridgeUrl = customBridge
                ).fold(
                    onSuccess = { out ->
                        if (out.codespace.repository.endsWith("/${WorkspaceTemplates.WORKSPACE_REPO_NAME}")) {
                            container.preferencesStore.setWorkspaceRepoState(out.codespace.repository, bootstrapped = true)
                        }
                        val cs = out.codespace
                        val msg = buildString {
                            append("[CODESPACE_ENSURE action=${out.actionTaken} state=${cs.state} daemonReachable=${out.daemonReachable}]: ")
                            append("${out.note}\n")
                            append("name=${cs.name} | display=${cs.displayName} | repo=${cs.repository} | branch=${cs.branch} | machine=${cs.machineName}\n")
                            append("webUrl=${cs.webUrl} | daemonUrl=${out.daemonUrl}")
                        }
                        ToolExecResult(true, "${cs.displayName} (${cs.state})", msg)
                    },
                    onFailure = { err ->
                        ToolExecResult(false, err.localizedMessage ?: "Could not ensure Codespace", "[CODESPACE_ENSURE ERROR]: ${err.localizedMessage}")
                    }
                )
            }

            "codespace_exec" -> {
                val taskType = args.optString("task", "shell").trim().ifBlank { "shell" }
                val payload = args.optString("payload").ifBlank { args.optString("command") }.ifBlank { args.optString("code") }.trim()
                val name = args.optString("name").trim()
                val defaultRepo = runCatching { container.preferencesStore.preferences.first().workspaceRepoFullName }.getOrDefault("")
                val repo = args.optString("repo").trim().ifBlank { defaultRepo }
                val cwd = args.optString("cwd").trim()
                val customBridge = runCatching { container.preferencesStore.preferences.first().remoteCompanionUrl }.getOrDefault("")
                container.codespaceWorkspaceManager.executeCommandInCodespace(
                    codespaceName = name,
                    ownerSlashRepo = repo,
                    taskType = taskType,
                    payload = payload,
                    cwd = cwd,
                    daemonBridgeUrl = customBridge
                ).fold(
                    onSuccess = { out -> ToolExecResult(true, "Executed in Codespace", "[CODESPACE_EXEC]:\n$out") },
                    onFailure = { err -> ToolExecResult(false, err.localizedMessage ?: "Codespace exec failed", "[CODESPACE_EXEC ERROR]: ${err.localizedMessage}") }
                )
            }

            "codespace_stop" -> {
                val name = args.optString("name").trim()
                if (name.isBlank()) {
                    ToolExecResult(false, "Missing Codespace name", "[CODESPACE_STOP ERROR]: Provide Codespace name.")
                } else {
                    container.remoteComputeManager.controlCodespace(name, "stop").fold(
                        onSuccess = { msg -> ToolExecResult(true, msg, "[CODESPACE_STOP]: $msg") },
                        onFailure = { err -> ToolExecResult(false, err.localizedMessage ?: "Stop failed", "[CODESPACE_STOP ERROR]: ${err.localizedMessage}") }
                    )
                }
            }

            "codespace_export" -> {
                val name = args.optString("name").trim()
                val createBranch = args.optBoolean("createBranch", true)
                if (name.isBlank()) {
                    ToolExecResult(false, "Missing Codespace name", "[CODESPACE_EXPORT ERROR]: Provide Codespace name.")
                } else {
                    container.remoteComputeManager.exportCodespaceChanges(name, createBranch).fold(
                        onSuccess = { msg -> ToolExecResult(true, msg, "[CODESPACE_EXPORT]: $msg") },
                        onFailure = { err -> ToolExecResult(false, err.localizedMessage ?: "Export failed", "[CODESPACE_EXPORT ERROR]: ${err.localizedMessage}") }
                    )
                }
            }

            "codespace_update" -> {
                val name = args.optString("name").trim()
                val displayName = args.optString("displayName", args.optString("display_name")).trim()
                val machine = args.optString("machine").trim()
                val timeout = if (args.has("idleTimeoutMinutes")) args.optInt("idleTimeoutMinutes")
                else if (args.has("idle_timeout_minutes")) args.optInt("idle_timeout_minutes")
                else null
                if (name.isBlank()) {
                    ToolExecResult(false, "Missing Codespace name", "[CODESPACE_UPDATE ERROR]: Provide Codespace name.")
                } else {
                    container.remoteComputeManager.updateCodespace(name, machine, displayName, timeout).fold(
                        onSuccess = { cs ->
                            ToolExecResult(true, "Updated ${cs.displayName}", "[CODESPACE_UPDATE]: ${cs.name} -> display=${cs.displayName}, machine=${cs.machineName}, idleTimeout=${cs.idleTimeoutMinutes}m")
                        },
                        onFailure = { err ->
                            ToolExecResult(false, err.localizedMessage ?: "Update failed", "[CODESPACE_UPDATE ERROR]: ${err.localizedMessage}")
                        }
                    )
                }
            }

            "drive_backup" -> {
                val tokenOutcome = acquireToken(listOf(GoogleWorkspaceScopes.DRIVE_FILE))
                when (tokenOutcome) {
                    is WorkspaceAuthOutcome.NeedsConsent -> ToolExecResult(
                        success = false,
                        summary = "Grant Drive permission to complete backup",
                        needsConsentSender = tokenOutcome.intentSender
                    )
                    is WorkspaceAuthOutcome.Unavailable -> ToolExecResult(false, tokenOutcome.reason)
                    is WorkspaceAuthOutcome.Authorized -> {
                        val fileName = args.optString("fileName").trim().ifBlank { "aio-workspace-backup.json" }
                        val payload = workspaceBackupJsonProvider()
                        GoogleWorkspaceClient.uploadDriveJsonBackup(
                            accessToken = tokenOutcome.accessToken,
                            httpClient = container.httpClient,
                            fileName = fileName,
                            jsonPayload = payload
                        ).fold(
                            onSuccess = { f -> ToolExecResult(true, "Saved ${f.name} to Google Drive") },
                            onFailure = { e ->
                                val msg = e.localizedMessage ?: "Drive backup failed"
                                if (GoogleWorkspaceClient.isApiActivationOrVerification403(msg)) {
                                    ToolExecResult(
                                        false,
                                        "Drive API blocked (403) — open Settings > Google Account to Save/Share Local Backup (.json) or enable Drive API."
                                    )
                                } else {
                                    ToolExecResult(false, msg)
                                }
                            }
                        )
                    }
                }
            }

            "drive_upload" -> {
                val tokenOutcome = acquireToken(listOf(GoogleWorkspaceScopes.DRIVE_FILE))
                when (tokenOutcome) {
                    is WorkspaceAuthOutcome.NeedsConsent -> ToolExecResult(
                        success = false,
                        summary = "Grant Drive permission to upload files",
                        needsConsentSender = tokenOutcome.intentSender
                    )
                    is WorkspaceAuthOutcome.Unavailable -> ToolExecResult(false, tokenOutcome.reason)
                    is WorkspaceAuthOutcome.Authorized -> {
                        var fileName = args.optString("fileName")
                            .ifBlank { args.optString("name") }
                            .trim()
                        val sourcePath = args.optString("source_path")
                            .ifBlank { args.optString("file_path") }
                            .ifBlank { args.optString("path") }
                            .trim()
                        val inlineText = args.optString("content")
                            .ifBlank { args.optString("text") }
                        val base64Raw = args.optString("base64_content")
                            .ifBlank { args.optString("base64") }
                            .trim()
                        val description = args.optString("description").trim()
                        var mimeType = args.optString("mimeType")
                            .ifBlank { args.optString("mime_type") }
                            .trim()

                        var resolvedBytes: ByteArray? = null
                        if (base64Raw.isNotBlank()) {
                            resolvedBytes = runCatching {
                                android.util.Base64.decode(
                                    base64Raw.substringAfter("base64,"),
                                    android.util.Base64.DEFAULT
                                )
                            }.getOrNull()
                        }
                        if (resolvedBytes == null && inlineText.isNotBlank()) {
                            resolvedBytes = inlineText.toByteArray(Charsets.UTF_8)
                        }
                        if (resolvedBytes == null && sourcePath.isNotBlank()) {
                            val matchingAtt = attachments.firstOrNull {
                                it.name.equals(sourcePath, ignoreCase = true) ||
                                    it.name.equals(sourcePath.substringAfterLast('/'), ignoreCase = true)
                            }
                            if (matchingAtt != null) {
                                resolvedBytes = matchingAtt.bytes ?: matchingAtt.textSnippet?.toByteArray(Charsets.UTF_8)
                                if (fileName.isBlank()) fileName = matchingAtt.name
                                if (mimeType.isBlank()) mimeType = matchingAtt.mimeType
                            }
                        }
                        if (resolvedBytes == null && sourcePath.isNotBlank()) {
                            val cached = runCatching {
                                container.projectFileCacheRepository.getCached(projectId, sourcePath)
                            }.getOrNull()
                            if (cached != null) {
                                resolvedBytes = cached.content.toByteArray(Charsets.UTF_8)
                                if (fileName.isBlank()) fileName = cached.path.substringAfterLast('/')
                            }
                        }
                        if (resolvedBytes == null && sourcePath.isNotBlank()) {
                            val safeFile = runCatching {
                                val candidate = File(sourcePath).canonicalFile
                                val filesRoot = container.appContext.filesDir.canonicalFile
                                val cacheRoot = container.appContext.cacheDir.canonicalFile
                                if ((candidate.path.startsWith(filesRoot.path + File.separator) ||
                                        candidate.path.startsWith(cacheRoot.path + File.separator)) &&
                                    candidate.exists() && candidate.isFile
                                ) candidate else null
                            }.getOrNull()
                            if (safeFile != null) {
                                resolvedBytes = safeFile.readBytes()
                                if (fileName.isBlank()) fileName = safeFile.name
                            }
                        }
                        if (resolvedBytes == null && attachments.isNotEmpty()) {
                            val chosen = attachments.firstOrNull {
                                fileName.isNotBlank() && it.name.equals(fileName, ignoreCase = true)
                            } ?: attachments.lastOrNull()
                            if (chosen != null) {
                                resolvedBytes = chosen.bytes ?: chosen.textSnippet?.toByteArray(Charsets.UTF_8)
                                if (fileName.isBlank()) fileName = chosen.name
                                if (mimeType.isBlank()) mimeType = chosen.mimeType
                            }
                        }
                        if (resolvedBytes == null && conversationId.isNotBlank()) {
                            val latestArt = runCatching {
                                container.database.localSourceArtifactDao().latestByConversation(conversationId)
                            }.getOrNull()
                            if (latestArt != null) {
                                resolvedBytes = latestArt.content.toByteArray(Charsets.UTF_8)
                                if (fileName.isBlank()) fileName = latestArt.label
                            }
                        }

                        val finalName = fileName.ifBlank {
                            sourcePath.substringAfterLast('/').ifBlank { "aio-upload.txt" }
                        }
                        val finalMime = mimeType.ifBlank { inferMimeTypeFromFileName(finalName) }
                        if (resolvedBytes == null || resolvedBytes.isEmpty()) {
                            ToolExecResult(
                                false,
                                "No file content found to upload — attach a file or pass content / source_path."
                            )
                        } else {
                            GoogleWorkspaceClient.uploadDriveFile(
                                accessToken = tokenOutcome.accessToken,
                                httpClient = container.httpClient,
                                fileName = finalName,
                                bytes = resolvedBytes,
                                mimeType = finalMime,
                                description = description
                            ).fold(
                                onSuccess = { f ->
                                    val linkNote = if (f.webViewLink.isNotBlank()) " (${f.webViewLink})" else ""
                                    ToolExecResult(true, "Uploaded ${f.name} to Google Drive$linkNote")
                                },
                                onFailure = { e ->
                                    val msg = e.localizedMessage ?: "Drive upload failed"
                                    if (GoogleWorkspaceClient.isApiActivationOrVerification403(msg)) {
                                        ToolExecResult(
                                            false,
                                            "Drive API blocked (403) — enable Google Drive API or re-grant Drive permission in Settings > Google Account."
                                        )
                                    } else {
                                        ToolExecResult(false, msg)
                                    }
                                }
                            )
                        }
                    }
                }
            }

            "docs_create" -> {
                val title = args.optString("title").trim().ifBlank { "AIO Document" }
                val body = args.optString("body").ifBlank { args.optString("content") }
                val tokenOutcome = acquireToken(GoogleWorkspaceScopes.DOCS_SCOPES)
                when (tokenOutcome) {
                    is WorkspaceAuthOutcome.NeedsConsent -> ToolExecResult(
                        success = false,
                        summary = "Grant Google Docs access to create documents",
                        needsConsentSender = tokenOutcome.intentSender
                    )
                    is WorkspaceAuthOutcome.Unavailable -> ToolExecResult(false, tokenOutcome.reason)
                    is WorkspaceAuthOutcome.Authorized -> {
                        GoogleWorkspaceClient.createGoogleDoc(
                            accessToken = tokenOutcome.accessToken,
                            httpClient = container.httpClient,
                            title = title,
                            initialBody = body
                        ).fold(
                            onSuccess = { doc ->
                                ToolExecResult(
                                    success = true,
                                    summary = "Created Google Doc \"${doc.title}\" (${doc.webUrl})"
                                )
                            },
                            onFailure = { e ->
                                val msg = e.localizedMessage ?: "Google Docs create failed"
                                if (GoogleWorkspaceClient.isApiActivationOrVerification403(msg)) {
                                    ToolExecResult(false, "Google Docs API blocked (403) — open Account & Connections to test or share Docs API access.")
                                } else {
                                    ToolExecResult(false, msg)
                                }
                            }
                        )
                    }
                }
            }

            "maps_directions" -> {
                val destination = args.optString("destination").ifBlank { args.optString("query") }.trim()
                val actionJson = JSONObject().apply {
                    put("type", "navigate_maps")
                    put("destination", destination)
                }.toString()
                val outcome = withContext(Dispatchers.Main) {
                    DeviceActionHelper.executeActionJson(container.appContext, actionJson)
                }
                ToolExecResult(outcome.launched, outcome.summary, needsPermission = outcome.requiredPermission)
            }

            "calendar_create" -> {
                val summary = args.optString("summary", "AIO Event")
                val startIso = args.optString("startIso")
                val endIso = args.optString("endIso")
                val description = args.optString("description")
                suspend fun launchNativeCalendarFallback(reasonPrefix: String): ToolExecResult {
                    val outcome = withContext(Dispatchers.Main) {
                        DeviceActionHelper.launchCalendarEvent(
                            context = container.appContext,
                            title = summary,
                            startIso = startIso.ifBlank { null },
                            durationMinutes = 60,
                            location = null,
                            description = description.ifBlank { null }
                        )
                    }
                    return ToolExecResult(outcome.launched, "$reasonPrefix — ${outcome.summary}")
                }

                val tokenOutcome = acquireToken(listOf(GoogleWorkspaceScopes.CALENDAR_EVENTS))
                when (tokenOutcome) {
                    is WorkspaceAuthOutcome.NeedsConsent -> ToolExecResult(
                        success = false,
                        summary = "Grant Google Calendar permission to create event",
                        needsConsentSender = tokenOutcome.intentSender
                    )
                    is WorkspaceAuthOutcome.Unavailable -> launchNativeCalendarFallback("Opened Calendar app")
                    is WorkspaceAuthOutcome.Authorized -> {
                        GoogleWorkspaceClient.createCalendarEvent(
                            accessToken = tokenOutcome.accessToken,
                            httpClient = container.httpClient,
                            summary = summary,
                            startIso = startIso,
                            endIso = endIso,
                            description = description
                        ).fold(
                            onSuccess = { ev -> ToolExecResult(true, "Added \"${ev.summary}\" to Google Calendar") },
                            onFailure = { e ->
                                val msg = e.localizedMessage ?: "Calendar create failed"
                                if (GoogleWorkspaceClient.isApiActivationOrVerification403(msg)) {
                                    launchNativeCalendarFallback("Calendar API blocked (403)")
                                } else {
                                    ToolExecResult(false, msg)
                                }
                            }
                        )
                    }
                }
            }

            "gmail_draft" -> {
                val to = args.optString("to")
                val subject = args.optString("subject")
                val body = args.optString("body")
                suspend fun launchNativeMailFallback(reasonPrefix: String): ToolExecResult {
                    val mailJson = JSONObject().apply {
                        put("type", "send_email")
                        put("to", to)
                        put("subject", subject)
                        put("body", body)
                    }.toString()
                    val outcome = withContext(Dispatchers.Main) {
                        DeviceActionHelper.executeActionJson(container.appContext, mailJson)
                    }
                    return ToolExecResult(outcome.launched, "$reasonPrefix — ${outcome.summary}")
                }

                val tokenOutcome = acquireToken(listOf(GoogleWorkspaceScopes.GMAIL_COMPOSE))
                when (tokenOutcome) {
                    is WorkspaceAuthOutcome.NeedsConsent -> ToolExecResult(
                        success = false,
                        summary = "Grant Gmail compose permission",
                        needsConsentSender = tokenOutcome.intentSender
                    )
                    is WorkspaceAuthOutcome.Unavailable -> launchNativeMailFallback("Opened device Email composer")
                    is WorkspaceAuthOutcome.Authorized -> {
                        GoogleWorkspaceClient.createGmailDraft(
                            accessToken = tokenOutcome.accessToken,
                            httpClient = container.httpClient,
                            to = to,
                            subject = subject,
                            body = body
                        ).fold(
                            onSuccess = { ToolExecResult(true, "Saved draft in Gmail") },
                            onFailure = { e ->
                                val msg = e.localizedMessage ?: "Gmail draft failed"
                                if (GoogleWorkspaceClient.isApiActivationOrVerification403(msg)) {
                                    launchNativeMailFallback("Gmail API blocked (403)")
                                } else {
                                    ToolExecResult(false, msg)
                                }
                            }
                        )
                    }
                }
            }

            "gmail_send" -> {
                val to = args.optString("to")
                val subject = args.optString("subject")
                val body = args.optString("body")
                suspend fun launchNativeMailFallback(reasonPrefix: String): ToolExecResult {
                    val mailJson = JSONObject().apply {
                        put("type", "send_email")
                        put("to", to)
                        put("subject", subject)
                        put("body", body)
                    }.toString()
                    val outcome = withContext(Dispatchers.Main) {
                        DeviceActionHelper.executeActionJson(container.appContext, mailJson)
                    }
                    return ToolExecResult(outcome.launched, "$reasonPrefix — ${outcome.summary}")
                }

                val tokenOutcome = acquireToken(listOf(GoogleWorkspaceScopes.GMAIL_COMPOSE))
                when (tokenOutcome) {
                    is WorkspaceAuthOutcome.NeedsConsent -> ToolExecResult(
                        success = false,
                        summary = "Grant Gmail send permission",
                        needsConsentSender = tokenOutcome.intentSender
                    )
                    is WorkspaceAuthOutcome.Unavailable -> launchNativeMailFallback("Opened device Email composer")
                    is WorkspaceAuthOutcome.Authorized -> {
                        GoogleWorkspaceClient.sendGmailMessage(
                            accessToken = tokenOutcome.accessToken,
                            httpClient = container.httpClient,
                            to = to,
                            subject = subject,
                            body = body
                        ).fold(
                            onSuccess = { ToolExecResult(true, "Email sent via Gmail") },
                            onFailure = { e ->
                                val msg = e.localizedMessage ?: "Gmail send failed"
                                if (GoogleWorkspaceClient.isApiActivationOrVerification403(msg)) {
                                    launchNativeMailFallback("Gmail API blocked (403)")
                                } else {
                                    ToolExecResult(false, msg)
                                }
                            }
                        )
                    }
                }
            }

            "codespace_action" -> {
                val name = args.optString("name").trim()
                val action = args.optString("action", "ensure").trim().lowercase()
                val defaultRepo = runCatching { container.preferencesStore.preferences.first().workspaceRepoFullName }.getOrDefault("")
                val repo = args.optString("repo").trim().ifBlank { defaultRepo }
                val branch = args.optString("ref").ifBlank { args.optString("branch") }.trim()
                val customBridge = runCatching { container.preferencesStore.preferences.first().remoteCompanionUrl }.getOrDefault("")
                when (action) {
                    "ensure", "create", "new" -> {
                        container.codespaceWorkspaceManager.ensureCodespace(
                            ownerSlashRepo = repo,
                            ref = branch,
                            autoStart = true,
                            waitMs = 12_000L,
                            customBridgeUrl = customBridge
                        ).fold(
                            onSuccess = { out ->
                                val cs = out.codespace
                                ToolExecResult(
                                    true,
                                    "${cs.displayName} (${cs.state})",
                                    "[CODESPACE_ACTION $action]: ${out.note} name=${cs.name} repo=${cs.repository} state=${cs.state} webUrl=${cs.webUrl} daemonUrl=${out.daemonUrl} daemonReachable=${out.daemonReachable}"
                                )
                            },
                            onFailure = { err ->
                                ToolExecResult(false, err.localizedMessage ?: "Codespace $action failed", "[CODESPACE_ACTION ERROR]: ${err.localizedMessage}")
                            }
                        )
                    }
                    "inspect" -> {
                        val targetName = name.ifBlank {
                            container.remoteComputeManager.refreshCodespaces().getOrNull()?.second?.firstOrNull()?.name.orEmpty()
                        }
                        if (targetName.isBlank()) {
                            ToolExecResult(false, "No Codespace found", "[CODESPACE_ACTION inspect]: No Codespace name found.")
                        } else {
                            container.remoteComputeManager.getCodespace(targetName).fold(
                                onSuccess = { cs ->
                                    ToolExecResult(true, "${cs.displayName} (${cs.state})", "[CODESPACE_ACTION inspect]: name=${cs.name} repo=${cs.repository} state=${cs.state} machine=${cs.machineName} webUrl=${cs.webUrl}")
                                },
                                onFailure = { err ->
                                    ToolExecResult(false, err.localizedMessage ?: "Inspect failed", "[CODESPACE_ACTION ERROR]: ${err.localizedMessage}")
                                }
                            )
                        }
                    }
                    "export" -> {
                        container.remoteComputeManager.exportCodespaceChanges(name, createBranch = true).fold(
                            onSuccess = { msg -> ToolExecResult(true, msg, "[CODESPACE_ACTION export]: $msg") },
                            onFailure = { err -> ToolExecResult(false, err.localizedMessage ?: "Export failed", "[CODESPACE_ACTION ERROR]: ${err.localizedMessage}") }
                        )
                    }
                    else -> {
                        val target = name.ifBlank { repo }
                        container.remoteComputeManager.controlCodespace(target, action).fold(
                            onSuccess = { msg -> ToolExecResult(true, msg, "[CODESPACE_ACTION $action]: $msg") },
                            onFailure = { err -> ToolExecResult(false, err.localizedMessage ?: "Codespace command failed", "[CODESPACE_ACTION ERROR]: ${err.localizedMessage}") }
                        )
                    }
                }
            }

            "github_create_repo" -> {
                val name = args.optString("name").trim()
                val description = args.optString("description", "Created by AIO Mobile")
                val isPrivate = args.optBoolean("private", true)
                container.codespaceWorkspaceManager.createRepository(name, description, isPrivate).fold(
                    onSuccess = { repo -> ToolExecResult(true, "Created ${if (repo.isPrivate) "private" else "public"} repo ${repo.fullName} (${repo.htmlUrl})") },
                    onFailure = { err -> ToolExecResult(false, err.localizedMessage ?: "Failed to create repository") }
                )
            }

            "github_delete_repo" -> {
                val repo = args.optString("repo").trim()
                container.codespaceWorkspaceManager.deleteRepository(repo).fold(
                    onSuccess = { msg -> ToolExecResult(true, msg) },
                    onFailure = { err -> ToolExecResult(false, err.localizedMessage ?: "Failed to delete repository") }
                )
            }

            "github_write_file" -> {
                val defaultRepo = runCatching { container.preferencesStore.preferences.first().workspaceRepoFullName }.getOrDefault("")
                val repo = args.optString("repo").trim().ifBlank { defaultRepo }
                val path = args.optString("path").trim()
                val content = args.optString("content")
                val branch = args.optString("branch").trim()
                val message = args.optString("message").trim()
                container.codespaceWorkspaceManager.writeRepoFile(repo, path, content, branch, message).fold(
                    onSuccess = { msg -> ToolExecResult(true, msg) },
                    onFailure = { err -> ToolExecResult(false, err.localizedMessage ?: "Failed to write repository file") }
                )
            }

            "github_create_branch" -> {
                val defaultRepo = runCatching { container.preferencesStore.preferences.first().workspaceRepoFullName }.getOrDefault("")
                val repo = args.optString("repo").trim().ifBlank { defaultRepo }
                val branch = args.optString("branch").trim()
                val fromBranch = args.optString("from").trim()
                container.codespaceWorkspaceManager.createBranch(repo, branch, fromBranch).fold(
                    onSuccess = { msg -> ToolExecResult(true, msg) },
                    onFailure = { err -> ToolExecResult(false, err.localizedMessage ?: "Failed to create branch") }
                )
            }

            "github_create_pr" -> {
                val defaultRepo = runCatching { container.preferencesStore.preferences.first().workspaceRepoFullName }.getOrDefault("")
                val repo = args.optString("repo").trim().ifBlank { defaultRepo }
                val title = args.optString("title").trim()
                val head = args.optString("head").trim()
                val base = args.optString("base").trim()
                val body = args.optString("body")
                container.codespaceWorkspaceManager.createPullRequest(repo, title, head, base, body).fold(
                    onSuccess = { msg -> ToolExecResult(true, msg) },
                    onFailure = { err -> ToolExecResult(false, err.localizedMessage ?: "Failed to open pull request") }
                )
            }

            "github_trigger_workflow" -> {
                val defaultRepo = runCatching { container.preferencesStore.preferences.first().workspaceRepoFullName }.getOrDefault("")
                val repo = args.optString("repo").trim().ifBlank { defaultRepo }
                val workflow = args.optString("workflow").trim()
                val ref = args.optString("ref").trim()
                val inputs = args.optJSONObject("inputs")
                container.codespaceWorkspaceManager.triggerWorkflow(repo, workflow, ref, inputs).fold(
                    onSuccess = { msg -> ToolExecResult(true, msg) },
                    onFailure = { err -> ToolExecResult(false, err.localizedMessage ?: "Failed to dispatch workflow") }
                )
            }

            "github_create_release" -> {
                val defaultRepo = runCatching { container.preferencesStore.preferences.first().workspaceRepoFullName }.getOrDefault("")
                val repo = args.optString("repo").trim().ifBlank { defaultRepo }
                val tagName = args.optString("tag_name").ifBlank { args.optString("tag") }.trim()
                val name = args.optString("name", tagName).trim().ifBlank { tagName }
                val body = args.optString("body")
                val targetCommitish = args.optString("target_commitish").trim().ifBlank { null }
                val draft = args.optBoolean("draft", false)
                val prerelease = args.optBoolean("prerelease", false)
                val rawAssetPath = args.optString("asset_path").trim()
                val repoAssetPath = args.optString("repo_asset_path").trim().ifBlank { null }
                val assetName = args.optString("asset_name").trim().ifBlank { null }
                val safeAssetFile = if (rawAssetPath.isNotBlank()) {
                    val candidate = java.io.File(rawAssetPath).canonicalFile
                    val filesRoot = container.appContext.filesDir.canonicalFile
                    val cacheRoot = container.appContext.cacheDir.canonicalFile
                    if ((candidate.path.startsWith(filesRoot.path + java.io.File.separator) ||
                            candidate.path.startsWith(cacheRoot.path + java.io.File.separator)) &&
                        candidate.exists() && candidate.isFile
                    ) {
                        candidate
                    } else {
                        null
                    }
                } else null

                if (repo.isBlank()) {
                    ToolExecResult(false, "Provide a target repository (owner/repo) or connect GitHub workspace first.")
                } else {
                    container.codespaceWorkspaceManager.createRelease(
                        ownerSlashRepo = repo,
                        tagName = tagName,
                        name = name,
                        body = body,
                        targetCommitish = targetCommitish,
                        draft = draft,
                        prerelease = prerelease,
                        assetFile = safeAssetFile,
                        repoAssetPath = repoAssetPath,
                        assetName = assetName
                    ).fold(
                        onSuccess = { rel ->
                            val assetNote = if (rel.uploadedAssetUrls.isNotEmpty()) {
                                " · attached ${rel.uploadedAssetUrls.first()}"
                            } else ""
                            ToolExecResult(true, "Published release ${rel.tagName} on $repo (${rel.htmlUrl})$assetNote")
                        },
                        onFailure = { err ->
                            ToolExecResult(false, err.localizedMessage ?: "Failed to create GitHub release")
                        }
                    )
                }
            }

            "dusk_sync" -> {
                val prefs = runCatching { container.preferencesStore.preferences.first() }.getOrNull()
                val manifest = container.aioSandboxVfs.ensureProjectWorkspace(projectId)
                val backend = args.optString("backend").trim().lowercase()
                    .ifBlank { manifest.storageBackend.ifBlank { prefs?.defaultStorageBackend?.id ?: "github" } }
                val syncFiles = container.aioSandboxVfs.collectSyncableFiles(projectId)
                if (syncFiles.isEmpty()) {
                    ToolExecResult(false, "No Dusk workspace files to sync yet.")
                } else {
                    when (backend) {
                        "google_drive", "drive" -> {
                            val tokenOutcome = acquireToken(listOf(GoogleWorkspaceScopes.DRIVE_FILE))
                            when (tokenOutcome) {
                                is WorkspaceAuthOutcome.NeedsConsent -> ToolExecResult(
                                    success = false,
                                    summary = "Grant Google Drive access to sync Dusk project",
                                    needsConsentSender = tokenOutcome.intentSender
                                )
                                is WorkspaceAuthOutcome.Unavailable -> ToolExecResult(false, tokenOutcome.reason)
                                is WorkspaceAuthOutcome.Authorized -> {
                                    GoogleWorkspaceClient.syncDuskProjectToDrive(
                                        accessToken = tokenOutcome.accessToken,
                                        httpClient = container.httpClient,
                                        projectTitle = manifest.title,
                                        files = syncFiles
                                    ).fold(
                                        onSuccess = { report ->
                                            container.aioSandboxVfs.setStorageTarget(
                                                projectId = projectId,
                                                backend = "google_drive",
                                                remoteRef = "drive:${report.projectFolderId}"
                                            )
                                            ToolExecResult(
                                                true,
                                                "Synced ${manifest.title} to Google Drive (+${report.uploadedCount} new, ${report.updatedCount} updated, ${report.skippedUnchangedCount} unchanged)"
                                            )
                                        },
                                        onFailure = { err ->
                                            ToolExecResult(false, err.localizedMessage ?: "Drive project sync failed")
                                        }
                                    )
                                }
                            }
                        }
                        "dusk_local", "local" -> {
                            val quota = container.aioSandboxVfs.computeQuotaStatus(pruneIfNeeded = true)
                            container.aioSandboxVfs.setStorageTarget(
                                projectId = projectId,
                                backend = "dusk_local",
                                remoteRef = "dusk://${manifest.slug}"
                            )
                            ToolExecResult(
                                true,
                                "Saved ${syncFiles.size} files in Dusk 4 GB Virtual OS (${quota.formattedUsed()} / 4.00 GB used)"
                            )
                        }
                        else -> {
                            val requestedRepo = args.optString("repo").trim()
                            val resolvedRepo = requestedRepo
                                .ifBlank { manifest.remoteRef.takeIf { it.contains('/') && !it.startsWith("drive:") }.orEmpty() }
                                .ifBlank { prefs?.workspaceRepoFullName.orEmpty() }
                                .ifBlank {
                                    container.codespaceWorkspaceManager.ensurePrivateWorkspaceRepo().getOrNull()?.fullName.orEmpty()
                                }
                            if (resolvedRepo.isBlank()) {
                                ToolExecResult(false, "Connect GitHub in Settings > Dusk OS & Storage (or switch project storage to Google Drive / Dusk Local).")
                            } else {
                                val prefixed = if (resolvedRepo == prefs?.workspaceRepoFullName || resolvedRepo.endsWith("/${WorkspaceTemplates.WORKSPACE_REPO_NAME}")) {
                                    syncFiles.mapKeys { (k, _) -> "projects/${manifest.slug}/$k" }
                                } else {
                                    syncFiles
                                }
                                val msg = args.optString("commit_message").ifBlank { "dusk-sync: ${manifest.title} (${syncFiles.size} files)" }
                                container.codespaceWorkspaceManager.syncProjectTreeToGitHub(
                                    ownerSlashRepo = resolvedRepo,
                                    files = prefixed,
                                    commitMessage = msg
                                ).fold(
                                    onSuccess = { summary ->
                                        container.aioSandboxVfs.setStorageTarget(
                                            projectId = projectId,
                                            backend = "github",
                                            remoteRef = resolvedRepo
                                        )
                                        ToolExecResult(true, summary)
                                    },
                                    onFailure = { err ->
                                        ToolExecResult(false, err.localizedMessage ?: "GitHub project sync failed")
                                    }
                                )
                            }
                        }
                    }
                }
            }

            "dusk_build_apk" -> {
                val prefs = runCatching { container.preferencesStore.preferences.first() }.getOrNull()
                val manifest = container.aioSandboxVfs.ensureProjectWorkspace(projectId)
                val requestedRepo = args.optString("repo").trim()
                val action = args.optString("action", "build").trim().lowercase()
                val resolvedRepo = requestedRepo
                    .ifBlank { manifest.remoteRef.takeIf { it.contains('/') && !it.startsWith("drive:") }.orEmpty() }
                    .ifBlank { prefs?.workspaceRepoFullName.orEmpty() }
                    .ifBlank {
                        container.codespaceWorkspaceManager.ensurePrivateWorkspaceRepo().getOrNull()?.fullName.orEmpty()
                    }
                val nonSuccessConclusions = setOf("failure", "cancelled", "timed_out", "action_required", "startup_failure", "stale")
                if (resolvedRepo.isBlank()) {
                    ToolExecResult(false, "Connect GitHub in Settings > Dusk OS & Storage to compile APKs via GitHub Actions.")
                } else if (action == "download") {
                    val requestedRunId = args.optLong("run_id", 0L)
                    val targetRunId = if (requestedRunId > 0L) requestedRunId else {
                        container.codespaceWorkspaceManager.listWorkflowRunsAndArtifacts(resolvedRepo, 5)
                            .getOrDefault(emptyList())
                            .firstOrNull { it.conclusion.equals("success", ignoreCase = true) }?.id ?: 0L
                    }
                    if (targetRunId <= 0L) {
                        ToolExecResult(false, "No succeeded GitHub Actions run found to download APK from.")
                    } else {
                        val destDir = File(container.appContext.filesDir, "builds/$projectId")
                        container.codespaceWorkspaceManager.downloadWorkflowApkArtifact(resolvedRepo, targetRunId, destDir).fold(
                            onSuccess = { apkFile ->
                                ToolExecResult(
                                    success = true,
                                    summary = "Downloaded APK for run #$targetRunId (${apkFile.length()} bytes)",
                                    outputForModel = "[DUSK_BUILD_APK DOWNLOADED run_id=$targetRunId path=${apkFile.absolutePath} bytes=${apkFile.length()}]: Verified APK artifact saved locally."
                                )
                            },
                            onFailure = { err ->
                                ToolExecResult(false, err.localizedMessage ?: "Failed to download APK for run #$targetRunId")
                            }
                        )
                    }
                } else if (action == "status" || action == "logs") {
                    val requestedRunId = args.optLong("run_id", 0L)
                    val targetRunId = if (requestedRunId > 0L) requestedRunId else {
                        container.codespaceWorkspaceManager.listWorkflowRunsAndArtifacts(resolvedRepo, 3)
                            .getOrDefault(emptyList()).firstOrNull()?.id ?: 0L
                    }
                    if (targetRunId <= 0L) {
                        ToolExecResult(false, "No GitHub Actions workflow runs found for $resolvedRepo yet.")
                    } else {
                        container.codespaceWorkspaceManager.fetchWorkflowRunDiagnostics(resolvedRepo, targetRunId).fold(
                            onSuccess = { diag ->
                                val lowerDiag = diag.lowercase()
                                val failedConclusion = nonSuccessConclusions.firstOrNull { concl ->
                                    lowerDiag.contains("conclusion=$concl")
                                }
                                val completedOk = lowerDiag.contains("conclusion=success")
                                var downloadedNote = ""
                                if (completedOk) {
                                    val destDir = File(container.appContext.filesDir, "builds/$projectId")
                                    container.codespaceWorkspaceManager.downloadWorkflowApkArtifact(resolvedRepo, targetRunId, destDir).onSuccess { apk ->
                                        downloadedNote = "\nDownloaded APK: ${apk.absolutePath} (${apk.length()} bytes)"
                                    }
                                }
                                ToolExecResult(
                                    success = failedConclusion == null,
                                    summary = when {
                                        failedConclusion != null -> "CI build #$targetRunId ${failedConclusion.uppercase()} (see logs)"
                                        completedOk -> "CI build #$targetRunId SUCCEEDED"
                                        else -> "CI build #$targetRunId still running"
                                    },
                                    outputForModel = "[DUSK_BUILD_STATUS repo=$resolvedRepo]:\n$diag$downloadedNote",
                                    syntaxOk = failedConclusion == null
                                )
                            },
                            onFailure = { err ->
                                ToolExecResult(false, err.localizedMessage ?: "Failed to fetch CI diagnostics for run #$targetRunId")
                            }
                        )
                    }
                } else {
                    val compileFiles = container.aioSandboxVfs.readTextFilesForCompile(projectId)
                    val preflight = DuskProjectCompiler.compileAndCheck(
                        projectId = projectId,
                        files = compileFiles,
                        isExplicitUserRetry = true
                    )
                    if (!preflight.passed) {
                        return ToolExecResult(
                            success = false,
                            summary = "Pre-flight check failed before APK build",
                            outputForModel = "[DUSK_BUILD_APK BLOCKED — fix check errors first]:\n${preflight.toCompactSummary()}",
                            syntaxOk = false
                        )
                    }
                    val syncFirst = args.optBoolean("sync_first", true)
                    val filesMap = container.aioSandboxVfs.collectSyncableFiles(projectId).toMutableMap()
                    if (!filesMap.containsKey(".github/workflows/aio-android-build.yml")) {
                        val wf = WorkspaceTemplates.ANDROID_BUILD_WORKFLOW_YML
                        container.aioSandboxVfs.writeDocFile(projectId, ".github/workflows/aio-android-build.yml", wf)
                        filesMap[".github/workflows/aio-android-build.yml"] = wf.toByteArray(Charsets.UTF_8)
                    }
                    if (syncFirst && filesMap.isNotEmpty()) {
                        val pushRes = container.codespaceWorkspaceManager.syncProjectTreeToGitHub(
                            ownerSlashRepo = resolvedRepo,
                            files = filesMap,
                            commitMessage = "dusk-ci: build APK for ${manifest.title}"
                        )
                        if (pushRes.isFailure) {
                            return ToolExecResult(
                                false,
                                pushRes.exceptionOrNull()?.localizedMessage ?: "Failed to push Android tree to GitHub"
                            )
                        }
                        container.aioSandboxVfs.setStorageTarget(projectId, "github", resolvedRepo)
                    }
                    val runsBefore = container.codespaceWorkspaceManager.listWorkflowRunsAndArtifacts(resolvedRepo, 3).getOrDefault(emptyList())
                    val previousTopRunId = runsBefore.firstOrNull()?.id ?: 0L

                    val dispatchRes = container.codespaceWorkspaceManager.triggerWorkflow(
                        ownerSlashRepo = resolvedRepo,
                        workflowIdOrFile = "aio-android-build.yml"
                    )
                    if (dispatchRes.isFailure) {
                        return ToolExecResult(
                            success = false,
                            summary = "Failed to trigger Android APK workflow",
                            outputForModel = "[DUSK_BUILD_APK ERROR]: ${dispatchRes.exceptionOrNull()?.localizedMessage ?: "dispatch failed"}"
                        )
                    }

                    val waitSec = args.optInt("wait_seconds", 10).coerceIn(0, 45)
                    var runs = emptyList<WorkflowRunSummary>()
                    val deadline = System.currentTimeMillis() + (waitSec.coerceAtLeast(5)) * 1000L
                    while (System.currentTimeMillis() < deadline) {
                        kotlinx.coroutines.delay(2_500L)
                        val fetchedRuns = container.codespaceWorkspaceManager.listWorkflowRunsAndArtifacts(resolvedRepo, 5).getOrDefault(runs)
                        val newRun = fetchedRuns.firstOrNull { it.id != previousTopRunId }
                        runs = fetchedRuns
                        if (newRun != null && (waitSec == 0 || newRun.status.equals("completed", ignoreCase = true))) {
                            break
                        }
                    }
                    val triggeredRun = runs.firstOrNull { it.id != previousTopRunId }
                    if (triggeredRun != null && triggeredRun.status.equals("completed", ignoreCase = true)) {
                        val diag = container.codespaceWorkspaceManager.fetchWorkflowRunDiagnostics(resolvedRepo, triggeredRun.id)
                            .getOrDefault("Run #${triggeredRun.id}: ${triggeredRun.status}/${triggeredRun.conclusion} (${triggeredRun.htmlUrl})")
                        val concl = triggeredRun.conclusion.lowercase()
                        val okBuild = concl == "success"
                        var downloadNote = ""
                        if (okBuild) {
                            val destDir = File(container.appContext.filesDir, "builds/$projectId")
                            container.codespaceWorkspaceManager.downloadWorkflowApkArtifact(resolvedRepo, triggeredRun.id, destDir).onSuccess { apk ->
                                downloadNote = "\nDownloaded APK: ${apk.absolutePath} (${apk.length()} bytes)"
                            }
                        }
                        ToolExecResult(
                            success = okBuild,
                            summary = if (okBuild) "CI build #${triggeredRun.id} SUCCEEDED" else "CI build #${triggeredRun.id} ${concl.uppercase()} — inspect CI logs",
                            outputForModel = "[DUSK_BUILD_APK ${if (okBuild) "SUCCEEDED" else "FAILED"}]:\n$diag$downloadNote",
                            syntaxOk = okBuild
                        )
                    } else {
                        val runInfo = if (triggeredRun != null) " · Run #${triggeredRun.id}: ${triggeredRun.status} (${triggeredRun.htmlUrl})" else ""
                        val msg = dispatchRes.getOrDefault("Dispatched workflow aio-android-build.yml")
                        ToolExecResult(
                            success = true,
                            summary = "CI build queued (not yet compiled): $msg$runInfo",
                            outputForModel = "[DUSK_BUILD_APK QUEUED — NOT YET VERIFIED]: $msg$runInfo\nCall dusk_build_apk with {\"action\":\"status\"${if (triggeredRun != null) ",\"run_id\":${triggeredRun.id}" else ""}} to fetch completion status, Gradle logs, and APK artifact. Do NOT report the APK as compiled until conclusion=success."
                        )
                    }
                }
            }

            "bridge_run" -> {
                val bridgeUrl = container.preferencesStore.preferences.first().remoteCompanionUrl
                container.remoteComputeManager.runBridgeTask(
                    rawUrl = bridgeUrl,
                    taskType = args.optString("task", "python"),
                    payload = args.optString("payload")
                ).fold(
                    onSuccess = { out -> ToolExecResult(true, out.take(180)) },
                    onFailure = { e -> ToolExecResult(false, e.localizedMessage ?: "Bridge task failed") }
                )
            }

            else -> {
                val outcome = withContext(Dispatchers.Main) {
                    DeviceActionHelper.executeActionJson(container.appContext, invocation.rawJson)
                }
                ToolExecResult(
                    success = outcome.launched,
                    summary = outcome.summary,
                    needsPermission = outcome.requiredPermission
                )
            }
        }
    }

    private fun isVerifiedVisualBitmap(bmp: Bitmap): Boolean {
        if (bmp.width < 128 || bmp.height < 128) return false
        val samples = hashSetOf<Int>()
        for (gx in 1..3) {
            for (gy in 1..3) {
                val px = bmp.getPixel((bmp.width * gx) / 4, (bmp.height * gy) / 4)
                samples.add(px and 0x00F8F8F8)
            }
        }
        return samples.size >= 2
    }

    private fun inferMimeTypeFromFileName(fileName: String): String {
        return when (fileName.substringAfterLast('.', "").lowercase()) {
            "html", "htm" -> "text/html"
            "aio", "txt", "md", "log", "kt", "java", "py", "js", "ts", "css", "xml" -> "text/plain"
            "json" -> "application/json"
            "csv" -> "text/csv"
            "pdf" -> "application/pdf"
            "png" -> "image/png"
            "jpg", "jpeg" -> "image/jpeg"
            "webp" -> "image/webp"
            "gif" -> "image/gif"
            "svg" -> "image/svg+xml"
            "zip" -> "application/zip"
            "wav" -> "audio/wav"
            "mp3" -> "audio/mpeg"
            "mp4" -> "video/mp4"
            else -> "application/octet-stream"
        }
    }

    private suspend fun acquireToken(scopes: List<String>): WorkspaceAuthOutcome {
        val user = safeCurrentFirebaseUser(container.appContext)
            ?: return WorkspaceAuthOutcome.Unavailable("Sign in with Google first to use Workspace tools.")
        return authorizeWorkspaceScopes(
            context = container.appContext,
            scopes = scopes,
            accountEmail = user.email
        )
    }
}
