package com.example.data.network

import com.example.domain.model.AiModelOption
import com.example.domain.model.AiProviderType
import com.example.domain.model.ModelPriceTier
import com.example.domain.model.ReasoningEffort
import com.example.domain.model.SandboxMessage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatAndModelReliabilityTest {

    @Test
    fun `isTextChatModel filters audio image embedding and specialized non-chat models`() {
        assertTrue(ChatModelCompatibilityPolicy.isTextChatModel("gemini-2.5-flash"))
        assertTrue(ChatModelCompatibilityPolicy.isTextChatModel("openai/gpt-4o-mini"))
        assertTrue(ChatModelCompatibilityPolicy.isTextChatModel("claude-sonnet-4-5"))

        assertFalse(ChatModelCompatibilityPolicy.isTextChatModel("aqa"))
        assertFalse(ChatModelCompatibilityPolicy.isTextChatModel("gemini-2.0-flash-exp-image-generation"))
        assertFalse(ChatModelCompatibilityPolicy.isTextChatModel("gemini-2.5-flash-image"))
        assertFalse(ChatModelCompatibilityPolicy.isTextChatModel("imagen-3.0-generate-002"))
        assertFalse(ChatModelCompatibilityPolicy.isTextChatModel("text-embedding-004"))
        assertFalse(ChatModelCompatibilityPolicy.isTextChatModel("deep-research-pro-preview-12-2025"))
        assertFalse(ChatModelCompatibilityPolicy.isTextChatModel("whisper-large-v3"))
        assertFalse(ChatModelCompatibilityPolicy.isTextChatModel("gpt-4o-realtime-preview"))
    }

    @Test
    fun `pickPreferredDefaultModel prefers flagship gemini-2-5-flash over broken or legacy ids`() {
        val models = listOf(
            AiModelOption(id = "aqa", displayName = "AQA"),
            AiModelOption(id = "gemini-1.5-pro", displayName = "Gemini 1.5 Pro"),
            AiModelOption(id = "gemini-2.0-flash-exp-image-generation", displayName = "Image Gen"),
            AiModelOption(id = "gemini-2.5-flash", displayName = "Gemini 2.5 Flash"),
            AiModelOption(id = "gemma-3-27b-it", displayName = "Gemma 3 27B")
        )
        val picked = ChatModelCompatibilityPolicy.pickPreferredDefaultModel(AiProviderType.GEMINI, models)
        assertNotNull(picked)
        assertEquals("gemini-2.5-flash", picked?.id)
    }

    @Test
    fun `normalizeGeminiBaseUrl and modelId clean common endpoint inputs`() {
        assertEquals(
            "https://generativelanguage.googleapis.com/v1beta",
            ChatModelCompatibilityPolicy.normalizeGeminiBaseUrl("https://generativelanguage.googleapis.com")
        )
        assertEquals(
            "https://generativelanguage.googleapis.com/v1beta",
            ChatModelCompatibilityPolicy.normalizeGeminiBaseUrl("https://generativelanguage.googleapis.com/v1beta/models/")
        )
        assertEquals(
            "gemini-2.5-flash",
            ChatModelCompatibilityPolicy.normalizeModelId(AiProviderType.GEMINI, "models/gemini-2.5-flash ")
        )
    }

    @Test
    fun `resolveGeminiThinkingBudget never sets 0 on pro models and keeps casual flash chat fast`() {
        assertEquals(
            0,
            ChatModelCompatibilityPolicy.resolveGeminiThinkingBudget(
                modelId = "gemini-2.5-flash",
                effort = ReasoningEffort.AUTO,
                hasReasoningStream = false,
                requestedMaxTokens = 900
            )
        )
        val proOffBudget = ChatModelCompatibilityPolicy.resolveGeminiThinkingBudget(
            modelId = "gemini-2.5-pro",
            effort = ReasoningEffort.OFF,
            hasReasoningStream = false,
            requestedMaxTokens = 900
        )
        assertTrue((proOffBudget ?: 0) > 0)
        val agentFlashBudget = ChatModelCompatibilityPolicy.resolveGeminiThinkingBudget(
            modelId = "gemini-2.5-flash",
            effort = ReasoningEffort.AUTO,
            hasReasoningStream = true,
            requestedMaxTokens = 3400
        )
        assertEquals(1024, agentFlashBudget)
    }

    @Test
    fun `normalizeTurnHistory merges consecutive user turns and drops error explanations`() {
        val droppedError = ChatModelCompatibilityPolicy.explainFailure("Socket timeout", "Google Gemini Key")
        val history = listOf(
            SandboxMessage(isUser = true, authorName = "EDXO", text = "Yoo"),
            SandboxMessage(isUser = false, authorName = "Ruka", text = droppedError),
            SandboxMessage(isUser = true, authorName = "EDXO", text = "What?")
        )
        val turns = ChatModelCompatibilityPolicy.normalizeTurnHistory(history, "Ruka", "model")
        assertEquals(1, turns.size)
        assertEquals("user", turns[0].first)
        assertEquals("Yoo\n\nWhat?\n\nRuka", turns[0].second)
    }

    @Test
    fun `isPureCasualChat isolates texting from server commands and history lookups`() {
        assertTrue(RukaTurnIntentClassifier.isPureCasualChat("Ruka"))
        assertTrue(RukaTurnIntentClassifier.isPureCasualChat("Yoo\nRuka"))
        assertTrue(RukaTurnIntentClassifier.isPureCasualChat("What?\nWtf?"))
        assertTrue(RukaTurnIntentClassifier.isPureCasualChat("hey how's your day going?"))

        assertFalse(RukaTurnIntentClassifier.isPureCasualChat("make a memes channel"))
        assertFalse(RukaTurnIntentClassifier.isPureCasualChat("what happened in #general earlier"))
        assertFalse(RukaTurnIntentClassifier.isPureCasualChat("remember it's gregg's birthday today"))
        assertFalse(RukaTurnIntentClassifier.isPureCasualChat("delete all channels except general"))
        assertFalse(RukaTurnIntentClassifier.isPureCasualChat("generate an image of a black cat"))
    }

    @Test
    fun `AgentStreamingPreview extracts both JSON reply and plain text streams`() {
        assertEquals("Hey echo! \\n", AgentStreamingPreview.extractReply("""{"reply": "Hey echo! \\n""").replace("\n", "\\n"))
        assertEquals("Hey echo, what's good? 🖤", AgentStreamingPreview.extractReply("Hey echo, what's good? 🖤"))
        assertEquals("", AgentStreamingPreview.extractReply("""{"actions": [{"type": "create_channel""""))
        assertEquals("Yo!", AgentStreamingPreview.extractReply("<think>planning</think>Yo!"))
    }
}
