package com.example

import com.example.ai.CatalogModel
import com.example.ai.ChatTurn
import com.example.ai.ConversationContextCompactor
import com.example.ai.DefaultSeedCatalogs
import com.example.ai.GeminiFirebaseAdapter
import com.example.ai.ModelCapability
import com.example.ai.ModelRouter
import com.example.ai.ProviderId
import com.example.ai.TaskRoutingIntent
import com.example.core.security.SecretProviderKey
import com.example.data.local.DevFileEntity
import com.example.data.local.VoiceNaturalnessMode
import com.example.engine.ArkCategory
import com.example.engine.ArkEngineBuilder
import com.example.engine.DeviceActionHelper
import com.example.engine.GameEngineType
import com.example.engine.GameShowcasePreset
import com.example.engine.PointscapeEngine
import com.example.data.remote.FsConversation
import com.example.data.remote.FsKnowledgeNode
import com.example.data.remote.FsModelCollection
import com.example.data.remote.FsWorkflow
import com.example.data.remote.FsWorkspace
import com.example.engine.UniversalVoiceEngine
import com.example.ui.components.detectStreamingDraftInfo
import com.example.ui.components.estimateDraftProgressPercent
import com.example.ui.theme.IconCostume
import com.example.ui.theme.LauncherIconCostume
import com.example.ui.theme.ThemeProfile
import com.example.ui.theme.resolveAioVisualTokens
import com.example.ui.theme.resolveColorScheme
import com.example.voice.VoiceCallUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Fast local JVM unit tests for AIO Mobile core engines, routing, voice sanitization,
 * and OpenRouter multi-turn context compaction.
 */
class ExampleUnitTest {

    @Test
    fun addition_isCorrect() {
        assertEquals(4, 2 + 2)
    }

    @Test
    fun `pointscape 3d engine builds playable html runtime without custom dsl`() {
        val prompt = PointscapeEngine.buildGameGeneratorSystemPrompt(GameEngineType.POINTSCAPE, isEdit = false)
        assertTrue(prompt.isNotBlank())
        val presetHtml = GameShowcasePreset.POINTSCAPE_ROOM.htmlContent
        assertTrue(presetHtml.contains("<canvas"))
    }

    @Test
    fun `model router honors free guarantee when requested`() {
        val router = ModelRouter()
        val freeModel = CatalogModel(
            id = "openrouter/free",
            providerId = ProviderId.OPENROUTER,
            displayName = "OpenRouter Auto Free",
            description = "Free pool",
            contextLength = 128_000,
            promptPricePerMillion = 0.0,
            completionPricePerMillion = 0.0,
            isFree = true,
            capabilities = setOf(ModelCapability.TEXT, ModelCapability.STREAMING)
        )
        val decision = router.routeTask(
            TaskRoutingIntent.FREE_ONLY,
            listOf(freeModel) + DefaultSeedCatalogs.deepSeek,
            preferFreeOnly = true
        )
        assertNotNull(decision)
        assertTrue(decision!!.selectedModel.isFree)
        assertFalse(decision.requiresPaidConfirmation)
    }

    @Test
    fun `universal voice speech sanitizer strips fenced blocks markdown links and urls`() {
        val raw = "Sure! **Alarm** is set via [Clock](https://example.com/clock).\n```aio-action\n{\"type\":\"set_alarm\"}\n```\nReady."
        val cleaned = UniversalVoiceEngine.sanitizeSpeechText(raw)
        assertEquals("Sure! Alarm is set via Clock. Ready.", cleaned)
    }

