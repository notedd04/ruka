package com.example

import com.example.engine.AioFormat
import com.example.engine.AioLint
import com.example.engine.AioStaticValidator
import com.example.engine.CodeSyntaxAuditor
import com.example.engine.LegacyHtmlNormalizer
import com.example.engine.LintSeverity
import com.example.engine.ProjectAssetPackager
import com.example.engine.ProjectFileSpec
import com.example.engine.ProjectWebViewLoader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LegacyDeepDiveRegressionTest {

    @Test
    fun codeSyntaxAuditor_preservesAsUppercaseInsideStringsAndComments() {
        val js = """
            const label = "Save as Draft";
            const exportLabel = 'Export as PNG';
            // act as Admin
            const tpl = `Play as Guest`;
            console.log(label, exportLabel, tpl);
        """.trimIndent()

        assertFalse("Plain JS strings containing 'as Title' must not look like TypeScript", CodeSyntaxAuditor.looksLikeTypeScript(js))
        val out = CodeSyntaxAuditor.transpileTypeScriptToJs(js)
        assertTrue(out.contains("\"Save as Draft\""))
        assertTrue(out.contains("'Export as PNG'"))
        assertTrue(out.contains("`Play as Guest`"))
    }

    @Test
    fun codeSyntaxAuditor_stripsRealTypeScriptWhileKeepingStringLiterals() {
        val ts = """
            interface User { name: string; }
            const btnLabel: string = "Save as Draft";
            const user = raw as User;
        """.trimIndent()

        assertTrue(CodeSyntaxAuditor.looksLikeTypeScript(ts))
        val out = CodeSyntaxAuditor.transpileTypeScriptToJs(ts)
        assertTrue(out.contains("\"Save as Draft\""))
        assertFalse(out.contains("interface User"))
        assertFalse(out.contains(" as User"))
    }

    @Test
    fun legacyHtmlNormalizer_insertsShimBeforeBodyAndHandlesViewportAttrOrderAndJsonScript() {
        val html = """
            <!doctype html>
            <html>
            <head>
            <meta content="width=device-width,initial-scale=1" name="viewport">
            <script type="application/json">{"label":"Save as Draft"}</script>
            </head>
            <body>
            <div id="app">$100</div>
            </body>
            </html>
        """.trimIndent()

        val result = LegacyHtmlNormalizer.ensurePlayableHtml(html)
        assertTrue(result.contains("viewport-fit=cover"))
        assertTrue(result.contains("{\"label\":\"Save as Draft\"}"))
        assertTrue(result.contains("$100"))
        assertTrue(result.contains("window.__aioDispatchKey"))
        val shimIdx = result.indexOf("data-aio-shim=\"runtime\"")
        val closeBodyIdx = result.indexOf("</body>", ignoreCase = true)
        assertTrue("Runtime shim must not be inserted after </body>", shimIdx < closeBodyIdx)
    }

    @Test
    fun projectAssetPackager_preservesModuleTypeAioNativesAndExactPathSuffix() {
        val specs = listOf(
            ProjectFileSpec(
                path = "src/index.html",
                language = "html",
                content = """
                    <!doctype html>
                    <html>
                    <head><link rel="stylesheet" href="./style.css"></head>
                    <body><canvas id="c"></canvas><script type="module" src="./main.js"></script></body>
                    </html>
                """.trimIndent()
            ),
            ProjectFileSpec(
                path = "src/mystyle.css",
                language = "css",
                content = "body{background:red;}"
            ),
            ProjectFileSpec(
                path = "src/style.css",
                language = "css",
                content = "body{background:blue;}"
            ),
            ProjectFileSpec(
                path = "src/main.js",
                language = "js",
                content = "import { hello } from './util.js'; console.log(hello());"
            )
        )

        val bundled = ProjectAssetPackager.bundleSpecs(specs, "ModTest")
        assertTrue("Exact style.css must win over mystyle.css", bundled.project.htmlContent.contains("background:blue"))
        assertFalse("mystyle.css must not be erroneously inlined", bundled.project.htmlContent.contains("background:red"))
        assertTrue("Inlined module script must retain type=\"module\"", bundled.project.htmlContent.contains("<script type=\"module\">"))

        val aioBundle = ProjectAssetPackager.bundleSpecs(
            listOf(
                ProjectFileSpec(
                    path = "src/app.aio",
                    language = "aio",
                    content = """
                        @kind game
                        @title NativeKeep
                        <ui><canvas id="gameCanvas"></canvas></ui>
                        <logic>console.log('hi');</logic>
                        <native lang="kotlin" file="KeepMe.kt">class KeepMe</native>
                    """.trimIndent()
                )
            ),
            "NativeKeep"
        )
        assertTrue("Bundled .aio must retain nativeFiles", aioBundle.project.nativeFiles.containsKey("KeepMe.kt"))
    }

    @Test
    fun aioFormat_doesNotTruncateUiOrLogicWhenNestedStyleAppears() {
        val aio = """
            @kind app
            @title NestedStyle
            <ui>
              <style>.card{color:white;}</style>
              <div id="ok">Ready</div>
            </ui>
            <logic>
              const s = `<style>.dyn{color:red;}</style>`;
              const el = document.getElementById('ok');
              if (el) el.textContent = s;
            </logic>
        """.trimIndent()

        val compiled = AioFormat.compile(aio)
        val errors = compiled.lint.filter { it.severity == LintSeverity.ERROR }
        assertTrue("Expected zero errors for nested <style>, got: $errors", errors.isEmpty())
        assertTrue(compiled.html.contains("id=\"ok\""))
        assertTrue(compiled.html.contains(".dyn{color:red;}"))
    }

    @Test
    fun aioLint_ignoresDataIdDuplicatesCommentedScriptAndGlobalThisDefs() {
        val html = """
            <!doctype html>
            <html>
            <head><!-- <script>unclosed comment --></head>
            <body>
              <button data-id="row" onclick="handleTap()">A</button>
              <button data-id="row">B</button>
              <script>
                globalThis.handleTap = function() { return "line1 \
                line2"; };
              </script>
            </body>
            </html>
        """.trimIndent()

        val errors = AioLint.checkHtml(html).filter { it.severity == LintSeverity.ERROR }
        assertTrue("Expected zero false-positive errors, got: $errors", errors.isEmpty())

        val validator = AioStaticValidator.validate(
            "test.html",
            """<!doctype html><html><head></head><body><script>const s = '<style>';</script></body></html>"""
        )
        assertTrue("JS string '<style>' must not trigger UNCLOSED_STYLE", validator.passed)
    }

    @Test
    fun projectWebViewLoader_corsHeadersLowercaseSlug() {
        val headers = ProjectWebViewLoader.corsHeadersForSlug("MyGame")
        assertEquals("https://p-mygame.aio.local", headers["Access-Control-Allow-Origin"])
    }
}
