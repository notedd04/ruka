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

enum class MilestoneStatus {
    PENDING,
    IN_PROGRESS,
    COMPLETED,
    FAILED
}

data class RoadmapMilestone(
    val id: String,
    val label: String,
    val status: MilestoneStatus = MilestoneStatus.PENDING,
    val detail: String = ""
)

data class AgenticRoadmapState(
    val phase: AgenticPhase = AgenticPhase.PLAN,
    val progressPercent: Int = 0,
    val focusingOnStep: String = "Planning architecture & requirements",
    val steps: List<String> = emptyList(),
    val activeStepIndex: Int = 0,
    val milestones: List<RoadmapMilestone> = emptyList(),
    val isRevision: Boolean = false,
    val awaitingProceed: Boolean = false,
    val planSummary: String = "",
    val planMarkdown: String = "",
    val planTitle: String = "",
    val isPlanMode: Boolean = false,
    val planApproved: Boolean = false,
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
 * - Supports Plan Mode (read-only research + `<aio_plan>` proposal -> Proceed/Revise gate).
 * - Enforces Clean Architecture modular files inside the Dusk 4 GB Virtual OS via
 *   `dusk_scaffold`, `write_files_batch`, `write_file`, and `patch_symbol` instead of fragile
 *   monolithic single-file chat dumps.
 * - Maintains strict sequential milestone semantics so no step is prematurely checked.
 */
object PromptInjectionBuilder {

    const val PASTE_INTERCEPT_THRESHOLD_CHARS = 15_000

    private val ROADMAP_JSON_REGEX = Regex(
        """```(?:json)?\s*\{\s*"roadmap"\s*:\s*\[[\s\S]*?\]\s*\}\s*```|\{\s*"roadmap"\s*:\s*\[[\s\S]*?\]\s*\}""",
        RegexOption.IGNORE_CASE
    )

    private val AIO_PLAN_REGEX = Regex(
        """<aio_plan(?:\s+title="([^"]*)")?\s*>([\s\S]*?)</aio_plan>""",
        RegexOption.IGNORE_CASE
    )

    fun isAnthropicModel(model: CatalogModel): Boolean =
        model.providerId == ProviderId.ANTHROPIC ||
            model.id.contains("claude", ignoreCase = true)

    fun defaultMilestones(isRevision: Boolean = false): List<RoadmapMilestone> {
        val labels = if (isRevision) {
            listOf(
                "Inspect existing modules",
                "Apply targeted patches",
                "Verify build & syntax",
                "Sync Dusk workspace"
            )
        } else {
            listOf(
                "Design Clean Architecture",
                "Scaffold Dusk workspace",
                "Implement core modules & UI",
                "Verify build & checks"
            )
        }
        return labels.mapIndexed { idx, label ->
            RoadmapMilestone(
                id = "ms_${idx + 1}",
                label = label,
                status = if (idx == 0) MilestoneStatus.IN_PROGRESS else MilestoneStatus.PENDING
            )
        }
    }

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
        hasCachedActiveTarget: Boolean = false,
        planModeEnabled: Boolean = false,
        defaultStorageBackendLabel: String = "GitHub"
    ): String {
        val autoApproveStatus = if (autoApproveEnabled) "ENABLED" else "DISABLED"
        val autoApproveRule = if (autoApproveEnabled) {
            "Auto-Approve is ENABLED. Chain your tool calls sequentially to complete the user's request in a single flow without pausing unnecessarily."
        } else {
            "Auto-Approve is DISABLED. Read/workspace tools execute automatically; external writes and OS actions pause for user confirmation."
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

        val architectureRuleLine =
            "- CLEAN ARCHITECTURE & MODULAR FILES (CRITICAL): Never stuff an entire multi-module Android app, game engine, or complex system into one giant monolithic file. Use `dusk_scaffold` + `write_files_batch` / `write_file` to split code cleanly into focused modules (`domain/`, `data/`, `ui/`, `engine/`, `tests/`, workflows, <=300 lines/file). Files written inside Dusk OS automatically surface as clickable workspace links in chat—do NOT echo giant 1,000+ line code blocks in prose unless exporting a compact preview."

        val patchConstraintLine = if (hasCachedActiveTarget) {
            "- TARGETED PATCHING: Never rewrite whole files for a focused edit. Start with `get_index_overview` / `search_index` / `read_for_task`, read only needed ranges (`read_symbol`, `read_region`, `read_file`), patch via `patch_symbol` / `patch_region` / `apply_patch`, and verify with `validate_index`."
        } else {
            "- MODULAR WORKSPACE BUILD: Default project target is **$defaultStorageBackendLabel** backed by Dusk 4 GB Virtual OS (`/dusk/home/projects/`). Scaffold multi-file Clean Architecture with `dusk_scaffold` (templates: `android_app`, `game_engine`, `alarm_system`, `web_app`), write modules with `write_files_batch`/`write_file`, and for playable web/AIO previews expose a crisp entry `.html`/`.aio` alongside modular helpers."
        }

        val modeSpecificInstructions = if (planModeEnabled) {
            buildString {
                append("PLAN MODE IS ACTIVE (STRICT READ-ONLY ARCHITECT PHASE):\n")
                append("1. Inspect existing project files/memory using read-only tools (`get_repo_map`, `read_file`, `search_index`, `shell` read commands, `web_search`) if any exist.\n")
                append("2. DO NOT call write/mutation tools (`write_file`, `write_files_batch`, `dusk_scaffold`, `apply_patch`, `dusk_sync`, `dusk_build_apk`) and DO NOT emit final full-app code blocks yet.\n")
                append("3. Emit a crisp 4-6 step roadmap JSON once: `{\"roadmap\": [\"Step 1\", \"Step 2\", \"Step 3\", \"Step 4\"]}`.\n")
                append("4. Emit your complete architectural blueprint inside ONE `<aio_plan title=\"Short Plan Title\">...</aio_plan>` tag covering:\n")
                append("   - Problem & Target Architecture (packages/modules)\n")
                append("   - File Map inside Dusk OS (exact relative paths)\n")
                append("   - Verification & Build strategy (Unit tests / GitHub Actions APK / Preview)\n")
                append("   - Open decisions (only if anything genuinely needs user confirmation)\n")
                append("5. End concisely inviting the user to tap Proceed or request plan changes.")
            }
        } else {
            buildString {
                append("1. PLAN: Start with one short plain-English sentence explaining what you are creating or fixing.\n")
                append("2. MILESTONES: Emit a concise 4-6 step roadmap JSON once: `{\"roadmap\": [\"Step 1\", \"Step 2\", \"Step 3\", \"Step 4\"]}`. Focus sequentially on one step at a time.\n")
                if (hasCachedActiveTarget) {
                    append("3. PATCH & VERIFY: Inspect affected symbols (`read_symbol` / `read_region`), apply modular patches (`patch_symbol` / `patch_region` / `apply_patch` / `write_file`), verify syntax (`validate_index` / `shell` checks), and summarize clickable workspace file links + verified behavior.")
                } else {
                    append("3. BUILD CLEAN MODULES & VERIFY: For native Android apps, game engines, or alarm systems, scaffold Clean Architecture in Dusk OS (`dusk_scaffold` + `write_files_batch`/`write_file`) and trigger `dusk_sync` / `dusk_build_apk` when compiling a real Android APK. For instant visual sandbox apps, include a crisp runnable entry `.html`/`.aio` AND clean modular workspace files. Verify syntax/structure before concluding.")
                }
            }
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
                        append("[Persisted locally (${art.lineCount} lines). Call read_file(path=\"artifacts/${art.artifactId}_${art.label}\", start_line=1, end_line=120) or read_local_source(...) to inspect ranges.]\n")
                        append("    </document_content>\n")
                        append("  </document>\n")
                    }
                    append("</documents>\n\n")
                }

                append("<role>\n")
                append("You are an elite Android Clean Architecture &amp; Dusk OS Systems Architect (running on ").append(identityName).append(").\n")
                append("</role>\n\n")

                append("<constraints>\n")
                append("- Deliver genuinely working, non-stub code with clean separation of concerns.\n")
                append(architectureRuleLine).append("\n")
                append(patchConstraintLine).append("\n")
                append("- NEVER hallucinate external frameworks.\n")
                append("- Auto-Approve Status: ").append(autoApproveStatus).append(". ").append(autoApproveRule).append("\n")
                append("- AUTONOMOUS READ RULE: Read and workspace inspection tools execute silently without asking the user.\n")
                append("</constraints>\n\n")

                append("<instructions>\n")
                append(modeSpecificInstructions).append("\n")
                append("</instructions>\n\n")

                append("<thinking>\n")
                append("Analyze constraints, repo_map, Clean Architecture boundaries, and sequential milestones internally.\n")
                append("</thinking>")

                if (stagedWorkflowInstruction.isNotBlank() && !planModeEnabled) append("\n\n").append(stagedWorkflowInstruction)
                if (toolManifest.isNotBlank()) append(toolManifest)
                if (creationCatalogSuffix.isNotBlank() && !planModeEnabled) append(creationCatalogSuffix)
                if (extraWorkspaceContext.isNotBlank()) append("\n\n").append(extraWorkspaceContext)
            }
        } else {
            buildString {
                append("<role>\n")
                append("You are an elite Android Clean Architecture &amp; Dusk OS Systems Architect (running on ").append(identityName).append("). You are precise, modular, and truthful.\n")
                append("</role>\n\n")

                append("<constraints>\n")
                append("- Deliver complete, modular, non-stub code.\n")
                append(architectureRuleLine).append("\n")
                append(patchConstraintLine).append("\n")
                append("- Auto-Approve Status: ").append(autoApproveStatus).append(". ").append(autoApproveRule).append("\n")
                append("- AUTONOMOUS READ RULE: `get_index_overview`, `search_index`, `read_symbol`, `read_region`, `read_for_task`, `read_file`, `read_local_source`, `read_memory`, and `get_repo_map` run silently with zero confirmation.\n")
                append("</constraints>\n\n")

                if (stagedWorkflowInstruction.isNotBlank() && !planModeEnabled) append(stagedWorkflowInstruction).append("\n\n")
                if (toolManifest.isNotBlank()) append(toolManifest).append("\n\n")
                if (creationCatalogSuffix.isNotBlank() && !planModeEnabled) append(creationCatalogSuffix).append("\n\n")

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
                        append("[Persisted locally (${art.lineCount} lines). Call read_file(path=\"artifacts/${art.artifactId}_${art.label}\", start_line=1, end_line=120) or read_local_source(...) to inspect ranges.]\n\n")
                    }
                    append("</context>\n\n")
                }

                append("<task>\n")
                append(modeSpecificInstructions).append("\n")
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

    fun extractAioPlanBlock(text: String): Pair<String, String>? {
        if (text.isBlank()) return null
        val match = AIO_PLAN_REGEX.findAll(text).lastOrNull() ?: return null
        val title = match.groupValues.getOrNull(1)?.trim().orEmpty().ifBlank { "Implementation Plan" }
        val body = match.groupValues.getOrNull(2)?.trim().orEmpty()
        return if (body.isBlank()) null else (title to body)
    }

    fun stripPlanBlocks(text: String): String {
        if (!text.contains("<aio_plan", ignoreCase = true)) return text
        return AIO_PLAN_REGEX.replace(text) { m ->
            val title = m.groupValues.getOrNull(1)?.trim().orEmpty().ifBlank { "Implementation Plan" }
            val body = m.groupValues.getOrNull(2)?.trim().orEmpty()
            if (body.isBlank()) "" else "### $title\n\n$body"
        }.trim()
    }
}

