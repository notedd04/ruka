package com.example.engine

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

enum class AutoTodoStatus(val wireName: String) {
    PENDING("pending"),
    IN_PROGRESS("in_progress"),
    COMPLETED("completed");

    companion object {
        fun fromWire(raw: String): AutoTodoStatus = when (raw.trim().lowercase()) {
            "in_progress", "in-progress", "active", "running", "working", "/" -> IN_PROGRESS
            "completed", "done", "complete", "finished", "x" -> COMPLETED
            else -> PENDING
        }
    }
}

data class AutoTodoItem(
    val id: String,
    val content: String,
    val status: AutoTodoStatus = AutoTodoStatus.PENDING
)

/**
 * Lightweight, non-blocking auto-todo state modeled after Claude Code's TodoWrite:
 * - Full-list replacement on every write.
 * - At most one item may be IN_PROGRESS at any time.
 * - Never blocks execution for user approval or writes filler PLAN.md files.
 */
class AutoTodoTracker {
    private val _items = MutableStateFlow<List<AutoTodoItem>>(emptyList())
    val items: StateFlow<List<AutoTodoItem>> = _items.asStateFlow()

    fun replaceFromJson(rawJson: String): List<AutoTodoItem> {
        val parsed = AutoTodoParser.parse(rawJson)
        _items.value = parsed
        return parsed
    }

    fun replace(newItems: List<AutoTodoItem>): List<AutoTodoItem> {
        val normalized = AutoTodoParser.normalize(newItems)
        _items.value = normalized
        return normalized
    }

    fun clear() {
        _items.value = emptyList()
    }

    fun markAllCompleted() {
        val current = _items.value
        if (current.isEmpty()) return
        _items.value = current.map { it.copy(status = AutoTodoStatus.COMPLETED) }
    }
}

object AutoTodoParser {
    private const val MAX_ITEMS = 8
    private val jsonParser = Json { ignoreUnknownKeys = true; isLenient = true }

