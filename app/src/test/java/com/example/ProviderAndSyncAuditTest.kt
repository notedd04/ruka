package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.ai.AnthropicAdapter
import com.example.ai.CatalogModel
import com.example.ai.ChatTurn
import com.example.ai.GeminiFirebaseAdapter
import com.example.ai.ModelCapability
import com.example.ai.ModelRouter
import com.example.ai.OpenAiCompatibleAdapter
import com.example.ai.OpenRouterAdapter
import com.example.ai.PollinationsAdapter
import com.example.ai.ProviderId
import com.example.ai.TaskRoutingIntent
import com.example.core.AioContainer
import com.example.core.security.EncryptedKeyVault
import com.example.data.local.AioTier
import com.example.data.local.GeminiConnectionMode
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ProviderAndSyncAuditTest {

    @Test
    fun `openrouter catalog parser clamps negative pricing, parses supported_parameters and max_completion_tokens`() {
        val autoRouterJson = JSONObject(
            """
            {
              "id": "openrouter/auto",
              "name": "Auto Router",
              "context_length": 200000,
              "pricing": {"prompt": "-1", "completion": "-1"},
              "supported_parameters": ["tools", "reasoning"],
              "top_provider": {"max_completion_tokens": 16384}
            }
            """.trimIndent()
        )
        val autoModel = OpenRouterAdapter.parseOpenRouterModelEntry(autoRouterJson)
        assertNotNull(autoModel)
        assertNull(autoModel!!.promptPricePerMillion)
        assertNull(autoModel.completionPricePerMillion)
        assertFalse(autoModel.isFree)
        assertEquals("Usage-billed", autoModel.pricingSummary)
        assertTrue(autoModel.supportsTools)
        assertEquals(16_384, autoModel.maxCompletionTokens)
        assertTrue(ModelCapability.REASONING in autoModel.capabilities)

        val noToolsJson = JSONObject(
            """
            {
              "id": "google/gemma-2-9b-it:free",
              "name": "Gemma 2 9B Free",
              "context_length": 8192,
              "pricing": {"prompt": "0", "completion": "0"},
              "supported_parameters": ["temperature", "max_tokens"]
            }
            """.trimIndent()
        )
        val noToolsModel = OpenRouterAdapter.parseOpenRouterModelEntry(noToolsJson)
        assertNotNull(noToolsModel)
        assertTrue(noToolsModel!!.isFree)
        assertFalse(noToolsModel.supportsTools)
    }

    @Test
    fun `openrouter sse error classifier extracts code metadata and rate limits`() {
        val errJson = JSONObject(
            """
            {
              "message": "Provider returned error",
              "code": 429,
              "metadata": {
                "provider_name": "Chutes",
                "raw": "{\"error\":{\"message\":\"Rate limit exceeded. Retry in 12s\"}}"
              }
            }
            """.trimIndent()
        )
        val classified = OpenRouterAdapter.classifyOpenRouterSseError(errJson, "DeepSeek R1 Free")
        assertEquals(429, classified.statusCode)
        assertTrue(classified.isRateLimit)
        assertTrue(classified.message.contains("Chutes"))
        assertTrue(classified.message.contains("Rate limit exceeded"))
        assertTrue((classified.retryAfterMs ?: 0L) >= 10_000L)

        val gatewayErr = JSONObject("""{"message": "Upstream overloaded", "code": 503}""")
        val unavailable = OpenRouterAdapter.classifyOpenRouterSseError(gatewayErr, "Any Model")
        assertTrue(unavailable.isUnavailable)
        assertEquals(503, unavailable.statusCode)
    }

    @Test
    fun `openai reasoning model detector and anthropic turn sanitizer normalize edge payloads`() {
        assertTrue(OpenAiCompatibleAdapter.isOpenAiReasoningModel("o4-mini"))
        assertTrue(OpenAiCompatibleAdapter.isOpenAiReasoningModel("o3-pro"))
        assertTrue(OpenAiCompatibleAdapter.isOpenAiReasoningModel("gpt-5"))
        assertFalse(OpenAiCompatibleAdapter.isOpenAiReasoningModel("gpt-4.1"))

        val messyTurns = listOf(
            ChatTurn("assistant", "Leading greeting must be dropped"),
            ChatTurn("user", "Part 1"),
            ChatTurn("user", "Part 2"),
            ChatTurn("assistant", "   "),
            ChatTurn("assistant", "Reply 1"),
            ChatTurn("assistant", "Reply 2")
        )
        val cleaned = AnthropicAdapter.sanitizeTurnsForAnthropic(messyTurns)
        assertEquals(2, cleaned.size)
        assertEquals("user", cleaned[0].role)
        assertEquals("Part 1\n\nPart 2", cleaned[0].content)
        assertEquals("assistant", cleaned[1].role)
        assertEquals("Reply 1\n\nReply 2", cleaned[1].content)
    }

    @Test
    fun `pollinations error extractor surfaces json and sse error payloads`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val adapter = PollinationsAdapter(EncryptedKeyVault(context))

        val rawErr = """{"error":{"code":429,"message":"Too many requests from IP"}}"""
        val parsed = adapter.extractNonStreamingResponse(rawErr)
        assertEquals("Too many requests from IP", parsed.errorMessage)
        assertEquals(429, parsed.errorCode)

        val sseJson = JSONObject("""{"error":"Model timed out","status":504}""")
        val errPair = adapter.extractPollinationsJsonError(sseJson)
        assertNotNull(errPair)
        assertEquals("Model timed out", errPair!!.first)
        assertEquals(504, errPair.second)
    }

    @Test
    fun `model router respects disconnected gemini in connectedProviderIds`() {
        val router = ModelRouter()
        val geminiModel = CatalogModel(
            id = "gemini-4-hydrogen",
            providerId = ProviderId.GEMINI,
            displayName = "Gemini 4 Hydrogen",
            description = "Gemini",
            contextLength = 1_000_000,
            promptPricePerMillion = 0.0,
            completionPricePerMillion = 0.0,
            isFree = true,
            capabilities = setOf(ModelCapability.TEXT, ModelCapability.CODING)
        )
        val pollinationsModel = CatalogModel(
            id = "openai",
            providerId = ProviderId.POLLINATIONS,
            displayName = "Pollinations OpenAI",
            description = "Keyless",
            contextLength = 16_000,
            promptPricePerMillion = 0.0,
            completionPricePerMillion = 0.0,
            isFree = true,
            capabilities = setOf(ModelCapability.TEXT, ModelCapability.CODING)
        )

        val decision = router.routeTask(
            intent = TaskRoutingIntent.GENERAL,
            catalog = listOf(geminiModel, pollinationsModel),
            preferFreeOnly = true,
            connectedProviderIds = setOf(ProviderId.POLLINATIONS)
        )
        assertNotNull(decision)
        assertEquals(ProviderId.POLLINATIONS, decision!!.selectedModel.providerId)

        val tierCandidates = router.candidatesForTier(
            tier = AioTier.HIGH,
            catalog = listOf(geminiModel, pollinationsModel),
            connectedProviderIds = setOf(ProviderId.POLLINATIONS)
        )
        assertTrue(tierCandidates.isNotEmpty())
        assertTrue(tierCandidates.all { it.providerId == ProviderId.POLLINATIONS })
    }

    @Test
    fun `gemini adapter extracts inline errors and cloud sync normalizes build job statuses`() {
        val errJson = JSONObject("""{"error":{"code":429,"message":"Quota exceeded","status":"RESOURCE_EXHAUSTED"}}""")
        assertEquals("Quota exceeded", GeminiFirebaseAdapter.extractInlineGeminiStreamError(errJson))

        val blockJson = JSONObject("""{"promptFeedback":{"blockReason":"SAFETY"}}""")
        val blockMsg = GeminiFirebaseAdapter.extractInlineGeminiStreamError(blockJson)
        assertNotNull(blockMsg)
        assertTrue(blockMsg!!.contains("SAFETY"))

        val context = ApplicationProvider.getApplicationContext<Context>()
        val container = AioContainer.getInstance(context)
        val syncRepo = container.cloudRuntimeSyncRepository
        assertEquals("BUILD", syncRepo.normalizeBuildJobStatus("RUNNING"))
        assertEquals("COMPLETED", syncRepo.normalizeBuildJobStatus("VERIFIED"))
        assertEquals("VERIFY_FAILED", syncRepo.normalizeBuildJobStatus("VERIFY_FAILED"))
    }
}
