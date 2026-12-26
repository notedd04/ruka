package com.example.engine

import com.example.ai.ModelExecutionProfile

/**
 * Steering intent mode for build and revision turns:
 * - AUTO: Normal continuity-preserving turn behavior.
 * - SURGICAL_POLISH: Locks existing architecture, game entities, IDs, and unrelated files while polishing visuals, feel, or a specific bug.
 * - FOCUSED_REBUILD: Starts cleanly from pre-turn checkpoint + pinned specs without carrying over broken output from a bad run.
 */
enum class TurnSteeringMode(val label: String) {
    AUTO("Standard"),
    SURGICAL_POLISH("Polish"),
    FOCUSED_REBUILD("Rebuild Clean");

    fun buildDirectiveBlock(
        priorFailureSummary: String = "",
        pinnedSpecsSummary: String = ""
    ): String = when (this) {
        AUTO -> ""
        SURGICAL_POLISH -> buildString {
            append("[SURGICAL POLISH MODE — LOCKED ARCHITECTURE]\n")
            append("- Keep the existing game loop, project structure, DOM/HUD IDs, and working systems untouched.\n")
            append("- Apply focused, minimal edits to refine visuals, feel, controls, shader/lighting contrast, or the specific defect requested.\n")
            append("- Do NOT rename files, rewrite whole modules unnecessarily, or drop existing features.")
        }
        FOCUSED_REBUILD -> buildString {
            append("[FOCUSED REBUILD FROM SPEC — CLEAN SLATE FROM CHECKPOINT]\n")
            append("- Workspace was rolled back to the clean pre-turn checkpoint. Build a crisp, focused implementation strictly honoring the user prompt and project spec without carrying over defective code from the prior failed run.\n")
            if (pinnedSpecsSummary.isNotBlank()) {
                append("- Preserved Project Spec:\n").append(pinnedSpecsSummary.take(800)).append("\n")
            }
            if (priorFailureSummary.isNotBlank()) {
                append("- Avoid Repeating Prior Defects:\n").append(priorFailureSummary.take(600))
            }
        }
    }
}

data class QualityVerificationVerdict(
    val passed: Boolean,
    val blockingIssueCount: Int,
    val blockingReasons: List<String>,
    val advisoryReasons: List<String>,
    val summaryLine: String,
    val bundleHtml: String = "",
    val duskReport: DuskCompileReport? = null,
    val inspectReport: CreationInspectionReport? = null
) {
    fun buildDiagnosticCriticPayload(profile: ModelExecutionProfile): String = buildString {
        append("AUTOMATED VERIFICATION CRITIC (").append(profile.tier.label).append("):\n")
        if (blockingReasons.isNotEmpty()) {
            append("Blocking issues that MUST be fixed:\n")
            blockingReasons.take(8).forEach { append("- ").append(it).append('\n') }
        }
        if (advisoryReasons.isNotEmpty()) {
            append("Polish / craft notes:\n")
            advisoryReasons.take(4).forEach { append("- ").append(it).append('\n') }
        }
    }.trim()
}

/**
 * Coordinates deterministic post-edit verification across both single-file HTML/AIO creations
 * and multi-file Dusk WebGL / Canvas / Three.js projects, producing bounded critic feedback.
 */
object TurnQualityGateCoordinator {

