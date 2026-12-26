package com.example

import com.example.engine.AutoTodoParser
import com.example.engine.CreationCategory
import com.example.engine.LegacyHtmlNormalizer
import com.example.engine.ProjectWebViewLoader
import com.example.engine.TurnActivityVerb
import com.example.engine.TurnActivityVerbResolver
import com.example.engine.TurnSegment
import com.example.engine.TurnTimelineBuilder
import com.example.engine.TurnTimelineCodec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AnimationAndInterleavedTimelineTest {

    @Test
    fun museMotionWithoutStaticCanvasUsesStageRuntimeAndHeadFirstInjection() {
        val html = """
            <!doctype html>
            <html>
            <head>
              <title>Kinetic Title</title>
              <style>html,body{margin:0}#stage{width:100%;height:100%}</style>
            </head>
            <body>
              <div id="stage"></div>
              <script>
                const doc = Muse.direct('hello world', { seed: 7 });
                const player = Muse.createPlayer(document.getElementById('stage'), doc, { touch: 'push' });
              </script>
            </body>
            </html>
        """.trimIndent()

        val playable = LegacyHtmlNormalizer.ensurePlayableHtml(html)

        assertTrue("Expected stage runtime for dynamic Muse Motion canvas", playable.contains("data-aio-runtime=\"stage\""))
        assertTrue("Expected bundled muse-motion.global.js injection", playable.contains("https://aio.ark.local/vendor/muse-motion.global.js"))
        assertTrue("Expected Muse player hook injection", playable.contains("data-aio-shim=\"muse-hook\""))
        assertTrue("Expected isMotionStageHtml true", LegacyHtmlNormalizer.isMotionStageHtml(html))
        val headOpenIdx = playable.indexOf("<head")
        val museIdx = playable.indexOf("muse-motion.global.js")
        val inlineScriptIdx = playable.indexOf("Muse.direct(")
        assertTrue("muse-motion must be injected inside <head> before inline script", museIdx in (headOpenIdx + 1) until inlineScriptIdx)
    }

    @Test
    fun esmImportMapIsInjectedBeforeModuleScriptInsideHead() {
        val html = """
            <!doctype html>
            <html>
            <head>
              <title>ESM Muse</title>
              <script type="module">
                import { createPlayer, direct } from 'muse-motion';
                createPlayer(document.getElementById('stage'), direct('pulse'));
              </script>
            </head>
            <body><div id="stage"></div></body>
            </html>
        """.trimIndent()

        val playable = LegacyHtmlNormalizer.ensurePlayableHtml(html)
        val importMapIdx = playable.indexOf("type=\"importmap\"")
        val moduleIdx = playable.indexOf("type=\"module\"")

        assertTrue("Expected importmap tag to be injected", importMapIdx >= 0)
        assertTrue("HTML spec requires importmap BEFORE any module script", importMapIdx < moduleIdx)
        assertTrue("Expected muse-motion module mapping", playable.contains("\"muse-motion\":\"https://aio.ark.local/vendor/muse-motion.js\""))
        assertTrue("Expected stage runtime for ESM Muse animation", playable.contains("data-aio-runtime=\"stage\""))
    }

    @Test
    fun vendorAssetCorsHeadersAllowEsmImportsFromStandaloneOrigin() {
        val headers = ProjectWebViewLoader.corsHeadersForVendorAsset()
        assertEquals("*", headers["Access-Control-Allow-Origin"])
        assertTrue(headers["Access-Control-Allow-Methods"].orEmpty().contains("GET"))
    }

    @Test
    fun motionStageDetectionDistinguishesAnimationsFromRegularApps() {
        val regularApp = "<html><body><main><h1>Todo App</h1><form><input></form></main></body></html>"
        assertFalse(LegacyHtmlNormalizer.isMotionStageHtml(regularApp, CreationCategory.MINI_APP))
        assertTrue(LegacyHtmlNormalizer.isMotionStageHtml(regularApp, CreationCategory.MOTION_GRAPHIC))
    }

    @Test
    fun expressiveVerbResolverMapsToolsAndThinkingHonestly() {
        assertEquals(TurnActivityVerb.SEARCHING, TurnActivityVerbResolver.verbForTool("web_search"))
        assertEquals(TurnActivityVerb.READING, TurnActivityVerbResolver.verbForTool("read_file"))
        assertEquals(TurnActivityVerb.IMAGINING, TurnActivityVerbResolver.verbForTool("generate_image"))
        assertEquals(TurnActivityVerb.REFINING, TurnActivityVerbResolver.verbForTool("apply_patch"))
        assertEquals(TurnActivityVerb.CHECKING, TurnActivityVerbResolver.verbForTool("preview_verify"))
        assertEquals(TurnActivityVerb.COMPOSING, TurnActivityVerbResolver.verbForTool("generate_music_track"))
        assertEquals(TurnActivityVerb.ORGANIZING, TurnActivityVerbResolver.verbForTool("todo_write"))
        assertEquals(TurnActivityVerb.PIVOTING, TurnActivityVerbResolver.verbForThinkingText("Wait, actually let's pivot and try a simpler fallback"))
        assertEquals(TurnActivityVerb.COMPUTING, TurnActivityVerbResolver.verbForThinkingText("Let's compute the cubic bezier matrix coordinates"))
        assertEquals(TurnActivityVerb.IMAGINING, TurnActivityVerbResolver.verbForThinkingText("Designing the visual palette and motion scene"))
    }

    @Test
    fun timelineBuilderInterleavesActivityAndProseAndRoundTripsViaCodec() {
        val builder = TurnTimelineBuilder()
        builder.recordThinking("Designing the motion scene aesthetic")
        builder.updateStreamingProse("I'll search online for kinetic title timing.")
        builder.startToolActivity("web_search", "Searching the web", "kinetic typography easing")
        builder.finishToolActivity("Searching the web", "Found 4 timing references", success = true)
        builder.updateStreamingProse("Found great timing curves — now crafting your animation.")
        builder.startToolActivity("write_file", "Writing code", "index.html")
        builder.finishToolActivity("Writing code", "Wrote complete animation", success = true)
        builder.updateStreamingProse("Your kinetic title animation is ready to watch.")
        val segments = builder.markAllDone()

        assertEquals(6, segments.size)
        assertTrue(segments[0] is TurnSegment.Activity)
        assertEquals(TurnActivityVerb.IMAGINING, (segments[0] as TurnSegment.Activity).verb)
        assertTrue(segments[1] is TurnSegment.Prose)
        assertTrue((segments[1] as TurnSegment.Prose).text.contains("search online"))
        assertTrue(segments[2] is TurnSegment.Activity)
        assertEquals(TurnActivityVerb.SEARCHING, (segments[2] as TurnSegment.Activity).verb)
        assertFalse((segments[2] as TurnSegment.Activity).isActive)
        assertTrue(segments[3] is TurnSegment.Prose)
        assertTrue((segments[3] as TurnSegment.Prose).text.contains("crafting"))
        assertTrue(segments[4] is TurnSegment.Activity)
        assertEquals(TurnActivityVerb.CRAFTING, (segments[4] as TurnSegment.Activity).verb)
        assertTrue(segments[5] is TurnSegment.Prose)

        val encoded = TurnTimelineCodec.encodeTraceMarker(segments)
        val combinedTrace = "Some legacy trace\n$encoded"
        val decoded = TurnTimelineCodec.extractFromTrace(combinedTrace)
        assertEquals(6, decoded.size)
        assertEquals("Some legacy trace", AutoTodoParser.stripTraceMarker(combinedTrace))
    }

    @Test
    fun museRelativeCdnRequireAndScriptSrcAllNormalizeOffline() {
        val relativeAndCdn = """
            <!doctype html>
            <html><head><title>Rel</title></head><body>
            <div id="stage"></div>
            <script type="module">
              import Muse from './muse-motion.js';
              import { createPlayer } from 'https://cdn.jsdelivr.net/npm/muse-motion@3/dist/muse-motion.js';
              createPlayer(document.getElementById('stage'), Muse.direct('GO'));
            </script>
            </body></html>
        """.trimIndent()
        val norm1 = LegacyHtmlNormalizer.ensurePlayableHtml(relativeAndCdn)
        assertFalse("Relative Muse import must be rewritten", norm1.contains("'./muse-motion.js'"))
        assertFalse("CDN Muse import must be rewritten", norm1.contains("cdn.jsdelivr.net"))
        assertTrue("Expected canonical bare 'muse-motion' import", norm1.contains("from 'muse-motion'"))
        assertTrue("Expected importmap mapping", norm1.contains("\"muse-motion\":\"https://aio.ark.local/vendor/muse-motion.js\""))
        assertTrue("Expected subpath mapping", norm1.contains("\"muse-motion/dist/muse-motion.js\":\"https://aio.ark.local/vendor/muse-motion.js\""))
        assertTrue("Expected stage runtime", norm1.contains("data-aio-runtime=\"stage\""))

        val scriptSrcAndRequire = """
            <!doctype html>
            <html><head><title>Src</title>
            <script src="./muse-motion.global.js"></script>
            </head><body>
            <div id="stage"></div>
            <script>
              const M = require('muse-motion');
              M.createPlayer(document.getElementById('stage'), M.direct('ZIP'));
            </script>
            </body></html>
        """.trimIndent()
        val norm2 = LegacyHtmlNormalizer.ensurePlayableHtml(scriptSrcAndRequire)
        assertFalse("Relative script src must be rewritten", norm2.contains("src=\"./muse-motion.global.js\""))
        assertTrue("Expected offline bundled global script src", norm2.contains("src=\"https://aio.ark.local/vendor/muse-motion.global.js\""))
        assertFalse("require('muse-motion') must be rewritten", norm2.contains("require('muse-motion')"))
        assertTrue("Expected window.Muse replacement", norm2.contains("(window.Muse)"))
    }

    @Test
    fun motionDirectorTriggersOnEverydayAnimationPromptsWithZeroImportRule() {
        val prompts = listOf(
            "make an animation of a rocket launching",
            "animate my coffee brand logo",
            "create a cool looping poster"
        )
        prompts.forEach { p ->
            val skills = com.example.engine.AioSkillRegistry.matchSkills(p)
            assertTrue("Expected motion_director for '$p'", skills.any { it.id == "motion_director" })
            val brief = com.example.engine.AioSkillRegistry.buildDirectorBrief(p)
            assertTrue("Expected zero-import window.Muse guidance for '$p'", brief.contains("zero-import `window.Muse`"))
            assertTrue("Expected Canvas 2D option for narrative scenes for '$p'", brief.contains("HTML5 `<canvas>` 2D"))
            assertTrue("Expected @kind motion marker guidance for '$p'", brief.contains("@kind motion"))
            assertTrue("Expected no copy/paste instruction for '$p'", brief.contains("copy/paste HTML"))
        }
        val pureCanvasMotion = """
            <!-- @kind motion -->
            <!doctype html><html><body><canvas id="c"></canvas><script>
            window.addEventListener('aio:motion-play', () => {});
            window.addEventListener('aio:motion-pause', () => {});
            window.addEventListener('aio:motion-restart', () => {});
            requestAnimationFrame(() => {});
            </script></body></html>
        """.trimIndent()
        assertEquals(
            com.example.engine.CreationCategory.MOTION_GRAPHIC,
            com.example.engine.AioCreationCatalog.inferFromCode(pureCanvasMotion)
        )
        assertTrue(LegacyHtmlNormalizer.isMotionStageHtml(pureCanvasMotion))
    }

    @Test
    fun animationPromptsRouteToProjectBuildAndAnimationMotionCategory() {
        val buildPrompts = listOf(
            "make an animation of a rocket launching",
            "animate my coffee brand logo",
            "create a logo animation for studio noir",
            "build a living ink kinetic reel",
            "create a looping poster in muse motion"
        )
        buildPrompts.forEach { p ->
            assertEquals(
                "Expected PROJECT_BUILD for '$p'",
                com.example.engine.TurnIntent.PROJECT_BUILD,
                com.example.engine.TurnIntentRouter.classify(p)
            )
            assertEquals(
                "Expected ANIMATION_MOTION for '$p'",
                com.example.ui.components.ArtifactCategory.ANIMATION_MOTION,
                com.example.engine.AioStagedCreationEngine.detectIntendedCategory(p)
            )
        }
        assertEquals(
            "Informational question must not force PROJECT_BUILD",
            com.example.engine.TurnIntent.CASUAL_CHAT,
            com.example.engine.TurnIntentRouter.classify("what is muse motion?")
        )
    }

    @Test
    fun userProvidedMuseAnimationSnippetsAllInstrumentCleanlyAsMotionStages() {
        val snippet1 = """
            import { createPlayer } from 'muse-motion';
            const stage = document.getElementById('stage');
            const solid = (name, color) => ({ id: 's', solid: name, color, shade: '#1b1066', ink: '#0a0a0a', spin3d: [0.5, 0.8], scale: 1.05, morph: 1.4 });
            const doc = { size: [800, 800], seamless: true, scenes: [
              { duration: 3, bg: '#e9e4d6', layers: [solid('torus', '#ff3b2f')] },
              { duration: 3, bg: '#0a0a0a', layers: [solid('knot', '#d7ff2f')] },
              { duration: 3, bg: '#ff3b2f', layers: [solid('sphere', '#e9e4d6')] },
              { duration: 3, bg: '#2a2df5', layers: [solid('ribbon', '#ff8ac6')] }
            ]};
            createPlayer(stage, doc, { touch: 'swirl' });
        """.trimIndent()

        val snippet2 = """
            import { createPlayer } from 'muse-motion';
            const stage = document.getElementById('stage');
            const styles = [
              ['#e9e4d6', 'flow', 'spike', 'halftone', '#ff3b2f', 'blob', 'hatch', '#2a2df5', '#0a0a0a'],
              ['#0a0a0a', 'flow', 'flower', 'hatch', '#2a2df5', 'star', 'flat', '#ff3b2f', '#e9e4d6'],
              ['#ff3b2f', 'flow', 'circle', 'halftone', '#0a0a0a', 'heart', 'hatch', '#e9e4d6', '#0a0a0a'],
              ['#2a2df5', 'flow', 'star', 'flat', '#e9e4d6', 'eye', 'halftone', '#ff3b2f', '#0a0a0a']
            ];
            const doc = { size: [800, 800], seamless: true, scenes: styles.map(([bg, cut, back, backFill, backColor, front, frontFill, frontColor, line]) => ({
              duration: 3, bg, transition: cut, transitionTime: 1.3,
              layers: [
                { id: 'back', shape: back, points: 26, scale: 1.15, stroke: false, fill: { type: backFill, color: backColor, gap: 26 }, fx: [['spin', { speed: 0.3 }]], enter: 'none' },
                { id: 'front', shape: front, seed: 4, scale: 0.75, color: line, width: 14, fill: { type: frontFill, color: frontColor, gap: 22 }, fx: [['boil', { amp: 6 }], ['pulse', { bpm: 96 }]], enter: 'none' }
              ]
            }))};
            createPlayer(stage, doc);
        """.trimIndent()

        val snippet3 = """
            import { createPlayer, posters } from 'muse-motion';
            const stage = document.getElementById('stage');
            const doc = posters({ seed: 7, count: 6 });
            createPlayer(stage, doc, { touch: 'swirl' });
        """.trimIndent()

        val snippet4 = """
            import { createPlayer } from 'muse-motion';
            const stage = document.getElementById('stage');
            const doc = { size: [800, 800], scenes: [{ duration: 4, bg: '#e9e4d6', layers: [
              { shape: 'flower', petals: 9, scale: 1.05, color: '#0a0a0a', width: 16, fill: { type: 'halftone', color: '#2a2df5', gap: 24 }, enter: 'none', fx: [['boil', { amp: 4 }]] }
            ]}]};
            createPlayer(stage, doc, { touch: 'push' });
        """.trimIndent()

        val snippet5 = """
            import { createPlayer } from 'muse-motion';
            const stage = document.getElementById('stage');
            const doc = { size: [800, 800], scenes: [{ duration: 4, bg: '#e9e4d6', layers: [
              { shape: 'spike', points: 26, scale: 1.15, stroke: false, fill: { type: 'halftone', color: '#ff3b2f', gap: 26 }, fx: [['spin', { speed: 0.3 }]], enter: 'none' },
              { shape: 'blob', seed: 4, scale: 0.75, color: '#0a0a0a', width: 14, fill: { type: 'hatch', color: '#2a2df5', gap: 22 }, fx: [['boil', { amp: 6 }], ['pulse', { bpm: 96 }]] }
            ]}]};
            createPlayer(stage, doc);
        """.trimIndent()

        val snippets = listOf(snippet1, snippet2, snippet3, snippet4, snippet5)
        snippets.forEachIndexed { i, snip ->
            // Test wrapped inside an HTML document
            val html = """
                <!doctype html>
                <html><head><title>Snippet ${i + 1}</title></head>
                <body>
                  <script type="module">
                    $snip
                  </script>
                </body></html>
            """.trimIndent()
            val play = LegacyHtmlNormalizer.ensurePlayableHtml(html)
            assertTrue("Snippet ${i + 1} must be detected as motion stage", LegacyHtmlNormalizer.isMotionStageHtml(play))
            assertTrue("Snippet ${i + 1} must have stage runtime", play.contains("data-aio-runtime=\"stage\""))
            assertTrue("Snippet ${i + 1} must have importmap mapping", play.contains("\"muse-motion\":\"https://aio.ark.local/vendor/muse-motion.js\""))
            assertTrue("Snippet ${i + 1} must have #stage element", play.contains("id=\"stage\""))

            // Test raw snippet passed directly to buildLegacyBundle
            val bundle = LegacyHtmlNormalizer.buildLegacyBundle(rawCode = snip, langHint = "js")
            assertTrue("Raw snippet ${i + 1} must be MOTION_GRAPHIC", bundle.category == CreationCategory.MOTION_GRAPHIC)
            assertTrue("Raw snippet ${i + 1} bundle must be motion stage", LegacyHtmlNormalizer.isMotionStageHtml(bundle.htmlContent))
            assertTrue("Raw snippet ${i + 1} bundle must have #stage", bundle.htmlContent.contains("id=\"stage\""))
        }
    }
}
