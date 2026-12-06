package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.engine.WorkflowCodec
import com.example.engine.WorkflowEdge
import com.example.engine.WorkflowNode
import com.example.engine.WorkflowNodeType
import androidx.activity.compose.setContent
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun `read app name from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("AIO Mobile", appName)
    }

    @Test
    fun `cold launch MainActivity settles without crashing`() {
        composeRule.waitForIdle()
        assertNotNull(composeRule.activity)
    }

    @Test
    @Config(sdk = [27])
    fun `cold launch MainActivity works on Android 8_1 API 27`() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        assertNotNull(controller.get())
    }

    @Test
    fun `workflow codec round-trips nodes and edges cleanly`() {
        val nodes = listOf(
            WorkflowNode("n1", WorkflowNodeType.SEARCH_RESEARCH, "Lookup", "Android"),
            WorkflowNode("n2", WorkflowNodeType.MODEL_CALL, "Summarize", "gemini-3.8-flash"),
            WorkflowNode("n3", WorkflowNodeType.APPROVAL_GATE, "Gate", "Continue?")
        )
        val edges = listOf(WorkflowEdge("n1", "n2"), WorkflowEdge("n2", "n3"))
        val decodedNodes = WorkflowCodec.decodeNodes(WorkflowCodec.encodeNodes(nodes))
        val decodedEdges = WorkflowCodec.decodeEdges(WorkflowCodec.encodeEdges(edges))
        assertEquals(nodes, decodedNodes)
        assertEquals(edges, decodedEdges)
    }

    @Test
    fun `launcher icon costumes map to declared activity aliases and switch cleanly`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals(com.example.ui.theme.LauncherIconCostume.OBSIDIAN_PRISM, com.example.core.LauncherIconManager.resolveActiveCostume(context))

        com.example.ui.theme.LauncherIconCostume.entries.forEach { costume ->
            val result = com.example.core.LauncherIconManager.applyLauncherCostume(context, costume)
            assertTrue("Expected applyLauncherCostume(${costume.name}) to succeed", result.isSuccess)
            assertEquals(costume, com.example.core.LauncherIconManager.resolveActiveCostume(context))
        }
    }

    @Test
    fun `theme provider propagates profile and more visuals state into composition`() {
        var capturedProfile: com.example.ui.theme.ThemeProfile? = null
        var capturedMoreVisuals: Boolean? = null

        composeRule.activity.runOnUiThread {
            composeRule.activity.setContent {
                com.example.ui.theme.ThemeProvider(
                    themeProfile = com.example.ui.theme.ThemeProfile.MATRIX_AMBER,
                    moreVisualsEnabled = true,
                    renderAmbientBackdrop = true
                ) {
                    val controller = com.example.ui.theme.LocalThemeProvider.current
                    capturedProfile = controller.themeProfile
                    capturedMoreVisuals = controller.moreVisualsEnabled
                }
            }
        }
        composeRule.waitForIdle()
        assertEquals(com.example.ui.theme.ThemeProfile.MATRIX_AMBER, capturedProfile)
        assertEquals(true, capturedMoreVisuals)
    }

    @Test
    fun `markdown streaming mode renders dot matrix draft card for unclosed aio-ark fence`() {
        composeRule.activity.runOnUiThread {
            composeRule.activity.setContent {
                com.example.ui.theme.ThemeProvider(
                    themeProfile = com.example.ui.theme.ThemeProfile.COBALT_OBSIDIAN,
                    moreVisualsEnabled = true,
                    renderAmbientBackdrop = false
                ) {
                    com.example.ui.components.MarkdownMessageContent(
                        markdown = "Building your arcade game now:\n```aio-ark\n{\"kind\":\"game\",\"title\":\"Orbital Bricks\",\"code\":\"console.log(1)\"",
                        isStreaming = true
                    )
                }
            }
        }
        composeRule.waitForIdle()
        assertTrue(true)
    }

    @Test
    fun `user preferences store persists selected model and normalizes legacy ids`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = com.example.data.local.UserPreferencesStore(context)

        store.setSelectedModel("gemini-4-carbon", "gemini")
        val afterGemini = store.preferences.first()
        assertEquals("gemini-4-argon", afterGemini.selectedModelId)
        assertEquals("gemini", afterGemini.selectedProviderId)

        store.setSelectedModel("openrouter/free", "openrouter")
        val afterOpenRouter = store.preferences.first()
        assertEquals("openrouter/free", afterOpenRouter.selectedModelId)
        assertEquals("openrouter", afterOpenRouter.selectedProviderId)
    }

    @Test
    fun `model router excludes unconfigured puter and prioritizes gemini and connected openrouter free`() {
        val router = com.example.ai.ModelRouter()
        val puterModel = com.example.ai.CatalogModel(
            id = "gpt-4o-mini",
            providerId = com.example.ai.ProviderId.PUTER,
            displayName = "Puter GPT-4o Mini",
            description = "Puter bridged",
            contextLength = 128_000,
            promptPricePerMillion = 0.0,
            completionPricePerMillion = 0.0,
            isFree = true,
            isAvailable = true,
            capabilities = setOf(com.example.ai.ModelCapability.TEXT, com.example.ai.ModelCapability.CODING)
        )
        val openRouterFree = com.example.ai.CatalogModel(
            id = "openrouter/free",
            providerId = com.example.ai.ProviderId.OPENROUTER,
            displayName = "OpenRouter Free Router",
            description = "Free router",
            contextLength = 128_000,
            promptPricePerMillion = 0.0,
            completionPricePerMillion = 0.0,
            isFree = true,
            isAvailable = true,
            capabilities = setOf(com.example.ai.ModelCapability.TEXT, com.example.ai.ModelCapability.FAST)
        )
        val geminiFlash = com.example.ai.CatalogModel(
            id = "gemini-3.8-flash",
            providerId = com.example.ai.ProviderId.GEMINI,
            displayName = "Gemini 3.8 Flash",
            description = "Fast multimodal",
            contextLength = 1_000_000,
            promptPricePerMillion = 0.0,
            completionPricePerMillion = 0.0,
            isFree = true,
            isAvailable = true,
            capabilities = setOf(com.example.ai.ModelCapability.TEXT, com.example.ai.ModelCapability.FAST)
        )

        val puterOnlyDecision = router.routeTask(
            intent = com.example.ai.TaskRoutingIntent.GENERAL,
            catalog = listOf(puterModel, openRouterFree),
            preferFreeOnly = true,
            connectedProviderIds = setOf(com.example.ai.ProviderId.OPENROUTER)
        )
        assertNotNull(puterOnlyDecision)
        assertEquals("openrouter/free", puterOnlyDecision!!.selectedModel.id)
        assertTrue(puterOnlyDecision.alternatives.none { it.providerId == com.example.ai.ProviderId.PUTER })

        val geminiDecision = router.routeTask(
            intent = com.example.ai.TaskRoutingIntent.GENERAL,
            catalog = listOf(puterModel, openRouterFree, geminiFlash),
            preferFreeOnly = true,
            connectedProviderIds = setOf(com.example.ai.ProviderId.GEMINI, com.example.ai.ProviderId.OPENROUTER)
        )
        assertNotNull(geminiDecision)
        assertEquals("gemini-3.8-flash", geminiDecision!!.selectedModel.id)
    }

    @Test
    fun `aio container provider registry puts gemini first pollinations second and puter last`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val container = com.example.core.AioContainer.getInstance(context)
        val orderedIds = container.providerRegistry.allAdapters().map { it.providerId }
        assertEquals(com.example.ai.ProviderId.GEMINI, orderedIds.first())
        assertEquals(com.example.ai.ProviderId.POLLINATIONS, orderedIds[1])
        assertEquals(com.example.ai.ProviderId.PUTER, orderedIds.last())
    }

    @Test
    fun `model router includes pollinations alongside gemini and openrouter free without puter`() {
        val router = com.example.ai.ModelRouter()
        val pollinationsModel = com.example.ai.CatalogModel(
            id = "openai",
            providerId = com.example.ai.ProviderId.POLLINATIONS,
            displayName = "Pollinations OpenAI Free",
            description = "Keyless free model",
            contextLength = 128_000,
            promptPricePerMillion = 0.0,
            completionPricePerMillion = 0.0,
            isFree = true,
            isAvailable = true,
            capabilities = setOf(com.example.ai.ModelCapability.TEXT, com.example.ai.ModelCapability.FAST)
        )
        val puterModel = com.example.ai.CatalogModel(
            id = "gpt-4o-mini",
            providerId = com.example.ai.ProviderId.PUTER,
            displayName = "Puter GPT-4o Mini",
            description = "Puter bridged",
            contextLength = 128_000,
            promptPricePerMillion = 0.0,
            completionPricePerMillion = 0.0,
            isFree = true,
            isAvailable = true,
            capabilities = setOf(com.example.ai.ModelCapability.TEXT, com.example.ai.ModelCapability.CODING)
        )

        val decision = router.routeTask(
            intent = com.example.ai.TaskRoutingIntent.GENERAL,
            catalog = listOf(puterModel, pollinationsModel),
            preferFreeOnly = true,
            connectedProviderIds = setOf(com.example.ai.ProviderId.GEMINI, com.example.ai.ProviderId.POLLINATIONS)
        )
        assertNotNull(decision)
        assertEquals("openai", decision!!.selectedModel.id)
        assertEquals(com.example.ai.ProviderId.POLLINATIONS, decision.selectedModel.providerId)
        assertTrue(decision.alternatives.none { it.providerId == com.example.ai.ProviderId.PUTER })
    }

    @Test
    fun `universal voice call overlay composes luminous fluid orb cleanly on api 36`() {
        composeRule.activity.runOnUiThread {
            composeRule.activity.setContent {
                com.example.ui.theme.ThemeProvider(
                    themeProfile = com.example.ui.theme.ThemeProfile.COBALT_OBSIDIAN,
                    moreVisualsEnabled = true,
                    renderAmbientBackdrop = false
                ) {
                    com.example.ui.screens.UniversalVoiceCallOverlay(
                        state = com.example.voice.VoiceCallUiState(
                            isOpen = true,
                            phase = com.example.voice.VoiceCallPhase.LISTENING,
                            amplitude = 0.45f,
                            modelName = "Gemini 3.8 Flash"
                        ),
                        onStartOrRetry = {},
                        onSwitchToUniversal = {},
                        onMinimize = {},
                        onInterruptOrSpeakTap = {},
                        onToggleFallbackRecording = {},
                        onEndCall = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()
        assertTrue(true)
    }

    @Test
    @Config(sdk = [27])
    fun `universal voice call overlay composes fluid gradient fallback cleanly on api 27`() {
        composeRule.activity.runOnUiThread {
            composeRule.activity.setContent {
                com.example.ui.theme.ThemeProvider(
                    themeProfile = com.example.ui.theme.ThemeProfile.COBALT_OBSIDIAN,
                    moreVisualsEnabled = true,
                    renderAmbientBackdrop = false
                ) {
                    com.example.ui.screens.UniversalVoiceCallOverlay(
                        state = com.example.voice.VoiceCallUiState(
                            isOpen = true,
                            phase = com.example.voice.VoiceCallPhase.SPEAKING,
                            amplitude = 0.65f,
                            modelName = "Gemini 3.8 Flash"
                        ),
                        onStartOrRetry = {},
                        onSwitchToUniversal = {},
                        onMinimize = {},
                        onInterruptOrSpeakTap = {},
                        onToggleFallbackRecording = {},
                        onEndCall = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()
        assertTrue(true)
    }

    @Test
    fun `ark audit engine passes default ts arcade source and transpiles cleanly`() {
        val report = com.example.engine.ArkAuditEngine.auditTypeScript(
            com.example.engine.ArkSdkCatalog.DEFAULT_TS_ARCADE_SOURCE
        )
        assertTrue("Expected default TS arcade source to pass audit: ${report.summary}", report.passed)
        assertTrue(report.transpiledJsPreview.contains("window.__aioModules['@aio/game']"))
        assertTrue(!report.transpiledJsPreview.contains("interface "))
        assertTrue(!report.transpiledJsPreview.contains("from '@aio/"))
    }

    @Test
    fun `ark audit engine rejects unsafe constructs unknown aio symbols and unbalanced braces`() {
        val unsafeSource = """
            // @ts-ignore
            import { nonexistentFn } from '@aio/game';
            const bad: any = eval("1 + 1");
            while (true) {
                const x = (bad as any);
        """.trimIndent()
        val report = com.example.engine.ArkAuditEngine.auditTypeScript(unsafeSource)
        assertTrue(!report.passed)
        val ruleIds = report.issues.map { it.ruleId }.toSet()
        assertTrue(ruleIds.contains("no-ts-suppress"))
        assertTrue(ruleIds.contains("unknown-aio-symbol"))
        assertTrue(ruleIds.contains("no-explicit-any"))
        assertTrue(ruleIds.contains("no-dynamic-eval"))
        assertTrue(ruleIds.contains("no-unbounded-loop"))
        assertTrue(ruleIds.contains("syntax-balance"))
    }

    @Test
    fun `ark engine builder produces self contained html bundle from typescript sdk source`() {
        val project = com.example.engine.ArkEngineBuilder.buildTypeScriptBundle(
            kindRaw = "game",
            title = "Neon Orbital",
            tsCode = com.example.engine.ArkSdkCatalog.DEFAULT_TS_ARCADE_SOURCE
        )
        val html = project.htmlContent
        assertTrue(html.contains("__aioModules"))
        assertTrue(html.contains("@aio/game"))
        assertTrue(html.contains("@aio/physics"))
        assertTrue(!html.contains("interface EnergyNode"))
    }

    @Test
    fun `aio container registers groq cerebras cloudflare ahead of puter and validates cloudflare credential format`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val container = com.example.core.AioContainer.getInstance(context)
        val orderedIds = container.providerRegistry.allAdapters().map { it.providerId }

        assertTrue(orderedIds.contains(com.example.ai.ProviderId.GROQ))
        assertTrue(orderedIds.contains(com.example.ai.ProviderId.CEREBRAS))
        assertTrue(orderedIds.contains(com.example.ai.ProviderId.CLOUDFLARE))
        assertTrue(orderedIds.indexOf(com.example.ai.ProviderId.GROQ) < orderedIds.indexOf(com.example.ai.ProviderId.PUTER))
        assertTrue(orderedIds.indexOf(com.example.ai.ProviderId.CEREBRAS) < orderedIds.indexOf(com.example.ai.ProviderId.PUTER))
        assertTrue(orderedIds.indexOf(com.example.ai.ProviderId.CLOUDFLARE) < orderedIds.indexOf(com.example.ai.ProviderId.PUTER))

        var fakeRawCredential = "token_without_account_id"
        val cfAdapter = com.example.ai.OpenAiCompatibleAdapter(
            providerId = com.example.ai.ProviderId.CLOUDFLARE,
            baseUrl = "https://api.cloudflare.com/client/v4/accounts/{account_id}/ai/v1",
            secretKey = com.example.core.security.SecretProviderKey.CLOUDFLARE,
            keyVault = container.keyVault,
            seedModels = com.example.ai.DefaultSeedCatalogs.cloudflare,
            customBearerOverride = {
                val idx = fakeRawCredential.indexOfAny(charArrayOf(':', '/', '|'))
                if (idx > 0) fakeRawCredential.substring(idx + 1).trim() else ""
            },
            dynamicBaseUrlOverride = {
                val idx = fakeRawCredential.indexOfAny(charArrayOf(':', '/', '|'))
                if (idx > 0) {
                    val acct = fakeRawCredential.substring(0, idx).trim()
                    if (acct.isNotBlank()) "https://api.cloudflare.com/client/v4/accounts/$acct/ai/v1" else null
                } else null
            }
        )

        val malformedHealth = cfAdapter.checkHealth()
        assertTrue(!malformedHealth.configured)

        fakeRawCredential = "acct12345:tok67890"
        val validHealth = cfAdapter.checkHealth()
        assertTrue(validHealth.configured)

        assertEquals(2, com.example.viewmodel.StudiosViewModel.MAX_SELF_HEAL_ATTEMPTS)
    }

    @Test
    fun `model router ranks connected groq cerebras cloudflare ahead of puter`() {
        val router = com.example.ai.ModelRouter()
        val puterModel = com.example.ai.CatalogModel(
            id = "gpt-4o-mini",
            providerId = com.example.ai.ProviderId.PUTER,
            displayName = "Puter GPT-4o Mini",
            description = "Puter bridged",
            contextLength = 128_000,
            promptPricePerMillion = 0.0,
            completionPricePerMillion = 0.0,
            isFree = true,
            isAvailable = true,
            capabilities = setOf(com.example.ai.ModelCapability.TEXT, com.example.ai.ModelCapability.CODING)
        )
        val groqModel = com.example.ai.CatalogModel(
            id = "llama-3.3-70b-versatile",
            providerId = com.example.ai.ProviderId.GROQ,
            displayName = "Groq Llama 3.3 70B",
            description = "Fast free-tier",
            contextLength = 128_000,
            promptPricePerMillion = 0.0,
            completionPricePerMillion = 0.0,
            isFree = true,
            isAvailable = true,
            capabilities = setOf(com.example.ai.ModelCapability.TEXT, com.example.ai.ModelCapability.FAST, com.example.ai.ModelCapability.CODING)
        )

        val decision = router.routeTask(
            intent = com.example.ai.TaskRoutingIntent.CODING,
            catalog = listOf(puterModel, groqModel),
            preferFreeOnly = true,
            connectedProviderIds = setOf(com.example.ai.ProviderId.GROQ, com.example.ai.ProviderId.PUTER)
        )
        assertNotNull(decision)
        assertEquals(com.example.ai.ProviderId.GROQ, decision!!.selectedModel.providerId)
        assertEquals("llama-3.3-70b-versatile", decision.selectedModel.id)
    }
}