    @Test
    fun `conversation context compactor compacts long multi-turn threads for openrouter free models`() {
        val freeModel = CatalogModel(
            id = "openrouter/free",
            providerId = ProviderId.OPENROUTER,
            displayName = "OpenRouter Auto Free",
            description = "Free tier",
            contextLength = 8_192,
            promptPricePerMillion = 0.0,
            completionPricePerMillion = 0.0,
            isFree = true,
            capabilities = setOf(ModelCapability.TEXT, ModelCapability.STREAMING)
        )
        val turns = (1..14).map { idx ->
            val role = if (idx % 2 == 1) "user" else "assistant"
            ChatTurn(role, "Turn $idx: Discussing project milestone details and architecture notes for AIO Mobile.")
        }
        val compacted = ConversationContextCompactor.compactForRequest(
            messages = turns,
            systemPrompt = "You are a helpful assistant.",
            model = freeModel,
            maxRecentTurns = 8
        )
        assertTrue(compacted.summarizedTurnCount >= 6)
        assertTrue(compacted.turns.first().content.contains("Earlier conversation recap"))
        assertTrue(compacted.turns.last().content.contains("Turn 14"))
        val maxOut = ConversationContextCompactor.recommendedMaxOutputTokens(freeModel, compacted.estimatedInputTokens)
        assertTrue(compacted.estimatedInputTokens + maxOut <= freeModel.contextLength)
    }

    @Test
    fun `device action duration formatter formats cleanly`() {
        assertEquals("25m", DeviceActionHelper.formatDuration(1500))
        assertEquals("1h 30m", DeviceActionHelper.formatDuration(5400))
        assertEquals("45s", DeviceActionHelper.formatDuration(45))
    }

    @Test
    fun `ark engine builder produces playable html bundle for categories`() {
        assertEquals(ArkCategory.GAME, ArkEngineBuilder.parseCategory("arcade_game"))
        assertEquals(ArkCategory.VISUAL_NOVEL, ArkEngineBuilder.parseCategory("visual_novel"))
        val project = ArkEngineBuilder.buildHtmlBundle(
            kindRaw = "game",
            title = "Cobalt Dodge",
            subtitle = "Interactive wave arena",
            rawCode = ""
        )
        assertTrue(project.htmlContent.contains("<canvas"))
        assertTrue(project.htmlContent.contains("Cobalt Dodge"))
    }

    @Test
    fun `legacy gemini ids normalize while preserving live gemini 4 models`() {
        assertEquals("gemini-4-hydrogen", GeminiFirebaseAdapter.normalizeLegacyModelId("gemini-4-hydrogen"))
        assertEquals("gemini-4-neon", GeminiFirebaseAdapter.normalizeLegacyModelId("gemini-4-neon"))
        assertEquals("gemini-4-carbon", GeminiFirebaseAdapter.normalizeLegacyModelId("gemini-4-carbon"))
        assertEquals("gemini-4-argon", GeminiFirebaseAdapter.normalizeLegacyModelId("gemini-4-argon"))
        assertEquals("gemini-4-hydrogen", GeminiFirebaseAdapter.normalizeLegacyModelId("models/gemini-4-hydrogen"))
        assertEquals("gemini-3.8-flash", GeminiFirebaseAdapter.normalizeLegacyModelId("gemini-3.5-transcribe"))
        assertEquals("gemini-3.5-flash-lite", GeminiFirebaseAdapter.normalizeLegacyModelId("gemini-3.1-flash-lite"))
        assertEquals("gemini-3-pro-image", GeminiFirebaseAdapter.normalizeLegacyModelId("gemini-3-pro-image-preview"))
        assertEquals("gemini-3.1-flash-tts-preview", GeminiFirebaseAdapter.normalizeLegacyModelId("gemini-3.8-flash-tts"))
    }

    @Test
    fun `voice ui state displays all three tts engines cleanly`() {
        assertEquals(3, VoiceNaturalnessMode.entries.size)
        assertEquals(
            "Device Neural",
            VoiceCallUiState(voiceNaturalnessMode = VoiceNaturalnessMode.AUTO_NEURAL_DEVICE).activeTtsEngineDisplay
        )
        assertEquals(
            "Gemini Natural Voice",
            VoiceCallUiState(voiceNaturalnessMode = VoiceNaturalnessMode.GEMINI_NATURAL).activeTtsEngineDisplay
        )
        assertEquals(
            "OpenAI TTS-1",
            VoiceCallUiState(voiceNaturalnessMode = VoiceNaturalnessMode.OPENAI_TTS).activeTtsEngineDisplay
        )
    }

