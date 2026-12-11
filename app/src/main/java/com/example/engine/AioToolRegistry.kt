package com.example.engine

import org.json.JSONObject
import java.util.UUID

enum class ToolCategory {
    READ,
    WRITE_OR_EXTERNAL
}

enum class ToolConfirmationStatus {
    PENDING,
    RUNNING,
    APPROVED_DONE,
    SKIPPED,
    FAILED
}

data class AioToolInvocation(
    val id: String = "tool_${UUID.randomUUID().toString().take(8)}",
    val toolName: String,
    val category: ToolCategory,
    val title: String,
    val subtitle: String,
    val rawJson: String,
    val requiresNetwork: Boolean = false,
    val status: ToolConfirmationStatus = ToolConfirmationStatus.PENDING,
    val resultDetail: String = ""
)

data class ToolEnvironmentCapabilities(
    val isOnline: Boolean,
    val isGoogleSignedIn: Boolean,
    val hasWorkspaceConsent: Boolean,
    val hasCodespaces: Boolean,
    val hasRemoteBridge: Boolean
)

/**
 * Unified, self-aware tool registry for AIO Mobile.
 * Classifies every read tool (safe auto-run) and external/device write tool (explicit confirmation card),
 * generates the live capability manifest injected into every conversation, and parses emitted tool calls.
 */
object AioToolRegistry {

    val READ_TOOL_NAMES: Set<String> = setOf(
        "web_search",
        "read_url",
        "device_diagnostics",
        "creations_list",
        "generate_image",
        "create_image",
        "image_generation",
        "drive_list",
        "drive_read",
        "calendar_list",
        "gmail_list",
        "codespaces_list"
    )

    val WRITE_OR_EXTERNAL_TOOL_NAMES: Set<String> = setOf(
        "drive_backup",
        "calendar_create",
        "gmail_draft",
        "gmail_send",
        "codespace_action",
        "bridge_run"
    ) + (DeviceActionHelper.KNOWN_ACTION_TYPES - "device_diagnostics")

    private val FENCE_REGEX = Regex(
        "```(?:aio-action|device-action|aio-tool|action|tool)\\s*([\\s\\S]*?)```",
        RegexOption.IGNORE_CASE
    )

    fun isReadTool(toolName: String): Boolean = toolName.lowercase().trim() in READ_TOOL_NAMES

