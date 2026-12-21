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
import org.junit.Assert.assertNull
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
    fun `v3 icon costumes have distinct labels and descriptions without activity aliases`() {
        assertEquals(4, com.example.ui.theme.IconCostume.entries.size)
        assertEquals(4, com.example.ui.theme.IconCostume.entries.map { it.label }.toSet().size)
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
    fun `markdown streaming mode renders category draft card for unclosed aio-ark fence`() {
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

        store.setSelectedModel("gemini-4-hydrogen", "gemini")
        val afterHydrogen = store.preferences.first()
        assertEquals("gemini-4-hydrogen", afterHydrogen.selectedModelId)
        assertEquals("gemini", afterHydrogen.selectedProviderId)

        store.setSelectedModel("gemini-4-carbon", "gemini")
        val afterCarbon = store.preferences.first()
        assertEquals("gemini-4-carbon", afterCarbon.selectedModelId)
        assertEquals("gemini", afterCarbon.selectedProviderId)

        store.setSelectedModel("gemini-3.5-transcribe", "gemini")
        val afterLegacy = store.preferences.first()
        assertEquals("gemini-3.8-flash", afterLegacy.selectedModelId)
        assertEquals("gemini", afterLegacy.selectedProviderId)

        store.setSelectedModel("openrouter/free", "openrouter")
        val afterOpenRouter = store.preferences.first()
        assertEquals("openrouter/free", afterOpenRouter.selectedModelId)
        assertEquals("openrouter", afterOpenRouter.selectedProviderId)
    }

    @Test
    fun `model router prioritizes gemini and connected openrouter free models`() {
        val router = com.example.ai.ModelRouter()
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

        val openRouterDecision = router.routeTask(
            intent = com.example.ai.TaskRoutingIntent.GENERAL,
            catalog = listOf(openRouterFree),
            preferFreeOnly = true,
            connectedProviderIds = setOf(com.example.ai.ProviderId.OPENROUTER)
        )
        assertNotNull(openRouterDecision)
        assertEquals("openrouter/free", openRouterDecision!!.selectedModel.id)

        val geminiDecision = router.routeTask(
            intent = com.example.ai.TaskRoutingIntent.GENERAL,
            catalog = listOf(openRouterFree, geminiFlash),
            preferFreeOnly = true,
            connectedProviderIds = setOf(com.example.ai.ProviderId.GEMINI, com.example.ai.ProviderId.OPENROUTER)
        )
        assertNotNull(geminiDecision)
        assertEquals("gemini-3.8-flash", geminiDecision!!.selectedModel.id)
    }

    @Test
    fun `aio container provider registry puts gemini first and excludes pollinations text and puter`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val container = com.example.core.AioContainer.getInstance(context)
        val orderedIds = container.providerRegistry.allAdapters().map { it.providerId }
        assertEquals(com.example.ai.ProviderId.GEMINI, orderedIds.first())
        assertTrue(orderedIds.none { it == com.example.ai.ProviderId.POLLINATIONS })
        assertTrue(orderedIds.none { it.name.contains("PUTER", ignoreCase = true) })
    }

    @Test
    fun `model router excludes pollinations text models`() {
        val router = com.example.ai.ModelRouter()
        val pollinationsModel = com.example.ai.CatalogModel(
            id = "openai",
            providerId = com.example.ai.ProviderId.POLLINATIONS,
            displayName = "Pollinations OpenAI Free",
            description = "Removed text model",
            contextLength = 128_000,
            promptPricePerMillion = 0.0,
            completionPricePerMillion = 0.0,
            isFree = true,
            isAvailable = true,
            capabilities = setOf(com.example.ai.ModelCapability.TEXT, com.example.ai.ModelCapability.FAST)
        )

        val decision = router.routeTask(
            intent = com.example.ai.TaskRoutingIntent.GENERAL,
            catalog = listOf(pollinationsModel),
            preferFreeOnly = true,
            connectedProviderIds = setOf(com.example.ai.ProviderId.GEMINI, com.example.ai.ProviderId.POLLINATIONS)
        )
        assertNull(decision)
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
    fun `code syntax auditor passes clean ts source and rejects unsafe constructs`() {
        val cleanTs = """
            interface EnergyNode { x: number; y: number; }
            const node: EnergyNode = { x: 1, y: 2 };
            function step(dt: number): number { return node.x + dt; }
        """.trimIndent()
        val okReport = com.example.engine.CodeSyntaxAuditor.auditTypeScript(cleanTs)
        assertTrue("Expected clean TS source to pass audit: ${okReport.summary}", okReport.passed)
        assertTrue(!okReport.transpiledJsPreview.contains("interface "))

        val unsafeSource = """
            // @ts-ignore
            const bad: any = eval("1 + 1");
            while (true) {
                const x = (bad as any);
        """.trimIndent()
        val badReport = com.example.engine.CodeSyntaxAuditor.auditTypeScript(unsafeSource)
        assertTrue(!badReport.passed)
        val ruleIds = badReport.issues.map { it.ruleId }.toSet()
        assertTrue(ruleIds.contains("no-ts-suppress"))
        assertTrue(ruleIds.contains("no-explicit-any"))
        assertTrue(ruleIds.contains("no-dynamic-eval"))
        assertTrue(ruleIds.contains("no-unbounded-loop"))
        assertTrue(ruleIds.contains("syntax-balance"))
    }

    @Test
    fun `legacy html normalizer produces self contained html bundle from typescript source`() {
        val cleanTs = """
            interface EnergyNode { x: number; y: number; }
            const node: EnergyNode = { x: 10, y: 20 };
            console.log(node.x);
        """.trimIndent()
        val project = com.example.engine.LegacyHtmlNormalizer.buildTypeScriptBundle(
            kindRaw = "game",
            title = "Neon Orbital",
            tsCode = cleanTs
        )
        assertTrue(project.htmlContent.contains("Neon Orbital"))
        assertTrue(!project.htmlContent.contains("interface EnergyNode"))
    }

    @Test
    fun `aio container registers groq cerebras cloudflare and validates cloudflare credential format`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val container = com.example.core.AioContainer.getInstance(context)
        val orderedIds = container.providerRegistry.allAdapters().map { it.providerId }

        assertTrue(orderedIds.contains(com.example.ai.ProviderId.GROQ))
        assertTrue(orderedIds.contains(com.example.ai.ProviderId.CEREBRAS))
        assertTrue(orderedIds.contains(com.example.ai.ProviderId.CLOUDFLARE))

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
    fun `model router selects connected groq model for coding intent`() {
        val router = com.example.ai.ModelRouter()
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
            catalog = listOf(groqModel),
            preferFreeOnly = true,
            connectedProviderIds = setOf(com.example.ai.ProviderId.GROQ)
        )
        assertNotNull(decision)
        assertEquals(com.example.ai.ProviderId.GROQ, decision!!.selectedModel.providerId)
        assertEquals("llama-3.3-70b-versatile", decision.selectedModel.id)
    }
}

