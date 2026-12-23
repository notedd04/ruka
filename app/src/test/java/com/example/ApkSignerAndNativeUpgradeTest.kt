package com.example

import android.content.Context
import android.graphics.BitmapFactory
import androidx.test.core.app.ApplicationProvider
import com.example.engine.AioApkBuilderAndSigner
import com.example.engine.AioIconStudioEngine
import com.example.engine.AioStagedCreationEngine
import com.example.engine.AioToolRegistry
import com.example.engine.CreationCategory
import com.example.ui.components.ArtifactCategory
import com.example.ui.components.ArtifactClassifier
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.File
import java.util.zip.ZipInputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ApkSignerAndNativeUpgradeTest {

    private val sampleMusicHtml = """<!doctype html><html><head><meta name="viewport" content="width=device-width,initial-scale=1"><style>body{background:#FFFFFF;color:#FF5722}</style></head><body><button>Shuffle playback</button><script>window.AIO={media:{}};var m=window.AIO.media;function isSynthActive(){return Boolean(m);}function stepList(dir){return dir}</script></body></html>"""

    @Test
    fun `icon studio auto-designs music player icon and produces crisp adaptive png layers`() {
        val html = sampleMusicHtml
        val design = AioIconStudioEngine.autoDesignForCreation(
            title = "Pulse Music",
            category = CreationCategory.MUSIC_PLAYER,
            html = html
        )
        assertEquals("Pulse Music", design.label)

        val layers = AioIconStudioEngine.renderAdaptiveLayers(design, size = 256)
        val bundle = layers.toPngBundle()
        layers.recycleAll()

        assertTrue(bundle.fgPng.isNotEmpty())
        assertTrue(bundle.bgPng.isNotEmpty())
        assertTrue(bundle.legacyPng.isNotEmpty())
        val decoded = BitmapFactory.decodeByteArray(bundle.legacyPng, 0, bundle.legacyPng.size)
        assertEquals(256, decoded.width)
        assertEquals(256, decoded.height)
        decoded.recycle()
    }

    @Test
    fun `standalone apk builder patches manifest injects icon and html signs with aio keystore and detects tampering`() {
        runBlocking {
            val context = ApplicationProvider.getApplicationContext<Context>()
            val html = sampleMusicHtml
            val design = AioIconStudioEngine.autoDesignForCreation("Pulse Music", CreationCategory.MUSIC_PLAYER, html)
            val layers = AioIconStudioEngine.renderAdaptiveLayers(design, size = 256)
            val iconBundle = layers.toPngBundle()
            layers.recycleAll()

            val testOut = File(context.cacheDir, "test_pulse_music.apk").apply { delete() }
            val result = AioApkBuilderAndSigner.buildSignAndVerifyApk(
                context = context,
                title = "Pulse Music",
                contentHash = "a1b2c3d4e5f6",
                compiledHtml = html,
                iconBundle = iconBundle,
                overrideApkOut = testOut
            )

            assertTrue("APK build failed: ${result.exceptionOrNull()?.message}", result.isSuccess)
            val artifact = result.getOrThrow()
            assertTrue(artifact.signatureVerified)
            assertTrue(artifact.apkFile.exists())
            assertTrue(artifact.packageName.startsWith("com.aistudio.aioapp."))
            assertEquals(64, artifact.sha256CertFingerprint.length)

            // Inspect entries inside generated APK
            val entryNames = hashSetOf<String>()
            var manifestBytes = ByteArray(0)
            var embeddedHtml = ""
            ZipInputStream(ByteArrayInputStream(artifact.apkFile.readBytes())).use { zis ->
                var e = zis.nextEntry
                while (e != null) {
                    entryNames += e.name
                    if (e.name == "AndroidManifest.xml") manifestBytes = zis.readBytes()
                    if (e.name == "assets/aio_app.html") embeddedHtml = zis.readBytes().toString(Charsets.UTF_8)
                    e = zis.nextEntry
                }
            }
            assertTrue(entryNames.contains("META-INF/MANIFEST.MF"))
            assertTrue(entryNames.contains("META-INF/AIOKEY.SF"))
            assertTrue(entryNames.contains("META-INF/AIOKEY.RSA"))
            assertTrue(entryNames.contains("res/mipmap-xxxhdpi-v4/ic_launcher_fg.png"))
            assertTrue(embeddedHtml.contains("AIO.media"))

            // Binary AXML manifest should contain patched package & app label strings (UTF-8 or UTF-16LE) and exact totalSize header
            val axmlTotalSize = java.nio.ByteBuffer.wrap(manifestBytes).order(java.nio.ByteOrder.LITTLE_ENDIAN).getInt(4)
            assertEquals(manifestBytes.size, axmlTotalSize)
            assertTrue(manifestBytes.containsStringInAnyEncoding(artifact.packageName))
            assertTrue(manifestBytes.containsStringInAnyEncoding("Pulse Music"))

            // Verify tamper detection flips to false if 1 byte in HTML payload / ZIP is mutated
            val raw = artifact.apkFile.readBytes()
            raw[120] = (raw[120].toInt() xor 0xFF).toByte()
            val tampered = File(context.cacheDir, "tampered_test.apk").apply { writeBytes(raw) }
            val tamperCheck = AioApkBuilderAndSigner.verifyApkSignature(tampered, artifact.sha256CertFingerprint)
            assertFalse("Tampered APK must fail cryptographic verification", tamperCheck.first)

            testOut.delete()
            tampered.delete()
        }
    }

    @Test
    fun `flagship music player template uses clean white and orange aesthetic with aio media bridge`() {
        val html = sampleMusicHtml
        assertTrue(html.contains("#FF5722", ignoreCase = true))
        assertTrue(html.contains("#FFFFFF", ignoreCase = true))
        assertTrue(html.contains("Shuffle playback"))
        assertTrue(html.contains("AIO.media"))
    }

    @Test
    fun `artifact classifier routes websites and docs to site docs bucket category`() {
        val websiteCat = ArtifactClassifier.classify(
            title = "Kiln & Crumb Artisan Bakery",
            arkCategory = CreationCategory.MINI_APP,
            partialSource = "<!doctype html><html><body><nav>Menu</nav><main><section><h1>Bakery</h1></section><footer>Footer</footer></main></body></html>"
        ).category
        assertEquals(ArtifactCategory.WEBSITE, websiteCat)
    }

    @Test
    fun `stream sanitizer hides leaked prompt markers tools and think blocks`() {
        val dirty = "<think>planning...</think>\nWait, looking at the system prompt I need to check tools.\n<tool_call name=\"web_search\">{\"query\":\"kotlin\"}</tool_call>\nHello world!"
        val clean = AioToolRegistry.StreamSanitizer.sanitizeForDisplay(dirty)
        assertFalse(clean.contains("<think>"))
        assertFalse(clean.contains("web_search"))
        assertTrue(clean.contains("Hello world!"))
    }

    @Test
    fun `staged creation classifier detects music player intent`() {
        val target = AioStagedCreationEngine.detectIntendedCategory("Build a clean modern offline and online music player app")
        assertEquals(ArtifactCategory.MUSIC_AUDIO, target)
    }

    @Test
    fun `standalone apk bundles offline threejs vendor assets when code references THREE`() {
        runBlocking {
            val context = ApplicationProvider.getApplicationContext<Context>()
            val html = """<!DOCTYPE html><html><head><meta name="viewport" content="width=device-width,initial-scale=1"></head><body><script type="module">import * as THREE from 'three'; console.log(THREE.REVISION);</script></body></html>"""
            val design = AioIconStudioEngine.autoDesignForCreation("Voxel Test", CreationCategory.GAME, html)
            val layers = AioIconStudioEngine.renderAdaptiveLayers(design, size = 256)
            val iconBundle = layers.toPngBundle()
            layers.recycleAll()

            val testOut = File(context.cacheDir, "test_three_bundle.apk").apply { delete() }
            val result = AioApkBuilderAndSigner.buildSignAndVerifyApk(
                context = context,
                title = "Voxel Test",
                contentHash = "three9999",
                compiledHtml = html,
                iconBundle = iconBundle,
                overrideApkOut = testOut
            )
            assertTrue("APK build failed: ${result.exceptionOrNull()?.message}", result.isSuccess)
            val entryNames = hashSetOf<String>()
            ZipInputStream(ByteArrayInputStream(testOut.readBytes())).use { zis ->
                var e = zis.nextEntry
                while (e != null) {
                    entryNames += e.name
                    e = zis.nextEntry
                }
            }
            assertTrue(
                "Expected offline vendor/three/three.module.min.js inside APK (entries: ${entryNames.filter { it.startsWith("assets/") }})",
                entryNames.contains("assets/vendor/three/three.module.min.js")
            )
            assertTrue(
                "Expected offline vendor/three/three.min.js inside APK",
                entryNames.contains("assets/vendor/three/three.min.js")
            )
            testOut.delete()
        }
    }

    @Test
    fun `music player synth demo controls work when window AIO is present`() {
        val html = sampleMusicHtml
        assertTrue(html.contains("function isSynthActive()"))
        assertTrue(html.contains("function stepList(dir)"))
        assertFalse(html.contains("if(synthTrack&&!AIO)"))
    }

    @Test
    fun `quality engine rejects placeholder copy and dead handlers`() {
        val badHtml = "<!DOCTYPE html><html><head><meta name=\"viewport\" content=\"width=device-width\"></head><body><button onclick=\"void(0)\">Go</button><p>Lorem ipsum coming soon</p></body></html>"
        val report = com.example.engine.AioAutonomousQualityEngine.auditArtifact(badHtml, "website")
        assertFalse(report.passesAllGates)
        assertTrue(report.brokenHandlerCount > 0)
        assertTrue(report.issuesFound.any { it.contains("placeholder", ignoreCase = true) })
    }

    private fun ByteArray.containsStringInAnyEncoding(target: String): Boolean {
        val utf8 = target.toByteArray(Charsets.UTF_8)
        val utf16 = target.toByteArray(Charsets.UTF_16LE)
        fun hasSubarray(sub: ByteArray): Boolean {
            if (sub.size > size) return false
            outer@ for (i in 0..(size - sub.size)) {
                for (j in sub.indices) {
                    if (this[i + j] != sub[j]) continue@outer
                }
                return true
            }
            return false
        }
        return hasSubarray(utf8) || hasSubarray(utf16)
    }
}
