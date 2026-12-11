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

data class ToolExecResult(
    val success: Boolean,
    val summary: String,
    val outputForModel: String = "",
    val needsConsentSender: IntentSender? = null,
    val needsPermission: String? = null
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
            hasRemoteBridge = !prefs?.remoteCompanionUrl.isNullOrBlank()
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
                            onFailure = { e -> ToolExecResult(false, e.localizedMessage ?: "Drive backup failed") }
                        )
                    }
                }
            }

            "calendar_create" -> {
                val tokenOutcome = acquireToken(listOf(GoogleWorkspaceScopes.CALENDAR_EVENTS))
                when (tokenOutcome) {
                    is WorkspaceAuthOutcome.NeedsConsent -> ToolExecResult(
                        success = false,
                        summary = "Grant Google Calendar permission to create event",
                        needsConsentSender = tokenOutcome.intentSender
                    )
                    is WorkspaceAuthOutcome.Unavailable -> ToolExecResult(false, tokenOutcome.reason)
                    is WorkspaceAuthOutcome.Authorized -> {
                        GoogleWorkspaceClient.createCalendarEvent(
                            accessToken = tokenOutcome.accessToken,
                            httpClient = container.httpClient,
                            summary = args.optString("summary", "AIO Event"),
                            startIso = args.optString("startIso"),
                            endIso = args.optString("endIso"),
                            description = args.optString("description")
                        ).fold(
                            onSuccess = { ev -> ToolExecResult(true, "Added \"${ev.summary}\" to Google Calendar") },
                            onFailure = { e -> ToolExecResult(false, e.localizedMessage ?: "Calendar create failed") }
                        )
                    }
                }
            }

            "gmail_draft" -> {
                val tokenOutcome = acquireToken(listOf(GoogleWorkspaceScopes.GMAIL_COMPOSE))
                when (tokenOutcome) {
                    is WorkspaceAuthOutcome.NeedsConsent -> ToolExecResult(
                        success = false,
                        summary = "Grant Gmail compose permission",
                        needsConsentSender = tokenOutcome.intentSender
                    )
                    is WorkspaceAuthOutcome.Unavailable -> ToolExecResult(false, tokenOutcome.reason)
                    is WorkspaceAuthOutcome.Authorized -> {
                        GoogleWorkspaceClient.createGmailDraft(
                            accessToken = tokenOutcome.accessToken,
                            httpClient = container.httpClient,
                            to = args.optString("to"),
                            subject = args.optString("subject"),
                            body = args.optString("body")
                        ).fold(
                            onSuccess = { ToolExecResult(true, "Saved draft in Gmail") },
                            onFailure = { e -> ToolExecResult(false, e.localizedMessage ?: "Gmail draft failed") }
                        )
                    }
                }
            }

            "gmail_send" -> {
                val tokenOutcome = acquireToken(listOf(GoogleWorkspaceScopes.GMAIL_COMPOSE))
                when (tokenOutcome) {
                    is WorkspaceAuthOutcome.NeedsConsent -> ToolExecResult(
                        success = false,
                        summary = "Grant Gmail send permission",
                        needsConsentSender = tokenOutcome.intentSender
                    )
                    is WorkspaceAuthOutcome.Unavailable -> ToolExecResult(false, tokenOutcome.reason)
                    is WorkspaceAuthOutcome.Authorized -> {
                        GoogleWorkspaceClient.sendGmailMessage(
                            accessToken = tokenOutcome.accessToken,
                            httpClient = container.httpClient,
                            to = args.optString("to"),
                            subject = args.optString("subject"),
                            body = args.optString("body")
                        ).fold(
                            onSuccess = { ToolExecResult(true, "Email sent via Gmail") },
                            onFailure = { e -> ToolExecResult(false, e.localizedMessage ?: "Gmail send failed") }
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
