package com.example

import com.example.engine.ArkAuditEngine
import com.example.engine.ArkProjectBundler
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ArkProjectBundlerTest {

    @Test
    fun `rewriteBareModuleImportsToLocalVendor resolves CDN Three_js URLs and roundtrips cleanly for export`() {
        val rawHtml = """
            <!DOCTYPE html>
            <html>
            <head><title>3D World</title></head>
            <body>
              <canvas id="c"></canvas>
              <script type="module">
                import * as THREE from 'https://unpkg.com/three@0.170.0/build/three.module.min.js';
                import { OrbitControls } from 'https://cdn.jsdelivr.net/npm/three@0.170.0/examples/jsm/controls/OrbitControls.js';
                console.log(THREE.REVISION, OrbitControls);
              </script>
            </body>
            </html>
        """.trimIndent()

        val local = ArkProjectBundler.rewriteBareModuleImportsToLocalVendor(rawHtml)
        assertTrue(local.contains("https://aio.ark.local/vendor/three/three.module.min.js"))
        assertTrue(local.contains("https://aio.ark.local/vendor/three/jsm/controls/OrbitControls.js"))

        val exported = ArkProjectBundler.rewriteLocalVendorToCdnForExport(local)
        assertFalse(exported.contains("https://aio.ark.local/"))
        assertTrue(exported.contains("https://cdn.jsdelivr.net/npm/three@0.170.0/build/three.module.min.js"))
    }

    @Test
    fun `injectSafeAreaCssIfMissing adds viewport-fit cover and top HUD safe-area inset guard`() {
        val rawHtml = """
            <!DOCTYPE html>
            <html>
            <head><meta name="viewport" content="width=device-width, initial-scale=1.0"></head>
            <body><div class="hud">Score: 0</div></body>
            </html>
        """.trimIndent()

        val patched = ArkProjectBundler.injectSafeAreaCssIfMissing(rawHtml)
        assertTrue(patched.contains("viewport-fit=cover"))
        assertTrue(patched.contains("data-aio-runtime=\"safe-area\""))
        assertTrue(patched.contains("env(safe-area-inset-top"))
    }

    @Test
    fun `auditHtmlGame catches JS reserved-word identifiers and unmapped bare module imports`() {
        val brokenHtml = """
            <!DOCTYPE html>
            <html>
            <body>
              <script type="module">
                import * as THREE from 'three';
                const interface = 'bad-identifier';
                console.log(THREE, interface);
              </script>
            </body>
            </html>
        """.trimIndent()

        val report = ArkAuditEngine.auditHtmlGame(brokenHtml)
        assertFalse(report.passed)
        assertTrue(report.issues.any { it.ruleId == "js-reserved-word" })
        assertTrue(report.issues.any { it.ruleId == "bare-module-import" })
    }
}
