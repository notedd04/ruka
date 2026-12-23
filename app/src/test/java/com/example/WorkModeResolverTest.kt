package com.example

import com.example.engine.WorkMode
import com.example.engine.WorkModeResolver
import com.example.engine.WorkPlanFacade
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Phase C routing + Phase B evidence/sanitize helpers.
 * Pure JVM — no Robolectric required.
 */
class WorkModeResolverTest {

    @Test
    fun singleShot_preferred_for_games_and_motion() {
        assertTrue(WorkModeResolver.prefersSingleShotCreation("make a flappy bird game"))
        assertTrue(WorkModeResolver.prefersSingleShotCreation("Create a 3D solar system with three.js"))
        assertTrue(WorkModeResolver.prefersSingleShotCreation("build an interactive motion graphic"))
        assertTrue(WorkModeResolver.prefersSingleShotCreation("arcade shooter with particles"))
    }

    @Test
    fun singleShot_not_preferred_for_android_native() {
        assertFalse(WorkModeResolver.prefersSingleShotCreation("build an Android Kotlin Compose notes app"))
        assertFalse(WorkModeResolver.prefersSingleShotCreation("scaffold a multi-file gradle project"))
    }

    @Test
    fun resolve_defaults_games_to_single_shot() {
        val mode = WorkModeResolver.resolve(
            prompt = "make a platformer game with juice",
            planModeEnabled = false,
            planApproved = false,
            hasActiveProjectTarget = false,
            isDeviceAction = false,
            isCasual = false
        )
        assertEquals(WorkMode.SINGLE_SHOT, mode)
    }

    @Test
    fun resolve_plan_toggle_to_draft() {
        val mode = WorkModeResolver.resolve(
            prompt = "make a platformer game",
            planModeEnabled = true,
            planApproved = false,
            hasActiveProjectTarget = false,
            isDeviceAction = false,
            isCasual = false
        )
        assertEquals(WorkMode.PLAN_DRAFT, mode)
    }

    @Test
    fun resolve_approved_plan_to_execute() {
        val mode = WorkModeResolver.resolve(
            prompt = "continue",
            planModeEnabled = false,
            planApproved = true,
            hasActiveProjectTarget = true,
            isDeviceAction = false,
            isCasual = false
        )
        assertEquals(WorkMode.PLAN_EXECUTE, mode)
    }

    @Test
    fun dusk_scaffold_only_for_empty_multifile() {
        assertTrue(WorkModeResolver.shouldUseDuskScaffold("android kotlin multi-file app", projectIsEmpty = true))
        assertFalse(WorkModeResolver.shouldUseDuskScaffold("android kotlin multi-file app", projectIsEmpty = false))
        assertFalse(WorkModeResolver.shouldUseDuskScaffold("make a canvas game", projectIsEmpty = true))
    }

    @Test
    fun evidence_rejects_attestation() {
        assertFalse(WorkPlanFacade.isAcceptableDoneEvidence("done"))
        assertFalse(WorkPlanFacade.isAcceptableDoneEvidence("looks good"))
        assertFalse(WorkPlanFacade.isAcceptableDoneEvidence("short"))
        assertTrue(
            WorkPlanFacade.isAcceptableDoneEvidence(
                "[PREVIEW_VERIFY] quality=PASS structural=4.5 visual=4.2 blank=false"
            )
        )
    }

    @Test
    fun sanitize_drops_filler_milestones() {
        val cleaned = WorkPlanFacade.sanitizeSteps(
            listOf(
                "Confirm requirements",
                "Core game loop",
                "Structure files",
                "Touch controls",
                "Wrap up"
            )
        )
        assertEquals(listOf("Core game loop", "Touch controls"), cleaned)
    }
}
