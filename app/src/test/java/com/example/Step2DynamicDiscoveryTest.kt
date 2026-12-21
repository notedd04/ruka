package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.ai.AnthropicAdapter
import com.example.ai.CatalogModel
import com.example.ai.GeminiFirebaseAdapter
import com.example.ai.ModelCapability
import com.example.ai.ModelRouter
import com.example.ai.OpenAiCompatibleAdapter
import com.example.ai.OpenRouterAdapter
import com.example.ai.PollinationsAdapter
import com.example.ai.ProviderId
import com.example.core.security.EncryptedKeyVault
import com.example.core.security.SecretProviderKey
import com.example.data.local.AioTier
import com.example.gemini.android.WebAccountRecord
import com.example.gemini.protocol.BootstrapParser
import com.example.gemini.protocol.ModelRegistryStore
import com.example.gemini.protocol.WebAccountState
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Step2DynamicDiscoveryTest {

    @Test
    fun `helium is included in default protocol models and discovered from html`() {
        assertTrue(ModelRegistryStore.DEFAULT_MODELS_JSON.contains("gemini-4-helium"))

        val fakeHtml = """
            <html><script>
            var models = ["gemini-4-helium", "gemini-4-hydrogen", "gemini-2.5-flash"];
            </script></html>
        """.trimIndent()
        val discovered = BootstrapParser.discoverModelsInHtml(fakeHtml, nowMillis = 1_700_000_000_000L)
        assertTrue(discovered.any { it.id == "gemini-4-helium" })
        assertTrue(discovered.any { it.id == "gemini-4-hydrogen" })
    }

    @Test
    fun `gemini adapter preserves helium id and reports tier quota instead of usage billed`() {
        assertEquals("gemini-4-helium", GeminiFirebaseAdapter.normalizeLegacyModelId("gemini-4-helium"))
        assertEquals("gemini-4-helium", GeminiFirebaseAdapter.normalizeLegacyModelId("helium"))

        val helium = CatalogModel(
            id = "gemini-4-helium",
            providerId = ProviderId.GEMINI,
            displayName = "Gemini 4 Helium",
            description = "Helium",
            contextLength = 1_048_576,
            promptPricePerMillion = 0.0,
            completionPricePerMillion = 0.0,
            isFree = false,
            capabilities = setOf(ModelCapability.TEXT)
        )
        assertEquals("Tier / API quota", helium.pricingSummary)

        val external = helium.copy(
            providerId = ProviderId.OPENROUTER,
            id = "openrouter/auto",
            promptPricePerMillion = null,
            completionPricePerMillion = null
        )
        assertEquals("Usage-billed", external.pricingSummary)
    }

    @Test
    fun `unconfigured providers discover zero models and pollinations disables text chat`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val vault = EncryptedKeyVault(context)

        assertFalse(ProviderId.POLLINATIONS.supportsTextChat)
        assertTrue(PollinationsAdapter(vault).discoverModels(forceRefresh = true).getOrThrow().isEmpty())
        assertTrue(AnthropicAdapter(vault).discoverModels(forceRefresh = true).getOrThrow().isEmpty())
        assertTrue(OpenRouterAdapter(vault).discoverModels(forceRefresh = true).getOrThrow().isEmpty())
        assertTrue(
            OpenAiCompatibleAdapter(
                providerId = ProviderId.GROQ,
                baseUrl = "https://api.groq.com/openai/v1",
                secretKey = SecretProviderKey.GROQ,
                keyVault = vault,
                seedModels = emptyList()
            ).discoverModels(forceRefresh = true).getOrThrow().isEmpty()
        )
    }

    @Test
    fun `web account stays healthy for use when rate limited and cooldown isolates single model`() {
        val limitedAccount = WebAccountRecord(
            id = "acc_1",
            label = "Primary",
            state = WebAccountState.LIMITED,
            limitedUntilMillis = System.currentTimeMillis() + 60_000L
        )
        assertTrue(limitedAccount.isHealthyForUse)

        val helium = CatalogModel(
            id = "gemini-4-helium",
            providerId = ProviderId.GEMINI,
            displayName = "Gemini 4 Helium",
            description = "Helium",
            contextLength = 1_048_576,
            promptPricePerMillion = 0.0,
            completionPricePerMillion = 0.0,
            isFree = true,
            capabilities = setOf(ModelCapability.TEXT)
        )
        val hydrogen = helium.copy(id = "gemini-4-hydrogen", displayName = "Gemini 4 Hydrogen")

        val available = ModelRouter().candidatesForTier(
            tier = AioTier.HIGH,
            catalog = listOf(helium, hydrogen),
            connectedProviderIds = setOf(ProviderId.GEMINI),
            isCooldownActive = { it.id == "gemini-4-hydrogen" }
        )
        assertEquals(listOf("gemini-4-helium"), available.map { it.id })
    }
}
