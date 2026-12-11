package com.example.engine

import com.example.ai.StructuredToolCall
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

enum class ToolCategory {
    READ,
    WRITE_OR_EXTERNAL,
    OFFLOAD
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
    val hasRemoteBridge: Boolean,
    val workspaceRepoFullName: String = ""
)

/**
 * Unified, self-aware tool registry for AIO Mobile.
 *
 * Supports:
 * - Native OpenAI/OpenRouter `tools` JSON schemas & streamed `tool_calls`
 * - Modern XML `<tool_call name="...">...</tool_call>`, `<invoke>`, and `<offload_codespace>` blocks
 * - Legacy ```` ```aio-action {...}``` ```` JSON blocks and `[WEB_SEARCH]`/`[READ_URL]` markers
 * - Live `StreamSanitizer` to prevent raw tool XML, JSON fences, `<think>`, or `[[STAGE_DRAFT]]` leaks in chat UI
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
        "codespaces_list",
        "codespace_task_status",
        "github_repo_tree",
        "github_read_file",
        "github_search_code"
    )

    val OFFLOAD_TOOL_NAMES: Set<String> = setOf(
        "offload_codespace"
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

    private val JSON_FENCE_REGEX = Regex(
        "```(?:json)?\\s*(\\{[\\s\\S]*?\\})\\s*```",
        RegexOption.IGNORE_CASE
    )

    // <tool_call name="web_search">{"query":"..."}</tool_call> OR <tool_call>{"name":"web_search","arguments":{"query":"..."}}</tool_call>
    private val XML_TOOL_CALL_REGEX = Regex(
        """<tool_call(?:\s+name\s*=\s*["']([^"']+)["'])?\s*>([\s\S]*?)</tool_call>""",
        RegexOption.IGNORE_CASE
    )

    // <invoke name="web_search"><parameter name="query">...</parameter></invoke>
    private val XML_INVOKE_REGEX = Regex(
        """<invoke\s+name\s*=\s*["']([^"']+)["']\s*>([\s\S]*?)</invoke>""",
        RegexOption.IGNORE_CASE
    )
    private val XML_PARAM_REGEX = Regex(
        """<parameter\s+name\s*=\s*["']([^"']+)["']\s*>([\s\S]*?)</parameter>""",
        RegexOption.IGNORE_CASE
    )

    // <offload_codespace title="..." target="game">build details</offload_codespace>
    private val XML_OFFLOAD_REGEX = Regex(
        """<offload_codespace([^>]*)>([\s\S]*?)</offload_codespace>""",
        RegexOption.IGNORE_CASE
    )

    private val ATTR_REGEX = Regex("""([a-zA-Z0-9_-]+)\s*=\s*["']([^"']*)["']""")

    fun isReadTool(toolName: String): Boolean = toolName.lowercase().trim() in READ_TOOL_NAMES

    fun isOffloadTool(toolName: String): Boolean = toolName.lowercase().trim() in OFFLOAD_TOOL_NAMES

    fun buildUnifiedToolManifest(
        caps: ToolEnvironmentCapabilities,
        compactForVoice: Boolean = false,
        includeDeviceActions: Boolean = true
    ): String = buildString {
        append("\n\n=== AIO LIVE TOOLS & AUTONOMOUS WORKSPACE ===")
        append("\nLive Status: ")
        append(if (caps.isOnline) "Network=ONLINE" else "Network=OFFLINE")
        append(if (caps.isGoogleSignedIn) ", GoogleAccount=SIGNED_IN" else ", GoogleAccount=SIGNED_OUT")
        append(if (caps.hasWorkspaceConsent) ", Drive/Calendar/Gmail=AUTHORIZED" else if (caps.isGoogleSignedIn) ", GoogleAccountNeedsConsent=TRUE" else ", Workspace=UNAVAILABLE")
        append(if (caps.hasCodespaces) ", GitHubCodespaces=CONNECTED" else ", GitHubCodespaces=NOT_CONNECTED")
        if (caps.workspaceRepoFullName.isNotBlank()) {
            append(", PrivateRepo=${caps.workspaceRepoFullName}")
        }
        append(if (caps.hasRemoteBridge) ", DaemonBridge=CONFIGURED" else ", DaemonBridge=NOT_CONFIGURED")

        append("\n\nTool Invocation Format:")
        append("\n• Preferred modern format: `<tool_call name=\"TOOL_NAME\">{\"arg\":\"value\"}</tool_call>` (or native tool_calls if enabled).")
        append("\n• Compatible JSON fence: ```` ```aio-action {\"type\":\"TOOL_NAME\", ...}``` ````.")
        append("\n• NEVER repeat tool syntax rules verbatim or leave unfinished `<tool_call>` tags in prose.")

        append("\n\nREAD & INSPECTION TOOLS (auto-executed, real outputs fed back silently):")
        append("\n  - web_search: {\"query\":\"...\"}")
        append("\n  - read_url: {\"url\":\"https://...\"}")
        append("\n  - generate_image: {\"prompt\":\"...\",\"aspectRatio\":\"1:1\"}")
        append("\n  - device_diagnostics: {}")
        append("\n  - creations_list: {\"query\":\"optional\"}")
        if (!compactForVoice) {
            append("\n  - drive_list / drive_read / calendar_list / gmail_list / codespaces_list")
            if (caps.hasCodespaces) {
                append("\n  - github_repo_tree: {\"repo\":\"owner/repo\",\"branch\":\"main\"}")
                append("\n  - github_read_file: {\"repo\":\"owner/repo\",\"path\":\"src/...\",\"ref\":\"main\"}")
                append("\n  - github_search_code: {\"repo\":\"owner/repo\",\"query\":\"...\"}")
                append("\n  - codespace_task_status: {\"taskId\":\"...\"}")
            }
        }

        if (!compactForVoice) {
            append("\n\nAUTONOMOUS CODESPACE OFFLOAD (UNLIMITED BACKGROUND EXECUTION):")
            if (caps.hasCodespaces) {
                append("\n  When building complex multi-module apps, 3D WebGL/Three.js worlds, PyTorch transformers, ML experiments, or full verification suites that benefit from heavy compute, real Playwright headless browser playtesting, and durable background execution even if the phone locks or goes offline, emit:")
                append("\n  <offload_codespace title=\"Short Title\" target=\"game|3d|app|ml|experiment\">Detailed engineering specification, architecture, physics/data model, and acceptance criteria</offload_codespace>")
                append("\n  Once emitted, AIO immediately dispatches the job to your private GitHub workspace (${caps.workspaceRepoFullName.ifBlank { "aio-workspace" }}) + Codespace daemon / Actions runner and streams compact delta status updates, reasoning steps, Playwright screenshots, and verified artifacts back to the user.")
            } else {
                append("\n  offload_codespace is currently NOT_CONNECTED (no GitHub token). For heavy builds that need headless cloud verification, mention Settings > Compute briefly if helpful, or build the complete creation directly on-device.")
            }
        }

        append("\n\nEXTERNAL & DEVICE ACTIONS (user confirmation card):")
        if (!compactForVoice) {
            append("\n  - drive_backup, calendar_create, gmail_draft, gmail_send, codespace_action ({\"name\":\"...\",\"action\":\"start|stop\"}), bridge_run ({\"task\":\"python|shell\",\"payload\":\"...\"})")
        }
        if (includeDeviceActions) {
            append("\n  - Device intents: play_music, media_control, open_app, open_app_settings, open_play_store, open_settings, search_web, search_youtube, open_url, navigate_maps, set_alarm, set_timer, add_calendar_event, send_email, draft_sms, dial, flashlight, volume, copy_text, share_text.")
        }
        append("\nRules: Only call tools when genuinely useful. Never claim a tool or external write succeeded before receiving its output.")
    }

    fun toOpenAiToolsJsonArray(caps: ToolEnvironmentCapabilities): JSONArray {
        val tools = JSONArray()
        fun addTool(name: String, desc: String, properties: JSONObject, required: List<String> = emptyList()) {
            val schema = JSONObject().apply {
                put("type", "object")
                put("properties", properties)
                if (required.isNotEmpty()) put("required", JSONArray(required))
            }
            tools.put(JSONObject().apply {
                put("type", "function")
                put("function", JSONObject().apply {
                    put("name", name)
                    put("description", desc)
                    put("parameters", schema)
                })
            })
        }

        fun strProp(desc: String) = JSONObject().put("type", "string").put("description", desc)

        addTool(
            "web_search",
            "Search the live web for current facts, documentation, or APIs.",
            JSONObject().put("query", strProp("Search query")),
            listOf("query")
        )
        addTool(
            "read_url",
            "Fetch and read readable text from a public URL.",
            JSONObject().put("url", strProp("HTTP/HTTPS URL")),
            listOf("url")
        )
        addTool(
            "generate_image",
            "Generate an image or concept art inline in chat.",
            JSONObject()
                .put("prompt", strProp("Detailed visual prompt"))
                .put("aspectRatio", strProp("1:1, 16:9, 9:16, 4:3, or 3:4")),
            listOf("prompt")
        )
        addTool(
            "device_diagnostics",
            "Inspect device RAM, storage, battery, thermal, and connectivity telemetry.",
            JSONObject()
        )
        addTool(
            "creations_list",
            "List saved interactive creations in the local AIO library.",
            JSONObject().put("query", strProp("Optional title/type filter"))
        )

        if (caps.hasCodespaces) {
            addTool(
                "offload_codespace",
                "Offload complex builds (games, 3D Three.js worlds, ML/transformer training, multi-file apps) to the user's private GitHub aio-workspace + Codespace/Actions runner with Playwright verification.",
                JSONObject()
                    .put("title", strProp("Concise project title"))
                    .put("target", strProp("One of: game, 3d, app, website, ml, experiment"))
                    .put("prompt", strProp("Detailed architecture & requirements spec")),
                listOf("title", "prompt")
            )
            addTool(
                "codespace_task_status",
                "Check status and verification progress of an offloaded Codespace/Actions task.",
                JSONObject().put("taskId", strProp("Task identifier"))
            )
            addTool(
                "github_repo_tree",
                "List file tree in a connected GitHub repository.",
                JSONObject()
                    .put("repo", strProp("owner/repo (defaults to private aio-workspace)"))
                    .put("branch", strProp("Branch name (default main)"))
            )
            addTool(
                "github_read_file",
                "Read a file from a connected GitHub repository.",
                JSONObject()
                    .put("repo", strProp("owner/repo"))
                    .put("path", strProp("Repository relative path"))
                    .put("ref", strProp("Branch or SHA (default main)")),
                listOf("path")
            )
            addTool(
                "github_search_code",
                "Search code symbols or filenames in a connected GitHub repository.",
                JSONObject()
                    .put("repo", strProp("owner/repo"))
                    .put("query", strProp("Code search query")),
                listOf("query")
            )
            addTool(
                "codespaces_list",
                "List the user's GitHub Codespaces and machine states.",
                JSONObject()
            )
        }

        return tools
    }

    fun extractAllToolInvocations(
        markdown: String,
        nativeToolCalls: List<StructuredToolCall> = emptyList()
    ): List<AioToolInvocation> {
        val out = mutableListOf<AioToolInvocation>()
        val seenKeys = hashSetOf<String>()

        fun appendIfUnique(inv: AioToolInvocation?) {
            if (inv == null) return
            val dedupeKey = "${inv.toolName}:${inv.rawJson}"
            if (seenKeys.add(dedupeKey)) {
                out += inv
            }
        }

        // 1. Native JSON tool_calls (from OpenRouter / OpenAI-compatible / Gemini)
        nativeToolCalls.forEach { call ->
            val argsObj = runCatching { JSONObject(call.argumentsJson.ifBlank { "{}" }) }.getOrElse { JSONObject() }
            if (!argsObj.has("type")) argsObj.put("type", call.name)
            appendIfUnique(parseInvocation(argsObj.toString()))
        }

        // 2. ```aio-action {...}``` JSON blocks
        FENCE_REGEX.findAll(markdown).forEach { match ->
            val raw = match.groupValues[1].trim()
            if (raw.startsWith("{") && raw.endsWith("}")) {
                appendIfUnique(parseInvocation(raw))
            }
        }

        // 3. Modern XML <tool_call ...>...</tool_call>
        XML_TOOL_CALL_REGEX.findAll(markdown).forEach { match ->
            val attrName = match.groupValues[1].trim()
            val body = match.groupValues[2].trim()
            val json = parseXmlToolCallBody(attrName, body)
            if (json != null) appendIfUnique(parseInvocation(json))
        }

        // 4. Anthropic-style <invoke name="...">...</invoke>
        XML_INVOKE_REGEX.findAll(markdown).forEach { match ->
            val toolName = match.groupValues[1].trim()
            val inner = match.groupValues[2]
            val obj = JSONObject().put("type", toolName)
            XML_PARAM_REGEX.findAll(inner).forEach { p ->
                obj.put(p.groupValues[1].trim(), p.groupValues[2].trim())
            }
            appendIfUnique(parseInvocation(obj.toString()))
        }

        // 5. Autonomous <offload_codespace ...>...</offload_codespace>
        XML_OFFLOAD_REGEX.findAll(markdown).forEach { match ->
            val attrsRaw = match.groupValues[1]
            val body = match.groupValues[2].trim()
            val attrs = mutableMapOf<String, String>()
            ATTR_REGEX.findAll(attrsRaw).forEach { a ->
                attrs[a.groupValues[1].lowercase()] = a.groupValues[2].trim()
            }
            val parsedBodyJson = if (body.startsWith("{") && body.endsWith("}")) {
                runCatching { JSONObject(body) }.getOrNull()
            } else null
            val obj = parsedBodyJson ?: JSONObject().apply {
                put("prompt", body)
            }
            obj.put("type", "offload_codespace")
            if (!obj.has("title") || obj.optString("title").isBlank()) {
                obj.put("title", attrs["title"].orEmpty().ifBlank { "Codespace Build" })
            }
            if (!obj.has("target") || obj.optString("target").isBlank()) {
                obj.put("target", attrs["target"] ?: attrs["targettype"] ?: "app")
            }
            appendIfUnique(parseInvocation(obj.toString()))
        }

        // 6. Legacy [WEB_SEARCH: ...] / [READ_URL: ...] markers
        WebResearchClient.extractAgentToolCalls(markdown).forEach { call ->
            when (call) {
                is WebToolCall.Search -> {
                    val json = JSONObject().put("type", "web_search").put("query", call.query).toString()
                    appendIfUnique(parseInvocation(json))
                }
                is WebToolCall.ReadUrl -> {
                    val json = JSONObject().put("type", "read_url").put("url", call.url).toString()
                    appendIfUnique(parseInvocation(json))
                }
            }
        }

        return out
    }

    private fun parseXmlToolCallBody(attrName: String, body: String): String? {
        if (body.isBlank() && attrName.isNotBlank()) {
            return JSONObject().put("type", attrName).toString()
        }
        val jsonObj = runCatching { JSONObject(body) }.getOrNull()
        if (jsonObj != null) {
            val resolvedName = attrName.ifBlank {
                jsonObj.optString("type").ifBlank { jsonObj.optString("name").ifBlank { jsonObj.optString("tool") } }
            }
            val nestedArgs = jsonObj.optJSONObject("arguments") ?: jsonObj.optJSONObject("parameters")
            val finalObj = nestedArgs?.let { JSONObject(it.toString()) } ?: JSONObject(jsonObj.toString())
            if (resolvedName.isNotBlank()) finalObj.put("type", resolvedName)
            return finalObj.toString()
        }
        // Fallback XML child tags: <name>...</name><arguments>{...}</arguments>
        val nameMatch = Regex("""<name>([\s\S]*?)</name>""", RegexOption.IGNORE_CASE).find(body)?.groupValues?.get(1)?.trim()
        val argsMatch = Regex("""<(?:arguments|args|parameters)>([\s\S]*?)</(?:arguments|args|parameters)>""", RegexOption.IGNORE_CASE)
            .find(body)?.groupValues?.get(1)?.trim()
        val finalName = attrName.ifBlank { nameMatch.orEmpty() }
        if (finalName.isBlank()) return null
        val argsObj = argsMatch?.let { runCatching { JSONObject(it) }.getOrNull() } ?: JSONObject()
        argsObj.put("type", finalName)
        return argsObj.toString()
    }

    fun parseInvocation(rawJson: String): AioToolInvocation? {
        val obj = runCatching { JSONObject(rawJson.trim()) }.getOrNull() ?: return null
        val type = obj.optString("type")
            .ifBlank { obj.optString("tool") }
            .ifBlank { obj.optString("action") }
            .ifBlank { obj.optString("name") }
            .lowercase()
            .trim()
        if (type.isBlank()) return null

        if (type in OFFLOAD_TOOL_NAMES) {
            val title = obj.optString("title").trim().ifBlank { "Autonomous Codespace Build" }
            val target = obj.optString("target", obj.optString("targetType", "app")).trim().ifBlank { "app" }
            return AioToolInvocation(
                toolName = type,
                category = ToolCategory.OFFLOAD,
                title = "Offload: $title",
                subtitle = "Target: $target · Durable private repo + Codespace/Actions",
                rawJson = rawJson.trim(),
                requiresNetwork = true
            )
        }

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
                "codespace_task_status" -> Triple(
                    "Offloaded Task Status",
                    obj.optString("taskId").ifBlank { "Inspect latest offloaded cloud run" },
                    true
                )
                "github_repo_tree" -> Triple(
                    "GitHub Repo Tree",
                    obj.optString("repo").ifBlank { "aio-workspace" },
                    true
                )
                "github_read_file" -> Triple(
                    "Read Repo File",
                    obj.optString("path").ifBlank { "README.md" }.take(64),
                    true
                )
                "github_search_code" -> Triple(
                    "Search Repo Code",
                    obj.optString("query").take(64),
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

    fun isToolFenceLanguage(lang: String): Boolean {
        val normalized = lang.lowercase().trim().substringBefore(' ').substringBefore('{').trim()
        return normalized in setOf("aio-action", "device-action", "aio-tool", "action", "tool")
    }

    fun stripReadToolFences(markdown: String): String =
        stripAllToolAndDraftMarkup(markdown, keepWriteConfirmations = true)

    fun stripAllToolAndDraftMarkup(
        markdown: String,
        keepWriteConfirmations: Boolean = true
    ): String {
        var cleaned = WebResearchClient.stripAgentToolCalls(markdown)
        cleaned = XML_TOOL_CALL_REGEX.replace(cleaned, "")
        cleaned = XML_INVOKE_REGEX.replace(cleaned, "")
        cleaned = XML_OFFLOAD_REGEX.replace(cleaned, "")
        cleaned = AioStagedCreationEngine.stripStageDraftMarkers(cleaned)
        cleaned = FENCE_REGEX.replace(cleaned) { match ->
            val raw = match.groupValues[1].trim()
            val inv = parseInvocation(raw)
            when {
                !keepWriteConfirmations -> ""
                inv == null || inv.category != ToolCategory.WRITE_OR_EXTERNAL -> ""
                else -> match.value
            }
        }
        cleaned = JSON_FENCE_REGEX.replace(cleaned) { match ->
            val raw = match.groupValues[1].trim()
            val inv = parseInvocation(raw)
            when {
                inv == null -> match.value
                !keepWriteConfirmations -> ""
                inv.category != ToolCategory.WRITE_OR_EXTERNAL -> ""
                else -> match.value
            }
        }
        return cleaned.replace(Regex("\n{3,}"), "\n\n").trim()
    }

    /**
     * Live UI stream sanitizer: strips closed AND in-flight/unclosed `<tool_call>`,
     * `<offload_codespace>`, `<invoke>`, `<think>`, `[[STAGE_DRAFT]]`, read-tool fences,
     * and leaked system-prompt instruction lines so raw internal markup never flashes in chat bubbles.
     */
    object StreamSanitizer {
        private val CLOSED_THINK_REGEX = Regex("""<(?:think|thought)>[\s\S]*?</(?:think|thought)>""", RegexOption.IGNORE_CASE)
        private val OPEN_THINK_TAIL_REGEX = Regex("""<(?:think|thought)>[\s\S]*$""", RegexOption.IGNORE_CASE)
        private val OPEN_TOOL_TAIL_REGEX = Regex("""<(?:tool_call|offload_codespace|invoke)(?:\s[^>]*)?>[\s\S]*$""", RegexOption.IGNORE_CASE)
        private val OPEN_ACTION_FENCE_TAIL_REGEX = Regex("""```(?:aio-action|device-action|aio-tool|action|tool)\b[\s\S]*$""", RegexOption.IGNORE_CASE)
        private val PROMPT_LEAK_LINE_REGEX = Regex(
            """^\s*(?:STAGED CREATION WORKFLOW|FINAL SYNTHESIS RULE|Inside EACH stage while reasoning:|Begin the stage with its exact bold title|Emit working draft blocks for that stage using:|In your internal reasoning trace, execute these 4 stages).*$""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.MULTILINE)
        )

        fun extractLeakedThinking(rawText: String): String {
            if (rawText.isBlank()) return ""
            val chunks = mutableListOf<String>()
            CLOSED_THINK_REGEX.findAll(rawText).forEach { m ->
                val inner = m.value.replace(Regex("""</?(?:think|thought)>""", RegexOption.IGNORE_CASE), "").trim()
                if (inner.isNotBlank()) chunks += inner
            }
            OPEN_THINK_TAIL_REGEX.find(rawText)?.let { m ->
                val inner = m.value.replace(Regex("""^<(?:think|thought)>""", RegexOption.IGNORE_CASE), "").trim()
                if (inner.isNotBlank()) chunks += inner
            }
            AioStagedCreationEngine.extractStageDrafts(rawText).forEach { draft ->
                chunks += "**${draft.stageName}**\n${draft.content}"
            }
            return chunks.joinToString("\n\n").trim()
        }

        fun sanitizeForDisplay(rawText: String, keepWriteConfirmations: Boolean = true): String {
            if (rawText.isBlank()) return ""
            var out = rawText
            out = CLOSED_THINK_REGEX.replace(out, "")
            out = OPEN_THINK_TAIL_REGEX.replace(out, "")
            out = stripAllToolAndDraftMarkup(out, keepWriteConfirmations = keepWriteConfirmations)
            out = OPEN_TOOL_TAIL_REGEX.replace(out, "")
            out = OPEN_ACTION_FENCE_TAIL_REGEX.replace(out, "")
            out = PROMPT_LEAK_LINE_REGEX.replace(out, "")
            return out.replace(Regex("\n{3,}"), "\n\n").trimStart()
        }

        fun detectStreamingActivityHint(rawText: String): String? {
            if (rawText.contains("<offload_codespace", ignoreCase = true) ||
                rawText.contains("\"offload_codespace\"", ignoreCase = true)
            ) {
                return "Preparing Codespace autonomous offload..."
            }
            if (rawText.contains("<tool_call", ignoreCase = true) ||
                rawText.contains("```aio-action", ignoreCase = true)
            ) {
                return "Preparing tool invocation..."
            }
            return null
        }
    }
}
