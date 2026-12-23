package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AioDatabase
import com.example.engine.AgentEvent
import com.example.engine.AgentEventCoordinator
import com.example.engine.AioSandboxVfs
import com.example.engine.CrashRecoveryCoordinator
import com.example.engine.PlanPhase
import com.example.engine.PlanPoint
import com.example.engine.PlanPointStatus
import com.example.engine.PlanRoadmapManager
import com.example.engine.ToolLoopWatchdog
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.UUID

/**
 * Phase 4 regression suite (T4.5): covers PlanRoadmapManager durability/escaping/concurrency,
 * ToolLoopWatchdog non-poisoning behavior, AgentEventCoordinator round-trip serialization,
 * and CrashRecoveryCoordinator interrupted-run recovery & cancellation.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ToolLoopAndPlanRegressionTest {

    private lateinit var context: Context
    private lateinit var vfs: AioSandboxVfs
    private lateinit var planManager: PlanRoadmapManager
    private lateinit var db: AioDatabase
    private val createdProjectIds = mutableListOf<String>()

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        vfs = AioSandboxVfs(context)
        planManager = PlanRoadmapManager(vfs)
        db = Room.inMemoryDatabaseBuilder(context, AioDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() = runBlocking {
        db.close()
        createdProjectIds.forEach { pid ->
            runCatching { vfs.deleteProjectDirectory(pid) }
        }
    }

    private fun newProject(prefix: String): String =
        "${prefix}_${UUID.randomUUID().toString().take(8)}".also { createdProjectIds += it }

    @Test
    fun `watchdog permits 10 distinct write calls in one round without poisoning calls 7 to 10`() {
        val watchdog = ToolLoopWatchdog(
            maxToolCallsPerTurn = 25,
            maxIdenticalCalls = 3,
            maxZeroProgressRounds = 4
        )
        for (i in 1..10) {
            val decision = watchdog.recordToolCall("write_file", """{"path":"src/file_$i.js","content":"export const v = $i;"}""")
            assertTrue("Call $i must not be poisoned: ${decision.abortReason}", decision.allowed)
        }
        // Repeating the exact same call 3 times IS caught as a loop
        assertTrue(watchdog.recordToolCall("write_file", """{"path":"src/dup.js"}""").allowed)
        assertTrue(watchdog.recordToolCall("write_file", """{"path":"src/dup.js"}""").allowed)
        val blocked = watchdog.recordToolCall("write_file", """{"path":"src/dup.js"}""")
        assertFalse(blocked.allowed)
        assertTrue(blocked.abortReason.orEmpty().contains("IDENTICAL_TOOL_LOOP"))
    }

    @Test
    fun `plan roadmap preserves semicolons in hints and deliverables and retryCount across rehydrate`() = runBlocking {
        val pid = newProject("reg_plan")
        val points = listOf(
            PlanPoint(
                id = "P1",
                title = "Configure bundler; handle C:\\temp",
                checkHint = "aio check; npm test",
                deliverable = "src/cfg;v1.json",
                retryCount = 2,
                status = PlanPointStatus.BLOCKED,
                reason = "lint failed; missing key"
            ),
            PlanPoint(
                id = "P2",
                title = "Wire main screen",
                checkHint = "aio check",
                deliverable = "src/main.js"
            ),
            PlanPoint(
                id = "P3",
                title = "Add state store",
                checkHint = "aio check",
                deliverable = "src/store.js"
            ),
            PlanPoint(
                id = "P4",
                title = "Verify build and polish",
                checkHint = "aio check",
                deliverable = "src/index.html"
            )
        )
        val md = PlanRoadmapManager.serializeRoadmapMarkdown("Escaped Regression", points)
        val parsed = PlanRoadmapManager.parseRoadmapMarkdown(md)
        assertEquals(4, parsed.size)
        assertEquals("aio check; npm test", parsed[0].checkHint)
        assertEquals("src/cfg;v1.json", parsed[0].deliverable)
        assertEquals("lint failed; missing key", parsed[0].reason)

        val created = planManager.createPlan(
            projectId = pid,
            pointsInput = points,
            planTitle = "Escaped Regression",
            planMarkdown = "# Escaped Regression\nEnsure semicolons, backslashes, and retryCount survive persistence across rehydration.",
            isPlanMode = true
        )
        assertTrue(created.ok)
        assertEquals(PlanPhase.PLAN, planManager.loadOrRehydrate(pid).phase)

        val fresh = PlanRoadmapManager(vfs)
        val rehydrated = fresh.loadOrRehydrate(pid)
        assertEquals("Escaped Regression", rehydrated.planTitle)
        assertEquals("aio check; npm test", rehydrated.points.first().checkHint)
        assertEquals("src/cfg;v1.json", rehydrated.points.first().deliverable)
        // createPlan initializes every new point at retryCount = 0; verify update preserves retryCount across rehydrate
        assertEquals(0, rehydrated.points.first().retryCount)
        fresh.updatePlanPoint(
            projectId = pid,
            pointId = "P1",
            requestedStatus = PlanPointStatus.IN_PROGRESS
        )
        fresh.updatePlanPoint(
            projectId = pid,
            pointId = "P1",
            requestedStatus = PlanPointStatus.DONE,
            verificationCheck = { false to "intentional failure" }
        )
        val afterRetry = PlanRoadmapManager(vfs).loadOrRehydrate(pid)
        assertEquals(1, afterRetry.points.first().retryCount)
    }

    @Test
    fun `concurrent plan roadmap mutations serialize without losing writes`() = runBlocking {
        val pid = newProject("reg_mutex")
        val pts = (1..5).map { idx ->
            PlanPoint("P$idx", "Deliver module $idx", checkHint = "aio check", deliverable = "src/m$idx.js")
        }
        val created = planManager.createPlan(
            projectId = pid,
            pointsInput = pts,
            planTitle = "Concurrent Test",
            planMarkdown = "# Concurrent Test\nVerify per-project mutex preserves all concurrent updates.",
            isPlanMode = false
        )
        assertTrue(created.ok)

        // Concurrent edit mutations across all 5 distinct points must serialize cleanly with zero lost writes
        (1..5).map { idx ->
            async {
                vfs.syncSourceFileToVfs(pid, "src/m$idx.js", "export const m$idx = $idx;\n")
                planManager.updatePlanPoint(
                    projectId = pid,
                    pointId = "P$idx",
                    action = "edit",
                    reason = "mutex_verified_$idx"
                )
            }
        }.awaitAll()

        val afterEdits = PlanRoadmapManager(vfs).loadOrRehydrate(pid)
        assertEquals(5, afterEdits.points.count { it.reason.startsWith("mutex_verified_") })

        // Concurrent DONE requests must strictly uphold PS11 (only P1 can complete before P2..P5)
        (1..5).map { idx ->
            async {
                planManager.updatePlanPoint(
                    projectId = pid,
                    pointId = "P$idx",
                    requestedStatus = PlanPointStatus.DONE,
                    evidence = "verified m$idx"
                )
            }
        }.awaitAll()

        val finalState = PlanRoadmapManager(vfs).loadOrRehydrate(pid)
        val doneFlags = (1..5).map { idx -> finalState.points.first { it.id == "P$idx" }.status == PlanPointStatus.DONE }
        assertTrue("P1 must be DONE after concurrent DONE requests", doneFlags.first())
        val firstNotDone = doneFlags.indexOf(false)
        if (firstNotDone >= 0) {
            assertTrue(
                "PS11 violated: no point after first incomplete point may be DONE ($doneFlags)",
                doneFlags.drop(firstNotDone).none { it }
            )
        }
    }

    @Test
    fun `agent event coordinator persists observes and deserializes all event types for WorkSummarySheet`() = runBlocking {
        val dao = db.agentPersistenceDao()
        val coordinator = AgentEventCoordinator(dao)
        val run = coordinator.startRun(
            runId = "run_ws_test",
            conversationId = "conv_ws_1",
            projectId = "proj_ws_1",
            prompt = "Build demo app"
        )
        coordinator.emit(AgentEvent.ThinkingDelta(run.runId, run.projectId, run.conversationId, "Planning module layout..."))
        coordinator.emit(AgentEvent.ToolCall(run.runId, run.projectId, run.conversationId, "write_file", "src/index.html"))
        coordinator.emit(AgentEvent.ToolResult(run.runId, run.projectId, run.conversationId, "write_file", "OK", 0, "Wrote 512 bytes"))
        coordinator.emit(AgentEvent.StepProgress(run.runId, run.projectId, run.conversationId, 1, "P1", "Scaffold HTML", "COMPLETED", "Done"))
        coordinator.emit(AgentEvent.FileChanged(run.runId, run.projectId, run.conversationId, "src/index.html", "WRITE", 512L))
        coordinator.emit(AgentEvent.CheckResult(run.runId, run.projectId, run.conversationId, "dusk check", true, 0, "0 errors"))

        val observed = coordinator.observeEventsForConversation("conv_ws_1").first()
        assertEquals(6, observed.size)
        assertTrue(observed.any { it is AgentEvent.ThinkingDelta && it.delta.contains("Planning module layout") })
        assertTrue(observed.any { it is AgentEvent.ToolCall && it.toolName == "write_file" })
        assertTrue(observed.any { it is AgentEvent.ToolResult && it.exitCode == 0 })
        assertTrue(observed.any { it is AgentEvent.StepProgress && it.stepId == "P1" })
        assertTrue(observed.any { it is AgentEvent.FileChanged && it.relativePath == "src/index.html" })
        assertTrue(observed.any { it is AgentEvent.CheckResult && it.passed })
    }

    @Test
    fun `crash recovery coordinator finds interrupted runs and marks cancelled runs inactive`() = runBlocking {
        val dao = db.agentPersistenceDao()
        val coordinator = AgentEventCoordinator(dao)
        val recovery = CrashRecoveryCoordinator(dao)

        val run = coordinator.startRun(
            runId = "run_crash_1",
            conversationId = "conv_crash",
            projectId = "proj_crash",
            prompt = "Build weather dashboard"
        )
        coordinator.emit(AgentEvent.StepProgress(run.runId, run.projectId, run.conversationId, 0, "P1", "Scaffold", "COMPLETED", "ok"))
        coordinator.emit(AgentEvent.StepProgress(run.runId, run.projectId, run.conversationId, 1, "P2", "Fetch weather API", "RUNNING", "in flight"))

        val found = recovery.findInterruptedRuns()
        assertEquals(1, found.size)
        assertEquals("run_crash_1", found.first().run.runId)
        assertNotNull(found.first().nextPendingStep)
        assertEquals("P2", found.first().nextPendingStep?.stepId)

        recovery.markCancelled("run_crash_1")
        val afterCancel = recovery.findInterruptedRuns()
        assertTrue("Cancelled run must no longer appear as interrupted", afterCancel.isEmpty())
    }

    @Test
    fun `retryBlockedPoint resets retryCount and reason while enforcing single active point invariant`() = runBlocking {
        val pid = newProject("reg_retry_ps9")
        val pts = (1..4).map { idx ->
            PlanPoint("P$idx", "Step $idx", checkHint = "aio check", deliverable = "src/s$idx.js")
        }
        val created = planManager.createPlan(
            projectId = pid,
            pointsInput = pts,
            planTitle = "Retry PS9",
            planMarkdown = "# Retry PS9\nEnsure retrying a blocked point never leaves two points active at once.",
            isPlanMode = false
        )
        assertTrue(created.ok)
        planManager.updatePlanPoint(pid, "P1", requestedStatus = PlanPointStatus.BLOCKED, reason = "lint failed")
        planManager.updatePlanPoint(pid, "P2", requestedStatus = PlanPointStatus.IN_PROGRESS)

        val retried = planManager.retryBlockedPoint(pid, "P1")
        val activePoints = retried.points.filter {
            it.status == PlanPointStatus.IN_PROGRESS || it.status == PlanPointStatus.VERIFYING
        }
        assertEquals(1, activePoints.size)
        assertEquals("P1", activePoints.first().id)
        assertEquals(0, activePoints.first().retryCount)
        assertEquals("", activePoints.first().reason)
    }
}
