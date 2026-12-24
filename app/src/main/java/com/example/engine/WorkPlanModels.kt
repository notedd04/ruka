package com.example.engine

/**
 * Lean plan model (Phase B) — single conceptual source of truth for UI and routing.
 *
 * Persistence still flows through [PlanRoadmapManager] for compatibility.
 * New UI / orchestration should read [WorkPlan] via [WorkPlanFacade] instead of
 * juggling ROADMAP.md, PLAN.md, and multiple StateFlows independently.
 */
data class WorkPlan(
    val projectId: String,
    val title: String,
    val steps: List<WorkStep>,
    val phase: WorkPlanPhase,
    val activeIndex: Int,
    val approved: Boolean,
    val awaitingApproval: Boolean,
    /** Optional long-form plan markdown (docs/PLAN.md body). */
    val planMarkdown: String = ""
) {
    val activeStep: WorkStep? get() = steps.getOrNull(activeIndex)
    val isEmpty: Boolean get() = steps.isEmpty()
    val doneCount: Int get() = steps.count { it.status == WorkStepStatus.DONE || it.status == WorkStepStatus.SKIPPED }
}

data class WorkStep(
    val id: String,
    val title: String,
    val status: WorkStepStatus,
    val evidence: String = "",
    val deliverable: String = "",
    val reason: String = "",
    val retryCount: Int = 0
)

enum class WorkPlanPhase {
    DRAFT,      // planning / awaiting approval
    ACTIVE,     // executing
    VERIFY,     // optional verify pass
    DONE        // all steps terminal
}

enum class WorkStepStatus {
    PENDING,
    ACTIVE,
    DONE,
    BLOCKED,
    SKIPPED
}

/**
 * Adapter over [PlanRoadmapManager] so callers depend on a small model, not 1.5k LOC of engine details.
 */
object WorkPlanFacade {

    fun fromPlanState(state: PlanState): WorkPlan {
        val steps = state.points.map { pt ->
            WorkStep(
                id = pt.id,
                title = pt.title,
                status = when (pt.status) {
                    PlanPointStatus.PENDING -> WorkStepStatus.PENDING
                    PlanPointStatus.IN_PROGRESS -> WorkStepStatus.ACTIVE
                    PlanPointStatus.DONE -> WorkStepStatus.DONE
                    PlanPointStatus.BLOCKED -> WorkStepStatus.BLOCKED
                    PlanPointStatus.SKIPPED -> WorkStepStatus.SKIPPED
                    PlanPointStatus.VERIFYING -> WorkStepStatus.ACTIVE
                },
                evidence = pt.evidence.orEmpty(),
                deliverable = pt.deliverable.orEmpty(),
                reason = pt.reason.orEmpty(),
                retryCount = pt.retryCount
            )
        }
        val activeIndex = steps.indexOfFirst { it.status == WorkStepStatus.ACTIVE }
            .takeIf { it >= 0 }
            ?: steps.indexOfFirst { it.status == WorkStepStatus.PENDING }.coerceAtLeast(0)
        val phase = when (state.phase) {
            PlanPhase.PLAN -> WorkPlanPhase.DRAFT
            PlanPhase.EXECUTE -> WorkPlanPhase.ACTIVE
            PlanPhase.VERIFY -> WorkPlanPhase.VERIFY
            PlanPhase.REPORT -> WorkPlanPhase.DONE
        }
        return WorkPlan(
            projectId = state.projectId,
            title = state.planTitle.ifBlank { "Implementation Plan" },
            steps = steps,
            phase = phase,
            activeIndex = activeIndex.coerceIn(0, (steps.size - 1).coerceAtLeast(0)),
            approved = state.planApproved,
            awaitingApproval = state.awaitingApproval,
            planMarkdown = state.planMarkdown
        )
    }

    /**
     * Evidence gate: refuse empty / pure attestation strings before marking DONE.
     * Call sites should still go through PlanRoadmapManager.updatePlanPoint for persistence.
     */
    fun isAcceptableDoneEvidence(evidence: String): Boolean {
        val e = evidence.trim()
        if (e.length < 8) return false
        val banned = setOf(
            "done", "completed", "complete", "finished", "looks good",
            "should work", "works now", "ok", "fixed", "pass", "passed", "lgtm", "short"
        )
        if (banned.any { e.equals(it, ignoreCase = true) }) return false
        if (e.length >= 24) return true
        val tokens = e.split(Regex("""\s+""")).filter { it.isNotBlank() }
        val hasConcreteDetail = e.any { it.isDigit() } ||
            e.contains('/') || e.contains('.') || e.contains(':') || e.contains('_') || e.contains('-') ||
            e.contains("verified", ignoreCase = true) || e.contains("pass", ignoreCase = true) || e.contains("check", ignoreCase = true)
        return tokens.size >= 2 && hasConcreteDetail
    }

    /** Prefer 2–8 steps; drop classic filler titles when sanitizing model output. */
    fun sanitizeSteps(rawTitles: List<String>): List<String> {
        val filler = Regex(
            """(?i)^(confirm\s+requirements|structure\s+files|set\s+up\s+project|architecture\s+scope|final\s+polish|wrap\s*up|miscellaneous|todo)\b"""
        )
        return rawTitles
            .map { it.trim() }
            .filter { it.isNotBlank() && !filler.containsMatchIn(it) }
            .distinct()
            .take(8)
    }
}
