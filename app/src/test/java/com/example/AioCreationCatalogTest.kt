package com.example

import com.example.engine.AioCreationCatalog
import com.example.engine.CreationCategory
import com.example.engine.LegacyHtmlNormalizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AioCreationCatalogTest {

    @Test
    fun everyCategoryIsReachableFromItsKey() {
        AioCreationCatalog.kinds.forEach { kind ->
            assertEquals(kind.category, LegacyHtmlNormalizer.parseCategory(kind.key))
        }
    }

    @Test
    fun legacyAliasesStillRoute() {
        assertEquals(CreationCategory.OPEN_WORLD, LegacyHtmlNormalizer.parseCategory("gta"))
        assertEquals(CreationCategory.VISUAL_NOVEL, LegacyHtmlNormalizer.parseCategory("visual_novel"))
        assertEquals(CreationCategory.MINI_APP, LegacyHtmlNormalizer.parseCategory("tool"))
        assertEquals(CreationCategory.GEOMETRY, LegacyHtmlNormalizer.parseCategory("plot"))
        assertEquals(CreationCategory.MOTION_GRAPHIC, LegacyHtmlNormalizer.parseCategory("motion"))
    }

    @Test
    fun unknownKindBecomesMicroAppAndAutoInfers() {
        assertEquals(CreationCategory.MINI_APP, LegacyHtmlNormalizer.parseCategory("something-new"))
        assertEquals(CreationCategory.GAME, LegacyHtmlNormalizer.parseCategory("auto", "<canvas></canvas>"))
        assertEquals(CreationCategory.MINI_APP, LegacyHtmlNormalizer.parseCategory("", "<div>hi</div>"))
    }

    @Test
    fun frontMatterEnvelopeIsUnwrapped() {
        val raw = "kind: presentation\ntitle: Pitch Deck\nsubtitle: Seed\n---\n<!DOCTYPE html><html></html>"
        val env = AioCreationCatalog.parseEnvelope(raw)
        assertNotNull(env)
        assertEquals("presentation", env!!.kind)
        assertEquals("Pitch Deck", env.title)
        assertTrue(env.code.startsWith("<!DOCTYPE html>"))
    }

    @Test
    fun jsonEnvelopeIsUnwrapped() {
        val raw = "{\"kind\":\"document\",\"title\":\"Brief\",\"code\":\"<html><body>x</body></html>\"}"
        val project = LegacyHtmlNormalizer.buildLegacyBundle("auto", "", "", raw)
        assertEquals(CreationCategory.DOCUMENT, project.category)
        assertEquals("Brief", project.title)
        assertTrue(project.htmlContent.contains("<body>x</body>"))
        assertTrue(!project.htmlContent.contains("\"kind\""))
    }

    @Test
    fun plainCodeIsNotAnEnvelope() {
        assertNull(AioCreationCatalog.parseEnvelope("<!DOCTYPE html><html></html>"))
        assertNull(AioCreationCatalog.parseEnvelope("title: only a header, no separator"))
    }

    @Test
    fun qualityNotesFlagOfflineAndDialogs() {
        val notes = AioCreationCatalog.qualityNotes(
            "<script src=\"https://cdn.example.com/x.js\"></script><script>alert('hi')</script>",
            CreationCategory.MINI_APP
        )
        assertTrue(notes.any { it.contains("internet") })
        assertTrue(notes.any { it.contains("pop-ups") })
    }

    @Test
    fun everyKindFallsBackToHonestEmptyShellWithEscapedTitle() {
        listOf(
            CreationCategory.DOCUMENT, CreationCategory.PRESENTATION, CreationCategory.WEBSITE, CreationCategory.DATA_VISUAL,
            CreationCategory.DIAGRAM, CreationCategory.QUIZ_FORM, CreationCategory.SIMULATION, CreationCategory.UTILITY_DASHBOARD
        ).forEach { category ->
            val project = LegacyHtmlNormalizer.buildLegacyBundle(
                kindRaw = category.name.lowercase(),
                title = "A <Test> & \"Title\"",
                subtitle = "",
                rawCode = ""
            )
            assertTrue(project.htmlContent.contains("<!doctype html>", ignoreCase = true))
            assertTrue(project.htmlContent.contains("A &lt;Test&gt; &amp; &quot;Title&quot;"))
            assertTrue(project.htmlContent.contains("No runnable code was generated yet"))
        }
    }

    private val sampleAio = """
        @kind quiz
        @title Capital Quiz
        @subtitle Three questions
        <ui>
          <main id="app"></main>
        </ui>
        <style>
          #app { padding: 16px; color: var(--text); }
        </style>
        <data name="QUESTIONS">
          [{"q":"Capital of France?","a":"Paris"}]
        </data>
        <logic>
          document.getElementById('app').textContent = QUESTIONS[0].q;
        </logic>
        <native lang="kotlin" file="Score.kt">
          class Score(val points: Int)
        </native>
    """.trimIndent()

    @Test
    fun aioScriptCompilesToOnePage() {
        assertTrue(com.example.engine.AioFormat.isAioSource(sampleAio))
        val compiled = com.example.engine.AioFormat.compile(sampleAio)
        assertEquals("quiz", compiled.kind)
        assertEquals("Capital Quiz", compiled.title)
        assertTrue(compiled.html.contains("<main id=\"app\">"))
        assertTrue(compiled.html.contains("const QUESTIONS = ["))
        assertTrue(compiled.html.contains("var(--text)"))
        assertTrue(compiled.html.contains("--cobalt"))
        assertEquals(1, compiled.natives.size)
        assertEquals("Score.kt", compiled.natives.first().fileName)
        assertTrue(compiled.diagnostics.isEmpty())
    }

    @Test
    fun aioScriptRoutesThroughTheEngine() {
        val project = LegacyHtmlNormalizer.buildLegacyBundle("auto", "", "", sampleAio)
        assertEquals(CreationCategory.QUIZ_FORM, project.category)
        assertEquals("Capital Quiz", project.title)
        assertTrue(project.nativeFiles.containsKey("Score.kt"))
        assertTrue(project.nativeFiles.containsKey("AioMultiplayerTransport.kt"))
        assertTrue(project.nativeFiles.containsKey("CapitalQuizBridge.kt"))
        assertTrue(project.nativeFiles.containsKey("CapitalQuizFacade.java"))
        assertTrue(project.htmlContent.contains("QUESTIONS"))
    }

    @Test
    fun aioScriptReportsProblemsInsteadOfFailing() {
        val broken = "@kind app\n<ui><p>hi</p></ui>\n<data name=\"X\">{oops</data>\n<logic>let a = 1;"
        val compiled = com.example.engine.AioFormat.compile(broken)
        assertTrue(compiled.diagnostics.any { it.contains("not valid JSON") })
        assertTrue(compiled.diagnostics.any { it.contains("not closed") })
        assertTrue(compiled.html.contains("<p>hi</p>"))
    }

    @Test
    fun fullHtmlMotionDocWithKindCommentIsNotStrippedByAioCompiler() {
        val lanternHtml = """
            <!DOCTYPE html>
            <!-- @kind motion -->
            <html lang="en">
            <head>
            <meta charset="UTF-8" />
            <meta name="viewport" content="width=device-width, initial-scale=1, viewport-fit=cover, user-scalable=no" />
            <meta name="aio-kind" content="motion" />
            <title>Lantern Tide</title>
            <style>
              html, body { width: 100%; height: 100%; margin: 0; background: #101830; overflow: hidden; }
              @font-face { font-family: "Test"; src: local("sans-serif"); }
              canvas { position: fixed; inset: 0; width: 100vw; height: 100vh; display: block; }
            </style>
            </head>
            <body>
            <canvas id="stage" aria-label="Lantern Tide animation"></canvas>
            <div class="caption">Lantern Tide</div>
            <script>
            (() => {
              const canvas = document.getElementById('stage');
              const ctx = canvas.getContext('2d');
              if (!ctx) return;
              window.addEventListener('aio:motion-play', () => {});
              function drawLantern() { ctx.fillRect(0, 0, 10, 10); }
              drawLantern();
            })();
            </script>
            </body>
            </html>
        """.trimIndent()

        assertTrue(!com.example.engine.AioFormat.isAioSource(lanternHtml))

        val project = LegacyHtmlNormalizer.buildLegacyBundle(
            kindRaw = "auto",
            title = "AIO Creation",
            subtitle = "",
            rawCode = lanternHtml,
            langHint = "aio"
        )
        assertEquals(CreationCategory.MOTION_GRAPHIC, project.category)
        assertEquals("Lantern Tide", project.title)
        assertTrue(LegacyHtmlNormalizer.isMotionStageHtml(project.htmlContent, project.category))
        assertTrue(project.htmlContent.contains("<canvas id=\"stage\""))
        assertTrue(project.htmlContent.contains("<div class=\"caption\">Lantern Tide</div>"))
        assertTrue(project.htmlContent.contains("function drawLantern()"))
        assertTrue(!project.htmlContent.contains("<canvas id=\"gameCanvas\">"))

        val extracted = com.example.engine.CreationLibraryHelper.extractCreationsFromMarkdown("```aio\n$lanternHtml\n```")
        assertEquals(1, extracted.size)
        assertTrue(!extracted.first().isAioScript)
        assertTrue(extracted.first().project.htmlContent.contains("function drawLantern()"))
        assertEquals(0, com.example.engine.CreationLibraryHelper.errorCount(extracted.first()))

        val report = com.example.engine.AioStaticValidator.validate(lanternHtml, "lantern.html")
        assertTrue("Expected HTML motion doc to pass static validation, got: ${report.issues}", report.passed)

        val fragmentWithComment = """
            <!-- @kind motion -->
            <style>canvas { width: 100%; height: 100%; }</style>
            <canvas id="stage"></canvas>
            <script>const c = document.getElementById('stage');</script>
        """.trimIndent()
        assertTrue(!com.example.engine.AioFormat.isAioSource(fragmentWithComment))

        val museLanternHtml = """
            <!DOCTYPE html>
            <!-- @kind motion -->
            <html lang="en">
            <head>
            <meta charset="UTF-8" />
            <meta name="aio-kind" content="motion" />
            <title>Lantern Tide — Muse Motion</title>
            <style>
              html, body { width: 100%; height: 100%; overflow: hidden; background: #101830; }
              #stage { width: 100vw; height: 100vh; display: flex; align-items: center; justify-content: center; }
            </style>
            </head>
            <body>
            <div id="stage"><canvas id="fallback-canvas"></canvas></div>
            <script>
            const Muse = window.Muse;
            const doc = { size: [720, 1280], scenes: [{ duration: 4.5, bg: '#101830', layers: [{ id: 'moon', solid: 'sphere', turn: 0.2, spin3d: 0.25 }, { id: 't', text: 'LANTERN', tall: true, misprint: 2, fill: 'halftone', keys: [{ at: 0, x: 100, ease: 'easeInOut' }] }] }] };
            const player = Muse.createPlayer(document.getElementById('stage'), doc, { autoplay: true });
            </script>
            </body>
            </html>
        """.trimIndent()
        assertTrue(!com.example.engine.AioFormat.isAioSource(museLanternHtml))
        val museProject = LegacyHtmlNormalizer.buildLegacyBundle("auto", "AIO Creation", "", museLanternHtml, langHint = "aio")
        assertEquals(CreationCategory.MOTION_GRAPHIC, museProject.category)
        assertTrue(LegacyHtmlNormalizer.isMotionStageHtml(museProject.htmlContent, museProject.category))
        assertTrue(museProject.htmlContent.contains("muse-motion.global.js"))
        assertTrue(museProject.htmlContent.contains("data-aio-shim=\"muse-hook\""))
        assertTrue(museProject.htmlContent.contains("function normDoc(doc)"))
        assertTrue(museProject.htmlContent.contains("<div id=\"stage\">"))
        assertTrue(museProject.htmlContent.contains("Muse.createPlayer"))
    }

    @Test
    fun paletteGeneratesAccessibleTokens() {
        val css = com.example.engine.AioPalette.fromSpec("#FF5A36 #FFC857 dark warm")
        assertNotNull(css)
        assertTrue(css!!.contains("color-scheme:dark"))
        assertTrue(css.contains("--accent:") && css.contains("--on-accent:"))
        assertNull(com.example.engine.AioPalette.fromSpec("dark warm"))
        listOf("#3D6BFF", "#FF5A36", "#22C55E", "#FACC15", "#111111", "#FFFFFF").forEach { accent ->
            listOf(true, false).forEach { dark ->
                val p = com.example.engine.AioPalette.derive(accent, null, dark, "tint")
                assertTrue(com.example.engine.AioPalette.contrast(p.getValue("text"), p.getValue("bg")) >= 12.0)
                assertTrue(com.example.engine.AioPalette.contrast(p.getValue("muted"), p.getValue("bg")) >= 4.5)
                assertTrue(com.example.engine.AioPalette.contrast(p.getValue("accent"), p.getValue("bg")) >= 3.0)
            }
        }
    }

    @Test
    fun kitLoadsOnlyWhenUsed() {
        assertEquals("", com.example.engine.AioKit.bundleFor(emptyList(), "document.title = 'x'"))
        val withStore = com.example.engine.AioKit.bundleFor(emptyList(), "const s = aio.store('k', {})")
        assertTrue(withStore.contains("aio.store ="))
        assertTrue(!withStore.contains("aio.charts ="))
        val all = com.example.engine.AioKit.bundleFor(listOf("all"), "")
        assertTrue(all.contains("aio.charts =") && all.contains("aio.router ="))
        assertEquals(listOf("nope"), com.example.engine.AioKit.unknown(listOf("store", "nope")))
    }

    @Test
    fun aioScriptWiresPaletteAndKit() {
        val src = "@kind app\n@palette #D9480F light warm\n<ui><div id=\"a\"></div></ui>\n<logic>aio.toast('hi')</logic>"
        val compiled = com.example.engine.AioFormat.compile(src)
        assertTrue(compiled.html.contains("--on-accent:"))
        assertTrue(compiled.html.contains("aio.toast ="))
        assertTrue(compiled.diagnostics.isEmpty())
    }

    @Test
    fun lintCatchesCutOffAndBrokenCode() {
        val lint = com.example.engine.AioLint
        assertNull(lint.balance("const a = [1, 2, 3].map(x => `n\${x * 2}`);"))
        assertNull(lint.balance("const r = /[()]\\/+/g; const s = \"}\"; // {"))
        assertTrue(lint.balance("function f() { if (a) { return 1;")!!.contains("cut off"))
        assertTrue(lint.balance("const s = 'abc")!!.contains("not closed"))
        assertTrue(lint.balance("a = (1 + 2));")!!.contains("Unexpected"))
    }

    @Test
    fun lintFlagsMissingIdsAndHandlers() {
        val findings = com.example.engine.AioLint.check(
            "<div id=\"app\"></div><button onclick=\"save()\">Go</button>",
            "document.getElementById('apps').textContent = 'x';"
        )
        assertTrue(findings.any { it.message.contains("#apps") })
        assertTrue(findings.any { it.message.contains("save()") })
        val clean = com.example.engine.AioLint.check(
            "<div id=\"app\"></div><button onclick=\"save()\">Go</button>",
            "function save() { document.getElementById('app').textContent = 'x'; }"
        )
        assertTrue(clean.none { it.severity == com.example.engine.LintSeverity.ERROR })
    }

    @Test
    fun brokenAioScriptGetsARepairPrompt() {
        val broken = "@kind app\n<ui><div id=\"a\"></div></ui>\n<logic>function f() { if (1) {</logic>"
        val project = LegacyHtmlNormalizer.buildLegacyBundle("auto", "", "", broken)
        val repair = project.repairPrompt
        assertNotNull(repair)
        assertTrue(repair!!.contains("COMPLETE corrected file"))
        assertTrue(repair.contains("cut off"))
        val fine = LegacyHtmlNormalizer.buildLegacyBundle("auto", "", "", "@kind app\n<ui><p>hi</p></ui>\n<logic>let a = 1;</logic>")
        assertNull(fine.repairPrompt)
    }

    private val badGame = """
        <!DOCTYPE html><html><head><title>City Drive</title>
        <style>body{margin:0;background:#1b2433;color:#fff;font-family:sans-serif}#score{font-size:48px}</style></head>
        <body><canvas id="c"></canvas><div id="score">Score: 0</div><div id="fps">FPS: 60 x: 0 y: 0</div>
        <script>
        const ctx=document.getElementById('c').getContext('2d');
        function loop(){ctx.fillStyle='#223';ctx.fillRect(0,0,9,9);ctx.fillStyle='#445';ctx.fillRect(1,1,9,9);ctx.fillStyle='blue';ctx.fillRect(2,2,9,9);
        if(1>2){alert('Game Over!')}requestAnimationFrame(loop)}loop();
        </script></body></html>
    """.trimIndent()

    @Test
    fun studioBarFlagsAPrototypeGame() {
        val report = com.example.engine.AioStudioBar.evaluate(badGame, CreationCategory.GAME)
        assertEquals(com.example.engine.StudioTier.PROTOTYPE, report.tier)
        val titles = report.gaps.map { it.title }
        assertTrue("No title or main menu" in titles)
        assertTrue("No pause" in titles)
        assertTrue("Flat placeholder art" in titles)
        assertTrue("Completely silent" in titles)
        val push = com.example.engine.AioStudioBar.pushPrompt(report)
        assertTrue(push.contains("COMPLETE IT"))
        assertTrue(push.contains("COMPLETE updated file"))
    }

    @Test
    fun studioBarAdaptsToTheKindOfCreation() {
        val calculator = "<!DOCTYPE html><html><head><title>Calc</title><style>:root{--a:1;--b:2;--c:3;--d:4;--e:5;--f:6}button{min-height:44px;transition:transform .1s}button:active{transform:scale(.95)}h1{font-size:2rem}p{font-size:1rem}small{font-size:.8rem}b{font-size:1.4rem}body{font-family:Georgia,serif;box-shadow:0 1px 2px #000,0 2px 6px #000,0 8px 20px #000}</style></head><body><main><h1>Calc</h1><button aria-label=\"Add\">+</button></main><script>const a=1;</script></body></html>"
        val report = com.example.engine.AioStudioBar.evaluate(calculator, CreationCategory.MINI_APP)
        assertTrue(report.gaps.none { it.title == "No title or main menu" || it.title == "No pause" })
        assertTrue(report.skipped.contains("No title or main menu"))
    }

    @Test
    fun refinementsExistForEveryKind() {
        CreationCategory.values().forEach { assertTrue(com.example.engine.AioCreationCatalog.refinements(it).size >= 4) }
        assertTrue(com.example.engine.AioCreationCatalog.refinements(CreationCategory.GAME).any { it.first == "Juice it up" })
    }
}
