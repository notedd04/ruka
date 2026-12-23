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
    val resultDetail: String = "",
    val parseError: String? = null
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
        "read_local_source",
        "read_file",
        "list_files",
        "grep_project",
        "preview_verify",
        "dusk_check",
        "plan_show",
        "plan.show",
        "aio_attach",
        "read_memory",
        "search_memory",
        "get_repo_map",
        "get_index_overview",
        "search_index",
        "read_region",
        "read_symbol",
        "read_category",
        "read_for_task",
        "validate_index",
        "device_diagnostics",
        "creations_list",
        "drive_list",
        "drive_read",
        "docs_read",
        "maps_search",
        "calendar_list",
        "gmail_list",
        "codespaces_list",
        "codespace_inspect",
        "codespace_machines",
        "codespace_task_status",
        "github_list_repos",
        "github_repo_tree",
        "github_read_file",
        "github_search_code",
        "github_list_releases"
    )

    val OFFLOAD_TOOL_NAMES: Set<String> = setOf(
        "offload_codespace"
    )

    val AUTONOMOUS_SANDBOX_WRITE_TOOLS: Set<String> = setOf(
        "write_file",
        "write_files_batch",
        "delete_file",
        "move_file",
        "dusk_scaffold",
        "shell",
        "plan_create",
        "plan.create",
        "plan_update",
        "plan.update",
        "apply_patch",
        "apply_patch_hunks",
        "patch_symbol",
        "patch_region",
        "save_memory",
        "bootstrap_index",
        "update_index",
        "generate_image",
        "create_image",
        "image_generation",
        "generate_vector_icon",
        "generate_css_icon",
        "generate_voice_audio",
        "text_to_speech",
        "synthesize_voice",
        "generate_music_track",
        "compose_song",
        "create_song",
        "generate_song",
        "codespace_ensure",
        "codespace_exec",
        "codespace_stop",
        "codespace_export",
        "codespace_update"
    )

    val WRITE_OR_EXTERNAL_TOOL_NAMES: Set<String> = setOf(
        "write_file",
        "write_files_batch",
        "delete_file",
        "move_file",
        "dusk_scaffold",
        "rollback_file",
        "shell",
        "plan_create",
        "plan.create",
        "plan_update",
        "plan.update",
        "apply_patch",
        "apply_patch_hunks",
        "patch_symbol",
        "patch_region",
        "save_memory",
        "bootstrap_index",
        "update_index",
        "generate_image",
        "create_image",
        "image_generation",
        "generate_vector_icon",
        "generate_css_icon",
        "generate_voice_audio",
        "text_to_speech",
        "synthesize_voice",
        "generate_music_track",
        "compose_song",
        "create_song",
        "generate_song",
        "codespace_ensure",
        "codespace_exec",
        "codespace_stop",
        "codespace_export",
        "codespace_update",
        "drive_backup",
        "drive_upload",
        "docs_create",
        "maps_directions",
        "calendar_create",
        "gmail_draft",
        "gmail_send",
        "codespace_action",
        "github_create_repo",
        "github_delete_repo",
        "github_write_file",
        "github_create_branch",
        "github_create_pr",
        "github_trigger_workflow",
        "github_create_release",
        "dusk_sync",
        "dusk_build_apk",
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

    fun isAutonomousSandboxWrite(invocation: AioToolInvocation): Boolean {
        val norm = invocation.toolName.lowercase().trim()
        if (norm in AUTONOMOUS_SANDBOX_WRITE_TOOLS) return true
        if (norm == "codespace_action") {
            val action = runCatching { JSONObject(invocation.rawJson).optString("action", "ensure") }
                .getOrDefault("ensure")
                .trim()
                .lowercase()
            return action !in setOf("delete", "remove", "destroy")
        }
        return false
    }

    private val OS_GATED_TOOL_NAMES: Set<String> = (
        DeviceActionHelper.KNOWN_ACTION_TYPES - setOf("device_diagnostics", "copy_text")
        ) + setOf("maps_directions", "install_apk", "request_permission")

    /**
     * Returns true when executing this tool opens an Android OS runtime permission, system intent,
     * chooser, or APK installer prompt — which must ALWAYS prompt the user even when Auto-Approve is ON.
     */
    fun requiresOsPromptGate(toolName: String): Boolean =
        toolName.lowercase().trim() in OS_GATED_TOOL_NAMES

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

        append("\n\nTool Invocation Format (ALL tools below ARE LIVE & executable in this chat):")
        append("\n• Preferred format: `<tool_call name=\"TOOL_NAME\">{\"arg\":\"value\"}</tool_call>` (or native `tool_calls`).")
        append("\n• Compatible JSON fence: ```` ```aio-action {\"type\":\"TOOL_NAME\", ...}``` ````.")
        append("\n• IMPORTANT: Every tool listed here works directly right now — emit the tool tag instead of saying you lack a tool. Never repeat tool instructions verbatim or leave unfinished tags in prose.")

        append("\n\nREAD & SYNTHESIS TOOLS (auto-executed silently — call them directly; NEVER ask the user permission or ask which line range to inspect):")
        append("\n  - web_search: {\"query\":\"...\"}")
        append("\n  - read_url: {\"url\":\"https://...\"}")
        append("\n  - shell: {\"cmd\":\"ls src\" or \"aio check\"} — Project workspace shell at /projects/<slug>/ (POSIX + limited PowerShell; optional dusk status|df|tree). Prefer list_files / grep_project / read_file for routine inspection.")
        append("\n  - plan_create: {\"plan_title\":\"...\",\"plan_markdown\":\"detailed approach & files\",\"points\":[{\"id\":\"P1\",\"title\":\"...\",\"check\":\"aio check\",\"deliverable\":\"src/...\"}]} — Creates docs/ROADMAP.md & docs/PLAN.md (Plan mode: 2–8 concrete steps only; no filler milestones; real PLAN.md).")
        append("\n  - plan_update: {\"id\":\"P1\",\"action\":\"status|reword|add|remove|reorder\",\"status\":\"done|blocked|skipped|in_progress\",\"title\":\"optional\",\"reason\":\"required for skip/remove/reorder\",\"evidence\":\"passing check output\"} — Mutates roadmap with engine validation.")
        append("\n  - plan_show: {} — Reads current phase, docs/ROADMAP.md, active point brief (.aio/work/Pn.md), and findings.")
        append("\n  - aio_attach: {\"path\":\"src/index.html\",\"note\":\"optional summary\"} — Emits a rich clickable aio://project/<id>/<path>@r<n> card in chat.")
        append("\n  - dusk_scaffold: {\"title\":\"My App\",\"template\":\"android|game|web\",\"storage\":\"github|google_drive|dusk_local\",\"force\":false} — Empty multi-file project skeleton only. Skip for single playable HTML/game/motion (use one ```aio fence + preview_verify). Default template inferred from title; android only when needed.")
        append("\n  - list_files: {\"prefix\":\"optional src/\",\"filter\":\"optional .js\"} — Lists project workspace files with line counts, sizes, and languages.")
        append("\n  - grep_project: {\"query\":\"symbol or regex\",\"regex\":false,\"max_hits\":60} — Searches all workspace files and returns exact path:line excerpts.")
        append("\n  - preview_verify: {\"timeout_ms\":5200} — Compiles, bundles, and renders the app in an offscreen mobile WebView returning runtime JS errors, blank-frame, collapsed-canvas, and overflow diagnostics.")
        append("\n  - dusk_check: {\"retry\":false} — Runs the structured Dusk project compiler & verifier (HTML/CSS/JS or Android/Kotlin), returning exact file:line findings, hash, and bundle readiness.")
        append("\n  - read_file: {\"path\":\"...\",\"known_hash\":\"optional\",\"start_line\":1,\"end_line\":300,\"symbol\":\"optional\"} — Semantic-cache file reader (returns unchanged if hash matches, diff if changed, structure if large, or bounded range up to 300 lines/call).")
        append("\n  - write_file: {\"path\":\"src/index.html\",\"content\":\"...\",\"expected_hash\":\"optional\",\"rewrite_reason\":\"required when replacing >45% of existing file\"} — Transactional atomic file writer with automatic .history/ snapshot & pre-commit syntax gate.")
        append("\n  - write_files_batch: {\"files\":[{\"path\":\"...\",\"content\":\"...\",\"rewrite_reason\":\"optional\"}]} — Writes multiple workspace files in one batch (use for real multi-file projects, not single HTML games).")
        append("\n  - delete_file: {\"path\":\"...\",\"reason\":\"...\"} — Atomically deletes a workspace file after snapshotting to .history/ and logging to patch journal.")
        append("\n  - move_file: {\"source_path\":\"...\",\"dest_path\":\"...\",\"overwrite\":false} — Atomically moves/renames a workspace file with .history/ snapshot & cache sync.")
        append("\n  - rollback_file: {\"snapshot_id\":\"latest\"} — Instantly restores a prior snapshot from .history/.")
        append("\n  - apply_patch: {\"file_path\":\"...\",\"old_string\":\"exact unique snippet\",\"new_string\":\"replacement\",\"replace_all\":false,\"expected_hash\":\"optional\",\"reason\":\"...\"} — Precise incremental search-and-replace edit; NEVER rewrite a whole file for small changes.")
        append("\n  - apply_patch_hunks: {\"file_path\":\"...\",\"hunks\":[{\"context_before\":[],\"old_lines\":[],\"new_lines\":[],\"context_after\":[]}],\"expected_hash\":\"optional\",\"dry_run\":false} — Multi-hunk patch for distant regions.")
        append("\n  - AIO_INDEX v2 TARGETED TOOLS (mandatory for indexed files — inspect overview/symbols/regions instead of reading whole files): bootstrap_index, get_index_overview, search_index, read_region, read_symbol, read_category, read_for_task, patch_symbol, patch_region, update_index, validate_index.")
        append("\n  - save_memory / read_memory / search_memory / get_repo_map — Persistent project memory bank & compact symbol skeleton.")
        append("\n  - read_local_source: {\"target\":\"active_creation_source|pasted_text\",\"artifact_id\":\"optional id\",\"start_line\":1,\"end_line\":200} — Bounded line-range reader (max 200 lines/call).")
        append("\n  - generate_image: {\"prompt\":\"...\",\"aspectRatio\":\"1:1\"}")
        append("\n  - generate_vector_icon: {\"name\":\"app_icon\",\"type\":\"svg|css\",\"style\":\"modern|minimal\",\"size\":\"48dp\",\"prompt\":\"...\"} — Generates production-grade SVG vector icons or CSS icons with professional widths, viewBox, and M3 styling.")
        append("\n  - generate_voice_audio: {\"text\":\"Spoken script\",\"voice\":\"Aoede\"}")
        append("\n  - generate_music_track: {\"title\":\"Track Title\",\"prompt\":\"Arrangement notes\",\"style\":\"synthwave|lofi|ambient|cinematic|pop\",\"bpm\":112,\"bars\":8,\"key\":\"Am\"} — Offline procedural WAV synthesizer (procedural_synth_wav: chords/bass/drums, not cloud AI music).")
        append("\n  - device_diagnostics: {}")
        append("\n  - creations_list: {\"query\":\"optional\"}")
        append("\n  - maps_search: {\"query\":\"place or address\"}")
        if (!compactForVoice) {
            append("\n  - drive_list / drive_read / docs_read / calendar_list / gmail_list / codespaces_list")
            if (caps.hasCodespaces) {
                append("\n  - codespace_ensure: {\"repo\":\"optional owner/repo\",\"branch\":\"optional\",\"machine\":\"optional\"} — AUTOMATICALLY finds an awake/sleeping Codespace, wakes it, OR creates & starts a new Codespace if none exists.")
                append("\n  - codespace_inspect: {\"name\":\"optional codespace_name\"} — Inspect live state, machine specs, uncommitted status, and tunnel URL.")
                append("\n  - codespace_machines: {\"repo\":\"owner/repo\",\"branch\":\"optional\"} — List available CPU/RAM machine tiers for a repo.")
                append("\n  - codespace_exec: {\"task\":\"shell|python\",\"payload\":\"command or script\",\"repo\":\"optional owner/repo\",\"name\":\"optional codespace_name\",\"cwd\":\"optional\"} — Ensures/wakes a Codespace and runs shell/Python directly inside it.")
                append("\n  - codespace_stop: {\"name\":\"codespace_name\"} / codespace_export: {\"name\":\"codespace_name\",\"createBranch\":true} / codespace_update: {\"name\":\"codespace_name\",\"idleTimeoutMinutes\":30}")
                append("\n  - github_list_repos: {\"limit\":20}")
                append("\n  - github_repo_tree: {\"repo\":\"owner/repo\",\"branch\":\"main\"}")
                append("\n  - github_read_file: {\"repo\":\"owner/repo\",\"path\":\"src/...\",\"ref\":\"main\"}")
                append("\n  - github_search_code: {\"repo\":\"owner/repo\",\"query\":\"...\"}")
                append("\n  - github_list_releases: {\"repo\":\"owner/repo\"}")
                append("\n  - codespace_task_status: {\"taskId\":\"...\"}")
            }
        }

        if (!compactForVoice) {
            append("\n\nAUTONOMOUS CODESPACE OFFLOAD (UNLIMITED BACKGROUND EXECUTION):")
            if (caps.hasCodespaces) {
                append("\n  When building complex multi-module apps, 3D WebGL/Three.js worlds, PyTorch transformers, ML experiments, or full verification suites that benefit from heavy compute, real Playwright headless browser playtesting, and durable background execution even if the phone locks or goes offline, emit:")
                append("\n  <offload_codespace title=\"Short Title\" target=\"game|3d|app|ml|experiment\">Detailed engineering specification, architecture, physics/data model, and acceptance criteria</offload_codespace>")
                append("\n  Once emitted, AIO immediately ensures/boots your workspace Codespace + Actions runner on your private GitHub workspace (${caps.workspaceRepoFullName.ifBlank { "aio-workspace" }}) and streams compact delta status updates, reasoning steps, Playwright screenshots, and verified artifacts back to the user.")
                append("\n  CODESPACE AUTONOMY RULE: Whenever a user mentions Codespaces, repositories, cloud environments, or running/testing remotely, ALWAYS proactively invoke `codespace_ensure` (which prefers finding/waking OR creating and starting a new Codespace without requiring the user to ask 'create' or 'start'), `github_list_repos`, `codespaces_list`, or `codespace_exec` right away. Never say 'I sent a request' without calling the tool and reporting the verified live output.")
            } else {
                append("\n  offload_codespace is currently NOT_CONNECTED (no GitHub account connected yet). If remote cloud offload is needed, tell the user cleanly they can connect GitHub in Settings, or build the complete creation directly on-device.")
            }
        }

        append("\n\nEXTERNAL & DEVICE ACTIONS (user confirmation card):")
        if (!compactForVoice) {
            append("\n  - dusk_sync ({\"backend\":\"github|google_drive|dusk_local\",\"repo\":\"optional owner/repo\",\"commit_message\":\"optional\"}), dusk_build_apk ({\"action\":\"build|status\",\"repo\":\"optional owner/repo\",\"run_id\":0,\"sync_first\":true,\"wait_seconds\":0}), drive_upload ({\"fileName\":\"file.html\",\"mimeType\":\"text/html\",\"content\":\"...\",\"source_path\":\"optional\",\"base64_content\":\"optional\"}), drive_backup, docs_create, maps_directions, calendar_create, gmail_draft, gmail_send, codespace_action ({\"action\":\"delete\",\"name\":\"...\"}), github_create_repo ({\"name\":\"...\",\"description\":\"...\",\"private\":true}), github_delete_repo ({\"repo\":\"owner/name\"}), github_write_file ({\"repo\":\"owner/name\",\"path\":\"...\",\"content\":\"...\",\"branch\":\"main\"}), github_create_branch ({\"repo\":\"owner/name\",\"branch\":\"feat/...\",\"from\":\"main\"}), github_create_pr ({\"repo\":\"owner/name\",\"title\":\"...\",\"head\":\"...\",\"base\":\"main\"}), github_trigger_workflow ({\"repo\":\"owner/name\",\"workflow\":\"ci.yml\",\"ref\":\"main\"}), github_create_release ({\"repo\":\"owner/name\",\"tag_name\":\"v1.0.0\",\"name\":\"...\",\"body\":\"...\",\"repo_asset_path\":\"tasks/.../dist/index.html\",\"draft\":false,\"prerelease\":false}), bridge_run ({\"task\":\"python|shell\",\"payload\":\"...\"})")
        }
        if (includeDeviceActions) {
            append("\n  - device_action (direct Android hardware & app intents — works immediately via confirmation card, NEVER claim you lack phone/flashlight access): action=flashlight (state: on|off|toggle), volume (direction: up|down|mute|unmute), play_music (query), media_control (command: play|pause|next|previous), open_app (app), open_app_settings (app), open_play_store (query|app), open_settings (section: main|wifi|bluetooth|sound|display|battery|apps), search_web, search_youtube, open_url, navigate_maps, set_alarm, set_timer, add_calendar_event, send_email, draft_sms, dial, copy_text, share_text.")
        }
        append("\nRules: Only call tools when genuinely useful. Never claim a tool or external write succeeded before receiving its verified output.")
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
            "read_local_source",
            "Read a bounded line slice (max 200 lines per call) from the active creation source or an attached large pasted text artifact. Never re-read the same line range.",
            JSONObject()
                .put("target", strProp("One of: active_creation_source, pasted_text"))
                .put("artifact_id", strProp("Optional pasted artifact ID from <document id=\"...\" />"))
                .put("start_line", JSONObject().put("type", "integer").put("description", "1-based starting line number"))
                .put("end_line", JSONObject().put("type", "integer").put("description", "1-based inclusive end line number (max 200 lines ahead of start_line)")),
            listOf("target", "start_line", "end_line")
        )
        addTool(
            "shell",
            "Execute a stateful Dusk Virtual OS command inside /projects/<slug>/ (supports cd across /projects/**, PowerShell gci/gc/sls/sl/gl/ni/ri/cpi/mi/cls, POSIX ls/tree/cat/head/tail/sed -n/wc/find/rg/df/du/cp/mv/rm, and aio project|plan|attach|check + dusk doctor|status|df|du|tree|rollback).",
            JSONObject().put("cmd", strProp("Shell or PowerShell command string")),
            listOf("cmd")
        )
        addTool(
            "plan_create",
            "Write docs/ROADMAP.md and docs/PLAN.md. All points MUST start unticked ([ ]); Plan mode requires at least 4 points and substantive plan_markdown.",
            JSONObject()
                .put("plan_title", strProp("Short plan title"))
                .put("plan_markdown", strProp("Detailed architecture blueprint (>80 chars)"))
                .put(
                    "points",
                    JSONObject()
                        .put("type", "array")
                        .put("description", "Ordered list of unticked milestones")
                        .put(
                            "items",
                            JSONObject()
                                .put("type", "object")
                                .put(
                                    "properties",
                                    JSONObject()
                                        .put("id", strProp("Stable ID like P1, P2..."))
                                        .put("title", strProp("Milestone title"))
                                        .put("check", strProp("Verification command (e.g. aio check)"))
                                        .put("deliverable", strProp("Primary file or deliverable path"))
                                )
                        )
                ),
            listOf("points", "plan_markdown")
        )
        addTool(
            "plan_update",
            "Update docs/ROADMAP.md (reword, add, remove, reorder, block, skip, or submit 'done' with real verification evidence). Engine handles routine status changes.",
            JSONObject()
                .put("id", strProp("Point ID like P1, P2"))
                .put("action", strProp("One of: status, reword, add, remove, reorder"))
                .put("status", strProp("One of: in_progress, done, blocked, skipped"))
                .put("title", strProp("Updated or new title"))
                .put("check", strProp("Optional check hint"))
                .put("deliverable", strProp("Optional deliverable path"))
                .put("reason", strProp("Required for skip, block, remove, or reorder of started points"))
                .put("evidence", strProp("Verification output or proof required for status=done")),
            listOf("id")
        )
        addTool(
            "plan_show",
            "Read current phase, docs/ROADMAP.md checklist, active point brief (.aio/work/Pn.md), and findings.",
            JSONObject()
        )
        addTool(
            "aio_attach",
            "Attach a project file in chat as a clickable aio://project/<id>/<path>@r<n> card.",
            JSONObject()
                .put("path", strProp("Relative file path inside /projects/<slug>/ (or project root)"))
                .put("note", strProp("Optional one-line note")),
            listOf("path")
        )
        addTool(
            "dusk_scaffold",
            "Create an empty multi-file project skeleton (android|game|web) only when the workspace is empty and multi-file structure is required. Refused for single-shot games/web toys — use one runnable fence + preview_verify instead. Pass force=true to override.",
            JSONObject()
                .put("title", strProp("Project title"))
                .put("template", strProp("Optional: android, game, or web (inferred from title if omitted)"))
                .put("storage", strProp("Optional: github, google_drive, or dusk_local"))
                .put("force", JSONObject().put("type", "boolean").put("description", "Override empty/single-shot guards")),
            listOf("title")
        )
        addTool(
            "list_files",
            "List workspace files inside /projects/<slug>/ with line count, byte size, and language. Optionally filter by prefix or extension/substring.",
            JSONObject()
                .put("prefix", strProp("Optional folder prefix like src/"))
                .put("filter", strProp("Optional filename substring or extension like .js or .css"))
        )
        addTool(
            "grep_project",
            "Fast case-insensitive text or regex search across workspace files, returning path:line excerpts (capped cleanly).",
            JSONObject()
                .put("query", strProp("Search substring or regex pattern"))
                .put("regex", JSONObject().put("type", "boolean").put("description", "Treat query as regex (default false)"))
                .put("max_hits", JSONObject().put("type", "integer").put("description", "Maximum matches to return (default 60)")),
            listOf("query")
        )
        addTool(
            "preview_verify",
            "Compile, bundle, and run an offscreen mobile WebView playtest/inspection on the active workspace to catch JS runtime errors, blank frames, collapsed canvases, and horizontal overflow.",
            JSONObject()
                .put("timeout_ms", JSONObject().put("type", "integer").put("description", "Inspection timeout in ms (default 5200)"))
        )
        addTool(
            "dusk_check",
            "Run the structured Dusk project compiler & verifier across the active workspace (Web/Game or Android/Kotlin), returning exact file:line findings, severity, content hash, and preview bundle status.",
            JSONObject()
                .put("retry", JSONObject().put("type", "boolean").put("description", "Set true only after user explicitly asks to re-run unchanged files"))
        )
        addTool(
            "write_file",
            "Atomically write or replace a file in the project workspace with automatic .history/ snapshot and pre-commit syntax verification (rolls back on syntax error; replacing >45% of an existing file requires rewrite_reason).",
            JSONObject()
                .put("path", strProp("Project file path"))
                .put("content", strProp("Complete file content"))
                .put("expected_hash", strProp("Optional SHA-256 hash before overwriting"))
                .put("rewrite_reason", strProp("Explicit reason required when replacing >45% of an existing file")),
            listOf("path", "content")
        )
        addTool(
            "write_files_batch",
            "Write multiple modular project files in one batch (each with .history/ snapshot & syntax check).",
            JSONObject()
                .put(
                    "files",
                    JSONObject()
                        .put("type", "array")
                        .put("description", "List of {path, content, rewrite_reason?} objects")
                        .put(
                            "items",
                            JSONObject()
                                .put("type", "object")
                                .put(
                                    "properties",
                                    JSONObject()
                                        .put("path", strProp("Relative file path"))
                                        .put("content", strProp("File contents"))
                                        .put("rewrite_reason", strProp("Optional rewrite reason"))
                                )
                        )
                ),
            listOf("files")
        )
        addTool(
            "dusk_sync",
            "Sync the active Dusk Virtual OS project tree to GitHub (atomic tree commit), Google Drive folder (incremental SHA-256 sync), or local Dusk snapshot.",
            JSONObject()
                .put("backend", strProp("Optional: github, google_drive, or dusk_local"))
                .put("repo", strProp("Optional GitHub owner/repo"))
                .put("commit_message", strProp("Optional commit message"))
        )
        addTool(
            "dusk_build_apk",
            "Sync the modular Android Kotlin/Compose project to GitHub and trigger the free GitHub Actions Gradle workflow to compile an installable APK artifact.",
            JSONObject()
                .put("repo", strProp("Optional GitHub owner/repo"))
                .put("sync_first", JSONObject().put("type", "boolean").put("description", "Push Dusk files before dispatching CI build (default true)"))
        )
        addTool(
            "delete_file",
            "Atomically delete a project workspace file after snapshotting its contents to .history/ and updating the file index.",
            JSONObject()
                .put("path", strProp("Project file path to delete"))
                .put("reason", strProp("Short reason for the patch journal")),
            listOf("path")
        )
        addTool(
            "move_file",
            "Atomically move or rename a project workspace file with .history/ backup, index sync, and optional overwrite.",
            JSONObject()
                .put("source_path", strProp("Existing workspace file path"))
                .put("dest_path", strProp("New destination path inside workspace"))
                .put("overwrite", JSONObject().put("type", "boolean").put("description", "Overwrite destination if it exists (default false)"))
                .put("reason", strProp("Short reason for the patch journal")),
            listOf("source_path", "dest_path")
        )
        addTool(
            "rollback_file",
            "Restore a project file to a prior snapshot in .history/.",
            JSONObject().put("snapshot_id", strProp("Snapshot ID or 'latest'"))
        )
        addTool(
            "read_file",
            "Semantic-cache file reader: returns unchanged if known_hash matches, diff if changed, structure skeleton if large, or bounded line/symbol slice (max 300 lines/call). Call this autonomously whenever you need file contents — do not ask the user first.",
            JSONObject()
                .put("path", strProp("Project file path from <repo_map> or <active_files>"))
                .put("known_hash", strProp("Optional SHA-256 content hash from prior read or patch"))
                .put("start_line", JSONObject().put("type", "integer").put("description", "Optional 1-based start line"))
                .put("end_line", JSONObject().put("type", "integer").put("description", "Optional 1-based inclusive end line (max 300 lines)"))
                .put("symbol", strProp("Optional symbol/function/selector name to jump directly to")),
            listOf("path")
        )
        addTool(
            "apply_patch",
            "Apply a precise edit to an existing file by replacing an exact, unique snippet. NEVER rewrite the whole file for a small change.",
            JSONObject()
                .put("file_path", strProp("Target file path"))
                .put("old_string", strProp("Exact existing text to find; must be unique unless replace_all is true"))
                .put("new_string", strProp("Replacement text"))
                .put("replace_all", JSONObject().put("type", "boolean").put("description", "Replace all exact matches (default false)"))
                .put("expected_hash", strProp("Optional current file SHA-256 hash; rejects with diff if stale"))
                .put("reason", strProp("Short reason for the patch journal")),
            listOf("file_path", "old_string", "new_string")
        )
        addTool(
            "apply_patch_hunks",
            "Apply a multi-hunk patch with context lines when multiple distant regions must change together.",
            JSONObject()
                .put("file_path", strProp("Target file path"))
                .put(
                    "hunks",
                    JSONObject()
                        .put("type", "array")
                        .put("description", "Ordered list of hunks with context_before, old_lines, new_lines, context_after")
                        .put(
                            "items",
                            JSONObject()
                                .put("type", "object")
                                .put(
                                    "properties",
                                    JSONObject()
                                        .put("context_before", JSONObject().put("type", "array").put("description", "Lines before target").put("items", strProp("Line")))
                                        .put("old_lines", JSONObject().put("type", "array").put("description", "Exact lines to replace").put("items", strProp("Line")))
                                        .put("new_lines", JSONObject().put("type", "array").put("description", "Replacement lines").put("items", strProp("Line")))
                                        .put("context_after", JSONObject().put("type", "array").put("description", "Lines after target").put("items", strProp("Line")))
                                )
                        )
                )
                .put("expected_hash", strProp("Optional current file SHA-256 hash"))
                .put("dry_run", JSONObject().put("type", "boolean").put("description", "Preview diff without writing (default false)")),
            listOf("file_path", "hunks")
        )
        addTool(
            "save_memory",
            "Save a durable fact, research finding, architecture decision, or draft to the Project Memory Bank.",
            JSONObject()
                .put("title", strProp("Short descriptive title"))
                .put("content", strProp("Detailed durable markdown note"))
                .put("type", strProp("One of: fact, research, architecture, draft, file_tree, decision"))
                .put("tags", JSONObject().put("type", "array").put("description", "Optional keyword tags").put("items", strProp("Tag"))),
            listOf("title", "content", "type")
        )
        addTool(
            "read_memory",
            "Read a specific memory entry by title, or list entries by type or index.",
            JSONObject()
                .put("title", strProp("Optional memory entry title"))
                .put("type", strProp("Optional filter: fact, research, architecture, draft, file_tree, decision"))
        )
        addTool(
            "search_memory",
            "Search the Project Memory Bank by keyword or topic query.",
            JSONObject()
                .put("query", strProp("Search query"))
                .put("top_k", JSONObject().put("type", "integer").put("description", "Max entries to return (default 5)")),
            listOf("query")
        )
        addTool(
            "get_repo_map",
            "Return a compact symbol skeleton of the project within a token budget.",
            JSONObject()
                .put("token_budget", JSONObject().put("type", "integer").put("description", "Token budget (default 1024)"))
                .put("focus_path", strProp("Optional file path to prioritize"))
        )
        addTool(
            "bootstrap_index",
            "Scan a project file and build a 100%-coverage AIO_INDEX v2 manifest (embedded + cached in code_index_cache).",
            JSONObject()
                .put("path", strProp("Target cached file path (optional; defaults to active project file)"))
                .put("embed", JSONObject().put("type", "boolean").put("description", "Embed <script id=\"aio-index\"> in HTML/AIO source (default true)"))
        )
        addTool(
            "get_index_overview",
            "Return the AIO_INDEX v2 category tree, symbols, coverage percentage, and file hash without reading full file contents.",
            JSONObject().put("path", strProp("Target file path (optional)"))
        )
        addTool(
            "search_index",
            "Search indexed AIO_INDEX v2 symbols by query keyword or category prefix.",
            JSONObject()
                .put("query", strProp("Symbol, keyword, or description query"))
                .put("category", strProp("Optional category prefix filter (e.g. ui, domain, bridge, service)"))
                .put("path", strProp("Optional file path")),
            listOf("query")
        )
        addTool(
            "read_region",
            "Read ONLY a bounded line range [start_line..end_line] from an indexed project file.",
            JSONObject()
                .put("path", strProp("File path"))
                .put("start_line", JSONObject().put("type", "integer").put("description", "1-based start line"))
                .put("end_line", JSONObject().put("type", "integer").put("description", "1-based inclusive end line")),
            listOf("path", "start_line", "end_line")
        )
        addTool(
            "read_symbol",
            "Resolve a symbol in AIO_INDEX v2 and read ONLY that symbol's bounded lines plus content hash.",
            JSONObject()
                .put("path", strProp("File path"))
                .put("symbol", strProp("Symbol name or ID from AIO_INDEX v2")),
            listOf("path", "symbol")
        )
        addTool(
            "read_category",
            "List and inspect symbols belonging to a specific AIO_INDEX v2 category prefix (e.g. ui.*, bridge.*, service.*).",
            JSONObject()
                .put("path", strProp("File path"))
                .put("category", strProp("Category prefix (app, ui, domain, data, service, bridge, security, asset, test, config, docs, generated, custom)"))
                .put("include_code", JSONObject().put("type", "boolean").put("description", "Include bounded snippets for matching symbols (default true)")),
            listOf("category")
        )
        addTool(
            "read_for_task",
            "Plan and read only the minimal indexed symbols/regions relevant to a task or bug description.",
            JSONObject()
                .put("task", strProp("Task or bug description"))
                .put("path", strProp("Optional file path"))
                .put("max_symbols", JSONObject().put("type", "integer").put("description", "Max symbols to read (default 4)")),
            listOf("task")
        )
        addTool(
            "patch_symbol",
            "Apply a targeted edit strictly within an indexed symbol's line bounds, enforcing expected_hash, feature contract lock, and identity lock.",
            JSONObject()
                .put("file_path", strProp("Target file path"))
                .put("symbol", strProp("Indexed symbol name or ID"))
                .put("old_string", strProp("Exact existing snippet inside symbol (or omit to replace entire symbol block)"))
                .put("new_string", strProp("Replacement code"))
                .put("expected_hash", strProp("Expected SHA-256 hash before patching"))
                .put("reason", strProp("Short reason for patch journal")),
            listOf("file_path", "symbol", "new_string")
        )
        addTool(
            "patch_region",
            "Apply a targeted edit strictly within a bounded line range [start_line..end_line], enforcing expected_hash, feature contract, and identity lock.",
            JSONObject()
                .put("file_path", strProp("Target file path"))
                .put("start_line", JSONObject().put("type", "integer").put("description", "1-based start line"))
                .put("end_line", JSONObject().put("type", "integer").put("description", "1-based end line"))
                .put("old_string", strProp("Exact snippet inside region (or omit to replace full region)"))
                .put("new_string", strProp("Replacement text"))
                .put("expected_hash", strProp("Expected SHA-256 hash before patching"))
                .put("reason", strProp("Short reason for patch journal")),
            listOf("file_path", "start_line", "end_line", "new_string")
        )
        addTool(
            "update_index",
            "Rebuild and persist AIO_INDEX v2 entries for a file, rejecting unknown categories.",
            JSONObject()
                .put("path", strProp("Target file path"))
                .put("embed", JSONObject().put("type", "boolean").put("description", "Embed updated index in HTML/AIO (default true)")),
            listOf("path")
        )
        addTool(
            "validate_index",
            "Validate AIO_INDEX v2 presence, 100% coverage, valid category taxonomy, and hash synchronization.",
            JSONObject().put("path", strProp("Target file path (optional)"))
        )
        addTool(
            "generate_image",
            "Generate a verified artwork or visual asset inline in chat and Creations.",
            JSONObject()
                .put("prompt", strProp("Detailed visual prompt"))
                .put("aspectRatio", strProp("1:1, 16:9, 9:16, 4:3, or 3:4")),
            listOf("prompt")
        )
        addTool(
            "generate_voice_audio",
            "Synthesize spoken voice narration or audio clip saved inline in chat and Creations.",
            JSONObject()
                .put("text", strProp("Spoken script text"))
                .put("voice", strProp("Optional voice persona name")),
            listOf("text")
        )
        addTool(
            "generate_music_track",
            "Synthesize an offline procedural WAV loop (procedural_synth_wav — local chords/bass/drum synth, not cloud AI music) saved inline in chat and Vault.",
            JSONObject()
                .put("title", strProp("Song or track title"))
                .put("prompt", strProp("Mood and arrangement notes"))
                .put("style", strProp("synthwave, lofi, ambient, cinematic, pop, or electronic"))
                .put("bpm", JSONObject().put("type", "integer").put("description", "Tempo between 68 and 172"))
                .put("bars", JSONObject().put("type", "integer").put("description", "Length in 4-beat bars (4 to 16)"))
                .put("key", strProp("Musical key such as Am, C, Dm, Fm")),
            listOf("title")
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
        addTool(
            "maps_search",
            "Look up a place, address, or Google Maps location details and coordinates.",
            JSONObject().put("query", strProp("Place name or street address")),
            listOf("query")
        )
        addTool(
            "maps_directions",
            "Open Google Maps navigation or directions to a destination (requires user confirmation).",
            JSONObject()
                .put("destination", strProp("Destination address or place name"))
                .put("mode", strProp("driving, walking, transit, or cycling")),
            listOf("destination")
        )

        if (caps.hasWorkspaceConsent || caps.isGoogleSignedIn) {
            addTool(
                "drive_list",
                "List or search files in the user's Google Drive.",
                JSONObject().put("query", strProp("Optional search query"))
            )
            addTool(
                "drive_read",
                "Read preview text of a Google Drive file by fileId.",
                JSONObject().put("fileId", strProp("Google Drive file ID")),
                listOf("fileId")
            )
            addTool(
                "docs_read",
                "Read the plain-text contents of a Google Docs document by documentId.",
                JSONObject().put("documentId", strProp("Google Docs document ID")),
                listOf("documentId")
            )
            addTool(
                "docs_create",
                "Create a new Google Doc in the user's Google Drive (requires user confirmation).",
                JSONObject()
                    .put("title", strProp("Document title"))
                    .put("body", strProp("Document body content")),
                listOf("title")
            )
            addTool(
                "calendar_list",
                "List upcoming events from Google Calendar.",
                JSONObject()
            )
            addTool(
                "gmail_list",
                "Search or list recent emails in Gmail.",
                JSONObject().put("query", strProp("Optional Gmail search query"))
            )
            addTool(
                "drive_backup",
                "Save a JSON workspace backup to Google Drive (requires user confirmation).",
                JSONObject().put("fileName", strProp("Backup filename"))
            )
            addTool(
                "drive_upload",
                "Upload any file, text, code, Creation, pasted artifact, or attached binary file (PDF, image, zip, HTML, JSON, etc.) to Google Drive (requires user confirmation).",
                JSONObject()
                    .put("fileName", strProp("Destination file name in Google Drive (e.g. report.pdf, game.html, notes.txt)"))
                    .put("mimeType", strProp("Optional MIME type (e.g. text/html, text/plain, application/json, application/pdf, image/png)"))
                    .put("content", strProp("Optional UTF-8 text/code content to upload"))
                    .put("source_path", strProp("Optional cached project path, pasted artifact path, local asset path, or chat attachment name"))
                    .put("base64_content", strProp("Optional Base64-encoded binary content when uploading generated/encoded bytes"))
                    .put("description", strProp("Optional Google Drive file description")),
                listOf("fileName")
            )
            addTool(
                "calendar_create",
                "Create a Google Calendar event (requires user confirmation).",
                JSONObject()
                    .put("summary", strProp("Event title"))
                    .put("startIso", strProp("ISO-8601 start timestamp"))
                    .put("endIso", strProp("ISO-8601 end timestamp"))
                    .put("description", strProp("Event notes")),
                listOf("summary", "startIso")
            )
            addTool(
                "gmail_draft",
                "Create a Gmail draft (requires user confirmation).",
                JSONObject()
                    .put("to", strProp("Recipient email"))
                    .put("subject", strProp("Email subject"))
                    .put("body", strProp("Email body")),
                listOf("to", "subject")
            )
            addTool(
                "gmail_send",
                "Send an email via Gmail (requires user confirmation).",
                JSONObject()
                    .put("to", strProp("Recipient email"))
                    .put("subject", strProp("Email subject"))
                    .put("body", strProp("Email body")),
                listOf("to", "subject", "body")
            )
        }

        addTool(
            "device_action",
            "Control the user's Android device hardware or launch system/app actions via confirmation card (flashlight/torch, volume, music playback, open_app, open_settings, alarm, timer, email, sms, dial, search_web, search_youtube, open_url, copy_text, share_text).",
            JSONObject()
                .put("action", strProp("One of: flashlight, volume, play_music, media_control, open_app, open_app_settings, open_settings, open_play_store, set_alarm, set_timer, add_calendar_event, search_web, search_youtube, open_url, navigate_maps, send_email, draft_sms, dial, copy_text, share_text"))
                .put("state", strProp("For flashlight: on, off, or toggle"))
                .put("direction", strProp("For volume: up, down, mute, or unmute"))
                .put("command", strProp("For media_control: play, pause, next, or previous"))
                .put("app", strProp("Target app name or package for open_app / open_app_settings / open_play_store"))
                .put("section", strProp("For open_settings: main, wifi, bluetooth, sound, display, battery, apps"))
                .put("query", strProp("Search query for play_music, search_web, search_youtube, open_play_store"))
                .put("destination", strProp("Destination address/place for navigate_maps"))
                .put("url", strProp("URL for open_url"))
                .put("text", strProp("Text for copy_text or share_text"))
                .put("hour", JSONObject().put("type", "integer").put("description", "Alarm hour 0-23"))
                .put("minute", JSONObject().put("type", "integer").put("description", "Alarm minute 0-59"))
                .put("seconds", JSONObject().put("type", "integer").put("description", "Timer duration in seconds"))
                .put("title", strProp("Title/label for alarm, timer, or calendar event"))
                .put("startIso", strProp("ISO-8601 start time for add_calendar_event"))
                .put("to", strProp("Recipient email address for send_email"))
                .put("subject", strProp("Subject for send_email"))
                .put("body", strProp("Message body for send_email or draft_sms"))
                .put("number", strProp("Phone number for draft_sms or dial")),
            listOf("action")
        )

        if (caps.hasRemoteBridge) {
            addTool(
                "bridge_run",
                "Execute Python or shell task on the user's configured Colab/Remote Compute bridge (requires user confirmation).",
                JSONObject()
                    .put("task", strProp("python or shell"))
                    .put("payload", strProp("Code or command to execute")),
                listOf("task", "payload")
            )
        }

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
                "github_list_repos",
                "List repositories owned or accessible by the connected GitHub account.",
                JSONObject().put("limit", JSONObject().put("type", "integer").put("description", "Max repos to list (default 20)"))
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
                "github_list_releases",
                "List published and draft releases in a connected GitHub repository.",
                JSONObject().put("repo", strProp("owner/repo (defaults to private aio-workspace)"))
            )
            addTool(
                "codespaces_list",
                "List the user's GitHub Codespaces and machine states.",
                JSONObject()
            )
            addTool(
                "codespace_ensure",
                "Ensure a live GitHub Codespace is ready right now: finds an existing Codespace, wakes a stopped one automatically, OR creates and boots a new Codespace on the target or workspace repo without requiring explicit create/start instructions.",
                JSONObject()
                    .put("repo", strProp("Optional owner/repo (defaults to existing Codespace repo or private aio-workspace)"))
                    .put("branch", strProp("Optional git branch/ref"))
                    .put("machine", strProp("Optional machine spec name (auto-selects 2-4 core >=8GB if omitted)"))
            )
            addTool(
                "codespace_inspect",
                "Inspect detailed status, state, machine tier, uncommitted changes, and daemon URL of a Codespace.",
                JSONObject().put("name", strProp("Codespace machine slug name"))
            )
            addTool(
                "codespace_machines",
                "List available Codespace VM machine types (CPUs, RAM, disk, prebuild) for a repository.",
                JSONObject()
                    .put("repo", strProp("owner/repo (defaults to aio-workspace)"))
                    .put("branch", strProp("Optional branch name")),
                listOf("repo")
            )
            addTool(
                "codespace_exec",
                "Ensure/wake a Codespace automatically and execute a shell command or Python script inside its workspace.",
                JSONObject()
                    .put("task", strProp("shell or python"))
                    .put("payload", strProp("Command or Python code to run"))
                    .put("repo", strProp("Optional owner/repo"))
                    .put("name", strProp("Optional specific Codespace name"))
                    .put("cwd", strProp("Optional relative working directory")),
                listOf("payload")
            )
            addTool(
                "codespace_stop",
                "Suspend/stop a running GitHub Codespace.",
                JSONObject().put("name", strProp("Codespace name")),
                listOf("name")
            )
            addTool(
                "codespace_export",
                "Export uncommitted changes from a Codespace into a Git branch.",
                JSONObject()
                    .put("name", strProp("Codespace name"))
                    .put("createBranch", JSONObject().put("type", "boolean").put("description", "Create an export branch (default true)")),
                listOf("name")
            )
            addTool(
                "codespace_update",
                "Update Codespace display name, machine tier, or idle timeout minutes.",
                JSONObject()
                    .put("name", strProp("Codespace name"))
                    .put("displayName", strProp("New display name"))
                    .put("machine", strProp("New machine type name"))
                    .put("idleTimeoutMinutes", JSONObject().put("type", "integer").put("description", "Idle timeout in minutes (5-240)")),
                listOf("name")
            )
            addTool(
                "github_create_repo",
                "Create a new GitHub repository for the connected user (requires user confirmation).",
                JSONObject()
                    .put("name", strProp("Repository name"))
                    .put("description", strProp("Short repository description"))
                    .put("private", JSONObject().put("type", "boolean").put("description", "True for private repository")),
                listOf("name")
            )
            addTool(
                "github_delete_repo",
                "Delete a GitHub repository owned by the connected user (requires explicit user confirmation).",
                JSONObject().put("repo", strProp("owner/repo slug")),
                listOf("repo")
            )
            addTool(
                "github_write_file",
                "Commit a new or updated file to any connected GitHub repository (requires user confirmation).",
                JSONObject()
                    .put("repo", strProp("owner/repo slug (defaults to private aio-workspace)"))
                    .put("path", strProp("Repository-relative file path"))
                    .put("content", strProp("Complete file text content"))
                    .put("branch", strProp("Target branch (optional, defaults to repo default branch)"))
                    .put("message", strProp("Commit message")),
                listOf("path", "content")
            )
            addTool(
                "github_create_branch",
                "Create a new branch in a connected GitHub repository (requires user confirmation).",
                JSONObject()
                    .put("repo", strProp("owner/repo slug"))
                    .put("branch", strProp("New branch name"))
                    .put("from", strProp("Source branch (optional)")),
                listOf("repo", "branch")
            )
            addTool(
                "github_create_pr",
                "Open a GitHub Pull Request (requires user confirmation).",
                JSONObject()
                    .put("repo", strProp("owner/repo slug"))
                    .put("title", strProp("Pull request title"))
                    .put("head", strProp("Source branch name"))
                    .put("base", strProp("Target base branch (optional)"))
                    .put("body", strProp("Pull request description")),
                listOf("repo", "title", "head")
            )
            addTool(
                "github_trigger_workflow",
                "Trigger a workflow_dispatch GitHub Actions workflow in a connected repo (requires user confirmation).",
                JSONObject()
                    .put("repo", strProp("owner/repo slug"))
                    .put("workflow", strProp("Workflow file name (e.g. build.yml) or ID"))
                    .put("ref", strProp("Git ref/branch (optional)")),
                listOf("repo", "workflow")
            )
            addTool(
                "github_create_release",
                "Create and publish a GitHub Release on a repository with optional release notes, local file asset, or built repository/Codespace artifact attachment (requires user confirmation).",
                JSONObject()
                    .put("repo", strProp("owner/repo slug (defaults to private aio-workspace)"))
                    .put("tag_name", strProp("Git tag version such as v1.0.0"))
                    .put("name", strProp("Release title"))
                    .put("body", strProp("Release notes markdown (optional; auto-generated if empty)"))
                    .put("target_commitish", strProp("Branch or commit SHA (optional)"))
                    .put("draft", JSONObject().put("type", "boolean").put("description", "True for draft release"))
                    .put("prerelease", JSONObject().put("type", "boolean").put("description", "True for pre-release"))
                    .put("asset_path", strProp("Optional local app-generated file path to attach as a release asset"))
                    .put("repo_asset_path", strProp("Optional path inside the GitHub repo (e.g. built in Codespace under tasks/<id>/dist/...) to attach directly as a release asset"))
                    .put("asset_name", strProp("Optional display filename for the uploaded release asset")),
                listOf("tag_name")
            )
            addTool(
                "codespace_action",
                "Control a GitHub Codespace lifecycle (ensure/create/start/stop auto-execute immediately; delete asks user confirmation).",
                JSONObject()
                    .put("action", strProp("One of: ensure, create, start, stop, inspect, export, delete"))
                    .put("name", strProp("Existing Codespace name (for start/stop/inspect/export/delete)"))
                    .put("repo", strProp("Repository owner/repo (optional for ensure/create)"))
                    .put("branch", strProp("Optional branch name (default main)")),
                listOf("action")
            )
        }

        return tools
    }

    /**
     * Converts an OpenAI-format tools schema array into Gemini REST `function_declarations` array
     * so both Firebase AI and personal Gemini REST SSE streams share one unified tool surface.
     */
    fun toGeminiFunctionDeclarationsJson(openAiToolsJson: String?): JSONArray {
        val out = JSONArray()
        if (openAiToolsJson.isNullOrBlank()) return out
        val src = runCatching { JSONArray(openAiToolsJson) }.getOrNull() ?: return out
        for (i in 0 until src.length()) {
            val fn = src.optJSONObject(i)?.optJSONObject("function") ?: continue
            val name = fn.optString("name").trim()
            if (name.isBlank()) continue
            val desc = fn.optString("description").trim()
            val params = fn.optJSONObject("parameters")
            out.put(JSONObject().apply {
                put("name", name)
                if (desc.isNotBlank()) put("description", desc)
                val props = params?.optJSONObject("properties")
                if (props != null && props.length() > 0) {
                    put("parameters", params)
                }
            })
        }
        return out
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
            val rawArgs = call.argumentsJson.trim().ifBlank { "{}" }
            try {
                // Validate strict JSON object and pass call.name explicitly so inner "type" cannot hijack tool dispatch
                val validated = JSONObject(rawArgs)
                appendIfUnique(parseInvocation(validated.toString(), declaredToolName = call.name))
            } catch (ex: org.json.JSONException) {
                appendIfUnique(
                    parseInvocation(
                        rawJson = rawArgs,
                        declaredToolName = call.name,
                        parseErrorOverride = "Invalid JSON arguments for ${call.name}: ${ex.message}"
                    )
                )
            }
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
            val parsedXml = parseXmlToolCallBody(attrName, body)
            if (parsedXml != null) {
                appendIfUnique(
                    parseInvocation(
                        rawJson = parsedXml.argsJson,
                        declaredToolName = parsedXml.declaredName.ifBlank { null },
                        parseErrorOverride = parsedXml.parseError
                    )
                )
            }
        }

        // 4. Anthropic-style <invoke name="...">...</invoke>
        XML_INVOKE_REGEX.findAll(markdown).forEach { match ->
            val toolName = match.groupValues[1].trim()
            val inner = match.groupValues[2]
            val obj = JSONObject()
            XML_PARAM_REGEX.findAll(inner).forEach { p ->
                obj.put(p.groupValues[1].trim(), p.groupValues[2].trim())
            }
            appendIfUnique(parseInvocation(obj.toString(), declaredToolName = toolName))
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
            if (!obj.has("title") || obj.optString("title").isBlank()) {
                obj.put("title", attrs["title"].orEmpty().ifBlank { "Codespace Build" })
            }
            if (!obj.has("target") || obj.optString("target").isBlank()) {
                obj.put("target", attrs["target"] ?: attrs["targettype"] ?: "app")
            }
            appendIfUnique(parseInvocation(obj.toString(), declaredToolName = "offload_codespace"))
        }

        // 6. Legacy [WEB_SEARCH: ...] / [READ_URL: ...] markers
        WebResearchClient.extractAgentToolCalls(markdown).forEach { call ->
            when (call) {
                is WebToolCall.Search -> {
                    val json = JSONObject().put("query", call.query).toString()
                    appendIfUnique(parseInvocation(json, declaredToolName = "web_search"))
                }
                is WebToolCall.ReadUrl -> {
                    val json = JSONObject().put("url", call.url).toString()
                    appendIfUnique(parseInvocation(json, declaredToolName = "read_url"))
                }
            }
        }

        return out
    }

    private data class ParsedXmlBody(
        val declaredName: String,
        val argsJson: String,
        val parseError: String? = null
    )

    private fun parseXmlToolCallBody(attrName: String, body: String): ParsedXmlBody? {
        if (body.isBlank() && attrName.isNotBlank()) {
            return ParsedXmlBody(declaredName = attrName, argsJson = "{}")
        }
        val trimmed = body.trim()
        if (trimmed.startsWith("{")) {
            return try {
                val jsonObj = JSONObject(trimmed)
                val resolvedName = attrName.ifBlank {
                    jsonObj.optString("type").ifBlank { jsonObj.optString("name").ifBlank { jsonObj.optString("tool") } }
                }
                val nestedArgs = jsonObj.optJSONObject("arguments") ?: jsonObj.optJSONObject("parameters")
                val finalObj = nestedArgs?.let { JSONObject(it.toString()) } ?: JSONObject(jsonObj.toString())
                ParsedXmlBody(declaredName = resolvedName, argsJson = finalObj.toString())
            } catch (ex: org.json.JSONException) {
                if (attrName.isNotBlank()) {
                    ParsedXmlBody(
                        declaredName = attrName,
                        argsJson = trimmed,
                        parseError = "Invalid JSON arguments for $attrName: ${ex.message}"
                    )
                } else null
            }
        }
        // Fallback XML child tags: <name>...</name><arguments>{...}</arguments>
        val nameMatch = Regex("""<name>([\s\S]*?)</name>""", RegexOption.IGNORE_CASE).find(body)?.groupValues?.get(1)?.trim()
        val argsMatch = Regex("""<(?:arguments|args|parameters)>([\s\S]*?)</(?:arguments|args|parameters)>""", RegexOption.IGNORE_CASE)
            .find(body)?.groupValues?.get(1)?.trim()
        val finalName = attrName.ifBlank { nameMatch.orEmpty() }
        if (finalName.isBlank()) return null
        if (argsMatch.isNullOrBlank()) {
            return ParsedXmlBody(declaredName = finalName, argsJson = "{}")
        }
        return try {
            val argsObj = JSONObject(argsMatch)
            ParsedXmlBody(declaredName = finalName, argsJson = argsObj.toString())
        } catch (ex: org.json.JSONException) {
            ParsedXmlBody(
                declaredName = finalName,
                argsJson = argsMatch,
                parseError = "Invalid JSON arguments for $finalName: ${ex.message}"
            )
        }
    }

    fun parseInvocation(
        rawJson: String,
        declaredToolName: String? = null,
        parseErrorOverride: String? = null
    ): AioToolInvocation? {
        val parsedObj = try {
            JSONObject(rawJson.trim())
        } catch (ex: org.json.JSONException) {
            if (!declaredToolName.isNullOrBlank()) {
                val canonical = normalizeToolAlias(declaredToolName.lowercase().trim())
                val category = when {
                    canonical in OFFLOAD_TOOL_NAMES -> ToolCategory.OFFLOAD
                    canonical in READ_TOOL_NAMES -> ToolCategory.READ
                    canonical in WRITE_OR_EXTERNAL_TOOL_NAMES -> ToolCategory.WRITE_OR_EXTERNAL
                    else -> return null
                }
                return AioToolInvocation(
                    toolName = canonical,
                    category = category,
                    title = canonical.replace('_', ' ').replaceFirstChar { it.uppercase() },
                    subtitle = "Malformed JSON arguments",
                    rawJson = rawJson.trim(),
                    requiresNetwork = false,
                    parseError = parseErrorOverride ?: "Invalid JSON arguments for $canonical: ${ex.message}"
                )
            }
            return null
        }

        val obj = parsedObj
        val rawType = if (!declaredToolName.isNullOrBlank()) {
            declaredToolName.lowercase().trim()
        } else {
            obj.optString("type")
                .ifBlank { obj.optString("tool") }
                .ifBlank { obj.optString("action") }
                .ifBlank { obj.optString("name") }
                .lowercase()
                .trim()
        }
        val type = normalizeToolAlias(rawType)
        if (type.isBlank()) return null

        if (parseErrorOverride != null) {
            val category = when {
                type in OFFLOAD_TOOL_NAMES -> ToolCategory.OFFLOAD
                type in READ_TOOL_NAMES -> ToolCategory.READ
                type in WRITE_OR_EXTERNAL_TOOL_NAMES -> ToolCategory.WRITE_OR_EXTERNAL
                else -> return null
            }
            return AioToolInvocation(
                toolName = type,
                category = category,
                title = type.replace('_', ' ').replaceFirstChar { it.uppercase() },
                subtitle = "Malformed JSON arguments",
                rawJson = rawJson.trim(),
                requiresNetwork = false,
                parseError = parseErrorOverride
            )
        }

        if (type in setOf("device_action", "phone_action", "android_action")) {
            val subAction = obj.optString("action")
                .ifBlank { obj.optString("command_type") }
                .lowercase()
                .trim()
                .ifBlank {
                    when {
                        obj.has("state") -> "flashlight"
                        obj.has("direction") -> "volume"
                        obj.has("command") -> "media_control"
                        obj.has("section") -> "open_settings"
                        obj.has("destination") -> "navigate_maps"
                        obj.has("app") -> "open_app"
                        else -> ""
                    }
                }
            if (subAction in DeviceActionHelper.KNOWN_ACTION_TYPES) {
                return parseInvocation(obj.toString(), declaredToolName = subAction)
            }
        }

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
                "read_local_source" -> {
                    val tgt = obj.optString("target", "active_creation_source").trim().ifBlank { "active_creation_source" }
                    val sLine = obj.optInt("start_line", 1).coerceAtLeast(1)
                    val eLine = obj.optInt("end_line", sLine + 119).coerceAtLeast(sLine)
                    Triple(
                        "Read Local Source",
                        "$tgt · L$sLine–$eLine",
                        false
                    )
                }
                "read_file" -> {
                    val p = obj.optString("path").ifBlank { obj.optString("file_path") }.trim().ifBlank { "file" }
                    val sym = obj.optString("symbol").trim()
                    val sub = if (sym.isNotBlank()) "$p · symbol=$sym" else p
                    Triple("Read File", sub.take(64), false)
                }
                "plan_show" -> Triple("Inspect Plan & Brief", "docs/ROADMAP.md & .aio/work/", false)
                "aio_attach" -> Triple(
                    "Attach Project File",
                    obj.optString("path").ifBlank { "src/index.html" }.take(64),
                    false
                )
                "list_files" -> {
                    val pref = obj.optString("prefix").trim()
                    val flt = obj.optString("filter").trim()
                    val sub = listOf(pref, flt).filter { it.isNotBlank() }.joinToString(" · ").ifBlank { "Workspace tree" }
                    Triple("List Project Files", sub.take(64), false)
                }
                "grep_project" -> Triple(
                    "Search Project Code",
                    obj.optString("query").ifBlank { "pattern" }.take(64),
                    false
                )
                "preview_verify" -> Triple(
                    "Verify Live Preview",
                    "Compile, bundle & offscreen mobile playtest",
                    false
                )
                "dusk_check" -> Triple("Run Dusk Project Check", "Compile & verify workspace files", false)
                "read_memory" -> Triple(
                    "Read Project Memory",
                    obj.optString("title").ifBlank { obj.optString("type").ifBlank { "MEMORY.md index" } }.take(64),
                    false
                )
                "search_memory" -> Triple(
                    "Search Project Memory",
                    obj.optString("query").take(64),
                    false
                )
                "get_repo_map" -> Triple(
                    "Build Repo Map",
                    obj.optString("focus_path").ifBlank { "Project symbol skeleton" }.take(64),
                    false
                )
                "get_index_overview" -> Triple(
                    "Index Overview",
                    obj.optString("path").ifBlank { "AIO_INDEX v2" }.take(64),
                    false
                )
                "search_index" -> Triple(
                    "Search Index",
                    obj.optString("query").ifBlank { obj.optString("category", "symbols") }.take(64),
                    false
                )
                "read_region" -> Triple(
                    "Read Code Region",
                    "${obj.optString("path").ifBlank { "file" }} L${obj.optInt("start_line", 1)}-${obj.optInt("end_line", 60)}".take(64),
                    false
                )
                "read_symbol" -> Triple(
                    "Read Indexed Symbol",
                    "${obj.optString("symbol", "symbol")} · ${obj.optString("path", "")}".trim(' ', '·').take(64),
                    false
                )
                "read_category" -> Triple(
                    "Read Index Category",
                    obj.optString("category", "ui.*").take(64),
                    false
                )
                "read_for_task" -> Triple(
                    "Task Context Slice",
                    obj.optString("task", "task").take(64),
                    false
                )
                "validate_index" -> Triple(
                    "Validate AIO Index",
                    obj.optString("path").ifBlank { "active file" }.take(64),
                    false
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
                "docs_read" -> Triple(
                    "Google Docs",
                    "Read Google Doc ${obj.optString("documentId").ifBlank { obj.optString("fileId") }.take(36)}",
                    true
                )
                "maps_search" -> Triple(
                    "Google Maps",
                    obj.optString("query").ifBlank { "Search places & coordinates" },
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
                "codespace_inspect" -> Triple(
                    "Inspect Codespace",
                    obj.optString("name").ifBlank { "Inspect Codespace details" },
                    true
                )
                "codespace_machines" -> Triple(
                    "Codespace Machines",
                    obj.optString("repo").ifBlank { "Check available VM tiers" },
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
                "github_list_repos" -> Triple(
                    "GitHub Repositories",
                    "List connected GitHub repositories",
                    true
                )
                "github_list_releases" -> Triple(
                    "GitHub Releases",
                    obj.optString("repo").ifBlank { "aio-workspace" },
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
                "shell" -> {
                    val c = obj.optString("cmd").ifBlank { obj.optString("command") }.trim().ifBlank { "dusk status" }
                    Triple("Dusk Shell", c.take(64), false)
                }
                "plan_create" -> Triple(
                    "Create Plan & Roadmap",
                    obj.optString("plan_title").ifBlank { "${obj.optJSONArray("points")?.length() ?: 0} roadmap points" }.take(64),
                    false
                )
                "plan_update" -> {
                    val pid = obj.optString("id", "P1")
                    val act = obj.optString("status").ifBlank { obj.optString("action", "update") }
                    Triple("Update Plan ($pid)", "$pid -> $act".take(64), false)
                }
                "dusk_scaffold" -> {
                    val t = obj.optString("template", "android").trim().ifBlank { "android" }
                    val ttl = obj.optString("title", "Workspace").trim().ifBlank { "Workspace" }
                    Triple("Scaffold Clean Architecture", "$ttl ($t)".take(64), false)
                }
                "write_file" -> {
                    val p = obj.optString("path").ifBlank { obj.optString("file_path") }.trim().ifBlank { "file" }
                    Triple("Write File", p.take(64), false)
                }
                "write_files_batch" -> {
                    val count = obj.optJSONArray("files")?.length() ?: 0
                    Triple("Write Modular Files", "$count file(s) staged".take(64), false)
                }
                "delete_file" -> {
                    val p = obj.optString("path").ifBlank { obj.optString("file_path") }.trim().ifBlank { "file" }
                    Triple("Delete File", p.take(64), false)
                }
                "move_file" -> {
                    val src = obj.optString("source_path").ifBlank { obj.optString("from") }.trim()
                    val dst = obj.optString("dest_path").ifBlank { obj.optString("to") }.trim()
                    Triple("Move File", "$src -> $dst".take(64), false)
                }
                "rollback_file" -> {
                    val sid = obj.optString("snapshot_id").ifBlank { "latest" }
                    Triple("Rollback Snapshot", sid.take(48), false)
                }
                "apply_patch" -> {
                    val p = obj.optString("file_path").ifBlank { obj.optString("path") }.trim().ifBlank { "file" }
                    val rsn = obj.optString("reason").trim()
                    Triple("Apply Patch", if (rsn.isNotBlank()) "$p · $rsn".take(64) else p.take(64), false)
                }
                "apply_patch_hunks" -> {
                    val p = obj.optString("file_path").ifBlank { obj.optString("path") }.trim().ifBlank { "file" }
                    val dry = obj.optBoolean("dry_run", false)
                    Triple(if (dry) "Preview Multi-Hunk Patch" else "Apply Multi-Hunk Patch", p.take(64), false)
                }
                "patch_symbol" -> Triple(
                    "Patch Symbol",
                    "${obj.optString("symbol", "symbol")} · ${obj.optString("file_path").ifBlank { obj.optString("path") }}".trim(' ', '·').take(64),
                    false
                )
                "patch_region" -> Triple(
                    "Patch Region",
                    "${obj.optString("file_path").ifBlank { obj.optString("path") }} L${obj.optInt("start_line", 1)}-${obj.optInt("end_line", 60)}".take(64),
                    false
                )
                "save_memory" -> Triple(
                    "Save Project Memory",
                    obj.optString("title").ifBlank { obj.optString("type", "memory") }.take(64),
                    false
                )
                "bootstrap_index" -> Triple(
                    "Bootstrap AIO Index",
                    obj.optString("path").ifBlank { "active file" }.take(64),
                    false
                )
                "update_index" -> Triple(
                    "Update AIO Index",
                    obj.optString("path").ifBlank { "active file" }.take(64),
                    false
                )
                "generate_image", "create_image", "image_generation" -> Triple(
                    "Generate Artwork",
                    obj.optString("prompt").ifBlank { obj.optString("description") }.ifBlank { "Inline image synthesis" }.take(64),
                    true
                )
                "generate_vector_icon", "generate_css_icon" -> Triple(
                    "Generate Vector Icon",
                    obj.optString("name", "app_icon").take(64),
                    false
                )
                "generate_voice_audio", "text_to_speech", "synthesize_voice" -> Triple(
                    "Generate Voice Audio",
                    obj.optString("text").ifBlank { obj.optString("prompt") }.ifBlank { "Spoken audio synthesis" }.take(64),
                    false
                )
                "generate_music_track", "compose_song", "create_song", "generate_song" -> Triple(
                    "Compose Music Track",
                    obj.optString("title").ifBlank { obj.optString("prompt") }.ifBlank { "Multi-layer audio synthesis" }.take(64),
                    false
                )
                "codespace_ensure" -> Triple(
                    "Ensure Codespace Ready",
                    obj.optString("repo").ifBlank { "Find, wake, or create + start Codespace" },
                    true
                )
                "codespace_exec" -> Triple(
                    "Run in Codespace",
                    obj.optString("payload").ifBlank { "Execute remote command" }.take(64),
                    true
                )
                "codespace_stop" -> Triple(
                    "Stop Codespace",
                    obj.optString("name").ifBlank { "Suspend Codespace" },
                    true
                )
                "codespace_export" -> Triple(
                    "Export Codespace Changes",
                    obj.optString("name").ifBlank { "Push Codespace changes to branch" },
                    true
                )
                "codespace_update" -> Triple(
                    "Update Codespace",
                    obj.optString("name").ifBlank { "Update Codespace settings" },
                    true
                )
                "drive_backup" -> Triple(
                    "Back Up to Google Drive",
                    obj.optString("fileName").ifBlank { "Save workspace JSON backup to Google Drive" },
                    true
                )
                "drive_upload" -> Triple(
                    "Upload File to Google Drive",
                    obj.optString("fileName").ifBlank {
                        obj.optString("source_path").substringAfterLast('/').ifBlank { "Upload file or asset to Google Drive" }
                    }.take(64),
                    true
                )
                "docs_create" -> Triple(
                    "Create Google Doc",
                    obj.optString("title", "Untitled Document").take(64),
                    true
                )
                "maps_directions" -> Triple(
                    "Navigate with Google Maps",
                    obj.optString("destination").ifBlank { obj.optString("query", "Destination") },
                    false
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
                    obj.optString("name").ifBlank { obj.optString("repo", "GitHub Codespace") },
                    true
                )
                "github_create_repo" -> Triple(
                    "Create GitHub Repository",
                    "${obj.optString("name", "aio-project")} (${if (obj.optBoolean("private", true)) "private" else "public"})",
                    true
                )
                "github_delete_repo" -> Triple(
                    "Delete GitHub Repository",
                    obj.optString("repo").ifBlank { "owner/repo" },
                    true
                )
                "github_write_file" -> Triple(
                    "Commit File to GitHub",
                    "${obj.optString("repo").ifBlank { "workspace" }} · ${obj.optString("path", "file")}",
                    true
                )
                "github_create_branch" -> Triple(
                    "Create GitHub Branch",
                    "${obj.optString("branch", "feature")} on ${obj.optString("repo").ifBlank { "repo" }}",
                    true
                )
                "github_create_pr" -> Triple(
                    "Open Pull Request",
                    "${obj.optString("title", "PR")} (${obj.optString("head", "")})",
                    true
                )
                "github_trigger_workflow" -> Triple(
                    "Run GitHub Actions Workflow",
                    "${obj.optString("workflow", "workflow")} on ${obj.optString("repo").ifBlank { "repo" }}",
                    true
                )
                "github_create_release" -> Triple(
                    "Publish GitHub Release",
                    "${obj.optString("tag_name", "v1.0.0")} · ${obj.optString("repo").ifBlank { "workspace repo" }}",
                    true
                )
                "dusk_sync" -> Triple(
                    "Sync Dusk Project",
                    "Target: ${obj.optString("backend").ifBlank { "default storage" }}",
                    obj.optString("backend").lowercase() != "dusk_local"
                )
                "dusk_build_apk" -> Triple(
                    "Build Android APK (GitHub Actions)",
                    obj.optString("repo").ifBlank { "Workspace Android CI workflow" },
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

    private fun normalizeToolAlias(rawType: String): String = when (rawType) {
        "plan.create" -> "plan_create"
        "plan.update" -> "plan_update"
        "plan.show" -> "plan_show"
        else -> rawType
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
                inv == null || inv.category != ToolCategory.WRITE_OR_EXTERNAL || isAutonomousSandboxWrite(inv) -> ""
                else -> match.value
            }
        }
        cleaned = JSON_FENCE_REGEX.replace(cleaned) { match ->
            val raw = match.groupValues[1].trim()
            val inv = parseInvocation(raw)
            when {
                inv == null -> match.value
                !keepWriteConfirmations -> ""
                inv.category != ToolCategory.WRITE_OR_EXTERNAL || isAutonomousSandboxWrite(inv) -> ""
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
        private val CLOSED_TOOL_RESPONSE_REGEX = Regex("""<tool_response(?:\s[^>]*)?>[\s\S]*?</tool_response>""", RegexOption.IGNORE_CASE)
        private val OPEN_TOOL_TAIL_REGEX = Regex("""<(?:tool_call|tool_response|offload_codespace|invoke)(?:\s[^>]*)?>[\s\S]*$|<(?:/?(?:t(?:o(?:o(?:l(?:_(?:c(?:a(?:l(?:l)?)?)?|r(?:e(?:s(?:p(?:o(?:n(?:s(?:e)?)?)?)?)?)?)?)?)?)?)?)?|o(?:f(?:f(?:l(?:o(?:a(?:d(?:_(?:c(?:o(?:d(?:e(?:s(?:p(?:a(?:c(?:e)?)?)?)?)?)?)?)?)?)?)?)?)?)?)?)?|i(?:n(?:v(?:o(?:k(?:e)?)?)?)?)?))(?:\s[^>]*)?$""", RegexOption.IGNORE_CASE)
        private val OPEN_ACTION_FENCE_TAIL_REGEX = Regex("""```(?:aio-action|device-action|aio-tool|action|tool)\b[\s\S]*$""", RegexOption.IGNORE_CASE)
        private val INTERNAL_BRACKET_PLUMBING_REGEX = Regex(
            """^\s*\[(?:PATCH_ERROR|PATCH_OK|CREATIONS_LIST|READ_FILE|LOCAL_SOURCE_SLICE|REPO_MAP|MEMORY_[A-Z0-9_]+|TOOL_ERROR|INDEX_[A-Z0-9_]+|VALIDATION_[A-Z0-9_]+)\b[^\n]*\]?\s*$""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.MULTILINE)
        )
        private val BARE_TOOL_JSON_LINE_REGEX = Regex(
            """^\s*\{\s*"(?:tool|toolName|type)"\s*:\s*"(?:read_file|read_symbol|read_region|read_for_task|read_local_source|patch_symbol|patch_region|apply_patch|apply_patch_hunks|get_index_overview|search_index|bootstrap_index|update_index|validate_index|save_memory|read_memory|search_memory|get_repo_map|list_creations|web_search|read_url)"[^}\n]*\}\s*$""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.MULTILINE)
        )
        private val PROMPT_LEAK_LINE_REGEX = Regex(
            """^\s*(?:=== AIO LIVE TOOLS[\s\S]{0,120}|Tool Invocation Format:|READ & SYNTHESIS TOOLS\b|AUTONOMOUS CODESPACE OFFLOAD\b|EXTERNAL & DEVICE ACTIONS\b|Live Status:\s*Network=|STAGED CREATION WORKFLOW|FINAL SYNTHESIS RULE|SILENT STAGED ARCHITECTURE|CRITICAL OUTPUT RULE|AUTONOMOUS READ RULE|One short control guide|One crisp intro|Plan internally across these 4 stages|Engineering checklist:|Inside EACH stage while reasoning:|Begin the stage with its exact bold title|Emit working draft blocks for that stage using:|Each stage must have its bold title on its own line|In your internal reasoning trace, execute these 4 stages|Wait, looking at the system prompt|I need to follow the STAGED CREATION WORKFLOW|So I need to:\s*$|-\s*Keep all HUD headers below `max\(16px|-\s*Use crisp inline `<svg>` UI icons|-\s*CRITICAL OUTPUT RULE:|-\s*Think through stages with headers|-\s*Emit draft blocks|Assemble final `?aio`? creation directly from verified).*$""",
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
            out = CLOSED_TOOL_RESPONSE_REGEX.replace(out, "")
            out = stripAllToolAndDraftMarkup(out, keepWriteConfirmations = keepWriteConfirmations)
            out = OPEN_TOOL_TAIL_REGEX.replace(out, "")
            out = OPEN_ACTION_FENCE_TAIL_REGEX.replace(out, "")
            out = com.example.ai.PromptInjectionBuilder.stripRoadmapJsonBlocks(out)
            out = com.example.ai.PromptInjectionBuilder.stripPlanBlocks(out)
                .replace(Regex("""<aio_plan(?:\s+title="([^"]*)")?\s*>""", RegexOption.IGNORE_CASE)) { m ->
                    val t = m.groupValues.getOrNull(1)?.trim().orEmpty()
                    if (t.isNotBlank()) "### $t\n\n" else "### Plan\n\n"
                }
                .replace(Regex("""</aio_plan>""", RegexOption.IGNORE_CASE), "")
            out = com.example.gemini.protocol.GeminiTextSanitizer.sanitizeStreamingText(out)
            val parts = out.split("```")
            val rebuilt = StringBuilder()
            parts.forEachIndexed { idx, segment ->
                if (idx > 0) rebuilt.append("```")
                if (idx % 2 == 1) {
                    rebuilt.append(segment)
                } else {
                    var cleanSeg = PROMPT_LEAK_LINE_REGEX.replace(segment, "")
                    cleanSeg = INTERNAL_BRACKET_PLUMBING_REGEX.replace(cleanSeg, "")
                    cleanSeg = BARE_TOOL_JSON_LINE_REGEX.replace(cleanSeg, "")
                    rebuilt.append(cleanSeg)
                }
            }
            return rebuilt.toString().replace(Regex("\n{3,}"), "\n\n").trimStart()
        }

        fun detectStreamingActivityHint(rawText: String): String? {
            if (rawText.contains("<offload_codespace", ignoreCase = true) ||
                rawText.contains("\"offload_codespace\"", ignoreCase = true)
            ) {
                return "Preparing cloud workspace task..."
            }
            if (rawText.contains("<tool_call", ignoreCase = true) ||
                rawText.contains("```aio-action", ignoreCase = true)
            ) {
                return when {
                    rawText.contains("dusk_scaffold", ignoreCase = true) -> "Scaffolding Clean Architecture modules..."
                    rawText.contains("plan_create", ignoreCase = true) || rawText.contains("plan.create", ignoreCase = true) -> "Writing implementation plan & roadmap..."
                    rawText.contains("plan_update", ignoreCase = true) || rawText.contains("plan.update", ignoreCase = true) -> "Validating roadmap step..."
                    rawText.contains("plan_show", ignoreCase = true) || rawText.contains("plan.show", ignoreCase = true) -> "Reading roadmap & point brief..."
                    rawText.contains("aio_attach", ignoreCase = true) -> "Attaching project file..."
                    rawText.contains("write_files_batch", ignoreCase = true) -> "Writing modular workspace files..."
                    rawText.contains("dusk_sync", ignoreCase = true) -> "Syncing Dusk workspace to cloud..."
                    rawText.contains("dusk_build_apk", ignoreCase = true) -> "Compiling Android APK via GitHub Actions..."
                    rawText.contains("patch_symbol", ignoreCase = true) || rawText.contains("patch_region", ignoreCase = true) -> "Applying targeted symbol patch..."
                    rawText.contains("apply_patch", ignoreCase = true) -> "Applying incremental patch..."
                    rawText.contains("read_symbol", ignoreCase = true) || rawText.contains("read_region", ignoreCase = true) || rawText.contains("read_for_task", ignoreCase = true) -> "Reading indexed symbol slice..."
                    rawText.contains("bootstrap_index", ignoreCase = true) || rawText.contains("update_index", ignoreCase = true) || rawText.contains("validate_index", ignoreCase = true) -> "Updating AIO_INDEX v2..."
                    rawText.contains("list_files", ignoreCase = true) -> "Listing workspace files..."
                    rawText.contains("grep_project", ignoreCase = true) -> "Searching workspace code..."
                    rawText.contains("preview_verify", ignoreCase = true) -> "Running offscreen preview verification..."
                    rawText.contains("read_file", ignoreCase = true) -> "Reading cached source slice..."
                    rawText.contains("save_memory", ignoreCase = true) || rawText.contains("search_memory", ignoreCase = true) -> "Updating project memory..."
                    rawText.contains("get_repo_map", ignoreCase = true) -> "Mapping project symbols..."
                    rawText.contains("github_list_repos", ignoreCase = true) -> "Listing GitHub repositories..."
                    rawText.contains("codespace_ensure", ignoreCase = true) -> "Finding or creating Codespace..."
                    rawText.contains("codespace_exec", ignoreCase = true) -> "Running command in Codespace..."
                    rawText.contains("codespace", ignoreCase = true) -> "Managing GitHub Codespace..."
                    rawText.contains("web_search", ignoreCase = true) -> "Searching live web..."
                    rawText.contains("generate_image", ignoreCase = true) || rawText.contains("create_image", ignoreCase = true) -> "Generating artwork..."
                    else -> "Preparing tool invocation..."
                }
            }
            return null
        }
    }
}
