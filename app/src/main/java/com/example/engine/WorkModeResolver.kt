package com.example.engine

import com.example.ui.components.ArtifactCategory

/**
 * Lean work-mode routing for AIO (Phase C).
 *
 * Industry alignment (Cursor Plan Mode / Plan-and-Execute):
 * - Plan is optional and explicit.
 * - Most mobile creations are SINGLE_SHOT (one runnable artifact).
 * - Multi-file / Dusk scaffold only when the user signal is real.
 *
 * This module is the single decision point for "how should this turn run?"
 * so ChatViewModel does not re-encode ad-hoc heuristics in multiple places.
 */
enum class WorkMode {
    /** Casual chat — no tools, no plan, no creation scaffold. */
    CHAT,
    /** One complete ```aio / ```html (or media) deliverable. Default for games & motion. */
    SINGLE_SHOT,
    /** Read-only research + plan.create; no mutations until approve. */
    PLAN_DRAFT,
    /** Execute approved roadmap one active step at a time. */
    PLAN_EXECUTE,
    /** Targeted patch of an existing project/files. */
    TARGETED_EDIT,
    /** Device / OS actions. */
    DEVICE
}

object WorkModeResolver {

    private val MULTI_FILE_RE = Regex(
        """\b(?:multi[- ]?file|android|kotlin|gradle|jetpack|compose\s+app|clean\s+architecture|backend|server(?:[- ]?side)?|database|sqlite|room\b|oauth|websocket|discord\s+bot|rpc)\b""",
        RegexOption.IGNORE_CASE
    )

    private val SINGLE_SHOT_ARTIFACT_RE = Regex(
        """\b(?:game|arcade|platformer|shooter|racer|runner|puzzle\s*game|flappy|snake|tetris|pong|""" +
            """3d|three\.?js|webgl|open\s*world|solar\s*system|galaxy|universe|cosmos|""" +
            """animation|motion\s*graphic|generative\s*art|visual\s*toy|visual\s*direction|""" +
            """html\s*(?:page|file|game)?|landing\s*page|mini\s*app|widget|synth|drum\s*machine|""" +
            """visual\s*novel|interactive\s*fiction|canvas\s*game|""" +
            """(?:personal\s+)?(?:bio|portfolio|profile)\s*page|link[\s-]?in[\s-]?bio|""" +
            """(?:web)?site|webpage|landing|invitation|poster|zine|lookbook)\b""",
        RegexOption.IGNORE_CASE
    )

    /** Artistic / visual-direction language → always prefer one crafted artifact. */
    private val ARTISTIC_DIRECTION_RE = Regex(
        """\b(?:art\s*direction|visual\s*direction|editorial|hand[- ]?painted|hand[- ]?crafted|""" +
            """passionate|ambitious|cinematic|atmospheric|moody|quiet\s+dark|brush\s*stroke|""" +
            """distinctive|signature|museum[- ]?grade|gallery[- ]?ready)\b""",
        RegexOption.IGNORE_CASE
    )

    private val EXPLICIT_SINGLE_FILE_RE = Regex(
        """\b(?:single[- ]file|one\s+html|single\s+html|html\s+page|html\s+file)\b""",
        RegexOption.IGNORE_CASE
    )

    private val EXPLICIT_PLAN_RE = Regex(
        """\b(?:make\s+a\s+plan|plan\s+(?:this|it|first)|implementation\s+plan|step[- ]by[- ]step\s+plan)\b""",
        RegexOption.IGNORE_CASE
    )

    /**
     * True when the prompt is a playable / visual artifact that should ship as one runnable unit
     * unless the user explicitly asked for multi-file native/backend work.
     */
    fun prefersSingleShotCreation(prompt: String): Boolean {
        val t = prompt.trim()
        if (t.isBlank()) return false
        if (MULTI_FILE_RE.containsMatchIn(t) && !EXPLICIT_SINGLE_FILE_RE.containsMatchIn(t)) {
            // "android game" / "kotlin" → not single-shot HTML
            if (Regex("""\b(?:android|kotlin|gradle|compose)\b""", RegexOption.IGNORE_CASE).containsMatchIn(t)) {
                return false
            }
        }
        if (EXPLICIT_SINGLE_FILE_RE.containsMatchIn(t)) return true
        if (ARTISTIC_DIRECTION_RE.containsMatchIn(t)) return true
        if (SINGLE_SHOT_ARTIFACT_RE.containsMatchIn(t)) return true
        // Category detector agrees (game, motion, open world, website, art)
        val cat = AioStagedCreationEngine.detectIntendedCategory(t)
        return cat == ArtifactCategory.GAME ||
            cat == ArtifactCategory.THREE_D_MODEL ||
            cat == ArtifactCategory.ANIMATION_MOTION ||
            cat == ArtifactCategory.MUSIC_AUDIO ||
            cat == ArtifactCategory.ART_IMAGE ||
            cat == ArtifactCategory.COMIC ||
            cat == ArtifactCategory.WEBSITE
    }

    /** Scaffold Clean Architecture only for empty multi-file native/backend projects. */
    fun shouldUseDuskScaffold(prompt: String, projectIsEmpty: Boolean): Boolean {
        if (!projectIsEmpty) return false
        return MULTI_FILE_RE.containsMatchIn(prompt)
    }

    /** Preferred verify tool for this turn. */
    fun preferredVerifyTool(prompt: String, isWebArtifact: Boolean): String =
        if (isWebArtifact || prefersSingleShotCreation(prompt)) "preview_verify" else "dusk_check"

    /**
     * Canonical mode for the turn. Call after intent classification flags are known.
     */
    fun resolve(
        prompt: String,
        planModeEnabled: Boolean,
        planApproved: Boolean,
        hasActiveProjectTarget: Boolean,
        isDeviceAction: Boolean,
        isCasual: Boolean
    ): WorkMode {
        if (isDeviceAction) return WorkMode.DEVICE
        if (isCasual && !planModeEnabled && !planApproved) return WorkMode.CHAT

        if (planModeEnabled && !planApproved) return WorkMode.PLAN_DRAFT
        if (planApproved) return WorkMode.PLAN_EXECUTE

        // Explicit "plan this first" without UI plan toggle
        if (EXPLICIT_PLAN_RE.containsMatchIn(prompt) && !hasActiveProjectTarget) {
            return WorkMode.PLAN_DRAFT
        }

        if (hasActiveProjectTarget && !prefersSingleShotCreation(prompt)) {
            return WorkMode.TARGETED_EDIT
        }

        if (prefersSingleShotCreation(prompt)) return WorkMode.SINGLE_SHOT

        // Strong multi-file native request without plan approval → still execute, not scaffold-by-default
        if (MULTI_FILE_RE.containsMatchIn(prompt)) return WorkMode.TARGETED_EDIT

        return if (isCasual) WorkMode.CHAT else WorkMode.SINGLE_SHOT
    }
}
