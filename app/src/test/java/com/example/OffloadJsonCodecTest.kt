package com.example

import com.example.engine.OffloadJsonCodec
import com.example.engine.OffloadPhase
import com.example.engine.OffloadRunnerMode
import com.example.engine.OffloadedTaskState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class OffloadJsonCodecTest {

    @Test
    fun `parseRemoteStateJson merges delta seq, runnerMode, steps, activity, and verification`() {
        val initial = OffloadedTaskState(
            taskId = "task_abc",
            conversationId = "conv_1",
            messageId = "msg_1",
            title = "Orbital Physics Lab",
            prompt = "Build Three.js orbital mechanics sandbox",
            targetType = "3d",
            repoFullName = "user/aio-workspace",
            seq = 1L
        )

        val remoteJson = """
            {
              "seq": 6,
              "phase": "VERIFIED",
              "runnerMode": "CODESPACE_DAEMON",
              "reasoningSummary": "Built 3D orbital sandbox and verified zero console errors in Playwright.",
              "steps": [
                {"id":"plan","title":"Design physics architecture","status":"done"},
                {"id":"verify","title":"Playwright headless verification","status":"done"}
              ],
              "activity": [
                {"seq":4,"ts":"2026-12-11T10:00:00Z","kind":"build","summary":"Generated scene & shader passes"},
                {"seq":5,"ts":"2026-12-11T10:00:12Z","kind":"verify","summary":"Captured 3 screenshots with non-blank WebGL canvas"}
              ],
              "screenshots": [
                "tasks/task_abc/screenshots/01-boot.png",
                "tasks/task_abc/screenshots/02-orbit.png"
              ],
              "verification": {
                "passed": true,
                "syntaxOk": true,
                "consoleErrors": [],
                "overlapIssues": [],
                "nonBlankCanvas": true,
                "summary": "All Playwright smoke & HUD overlap checks passed"
              },
              "artifactPath": "tasks/task_abc/artifacts/index.html",
              "workflowRunUrl": "https://github.com/user/aio-workspace/actions/runs/991"
            }
        """.trimIndent()

        val updated = OffloadJsonCodec.parseRemoteStateJson(
            rawJson = remoteJson,
            existing = initial,
            newEtag = "\"etag-v6\""
        )

        assertEquals(6L, updated.seq)
        assertEquals(OffloadPhase.VERIFIED, updated.phase)
        assertEquals(OffloadRunnerMode.CODESPACE_DAEMON, updated.runnerMode)
        assertEquals("\"etag-v6\"", updated.lastEtag)
        assertEquals(2, updated.steps.size)
        assertEquals("done", updated.steps[1].status)
        assertEquals(2, updated.activity.size)
        assertEquals(2, updated.screenshotPaths.size)
        assertTrue(updated.verification.passed)
        assertTrue(updated.verification.nonBlankCanvas)
        assertEquals("tasks/task_abc/artifacts/index.html", updated.artifactRepoPath)
        assertEquals("https://github.com/user/aio-workspace/actions/runs/991", updated.workflowRunUrl)
    }
}
