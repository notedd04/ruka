package com.example

import com.example.engine.AutoTodoParser
import com.example.engine.AutoTodoStatus
import com.example.engine.ToolActivityFormatter
import com.example.engine.TurnIntent
import com.example.engine.TurnIntentRouter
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
    fun resolve_plan_toggle_frozen_executes_directly() {
        val mode = WorkModeResolver.resolve(
            prompt = "make a platformer game",
            planModeEnabled = true,
            planApproved = false,
            hasActiveProjectTarget = false,
            isDeviceAction = false,
            isCasual = false
        )
        assertEquals(WorkMode.SINGLE_SHOT, mode)
    }

    @Test
    fun resolve_approved_plan_executes_targeted_edit() {
        val mode = WorkModeResolver.resolve(
            prompt = "continue",
            planModeEnabled = false,
            planApproved = true,
            hasActiveProjectTarget = true,
            isDeviceAction = false,
            isCasual = false
        )
        assertEquals(WorkMode.TARGETED_EDIT, mode)
    }

    @Test
    fun turnIntent_never_enters_plan_mode() {
        val intent = TurnIntentRouter.classify(
            prompt = "create a living ink animation",
            planModeEnabled = true
        )
        assertFalse(intent == TurnIntent.PLAN_MODE)
    }

    @Test
    fun autoTodo_enforces_single_in_progress() {
        val json = """{"todos":[{"id":"1","content":"Search project","status":"completed"},{"id":"2","content":"Build animation","status":"in_progress"},{"id":"3","content":"Verify preview","status":"in_progress"}]}"""
        val parsed = AutoTodoParser.parse(json)
        assertEquals(3, parsed.size)
        assertEquals(AutoTodoStatus.COMPLETED, parsed[0].status)
        assertEquals(AutoTodoStatus.IN_PROGRESS, parsed[1].status)
        assertEquals(AutoTodoStatus.PENDING, parsed[2].status)
    }

    @Test
    fun activityFormatter_humanizes_raw_tools_and_builds_summary() {
        assertEquals("Searching project", ToolActivityFormatter.activeLabelForRawText("""<tool_call name="grep_project">"""))
        assertEquals("Setting up files", ToolActivityFormatter.humanizeStepLabel("Scaffolding Clean Architecture modules..."))
        assertEquals("Updating checklist", ToolActivityFormatter.humanizeStepLabel("Writing implementation plan & roadmap..."))
        val sentence = ToolActivityFormatter.buildSummarySentence(
            pastLabels = listOf("Searched project", "Checked project files"),
            activeLabel = "Creating animation"
        )
        assertEquals("Searched project and checked project files — now creating animation.", sentence)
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

    @Test
    fun singleShot_routing_covers_kinetic_muse_and_scoped_tool_profile() {
        assertTrue(WorkModeResolver.prefersSingleShotCreation("kinetic typography living ink muse animation"))

        val caps = com.example.engine.ToolEnvironmentCapabilities(
            isOnline = true,
            isGoogleSignedIn = false,
            hasWorkspaceConsent = false,
            hasCodespaces = false,
            hasRemoteBridge = false
        )
        val manifest = com.example.engine.AioToolRegistry.buildUnifiedToolManifest(
            caps = caps,
            profile = com.example.engine.AioToolProfile.SINGLE_SHOT
        )
        assertTrue(manifest.contains("todo_write"))
        assertTrue(manifest.contains("preview_verify"))
        assertFalse(manifest.contains("dusk_scaffold"))
        assertFalse(manifest.contains("patch_symbol"))
        assertFalse(manifest.contains("plan_create"))
        assertFalse(manifest.contains("Tool: shell("))
    }

    @Test
    fun autoTodo_trace_marker_roundtrip_and_strip() {
        val items = listOf(
            com.example.engine.AutoTodoItem("1", "Check project files", AutoTodoStatus.COMPLETED),
            com.example.engine.AutoTodoItem("2", "Build kinetic ink sequence", AutoTodoStatus.IN_PROGRESS)
        )
        val marker = AutoTodoParser.encodeTraceMarker(items)
        val trace = "Checked existing files.\n$marker"
        val extracted = AutoTodoParser.extractFromTrace(trace)
        assertEquals(2, extracted.size)
        assertEquals("Build kinetic ink sequence", extracted[1].content)
        val stripped = AutoTodoParser.stripTraceMarker(trace)
        assertFalse(stripped.contains("AUTO_TODOS_JSON"))
        assertTrue(stripped.contains("Checked existing files."))
    }

    @Test
    fun qualityEngine_accepts_muse_motion_creation() {
        val html = """
            <!doctype html><html><head>
            <meta name="viewport" content="width=device-width,initial-scale=1,viewport-fit=cover">
            <title>Ink Reel</title>
            <style>html,body,#stage{margin:0;width:100%;height:var(--aio-vh,100dvh);background:#0a0a0a;display:grid;place-items:center;}</style>
            </head><body>
            <div id="stage"></div>
            <script>
              const doc = Muse.direct(['MAKE', 'IT', 'MOVE'], { seed: 'reel' });
              if (!Muse.validate(doc).length) Muse.createPlayer(document.getElementById('stage'), doc, { touch: 'push' });
            </script>
            </body></html>
        """.trimIndent()
        val report = com.example.engine.AioAutonomousQualityEngine.auditArtifact(
            htmlContent = html,
            category = "motion"
        )
        assertTrue("Expected passing quality gate for Muse Motion creation, got: ${report.issuesFound}", report.passesAllGates)
    }
}