    fun parse(rawJson: String): List<AutoTodoItem> {
        val trimmed = rawJson.trim()
        if (trimmed.isEmpty()) return emptyList()
        val array: JsonArray = runCatching {
            val root = jsonParser.parseToJsonElement(trimmed)
            when (root) {
                is JsonArray -> root
                is JsonObject -> (root["todos"] ?: root["items"] ?: root["tasks"]) as? JsonArray ?: JsonArray(emptyList())
                else -> JsonArray(emptyList())
            }
        }.getOrElse { return emptyList() }

        val raw = mutableListOf<AutoTodoItem>()
        for (i in array.indices) {
            when (val el = array[i]) {
                is JsonObject -> {
                    val content = listOf("content", "title", "text", "label")
                        .firstNotNullOfOrNull { key -> (el[key] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() } }
                        .orEmpty()
                    if (content.isBlank()) continue
                    val id = (el["id"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty().ifBlank { "t${i + 1}" }
                    val statusRaw = (el["status"] as? JsonPrimitive)?.contentOrNull ?: "pending"
                    raw += AutoTodoItem(id = id, content = content.take(90), status = AutoTodoStatus.fromWire(statusRaw))
                }
                is JsonPrimitive -> {
                    val content = el.contentOrNull?.trim().orEmpty()
                    if (content.isNotBlank()) {
                        raw += AutoTodoItem(id = "t${i + 1}", content = content.take(90), status = AutoTodoStatus.PENDING)
                    }
                }
                else -> Unit
            }
        }
        return normalize(raw)
    }

    /** Enforces unique IDs, caps size, and guarantees at most one IN_PROGRESS item. */
    fun normalize(items: List<AutoTodoItem>): List<AutoTodoItem> {
        val seen = HashSet<String>()
        var seenInProgress = false
        val out = mutableListOf<AutoTodoItem>()
        for (item in items) {
            val cleanContent = item.content.trim().take(90)
            if (cleanContent.isBlank()) continue
            val key = cleanContent.lowercase()
            if (!seen.add(key)) continue
            val effectiveStatus = when (item.status) {
                AutoTodoStatus.IN_PROGRESS -> if (!seenInProgress) {
                    seenInProgress = true
                    AutoTodoStatus.IN_PROGRESS
                } else {
                    AutoTodoStatus.PENDING
                }
                else -> item.status
            }
            out += AutoTodoItem(
                id = item.id.ifBlank { "t${out.size + 1}" },
                content = cleanContent,
                status = effectiveStatus
            )
            if (out.size >= MAX_ITEMS) break
        }
        return out
    }

    fun formatCompactStatus(items: List<AutoTodoItem>): String? {
        if (items.isEmpty()) return null
        val active = items.firstOrNull { it.status == AutoTodoStatus.IN_PROGRESS }
        val done = items.count { it.status == AutoTodoStatus.COMPLETED }
        return when {
            active != null -> active.content
            done == items.size -> "Completed ${items.size} steps"
            else -> "$done of ${items.size} steps done"
        }
    }

    fun formatModelReceipt(items: List<AutoTodoItem>): String {
        if (items.isEmpty()) return "Checklist cleared."
        val done = items.count { it.status == AutoTodoStatus.COMPLETED }
        val active = items.firstOrNull { it.status == AutoTodoStatus.IN_PROGRESS }
        return buildString {
            append("Checklist updated ($done/${items.size} done")
            if (active != null) append(", active: ${active.content}")
            append("). Continue executing without pausing.")
        }
    }

    private val TRACE_TODO_MARKER_REGEX = Regex("""\[\[AUTO_TODOS_JSON:(\[.*?\])\]\]""")

    fun encodeTraceMarker(items: List<AutoTodoItem>): String {
        if (items.isEmpty()) return ""
        val arr = JsonArray(
            items.map { item ->
                JsonObject(
                    mapOf(
                        "id" to JsonPrimitive(item.id),
                        "content" to JsonPrimitive(item.content),
                        "status" to JsonPrimitive(item.status.wireName)
                    )
                )
            }
        )
        return "[[AUTO_TODOS_JSON:${arr}]]"
    }

    fun extractFromTrace(trace: String): List<AutoTodoItem> {
        if (trace.isBlank()) return emptyList()
        val match = TRACE_TODO_MARKER_REGEX.findAll(trace).lastOrNull() ?: return emptyList()
        return parse(match.groupValues[1])
    }

    fun stripTraceMarker(trace: String): String {
        var out = TurnTimelineCodec.stripTraceMarker(trace)
        if (!out.contains("[[AUTO_TODOS_JSON:", ignoreCase = false)) return out
        return TRACE_TODO_MARKER_REGEX.replace(out, "")
            .replace(Regex("""\n{3,}"""), "\n\n")
            .trim()
    }
}

/**
 * Formats internal tool calls and reasoning traces into clean, human-readable
 * Claude-style status headers and summary sentences — hiding low-level tool syntax.
 */
object ToolActivityFormatter {

    data class LabelPair(val active: String, val past: String)

    private val TOOL_LABELS: List<Pair<Regex, LabelPair>> = listOf(
        Regex("""grep_project|search_index|github_search_code|search_memory""", RegexOption.IGNORE_CASE) to
            LabelPair("Searching project", "Searched project"),
        Regex("""list_files|get_repo_map|get_index_overview|github_repo_tree|creations_list""", RegexOption.IGNORE_CASE) to
            LabelPair("Checking project files", "Checked project files"),
        Regex("""read_file|read_symbol|read_region|read_for_task|read_local_source|github_read_file""", RegexOption.IGNORE_CASE) to
            LabelPair("Reading source files", "Read source files"),
        Regex("""todo_write|plan_update|plan\.update|plan_show|plan\.show|plan_create|plan\.create""", RegexOption.IGNORE_CASE) to
            LabelPair("Updating checklist", "Updated checklist"),
        Regex("""write_files_batch|dusk_scaffold""", RegexOption.IGNORE_CASE) to
            LabelPair("Creating files", "Created files"),
        Regex("""write_file|github_write_file""", RegexOption.IGNORE_CASE) to
            LabelPair("Writing code", "Wrote code"),
        Regex("""apply_patch|patch_symbol|patch_region|move_file|delete_file""", RegexOption.IGNORE_CASE) to
            LabelPair("Editing code", "Edited code"),
        Regex("""preview_verify""", RegexOption.IGNORE_CASE) to
            LabelPair("Verifying preview", "Verified preview"),
        Regex("""dusk_check|validate_index""", RegexOption.IGNORE_CASE) to
            LabelPair("Running checks", "Ran checks"),
        Regex("""dusk_build_apk""", RegexOption.IGNORE_CASE) to
            LabelPair("Building APK", "Built APK"),
        Regex("""dusk_sync""", RegexOption.IGNORE_CASE) to
            LabelPair("Syncing project", "Synced project"),
        Regex("""web_search""", RegexOption.IGNORE_CASE) to
            LabelPair("Searching the web", "Searched the web"),
        Regex("""read_url""", RegexOption.IGNORE_CASE) to
            LabelPair("Reading webpage", "Read webpage"),
        Regex("""generate_image|create_image|image_generation""", RegexOption.IGNORE_CASE) to
            LabelPair("Creating artwork", "Created artwork"),
        Regex("""generate_vector_icon|generate_css_icon""", RegexOption.IGNORE_CASE) to
            LabelPair("Crafting icon", "Crafted icon"),
        Regex("""generate_music_track|compose_song|create_song|generate_song""", RegexOption.IGNORE_CASE) to
            LabelPair("Composing audio", "Composed audio"),
        Regex("""generate_voice_audio|text_to_speech|synthesize_voice""", RegexOption.IGNORE_CASE) to
            LabelPair("Generating voice", "Generated voice"),
        Regex("""codespace_ensure|codespace_exec|codespace""", RegexOption.IGNORE_CASE) to
            LabelPair("Running cloud task", "Ran cloud task"),
        Regex("""github_list_repos""", RegexOption.IGNORE_CASE) to
            LabelPair("Checking repositories", "Checked repositories"),
        Regex("""save_memory""", RegexOption.IGNORE_CASE) to
            LabelPair("Saving context", "Saved context"),
        Regex("""aio_attach""", RegexOption.IGNORE_CASE) to
            LabelPair("Attaching preview", "Attached preview"),
        Regex("""shell""", RegexOption.IGNORE_CASE) to
            LabelPair("Running check", "Ran check")
    )

    fun labelForTool(toolName: String): LabelPair {
        val clean = toolName.trim()
        return TOOL_LABELS.firstOrNull { (rx, _) -> rx.containsMatchIn(clean) }?.second
            ?: LabelPair("Working on it", "Updated project")
    }

    fun activeLabelForRawText(rawText: String): String {
        if (rawText.contains("offload_codespace", ignoreCase = true)) {
            return "Starting cloud workspace"
        }
        return TOOL_LABELS.firstOrNull { (rx, _) -> rx.containsMatchIn(rawText) }?.second?.active
            ?: "Working on it"
    }

    /** Replaces ugly low-level tool tokens or jargon with crisp natural-language labels. */
    fun humanizeStepLabel(raw: String): String {
        val trimmed = raw.trim()
            .removePrefix("Running ")
            .removePrefix("Auto-running ")
            .trimEnd('…', '.')
            .trim()
        if (trimmed.isBlank()) return ""
        val lower = trimmed.lowercase()
        // If it explicitly mentions internal tool syntax, map to clean label.
        if (lower.contains("dusk_scaffold") ||
            lower.contains("clean architecture modules") ||
            lower.contains("implementation plan & roadmap") ||
            lower.contains("preparing tool invocation") ||
            lower.contains("aio_index") ||
            lower.contains("cached source slice") ||
            lower.contains("indexed symbol slice") ||
            lower.contains("roadmap step") ||
            lower.contains("point brief") ||
            lower.contains("plan_create") ||
            lower.contains("plan.create") ||
            lower.contains("plan_update") ||
            lower.contains("plan.update")
        ) {
            return when {
                lower.contains("plan") || lower.contains("roadmap") || lower.contains("brief") -> "Updating checklist"
                lower.contains("scaffold") || lower.contains("clean architecture") -> "Setting up files"
                lower.contains("read") || lower.contains("slice") || lower.contains("symbol") -> "Reading source files"
                lower.contains("index") -> "Searching project"
                else -> "Working on it"
            }
        }
        return trimmed
            .replace(Regex("""\b[a-z]+_[a-z_]+\b""")) { m ->
                TOOL_LABELS.firstOrNull { (rx, _) -> rx.matches(m.value) }?.second?.active ?: m.value.replace('_', ' ')
            }
            .replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
            .take(64)
    }

    /**
     * Composes a natural Claude-style summary sentence such as:
     * "Searched project and checked files — now building your creation."
     */
    fun buildSummarySentence(
        pastLabels: List<String>,
        activeLabel: String? = null
    ): String {
        val distinctPast = pastLabels.map { it.trim() }.filter { it.isNotBlank() }.distinct().take(4)
        val pastClause = when (distinctPast.size) {
            0 -> ""
            1 -> distinctPast[0]
            2 -> "${distinctPast[0]} and ${distinctPast[1].lowercase()}"
            else -> distinctPast.dropLast(1).joinToString(", ") { it } +
                ", and ${distinctPast.last().lowercase()}"
        }
        val cleanActive = activeLabel?.trim()?.trimEnd('…', '.')
        return when {
            pastClause.isNotBlank() && !cleanActive.isNullOrBlank() ->
                "$pastClause — now ${cleanActive.replaceFirstChar { it.lowercase() }}."
            pastClause.isNotBlank() ->
                "$pastClause."
            !cleanActive.isNullOrBlank() ->
                "$cleanActive."
            else -> ""
        }
    }
}
