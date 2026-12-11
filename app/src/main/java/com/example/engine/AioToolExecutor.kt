package com.example.engine

import android.content.IntentSender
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
    val offloadedTask: OffloadedTaskState? = null
)

class AioToolExecutor(
    private val container: AioContainer
) {
    suspend fun currentCapabilities(): ToolEnvironmentCapabilities {
        val online = container.networkMonitor.refresh().isOnline
        val user = safeCurrentFirebaseUser(container.appContext)
        val hasWorkspaceConsent = if (user != null && online) {
            val outcome = authorizeWorkspaceScopes(
                context = container.appContext,
                scopes = GoogleWorkspaceScopes.ALL_WORKSPACE_SCOPES,
                accountEmail = user.email
            )
            outcome is WorkspaceAuthOutcome.Authorized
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

    suspend fun executeReadTool(invocation: AioToolInvocation): ToolExecResult {
        if (invocation.requiresNetwork && !container.networkMonitor.refresh().isOnline) {
            return ToolExecResult(
                success = false,
                summary = "Offline — cannot run ${invocation.title}",
                outputForModel = "[TOOL ${invocation.toolName} OFFLINE]: Internet connection is offline."
            )
        }
        val args = runCatching { JSONObject(invocation.rawJson) }.getOrElse { JSONObject() }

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
                val page = WebResearchClient.fetchAndReadUrl(url, maxChars = 3_800)
                if (page == null) {
                    ToolExecResult(
                        success = false,
                        summary = "Could not read $url",
                        outputForModel = "[READ_URL $url]: Failed to fetch or blocked."
                    )
                } else {
                    ToolExecResult(
                        success = true,
                        summary = "Read ${page.title}",
                        outputForModel = "[READ_URL ${page.url} — ${page.title}]:\n${page.bodyText}"
                    )
                }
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
                    var usedModel = "gemini-nano-banana-2.1"
                    var bitmapRes = container.geminiAdapter.generateOrEditImage(
                        prompt = prompt,
                        modelName = usedModel,
                        resolution = "1K",
                        aspectRatioLabel = aspectRatio
                    )
                    if (bitmapRes.isFailure) {
                        usedModel = "pollinations-flux"
                        bitmapRes = container.pollinationsAdapter.generateImage(prompt = prompt, model = "flux")
                    }
                    bitmapRes.fold(
                        onSuccess = { bmp ->
                            val id = "img_${UUID.randomUUID().toString().take(8)}"
                            val file = withContext(Dispatchers.IO) {
                                container.audioMediaHelper.saveBitmapAsset(bmp, id)
                            }
                            val workspaceId = runCatching {
                                container.preferencesStore.preferences.first().activeWorkspaceId
                            }.getOrDefault("ws_default")
                            runCatching {
                                container.database.creativeAssetDao().upsert(
                                    CreativeAssetEntity(
                                        id = id,
                                        workspaceId = workspaceId,
                                        mediaType = "IMAGE",
                                        title = prompt.take(40),
                                        prompt = prompt,
                                        modelId = usedModel,
                                        filePath = file.absolutePath,
                                        metadataJson = """{"resolution":"1K","aspectRatio":"$aspectRatio"}"""
                                    )
                                )
                            }
                            ToolExecResult(
                                success = true,
                                summary = "Generated image via $usedModel",
                                outputForModel = "[GENERATE_IMAGE SUCCESS path=${file.absolutePath} model=$usedModel]: Rendered inline artwork for \"$prompt\".",
                                mediaPaths = listOf(file.absolutePath)
                            )
                        },
                        onFailure = { err ->
                            ToolExecResult(
                                success = false,
                                summary = err.localizedMessage ?: "Image generation failed",
                                outputForModel = "[GENERATE_IMAGE ERROR]: ${err.localizedMessage ?: "Failed to generate image."}"
                            )
                        }
                    )
                }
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
                                    append("- ${cs.displayName} (name=${cs.name}, repo=${cs.repository}, branch=${cs.branch}, state=${cs.state}, machine=${cs.machineName})\n")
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
                if (repo.isBlank() || path.isBlank()) {
                    ToolExecResult(false, "Repo or path missing", "[GITHUB_READ_FILE ERROR]: Missing repo/path.")
                } else {
                    container.codespaceWorkspaceManager.readRepoFile(repo, path, ref).fold(
                        onSuccess = { body -> ToolExecResult(true, "Read $path", "[GITHUB_READ_FILE $repo:$path]:\n${body.take(4_500)}") },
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

            else -> ToolExecResult(false, "Unknown read tool: ${invocation.toolName}")
        }
    }

    suspend fun executeWriteOrExternalTool(
        invocation: AioToolInvocation,
        workspaceBackupJsonProvider: suspend () -> String
    ): ToolExecResult {
        if (invocation.requiresNetwork && !container.networkMonitor.refresh().isOnline) {
            return ToolExecResult(false, "Offline — connect to internet before running ${invocation.title}.")
        }
        val args = runCatching { JSONObject(invocation.rawJson) }.getOrElse { JSONObject() }

        return when (invocation.toolName) {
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
                val name = args.optString("name")
                val action = args.optString("action", "start")
                container.remoteComputeManager.controlCodespace(name, action).fold(
                    onSuccess = { ToolExecResult(true, it) },
                    onFailure = { ToolExecResult(false, it.localizedMessage ?: "Codespace command failed") }
                )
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