    @Test
    fun `secret vault enum excludes removed puter token and keeps active providers`() {
        assertTrue(SecretProviderKey.entries.none { it.name.contains("PUTER", ignoreCase = true) })
        assertTrue(ProviderId.entries.none { it.name.contains("PUTER", ignoreCase = true) })
        assertTrue(SecretProviderKey.entries.contains(SecretProviderKey.OPENROUTER))
        assertTrue(SecretProviderKey.entries.contains(SecretProviderKey.GROQ))
    }

    @Test
    fun `firestore update maps never mutate immutable userId or createdAt fields`() {
        val wsUpdate = FsWorkspace(id = "ws1", userId = "u1", name = "Research").toUpdateMap()
        assertFalse("userId" in wsUpdate)
        assertFalse("createdAt" in wsUpdate)
        assertEquals(setOf("name", "description", "systemInstructions", "godotProjectName", "remoteEndpoint", "updatedAt"), wsUpdate.keys)

        val convUpdate = FsConversation(id = "c1", userId = "u1", workspaceId = "ws1", title = "Chat").toUpdateMap()
        assertEquals(setOf("workspaceId", "title", "pinned", "providerId", "modelId", "summary", "updatedAt"), convUpdate.keys)

        val knUpdate = FsKnowledgeNode(id = "k1", userId = "u1", workspaceId = "ws1", title = "Fact", sourceOrigin = "Web").toUpdateMap()
        assertEquals(setOf("workspaceId", "kind", "title", "body", "sourceOrigin", "verificationStatus", "tags", "updatedAt"), knUpdate.keys)

        val wfUpdate = FsWorkflow(id = "w1", userId = "u1", workspaceId = "ws1", name = "Pipe").toUpdateMap()
        assertEquals(setOf("workspaceId", "name", "description", "nodesJson", "edgesJson", "lastRunStatus", "updatedAt"), wfUpdate.keys)

        val colUpdate = FsModelCollection(id = "m1", userId = "u1", name = "Coding").toUpdateMap()
        assertEquals(setOf("name", "description", "modelIds", "updatedAt"), colUpdate.keys)
    }

    @Test
    fun `all five theme profiles resolve distinct dark and light visual tokens and color schemes`() {
        assertEquals(5, ThemeProfile.entries.size)
        val darkGlows = mutableSetOf<Long>()
        val lightBackdrops = mutableSetOf<Long>()

        ThemeProfile.entries.forEach { profile ->
            val darkTokens = resolveAioVisualTokens(profile, isDark = true)
            val lightTokens = resolveAioVisualTokens(profile, isDark = false)
            val darkScheme = resolveColorScheme(profile, isDark = true)
            val lightScheme = resolveColorScheme(profile, isDark = false)

            assertTrue(darkTokens.isDark)
            assertFalse(lightTokens.isDark)
            assertNotEquals(darkTokens.backdropTop, lightTokens.backdropTop)
            assertNotEquals(darkScheme.background, lightScheme.background)
            assertTrue(darkTokens.glowPrimary.alpha > 0f)
            assertTrue(lightTokens.glowPrimary.alpha > 0f)

            darkGlows.add(darkTokens.glowPrimary.value.toLong())
            lightBackdrops.add(lightTokens.backdropBottom.value.toLong())
        }

        assertEquals(5, darkGlows.size)
        assertEquals(5, lightBackdrops.size)
    }

    @Test
    fun `icon costumes and launcher icon costumes have unique labels and manifest aliases`() {
        assertEquals(4, IconCostume.entries.size)
        assertEquals(4, IconCostume.entries.map { it.label }.toSet().size)

        assertEquals(4, LauncherIconCostume.entries.size)
        val aliases = LauncherIconCostume.entries.map { it.aliasClassName }
        assertEquals(4, aliases.toSet().size)
        assertTrue(aliases.all { it.startsWith("com.example.") && it.endsWith("Launcher") })
    }

