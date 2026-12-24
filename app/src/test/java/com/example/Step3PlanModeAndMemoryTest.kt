package com.example

import com.example.ai.CatalogModel
import com.example.ai.ModelCapability
import com.example.ai.NormalizedChatRequest
import com.example.ai.PromptInjectionBuilder
import com.example.ai.ProviderId
import com.example.ai.WorkspacePreferenceMemorySynthesizer
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Step3PlanModeAndMemoryTest {

    private val geminiHelium = CatalogModel(
        id = "gemini-4-helium",
        providerId = ProviderId.GEMINI,
        displayName = "Gemini 4 Helium",
        description = "Dynamic Gemini model",
        contextLength = 1_000_000,
        promptPricePerMillion = null,
        completionPricePerMillion = null,
        isFree = false,
        capabilities = setOf(ModelCapability.TEXT, ModelCapability.CODING)
    )

    @Test
    fun `normal coding prompt does not inject plan mode or unconditional plan_create boilerplate`() {
        val prompt = PromptInjectionBuilder.buildCodingPrompt(
            model = geminiHelium,
            identityName = "AIO",
            autoApproveEnabled = true,
            planModeEnabled = false,
            preferSingleRunnableOutput = false,
            userMemoryBlock = "<user_memory>\nSaved Preferences:\n- [planning] Keep responses concise.\n</user_memory>"
        )
        assertFalse("Normal turn must not activate PLAN MODE header", prompt.contains("PLAN MODE IS ACTIVE"))
        assertFalse("Normal turn must not force plan.create when roadmap is missing", prompt.contains("call `plan.create` once with unticked"))
        assertTrue("Synthesized user memory must be included", prompt.contains("<user_memory>"))
    }

    @Test
    fun `explicit plan mode flag stays frozen and uses autonomous direct execution`() {
        val prompt = PromptInjectionBuilder.buildCodingPrompt(
            model = geminiHelium,
            identityName = "AIO",
            autoApproveEnabled = true,
            planModeEnabled = true,
            preferSingleRunnableOutput = false
        )
        assertFalse("Frozen plan mode must not activate blocking read-only plan gate", prompt.contains("PLAN MODE (EXPLICITLY REQUESTED"))
        assertTrue("Prompt should encourage autonomous AUTO-TODOS execution", prompt.contains("AUTO-TODOS"))
    }

    @Test
    fun `normalized chat request defaults isExplicitPlanMode to false`() {
        val req = NormalizedChatRequest(
            model = geminiHelium,
            messages = emptyList(),
            systemPrompt = "User mentioned PLAN MODE in quoted text"
        )
        assertFalse("Quoted text must never trigger explicit plan mode", req.isExplicitPlanMode)
    }

    @Test
    fun `preference synthesizer extracts user directives without leaking unrelated prior prompts`() {
        val extracted = WorkspacePreferenceMemorySynthesizer.extractPreferencesFromPrompt(
            "Keep responses concise and brief. Save that in memory."
        )
        assertTrue("Should detect concise_responses", extracted.any { it.key == "concise_responses" })
        assertTrue("Should detect save_in_memory", extracted.any { it.key == "save_in_memory" })
        val block = WorkspacePreferenceMemorySynthesizer.synthesizeMemoryBlock(
            preferences = extracted,
            priorUserPrompts = listOf("Unrelated prior chat prompt from another session")
        )
        assertTrue(block.contains("<user_memory>"))
        assertFalse("Must not leak unrelated priorUserPrompts into global <user_memory>", block.contains("Unrelated prior chat prompt"))
    }
}
