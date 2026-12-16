package com.example.ai

import org.json.JSONArray
import org.json.JSONObject

enum class AgenticPhase(
    val index: Int,
    val label: String
) {
    PLAN(0, "Plan"),
    DESIGN(1, "Design"),
    BUILD(2, "Build"),
    CHECK(3, "Check")
}

data class AgenticRoadmapState(
    val phase: AgenticPhase = AgenticPhase.PLAN,
    val progressPercent: Int = 12,
    val focusingOnStep: String = "Planning architecture & requirements",
    val steps: List<String> = emptyList(),
    val activeStepIndex: Int = 0,
    val isRevision: Boolean = false,
    val awaitingProceed: Boolean = false,
    val planSummary: String = "",
    val startedAtMillis: Long = System.currentTimeMillis()
)

data class PastedArtifactDescriptor(
    val artifactId: String,
    val label: String,
    val language: String,
    val lineCount: Int,
    val previewExcerpt: String
)

/**
 * Provider-aware prompt injection engine for coding & app-creation requests.
 *
 * - Anthropic / Claude models receive Claude-recommended XML structure with `<documents>` placed
 *   FIRST before `<role>`, `<constraints>`, `<instructions>`, and `<thinking>`.
 * - Gemini / AI Studio & OpenAI-compatible models receive Gemini Markdown XML-tag hybrid structure
 *   with large `<context>` first followed by `<role>`, `<constraints>`, and `<task>`.
 * - General chat / Q&A and device command turns intentionally bypass this engine to keep non-coding
 *   conversations lightweight.
 */
object PromptInjectionBuilder {

    const val PASTE_INTERCEPT_THRESHOLD_CHARS = 15_000

    private val ROADMAP_JSON_REGEX = Regex(
        """```(?:json)?\s*\{\s*"roadmap"\s*:\s*\[[\s\S]*?\]\s*\}\s*```|\{\s*"roadmap"\s*:\s*\[[\s\S]*?\]\s*\}""",
        RegexOption.IGNORE_CASE
    )

    fun isAnthropicModel(model: CatalogModel): Boolean =
        model.providerId == ProviderId.ANTHROPIC ||
            model.id.contains("claude", ignoreCase = true)

