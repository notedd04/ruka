package com.example

import com.example.engine.AgentEvent
import com.example.engine.AgentEventCoordinator
import com.example.engine.AtomicDiskWriter
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class Step5PersistenceAndEventsTest {

    @get:Rule
    val tempDir = TemporaryFolder()

    @Test
    fun `atomic disk writer persists content cleanly without leaving temp files`() {
        val target = tempDir.newFolder("proj").resolve("docs/PLAN.md")
        val content = "# Verified Plan\nReal atomic content on disk."
        val res = AtomicDiskWriter.writeTextAtomically(target, content)
        assertTrue(res.isSuccess)
        assertTrue(target.exists())
        assertEquals(content, target.readText())
        val leftovers = target.parentFile?.listFiles()?.filter { it.name.endsWith(".tmp") }.orEmpty()
        assertTrue("Temp files must be cleaned up after atomic rename", leftovers.isEmpty())
    }

    @Test
    fun `agent event coordinator emits typed StepProgress and CheckResult events`() = runBlocking {
        val coordinator = AgentEventCoordinator(dao = null)
        val collected = mutableListOf<AgentEvent>()
        val job = launch(start = CoroutineStart.UNDISPATCHED) {
            collected += coordinator.events.first()
        }
        coordinator.emit(
            AgentEvent.CheckResult(
                runId = "run_1",
                projectId = "proj_1",
                conversationId = "conv_1",
                checkName = "cat docs/PLAN.md",
                passed = false,
                exitCode = 1,
                detail = "NOT_FOUND"
            )
        )
        job.join()
        assertEquals(1, collected.size)
        val evt = collected.first() as AgentEvent.CheckResult
        assertEquals(1, evt.exitCode)
        assertEquals("NOT_FOUND", evt.detail)
    }
}
