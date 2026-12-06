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
import com.example.engine.AiLanguageEngine
import com.example.engine.ArkCategory
import com.example.engine.ArkEngineBuilder
import com.example.engine.DeviceActionHelper
import com.example.engine.DiagnosticSeverity
import com.example.engine.LanguageStmt
import com.example.engine.TokenKind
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
    fun `ai language lexer and parser build ast cleanly from symbolic dsl`() {
        val src = AiLanguageEngine.STARTER_TEMPLATES.first().source
        val tokens = AiLanguageEngine.tokenize(src)
        assertTrue(tokens.any { it.kind == TokenKind.DIRECTIVE && it.lexeme == "@flow" })
        assertTrue(tokens.any { it.kind == TokenKind.SYMBOLIC_OP && it.lexeme == "<||>" })
        assertTrue(tokens.any { it.kind == TokenKind.SYMBOLIC_OP && it.lexeme == "|>>" })

        val (ast, diagnostics) = AiLanguageEngine.parse(src)
        assertFalse(diagnostics.any { it.severity == DiagnosticSeverity.ERROR })
        assertEquals("Adversarial Architecture Review", ast.flowName)
        assertEquals(2, ast.agents.size)
        assertTrue(ast.statements.any { it is LanguageStmt.EmitSchema })
        assertTrue(ast.statements.any { it is LanguageStmt.ConditionalBlock })
    }

    @Test
    fun `ai language diagnostics flag unbound agent aliases and resolve model tiers`() {
        val badScript = """
            @flow "Missing Alias Test"
            @agent known = auto:fast
            out := @ghost :: "Try running with unknown alias"
        """.trimIndent()
        val (_, diagnostics) = AiLanguageEngine.parse(badScript)
        assertTrue(diagnostics.any { it.severity == DiagnosticSeverity.WARNING && it.message.contains("@ghost") })

        val claudeModel = CatalogModel(
            id = "claude-sonnet-4",
            providerId = ProviderId.PUTER,
            displayName = "Claude Sonnet 4",
            description = "Puter free Claude",
            contextLength = 200_000,
            promptPricePerMillion = 0.0,
            completionPricePerMillion = 0.0,
            isFree = true,
            capabilities = setOf(ModelCapability.TEXT, ModelCapability.CODING)
        )
        val catalog = listOf(claudeModel) + DefaultSeedCatalogs.deepSeek
        val resolvedClaude = AiLanguageEngine.resolveModel("claude-sonnet-4", catalog)
        assertEquals("claude-sonnet-4", resolvedClaude.id)
        val resolvedReasoning = AiLanguageEngine.resolveModel("auto:reasoning", catalog)
        assertEquals("deepseek-reasoner", resolvedReasoning.id)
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
    fun `legacy gemini ids normalize to verified ids`() {
        assertEquals("gemini-3.8-flash", GeminiFirebaseAdapter.normalizeLegacyModelId("gemini-4-hydrogen"))
        assertEquals("gemini-3.8-flash", GeminiFirebaseAdapter.normalizeLegacyModelId("gemini-4-neon"))
        assertEquals("gemini-3.8-flash", GeminiFirebaseAdapter.normalizeLegacyModelId("gemini-3.5-transcribe"))
        assertEquals("gemini-4-argon", GeminiFirebaseAdapter.normalizeLegacyModelId("gemini-4-carbon"))
        assertEquals("gemini-3.5-flash-lite", GeminiFirebaseAdapter.normalizeLegacyModelId("gemini-3.1-flash-lite"))
        assertEquals("gemini-3-pro-image", GeminiFirebaseAdapter.normalizeLegacyModelId("gemini-3-pro-image-preview"))
        assertEquals("gemini-3.1-flash-tts-preview", GeminiFirebaseAdapter.normalizeLegacyModelId("gemini-3.8-flash-tts"))
    }

    @Test
    fun `voice ui state displays all four tts engines cleanly`() {
        assertEquals(4, VoiceNaturalnessMode.entries.size)
        assertEquals(
            "Device Neural",
            VoiceCallUiState(voiceNaturalnessMode = VoiceNaturalnessMode.AUTO_NEURAL_DEVICE).activeTtsEngineDisplay
        )
        assertEquals(
            "Puter (alloy)",
            VoiceCallUiState(
                voiceNaturalnessMode = VoiceNaturalnessMode.PUTER_NEURAL,
                puterVoicePreset = "openai:alloy"
            ).activeTtsEngineDisplay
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
    fun `puter in-app auth token key is registered in secret vault enum`() {
        val puterKey = SecretProviderKey.PUTER_TOKEN
        assertEquals("PUTER_AUTH_TOKEN", puterKey.envVarName)
        assertTrue(SecretProviderKey.entries.contains(puterKey))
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
}