    fun buildUnifiedToolManifest(
        caps: ToolEnvironmentCapabilities,
        compactForVoice: Boolean = false,
        includeDeviceActions: Boolean = true
    ): String = buildString {
        append("\n\n=== AIO LIVE TOOLS & CONNECTED ECOSYSTEM ===")
        append("\nLive Status: ")
        append(if (caps.isOnline) "Network=ONLINE" else "Network=OFFLINE")
        append(if (caps.isGoogleSignedIn) ", GoogleAccount=SIGNED_IN" else ", GoogleAccount=SIGNED_OUT")
        append(if (caps.hasWorkspaceConsent) ", Drive/Calendar/Gmail=AUTHORIZED" else if (caps.isGoogleSignedIn) ", Drive/Calendar/Gmail=NEEDS_CONSENT" else ", Drive/Calendar/Gmail=UNAVAILABLE")
        append(if (caps.hasCodespaces) ", GitHubCodespaces=CONNECTED" else ", GitHubCodespaces=NOT_CONNECTED")
        append(if (caps.hasRemoteBridge) ", ComputeBridge=CONFIGURED" else ", ComputeBridge=NOT_CONFIGURED")

        append("\n\nHow to use tools: Emit one or more ```aio-action {...}``` JSON blocks.")
        append("\n• READ tools auto-run silently and feed real data back to you before your final reply:")
        append("\n  - {\"type\":\"web_search\",\"query\":\"...\"} (live web lookup)")
        append("\n  - {\"type\":\"read_url\",\"url\":\"https://...\"} (read webpage text)")
        append("\n  - {\"type\":\"generate_image\",\"prompt\":\"detailed visual description\",\"aspectRatio\":\"1:1\"} (render an image inline in chat)")
        append("\n  - {\"type\":\"device_diagnostics\"} (live RAM, storage, battery, thermal telemetry)")
        append("\n  - {\"type\":\"creations_list\",\"query\":\"optional\"} (list saved apps/games in Creations library)")
        if (!compactForVoice) {
            append("\n  - {\"type\":\"drive_list\",\"query\":\"optional\"} / {\"type\":\"drive_read\",\"fileId\":\"...\"} (Google Drive)")
            append("\n  - {\"type\":\"calendar_list\",\"maxResults\":8} (upcoming Google Calendar events)")
            append("\n  - {\"type\":\"gmail_list\",\"query\":\"optional\"} (recent Gmail messages)")
            append("\n  - {\"type\":\"codespaces_list\"} (list GitHub Codespaces status)")
        }

        append("\n\n• EXTERNAL & DEVICE actions display an Approve/Skip confirmation card to the user (never claim an external send/write already happened):")
        if (!compactForVoice) {
            append("\n  - {\"type\":\"drive_backup\",\"fileName\":\"aio-backup.json\"} (upload workspace JSON backup to Drive)")
            append("\n  - {\"type\":\"calendar_create\",\"summary\":\"...\",\"startIso\":\"2026-12-12T10:00:00Z\",\"endIso\":\"2026-12-12T11:00:00Z\",\"description\":\"optional\"}")
            append("\n  - {\"type\":\"gmail_draft\",\"to\":\"...\",\"subject\":\"...\",\"body\":\"...\"} (create Gmail draft)")
            append("\n  - {\"type\":\"gmail_send\",\"to\":\"...\",\"subject\":\"...\",\"body\":\"...\"} (send email via Gmail API)")
            append("\n  - {\"type\":\"codespace_action\",\"name\":\"codespace-name\",\"action\":\"start|stop\"}")
            append("\n  - {\"type\":\"bridge_run\",\"task\":\"python\",\"payload\":\"...\"}")
        }
        if (includeDeviceActions) {
            append("\n  - Device intents: play_music, media_control, open_app, open_app_settings, open_play_store, open_settings, search_web, search_youtube, open_url, navigate_maps, set_alarm, set_timer, add_calendar_event, send_email, draft_sms, dial, flashlight, volume, copy_text, share_text.")
        }
        append("\nRules: Only call tools when genuinely helpful. If a needed cloud service is offline or signed out, tell the user clearly how to enable it in Settings.")
    }

    fun extractAllToolInvocations(markdown: String): List<AioToolInvocation> {
        val out = mutableListOf<AioToolInvocation>()
        val seenRaw = hashSetOf<String>()

        FENCE_REGEX.findAll(markdown).forEach { match ->
            val raw = match.groupValues[1].trim()
            if (raw.startsWith("{") && raw.endsWith("}") && seenRaw.add(raw)) {
                parseInvocation(raw)?.let { out += it }
            }
        }

        // Also capture legacy WebToolCall markers cleanly so everything flows through one pipeline
        WebResearchClient.extractAgentToolCalls(markdown).forEach { call ->
            when (call) {
                is WebToolCall.Search -> {
                    val json = JSONObject().put("type", "web_search").put("query", call.query).toString()
                    if (seenRaw.add(json)) {
                        parseInvocation(json)?.let { out += it }
                    }
                }
                is WebToolCall.ReadUrl -> {
                    val json = JSONObject().put("type", "read_url").put("url", call.url).toString()
                    if (seenRaw.add(json)) {
                        parseInvocation(json)?.let { out += it }
                    }
                }
            }
        }

        return out
    }

