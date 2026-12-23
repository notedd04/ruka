package com.example

import com.example.ai.StructuredToolCall
import com.example.engine.AioToolRegistry
import com.example.engine.ToolCategory
import com.example.engine.ToolEnvironmentCapabilities
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AioToolAndSanitizerTest {

    @Test
    fun `extractAllToolInvocations parses XML tool_call, invoke, offload_codespace, native tool_calls, and legacy fences`() {
        val mixed = """
            Checking sources and preparing cloud offload.
            <tool_call name="web_search">{"query":"Playwright canvas test"}</tool_call>
            <invoke name="github_read_file"><parameter name="repo">octo/aio-workspace</parameter><parameter name="path">README.md</parameter></invoke>
            <offload_codespace title="3D Drone Sim" target="3d">Build Three.js drone sim with HUD safe-area</offload_codespace>
            ```aio-action
            {"type":"gmail_draft","to":"dev@example.com","subject":"Status","body":"Ready"}
            ```
        """.trimIndent()

        val nativeCalls = listOf(
            StructuredToolCall(id = "call_1", name = "device_diagnostics", argumentsJson = "{}")
        )

        val parsed = AioToolRegistry.extractAllToolInvocations(mixed, nativeCalls)
        assertEquals(5, parsed.size)
        assertEquals("device_diagnostics", parsed[0].toolName)
        assertEquals(ToolCategory.READ, parsed[0].category)

        assertEquals("gmail_draft", parsed[1].toolName)
        assertEquals(ToolCategory.WRITE_OR_EXTERNAL, parsed[1].category)

        assertEquals("web_search", parsed[2].toolName)
        assertEquals(ToolCategory.READ, parsed[2].category)

        assertEquals("github_read_file", parsed[3].toolName)
        assertEquals(ToolCategory.READ, parsed[3].category)

        assertEquals("offload_codespace", parsed[4].toolName)
        assertEquals(ToolCategory.OFFLOAD, parsed[4].category)
        assertTrue(parsed[4].title.contains("3D Drone Sim"))
    }

    @Test
    fun `toOpenAiToolsJsonArray exposes offload_codespace only when codespaces connected`() {
        val withoutCodespaces = AioToolRegistry.toOpenAiToolsJsonArray(
            ToolEnvironmentCapabilities(
                isOnline = true,
                isGoogleSignedIn = false,
                hasWorkspaceConsent = false,
                hasCodespaces = false,
                hasRemoteBridge = false
            )
        ).toString()
        assertTrue(withoutCodespaces.contains("\"web_search\""))
        assertFalse(withoutCodespaces.contains("\"offload_codespace\""))

        val withCodespaces = AioToolRegistry.toOpenAiToolsJsonArray(
            ToolEnvironmentCapabilities(
                isOnline = true,
                isGoogleSignedIn = true,
                hasWorkspaceConsent = true,
                hasCodespaces = true,
                hasRemoteBridge = true,
                workspaceRepoFullName = "user/aio-workspace"
            )
        ).toString()
        assertTrue(withCodespaces.contains("\"offload_codespace\""))
        assertTrue(withCodespaces.contains("\"github_repo_tree\""))
    }

    @Test
    fun `StreamSanitizer strips leaked think tags, STAGE_DRAFT blocks, prompt leaks, and unclosed tool XML`() {
        val dirtyStream = """
            <think>Internal scratchpad reasoning</think>
            STAGED CREATION WORKFLOW:
            Inside EACH stage while reasoning:
            [[STAGE_DRAFT: Laying out]]
            DOM skeleton: header, canvas
            [[/STAGE_DRAFT]]
            Here is your working showcase.
            <offload_codespace title="Orbital Sim" target="3d">
            half-streamed spec without closing tag yet...
        """.trimIndent()

        val cleanDisplay = AioToolRegistry.StreamSanitizer.sanitizeForDisplay(dirtyStream)
        assertFalse(cleanDisplay.contains("<think>"))
        assertFalse(cleanDisplay.contains("Internal scratchpad"))
        assertFalse(cleanDisplay.contains("STAGE_DRAFT"))
        assertFalse(cleanDisplay.contains("DOM skeleton"))
        assertFalse(cleanDisplay.contains("STAGED CREATION WORKFLOW"))
        assertFalse(cleanDisplay.contains("<offload_codespace"))
        assertTrue(cleanDisplay.contains("Here is your working showcase."))

        val hint = AioToolRegistry.StreamSanitizer.detectStreamingActivityHint(dirtyStream)
        assertTrue(hint?.contains("cloud workspace", ignoreCase = true) == true)

        val leakedThinking = AioToolRegistry.StreamSanitizer.extractLeakedThinking(dirtyStream)
        assertTrue(leakedThinking.contains("Internal scratchpad reasoning"))
        assertTrue(leakedThinking.contains("Laying out"))
    }

    @Test
    fun `codespace lifecycle tools auto-execute while destructive delete stays confirmation-gated`() {
        val ensureCall = AioToolRegistry.parseInvocation("""{"type":"codespace_ensure","repo":"octo/aio-workspace"}""")
        val execCall = AioToolRegistry.parseInvocation("""{"type":"codespace_exec","task":"shell","payload":"ls -la"}""")
        val startAction = AioToolRegistry.parseInvocation("""{"type":"codespace_action","action":"start","name":"box-1"}""")
        val createAction = AioToolRegistry.parseInvocation("""{"type":"codespace_action","action":"create","repo":"octo/aio-workspace"}""")
        val deleteAction = AioToolRegistry.parseInvocation("""{"type":"codespace_action","action":"delete","name":"box-1"}""")

        assertEquals(ToolCategory.WRITE_OR_EXTERNAL, ensureCall?.category)
        assertTrue(ensureCall != null && AioToolRegistry.isAutonomousSandboxWrite(ensureCall))
        assertEquals(ToolCategory.WRITE_OR_EXTERNAL, execCall?.category)
        assertTrue(execCall != null && AioToolRegistry.isAutonomousSandboxWrite(execCall))
        assertEquals(ToolCategory.WRITE_OR_EXTERNAL, startAction?.category)
        assertTrue(startAction != null && AioToolRegistry.isAutonomousSandboxWrite(startAction))
        assertEquals(ToolCategory.WRITE_OR_EXTERNAL, createAction?.category)
        assertTrue(createAction != null && AioToolRegistry.isAutonomousSandboxWrite(createAction))
        assertEquals(ToolCategory.WRITE_OR_EXTERNAL, deleteAction?.category)
        assertFalse(deleteAction != null && AioToolRegistry.isAutonomousSandboxWrite(deleteAction))

        val toolsJson = AioToolRegistry.toOpenAiToolsJsonArray(
            ToolEnvironmentCapabilities(
                isOnline = true,
                isGoogleSignedIn = false,
                hasWorkspaceConsent = false,
                hasCodespaces = true,
                hasRemoteBridge = false,
                workspaceRepoFullName = "octo/aio-workspace"
            )
        ).toString()
        assertTrue(toolsJson.contains("\"codespace_ensure\""))
        assertTrue(toolsJson.contains("\"codespace_exec\""))
        assertTrue(toolsJson.contains("\"codespace_inspect\""))
        assertTrue(toolsJson.contains("\"codespace_stop\""))
        assertTrue(toolsJson.contains("\"codespace_export\""))
    }
}
