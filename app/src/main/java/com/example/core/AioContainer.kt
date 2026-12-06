package com.example.core

import android.content.Context
import com.example.ai.AnthropicAdapter
import com.example.ai.DefaultSeedCatalogs
import com.example.ai.GeminiFirebaseAdapter
import com.example.ai.ModelRouter
import com.example.ai.OpenAiCompatibleAdapter
import com.example.ai.OpenRouterAdapter
import com.example.ai.PollinationsAdapter
import com.example.ai.ProviderId
import com.example.ai.ProviderRegistry
import com.example.ai.PuterWebViewBridge
import com.example.core.security.EncryptedKeyVault
import com.example.core.security.SecretProviderKey
import com.example.data.local.AioDatabase
import com.example.data.local.SeedDataInitializer
import com.example.data.local.UserPreferencesStore
import com.example.data.remote.FirestoreSyncRepository
import com.example.engine.AudioMediaHelper
import com.example.engine.UniversalVoiceEngine
import com.example.engine.WorkflowExecutionEngine
import com.example.voice.VoiceCallSessionCoordinator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class AioContainer(context: Context) {
    private val appContext = context.applicationContext
    private val initScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val database: AioDatabase = AioDatabase.getInstance(appContext)
    val preferencesStore: UserPreferencesStore = UserPreferencesStore(appContext)
    val keyVault: EncryptedKeyVault = EncryptedKeyVault(appContext)
    val audioMediaHelper: AudioMediaHelper = AudioMediaHelper(appContext)
    val universalVoiceEngine: UniversalVoiceEngine = UniversalVoiceEngine(appContext)
    val voiceSessionCoordinator: VoiceCallSessionCoordinator = VoiceCallSessionCoordinator(appContext)

    val geminiAdapter = GeminiFirebaseAdapter(keyVault)
    val pollinationsAdapter = PollinationsAdapter(keyVault)
    val openRouterAdapter = OpenRouterAdapter(keyVault)
    val groqAdapter = OpenAiCompatibleAdapter(
        providerId = ProviderId.GROQ,
        baseUrl = "https://api.groq.com/openai/v1",
        secretKey = SecretProviderKey.GROQ,
        keyVault = keyVault,
        seedModels = DefaultSeedCatalogs.groq
    )
    val cerebrasAdapter = OpenAiCompatibleAdapter(
        providerId = ProviderId.CEREBRAS,
        baseUrl = "https://api.cerebras.ai/v1",
        secretKey = SecretProviderKey.CEREBRAS,
        keyVault = keyVault,
        seedModels = DefaultSeedCatalogs.cerebras
    )
    val cloudflareAdapter = OpenAiCompatibleAdapter(
        providerId = ProviderId.CLOUDFLARE,
        baseUrl = "https://api.cloudflare.com/client/v4/accounts/{account_id}/ai/v1",
        secretKey = SecretProviderKey.CLOUDFLARE,
        keyVault = keyVault,
        seedModels = DefaultSeedCatalogs.cloudflare,
        customBearerOverride = {
            val raw = keyVault.getKey(SecretProviderKey.CLOUDFLARE)
            val sepIdx = raw.indexOfAny(charArrayOf(':', '/', '|'))
            if (sepIdx > 0) raw.substring(sepIdx + 1).trim() else ""
        },
        dynamicBaseUrlOverride = {
            val raw = keyVault.getKey(SecretProviderKey.CLOUDFLARE)
            val sepIdx = raw.indexOfAny(charArrayOf(':', '/', '|'))
            if (sepIdx > 0) {
                val accountId = raw.substring(0, sepIdx).trim()
                if (accountId.isNotBlank()) "https://api.cloudflare.com/client/v4/accounts/$accountId/ai/v1" else null
            } else {
                null
            }
        }
    )
    val puterAdapter = PuterWebViewBridge(appContext, keyVault)
    val deepSeekAdapter = OpenAiCompatibleAdapter(
        providerId = ProviderId.DEEPSEEK,
        baseUrl = "https://api.deepseek.com",
        secretKey = SecretProviderKey.DEEPSEEK,
        keyVault = keyVault,
        seedModels = DefaultSeedCatalogs.deepSeek
    )
    val xaiAdapter = OpenAiCompatibleAdapter(
        providerId = ProviderId.XAI,
        baseUrl = "https://api.x.ai/v1",
        secretKey = SecretProviderKey.XAI,
        keyVault = keyVault,
        seedModels = DefaultSeedCatalogs.xaiGrok
    )
    val anthropicAdapter = AnthropicAdapter(keyVault)
    val openAiAdapter = OpenAiCompatibleAdapter(
        providerId = ProviderId.OPENAI,
        baseUrl = "https://api.openai.com/v1",
        secretKey = SecretProviderKey.OPENAI,
        keyVault = keyVault,
        seedModels = DefaultSeedCatalogs.openAi
    )

    val providerRegistry = ProviderRegistry(
        listOf(
            geminiAdapter,
            pollinationsAdapter,
            openRouterAdapter,
            groqAdapter,
            cerebrasAdapter,
            cloudflareAdapter,
            deepSeekAdapter,
            xaiAdapter,
            anthropicAdapter,
            openAiAdapter,
            puterAdapter
        )
    )

    val modelRouter = ModelRouter()
    val workflowEngine = WorkflowExecutionEngine(providerRegistry, database)
    val firestoreSyncRepository = FirestoreSyncRepository(appContext, database)

    init {
        initScope.launch {
            runCatching { SeedDataInitializer.ensureSeeded(database) }
            runCatching { keyVault.refreshStatuses() }
        }
    }

    companion object {
        @Volatile
        private var INSTANCE: AioContainer? = null

        fun getInstance(context: Context): AioContainer {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: AioContainer(context).also { INSTANCE = it }
            }
        }
    }
}
