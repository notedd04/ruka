package com.example

import com.example.ai.CatalogModel
import com.example.ai.ConversationContextCompactor
import com.example.ai.ModelCapability
import com.example.ai.ProviderId
import com.example.engine.AioCreationCatalog
import com.example.engine.LegacyHtmlNormalizer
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
        val playable = LegacyHtmlNormalizer.ensurePlayableHtml(wrapped)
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
        val project = LegacyHtmlNormalizer.buildLegacyBundle("auto", "", "", enveloped)
        assertEquals("Pocket Beat", project.title)
        assertEquals(com.example.engine.CreationCategory.MUSIC_PLAYER, project.category)
        assertTrue(project.htmlContent.contains("<button id='play'>"))
    }

    @Test
    fun `clean aio and html creations omit legacy ark sdk while sdk imports still receive it`() {
        val cleanHtml = "<!DOCTYPE html><html><head><title>Synth</title></head><body><button id=\"go\">Go</button><script>document.getElementById('go').onclick = () => {};</script></body></html>"
        val cleanProject = LegacyHtmlNormalizer.buildLegacyBundle("app", "Synth", "", cleanHtml)
        assertTrue(cleanProject.htmlContent.contains("__aioDispatchKey"))
        assertFalse(cleanProject.htmlContent.contains("'@aio/world'"))
        assertEquals(null, cleanProject.repairPrompt)

        val sdkTs = "import { createStage } from '@aio/game';\nconst stage = createStage('gameCanvas');"
        val sdkProject = LegacyHtmlNormalizer.buildLegacyBundle("game", "Legacy Demo", "", sdkTs, langHint = "ts")
        assertTrue(sdkProject.htmlContent.contains("'@aio/game'"))
    }

    @Test
    fun `html fragment containing prose words type or interface is not hijacked into typescript bundler`() {
        val fragment = "<main id=\"app\"><h1>Design Guide</h1><p>This interface guide covers type scale and spacing.</p></main>"
        val project = LegacyHtmlNormalizer.buildLegacyBundle("document", "Guide", "", fragment)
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
        val brokenProject = LegacyHtmlNormalizer.buildLegacyBundle("app", "Broken", "", brokenHtml)
        val repair = brokenProject.repairPrompt
        assertNotNull(repair)
        assertTrue(repair!!.contains("COMPLETE corrected creation"))
        assertTrue(repair.contains("cut off"))

        val scrollableDashboard = """
            <!DOCTYPE html>
            <html><head><title>Dash</title></head>
            <body><section><canvas id="chart"></canvas></section><section><p>Details</p></section></body></html>
        """.trimIndent()
        val dashProject = LegacyHtmlNormalizer.buildLegacyBundle("game", "Dash", "", scrollableDashboard)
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
        val gameOut = LegacyHtmlNormalizer.buildLegacyBundle("game", "Mario", "", marioHtml).htmlContent
        assertTrue(gameOut.contains("""data-aio-runtime="stage""""))
        assertTrue(gameOut.contains("height: var(--aio-vh, 100dvh) !important;"))
        assertTrue(gameOut.contains("window.__aioHealLayout = healLayout"))

        val beatsHtml = """
            <!DOCTYPE html>
            <html><head><title>Typewriter Beats</title></head>
            <body><main><section><button>Play</button></section><section><div>Steps</div></section></main></body></html>
        """.trimIndent()
        val appOut = LegacyHtmlNormalizer.buildLegacyBundle("app", "Typewriter Beats", "", beatsHtml).htmlContent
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

    @Test
    fun `ProgressiveContextReader distinguishes low-context Pollinations DeepSeek from 1M Gemini and splits sections cleanly`() {
        val deepseek = CatalogModel(
            id = "deepseek/deepseek-r1:free",
            providerId = ProviderId.OPENROUTER,
            displayName = "DeepSeek R1 Free",
            description = "Reasoning",
            contextLength = 12_000,
            promptPricePerMillion = 0.0,
            completionPricePerMillion = 0.0,
            isFree = true,
            capabilities = setOf(ModelCapability.REASONING, ModelCapability.CODING)
        )
        val gemini = deepseek.copy(
            id = "gemini-3.8-flash",
            providerId = ProviderId.GEMINI,
            displayName = "Gemini 3.8 Flash",
            contextLength = 1_000_000
        )

        assertTrue(com.example.ai.ProgressiveContextReader.isLowContextModel(deepseek))
        assertFalse(com.example.ai.ProgressiveContextReader.isLowContextModel(gemini))
        assertTrue(com.example.ai.ProgressiveContextReader.shouldUseProgressiveReading(deepseek, 18_000))
        assertFalse(com.example.ai.ProgressiveContextReader.shouldUseProgressiveReading(gemini, 18_000))
        assertTrue(com.example.ai.ProgressiveContextReader.looksLikeContextOverflow("HTTP 413 maximum context length exceeded"))

        assertEquals(
            "pasted_code_1.aio",
            com.example.ai.ProgressiveContextReader.detectPasteFilename("@kind game\n@title X\n<ui></ui><logic></logic>", 1)
        )
        assertEquals(
            "pasted_code_2.html",
            com.example.ai.ProgressiveContextReader.detectPasteFilename("<!DOCTYPE html><html><body></body></html>", 2)
        )
        assertEquals(
            "pasted_code_3.kt",
            com.example.ai.ProgressiveContextReader.detectPasteFilename("package com.example\n@Composable fun App() {}", 3)
        )

        val largeCode = (1..160).joinToString("\n") { idx ->
            "function step$idx(x) { const v = x + $idx; return v * 2; }"
        }
        val sections = com.example.ai.ProgressiveContextReader.splitIntoLogicalSections(largeCode, "app.js", 2_200)
        assertTrue(sections.size >= 3)
        assertEquals(largeCode.lines().size, sections.sumOf { it.endLine - it.startLine + 1 })
    }

    @Test
    fun `CreationSourceTracker recovers full creation source for follow-ups in thread and saved library`() {
        val fullGameSource = """
            ```aio
            @kind game
            @title StarBlaster
            <ui><canvas id="game"></canvas></ui>
            <logic>const score = 0; function shoot() {}</logic>
            ```
        """.trimIndent()
        val history = listOf(
            com.example.ai.ChatTurn("user", "Build a space shooter game"),
            com.example.ai.ChatTurn("assistant", "Done!\n$fullGameSource")
        )

        val followUp = com.example.engine.CreationSourceTracker.resolveForFollowUp(
            latestUserPrompt = "add weapons and boss battles",
            history = history
        )
        assertNotNull(followUp)
        assertEquals("StarBlaster", followUp!!.title)
        assertTrue(followUp.rawSource.contains("function shoot()"))

        val brandNew = com.example.engine.CreationSourceTracker.resolveForFollowUp(
            latestUserPrompt = "create a brand new Tetris puzzle game",
            history = history
        )
        assertEquals(null, brandNew)

        val saved = listOf(
            com.example.data.local.DevFileEntity(
                id = "creation_abc123",
                workspaceId = "ws_default",
                path = "creations/starblaster_abc123.aio",
                language = "aio",
                content = "@kind game\n@title StarBlaster\n<ui><canvas id='c'></canvas></ui>\n<logic>let hp = 10;</logic>",
                updatedAtMillis = 1000L,
                isStarred = true
            )
        )
        val crossThread = com.example.engine.CreationSourceTracker.resolveForFollowUp(
            latestUserPrompt = "Update starblaster to add shields",
            history = emptyList(),
            savedDevFiles = saved
        )
        assertNotNull(crossThread)
        assertTrue(crossThread!!.rawSource.contains("let hp = 10"))
    }

    @Test
    fun `WallpaperThemeExtractor tonal scheme enforces readable contrast across light and dark modes`() {
        val darkScheme = com.example.ui.theme.WallpaperThemeExtractor.buildTonalColorScheme(
            primarySeedArgb = 0xFFFDE047.toInt(), // very bright yellow seed
            secondarySeedArgb = 0xFF38BDF8.toInt(),
            isDark = true
        )
        val lightScheme = com.example.ui.theme.WallpaperThemeExtractor.buildTonalColorScheme(
            primarySeedArgb = 0xFF0F172A.toInt(), // very dark slate seed
            secondarySeedArgb = 0xFF6366F1.toInt(),
            isDark = false
        )

        // Contrast ratio helper from WCAG 2.1
        fun luminance(c: androidx.compose.ui.graphics.Color): Float {
            fun ch(v: Float) = if (v <= 0.03928f) v / 12.92f else Math.pow(((v + 0.055) / 1.055), 2.4).toFloat()
            return 0.2126f * ch(c.red) + 0.7152f * ch(c.green) + 0.0722f * ch(c.blue)
        }
        fun contrast(a: androidx.compose.ui.graphics.Color, b: androidx.compose.ui.graphics.Color): Float {
            val l1 = luminance(a)
            val l2 = luminance(b)
            return (maxOf(l1, l2) + 0.05f) / (minOf(l1, l2) + 0.05f)
        }

        assertTrue(contrast(darkScheme.onSurface, darkScheme.surface) >= 7.0f)
        assertTrue(contrast(darkScheme.onPrimary, darkScheme.primary) >= 4.5f)
        assertTrue(contrast(lightScheme.onSurface, lightScheme.surface) >= 7.0f)
        assertTrue(contrast(lightScheme.onPrimary, lightScheme.primary) >= 4.5f)
    }

    @Test
    fun `CreationRetentionManager calculates retention cutoffs and supports manual mode`() {
        val now = 2_000_000_000_000L
        assertEquals(Long.MIN_VALUE, com.example.engine.CreationRetentionManager.cutoffMillisForDays(0, now))
        val fourteenDaysMs = 14L * 24L * 60L * 60L * 1000L
        assertEquals(now - fourteenDaysMs, com.example.engine.CreationRetentionManager.cutoffMillisForDays(14, now))
    }

    @Test
    fun `WebResearchClient blocks private SSRF urls and extracts agentic tool directives`() {
        assertFalse(com.example.engine.WebResearchClient.isSafePublicUrl("http://127.0.0.1:8080/admin"))
        assertFalse(com.example.engine.WebResearchClient.isSafePublicUrl("http://localhost/secret"))
        assertFalse(com.example.engine.WebResearchClient.isSafePublicUrl("http://192.168.1.1/router"))
        assertFalse(com.example.engine.WebResearchClient.isSafePublicUrl("http://169.254.169.254/latest/meta-data/"))
        assertFalse(com.example.engine.WebResearchClient.isSafePublicUrl("file:///etc/passwd"))

        val replyWithTools = "Let me check that for you. [[WEB_SEARCH: Android 8.1 WebView dvh fallback]] [[READ_URL: https://example.com/docs]]"
        val calls = com.example.engine.WebResearchClient.extractAgentToolCalls(replyWithTools)
        assertEquals(2, calls.size)
        assertTrue(calls[0] is com.example.engine.WebToolCall.Search)
        assertTrue(calls[1] is com.example.engine.WebToolCall.ReadUrl)
        assertEquals("Let me check that for you.", com.example.engine.WebResearchClient.stripAgentToolCalls(replyWithTools))
    }

    @Test
    fun `ArtifactClassifier covers all 12 studio categories plus GENERAL_AIO and EXTERNAL_UNCLASSIFIED fallbacks`() {
        assertEquals(14, com.example.ui.components.ArtifactCategory.entries.size)
        assertEquals(
            com.example.ui.components.ArtifactCategory.GAME,
            com.example.ui.components.ArtifactClassifier.classify(
                title = "Super Plumber Quest",
                rawKind = "game"
            ).category
        )
        assertEquals(
            com.example.ui.components.ArtifactCategory.MUSIC_AUDIO,
            com.example.ui.components.ArtifactClassifier.classify(
                title = "Typewriter Beats",
                rawKind = "music"
            ).category
        )
        assertEquals(
            com.example.ui.components.ArtifactCategory.WEBSITE,
            com.example.ui.components.ArtifactClassifier.classify(
                title = "Launch Landing Page",
                rawKind = "website"
            ).category
        )
        assertEquals(
            com.example.ui.components.ArtifactCategory.STUDY_MATERIAL,
            com.example.ui.components.ArtifactClassifier.classify(
                title = "Organic Chemistry Deck",
                partialSource = "<div class='flashcard'>Q1</div>"
            ).category
        )
        assertEquals(
            com.example.ui.components.ArtifactCategory.THREE_D_MODEL,
            com.example.ui.components.ArtifactClassifier.classify(
                title = "Voxel Sandbox",
                partialSource = "const gl = canvas.getContext('webgl'); // voxel terrain"
            ).category
        )
        assertEquals(
            com.example.ui.components.ArtifactCategory.COMIC,
            com.example.ui.components.ArtifactClassifier.classify(
                title = "Cyber Manga Chapter 1",
                arkCategory = com.example.engine.CreationCategory.GAME
            ).category
        )
        assertEquals(
            com.example.ui.components.ArtifactCategory.GENERAL_AIO,
            com.example.ui.components.ArtifactClassifier.classify(
                title = "Quick Note"
            ).category
        )
        assertEquals(
            com.example.ui.components.ArtifactCategory.EXTERNAL_UNCLASSIFIED,
            com.example.ui.components.ArtifactClassifier.classify(
                fileNameOrExt = "release.apk",
                mimeType = "application/vnd.android.package-archive"
            ).category
        )
        assertEquals(
            com.example.ui.components.ArtifactCategory.MUSIC_AUDIO,
            com.example.ui.components.ArtifactClassifier.classify(
                fileNameOrExt = "track.mp3",
                mimeType = "audio/mpeg"
            ).category
        )
    }

    @Test
    fun `ThumbnailRegistry provides distinct non-dot-matrix specs and subtle shine config`() {
        val allSpecs = com.example.ui.components.ArtifactCategory.entries.map {
            com.example.ui.components.ThumbnailRegistry.specFor(it)
        }
        assertEquals(14, allSpecs.size)
        // Shine config stays subtle, brief, and slow-periodic
        val shine = com.example.ui.components.ShineEffectConfig()
        assertTrue(shine.peakAlpha <= 0.22f)
        assertTrue(shine.angleDegrees in 95f..140f)
        assertTrue(shine.durationMs <= 1_200)
        assertTrue(shine.baseIntervalMs >= 3_500L)
        // Viewer parity resolves dedicated routes rather than collapsing external files
        assertEquals(
            com.example.ui.components.ArtifactViewRoute.InteractiveWebApp,
            com.example.ui.components.ArtifactViewerResolver.resolveRoute(mimeType = "text/html", fileNameOrExt = "index.html", isRunnableHtmlOrAio = true)
        )
        assertEquals(
            com.example.ui.components.ArtifactViewRoute.ImageLightbox,
            com.example.ui.components.ArtifactViewerResolver.resolveRoute(mimeType = "image/png", fileNameOrExt = "cover.png")
        )
        assertEquals(
            com.example.ui.components.ArtifactViewRoute.AudioPlayer,
            com.example.ui.components.ArtifactViewerResolver.resolveRoute(mimeType = "audio/mpeg", fileNameOrExt = "track.mp3")
        )
        assertEquals(
            com.example.ui.components.ArtifactViewRoute.VideoPlayer,
            com.example.ui.components.ArtifactViewerResolver.resolveRoute(mimeType = "video/mp4", fileNameOrExt = "clip.mp4")
        )
        assertEquals(
            com.example.ui.components.ArtifactViewRoute.ExternalSystemChooser,
            com.example.ui.components.ArtifactViewerResolver.resolveRoute(mimeType = "application/vnd.android.package-archive", fileNameOrExt = "app.apk")
        )
    }

    @Test
    fun `PollinationsRequestCoordinator parses Retry-After headers and tracks honest endpoint cooldowns`() {
        kotlinx.coroutines.runBlocking {
            com.example.ai.PollinationsRequestCoordinator.resetForTests()
            val fixedNow = 1_700_000_000_000L
            assertEquals(18_000L, com.example.ai.PollinationsRequestCoordinator.parseRetryAfterMillis("18", fixedNow))
            val wait = com.example.ai.PollinationsRequestCoordinator.recordRateLimit(
                com.example.ai.PollinationsRequestCoordinator.ENDPOINT_IMAGE_PRIMARY,
                "12",
                fixedNow
            )
            assertEquals(12_000L, wait)
            assertEquals(
                9_000L,
                com.example.ai.PollinationsRequestCoordinator.remainingCooldownMs(
                    com.example.ai.PollinationsRequestCoordinator.ENDPOINT_IMAGE_PRIMARY,
                    fixedNow + 3_000L
                )
            )
            com.example.ai.PollinationsRequestCoordinator.clearCooldown(
                com.example.ai.PollinationsRequestCoordinator.ENDPOINT_IMAGE_PRIMARY
            )
            assertEquals(
                0L,
                com.example.ai.PollinationsRequestCoordinator.remainingCooldownMs(
                    com.example.ai.PollinationsRequestCoordinator.ENDPOINT_IMAGE_PRIMARY,
                    fixedNow + 3_000L
                )
            )
        }
    }

    @Test
    fun `AioStudioBar flags empty black neon void anti-example and enforces rubric release gate`() {
        val badNeonVoidHtml = """
            <!DOCTYPE html>
            <html><head><title>Neon Void</title></head>
            <body style="background:#000;color:#0f0">
              <div>SCORE: 47 SHIELD: 100%</div>
              <button>PRESS START</button>
              <canvas id="c"></canvas>
              <script>
                const ctx = document.getElementById('c').getContext('2d');
                ctx.fillStyle = '#000'; ctx.fillRect(0,0,300,300);
                ctx.strokeStyle = '#0ff'; ctx.beginPath(); ctx.arc(80,80,25,0,7); ctx.stroke();
                ctx.beginPath(); ctx.arc(160,140,25,0,7); ctx.stroke();
              </script>
            </body></html>
        """.trimIndent()
        val report = com.example.engine.AioStudioBar.evaluate(badNeonVoidHtml, com.example.engine.CreationCategory.GAME)
        assertFalse(report.rubric.meetsReleaseGate)
        assertTrue(report.gaps.any { it.title == "Flat placeholder art" })
        assertTrue(report.gaps.any { it.title == "Generic labels" })

        val strongRubric = com.example.engine.QualityRubricScore(4.5f, 4.4f, 4.3f, 4.4f)
        assertTrue(strongRubric.meetsReleaseGate)
        val unevenRubric = com.example.engine.QualityRubricScore(4.8f, 4.8f, 4.8f, 3.1f)
        assertFalse(unevenRubric.meetsReleaseGate)
    }

    @Test
    fun `CreationCheckpointEntity retains version sequencing and source snapshot`() {
        val v1 = com.example.data.local.CreationCheckpointEntity(
            id = "cp_1",
            creationId = "cr_game_1",
            versionNumber = 1,
            title = "Skybound Quest",
            language = "html",
            rawSource = "<html>v1</html>",
            note = "Initial build",
            createdAtMillis = 1000L
        )
        val v2 = v1.copy(id = "cp_2", versionNumber = 2, note = "Added enemy patrol", rawSource = "<html>v2</html>", createdAtMillis = 2000L)
        val ordered = listOf(v1, v2).sortedByDescending { it.versionNumber }
        assertEquals(2, ordered.first().versionNumber)
        assertEquals("<html>v2</html>", ordered.first().rawSource)
        assertEquals(1, ordered.last().versionNumber)
    }

    @Test
    fun `ProgressiveContextReader manifest ledger discloses omitted sections without silent truncation`() {
        val sections = (1..12).map { i ->
            com.example.ai.TextSection(
                index = i,
                total = 12,
                sourceName = "big_game.html",
                startLine = (i - 1) * 40 + 1,
                endLine = i * 40,
                headingHint = "Section $i",
                content = "function f$i() { return $i; }"
            )
        }
        val plan = com.example.ai.ProgressiveContextReader.selectSectionsAndBuildLedger(sections, maxSectionsToRead = 5)
        assertEquals(5, plan.selected.size)
        assertEquals(7, plan.omitted.size)
        assertTrue(plan.manifestLedger.contains("CONTEXT MANIFEST (5/12 sections supplied)"))
        assertTrue(plan.manifestLedger.contains("OMITTED SECTIONS (7 skipped"))
    }

    @Test
    fun `CreationInspectionReport flags unresponsive primary interactive controls and exposes diagnostic`() {
        val deadControl = com.example.engine.CreationInspectionReport(
            contentHash = "dead1234567890ab",
            thumbFile = null,
            screenshotPngBytes = null,
            runtimeErrors = emptyList(),
            isBlankScreen = false,
            hasHorizontalOverflow = false,
            overflowDeltaPx = 0,
            hasCollapsedCanvas = false,
            minCanvasHeightPx = 400,
            domTextLength = 80,
            interactionTested = true,
            interactionResponsive = false,
            testedControlLabel = "Play Now"
        )
        assertTrue(deadControl.hasIssues)
        assertTrue(deadControl.diagnosticSummary().contains("Play Now"))

        val healthyControl = deadControl.copy(interactionResponsive = true)
        assertFalse(healthyControl.hasIssues)
    }

    @Test
    fun `PendingRetentionCleanup tracks counts and emptiness accurately`() {
        val sampleFile = com.example.data.local.DevFileEntity(
            id = "creation_deadbeef12345678",
            workspaceId = "ws_default",
            path = "creations/test.html",
            language = "html",
            content = "<html><body>Hello</body></html>",
            updatedAtMillis = 1000L,
            isStarred = false
        )
        val pending = com.example.engine.PendingRetentionCleanup(
            expiredCreations = listOf(sampleFile),
            expiredMedia = emptyList(),
            retentionDays = 14,
            estimatedBytes = 31L
        )
        assertFalse(pending.isEmpty)
        assertEquals(1, pending.totalItems)
    }

    @Test
    fun `AioStagedCreationEngine returns exact HTML stages and harvests staged drafts cleanly`() {
        assertEquals(
            listOf("Outlining", "Drafting", "Typesetting", "Proofing"),
            com.example.engine.AioStagedCreationEngine.stagesFor(com.example.ui.components.ArtifactCategory.DOCUMENT)
        )
        assertEquals(
            listOf("Sketching the world", "Painting layers", "Lighting the scene", "Adding the HUD"),
            com.example.engine.AioStagedCreationEngine.stagesFor(com.example.ui.components.ArtifactCategory.GAME)
        )
        assertEquals(
            listOf("Framing shot", "Tuning exposure", "Developing image", "Sharpening details"),
            com.example.engine.AioStagedCreationEngine.stagesFor(
                com.example.ui.components.ArtifactCategory.ART_IMAGE,
                promptHint = "Build a retro polaroid camera filter"
            )
        )

        assertEquals(
            com.example.ui.components.ArtifactCategory.DOCUMENT,
            com.example.engine.AioStagedCreationEngine.detectIntendedCategory("Draft an A4 interactive engineering proposal document")
        )
        assertEquals(
            null,
            com.example.engine.AioStagedCreationEngine.detectIntendedCategory("What is the weather in Tokyo right now?")
        )

        val reasoningWithDrafts = """
            **Outlining**
            Planning clean A4 typography and editable sections.
            [[STAGE_DRAFT: Outlining]]
            <ui><article class="doc"><h1>Quarterly Plan</h1><section id="exec">Executive Summary</section></article></ui>
            <style>.doc { max-width: 720px; margin: 0 auto; font-family: Georgia, serif; padding: 32px; }</style>
            [[/STAGE_DRAFT]]

            **Drafting**
            Writing interactive print + copy toolbar.
            [[STAGE_DRAFT: Drafting]]
            <logic>
            document.getElementById('copyBtn')?.addEventListener('click', () => navigator.clipboard?.writeText(document.body.innerText));
            function toggleSection(id) { document.getElementById(id)?.classList.toggle('open'); }
            window.AIO?.saveData('doc_v1', 'saved');
            </logic>
        """.trimIndent()

        val drafts = com.example.engine.AioStagedCreationEngine.extractStageDrafts(reasoningWithDrafts)
        assertEquals(2, drafts.size)
        assertTrue(drafts[0].isClosed)
        assertFalse(drafts[1].isClosed)

        val progress = com.example.engine.AioStagedCreationEngine.assessLiveProgress(
            reasoningTrace = reasoningWithDrafts,
            streamingContent = "",
            category = com.example.ui.components.ArtifactCategory.DOCUMENT
        )
        assertEquals("Drafting", progress.currentStageLabel)
        assertTrue(progress.hasActiveDrafting)
        assertTrue(progress.progressPercent in 25..97)

        // Heavy-reasoner drift check: strong drafts in reasoning, weak text-only final response -> triggers consolidation
        assertTrue(
            com.example.engine.AioStagedCreationEngine.needsDraftConsolidation(
                reasoningTrace = reasoningWithDrafts,
                finalContent = "Here is a brief outline of your document.",
                drafts = drafts
            )
        )

        val leaked = "Hello\n[[STAGE_DRAFT: Proofing]]hidden[[/STAGE_DRAFT]]\nDone!"
        assertEquals("Hello\n\nDone!", com.example.engine.AioStagedCreationEngine.stripStageDraftMarkers(leaked))
    }

    @Test
    fun `AioAutonomousQualityEngine flags raw emoji UI icons while passing crisp inline SVG chrome`() {
        val emojiIcons = com.example.engine.AioAutonomousQualityEngine.detectUiEmojis(
            "<button>🎮 Play</button><span class='score'>🔥 Streak</span>"
        )
        assertTrue(emojiIcons.isNotEmpty())

        val svgCount = com.example.engine.AioAutonomousQualityEngine.countInlineSvgIcons(
            """<button><svg viewBox="0 0 24 24"><path d="M5 3l14 9-14 9z"/></svg> Play</button>"""
        )
        assertEquals(1, svgCount)

        val inspectorReport = com.example.engine.CreationInspectionReport(
            contentHash = "emoji01",
            thumbFile = null,
            screenshotPngBytes = null,
            runtimeErrors = emptyList(),
            isBlankScreen = false,
            hasHorizontalOverflow = false,
            overflowDeltaPx = 0,
            hasCollapsedCanvas = false,
            minCanvasHeightPx = 480,
            domTextLength = 120,
            emojiUiCount = 3
        )
        assertFalse(inspectorReport.hasIssues)
        assertTrue(inspectorReport.diagnosticSummary().contains("Unicode emoji"))
    }

    @Test
    fun `ProgressiveContextReader goal scoring ranks relevant sections first and adds symbol directory`() {
        val sections = listOf(
            com.example.ai.TextSection(1, 4, "app.html", 1, 50, "Header CSS", ".header { display: flex; }"),
            com.example.ai.TextSection(2, 4, "app.html", 51, 100, "Score logic", "function updateScore(delta) { score += delta; }"),
            com.example.ai.TextSection(3, 4, "app.html", 101, 150, "Collision physics", "function checkEnemyCollision(player, enemy) { return player.hit(enemy); }"),
            com.example.ai.TextSection(4, 4, "app.html", 151, 200, "Footer markup", "<footer>v1</footer>")
        )
        val plan = com.example.ai.ProgressiveContextReader.selectSectionsAndBuildLedger(
            sections = sections,
            maxSectionsToRead = 2,
            userGoal = "Fix checkEnemyCollision hitbox bug"
        )
        assertEquals(2, plan.selected.size)
        assertTrue(plan.selected.any { it.index == 3 })
        assertTrue(plan.manifestLedger.contains("SYMBOL DIRECTORY:"))
        assertTrue(plan.manifestLedger.contains("checkEnemyCollision"))
    }

    @Test
    fun `AioModelCapabilityRouter and AioProjectVersionManager validate capability caps and source continuity`() {
        val compactModel = CatalogModel(
            id = "openai",
            providerId = ProviderId.POLLINATIONS,
            displayName = "Compact Model",
            description = "Compact context model",
            contextLength = 8_000,
            promptPricePerMillion = 0.0,
            completionPricePerMillion = 0.0,
            isFree = true,
            capabilities = setOf(ModelCapability.TEXT, ModelCapability.STREAMING)
        )
        val assessment = com.example.engine.AioModelCapabilityRouter.assess(
            model = compactModel,
            inputChars = 14_000,
            needsVision = true
        )
        assertTrue(assessment.requiresProgressiveReading)
        assertTrue(assessment.requiresVisionFallback)
        assertFalse(assessment.compatible)

        val largeBaseline = "<html><body><script>function gameLoop(){}</script>" + "a".repeat(2_000) + "</body></html>"
        val validEdit = largeBaseline + "\n<!-- bonus -->"
        val brokenShrink = "<html><body>short</body></html>"
        assertTrue(com.example.engine.AioProjectVersionManager.validateContinuity(largeBaseline, validEdit))
        assertFalse(com.example.engine.AioProjectVersionManager.validateContinuity(largeBaseline, brokenShrink))
    }

    @Test
    fun `WallpaperThemeExtractor ensures WCAG AA foreground contrast on vivid surfaces`() {
        val vividYellowArgb = 0xFFE8C83C.toInt()
        val lightScheme = com.example.ui.theme.WallpaperThemeExtractor.buildTonalColorScheme(
            primarySeedArgb = vividYellowArgb,
            secondarySeedArgb = 0xFFF59E0B.toInt(),
            isDark = false
        )
        val primaryRatio = com.example.ui.theme.WallpaperThemeExtractor.wcagContrastRatio(
            lightScheme.onPrimary,
            lightScheme.primary
        )
        val containerRatio = com.example.ui.theme.WallpaperThemeExtractor.wcagContrastRatio(
            lightScheme.onPrimaryContainer,
            lightScheme.primaryContainer
        )
        assertTrue("Expected onPrimary contrast >= 4.5, was $primaryRatio", primaryRatio >= 4.5f)
        assertTrue("Expected onPrimaryContainer contrast >= 4.5, was $containerRatio", containerRatio >= 4.5f)
    }

    @Test
    fun `AioStagedCreationEngine auditStageExecution catches symbol drift, emoji chrome, and passes faithful 4-stage output`() {
        val fullReasoning = """
            **Sketching the world**
            Planning terrain grid and verified 360px fit.
            [[STAGE_DRAFT: Sketching the world]]
            <ui><canvas id="worldCanvas"></canvas><div id="hudScore">0</div><button id="dashBtn">Dash</button></ui>
            [[/STAGE_DRAFT]]

            **Painting layers**
            Verified background gradient layers and palette.

            **Lighting the scene**
            Confirmed radial glow lighting pass.
            [[STAGE_DRAFT: Lighting the scene]]
            <logic>
            function initWorldRenderer() {}
            function updatePlayerPhysics(dt) {}
            function triggerDashImpulse() {}
            </logic>
            [[/STAGE_DRAFT]]

            **Adding the HUD**
            Verified SVG HUD controls.
        """.trimIndent()

        // 1. Weak output drops drafted symbols + includes raw Unicode emojis -> triggers enforcement pass
        val weakOutput = """
            ```html
            <!DOCTYPE html><html><head><title>Arcade</title></head>
            <body><button>🎮 Play</button><button>🔥 Boost</button><button>🏆 Rank</button><canvas id="c"></canvas></body></html>
            ```
        """.trimIndent()
        val failedAudit = com.example.engine.AioStagedCreationEngine.auditStageExecution(
            reasoningTrace = fullReasoning,
            finalContent = weakOutput,
            category = com.example.ui.components.ArtifactCategory.GAME
        )
        assertTrue(failedAudit.requiresEnforcementPass)
        assertTrue(failedAudit.emojiUiCount >= 3)
        assertTrue(failedAudit.anchorOverlapRatio < 0.35f)
        assertEquals(4, failedAudit.coveredStages.size)

        // 2. Faithful output preserving all anchors with zero emojis passes cleanly
        val strongOutput = """
            Here is your game:
            ```aio
            @kind game
            @title Neon Arena
            <ui><canvas id="worldCanvas"></canvas><div id="hudScore">0</div><button id="dashBtn">Dash</button></ui>
            <logic>
            function initWorldRenderer() {}
            function updatePlayerPhysics(dt) {}
            function triggerDashImpulse() {}
            </logic>
            ```
        """.trimIndent()
        val passingAudit = com.example.engine.AioStagedCreationEngine.auditStageExecution(
            reasoningTrace = fullReasoning,
            finalContent = strongOutput,
            category = com.example.ui.components.ArtifactCategory.GAME
        )
        assertFalse(passingAudit.requiresEnforcementPass)
        assertEquals(1f, passingAudit.anchorOverlapRatio, 0.01f)
        assertEquals(0, passingAudit.emojiUiCount)

        // 3. GENERAL_AIO text explanation without drafts is not falsely flagged as missing artifact
        val textAudit = com.example.engine.AioStagedCreationEngine.auditStageExecution(
            reasoningTrace = "**Sketching**\nVerified explanation steps.",
            finalContent = "Here is an explanation of how RecyclerView diffing works.",
            category = com.example.ui.components.ArtifactCategory.GENERAL_AIO
        )
        assertFalse(textAudit.requiresEnforcementPass)
    }

    @Test
    fun `WorkflowExecutionEngine resolves 2-branch DAG edges and linear approval-gate bypasses cleanly`() {
        val n1 = com.example.engine.WorkflowNode("n1", com.example.engine.WorkflowNodeType.MODEL_CALL, "Review", "gemini-4-argon")
        val cond = com.example.engine.WorkflowNode("n2", com.example.engine.WorkflowNodeType.CONDITIONAL, "Risk Check", "risk,critical")
        val gate = com.example.engine.WorkflowNode("n3", com.example.engine.WorkflowNodeType.APPROVAL_GATE, "Sign Off", "Approve?")
        val archive = com.example.engine.WorkflowNode("n4", com.example.engine.WorkflowNodeType.KNOWLEDGE_SAVE, "Archive", "DOCUMENT")

        val linearNodes = listOf(n1, cond, gate, archive)
        val linearEdges = listOf(
            com.example.engine.WorkflowEdge("n1", "n2"),
            com.example.engine.WorkflowEdge("n2", "n3"),
            com.example.engine.WorkflowEdge("n3", "n4")
        )

        // Matched linear -> hits approval gate n3
        val matchedLinear = com.example.engine.WorkflowExecutionEngine.resolveConditionalTransition(
            node = cond,
            contextBuffer = "Detected a HIGH RISK race condition in worker.",
            nodes = linearNodes,
            edges = linearEdges
        )
        assertTrue(matchedLinear.matched)
        assertEquals("n3", matchedLinear.nextNodeId)
        assertEquals(null, matchedLinear.bypassedNode)

        // Unmatched linear -> bypasses n3 gate directly to n4 archive
        val unmatchedLinear = com.example.engine.WorkflowExecutionEngine.resolveConditionalTransition(
            node = cond,
            contextBuffer = "All static checks passed cleanly with zero anomalies.",
            nodes = linearNodes,
            edges = linearEdges
        )
        assertFalse(unmatchedLinear.matched)
        assertEquals("n4", unmatchedLinear.nextNodeId)
        assertEquals("n3", unmatchedLinear.bypassedNode?.id)

        // Multi-edge 2-branch DAG: 1st edge on match, 2nd edge on mismatch
        val branchedEdges = listOf(
            com.example.engine.WorkflowEdge("n1", "n2"),
            com.example.engine.WorkflowEdge("n2", "n3"),
            com.example.engine.WorkflowEdge("n2", "n4")
        )
        val falseBranch = com.example.engine.WorkflowExecutionEngine.resolveConditionalTransition(
            node = cond,
            contextBuffer = "Clean build.",
            nodes = linearNodes,
            edges = branchedEdges
        )
        assertFalse(falseBranch.matched)
        assertEquals("n4", falseBranch.nextNodeId)
    }

    @Test
    fun `MainWorkspaceViewModel parseWorkspaceBundle validates JSON bundles synchronously and rejects invalid inputs`() {
        val multiJson = """
            {
              "app": "AIO Mobile",
              "workspaces": [
                {"id": "ws_1", "name": "Alpha", "description": "First"},
                {"name": "Beta", "godotProjectName": "LegacyTarget"}
              ]
            }
        """.trimIndent()
        val okMulti = com.example.viewmodel.MainWorkspaceViewModel.parseWorkspaceBundle(multiJson)
        assertTrue(okMulti.isSuccess)
        val items = okMulti.getOrThrow()
        assertEquals(2, items.size)
        assertEquals("Alpha", items[0].name)
        assertEquals("LegacyTarget", items[1].projectTarget)

        val singleObj = """{"name": "Solo Studio", "systemInstructions": "Be concise."}"""
        assertEquals(1, com.example.viewmodel.MainWorkspaceViewModel.parseWorkspaceBundle(singleObj).getOrThrow().size)

        assertTrue(com.example.viewmodel.MainWorkspaceViewModel.parseWorkspaceBundle("").isFailure)
        assertTrue(com.example.viewmodel.MainWorkspaceViewModel.parseWorkspaceBundle("{not valid json").isFailure)
        assertTrue(com.example.viewmodel.MainWorkspaceViewModel.parseWorkspaceBundle("""{"workspaces":[{"description":"Missing name"}]}""").isFailure)
    }

    @Test
    fun `AioFormat recovers from leaked repair commentary, jammed inline directives, and unclosed style block`() {
        val leakedJammed = """
            Fixed the unclosed <ui> block by closing it properly.
            @kind motion @title Harmonic Flow @subtitle Vector Wave Weaver @orientation portrait
            <style>
              body { background: #070B14; }
            <ui>
              <canvas id="gameCanvas"></canvas>
              <button id="playBtn" class="primary">Pause</button>
            </ui>
            <logic>
              const btn = document.getElementById('playBtn');
              console.log(btn ? 'ok' : 'missing');
            </logic>
        """.trimIndent()

        assertTrue(com.example.engine.AioFormat.isAioSource(leakedJammed))
        val compiled = com.example.engine.AioFormat.compile(leakedJammed)
        assertEquals("motion", compiled.kind)
        assertEquals("Harmonic Flow", compiled.title)
        assertEquals("Vector Wave Weaver", compiled.subtitle)
        assertEquals("portrait", compiled.orientation)
        assertTrue("Expected <canvas id=\"gameCanvas\"> to survive unclosed <style>", compiled.html.contains("<canvas id=\"gameCanvas\">"))
        assertTrue("Expected <logic> to survive unclosed <style>", compiled.html.contains("document.getElementById('playBtn')"))
        assertFalse("Expected leaked repair prose to be stripped from output HTML", compiled.html.contains("Fixed the unclosed"))
    }

    @Test
    fun `CreationLibraryHelper sanitizeCreationPayload and isSafeReplacement guard repaired creations`() {
        val leakedMarkdown = """
            ```aio
            Sure! Fixed the missing brace at the end.
            @kind game
            @title Sky Runner
            <ui><canvas id="c"></canvas></ui>
            <style>body{background:#090d16;color:#fff}.hud{padding:8px}</style>
            <logic>function tick(){requestAnimationFrame(tick);}tick();</logic>
            ```
        """.trimIndent()

        val extracted = CreationLibraryHelper.extractCreationsFromMarkdown(leakedMarkdown)
        assertEquals(1, extracted.size)
        val clean = extracted.first()
        assertFalse(clean.rawSource.contains("Fixed the missing brace"))
        assertEquals("Sky Runner", clean.project.title)

        // Build a large rich original (>950 chars) and ensure a gutted replacement is rejected
        val richOriginalSource = buildString {
            append("@kind game\n@title Rich World\n<ui><canvas id=\"c\"></canvas></ui>\n")
            append("<style>\n")
            repeat(24) { idx -> append(".layer-$idx { opacity: 0.9; padding: 4px; }\n") }
            append("</style>\n<logic>\n")
            repeat(24) { idx -> append("function step$idx(dt) { return dt * $idx; }\n") }
            append("</logic>")
        }
        val richMd = "```aio\n$richOriginalSource\n```"
        val orig = CreationLibraryHelper.extractCreationsFromMarkdown(richMd).single()

        val strippedStyleMd = "```aio\n@kind game\n@title Rich World\n<ui><canvas id=\"c\"></canvas></ui>\n<logic>\nfunction step0(dt){return dt;}\n</logic>\n```"
        val stripped = CreationLibraryHelper.extractCreationsFromMarkdown(strippedStyleMd).single()
        assertFalse(CreationLibraryHelper.isSafeReplacement(orig, stripped))

        val intactReplacement = CreationLibraryHelper.extractCreationsFromMarkdown(richMd.replace("step0", "stepMain")).single()
        assertTrue(CreationLibraryHelper.isSafeReplacement(orig, intactReplacement))
    }

    @Test
    fun `AioFormat protects dark-first interactive apps from light mode bleed while keeping documents adaptive`() {
        val motionSrc = """
            @kind motion
            @title Harmonic Flow
            <ui><canvas id="gameCanvas"></canvas></ui>
            <style>#app{color:var(--text)}</style>
            <logic>const c = document.getElementById('gameCanvas');</logic>
        """.trimIndent()
        val compiledMotion = com.example.engine.AioFormat.compile(motionSrc)
        assertTrue(compiledMotion.html.contains("color-scheme:dark"))
        assertFalse("Dark-default motion graphics should not inject prefers-color-scheme:light override", compiledMotion.html.contains("@media (prefers-color-scheme:light)"))
        assertTrue(compiledMotion.html.contains("white-space:nowrap"))

        val docSrc = """
            @kind document
            @title Quarterly Brief
            <ui><article><h1>Brief</h1></article></ui>
            <logic>document.title='Brief';</logic>
        """.trimIndent()
        val compiledDoc = com.example.engine.AioFormat.compile(docSrc)
        assertTrue("Document creations should retain adaptive light/dark media query", compiledDoc.html.contains("@media (prefers-color-scheme:light)"))
    }

    @Test
    fun `detectStreamingDraftInfo parses jammed inline @title and avoids placeholder strings`() {
        val partial = "Fixed brace\n@kind motion @title Harmonic Flow @orientation portrait\n<ui>"
        val info = com.example.ui.components.detectStreamingDraftInfo("aio", partial)
        assertNotNull(info)
        assertEquals("Harmonic Flow", info!!.title)
        assertEquals(com.example.ui.components.ArtifactCategory.ANIMATION_MOTION, info.category)

        val earlyNoTitle = "@kind motion\n<style>\nbody{margin:0}\n</style>"
        val infoNoTitle = com.example.ui.components.detectStreamingDraftInfo("aio", earlyNoTitle)
        assertNotNull(infoNoTitle)
        assertEquals("", infoNoTitle!!.title)
    }

    @Test
    fun `AioStudioBar flags unstyled range sliders in art creations`() {
        val unstyledSliderArt = """
            <!DOCTYPE html><html><head><title>Wave Toy</title>
            <style>body{font-family:Inter,sans-serif;background:#080c16;color:#f5f7ff}button{min-height:44px;transition:transform .1s}button:hover{opacity:.9}</style></head>
            <body><canvas id="c"></canvas><input type="range" min="1" max="10" value="3"><button aria-label="Play"><svg viewBox="0 0 24 24"></svg></button>
            <script>const ctx=document.getElementById('c').getContext('2d');ctx.createLinearGradient(0,0,10,10);</script></body></html>
        """.trimIndent()
        val report = com.example.engine.AioStudioBar.evaluate(unstyledSliderArt, com.example.engine.CreationCategory.MOTION_GRAPHIC)
        assertTrue(report.gaps.any { it.title == "Range sliders use browser defaults" })
    }

    @Test
    fun `ReasoningStatusParser buildTimelineNodes preserves chronological file and codespace steps and appends active Thinking dot`() {
        val trace = """
            **Designing the floating feature scenes and backdrops.**
            Preparing layout layers.
            [step: Finding or creating Codespace]
            [step: Executing inside Codespace]
            [step: Creating aio-trailer-v2.html]
        """.trimIndent()

        val streamingNodes = ReasoningStatusParser.buildTimelineNodes(
            reasoningTrace = trace,
            streamingContent = "",
            isStreaming = true
        )
        assertEquals(5, streamingNodes.size)
        assertEquals(com.example.ui.components.TimelineNodeStyle.DOT, streamingNodes[0].style)
        assertEquals(com.example.ui.components.TimelineNodeStyle.TOOL, streamingNodes[1].style)
        assertEquals(com.example.ui.components.TimelineNodeStyle.TERMINAL, streamingNodes[2].style)
        assertEquals("Creating aio-trailer-v2.html", streamingNodes[3].label)
        assertEquals(com.example.ui.components.TimelineNodeStyle.FILE_CREATE, streamingNodes[3].style)
        assertEquals("Thinking", streamingNodes[4].label)
        assertTrue(streamingNodes[4].isActive)

        val completedNodes = ReasoningStatusParser.buildTimelineNodes(
            reasoningTrace = trace,
            streamingContent = "Done",
            isStreaming = false
        )
        assertEquals(4, completedNodes.size)
        assertFalse(completedNodes.any { it.label == "Thinking" })
    }
}