    fun evaluateMultiFileDuskProject(
        projectId: String,
        files: Map<String, String>,
        duskReport: DuskCompileReport,
        inspectReport: CreationInspectionReport?
    ): QualityVerificationVerdict {
        val blocking = mutableListOf<String>()
        val advisory = mutableListOf<String>()

        duskReport.findings.forEach { f ->
            val msg = "${f.file}:${f.line}: ${f.message}"
            if (f.severity == FindingSeverity.ERROR) blocking += msg
            else if (f.severity == FindingSeverity.WARNING) advisory += msg
        }

        if (inspectReport != null) {
            inspectReport.runtimeErrors.forEach { err ->
                blocking += "Runtime error: $err"
            }
            if (inspectReport.isBlankScreen) {
                blocking += "Preview rendered a blank or unfinished frame."
            }
            if (inspectReport.hasCollapsedCanvas) {
                blocking += "Primary <canvas> collapsed (${inspectReport.minCanvasHeightPx}px height)."
            }
            if (inspectReport.hasHorizontalOverflow) {
                advisory += "Horizontal overflow detected (+${inspectReport.overflowDeltaPx}px)."
            }
            if (inspectReport.hasTopHudOverlap && inspectReport.overlapDescription.isNotBlank()) {
                advisory += inspectReport.overlapDescription
            }
            if (inspectReport.brokenImagesCount > 0) {
                blocking += "${inspectReport.brokenImagesCount} broken <img> asset(s)."
            }
            if (inspectReport.missingExternalDependencies.isNotEmpty()) {
                advisory += "Offline preview blocked external asset(s): ${inspectReport.missingExternalDependencies.take(2).joinToString()}"
            }
        }

        val passed = blocking.isEmpty() && duskReport.passed
        val summaryLine = if (passed) {
            "Verified (${files.size} files, hash=${duskReport.contentHash.take(8)})"
        } else {
            "Verify failed: ${blocking.firstOrNull() ?: "check errors"} (${blocking.size} issue(s))"
        }

        return QualityVerificationVerdict(
            passed = passed,
            blockingIssueCount = blocking.size,
            blockingReasons = blocking.distinct(),
            advisoryReasons = advisory.distinct(),
            summaryLine = summaryLine,
            bundleHtml = duskReport.bundleHtml,
            duskReport = duskReport,
            inspectReport = inspectReport
        )
    }

    fun evaluateSingleCreation(
        creation: ExtractedCreation,
        staticReport: StaticValidationReport?,
        qualityReport: QualityGateReport?,
        inspectReport: CreationInspectionReport?
    ): QualityVerificationVerdict {
        val blocking = mutableListOf<String>()
        val advisory = mutableListOf<String>()

        if (creation.isTruncatedFence) {
            blocking += "Output fence was truncated before completion."
        }
        staticReport?.issues?.forEach { issue ->
            if (issue.severity == StaticIssueSeverity.ERROR) blocking += "${issue.code}: ${issue.message}"
            else advisory += "${issue.code}: ${issue.message}"
        }
        inspectReport?.let { r ->
            r.runtimeErrors.forEach { blocking += "Runtime error: $it" }
            if (r.isBlankScreen) blocking += "Rendered frame looks blank or unfinished."
            if (r.hasCollapsedCanvas) blocking += "Canvas height collapsed (${r.minCanvasHeightPx}px)."
            if (r.hasHorizontalOverflow) advisory += "Horizontal overflow (+${r.overflowDeltaPx}px)."
            if (r.brokenImagesCount > 0) blocking += "${r.brokenImagesCount} broken <img> element(s)."
        }
        if (qualityReport != null && !qualityReport.passesAllGates) {
            qualityReport.issuesFound.take(3).forEach { advisory += it }
        }

        val passed = blocking.isEmpty() && (staticReport?.passed != false)
        val summaryLine = if (passed) {
            inspectReport?.playtestSummary?.takeIf { it.isNotBlank() } ?: "Verified clean"
        } else {
            blocking.firstOrNull() ?: "Static/runtime verification failed"
        }

        return QualityVerificationVerdict(
            passed = passed,
            blockingIssueCount = blocking.size,
            blockingReasons = blocking.distinct(),
            advisoryReasons = advisory.distinct(),
            summaryLine = summaryLine,
            bundleHtml = creation.project.htmlContent,
            inspectReport = inspectReport
        )
    }

    fun buildMultiFileRepairPrompt(
        projectId: String,
        verdict: QualityVerificationVerdict,
        profile: ModelExecutionProfile
    ): String = buildString {
        append("Automated build & WebView verification on project `$projectId` caught blocking defect(s):\n\n")
        append(verdict.buildDiagnosticCriticPayload(profile)).append("\n\n")
        append("Fix ONLY the failing file(s) and lines above using `apply_patch`, `patch_region`, or `write_file`, then call `dusk_check` to confirm exit=0. ")
        append("Do NOT rewrite unrelated working files or strip features.")
    }
}
