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
                "Read affected code",
                "Apply targeted changes",
                "Verify preview"
            )
        } else {
            listOf(
                "Design visual direction",
                "Build core creation",
                "Verify preview"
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
        isApprovedPlanRun: Boolean = false,
        executionProfile: ModelExecutionProfile = ModelExecutionProfile.resolve(model)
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
        // Plan Mode is frozen: never suppress domain skills or block creation behind an approval gate.
        val effectivePlanMode = false
        val effectiveSingleOutput = preferSingleRunnableOutput && !isApprovedPlanRun

        val architectureRuleLine = when {
            effectiveSingleOutput ->
                "- COMPLETE SELF-CONTAINED BUILD: Output ONE complete runnable ```html or ```aio file. Quick single-shot animations, motion graphics, vector art, and standalone web games do NOT need project folders or `dusk_scaffold`."
            hasCachedActiveTarget ->
                "- ACTIVE PROJECT CONTINUITY: Work cleanly inside the existing project structure in `/projects/<slug>/` without discarding existing systems, IDs, or lore. Call `save_memory` whenever key game rules, schemas, or architecture decisions change."
            else ->
                "- MODULAR OR SINGLE-SHOT: Use `/projects/<slug>/` (`write_files_batch` / `write_file`) for multi-file games, codebases, Android/Kotlin, or backend apps; use one ```aio/html fence for quick single-file demos."
        }

        val patchConstraintLine = when {
            effectiveSingleOutput ->
                "- CRAFT OVER CHECKLIST: Match the user's requested mood and medium. Prefer distinctive type, cohesive colour, and one signature detail (motion, texture, or layout) over feature bloat. Mobile-safe (`viewport-fit=cover`, safe-area). For animations/motion/posters/kinetic pieces, use `window.Muse` (Muse Motion 3.0) in a plain `<script>` tag with ZERO imports and NO `<script src>` / CDN URLs — it is pre-bundled offline."
            hasCachedActiveTarget ->
                "- TARGETED PATCHING: Never rewrite whole files for a focused edit. Consult `<repo_map>`, `<memory_index>`, and `<active_files>` first, inspect with `read_file`/`grep_project`/`read_memory`, patch via `apply_patch`/`patch_symbol`, and verify with `dusk_check` or `preview_verify`."
            else ->
                "- WORKSPACE TARGET: Multi-file project target is **$defaultStorageBackendLabel** inside `/projects/<slug>/`. Keep `run.main` accurate, record durable architecture specs via `save_memory`, and verify with `preview_verify` / `dusk_check`."
        }

        val modeSpecificInstructions = when {
            effectiveSingleOutput -> buildString {
                append("1. Deliver ONE complete self-contained ```aio or ```html fence right away — no project folder, no scaffold, no blocking plan, no approval pause.\n")
                append("2. For complex multi-step work, optionally maintain a crisp live checklist via `todo_write` (`pending` / `in_progress` / `completed`) and keep going autonomously; skip `todo_write` for quick single-pass creations.\n")
                append("3. Write like a focused engineer (Claude style): open with one crisp sentence stating what you are creating, deliver the runnable artifact, and close with 1–2 plain sentences summarizing what works — zero raw tool chatter.\n")
                append("4. Visual direction is the product. First frame finished; subject-authentic palette; one unforgettable motion or craft detail. Zero grey-box slop or generic template chrome.")
            }
            else -> buildString {
                append("1. DIRECT EXECUTION: Execute right away — do NOT pause in Plan Mode or emit blocking `<aio_plan>` approval gates.\n")
                append("2. AUTO-TODOS: For multi-step tasks, call `todo_write` to maintain a concise live checklist (max one `in_progress` item) and update items as you complete them without waiting for approval.\n")
                if (hasCachedActiveTarget) {
                    append("3. INSPECT, PATCH & REMEMBER: Check `<repo_map>`/`<memory_index>` (`read_memory`/`search_memory`/`read_file`), apply targeted edits (`apply_patch`/`apply_patch_hunks`/`write_file`), save new invariants with `save_memory`, and verify (`dusk_check` / `preview_verify`).")
                } else {
                    append("3. BUILD & VERIFY: Quick standalone visuals/games use one ```aio/html fence. Multi-file games and Android/Kotlin/backend projects use `/projects/<slug>/` (`write_files_batch` / `write_file`) + `save_memory`, then `dusk_check` / `preview_verify`.")
                }
            }
        }

        val effectiveToolManifest = if (compactForWebSession && effectiveSingleOutput) "" else toolManifest
        val craftContract = executionProfile.buildCraftContract(
            preferSingleRunnableOutput = effectiveSingleOutput,
            hasCachedActiveTarget = hasCachedActiveTarget,
            isBrowserGameOrMotion = true
        )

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
                append(craftContract).append("\n")
                append("</constraints>\n\n")

                if (domainSkillsBlock.isNotBlank() && !effectivePlanMode) {
                    append("<domain_skills>\n").append(domainSkillsBlock).append("\n</domain_skills>\n\n")
                }

                append("<instructions>\n")
                append(modeSpecificInstructions).append("\n")
                append("</instructions>\n\n")

                append("<thinking>\n")
                append("Analyze mobile viewport constraints, domain architecture, visuals, controls, and edge cases internally.\n")
                append("</thinking>")

                if (userMemoryBlock.isNotBlank()) append("\n\n").append(userMemoryBlock)
                if (stagedWorkflowInstruction.isNotBlank() && !effectivePlanMode) append("\n\n").append(stagedWorkflowInstruction)
                if (effectiveToolManifest.isNotBlank()) append(effectiveToolManifest)
                if (creationCatalogSuffix.isNotBlank() && !effectivePlanMode) append(creationCatalogSuffix)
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
                append(craftContract).append("\n")
                append("</constraints>\n\n")

                if (domainSkillsBlock.isNotBlank() && !effectivePlanMode) {
                    append("<domain_skills>\n").append(domainSkillsBlock).append("\n</domain_skills>\n\n")
                }

                if (stagedWorkflowInstruction.isNotBlank() && !effectivePlanMode) append(stagedWorkflowInstruction).append("\n\n")
                if (effectiveToolManifest.isNotBlank()) append(effectiveToolManifest).append("\n\n")
                if (creationCatalogSuffix.isNotBlank() && !effectivePlanMode) append(creationCatalogSuffix).append("\n\n")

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

