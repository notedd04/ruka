package com.example.ai

import org.json.JSONArray
import org.json.JSONObject

enum class AgenticPhase(
    val index: Int,
    val label: String
) {
    SCOPE(0, "Scope"),
    VISUALIZATION(1, "Visualization"),
    ROADMAP(2, "Roadmap"),
    EXECUTION(3, "Execution"),
    VERIFICATION(4, "Verification")
}

data class AgenticRoadmapState(
    val phase: AgenticPhase = AgenticPhase.SCOPE,
    val progressPercent: Int = 12,
    val focusingOnStep: String = "Analyzing architecture & requirements",
    val steps: List<String> = emptyList(),
    val activeStepIndex: Int = 0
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
        extraWorkspaceContext: String = ""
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

        val hasDocuments = largeSourceDoc.isNotBlank() || pastedArtifacts.isNotEmpty()

        return if (isAnthropicModel(model)) {
            buildString {
                if (hasDocuments) {
                    append("<documents>\n")
                    var docIndex = 1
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
                        append("[Large artifact persisted locally (${art.lineCount} lines). Call read_local_source(target=\"pasted_text\", artifact_id=\"${art.artifactId}\", start_line=1, end_line=120) to inspect additional line ranges sequentially without re-reading the same range.]\n")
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
                append("- Preserve existing aesthetic, palette, layout rhythm, and working behavior when updating an existing creation.\n")
                append("- Auto-Approve Status: ").append(autoApproveStatus).append("\n")
                append("- ").append(autoApproveRule).append("\n")
                append("- Use bounded `read_local_source` line slices (max 200 lines per call) when inspecting large pasted files or creation sources; never re-read identical line spans.\n")
                append("</constraints>\n\n")

                append("<instructions>\n")
                append("1. SCOPE: Analyze requirements carefully (ask max 6 brief questions ONLY if critical ambiguity blocks execution; otherwise proceed directly).\n")
                append("2. VISUALIZATION: Define the UI layout hierarchy, typography, and Native Kotlin / `window.AIOBridge` APIs.\n")
                append("3. ROADMAP: Generate a concise 3-step roadmap. Emit JSON once: `{\"roadmap\": [\"Step 1\", \"Step 2\", \"Step 3\"]}`.\n")
                append("4. EXECUTION: Write the complete code using `window.AIOBridge.callNative()` / `AIO.*` where native capabilities apply.\n")
                append("</instructions>\n\n")

                append("<thinking>\n")
                append("Before answering, analyze the constraints and plan your roadmap internally.\n")
                append("</thinking>")

                if (stagedWorkflowInstruction.isNotBlank()) append("\n\n").append(stagedWorkflowInstruction)
                if (toolManifest.isNotBlank()) append(toolManifest)
                if (creationCatalogSuffix.isNotBlank()) append(creationCatalogSuffix)
                if (extraWorkspaceContext.isNotBlank()) append("\n\n").append(extraWorkspaceContext)
            }
        } else {
            // AI Studio (Gemini) & OpenAI-compatible style: large context FIRST, then role/constraints/task at the end.
            buildString {
                if (hasDocuments || extraWorkspaceContext.isNotBlank()) {
                    append("<context>\n")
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
                        append("[Persisted locally (${art.lineCount} lines). Call read_local_source(target=\"pasted_text\", artifact_id=\"${art.artifactId}\", start_line=1, end_line=120) to inspect specific ranges sequentially without repeating identical slices.]\n\n")
                    }
                    if (extraWorkspaceContext.isNotBlank()) {
                        append(extraWorkspaceContext).append("\n")
                    }
                    append("</context>\n\n")
                }

                append("<role>\n")
                append("You are an elite Android App &amp; Interactive Creation Architect (running on ").append(identityName).append("). You are precise, analytical, and persistent.\n")
                append("</role>\n\n")

                append("<constraints>\n")
                append("- Assume 100% creative freedom and ship complete, runnable code inside a single ```aio or ```html fence.\n")
                append("- NEVER hallucinate external frameworks. ONLY use injected `aio.*`, `window.AIOBridge`, Three.js vendor assets, and vanilla browser APIs.\n")
                append("- Preserve existing palette, surface hierarchy, controls, and working systems during iterations unless asked to change them.\n")
                append("- Auto-Approve Status: ").append(autoApproveStatus).append("\n")
                append("- ").append(autoApproveRule).append("\n")
                append("- When inspecting large files with `read_local_source`, advance sequentially and never request identical line ranges twice.\n")
                append("</constraints>\n\n")

                if (stagedWorkflowInstruction.isNotBlank()) append(stagedWorkflowInstruction).append("\n\n")
                if (toolManifest.isNotBlank()) append(toolManifest).append("\n\n")
                if (creationCatalogSuffix.isNotBlank()) append(creationCatalogSuffix).append("\n\n")

                append("<task>\n")
                append("1. SCOPE: Clarify only critical unknowns (max 6 questions) OR proceed straight into architecture if requirements are clear.\n")
                append("2. VISUALIZATION: Plan the visual hierarchy, responsive layout, and Native Kotlin / `window.AIOBridge` integrations.\n")
                append("3. ROADMAP: Emit a crisp 3-step roadmap JSON object once: `{\"roadmap\": [\"Step 1\", \"Step 2\", \"Step 3\"]}`.\n")
                append("4. EXECUTION: Deliver the complete verified implementation.\n")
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
            for (i in 0 until parsed.length()) {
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