    fun buildCodingPrompt(
        model: CatalogModel,
        identityName: String,
        autoApproveEnabled: Boolean,
        activeSourceLabel: String? = null,
        activeSourceContent: String? = null,
        pastedArtifacts: List<PastedArtifactDescriptor> = emptyList(),
        stagedWorkflowInstruction: String = "",
        toolManifest: String = "",
        creationCatalogSuffix: String = "",
        extraWorkspaceContext: String = "",
        activeMemorySliceXml: String = "",
        hasCachedActiveTarget: Boolean = false
    ): String {
        val autoApproveStatus = if (autoApproveEnabled) "ENABLED" else "DISABLED"
        val autoApproveRule = if (autoApproveEnabled) {
            "Auto-Approve is ENABLED. Chain your tool calls sequentially to complete the user's request in a single flow. Do not stop to ask for permission. Do not summarize between tool calls."
        } else {
            "Auto-Approve is DISABLED. Read tools run automatically; external writes and OS actions pause for user approval."
        }

        val largeSourceDoc = buildString {
            if (!activeSourceContent.isNullOrBlank()) {
                val safeLabel = activeSourceLabel.orEmpty().ifBlank { "active_creation_source" }
                append(activeSourceContent.trim())
                if (isAnthropicModel(model)) {
                    append("\n<!-- source: ").append(safeLabel).append(" -->")
                }
            }
        }

        val hasDocuments = largeSourceDoc.isNotBlank() || pastedArtifacts.isNotEmpty() || activeMemorySliceXml.isNotBlank()

        val patchConstraintLine = if (hasCachedActiveTarget) {
            "- NEVER rewrite or full-reread the whole file for a targeted edit/repair. Start with `get_index_overview` / `search_index` / `read_for_task`, read ONLY the needed symbol or range (`read_symbol`, `read_region`, `read_file`), and apply targeted edits via `patch_symbol`, `patch_region`, `apply_patch`, or `apply_patch_hunks` (with `expected_hash`), then call `validate_index`."
        } else {
            "- When modifying cached files, NEVER rewrite the entire file; use `get_index_overview` + `read_symbol` / `read_region` and edit via `patch_symbol`, `patch_region`, or `apply_patch`. When creating a brand-new standalone HTML/AIO app, include an `AIO_INDEX` v2 `<script type=\"application/aio-index+json\" id=\"aio-index\">` block or call `bootstrap_index`."
        }
        val executionStepLine = if (hasCachedActiveTarget) {
            "4. CHECK & PATCH: Emit one brief opening planning sentence first, inspect only affected symbols (`read_symbol` / `read_region`), apply targeted patches (`patch_symbol` / `patch_region` / `apply_patch` with `expected_hash`), keep Feature Contract and Identity Lock intact, verify with `validate_index`, and save decisions via `save_memory`."
        } else {
            "4. BUILD & CHECK: Emit one brief opening planning sentence first, then write the complete code inside one runnable ```aio or ```html fence using `window.AIOBridge.callNative()` / `AIO.*` (plus `<script type=\"application/aio-index+json\" id=\"aio-index\">` coverage or `bootstrap_index`), or patch incrementally via `patch_symbol`/`apply_patch`."
        }

        return if (isAnthropicModel(model)) {
            buildString {
                if (hasDocuments) {
                    append("<documents>\n")
                    var docIndex = 1
                    if (activeMemorySliceXml.isNotBlank()) {
                        append("  <document index=\"").append(docIndex++).append("\">\n")
                        append("    <source>active_memory_slice</source>\n")
                        append("    <document_content>\n")
                        append(activeMemorySliceXml).append("\n")
                        append("    </document_content>\n")
                        append("  </document>\n")
                    }
                    if (largeSourceDoc.isNotBlank()) {
                        append("  <document index=\"").append(docIndex++).append("\">\n")
                        append("    <source>active_creation_source</source>\n")
                        append("    <document_content>\n")
                        append(largeSourceDoc).append("\n")
                        append("    </document_content>\n")
                        append("  </document>\n")
                    }
                    pastedArtifacts.forEach { art ->
                        append("  <document index=\"").append(docIndex++)
                            .append("\" id=\"").append(art.artifactId)
                            .append("\" source=\"pasted_text\" lines=\"").append(art.lineCount).append("\">\n")
                        append("    <source>").append(art.label).append("</source>\n")
                        append("    <document_content>\n")
                        append(art.previewExcerpt).append("\n")
                        append("[Large artifact persisted locally (${art.lineCount} lines). Call read_file(path=\"artifacts/${art.artifactId}_${art.label}\", start_line=1, end_line=120) or read_local_source(...) to inspect ranges without re-reading identical spans.]\n")
                        append("    </document_content>\n")
                        append("  </document>\n")
                    }
                    append("</documents>\n\n")
                }

                append("<role>\n")
                append("You are an elite Android App &amp; Interactive Creation Architect (running on ").append(identityName).append("). You will strictly follow the phases below.\n")
                append("</role>\n\n")

                append("<constraints>\n")
                append("- Assume 100% creative freedom. Deliver complete, runnable code with zero stub placeholders.\n")
                append("- NEVER hallucinate external frameworks. ONLY use the injected `aio.*` / `window.AIOBridge` / standard HTML5 Canvas &amp; Three.js vendor libraries.\n")
                append("- Preserve existing aesthetic, palette, brand title/icon identity, and working features (Feature Contract Lock &amp; Identity Lock) when updating or repairing an existing creation.\n")
                append(patchConstraintLine).append("\n")
                append("- Auto-Approve Status: ").append(autoApproveStatus).append("\n")
                append("- ").append(autoApproveRule).append("\n")
                append("- AUTONOMOUS READ RULE: `get_index_overview`, `search_index`, `read_symbol`, `read_region`, `read_for_task`, `read_file`, `read_local_source`, `read_memory`, and `get_repo_map` are silent, auto-executed read tools — NEVER ask the user for permission or ask which line range to inspect. Inspect only the affected indexed slice and patch incrementally.\n")
                append("</constraints>\n\n")

                append("<instructions>\n")
                append("1. PLAN: Start immediately with one short plain-English planning sentence summarizing what you are building or updating.\n")
                append("2. DESIGN: Define the UI layout hierarchy, typography, and Native Kotlin / `window.AIOBridge` APIs.\n")
                append("3. MILESTONES: Emit a concise 4-7 step roadmap JSON object once: `{\"roadmap\": [\"Step 1\", \"Step 2\", \"Step 3\", \"Step 4\"]}`.\n")
                append(executionStepLine).append("\n")
                append("</instructions>\n\n")

                append("<thinking>\n")
                append("Before answering, analyze the constraints, repo_map, and memory_index internally.\n")
                append("</thinking>")

                if (stagedWorkflowInstruction.isNotBlank()) append("\n\n").append(stagedWorkflowInstruction)
                if (toolManifest.isNotBlank()) append(toolManifest)
                if (creationCatalogSuffix.isNotBlank()) append(creationCatalogSuffix)
                if (extraWorkspaceContext.isNotBlank()) append("\n\n").append(extraWorkspaceContext)
            }
        } else {
            // Gemini & OpenAI-compatible style: place stable static prefix FIRST (role, constraints, workflow, tools)
            // and per-turn dynamic source/memory/context AFTER so Gemini implicit prefix caching stays warm across turns.
            buildString {
                append("<role>\n")
                append("You are an elite Android App &amp; Interactive Creation Architect (running on ").append(identityName).append("). You are precise, analytical, and persistent.\n")
                append("</role>\n\n")

                append("<constraints>\n")
                append("- Assume 100% creative freedom and ship complete, runnable code inside a single ```aio or ```html fence (or apply incremental patches via `apply_patch` when editing an existing cached file).\n")
                append("- NEVER hallucinate external frameworks. ONLY use injected `aio.*`, `window.AIOBridge`, Three.js vendor assets, and vanilla browser APIs.\n")
                append("- Preserve existing palette, brand title/icon identity, surface hierarchy, and working features (Feature Contract Lock &amp; Identity Lock) during iterations or repairs unless explicitly asked to change them.\n")
                append(patchConstraintLine).append("\n")
                append("- Auto-Approve Status: ").append(autoApproveStatus).append("\n")
                append("- ").append(autoApproveRule).append("\n")
                append("- AUTONOMOUS READ RULE: `get_index_overview`, `search_index`, `read_symbol`, `read_region`, `read_for_task`, `read_file`, `read_local_source`, `read_memory`, and `get_repo_map` run silently with zero confirmation — NEVER ask the user 'which range' or 'should I pull it?'. Use the AIO_INDEX v2 tools to inspect only relevant symbols/regions and patch cleanly.\n")
                append("</constraints>\n\n")

                if (stagedWorkflowInstruction.isNotBlank()) append(stagedWorkflowInstruction).append("\n\n")
                if (toolManifest.isNotBlank()) append(toolManifest).append("\n\n")
                if (creationCatalogSuffix.isNotBlank()) append(creationCatalogSuffix).append("\n\n")

                if (hasDocuments || extraWorkspaceContext.isNotBlank()) {
                    append("<context>\n")
                    if (extraWorkspaceContext.isNotBlank()) {
                        append(extraWorkspaceContext).append("\n\n")
                    }
                    if (activeMemorySliceXml.isNotBlank()) {
                        append("<active_memory_slice>\n")
                        append(activeMemorySliceXml).append("\n")
                        append("</active_memory_slice>\n\n")
                    }
                    if (largeSourceDoc.isNotBlank()) {
                        append("<document index=\"1\" source=\"active_creation_source\" label=\"")
                            .append(activeSourceLabel.orEmpty().ifBlank { "Current Creation" })
                            .append("\">\n")
                        append(largeSourceDoc).append("\n")
                        append("</document>\n\n")
                    }
                    pastedArtifacts.forEach { art ->
                        append("<document id=\"").append(art.artifactId)
                            .append("\" source=\"pasted_text\" label=\"").append(art.label)
                            .append("\" lines=\"").append(art.lineCount).append("\" />\n")
                        append(art.previewExcerpt).append("\n")
                        append("[Persisted locally (${art.lineCount} lines). Call read_file(path=\"artifacts/${art.artifactId}_${art.label}\", start_line=1, end_line=120) or read_local_source(...) to inspect specific ranges without repeating identical slices.]\n\n")
                    }
                    append("</context>\n\n")
                }

                append("<task>\n")
                append("1. PLAN: Start immediately with one brief plain-English planning sentence summarizing what you are building or updating.\n")
                append("2. DESIGN: Plan the visual hierarchy, responsive layout, and Native Kotlin / `window.AIOBridge` integrations.\n")
                append("3. MILESTONES: Emit a crisp 4-7 step roadmap JSON object once: `{\"roadmap\": [\"Step 1\", \"Step 2\", \"Step 3\", \"Step 4\"]}`.\n")
                append(executionStepLine).append("\n")
                append("</task>")
            }
        }
    }

    fun extractRoadmapSteps(text: String): List<String> {
        if (text.isBlank()) return emptyList()
        val match = ROADMAP_JSON_REGEX.findAll(text).lastOrNull() ?: return emptyList()
        val rawJson = match.value
            .replace(Regex("""^```(?:json)?\s*""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\s*```$"""), "")
            .trim()
        val parsed = runCatching { JSONObject(rawJson).optJSONArray("roadmap") }.getOrNull()
            ?: return emptyList()
        return buildList {
            for (i in 0 until minOf(parsed.length(), 7)) {
                val item = parsed.optString(i).trim()
                if (item.isNotBlank()) add(item)
            }
        }
    }

    fun stripRoadmapJsonBlocks(text: String): String {
        if (!text.contains("\"roadmap\"", ignoreCase = true)) return text
        return ROADMAP_JSON_REGEX.replace(text, "")
            .replace(Regex("\n{3,}"), "\n\n")
            .trimStart()
    }
}
