package com.example

import com.example.core.security.GeminiAccountEntry
import com.example.core.security.SecretProviderKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class KeyVaultUnitTest {

    @Test
    fun testSecretProviderKeyDefaults() {
        assertEquals("GEMINI_API_KEY", SecretProviderKey.GEMINI.envVarName)
        assertEquals("OPENROUTER_API_KEY", SecretProviderKey.OPENROUTER.envVarName)
        assertEquals("DEEPSEEK_API_KEY", SecretProviderKey.DEEPSEEK.envVarName)
    }

    @Test
    fun testGeminiAccountEntryHealth() {
        val entry = GeminiAccountEntry(
            id = "acc_1",
            label = "Primary Key",
            apiKey = "AIzaSyTestKey12345678",
            maskedPreview = "AIzaSy••••5678",
            cooldownUntilMillis = 0L
        )
        assertFalse(entry.isCoolingDown())
    }
}