    fun parseInvocation(rawJson: String): AioToolInvocation? {
        val obj = runCatching { JSONObject(rawJson.trim()) }.getOrNull() ?: return null
        val type = obj.optString("type")
            .ifBlank { obj.optString("tool") }
            .ifBlank { obj.optString("action") }
            .lowercase()
            .trim()
        if (type.isBlank()) return null

        if (type in READ_TOOL_NAMES) {
            val (title, subtitle, needsNet) = when (type) {
                "web_search" -> Triple(
                    "Web Search",
                    obj.optString("query").ifBlank { "Live web search" },
                    true
                )
                "read_url" -> Triple(
                    "Read Webpage",
                    obj.optString("url").take(64),
                    true
                )
                "device_diagnostics" -> Triple(
                    "Device Diagnostics",
                    "Read live RAM, storage, battery, and network telemetry",
                    false
                )
                "creations_list" -> Triple(
                    "Creations Library",
                    "Inspect saved AIO apps and games",
                    false
                )
                "generate_image", "create_image", "image_generation" -> Triple(
                    "Generate Artwork",
                    obj.optString("prompt").ifBlank { obj.optString("description") }.ifBlank { "Inline image synthesis" }.take(64),
                    true
                )
                "drive_list" -> Triple(
                    "Google Drive",
                    obj.optString("query").let { if (it.isBlank()) "List recent Drive files" else "Search Drive: $it" },
                    true
                )
                "drive_read" -> Triple(
                    "Read Drive File",
                    obj.optString("fileId").take(48),
                    true
                )
                "calendar_list" -> Triple(
                    "Google Calendar",
                    "Check upcoming calendar events",
                    true
                )
                "gmail_list" -> Triple(
                    "Gmail Inbox",
                    obj.optString("query").let { if (it.isBlank()) "List recent emails" else "Search mail: $it" },
                    true
                )
                "codespaces_list" -> Triple(
                    "GitHub Codespaces",
                    "Check remote Codespaces status",
                    true
                )
                else -> return null
            }
            return AioToolInvocation(
                toolName = type,
                category = ToolCategory.READ,
                title = title,
                subtitle = subtitle,
                rawJson = rawJson.trim(),
                requiresNetwork = needsNet
            )
        }

        if (type in WRITE_OR_EXTERNAL_TOOL_NAMES) {
            val (title, subtitle, needsNet) = when (type) {
                "drive_backup" -> Triple(
                    "Back Up to Google Drive",
                    obj.optString("fileName").ifBlank { "Save workspace JSON backup to Google Drive" },
                    true
                )
                "calendar_create" -> Triple(
                    "Add Google Calendar Event",
                    "${obj.optString("summary", "Event")} · ${obj.optString("startIso", "")}".trim(' ', '·'),
                    true
                )
                "gmail_draft" -> Triple(
                    "Save Gmail Draft",
                    "To: ${obj.optString("to", "(recipient)")} · ${obj.optString("subject", "(No subject)")}",
                    true
                )
                "gmail_send" -> Triple(
                    "Send Email via Gmail",
                    "To: ${obj.optString("to", "(recipient)")} · ${obj.optString("subject", "(No subject)")}",
                    true
                )
                "codespace_action" -> Triple(
                    "${obj.optString("action", "start").replaceFirstChar { it.uppercase() }} Codespace",
                    obj.optString("name", "GitHub Codespace"),
                    true
                )
                "bridge_run" -> Triple(
                    "Run Remote Compute Task",
                    "${obj.optString("task", "python")} · ${obj.optString("payload", "").take(48)}",
                    true
                )
                else -> {
                    val parsedDevice = DeviceActionHelper.parseActionSpec(rawJson)
                    Triple(
                        parsedDevice?.title ?: type.replace('_', ' ').replaceFirstChar { it.uppercase() },
                        parsedDevice?.subtitle ?: "Confirm Android device action",
                        false
                    )
                }
            }
            return AioToolInvocation(
                toolName = type,
                category = ToolCategory.WRITE_OR_EXTERNAL,
                title = title,
                subtitle = subtitle,
                rawJson = rawJson.trim(),
                requiresNetwork = needsNet
            )
        }

        return null
    }

    private val JSON_FENCE_REGEX = Regex(
        "```(?:json)?\\s*(\\{[\\s\\S]*?\\})\\s*```",
        RegexOption.IGNORE_CASE
    )

    fun isToolFenceLanguage(lang: String): Boolean {
        val normalized = lang.lowercase().trim().substringBefore(' ').substringBefore('{').trim()
        return normalized in setOf("aio-action", "device-action", "aio-tool", "action", "tool")
    }

    fun stripReadToolFences(markdown: String): String {
        var cleaned = WebResearchClient.stripAgentToolCalls(markdown)
        cleaned = FENCE_REGEX.replace(cleaned) { match ->
            val raw = match.groupValues[1].trim()
            val inv = parseInvocation(raw)
            if (inv?.category == ToolCategory.READ) "" else match.value
        }
        cleaned = JSON_FENCE_REGEX.replace(cleaned) { match ->
            val raw = match.groupValues[1].trim()
            val inv = parseInvocation(raw)
            if (inv?.category == ToolCategory.READ) "" else match.value
        }
        return cleaned.replace(Regex("\n{3,}"), "\n\n").trim()
    }
}
