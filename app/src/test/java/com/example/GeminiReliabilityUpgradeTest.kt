package com.example

import com.example.ai.CatalogModel
import com.example.ai.ChatTurn
import com.example.ai.GeminiFirebaseAdapter
import com.example.ai.ModelCapability
import com.example.ai.ModelRouter
import com.example.ai.NormalizedStreamEvent
import com.example.ai.ProviderId
import com.example.ai.ProviderRequestQueue
import com.example.core.security.GoogleWorkspaceScopes
import com.example.core.security.clearWorkspaceAuthCaches
import com.example.core.security.hasCachedWorkspaceConsent
import com.example.data.local.AioTier
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class GeminiReliabilityUpgradeTest {

    @Test
    fun `sanitizeTurnsForGemini enforces alternating non-empty turns and preserves attachment prompts`() {
        val messy = listOf(
            ChatTurn("assistant", "Leading model greeting should be dropped"),
            ChatTurn("user", "First user question"),
            ChatTurn("user", "Second consecutive user prompt"),
            ChatTurn("assistant", "   "),
            ChatTurn("assistant", "Model reply"),
            ChatTurn("assistant", "Followup model reply"),
            ChatTurn("user", "")
        )

        val cleanedWithAttachment = GeminiFirebaseAdapter.sanitizeTurnsForGemini(messy, hasAttachments = true)
        assertEquals(3, cleanedWithAttachment.size)
        assertEquals("user", cleanedWithAttachment[0].role)
        assertEquals("First user question\n\nSecond consecutive user prompt", cleanedWithAttachment[0].content)
        assertEquals("assistant", cleanedWithAttachment[1].role)
        assertEquals("Model reply\n\nFollowup model reply", cleanedWithAttachment[1].content)
        assertEquals("user", cleanedWithAttachment[2].role)
        assertEquals("", cleanedWithAttachment[2].content)

        val emptyWithoutAttachment = GeminiFirebaseAdapter.sanitizeTurnsForGemini(
            listOf(ChatTurn("assistant", "Hello"), ChatTurn("user", "   ")),
            hasAttachments = false
        )
        assertTrue(emptyWithoutAttachment.isEmpty())

        val endsWithAssistant = GeminiFirebaseAdapter.sanitizeTurnsForGemini(
            listOf(ChatTurn("user", "Hi"), ChatTurn("assistant", "Hey there")),
            hasAttachments = false
        )
        assertEquals(3, endsWithAssistant.size)
        assertEquals("user", endsWithAssistant.last().role)
        assertEquals("Continue.", endsWithAssistant.last().content)
    }

    @Test
    fun `model router prioritizes reliable gemini 4 daily driver in HIGH tier`() {
        val router = ModelRouter()
        val liveCatalog = listOf(
            CatalogModel(
                id = "gemini-3.8-flash",
                providerId = ProviderId.GEMINI,
                displayName = "Gemini 3.8 Flash",
                description = "Fast",
                contextLength = 1_000_000,
                promptPricePerMillion = 0.0,
                completionPricePerMillion = 0.0,
                isFree = true,
                capabilities = setOf(ModelCapability.TEXT, ModelCapability.CODING)
            ),
            CatalogModel(
                id = "gemini-4-hydrogen",
                providerId = ProviderId.GEMINI,
                displayName = "Gemini 4 Hydrogen",
                description = "Hydrogen",
                contextLength = 1_048_576,
                promptPricePerMillion = 0.0,
                completionPricePerMillion = 0.0,
                isFree = true,
                capabilities = setOf(ModelCapability.TEXT, ModelCapability.CODING)
            ),
            CatalogModel(
                id = "gemini-4-helium",
                providerId = ProviderId.GEMINI,
                displayName = "Gemini 4 Helium",
                description = "Helium",
                contextLength = 1_048_576,
                promptPricePerMillion = 0.0,
                completionPricePerMillion = 0.0,
                isFree = true,
                capabilities = setOf(ModelCapability.TEXT, ModelCapability.CODING)
            )
        )
        val high = router.candidatesForTier(
            tier = AioTier.HIGH,
            catalog = liveCatalog,
            connectedProviderIds = setOf(ProviderId.GEMINI)
        )
        assertEquals(3, high.size)
        assertEquals("gemini-4-helium", high[0].id)
        assertEquals("gemini-4-hydrogen", high[1].id)
        assertEquals("gemini-3.8-flash", high[2].id)
    }

    @Test
    fun `provider request queue permits concurrent Gemini operations without single-lane deadlock`() = runBlocking {
        val firstEntered = CompletableDeferred<Unit>()
        val secondEntered = CompletableDeferred<Unit>()

        withTimeout(2_000L) {
            val job1 = async(Dispatchers.Default) {
                ProviderRequestQueue.withProviderLock(ProviderId.GEMINI) {
                    firstEntered.complete(Unit)
                    secondEntered.await()
                    "first"
                }
            }
            val job2 = async(Dispatchers.Default) {
                firstEntered.await()
                ProviderRequestQueue.withProviderLock(ProviderId.GEMINI) {
                    secondEntered.complete(Unit)
                    "second"
                }
            }
            assertEquals("first", job1.await())
            assertEquals("second", job2.await())
        }
    }

    @Test
    fun `stream error tracks timeout flag and workspace consent cache starts clean`() {
        val defaultErr = NormalizedStreamEvent.Error("Generic failure")
        assertFalse(defaultErr.isTimeout)

        val timeoutErr = NormalizedStreamEvent.Error(
            message = "Stream idle timed out",
            isUnavailable = true,
            statusCode = 504,
            isTimeout = true
        )
        assertTrue(timeoutErr.isTimeout)
        assertTrue(timeoutErr.isUnavailable)
        assertEquals(504, timeoutErr.statusCode)

        clearWorkspaceAuthCaches()
        assertFalse(hasCachedWorkspaceConsent(GoogleWorkspaceScopes.DRIVE_SCOPES, "user@example.com"))
    }

    @Test
    fun `prompt injection builder extracts plan steps from bold bullets headings and strips plan tags`() {
        val rawPlan = """
            <aio_plan title="Voice & Chat Refinement">
            ### Architecture & Layout
            - **Unified State Management**: Keep state cleanly scoped in ViewModel.
            - **Calm Typography**: Apply crisp Material 3 surface hierarchy.
            - **Web Session Filtering**: Narrow model picker strictly to web models.
            - **Verification Pass**: Test offline and streaming recovery flows.
            </aio_plan>
        """.trimIndent()
        val extracted = com.example.ai.PromptInjectionBuilder.extractAioPlanBlock(rawPlan)
        assertTrue(extracted != null && extracted.first == "Voice & Chat Refinement")

        val stripped = com.example.ai.PromptInjectionBuilder.stripPlanBlocks(rawPlan)
        assertFalse(stripped.contains("<aio_plan"))
        assertFalse(stripped.contains("</aio_plan>"))
        assertTrue(stripped.contains("### Voice & Chat Refinement"))

        val steps = com.example.ai.PromptInjectionBuilder.extractStructuredPlanSteps(stripped)
        assertEquals(4, steps.size)
        assertTrue(steps.first().contains("Unified State Management"))
    }
}
