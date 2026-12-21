package com.example

import android.content.Context
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.ai.CatalogModel
import com.example.ai.ModelCapability
import com.example.ai.PromptInjectionBuilder
import com.example.ai.ProviderId
import com.example.core.AioContainer
import com.example.data.local.AioDatabase
import com.example.data.local.LocalSourceArtifactEntity
import com.example.engine.AioApkBuilderAndSigner
import com.example.engine.AioAuthEventBus
import com.example.engine.AioIconStudioEngine
import com.example.engine.AioToolExecutor
import com.example.engine.AioToolInvocation
import com.example.engine.AioToolRegistry
import com.example.engine.CreationCategory
import com.example.engine.BinaryManifestPatcher
import com.example.engine.ToolCategory
import com.example.engine.WebViewBridgeSecurity
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.ZipInputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class TrdV12OverhaulTest {

    @Test
    fun `prompt injection builder adapts xml for claude vs markdown context for gemini and extracts roadmap`() {
        val claudeModel = CatalogModel(
            id = "claude-sonnet-4",
            providerId = ProviderId.ANTHROPIC,
            displayName = "Claude Sonnet 4",
            description = "Anthropic coding model",
            contextLength = 200_000,
            promptPricePerMillion = 3.0,
            completionPricePerMillion = 15.0,
            isFree = false,
            capabilities = setOf(ModelCapability.TEXT, ModelCapability.CODING)
        )
        val geminiModel = CatalogModel(
            id = "gemini-3.8-flash",
            providerId = ProviderId.GEMINI,
            displayName = "Gemini 3.8 Flash",
            description = "Google Gemini",
            contextLength = 1_000_000,
            promptPricePerMillion = 0.0,
            completionPricePerMillion = 0.0,
            isFree = true,
            capabilities = setOf(ModelCapability.TEXT, ModelCapability.CODING)
        )

        assertTrue(PromptInjectionBuilder.isAnthropicModel(claudeModel))
        assertFalse(PromptInjectionBuilder.isAnthropicModel(geminiModel))

        val claudePrompt = PromptInjectionBuilder.buildCodingPrompt(
            model = claudeModel,
            identityName = "AIO",
            autoApproveEnabled = true,
            activeSourceLabel = "solar_sim.html",
            activeSourceContent = "<html><body><h1>Solar</h1></body></html>"
        )
        assertTrue(claudePrompt.indexOf("<documents>") in 0 until claudePrompt.indexOf("<role>"))
        assertTrue(claudePrompt.contains("Auto-Approve Status: ENABLED"))
        assertTrue(claudePrompt.contains("window.AIOBridge.callNative()"))

        val geminiPrompt = PromptInjectionBuilder.buildCodingPrompt(
            model = geminiModel,
            identityName = "AIO",
            autoApproveEnabled = false,
            activeSourceLabel = "solar_sim.html",
            activeSourceContent = "<html><body><h1>Solar</h1></body></html>"
        )
        assertTrue(geminiPrompt.indexOf("<context>") in 0 until geminiPrompt.indexOf("<task>"))
        assertTrue(geminiPrompt.contains("Auto-Approve Status: DISABLED"))

        val rawResponse = """
            Analyzing architecture...
            ```json
            {"roadmap": ["Design UI shell", "Wire AIOBridge sensors", "Verify APK permissions"]}
            ```
            Ready to build.
        """.trimIndent()
        val steps = PromptInjectionBuilder.extractRoadmapSteps(rawResponse)
        assertEquals(
            listOf("Design UI shell", "Wire AIOBridge sensors", "Verify APK permissions"),
            steps
        )
        val stripped = PromptInjectionBuilder.stripRoadmapJsonBlocks(rawResponse)
        assertFalse(stripped.contains("\"roadmap\""))
        assertTrue(stripped.contains("Ready to build."))
    }

    @Test
    fun `auto approve os prompt gate permits autonomous tools and blocks os prompts`() {
        assertFalse(AioToolRegistry.requiresOsPromptGate("web_search"))
        assertFalse(AioToolRegistry.requiresOsPromptGate("read_local_source"))
        assertFalse(AioToolRegistry.requiresOsPromptGate("codespace_exec"))
        assertFalse(AioToolRegistry.requiresOsPromptGate("device_diagnostics"))

        assertTrue(AioToolRegistry.requiresOsPromptGate("install_apk"))
        assertTrue(AioToolRegistry.requiresOsPromptGate("request_permission"))
        assertTrue(AioToolRegistry.requiresOsPromptGate("maps_directions"))
    }

    @Test
    fun `bounded read_local_source reads 200 lines max per call and reports EOF marker`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val container = AioContainer.getInstance(context)
        val artifactId = "art_test_260_lines"
        val bigSource = (1..260).joinToString("\n") { "const line_$it = $it;" }

        container.database.localSourceArtifactDao().upsert(
            LocalSourceArtifactEntity(
                id = artifactId,
                conversationId = "conv_test_bounds",
                label = "large_paste.ts",
                language = "ts",
                content = bigSource,
                lineCount = 260,
                charCount = bigSource.length
            )
        )

        val executor = AioToolExecutor(container)
        val firstSlice = executor.executeReadTool(
            invocation = AioToolInvocation(
                toolName = "read_local_source",
                category = ToolCategory.READ,
                title = "Read slice 1",
                subtitle = "",
                rawJson = """{"target":"pasted_text","artifact_id":"$artifactId","start_line":1,"end_line":250}"""
            ),
            conversationId = "conv_test_bounds"
        )
        assertTrue(firstSlice.success)
        assertTrue(firstSlice.outputForModel.contains("lines=1-200 of 260"))
        assertTrue(firstSlice.outputForModel.contains("200 | const line_200 = 200;"))
        assertFalse(firstSlice.outputForModel.contains("201 | const line_201"))
        assertTrue(firstSlice.outputForModel.contains("[More lines available: L201-260]"))

        val finalSlice = executor.executeReadTool(
            invocation = AioToolInvocation(
                toolName = "read_local_source",
                category = ToolCategory.READ,
                title = "Read slice 2",
                subtitle = "",
                rawJson = """{"target":"pasted_text","artifact_id":"$artifactId","start_line":201,"end_line":260}"""
            ),
            conversationId = "conv_test_bounds"
        )
        assertTrue(finalSlice.success)
        assertTrue(finalSlice.outputForModel.contains("lines=201-260 of 260"))
        assertTrue(finalSlice.outputForModel.contains("[EOF - reached end of file at line 260]"))
    }

    @Test
    fun `in memory room database supports local source artifact dao and schema version 6`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AioDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            db.localSourceArtifactDao().upsert(
                LocalSourceArtifactEntity(
                    id = "mem_art_1",
                    conversationId = "mem_conv",
                    label = "app.js",
                    language = "js",
                    content = "console.log('ok');",
                    lineCount = 1,
                    charCount = 18
                )
            )
            val fetched = db.localSourceArtifactDao().getById("mem_art_1")
            assertNotNull(fetched)
            assertEquals("app.js", fetched?.label)
        } finally {
            db.close()
        }
    }

    @Test
    fun `webview bridge security enforces origin allowlist and parses payloads safely`() {
        assertTrue(WebViewBridgeSecurity.isAllowedBridgeOrigin(Uri.parse("https://aio.local")))
        assertTrue(WebViewBridgeSecurity.isAllowedBridgeOrigin(Uri.parse("https://stage.aio.local")))
        assertTrue(WebViewBridgeSecurity.isAllowedBridgeOrigin(Uri.parse("https://aio.ark.local:443")))

        assertFalse(WebViewBridgeSecurity.isAllowedBridgeOrigin(Uri.parse("http://aio.local")))
        assertFalse(WebViewBridgeSecurity.isAllowedBridgeOrigin(Uri.parse("https://evil.com")))
        assertFalse(WebViewBridgeSecurity.isAllowedBridgeOrigin(Uri.parse("https://aio.local:8443")))
        assertFalse(WebViewBridgeSecurity.isAllowedBridgeOrigin(Uri.parse("file:///android_asset/aio_app.html")))
        assertFalse(WebViewBridgeSecurity.isAllowedBridgeOrigin(null))

        val parsed = WebViewBridgeSecurity.parseBridgeMessage("""{"id":"42","method":"vibrate","args":{"ms":25}}""")
        assertNotNull(parsed)
        assertEquals("42", parsed!!.id)
        assertEquals("vibrate", parsed.method)
        assertEquals(25, parsed.args.getInt("ms"))

        assertNull(WebViewBridgeSecurity.parseBridgeMessage("not json"))
        assertNull(WebViewBridgeSecurity.parseBridgeMessage("""{"id":"1"}"""))
    }

    @Test
    fun `sign out clears web auth data and broadcasts sign out event`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val avatar = File(context.filesDir, "google_avatar_testuser.jpg").apply { writeText("stub") }
        assertTrue(avatar.exists())

        val eventDeferred = async(start = CoroutineStart.UNDISPATCHED) { AioAuthEventBus.signOutEvents.first() }
        AioAuthEventBus.clearWebAuthData(context)
        val ts = withTimeout(5_000L) { eventDeferred.await() }

        assertTrue(ts > 0L)
        assertFalse("Cached avatar file should be deleted on sign-out", avatar.exists())
    }

    @Test
    fun `apk builder detects play compliant permissions and patches binary manifest without corrupting axml`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val geoCameraHtml = """
            <!doctype html><html><body>
            <script>
              navigator.geolocation.getCurrentPosition(() => {});
              AIO.camera.capture();
              AIO.audio.playBeep();
              window.AIOBridge.callNative('deviceFlashlight', { on: true });
            </script>
            </body></html>
        """.trimIndent()

        val detected = AioApkBuilderAndSigner.detectRequiredPermissions(geoCameraHtml)
        assertTrue(detected.contains("android.permission.ACCESS_FINE_LOCATION"))
        assertTrue(detected.contains("android.permission.ACCESS_COARSE_LOCATION"))
        assertTrue(detected.contains("android.permission.CAMERA"))
        assertTrue(detected.contains("android.permission.MODIFY_AUDIO_SETTINGS"))
        assertTrue(detected.contains("android.permission.FLASHLIGHT"))
        assertFalse(detected.any { it.contains("READ_EXTERNAL_STORAGE") || it.contains("READ_MEDIA_") })

        val design = AioIconStudioEngine.autoDesignForCreation("Geo Scout", CreationCategory.UTILITY_DASHBOARD, geoCameraHtml)
        val layers = AioIconStudioEngine.renderAdaptiveLayers(design, size = 192)
        val iconBundle = layers.toPngBundle()
        layers.recycleAll()

        val apkOut = File(context.cacheDir, "test_geo_scout.apk").apply { delete() }
        try {
            val buildResult = AioApkBuilderAndSigner.buildSignAndVerifyApk(
                context = context,
                title = "Geo Scout",
                contentHash = "geo987654",
                compiledHtml = geoCameraHtml,
                iconBundle = iconBundle,
                overrideApkOut = apkOut
            )
            assertTrue("APK build failed: ${buildResult.exceptionOrNull()?.message}", buildResult.isSuccess)
            val artifact = buildResult.getOrThrow()
            assertTrue(artifact.signatureVerified)

            var manifestBytes = ByteArray(0)
            ZipInputStream(ByteArrayInputStream(artifact.apkFile.readBytes())).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    if (entry.name == "AndroidManifest.xml") {
                        manifestBytes = zis.readBytes()
                        break
                    }
                    entry = zis.nextEntry
                }
            }
            assertTrue(manifestBytes.size > 100)
            val totalSizeHeader = ByteBuffer.wrap(manifestBytes).order(ByteOrder.LITTLE_ENDIAN).getInt(4)
            assertEquals(manifestBytes.size, totalSizeHeader)

            val (pkg, label) = BinaryManifestPatcher.inspectManifestPackageAndLabel(manifestBytes)
            assertEquals(artifact.packageName, pkg)
            assertEquals("Geo Scout", label)

            val perms = BinaryManifestPatcher.inspectManifestPermissions(manifestBytes)
            assertTrue(perms.contains("android.permission.INTERNET"))
            assertTrue(perms.contains("android.permission.ACCESS_FINE_LOCATION"))
            assertTrue(perms.contains("android.permission.ACCESS_COARSE_LOCATION"))
            assertTrue(perms.contains("android.permission.MODIFY_AUDIO_SETTINGS"))
            assertTrue(perms.contains("android.permission.FLASHLIGHT"))
            assertEquals(perms.distinct().size, perms.size)
        } finally {
            apkOut.delete()
        }
    }
}
