package com.example

import com.example.engine.AioCreationCatalog
import com.example.engine.ArkEngineBuilder
import com.example.ui.components.ActivityKind
import com.example.ui.components.CreationThumbnailStore
import com.example.ui.components.ReasoningStatusParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReasoningAndCreationTest {

    @Test
    fun `extracts bold markdown and status headings in order without duplicates`() {
        val trace = """
            **Planning layout**
            Thinking through responsive grid for compact phones.

            ### Wiring physics loop
            Using fixed timestep with clamp.

            [status: Adding Web Audio synth]
            Procedural click and bounce tones.

            **Planning layout**
            Double checking safe area insets.
        """.trimIndent()

        val headings = ReasoningStatusParser.extractHeadings(trace)
        assertEquals(
            listOf("Planning layout", "Wiring physics loop", "Adding Web Audio synth"),
            headings
        )
    }

    @Test
    fun `streaming summary switches from thinking to building to finishing without reverting to thinking`() {
        val trace = "**Designing level**\nDrafting obstacles.\n**Balancing difficulty**\nTuning speed."

        val thinkingState = ReasoningStatusParser.summarize(
            reasoningTrace = trace,
            streamingContent = "",
            isStreaming = true
        )
        assertEquals(ActivityKind.THINKING, thinkingState.kind)
        assertEquals("Balancing difficulty", thinkingState.statusLabel)
        assertTrue(thinkingState.hasExpandableTrace)

        val openFence = """
            Here is your game:
            ```aio-ark
            title: Star Drift
            kind: game
            ---
            <!DOCTYPE html><html><body><canvas id="c"></canvas>
        """.trimIndent()
        val buildingState = ReasoningStatusParser.summarize(
            reasoningTrace = trace,
            streamingContent = openFence,
            isStreaming = true
        )
        assertEquals(ActivityKind.BUILDING, buildingState.kind)
        assertEquals("Building Star Drift", buildingState.statusLabel)

        val closedFenceTail = openFence + "\n</body></html>\n```\nTap Play to jump in!"
        val finishingState = ReasoningStatusParser.summarize(
            reasoningTrace = trace,
            streamingContent = closedFenceTail,
            isStreaming = true
        )
        assertEquals(ActivityKind.RESPONDING, finishingState.kind)
        assertEquals("Finishing Star Drift", finishingState.statusLabel)

        val completedState = ReasoningStatusParser.summarize(
            reasoningTrace = trace,
            streamingContent = closedFenceTail,
            isStreaming = false
        )
        assertEquals(ActivityKind.DONE, completedState.kind)
        assertEquals("Balancing difficulty · 2 steps", completedState.statusLabel)
    }

    @Test
    fun `blank reasoning trace is not expandable when finished`() {
        val done = ReasoningStatusParser.summarize(reasoningTrace = "", isStreaming = false)
        assertFalse(done.hasExpandableTrace)
    }

    @Test
    fun `parseEnvelope recovers html from strict json and loosely escaped json`() {
        val strict = """{"kind":"game","title":"Neon Dash","code":"<!DOCTYPE html><html><body><canvas></canvas></body></html>"}"""
        val env1 = AioCreationCatalog.parseEnvelope(strict)
        assertNotNull(env1)
        assertEquals("Neon Dash", env1!!.title)
        assertTrue(env1.code.startsWith("<!DOCTYPE html>"))

        // Unescaped newline inside JSON string (common LLM mistake)
        val loose = "{\n\"title\": \"Solar Beat\",\n\"code\": \"<!DOCTYPE html>\n<html><body><div id=\"app\">Hi</div></body></html>\"\n}"
        val env2 = AioCreationCatalog.parseEnvelope(loose)
        assertNotNull(env2)
        assertEquals("Solar Beat", env2!!.title)
        assertTrue(env2.code.contains("<div id=\"app\">Hi</div>"))
    }

    @Test
    fun `ensurePlayableHtml injects viewport-fit cover and unwraps json envelope once`() {
        val wrapped = """{"title":"Mini Synth","code":"<!DOCTYPE html><html><head></head><body><button>Play</button></body></html>"}"""
        val playable = ArkEngineBuilder.ensurePlayableHtml(wrapped)
        assertTrue(playable.contains("viewport-fit=cover"))
        assertTrue(playable.contains("__aioDispatchKey"))
        assertTrue(playable.contains("<button>Play</button>"))
        assertFalse(playable.trim().startsWith("{"))
    }

    @Test
    fun `thumbnail content hash is deterministic 16 hex chars`() {
        val h1 = CreationThumbnailStore.contentHash("<html><body>Hello</body></html>")
        val h2 = CreationThumbnailStore.contentHash("<html><body>Hello</body></html>")
        assertEquals(16, h1.length)
        assertEquals(h1, h2)
        assertTrue(h1.all { it in '0'..'9' || it in 'a'..'f' })
    }
}
