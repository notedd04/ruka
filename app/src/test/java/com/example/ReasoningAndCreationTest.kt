package com.example

import com.example.ai.CatalogModel
import com.example.ai.ConversationContextCompactor
import com.example.ai.ModelCapability
import com.example.ai.ProviderId
import com.example.engine.AioCreationCatalog
import com.example.engine.ArkEngineBuilder
import com.example.engine.CreationLibraryHelper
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

    @Test
    fun `aio script detects case-insensitive directives single quotes and enveloped aio blocks`() {
        val mixedCase = """
            @Kind music
            @Title Pocket Beat
            <ui><button id='play'>Play</button></ui>
            <logic>document.getElementById('play').onclick = () => {};</logic>
            <native lang='kotlin' file='Beat.kt'>class Beat</native>
        """.trimIndent()
        assertTrue(com.example.engine.AioFormat.isAioSource(mixedCase))
        val compiled = com.example.engine.AioFormat.compile(mixedCase)
        assertEquals("Pocket Beat", compiled.title)
        assertEquals("music", compiled.kind)
        assertEquals("Beat.kt", compiled.natives.first().fileName)

        val enveloped = "title: Fallback\n---\n$mixedCase"
        val project = ArkEngineBuilder.buildHtmlBundle("auto", "", "", enveloped)
        assertEquals("Pocket Beat", project.title)
        assertEquals(com.example.engine.ArkCategory.MUSIC_PLAYER, project.category)
        assertTrue(project.htmlContent.contains("<button id='play'>"))
    }

    @Test
    fun `clean aio and html creations omit legacy ark sdk while sdk imports still receive it`() {
        val cleanHtml = "<!DOCTYPE html><html><head><title>Synth</title></head><body><button id=\"go\">Go</button><script>document.getElementById('go').onclick = () => {};</script></body></html>"
        val cleanProject = ArkEngineBuilder.buildHtmlBundle("app", "Synth", "", cleanHtml)
        assertTrue(cleanProject.htmlContent.contains("__aioDispatchKey"))
        assertFalse(cleanProject.htmlContent.contains("'@aio/world'"))
        assertEquals(null, cleanProject.repairPrompt)

        val sdkTs = "import { createStage } from '@aio/game';\nconst stage = createStage('gameCanvas');"
        val sdkProject = ArkEngineBuilder.buildHtmlBundle("game", "Legacy Demo", "", sdkTs, langHint = "ts")
        assertTrue(sdkProject.htmlContent.contains("'@aio/game'"))
    }

    @Test
    fun `html fragment containing prose words type or interface is not hijacked into typescript bundler`() {
        val fragment = "<main id=\"app\"><h1>Design Guide</h1><p>This interface guide covers type scale and spacing.</p></main>"
        val project = ArkEngineBuilder.buildHtmlBundle("document", "Guide", "", fragment)
        assertTrue(project.htmlContent.contains("<h1>Design Guide</h1>"))
        assertFalse(project.htmlContent.contains("window.ctx = window.canvas.getContext('2d')"))
        assertTrue(project.htmlContent.contains("overflow-y: auto"))
    }

    @Test
    fun `raw html with truncated script gets a lint repair prompt and scrollable canvas pages keep scrolling`() {
        val brokenHtml = """
            <!DOCTYPE html>
            <html><head><title>Broken</title></head>
            <body><div id="app"></div><script>function start() { if (true) { document.getElementById('missing').textContent = 'x';</script></body></html>
        """.trimIndent()
        val brokenProject = ArkEngineBuilder.buildHtmlBundle("app", "Broken", "", brokenHtml)
        val repair = brokenProject.repairPrompt
        assertNotNull(repair)
        assertTrue(repair!!.contains("COMPLETE corrected creation"))
        assertTrue(repair.contains("cut off"))

        val scrollableDashboard = """
            <!DOCTYPE html>
            <html><head><title>Dash</title></head>
            <body><section><canvas id="chart"></canvas></section><section><p>Details</p></section></body></html>
        """.trimIndent()
        val dashProject = ArkEngineBuilder.buildHtmlBundle("game", "Dash", "", scrollableDashboard)
        assertFalse(dashProject.htmlContent.contains("html, body { touch-action: none;"))
    }

    @Test
    fun `extractCreationsFromMarkdown handles closed aio, closed html, and truncated unclosed fences`() {
        val md = """
            Here is your playable game:
            ```aio
            @kind game
            @title Orbit Hop
            <ui><canvas id="gameCanvas"></canvas></ui>
            <logic>const c = document.getElementById('gameCanvas');</logic>
            ```

            And a micro-app:
            ```html
            <!DOCTYPE html>
            <html><head><title>Quick Timer</title></head><body><button id="go">Start</button></body></html>
            ```

            And a cut-off reply:
            ```html
            <!DOCTYPE html>
            <html><head><title>Half Built</title></head><body><canvas id="c"></canvas><script>function loop() {
        """.trimIndent()

        val extracted = CreationLibraryHelper.extractCreationsFromMarkdown(md)
        assertEquals(3, extracted.size)
        assertEquals("Orbit Hop", extracted[0].project.title)
        assertTrue(extracted[0].isAioScript)
        assertFalse(extracted[0].isTruncatedFence)

        assertEquals("Quick Timer", extracted[1].project.title)
        assertFalse(extracted[1].isAioScript)
        assertFalse(extracted[1].isTruncatedFence)

        assertEquals("Half Built", extracted[2].project.title)
        assertTrue(extracted[2].isTruncatedFence)
        assertTrue(CreationLibraryHelper.errorCount(extracted[2]) >= 1)
    }

    @Test
    fun `replaceCreationFence swaps only target fence while preserving surrounding prose`() {
        val originalMd = """
            Intro line before card.
            ```html
            <!DOCTYPE html>
            <html><head><title>Broken</title></head><body><script>function f() {</script></body></html>
            ```
            Outro line after card.
        """.trimIndent()

        val fixedMd = """
            ```html
            <!DOCTYPE html>
            <html><head><title>Fixed</title></head><body><button id="ok">OK</button><script>function f() { return 1; }</script></body></html>
            ```
        """.trimIndent()

        val original = CreationLibraryHelper.extractCreationsFromMarkdown(originalMd).single()
        val replacement = CreationLibraryHelper.extractCreationsFromMarkdown(fixedMd).single()
        val swapped = CreationLibraryHelper.replaceCreationFence(originalMd, original, replacement)

        assertTrue(swapped.startsWith("Intro line before card."))
        assertTrue(swapped.endsWith("Outro line after card."))
        assertTrue(swapped.contains("<title>Fixed</title>"))
        assertFalse(swapped.contains("<title>Broken</title>"))
    }

    @Test
    fun `stripNestedFence unwraps accidental triple backticks cleanly`() {
        val nested = "```html\n<!DOCTYPE html><html><body>Hi</body></html>\n```"
        assertEquals("<!DOCTYPE html><html><body>Hi</body></html>", CreationLibraryHelper.stripNestedFence(nested))
        val plain = "<!DOCTYPE html><html><body>Plain</body></html>"
        assertEquals(plain, CreationLibraryHelper.stripNestedFence(plain))
    }

    @Test
    fun `recommendedMaxOutputTokens allocates 16k for standard or free and 32k for reasoning models`() {
        val standard = CatalogModel(
            id = "gemini-flash",
            providerId = ProviderId.GEMINI,
            displayName = "Gemini Flash",
            description = "Fast",
            contextLength = 128_000,
            promptPricePerMillion = 0.0,
            completionPricePerMillion = 0.0,
            isFree = true,
            capabilities = setOf(ModelCapability.CODING)
        )
        val reasoning = standard.copy(
            id = "gemini-argon",
            displayName = "Gemini Argon",
            capabilities = setOf(ModelCapability.CODING, ModelCapability.REASONING)
        )
        assertEquals(16_384, ConversationContextCompactor.recommendedMaxOutputTokens(standard, 2_000))
        assertEquals(32_768, ConversationContextCompactor.recommendedMaxOutputTokens(reasoning, 2_000))
        // Still clamps when context window is nearly full
        val tiny = standard.copy(contextLength = 4_096)
        assertEquals(1_840, ConversationContextCompactor.recommendedMaxOutputTokens(tiny, 2_000))
    }

    @Test
    fun `VoiceSpeechChunker streams sentences around split aio-action fences without dropping tail`() {
        val chunker = com.example.engine.VoiceSpeechChunker()
        val emitted = mutableListOf<String>()
        val deltas = listOf(
            "Turning on your ",
            "flashlight now. ",
            "``",
            "`aio-action\n{\"type\":\"flashlight\",\"state\":\"on\"}\n``",
            "`\nAll set, ",
            "let me know if you need anything else."
        )
        deltas.forEach { emitted.addAll(chunker.append(it)) }
        emitted.addAll(chunker.flush())

        assertTrue(emitted.size >= 2)
        assertTrue(emitted.first().contains("Turning on your flashlight now"))
        assertTrue(emitted.last().contains("anything else"))
        assertTrue(emitted.none { it.contains("aio-action") || it.contains("\"flashlight\"") })
    }

    @Test
    fun `VoiceSpeechChunker splits long opening clause early for low first-audio latency`() {
        val chunker = com.example.engine.VoiceSpeechChunker()
        val firstBatch = chunker.append(
            "Sure thing, I checked your battery and storage levels right away, and everything looks completely healthy "
        )
        assertTrue("Expected an early clause chunk before sentence end", firstBatch.isNotEmpty())
        assertTrue(firstBatch.first().length < 75)
        val rest = chunker.flush()
        assertTrue(rest.isNotEmpty())
    }

    @Test
    fun `sanitizeLiveCaption hides both closed and in-flight open code fences`() {
        val inFlight = "Opening Wi-Fi settings now. ```aio-action\n{\"type\":\"open_settings\""
        assertEquals(
            "Opening Wi-Fi settings now.",
            com.example.engine.UniversalVoiceEngine.sanitizeLiveCaption(inFlight)
        )
    }

    @Test
    fun `ReasoningStatusParser enters VERIFYING on auto-fix and detects blank HTML creation fences`() {
        val htmlStream = "Here you go:\n```\n<!DOCTYPE html>\n<html><head><title>Synth Pad</title></head><body>"
        val building = ReasoningStatusParser.summarize(
            reasoningTrace = "**Designing oscillator**",
            streamingContent = htmlStream,
            isStreaming = true
        )
        assertEquals(ActivityKind.BUILDING, building.kind)
        assertEquals("Building Synth Pad", building.statusLabel)

        val verifying = ReasoningStatusParser.summarize(
            reasoningTrace = "**Designing oscillator**\n\n**Auto-fixing code issues**\nRepairing 1 issue.",
            streamingContent = "$htmlStream</body></html>\n```",
            isStreaming = true
        )
        assertEquals(ActivityKind.VERIFYING, verifying.kind)
        assertEquals("Verifying Synth Pad", verifying.statusLabel)
    }

    @Test
    fun `extractActionBlocks supports action and json fences for known actions while ignoring unrelated JSON`() {
        val jsonActionMd = """
            ```json
            {"type":"flashlight","state":"on"}
            ```
        """.trimIndent()
        val extracted = com.example.engine.DeviceActionHelper.extractActionBlocks(jsonActionMd)
        assertEquals(1, extracted.size)
        assertTrue(extracted.single().contains("\"flashlight\""))

        val unrelatedMd = """
            ```json
            {"name":"demo","type":"module"}
            ```
        """.trimIndent()
        assertTrue(com.example.engine.DeviceActionHelper.extractActionBlocks(unrelatedMd).isEmpty())
    }

    @Test
    fun `AioFormat supports orientation directive and injects full-height 100dvh CSS for games`() {
        val src = """
            @kind game
            @title Super Plumber
            @orientation landscape
            <ui><div id="wrap"><canvas id="game"></canvas></div></ui>
            <logic>const c = document.getElementById('game');</logic>
        """.trimIndent()
        val compiled = com.example.engine.AioFormat.compile(src)
        assertEquals("landscape", compiled.orientation)
        assertTrue(compiled.html.contains("""<meta name="aio-orientation" content="landscape">"""))
        assertTrue(compiled.html.contains("html{margin:0;width:100%;height:100%;overflow-x:hidden}"))
        assertTrue(compiled.html.contains("var(--aio-vh,100dvh);max-height:var(--aio-vh,100dvh);overflow:hidden"))
    }

    @Test
    fun `ArkEngine injects stage full-viewport CSS for games, responsive CSS for apps, and layout auto-heal`() {
        val marioHtml = """
            <!DOCTYPE html>
            <html><head><title>Mario</title></head>
            <body><div style="height:100%"><canvas id="game"></canvas></div><script>requestAnimationFrame(()=>{});</script></body></html>
        """.trimIndent()
        val gameOut = ArkEngineBuilder.buildHtmlBundle("game", "Mario", "", marioHtml).htmlContent
        assertTrue(gameOut.contains("""data-aio-runtime="stage""""))
        assertTrue(gameOut.contains("height: var(--aio-vh, 100dvh) !important;"))
        assertTrue(gameOut.contains("window.__aioHealLayout = healLayout"))

        val beatsHtml = """
            <!DOCTYPE html>
            <html><head><title>Typewriter Beats</title></head>
            <body><main><section><button>Play</button></section><section><div>Steps</div></section></main></body></html>
        """.trimIndent()
        val appOut = ArkEngineBuilder.buildHtmlBundle("app", "Typewriter Beats", "", beatsHtml).htmlContent
        assertTrue(appOut.contains("""data-aio-runtime="responsive""""))
        assertFalse(appOut.contains("""data-aio-runtime="stage""""))
        assertTrue(appOut.contains("overflow-x: hidden"))
        assertTrue(appOut.contains("window.__aioHealLayout = healLayout"))
    }

    @Test
    fun `creationPrompt embeds real device viewport metrics and native window AIO contract`() {
        val prompt = com.example.engine.AioCreationCatalog.creationPrompt("360x780 CSS px portrait (780x360 landscape), DPR 3.00")
        assertTrue(prompt.contains("360x780 CSS px portrait"))
        assertTrue(prompt.contains("window.AIO"))
        assertTrue(prompt.contains("@orientation landscape"))
        assertTrue(prompt.contains("minmax(0, 1fr)"))
    }
}
