package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.engine.AioSandboxVfs
import com.example.engine.PlanPhase
import com.example.engine.PlanPoint
import com.example.engine.PlanPointStatus
import com.example.engine.PlanRoadmapManager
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
import java.io.File
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PlanRoadmapManagerUpdate5ConformanceTest {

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

    private fun samplePoints(count: Int = 5): List<PlanPoint> = (1..count).map { idx ->
        PlanPoint(
            id = "P$idx",
            title = "Implement stage $idx",
            status = PlanPointStatus.PENDING,
            checkHint = "aio check",
            deliverable = "src/stage_$idx.js"
        )
    }

    private val substantivePlanMd = """
        # Architecture & Execution Plan

        This build separates rendering, state reducers, audio synthesis, and verification checks into focused modular files inside `/projects/` so every point finishes cleanly with verified deliverables.
    """.trimIndent()

    @Test
    fun `roadmap markdown lossless roundtrip preserves status check deliverable reason and evidence`() {
        val original = listOf(
            PlanPoint("P1", "Setup manifest & folders", PlanPointStatus.DONE, "aio check", "project.aio", evidence = "project.aio valid"),
            PlanPoint("P2", "Build audio engine", PlanPointStatus.IN_PROGRESS, "aio check", "src/audio.js"),
            PlanPoint("P3", "Physics loop", PlanPointStatus.VERIFYING, "aio check", "src/physics.js"),
            PlanPoint("P4", "External SDK blocked", PlanPointStatus.BLOCKED, "aio check", "src/sdk.js", reason = "Missing key"),
            PlanPoint("P5", "Legacy shim", PlanPointStatus.SKIPPED, "aio check", "src/shim.js", reason = "Not needed")
        )
        val md = PlanRoadmapManager.serializeRoadmapMarkdown("Arcade Engine", original)
        val parsed = PlanRoadmapManager.parseRoadmapMarkdown(md)

        assertEquals(original.size, parsed.size)
        original.indices.forEach { i ->
            assertEquals(original[i].id, parsed[i].id)
            assertEquals(original[i].title, parsed[i].title)
            assertEquals(original[i].status, parsed[i].status)
            assertEquals(original[i].checkHint, parsed[i].checkHint)
            assertEquals(original[i].deliverable, parsed[i].deliverable)
            assertEquals(original[i].reason, parsed[i].reason)
            assertEquals(original[i].evidence, parsed[i].evidence)
        }
    }

    @Test
    fun `PS8 and PS3 reject pre-ticked plans under 4 points and short plan markdown in plan mode`() = runBlocking {
        val pid = newProject("u5_ps3_ps8")
        vfs.ensureProjectWorkspace(pid, "Plan Guard Test")

        val preTicked = listOf(
            PlanPoint("P1", "Already ticked", PlanPointStatus.DONE),
            PlanPoint("P2", "Step 2"),
            PlanPoint("P3", "Step 3"),
            PlanPoint("P4", "Step 4")
        )
        val resPreTicked = planManager.createPlan(pid, preTicked, "Bad Plan", substantivePlanMd, isPlanMode = true)
        assertFalse(resPreTicked.ok)
        assertTrue(resPreTicked.message.contains("PS8"))

        val tooSmall = samplePoints(2)
        val resSmall = planManager.createPlan(pid, tooSmall, "Too Small", substantivePlanMd, isPlanMode = true)
        assertFalse(resSmall.ok)
        assertTrue(resSmall.message.contains("PS3"))

        val shortMd = planManager.createPlan(pid, samplePoints(4), "Short MD", "Too short.", isPlanMode = true)
        assertFalse(shortMd.ok)
        assertTrue(shortMd.message.contains("PS3"))

        val valid = planManager.createPlan(pid, samplePoints(4), "Solid Plan", substantivePlanMd, isPlanMode = true)
        assertTrue("Valid plan should succeed: ${valid.message}", valid.ok)
        assertEquals(PlanPhase.PLAN, valid.state.phase)
        assertTrue(valid.state.awaitingApproval)
        assertTrue(valid.state.points.all { it.status == PlanPointStatus.PENDING })
    }

    @Test
    fun `PS9 and PS11 block jumping ahead and enforce plan mode read-only until Proceed`() = runBlocking {
        val pid = newProject("u5_ps9_ps11")
        vfs.ensureProjectWorkspace(pid, "Sequential Guard")

        planManager.createPlan(pid, samplePoints(4), "Seq Plan", substantivePlanMd, isPlanMode = true)

        // Blocked while still in PLAN phase
        val blockedWriteInPlan = planManager.guardToolExecution(pid, "write_file", "src/stage_1.js", isPlanRun = true)
        assertTrue(blockedWriteInPlan.isFailure)

        // User approves plan -> EXECUTE starts only P1 [/]
        val approved = planManager.approvePlan(pid)
        assertTrue(approved.ok)
        assertEquals("P1", approved.state.activePointId)
        assertEquals(PlanPointStatus.IN_PROGRESS, approved.state.points[0].status)
        assertEquals(PlanPointStatus.PENDING, approved.state.points[1].status)

        // Jumping to P2 deliverable while active is P1 is blocked
        val jumpDeliverable = planManager.guardToolExecution(pid, "write_file", "src/stage_2.js")
        assertTrue(jumpDeliverable.isFailure)
        assertTrue(jumpDeliverable.exceptionOrNull()?.message?.contains("P1") == true)

        // Explicit target P3 blocked
        val jumpPoint = planManager.guardToolExecution(pid, "write_file", "src/stage_1.js", explicitTargetPointId = "P3")
        assertTrue(jumpPoint.isFailure)

        // Trying to mark P2 DONE while P1 isn't done fails PS11
        val skipAhead = planManager.updatePlanPoint(pid, "P2", requestedStatus = PlanPointStatus.DONE, evidence = "fake")
        assertFalse(skipAhead.ok)
        assertTrue(skipAhead.message.contains("PS11"))
    }

    @Test
    fun `PS10 verifies distinct VERIFYING state and blocks DONE without passing check`() = runBlocking {
        val pid = newProject("u5_ps10")
        vfs.ensureProjectWorkspace(pid, "Verify Gate")
        planManager.createPlan(pid, samplePoints(4), "Verify Plan", substantivePlanMd, isPlanMode = false)

        val failNoEvidence = planManager.updatePlanPoint(pid, "P1", requestedStatus = PlanPointStatus.DONE)
        assertFalse(failNoEvidence.ok)
        assertEquals(PlanPointStatus.IN_PROGRESS, failNoEvidence.state.points[0].status)

        var sawVerifyingStatus = false
        val passWithCheck = planManager.updatePlanPoint(
            projectId = pid,
            pointId = "P1",
            requestedStatus = PlanPointStatus.DONE,
            verificationCheck = { pt ->
                sawVerifyingStatus = planManager.getCachedState(pid)?.points?.first { it.id == pt.id }?.status == PlanPointStatus.VERIFYING
                true to "aio check passed for ${pt.id}"
            }
        )
        assertTrue(passWithCheck.ok)
        assertTrue("Expected P1 to enter VERIFYING [~] before DONE", sawVerifyingStatus)
        assertEquals(PlanPointStatus.DONE, passWithCheck.state.points[0].status)
        // PS14: P2 automatically starts
        assertEquals(PlanPointStatus.IN_PROGRESS, passWithCheck.state.points[1].status)
        assertEquals("P2", passWithCheck.state.activePointId)
    }

    @Test
    fun `PS13 three consecutive failures auto-block point with Retry and Skip recovery`() = runBlocking {
        val pid = newProject("u5_ps13")
        vfs.ensureProjectWorkspace(pid, "Block Recovery")
        planManager.createPlan(pid, samplePoints(4), "Retry Plan", substantivePlanMd, isPlanMode = false)

        repeat(2) {
            val st = planManager.recordToolOutcome(pid, "write_file", "Write P1", "syntax error", ok = false, syntaxOk = false)
            assertEquals(PlanPointStatus.IN_PROGRESS, st.points[0].status)
        }
        val thirdFail = planManager.recordToolOutcome(pid, "write_file", "Write P1", "syntax error 3", ok = false, syntaxOk = false)
        assertEquals(PlanPointStatus.BLOCKED, thirdFail.points[0].status)
        assertEquals(3, thirdFail.points[0].retryCount)

        // Work mutations are gated while blocked
        assertTrue(planManager.guardToolExecution(pid, "write_file", "src/stage_1.js").isFailure)

        // Retry resets to IN_PROGRESS
        val retried = planManager.retryBlockedPoint(pid, "P1")
        assertEquals(PlanPointStatus.IN_PROGRESS, retried.points[0].status)
        assertEquals(0, retried.points[0].retryCount)

        // Skip advances P1 -> [-] and opens P2 -> [/]
        val skipped = planManager.skipBlockedPoint(pid, "P1", "Deferred for later")
        assertTrue(skipped.ok)
        assertEquals(PlanPointStatus.SKIPPED, skipped.state.points[0].status)
        assertEquals(PlanPointStatus.IN_PROGRESS, skipped.state.points[1].status)
    }

    @Test
    fun `PS12 owner edit emits notice and revert restores prior snapshot`() = runBlocking {
        val pid = newProject("u5_ps12")
        vfs.ensureProjectWorkspace(pid, "Owner Edit")
        planManager.createPlan(pid, samplePoints(4), "Edit Plan", substantivePlanMd, isPlanMode = false)

        val edited = planManager.handleOwnerEditPoint(pid, "P2", "Custom P2 Step", "npm test")
        assertEquals("Custom P2 Step", edited.points[1].title)
        assertTrue(edited.points[1].ownerEdited)
        assertNotNull(edited.revertSnapshotPoints)

        // First recitation includes notice and consumes it
        val tailWithNotice = planManager.buildTailRecitation(pid, consumeOwnerNotice = true)
        assertTrue(tailWithNotice.contains("Owner edited P2"))
        val tailAfterConsume = planManager.buildTailRecitation(pid, consumeOwnerNotice = true)
        assertFalse(tailAfterConsume.contains("Owner edited P2"))

        // 1-tap Revert restores original title
        val reverted = planManager.revertLastPlanChange(pid)
        assertTrue(reverted.ok)
        assertEquals("Implement stage 2", reverted.state.points[1].title)
    }

    @Test
    fun `PS4 and PS15 keep bookkeeping below 10 percent and inject tail recitation cleanly across reload`() = runBlocking {
        val pid = newProject("u5_ps15")
        vfs.ensureProjectWorkspace(pid, "Budget Test")
        planManager.createPlan(pid, samplePoints(4), "Budget Plan", substantivePlanMd, isPlanMode = false)

        for (i in 1..60) {
            planManager.recordToolOutcome(pid, "write_file", "Patch $i", "Patched file $i", ok = true)
        }
        val state = planManager.getCachedState(pid)!!
        assertTrue("Bookkeeping share ${state.bookkeepingSharePercent}% must stay under 10%", state.bookkeepingSharePercent < 10)

        // Clear memory to force disk rehydration from docs/ROADMAP.md & .aio/work/P1.md
        planManager.clearActiveInMemory()
        val rehydrated = planManager.loadOrRehydrate(pid)
        assertEquals("P1", rehydrated.activePointId)
        assertEquals(PlanPointStatus.IN_PROGRESS, rehydrated.points[0].status)
        assertTrue(File(vfs.projectDir(pid), ".aio/work/P1.md").exists())

        val tail = planManager.buildTailRecitation(pid)
        assertTrue(tail.contains("PLAN GOAL & STATE"))
        assertTrue(tail.contains("P1"))
    }

    @Test
    fun `aio_plan extraction and stripping cleanly removes plan XML and tool call leakage`() {
        val raw = """
            <aio_plan title="Dusk Notes App">
            # Architecture Plan
            - P1 Setup domain & storage
            - P2 Build Compose screen
            </aio_plan>
            ```tool_call
            {"tool":"plan_create","args":{"title":"Dusk Notes App"}}
            ```
            Ready to review.
        """.trimIndent()

        val extracted = com.example.ai.PromptInjectionBuilder.extractAioPlanBlock(raw)
        assertNotNull(extracted)
        assertEquals("Dusk Notes App", extracted?.first)
        assertTrue(extracted?.second?.contains("Architecture Plan") == true)

        val cleanedProposal = com.example.ai.PromptInjectionBuilder.stripPlanBlocks(
            com.example.engine.AioToolRegistry.stripAllToolAndDraftMarkup(raw)
        ).trim()
        assertFalse(cleanedProposal.contains("<aio_plan"))
        assertFalse(cleanedProposal.contains("</aio_plan>"))
        assertFalse(cleanedProposal.contains("tool_call"))
        assertTrue(cleanedProposal.contains("Ready to review."))
    }
}
