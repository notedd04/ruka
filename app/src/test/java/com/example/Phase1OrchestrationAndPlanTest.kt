package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.ai.PromptInjectionBuilder
import com.example.engine.AioSandboxVfs
import com.example.engine.PlanPhase
import com.example.engine.PlanPoint
import com.example.engine.PlanPointStatus
import com.example.engine.PlanRoadmapManager
import com.example.engine.ToolLoopWatchdog
import com.example.engine.TurnIntent
import com.example.engine.TurnIntentRouter
import com.example.voice.DeviceIntentRouter
import com.example.voice.IntentRiskTier
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Phase1OrchestrationAndPlanTest {

    private lateinit var context: Context
    private lateinit var vfs: AioSandboxVfs
    private lateinit var planManager: PlanRoadmapManager
    private val createdProjectIds = mutableListOf<String>()

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        vfs = AioSandboxVfs(context)
        planManager = PlanRoadmapManager(vfs)
    }

    @After
    fun tearDown() = runBlocking {
        createdProjectIds.forEach { pid ->
            runCatching { vfs.deleteProjectDirectory(pid) }
        }
    }

    private fun newProject(prefix: String): String {
        val pid = "${prefix}_${UUID.randomUUID().toString().take(8)}"
        createdProjectIds += pid
        return pid
    }

    @Test
    fun `T1_7 metadata roundtrip preserves semicolons and backslashes without truncation`() {
        val pts = listOf(
            PlanPoint(
                id = "P1",
                title = "Fix escaping; add C:\\path parser",
                status = PlanPointStatus.BLOCKED,
                checkHint = "aio check && dusk check; ls",
                deliverable = "src/parser;v2\\main.js",
                evidence = "verified a;b\\c",
                reason = "failed with exit; code \\1"
            )
        )
        val md = PlanRoadmapManager.serializeRoadmapMarkdown("Escaped Plan", pts)
        val parsed = PlanRoadmapManager.parseRoadmapMarkdown(md)
        assertEquals(1, parsed.size)
        assertEquals(pts[0].checkHint, parsed[0].checkHint)
        assertEquals(pts[0].deliverable, parsed[0].deliverable)
        assertEquals(pts[0].evidence, parsed[0].evidence)
        assertEquals(pts[0].reason, parsed[0].reason)
    }

    @Test
    fun `T1_7 canonical plan_state json sidecar persists and rehydrates accurately`() = runBlocking {
        val pid = newProject("plan_json")
        val pts = listOf(
            PlanPoint("P1", "Setup workspace", checkHint = "aio check", deliverable = "index.html"),
            PlanPoint("P2", "Wire state", checkHint = "aio check", deliverable = "app.js"),
            PlanPoint("P3", "Build UI", checkHint = "aio check", deliverable = "ui.js"),
            PlanPoint("P4", "Run checks", checkHint = "aio check", deliverable = "tests.js")
        )
        val created = planManager.createPlan(
            projectId = pid,
            pointsInput = pts,
            planTitle = "Canonical Test",
            planMarkdown = "# Canonical Test\nDetailed plan covering setup, state wiring, UI modules, and checks cleanly for deterministic execution.",
            isPlanMode = true
        )
        assertTrue(created.ok)
        val sidecarJson = vfs.readFileContent(pid, ".aio/work/plan_state.json")
        assertNotNull(sidecarJson)
        assertTrue(sidecarJson!!.contains("Canonical Test"))

        val freshManager = PlanRoadmapManager(vfs)
        val rehydrated = freshManager.loadOrRehydrate(pid)
        assertNotNull(rehydrated)
        assertEquals("Canonical Test", rehydrated.planTitle)
        assertEquals(4, rehydrated.points.size)
        assertEquals(PlanPhase.PLAN, rehydrated.phase)
    }

    @Test
    fun `T1_7 concurrent recordToolOutcome updates serialize cleanly via per-project mutex`() = runBlocking {
        val pid = newProject("plan_mutex")
        val created = planManager.createPlan(
            projectId = pid,
            pointsInput = (1..4).map { idx ->
                PlanPoint("P$idx", "Build core module $idx", checkHint = "aio check", deliverable = "src/core_$idx.js")
            },
            planTitle = "Mutex Plan",
            planMarkdown = "# Mutex Plan\nConcurrent tool outcome updates must serialize cleanly without losing activity or state.",
            isPlanMode = true
        )
        assertTrue(created.ok)
        planManager.approvePlan(pid)

        val jobs = (1..8).map { i ->
            async {
                planManager.recordToolOutcome(
                    projectId = pid,
                    toolName = "write_file",
                    title = "Write batch $i",
                    detail = "Updated src/file_$i.js",
                    ok = true,
                    syntaxOk = true,
                    targetPath = "src/file_$i.js"
                )
            }
        }
        jobs.awaitAll()
        val finalState = planManager.loadOrRehydrate(pid)
        assertNotNull(finalState)
        assertEquals(8, finalState.activityByPoint["P1"]?.size ?: 0)
    }

    @Test
    fun `T1_7 plan phase blocks mutating shell commands and recursive aio plan checks`() = runBlocking {
        val pid = newProject("plan_guard")
        val created = planManager.createPlan(
            projectId = pid,
            pointsInput = (1..4).map { idx ->
                PlanPoint("P$idx", "Scaffold files $idx", checkHint = "aio check", deliverable = "src/file_$idx.html")
            },
            planTitle = "Guard Plan",
            planMarkdown = "# Guard Plan\nEnsure PLAN phase blocks mutations while allowing read-only inspection commands cleanly.",
            isPlanMode = true
        )
        assertTrue(created.ok)

        val readGuard = planManager.guardToolExecution(pid, "aio_shell", "ls -la", isPlanRun = true)
        assertTrue("Expected read-only ls to be allowed in PLAN phase", readGuard.isSuccess)

        val mutGuard = planManager.guardToolExecution(pid, "aio_shell", "rm -rf src", isPlanRun = true)
        assertTrue("Expected mutating rm command to be blocked in PLAN phase", mutGuard.isFailure)

        val recursiveCheck = planManager.updatePlanPoint(
            projectId = pid,
            pointId = "P1",
            action = "edit",
            newCheckHint = "aio plan status"
        )
        assertFalse(recursiveCheck.ok)
    }

    @Test
    fun `T1_8 text chat never hijacks coding prompts into device actions`() {
        val chatPrompt = DeviceIntentRouter.classifyUtterance(
            transcript = "build me a flashcard timer app in html",
            inputSource = DeviceIntentRouter.IntentInputSource.TEXT_CHAT
        )
        assertNull("TEXT_CHAT creation prompt should not trigger device action", chatPrompt)

        val politeAction = DeviceIntentRouter.classifyUtterance(
            transcript = "please turn on the flashlight",
            inputSource = DeviceIntentRouter.IntentInputSource.TEXT_CHAT
        )
        assertNotNull(politeAction)
        assertEquals(IntentRiskTier.SAFE_IMMEDIATE, politeAction?.tier)
    }

    @Test
    fun `T1_9 turn intent router separates casual creative text from project builds and produces lightweight prompt`() {
        assertEquals(TurnIntent.CASUAL_CHAT, TurnIntentRouter.classify("hey what's the difference between StateFlow and SharedFlow?"))
        assertEquals(TurnIntent.CREATIVE_TEXT, TurnIntentRouter.classify("write a short poem about coding in Compose"))
        assertEquals(TurnIntent.PROJECT_BUILD, TurnIntentRouter.classify("build a multi-file notes app in Dusk"))
        assertEquals(TurnIntent.CASUAL_CHAT, TurnIntentRouter.classify("hello", planModeEnabled = true))

        val lightPrompt = PromptInjectionBuilder.buildLightweightPrompt(
            identityName = "AIO Fast",
            intent = TurnIntent.CREATIVE_TEXT
        )
        assertFalse(lightPrompt.contains("write_files_batch"))
        assertFalse(lightPrompt.contains("dusk_scaffold"))
    }

    @Test
    fun `T1_3 tool loop watchdog tracks zero progress rounds and aborts stall loops`() {
        val wd = ToolLoopWatchdog(
            maxToolCallsPerTurn = ToolLoopWatchdog.DEFAULT_MAX_TOOL_CALLS_BUILD,
            maxZeroProgressRounds = 3
        )
        assertTrue(wd.recordRoundProgress("sigA").allowed)
        assertTrue(wd.recordRoundProgress("sigA").allowed)
        assertTrue(wd.recordRoundProgress("sigA").allowed)
        val aborted = wd.recordRoundProgress("sigA")
        assertFalse(aborted.allowed)
        assertTrue(aborted.abortReason.orEmpty().contains("ZERO_PROGRESS_LOOP"))
    }
}
