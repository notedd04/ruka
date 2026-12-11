package com.example

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.example.ai.CatalogModel
import com.example.ai.ModelCapability
import com.example.ai.ProviderId
import com.example.ai.RefusalDetector
import com.example.core.security.GoogleWorkspaceClient
import com.example.core.security.GoogleWorkspaceManager
import com.example.core.security.GoogleWorkspaceScopes
import com.example.engine.AioModelCapabilityRouter
import com.example.engine.ArkEngineBuilder
import com.example.engine.RemoteComputeManager
import com.example.ui.components.MarkdownBlock
import com.example.ui.components.parseMarkdownBlocks
import com.example.ui.theme.ThemeProfile
import com.example.ui.theme.WallpaperThemeExtractor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class StudioFixesAndFallbacksTest {

    private fun testModel(
        id: String,
        provider: ProviderId,
        caps: Set<ModelCapability>,
        isFree: Boolean = true,
        isAvailable: Boolean = true
    ) = CatalogModel(
        id = id,
        providerId = provider,
        displayName = id,
        description = id,
        contextLength = 128_000,
        promptPricePerMillion = if (isFree) 0.0 else 1.0,
        completionPricePerMillion = if (isFree) 0.0 else 2.0,
        isFree = isFree,
        isAvailable = isAvailable,
        capabilities = caps
    )

    @Test
    fun `theme contrast keeps clean neutral light mode without pink wash and deep obsidian dark mode`() {
        val (lightScheme, lightTokens) = WallpaperThemeExtractor.resolveAvatarObsidianTheme(
            isDark = false,
            fallbackProfile = ThemeProfile.SUNSET_LUXE,
            avatarPrimaryArgb = 0xFFDC2626L,
            avatarSecondaryArgb = 0xFFF43F5EL
        )
        assertFalse(lightTokens.isDark)
        assertTrue(lightScheme.background.luminance() >= 0.85f)
        assertTrue(WallpaperThemeExtractor.wcagContrastRatio(lightScheme.onBackground, lightScheme.background) >= 7.0f)
        // Neutral light surface should never soak crimson tint across background/container
        val rMinusG = abs(lightScheme.surfaceContainerLow.red - lightScheme.surfaceContainerLow.green)
        assertTrue("Expected neutral light surface without pink wash, got R-G=$rMinusG", rMinusG <= 0.08f)

        val (darkScheme, darkTokens) = WallpaperThemeExtractor.resolveAvatarObsidianTheme(
            isDark = true,
            fallbackProfile = ThemeProfile.COBALT_OBSIDIAN,
            avatarPrimaryArgb = 0xFF38BDF8L,
            avatarSecondaryArgb = 0xFFA855F7L
        )
        assertTrue(darkTokens.isDark)
        assertEquals(Color(0xFF05070D), darkScheme.background)
        assertTrue(WallpaperThemeExtractor.wcagContrastRatio(darkScheme.onPrimary, darkScheme.primary) >= 4.5f)
        assertTrue(WallpaperThemeExtractor.wcagContrastRatio(darkScheme.onBackground, darkScheme.background) >= 7.0f)
    }

    @Test
    fun `vision failover strictly preserves vision capability and skips cooldowns and over-refusal nano models`() {
        val failedGemini = testModel(
            id = "gemini-3.8-flash",
            provider = ProviderId.GEMINI,
            caps = setOf(ModelCapability.TEXT, ModelCapability.VISION, ModelCapability.CODING, ModelCapability.FAST)
        )
        val textOnlyR1 = testModel(
            id = "deepseek/deepseek-r1:free",
            provider = ProviderId.OPENROUTER,
            caps = setOf(ModelCapability.TEXT, ModelCapability.REASONING, ModelCapability.CODING)
        )
        val nemotronNano = testModel(
            id = "nvidia/nemotron-3-nano-30b-a3b:free",
            provider = ProviderId.OPENROUTER,
            caps = setOf(ModelCapability.TEXT, ModelCapability.VISION, ModelCapability.FAST)
        )
        val qwenVl = testModel(
            id = "qwen/qwen2.5-vl-72b-instruct:free",
            provider = ProviderId.OPENROUTER,
            caps = setOf(ModelCapability.TEXT, ModelCapability.VISION)
        )
        val qwenCoder = testModel(
            id = "qwen/qwen3-coder:free",
            provider = ProviderId.OPENROUTER,
            caps = setOf(ModelCapability.TEXT, ModelCapability.CODING)
        )

        val visionCandidates = AioModelCapabilityRouter.selectFailoverCandidates(
            failedModel = failedGemini,
            catalog = listOf(failedGemini, textOnlyR1, qwenVl, qwenCoder),
            connectedProviderIds = setOf(ProviderId.GEMINI, ProviderId.OPENROUTER),
            needsVision = true,
            needsVideo = false,
            allowPaidFallback = false,
            excludeProviders = setOf(ProviderId.GEMINI),
            excludeModelKeys = setOf("gemini:gemini-3.8-flash"),
            isCooldownActive = { false }
        )
        assertTrue(visionCandidates.isNotEmpty())
        assertTrue(visionCandidates.all { ModelCapability.VISION in it.capabilities })
        assertEquals("qwen/qwen2.5-vl-72b-instruct:free", visionCandidates.first().id)

        // Cooldown filter blocks rate-limited vision model
        val cooledDown = AioModelCapabilityRouter.selectFailoverCandidates(
            failedModel = failedGemini,
            catalog = listOf(qwenVl),
            connectedProviderIds = setOf(ProviderId.OPENROUTER),
            needsVision = true,
            needsVideo = false,
            excludeProviders = setOf(ProviderId.GEMINI),
            isCooldownActive = { it.id == "qwen/qwen2.5-vl-72b-instruct:free" }
        )
        assertTrue(cooledDown.isEmpty())

        // Coding engine fallback skips nano/over-refusal models and selects real coding engine
        val codingFallback = AioModelCapabilityRouter.selectCodingEngineFallback(
            currentModel = nemotronNano,
            catalog = listOf(nemotronNano, qwenCoder),
            connectedProviderIds = setOf(ProviderId.OPENROUTER),
            allowPaidFallback = false
        )
        assertNotNull(codingFallback)
        assertEquals("qwen/qwen3-coder:free", codingFallback!!.id)
    }

    @Test
    fun `false refusal detector and markdown parser hide raw aio-action json and render inline image blocks`() {
        assertTrue(
            RefusalDetector.isFalseRefusal(
                content = "I'm sorry, but I can't help with that.",
                reasoningTrace = "The policy says we must not provide code for training large models, especially using external APIs.",
                userPrompt = "make a transformer that learns from reasoning traces"
            )
        )
        assertFalse(
            RefusalDetector.isFalseRefusal(
                content = "Here is the PyTorch Transformer implementation:\n```python\nclass Tracer:\n    pass\n```",
                reasoningTrace = "",
                userPrompt = "make a transformer"
            )
        )

        // Streaming unclosed aio-action should never render raw JSON code fence
        val streamingBlocks = parseMarkdownBlocks(
            raw = "Creating artwork...\n```aio-action\n{\"type\":\"generate_image\",\"prompt\":\"neon dragon",
            isStreaming = true
        )
        assertTrue(streamingBlocks.none { it is MarkdownBlock.CodeFence })
        assertTrue(streamingBlocks.any { it is MarkdownBlock.StreamingActionBlock })

        // Completed unrecognized or tool JSON fence must never leak raw JSON CodeFence
        val completedToolLeak = parseMarkdownBlocks(
            raw = "Done!\n```aio-action\n{\"type\":\"generate_image\",\"prompt\":\"cyberpunk city\"}\n```\n![Generated Artwork](aio-media:///data/user/0/app/files/creative_assets/img_1.png)",
            isStreaming = false
        )
        assertTrue(completedToolLeak.none { it is MarkdownBlock.CodeFence })
        val imgBlock = completedToolLeak.filterIsInstance<MarkdownBlock.ImageBlock>().firstOrNull()
        assertNotNull(imgBlock)
        assertEquals("aio-media:///data/user/0/app/files/creative_assets/img_1.png", imgBlock!!.source)
    }

    @Test
    fun `ark engine auto-upgrades three js bare specifier and promotes classic script to es module`() {
        val brokenThreeHtml = """
            <!doctype html>
            <html>
            <head><title>Orbit 3D</title></head>
            <body>
            <canvas id="game"></canvas>
            <script>
            import * as THREE from 'three';
            const scene = new THREE.Scene();
            </script>
            </body>
            </html>
        """.trimIndent()

        val project = ArkEngineBuilder.buildHtmlBundle(
            kindRaw = "game",
            title = "Orbit 3D",
            subtitle = "3D Test",
            rawCode = brokenThreeHtml
        )
        val compiled = project.htmlContent
        assertTrue("Expected auto importmap in compiled HTML", compiled.contains("type=\"importmap\""))
        assertTrue("Expected offline Three.js vendor bundle reference", compiled.contains("https://aio.ark.local/vendor/three/three.module.min.js"))
        assertTrue("Expected bare import script promoted to type=\"module\"", compiled.contains("type=\"module\""))
    }

    @Test
    fun `workspace 403 detection exposes blocked state instead of ready and colab bridge snippet uses clean regex`() {
        val raw403 = "Drive API HTTP 403: Google Drive API has not been used in project 263147005078 before or it is disabled (accessNotConfigured)."
        assertTrue(GoogleWorkspaceClient.isApiActivationOrVerification403(raw403))
        assertFalse(GoogleWorkspaceClient.isApiActivationOrVerification403("HTTP 200 OK"))

        val driveBlocked = GoogleWorkspaceManager.buildStatusFromProbeResult(
            serviceName = "Google Drive",
            iconResName = "drive",
            scopeUrl = GoogleWorkspaceScopes.DRIVE_FILE,
            email = "dev@example.com",
            probeError = raw403,
            helpUrl = GoogleWorkspaceManager.DRIVE_API_ENABLE_URL,
            connectedDetail = "File read & JSON backup ready",
            fallbackDetail = "Use Local Backup (.json)"
        )
        assertFalse(driveBlocked.connected)
        assertTrue(driveBlocked.apiBlocked)
        assertEquals(GoogleWorkspaceManager.DRIVE_API_ENABLE_URL, driveBlocked.helpUrl)

        val driveOk = GoogleWorkspaceManager.buildStatusFromProbeResult(
            serviceName = "Google Drive",
            iconResName = "drive",
            scopeUrl = GoogleWorkspaceScopes.DRIVE_FILE,
            email = "dev@example.com",
            probeError = null,
            helpUrl = GoogleWorkspaceManager.DRIVE_API_ENABLE_URL,
            connectedDetail = "File read & JSON backup ready",
            fallbackDetail = "Use Local Backup (.json)"
        )
        assertTrue(driveOk.connected)
        assertFalse(driveOk.apiBlocked)

        assertTrue(RemoteComputeManager.COLAB_BRIDGE_SNIPPET.contains("@app.get(\"/health\")"))
        assertTrue(RemoteComputeManager.COLAB_BRIDGE_SNIPPET.contains("@app.post(\"/run\")"))
        assertTrue(RemoteComputeManager.COLAB_BRIDGE_SNIPPET.contains("""https://[a-z0-9-]+\.trycloudflare\.com"""))
    }

    @Test
    fun `default preferences keep avatar accent disabled and tool-keyed json fences never leak`() {
        val defaults = com.example.data.local.AppPreferences()
        assertFalse(defaults.useGoogleAvatarAccent)

        // Both "tool" and inline header aio-action fences must parse and be hidden during/after streaming
        val toolInv = com.example.engine.AioToolRegistry.parseInvocation("""{"tool":"generate_image","prompt":"neon dragon"}""")
        assertNotNull(toolInv)
        assertEquals("generate_image", toolInv!!.toolName)

        val inlineStreamBlocks = parseMarkdownBlocks(
            raw = "Working...\n```aio-action {\"tool\":\"generate_image\",\"prompt\":\"neon\"",
            isStreaming = true
        )
        assertTrue(inlineStreamBlocks.none { it is MarkdownBlock.CodeFence })
        assertTrue(inlineStreamBlocks.any { it is MarkdownBlock.StreamingActionBlock })

        val strippedJsonFence = com.example.engine.AioToolRegistry.stripReadToolFences(
            "```json\n{\"tool\":\"generate_image\",\"prompt\":\"city\"}\n```\nReady!"
        )
        assertEquals("Ready!", strippedJsonFence)
    }

    @Test
    fun `ark engine strips accidental typescript and rewrites bare three import even when minified`() {
        val tsThreeHtml = """
            <!doctype html>
            <html><head><title>Orb</title></head><body>
            <script>import*as THREE from'three';interface Hud{score:number}const scene:THREE.Scene=new THREE.Scene();</script>
            </body></html>
        """.trimIndent()
        val compiled = ArkEngineBuilder.ensurePlayableHtml(tsThreeHtml)
        assertTrue(compiled.contains("type=\"importmap\""))
        assertTrue(compiled.contains("type=\"module\""))
        assertTrue(compiled.contains("https://aio.ark.local/vendor/three/three.module.min.js"))
        assertFalse("TypeScript interface should be stripped", compiled.contains("interface Hud"))
        assertFalse("TypeScript type annotation should be stripped", compiled.contains(":THREE.Scene"))
    }

    @Test
    fun `refusal auto failover excludes already tried models and detects extended refusal wording`() {
        assertTrue(
            RefusalDetector.isFalseRefusal(
                content = "Sorry, I can't help with that.",
                userPrompt = "build a custom transformer"
            )
        )
        val nano = testModel("nvidia/nemotron-3-nano-30b:free", ProviderId.OPENROUTER, setOf(ModelCapability.TEXT))
        val qwen = testModel("qwen/qwen3-coder:free", ProviderId.OPENROUTER, setOf(ModelCapability.TEXT, ModelCapability.CODING))
        val deepseek = testModel("deepseek/deepseek-r1:free", ProviderId.OPENROUTER, setOf(ModelCapability.TEXT, ModelCapability.REASONING))

        val picked = AioModelCapabilityRouter.selectCodingEngineFallback(
            currentModel = nano,
            catalog = listOf(nano, qwen, deepseek),
            connectedProviderIds = setOf(ProviderId.OPENROUTER),
            excludeModelKeys = setOf("openrouter:deepseek/deepseek-r1:free")
        )
        assertNotNull(picked)
        assertEquals("qwen/qwen3-coder:free", picked!!.id)
    }
}
