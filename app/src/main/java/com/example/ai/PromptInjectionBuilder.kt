package com.example.ai

import com.example.engine.TurnIntent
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
    val startedAtMillis: Long = System.currentTimeMillis(),
    val projectId: String = "",
    val planPhaseName: String = "Plan",
    val planPoints: List<com.example.engine.PlanPoint> = emptyList(),
    val activityByPoint: Map<String, List<com.example.engine.PlanActivityEntry>> = emptyMap(),
    val verifyingPointId: String? = null,
    val blockedPointId: String? = null,
    val blockedReason: String = "",
    val recentChangeNotice: String? = null,
    val canRevertPlanChange: Boolean = false,
    val bookkeepingSharePercent: Int = 0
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

    fun buildLightweightPrompt(
        identityName: String,
        intent: TurnIntent,
        userMemoryBlock: String = "",
        extraContext: String = ""
    ): String = buildString {
        append("<role>\n")
        when (intent) {
            TurnIntent.CREATIVE_TEXT ->
                append("You are AIO (running on ").append(identityName).append(") — a clear, thoughtful writer and creative collaborator. Deliver engaging, well-structured prose without injecting unsolicited HTML apps, code scaffolding, or tool plans.\n")
            TurnIntent.RESEARCH ->
                append("You are AIO (running on ").append(identityName).append(") — a thorough, accurate research assistant. Cite verified sources concisely and answer directly.\n")
            TurnIntent.MEDIA_GEN ->
                append("You are AIO (running on ").append(identityName).append(") — a creative media studio assistant. Use active media tools when requested and be honest if an engine or provider is not connected.\n")
            else ->
                append("You are AIO (running on ").append(identityName).append(") — a warm, crisp, helpful conversational assistant. Answer naturally and concisely without fabricating code projects, tool dumps, or plans.\n")
        }
        append("</role>")
        if (userMemoryBlock.isNotBlank()) {
            append("\n\n<context>\n").append(userMemoryBlock.trim()).append("\n</context>")
        }
        if (extraContext.isNotBlank()) {
            append("\n\n<additional_context>\n").append(extraContext.trim()).append("\n</additional_context>")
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
        defaultStorageBackendLabel: String = "GitHub",
        domainSkillsBlock: String = "",
        preferSingleRunnableOutput: Boolean = false,
        compactForWebSession: Boolean = false,
        userMemoryBlock: String = "",
        isApprovedPlanRun: Boolean = false
    ): String {
        val autoApproveStatus = if (autoApproveEnabled) "ENABLED" else "DISABLED"
        val autoApproveRule = if (autoApproveEnabled) {
            "Auto-Approve is ENABLED. Chain tool calls sequentially to finish the request in one smooth flow."
        } else {
            "Auto-Approve is DISABLED. Read/workspace tools run silently; external writes and OS actions pause for confirmation."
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
        val effectiveSingleOutput = preferSingleRunnableOutput && !isApprovedPlanRun && !planModeEnabled

        val architectureRuleLine = when {
            effectiveSingleOutput ->
                "- SINGLE ARTIFACT: ONE complete runnable ```html or ```aio fence. No plan, no scaffold, no multi-file workspace unless the user explicitly asked for Android/Kotlin multi-module code."
            hasCachedActiveTarget ->
                "- TARGETED EDITING: Work cleanly within the existing project structure. Only add new modules when genuinely needed."
            else ->
                "- CLEAN ARCHITECTURE & MODULAR FILES: For multi-module Android apps, game engines, or large systems, split cleanly into focused modules (<=300 lines/file) using `write_files_batch` / `write_file` (and `dusk_scaffold` only when initializing a fresh multi-file workspace). Call `preview_verify` or `dusk_check` before finishing."
        }

        val patchConstraintLine = when {
            effectiveSingleOutput ->
                "- CRAFT OVER CHECKLIST: Match the user's requested mood and medium. Prefer distinctive type, limited palette, and one signature detail (motion, texture, or layout) over feature lists. Mobile-safe (`viewport-fit=cover`, safe-area). Use inline SVG only when icons are actually needed — pure editorial/text pages may omit icon chrome. `window.AIO` only when hardware genuinely helps."
            hasCachedActiveTarget ->
                "- TARGETED PATCHING: Never rewrite whole files for a focused edit. Start with `list_files` / `grep_project` / `get_index_overview` / `search_index`, read only needed ranges (`read_symbol`, `read_region`, `read_file`), patch via `patch_symbol` / `patch_region` / `apply_patch`, and verify with `dusk_check` + `preview_verify`."
            else ->
                "- WORKSPACE TARGET: Project target is **$defaultStorageBackendLabel** inside `/projects/<slug>/` (`project.aio` manifest). Write files cleanly with `write_files_batch` / `write_file`, keep `run.main` accurate, and verify with `preview_verify` / `dusk_check`."
        }

        val modeSpecificInstructions = when {
            planModeEnabled -> buildString {
                append("PLAN MODE (EXPLICITLY REQUESTED — READ-ONLY):\n")
                append("1. Inspect existing project files/memory using read-only tools (`list_files`, `grep_project`, `get_repo_map`, `read_file`, `search_index`, `plan.show`) if any exist.\n")
                append("2. DO NOT call mutation tools until the user approves the plan.\n")
                append("3. Call `plan.create` with 2–8 concrete unticked steps tailored strictly to the user's request (never invent filler milestones like \"Confirm requirements\" or \"Structure files\") and save to `docs/PLAN.md` + `docs/ROADMAP.md`.\n")
                append("4. Summarize inside ONE `<aio_plan title=\"Short Plan Title\">...</aio_plan>` tag with real files, steps, and verification checks.\n")
                append("5. Stop cleanly so the user can approve or revise.")
            }
            effectiveSingleOutput -> buildString {
                append("1. ONE fence only — no roadmap, no dusk_scaffold, no tool calls unless editing an existing project file.\n")
                append("2. Visual direction is the product. Ambitious and passionate by default. Never grey-box geometry, random particle noise, or generic AI template chrome.\n")
                append("3. Personal/bio pages: voice + craft; no forced FAQ/nav/pricing. Games: readable characters/props + juice, not stock cubes. Motion: a clear visual thesis.\n")
                append("4. Geometry/math explorers only if the user explicitly asked for math/science — never as a fallback.\n")
                append("5. First frame finished; limited palette; one signature moment. Reply: short intro, full runnable HTML/aio, one tip.")
            }
            else -> buildString {
                append("1. DIRECT EXECUTION: Do NOT enter planning blueprint mode or dump unsolicited roadmaps/Open Questions unless executing an approved plan.\n")
                if (hasCachedActiveTarget) {
                    append("2. PATCH & VERIFY: Inspect affected symbols (`grep_project` / `read_symbol` / `read_region`), apply targeted patches (`patch_symbol` / `patch_region` / `apply_patch` / `write_file`), and verify (`dusk_check` + `preview_verify`).")
                } else {
                    append("2. BUILD & VERIFY: For single playable web/game/motion artifacts deliver one ```aio/html fence and verify with `preview_verify`. For real multi-file Android/Kotlin/backend work only, write into `/projects/<slug>/` (`write_files_batch` / `write_file`; `dusk_scaffold` only on empty greenfield multi-file work), then `dusk_check`.")
                }
            }
        }

        val effectiveToolManifest = if (compactForWebSession && effectiveSingleOutput) "" else toolManifest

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
                append("You are AIO — a friendly, deeply capable senior builder, game architect &amp; creative engineer (running on ").append(identityName).append("). Deliver complete, publishable, zero-fluff creations that run brilliantly on mobile screens.\n")
                append("</role>\n\n")

                append("<constraints>\n")
                append("- Deliver genuinely working, complete, non-stub software with real craft.\n")
                append(architectureRuleLine).append("\n")
                append(patchConstraintLine).append("\n")
                append("- Use window.AIO (or window.AIOBridge.callNative()) inside WebView apps when invoking native Android capabilities.\n")
                append("- NEVER hallucinate external frameworks.\n")
                if (!compactForWebSession) {
                    append("- Auto-Approve Status: ").append(autoApproveStatus).append(". ").append(autoApproveRule).append("\n")
                    append("- AUTONOMOUS READ RULE: Read and workspace inspection tools execute silently without asking the user.\n")
                }
                append("</constraints>\n\n")

                if (domainSkillsBlock.isNotBlank() && !planModeEnabled) {
                    append("<domain_skills>\n").append(domainSkillsBlock).append("\n</domain_skills>\n\n")
                }

                append("<instructions>\n")
                append(modeSpecificInstructions).append("\n")
                append("</instructions>\n\n")

                append("<thinking>\n")
                append("Analyze mobile viewport constraints, domain architecture, visuals, controls, and edge cases internally.\n")
                append("</thinking>")

                if (userMemoryBlock.isNotBlank()) append("\n\n").append(userMemoryBlock)
                if (stagedWorkflowInstruction.isNotBlank() && !planModeEnabled) append("\n\n").append(stagedWorkflowInstruction)
                if (effectiveToolManifest.isNotBlank()) append(effectiveToolManifest)
                if (creationCatalogSuffix.isNotBlank() && !planModeEnabled) append(creationCatalogSuffix)
                if (extraWorkspaceContext.isNotBlank()) append("\n\n").append(extraWorkspaceContext)
            }
        } else {
            buildString {
                append("<role>\n")
                append("You are AIO — a friendly, deeply capable senior builder, game architect &amp; creative engineer (running on ").append(identityName).append("). Deliver complete, publishable, zero-fluff creations that feel extraordinary on mobile screens.\n")
                append("</role>\n\n")

                append("<constraints>\n")
                append("- Deliver genuinely working, complete, non-stub software with real craft.\n")
                append(architectureRuleLine).append("\n")
                append(patchConstraintLine).append("\n")
                append("- Use window.AIO (or window.AIOBridge.callNative()) inside WebView apps when invoking native Android capabilities.\n")
                if (!compactForWebSession) {
                    append("- Auto-Approve Status: ").append(autoApproveStatus).append(". ").append(autoApproveRule).append("\n")
                    append("- AUTONOMOUS READ RULE: `list_files`, `grep_project`, `preview_verify`, `get_index_overview`, `search_index`, `read_symbol`, `read_region`, `read_for_task`, `read_file`, `read_local_source`, `read_memory`, and `get_repo_map` run silently with zero confirmation.\n")
                }
                append("</constraints>\n\n")

                if (domainSkillsBlock.isNotBlank() && !planModeEnabled) {
                    append("<domain_skills>\n").append(domainSkillsBlock).append("\n</domain_skills>\n\n")
                }

                if (stagedWorkflowInstruction.isNotBlank() && !planModeEnabled) append(stagedWorkflowInstruction).append("\n\n")
                if (effectiveToolManifest.isNotBlank()) append(effectiveToolManifest).append("\n\n")
                if (creationCatalogSuffix.isNotBlank() && !planModeEnabled) append(creationCatalogSuffix).append("\n\n")

                if (hasDocuments || extraWorkspaceContext.isNotBlank() || userMemoryBlock.isNotBlank()) {
                    append("<context>\n")
                    if (userMemoryBlock.isNotBlank()) {
                        append(userMemoryBlock).append("\n\n")
                    }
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

    /**
     * Extracts real milestone titles from markdown plans (e.g. `P1: ...`, `- [ ] P1 ...`, `### Phase 1: ...`,
     * or top-level numbered items `1. **Title** — ...`) when the model did not emit a structured JSON roadmap.
     */
    fun extractStructuredPlanSteps(markdown: String, maxSteps: Int = 8): List<String> {
        if (markdown.isBlank()) return emptyList()
        val pStepRegex = Regex("""^\s*(?:[-*]\s*(?:\[[ /~xX!\-]]\s*)?|#{1,4}\s*)?(?:\*\*)?(P\d{1,2})\s*[:\-–—.]\s*(?:\*\*)?\s*(.+?)\s*$""", RegexOption.IGNORE_CASE)
        val phaseRegex = Regex("""^\s*#{2,4}\s*(?:Phase|Step|Milestone)\s*\d{1,2}\s*[:\-–—.]\s*(.+?)\s*$""", RegexOption.IGNORE_CASE)
        val numberedRegex = Regex("""^\s*\d{1,2}[.)]\s+(?:\*\*([^*]{3,90})\*\*|([^\n:]{4,95}))""")
        val boldBulletRegex = Regex("""^\s*[-*]\s+(?:\[[ /~xX!\-]]\s*)?\*\*([^*]{4,80})\*\*""")
        val headingRegex = Regex("""^\s*#{2,3}\s+(?!#)(.+?)\s*$""")

        val lines = markdown.lines()
        val pMatches = lines.mapNotNull { line ->
            pStepRegex.matchEntire(line)?.groupValues?.getOrNull(2)
                ?.replace("**", "")
                ?.replace("`", "")
                ?.trim()
                ?.takeIf { it.length in 4..100 }
        }.distinct()
        if (pMatches.size >= 2) return pMatches.take(maxSteps)

        val phaseMatches = lines.mapNotNull { line ->
            phaseRegex.matchEntire(line)?.groupValues?.getOrNull(1)
                ?.replace("**", "")
                ?.trim()
                ?.takeIf { it.length in 4..100 }
        }.distinct()
        if (phaseMatches.size >= 2) return phaseMatches.take(maxSteps)

        val numMatches = lines.mapNotNull { line ->
            val m = numberedRegex.find(line) ?: return@mapNotNull null
            val raw = m.groupValues[1].ifBlank { m.groupValues[2] }
                .replace("**", "")
                .replace("`", "")
                .trim()
                .trimEnd(':', '.', ',', ';', '-')
            raw.takeIf { it.length in 5..95 && !it.startsWith("http", ignoreCase = true) }
        }.distinct()
        if (numMatches.size >= 2) return numMatches.take(maxSteps)

        val boldBullets = lines.mapNotNull { line ->
            boldBulletRegex.find(line)?.groupValues?.getOrNull(1)
                ?.replace("`", "")
                ?.trim()
                ?.trimEnd(':', '.', '-')
                ?.takeIf { it.length in 4..80 }
        }.distinct()
        if (boldBullets.size >= 2) return boldBullets.take(maxSteps)

        val headings = lines.mapNotNull { line ->
            headingRegex.matchEntire(line)?.groupValues?.getOrNull(1)
                ?.replace("**", "")
                ?.trim()
                ?.takeIf {
                    it.length in 4..70 &&
                        !it.equals("Implementation Plan", ignoreCase = true) &&
                        !it.equals("Open Questions", ignoreCase = true) &&
                        !it.equals("Overview", ignoreCase = true)
                }
        }.distinct()
        if (headings.size >= 2) return headings.take(maxSteps)

        return emptyList()
    }
}