    @Test
    fun `theme color scheme registry resolves named profiles accurately`() {
        assertEquals(ThemeProfile.COBALT_OBSIDIAN, com.example.ui.theme.AioThemeColorSchemes.byName("Cobalt Obsidian"))
        assertEquals(ThemeProfile.CYBERPUNK_NEON, com.example.ui.theme.AioThemeColorSchemes.byName("Neon Cyberpunk"))
        assertEquals(ThemeProfile.SUNSET_LUXE, com.example.ui.theme.AioThemeColorSchemes.byName("Sunset Luxe"))
        assertEquals(ThemeProfile.MATRIX_AMBER, com.example.ui.theme.AioThemeColorSchemes.byName("Matrix Amber"))

        val darkCyber = com.example.ui.theme.AioThemeColorSchemes.darkSchemeFor(ThemeProfile.CYBERPUNK_NEON)
        val lightSunset = com.example.ui.theme.AioThemeColorSchemes.lightSchemeFor(ThemeProfile.SUNSET_LUXE)
        assertNotEquals(darkCyber.primary, lightSunset.primary)
    }

    @Test
    fun `ark engine builder instruments full html and wraps raw js safely with origin and key shim`() {
        assertEquals("https://aio.ark.local/", ArkEngineBuilder.ARK_ORIGIN_BASE_URL)

        val fullHtmlDoc = "<!DOCTYPE html><html><head><title>Arcade</title></head><body><canvas id='c'></canvas></body></html>"
        val instrumented = ArkEngineBuilder.buildHtmlBundle("game", "Arcade", "Test", fullHtmlDoc)
        assertTrue(instrumented.htmlContent.contains("__aioDispatchKey"))
        assertTrue(instrumented.htmlContent.contains("localStorage"))
        assertTrue(instrumented.htmlContent.contains("touch-action: none"))

        val rawJs = "const canvas = document.createElement('canvas'); document.body.appendChild(canvas);"
        val wrappedJs = ArkEngineBuilder.buildHtmlBundle("game", "Raw JS Runner", "Runner", rawJs)
        assertTrue(wrappedJs.htmlContent.contains("<script>"))
        assertTrue(wrappedJs.htmlContent.contains("Raw JS Runner"))
        assertTrue(wrappedJs.htmlContent.contains("__aioDispatchKey"))
    }

    @Test
    fun `streaming draft detector parses partial ark json and bounds progress`() {
        assertEquals(12, estimateDraftProgressPercent(0))
        assertEquals(99, estimateDraftProgressPercent(50_000))

        val partialArk = """{"kind":"game","title":"Neon Bricks","subtitle":"Arcade","""
        val draft = detectStreamingDraftInfo("aio-ark", partialArk)
        assertNotNull(draft)
        assertEquals("Neon Bricks", draft!!.title)
        assertEquals("GAME", draft.kindLabel)
        assertTrue(draft.progressPercent in 12..99)
    }

    @Test
    fun `ark flagship grand metro template bundles cleanly across 4 modular ts files`() {
        val specs = com.example.engine.ArkFlagshipTemplates.grandMetroFiles()
        assertEquals(4, specs.size)
        val paths = specs.map { it.path }.toSet()
        assertTrue("src/config.ts" in paths)
        assertTrue("src/entities.ts" in paths)
        assertTrue("src/hud.ts" in paths)
        assertTrue("src/main.ts" in paths)

        val bundled = com.example.engine.ArkProjectBundler.bundleSpecs(
            specs = specs,
            projectTitle = "Grand Metro",
            preferredEntryPath = "src/main.ts"
        )
        assertTrue(bundled.project.htmlContent.contains("__aioProjectModules"))
        assertTrue(bundled.project.htmlContent.contains("__aioSetAnalogStick"))
        assertTrue(bundled.project.htmlContent.contains("@aio/world"))
        assertTrue(bundled.project.htmlContent.contains("@aio/audio"))
        assertTrue(bundled.project.htmlContent.contains("@aio/fx"))
        assertTrue("Expected Grand Metro audit pass: ${bundled.auditReport.formatDiagnostics()}", bundled.auditReport.passed)
        assertEquals(4, bundled.bundledCount)
    }

    @Test
    fun `ark project bundler extracts multi-file ai blocks and sanitizes traversal paths`() {
        val aiReply = """
            Here is your game update:
            ```file:src/config.ts
            export const SPEED: number = 220;
            ```
            ```file:../../evil.ts
            export const BAD = 1;
            ```
            ```file:src/main.ts
            import { createStage } from '@aio/game';
            import { SPEED } from './config';
            const s = createStage();
            console.log(SPEED, s.width);
            ```
        """.trimIndent()
        val files = com.example.engine.ArkProjectBundler.extractMultiFileBlocks(aiReply)
        assertTrue(files.any { it.path == "src/config.ts" })
        assertTrue(files.any { it.path == "src/main.ts" })
        assertTrue(files.none { it.path.contains("..") })
    }

    @Test
    fun `ark audit engine allows relative workspace imports and strips class field types`() {
        val src = """
            import { createStage } from '@aio/game';
            import { SPEED } from './config';
            class Car {
                x: number = 0;
                speed: number = SPEED;
            }
            const c = new Car();
            const stage = createStage();
            console.log(c.x, stage.width);
        """.trimIndent()
        val report = com.example.engine.ArkAuditEngine.auditTypeScript(src, setOf("src/config.ts", "src/main.ts"))
        assertTrue("Expected audit to pass, got: ${report.formatDiagnostics()}", report.passed)
        assertFalse(report.transpiledJsPreview.contains("x: number"))
    }

    @Test
    fun `all bundled ark runtime scripts pass strict node js syntax check`() {
        val nodeBinary = listOf("/usr/local/bin/node", "/usr/bin/node", "node").firstOrNull { candidate ->
            runCatching {
                val p = ProcessBuilder(candidate, "--version").start()
                p.waitFor() == 0
            }.getOrDefault(false)
        } ?: return // Skip only on environments without Node.js

        val scriptRegex = Regex("""<script(?:\s[^>]*)?>([\s\S]*?)</script>""", RegexOption.IGNORE_CASE)
        fun assertJsValid(label: String, js: String) {
            if (js.isBlank()) return
            val tmp = java.io.File.createTempFile("ark_check_", ".js")
            try {
                tmp.writeText(js)
                val proc = ProcessBuilder(nodeBinary, "--check", tmp.absolutePath)
                    .redirectErrorStream(true)
                    .start()
                val output = proc.inputStream.bufferedReader().readText()
                val exit = proc.waitFor()
                assertEquals("JS syntax error in $label:\n$output", 0, exit)
            } finally {
                tmp.delete()
            }
        }

        fun checkHtml(label: String, html: String) {
            val matches = scriptRegex.findAll(html).toList()
            assertTrue("Expected at least one <script> block in $label", matches.isNotEmpty())
            matches.forEachIndexed { idx, m ->
                assertJsValid("$label#script[$idx]", m.groupValues[1])
            }
        }

        assertJsValid("ArkSdkCatalog.BUNDLED_ARK_SDK_JS", com.example.engine.ArkSdkCatalog.BUNDLED_ARK_SDK_JS)
        checkHtml("GrandMetro", com.example.engine.ArkFlagshipTemplates.buildGrandMetroProject().htmlContent)
        checkHtml("CobaltPulseDodge", ArkEngineBuilder.buildHtmlBundle("game", "Cobalt Pulse Dodge", "Arcade", "").htmlContent)
        checkHtml("VisualNovelPreset", ArkEngineBuilder.buildHtmlBundle("visual_novel", "Neon Story", "Story", "").htmlContent)
        checkHtml("MicroAppPreset", ArkEngineBuilder.buildHtmlBundle("micro_app", "Timer Utility", "Utility", "").htmlContent)
        GameShowcasePreset.entries.forEach { preset ->
            checkHtml("Showcase:${preset.name}", preset.htmlContent)
        }
    }
}

