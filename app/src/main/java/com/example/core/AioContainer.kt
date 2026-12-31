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
import com.example.core.security.EncryptedKeyVault
import com.example.core.security.SecretProviderKey
import com.example.core.stability.BreadcrumbLog
import com.example.core.stability.CrashLoopGuard
import com.example.core.stability.MainThreadWatchdog
import com.example.data.local.AioDatabase
import com.example.data.local.SeedDataInitializer
import com.example.data.local.UserPreferencesStore
import com.example.data.remote.FirestoreSyncRepository
import com.example.engine.AiWorkerCoordinator
import com.example.engine.AudioMediaHelper
import com.example.engine.UniversalVoiceEngine
import com.example.engine.WorkflowExecutionEngine
import com.example.gemini.android.DiagnosticsLogger
import com.example.gemini.android.GeminiAccountSyncCoordinator
import com.example.gemini.android.GeminiClientFactory
import com.example.gemini.android.LocalMediaStreamingProxy
import com.example.gemini.android.RequestJournalStore
import com.example.gemini.android.WebSessionGeminiClient
import com.example.gemini.android.WebSessionVault
import com.example.gemini.protocol.AccountRef
import com.example.gemini.protocol.GeminiConnectionMode
import com.example.voice.VoiceCallSessionCoordinator
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class AioContainer(context: Context) {
    val appContext: Context = context.applicationContext
    private val initScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val cleanupScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    var cachedDeveloperMode: Boolean = false

    val breadcrumbs: BreadcrumbLog = BreadcrumbLog(appContext)
    val crashLoopGuard: CrashLoopGuard = CrashLoopGuard(appContext, breadcrumbs)
    val mainThreadWatchdog: MainThreadWatchdog = MainThreadWatchdog(
        breadcrumbs = breadcrumbs,
        crashDir = File(appContext.filesDir, "aio_stability")
    )

    val networkMonitor: NetworkConnectivityMonitor = NetworkConnectivityMonitor(appContext)
    val database: AioDatabase = AioDatabase.getInstance(appContext)
    val preferencesStore: UserPreferencesStore = UserPreferencesStore(appContext)
    val keyVault: EncryptedKeyVault = EncryptedKeyVault(appContext)
    lateinit var localMediaProxy: LocalMediaStreamingProxy
    val audioMediaHelper: AudioMediaHelper = AudioMediaHelper(appContext) {
        if (::localMediaProxy.isInitialized) localMediaProxy else null
    }
    val universalVoiceEngine: UniversalVoiceEngine = UniversalVoiceEngine(appContext)
    val voiceSessionCoordinator: VoiceCallSessionCoordinator = VoiceCallSessionCoordinator(appContext)
    val aiWorkerCoordinator: AiWorkerCoordinator = AiWorkerCoordinator(appContext)

    val httpClient: okhttp3.OkHttpClient = okhttp3.OkHttpClient.Builder()
        .connectTimeout(20, java.util.concurrent.TimeUnit.SECONDS)
        .readTimeout(90, java.util.concurrent.TimeUnit.SECONDS)
        .writeTimeout(30, java.util.concurrent.TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    val diagnosticsLogger = DiagnosticsLogger(appContext, breadcrumbs)
    val requestJournalStore = RequestJournalStore(appContext)
    val webSessionVault = WebSessionVault(appContext)

    val geminiAdapter = GeminiFirebaseAdapter(keyVault, httpClient)
    val webSessionClient = WebSessionGeminiClient(
        baseHttpClient = httpClient,
        vault = webSessionVault,
        diagnostics = diagnosticsLogger,
        journalStore = requestJournalStore,
        isSafeMode = { crashLoopGuard.safeModeActive.value },
        isDeveloperMode = { cachedDeveloperMode }
    )
    init {
        localMediaProxy = LocalMediaStreamingProxy(
            context = appContext,
            webClient = webSessionClient,
            diagnostics = diagnosticsLogger,
            maxCacheBytes = 64L * 1024L * 1024L
        )
    }
    val geminiClientFactory = GeminiClientFactory(
        webSessionClient = webSessionClient,
        legacyGeminiAdapter = geminiAdapter,
        webSessionVault = webSessionVault
    )
    val agentEventCoordinator = com.example.engine.AgentEventCoordinator(
        dao = database.agentPersistenceDao()
    )
    val geminiAccountSyncCoordinator = GeminiAccountSyncCoordinator(
        context = appContext,
        database = database,
        clientFactory = geminiClientFactory,
        vault = webSessionVault,
        diagnostics = diagnosticsLogger
    )
    val unifiedGeminiAdapter = com.example.gemini.android.UnifiedGeminiProviderAdapter(
        webSessionClient = webSessionClient,
        legacyGeminiAdapter = geminiAdapter,
        webSessionVault = webSessionVault,
        localMediaProxy = localMediaProxy,
        preferencesStore = preferencesStore,
        geminiClientFactory = geminiClientFactory,
        syncCoordinator = geminiAccountSyncCoordinator
    )
    val pollinationsAdapter = PollinationsAdapter(keyVault, httpClient)
    val openRouterAdapter = OpenRouterAdapter(
        keyVault = keyVault,
        client = httpClient.newBuilder().readTimeout(120, java.util.concurrent.TimeUnit.SECONDS).build()
    )
    val groqAdapter = OpenAiCompatibleAdapter(
        providerId = ProviderId.GROQ,
        baseUrl = "https://api.groq.com/openai/v1",
        secretKey = SecretProviderKey.GROQ,
        keyVault = keyVault,
        seedModels = DefaultSeedCatalogs.groq,
        client = httpClient
    )
    val cerebrasAdapter = OpenAiCompatibleAdapter(
        providerId = ProviderId.CEREBRAS,
        baseUrl = "https://api.cerebras.ai/v1",
        secretKey = SecretProviderKey.CEREBRAS,
        keyVault = keyVault,
        seedModels = DefaultSeedCatalogs.cerebras,
        client = httpClient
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
        },
        client = httpClient
    )
    val deepSeekAdapter = OpenAiCompatibleAdapter(
        providerId = ProviderId.DEEPSEEK,
        baseUrl = "https://api.deepseek.com",
        secretKey = SecretProviderKey.DEEPSEEK,
        keyVault = keyVault,
        seedModels = DefaultSeedCatalogs.deepSeek,
        client = httpClient
    )
    val xaiAdapter = OpenAiCompatibleAdapter(
        providerId = ProviderId.XAI,
        baseUrl = "https://api.x.ai/v1",
        secretKey = SecretProviderKey.XAI,
        keyVault = keyVault,
        seedModels = DefaultSeedCatalogs.xaiGrok,
        client = httpClient
    )
    val anthropicAdapter = AnthropicAdapter(keyVault, httpClient)
    val openAiAdapter = OpenAiCompatibleAdapter(
        providerId = ProviderId.OPENAI,
        baseUrl = "https://api.openai.com/v1",
        secretKey = SecretProviderKey.OPENAI,
        keyVault = keyVault,
        seedModels = DefaultSeedCatalogs.openAi,
        client = httpClient
    )

    val providerRegistry = ProviderRegistry(
        listOf(
            unifiedGeminiAdapter,
            openRouterAdapter,
            groqAdapter,
            cerebrasAdapter,
            cloudflareAdapter,
            deepSeekAdapter,
            xaiAdapter,
            anthropicAdapter,
            openAiAdapter
        )
    )

    val modelRouter = ModelRouter()
    val workflowEngine = WorkflowExecutionEngine(providerRegistry, database)
    val cloudTombstoneStore = com.example.data.remote.CloudDeletionTombstoneStore(appContext)
    val firestoreSyncRepository = FirestoreSyncRepository(
        context = appContext,
        localDb = database,
        tombstoneStore = cloudTombstoneStore
    )
    val cloudRuntimeSyncRepository = com.example.data.remote.CloudRuntimeSyncRepository(appContext, database)
    val remoteComputeManager = com.example.engine.RemoteComputeManager(keyVault, httpClient)
    val codespaceWorkspaceManager = com.example.engine.CodespaceWorkspaceManager(appContext, keyVault, httpClient)
    val offloadTaskCoordinator = com.example.engine.OffloadTaskCoordinator(this)

    val projectFileCacheRepository = com.example.engine.ProjectFileCacheRepository(database)
    val projectMemoryBank = com.example.engine.ProjectMemoryBank(appContext, database)
    val aioSandboxVfs = com.example.engine.AioSandboxVfs(appContext)
    val planRoadmapManager = com.example.engine.PlanRoadmapManager(aioSandboxVfs)
    val aioPatchEngine = com.example.engine.AioPatchEngine(database, projectFileCacheRepository, projectMemoryBank, aioSandboxVfs)
    val aioLocalShellEngine = com.example.engine.AioLocalShellEngine(
        vfs = aioSandboxVfs,
        db = database,
        fileCache = projectFileCacheRepository,
        patchEngine = aioPatchEngine,
        planManager = planRoadmapManager
    )
    val activeMemorySliceBuilder = com.example.engine.ActiveMemorySliceBuilder(
        database,
        projectFileCacheRepository,
        projectMemoryBank
    )
    val jamCheckpointCoordinator = com.example.engine.JamCheckpointCoordinator(
        db = database,
        fileCache = projectFileCacheRepository,
        vfs = aioSandboxVfs,
        memoryBank = projectMemoryBank
    )
    val duskDependencyFetcher = com.example.engine.DuskDependencyFetcher(appContext, httpClient)
    val duskBackgroundBuildManager = com.example.engine.DuskBackgroundBuildManager(
        appContext,
        aioSandboxVfs,
        duskDependencyFetcher
    )

    fun launchBackgroundCleanup(block: suspend () -> Unit) {
        cleanupScope.launch {
            runCatching { block() }
        }
    }

    fun release() {
        audioMediaHelper.release()
        universalVoiceEngine.shutdown()
        runCatching { localMediaProxy.shutdown() }
        runCatching { webSessionClient.close() }
        mainThreadWatchdog.stop()
        breadcrumbs.flushAsync()
    }

    init {
        initScope.launch {
            runCatching {
                preferencesStore.preferences.collect { prefs ->
                    cachedDeveloperMode = prefs.developerMode
                    diagnosticsLogger.rawFrameCaptureEnabled = prefs.developerMode || com.example.BuildConfig.DEBUG
                }
            }
        }
        initScope.launch {
            runCatching { SeedDataInitializer.ensureSeeded(database) }
            runCatching { keyVault.refreshStatuses() }
            runCatching { restoreEnabledCustomProviders() }
            runCatching {
                val prefs = preferencesStore.preferences.first()
                cachedDeveloperMode = prefs.developerMode
                val isWebMode = prefs.geminiConnectionMode == com.example.data.local.GeminiConnectionMode.WEB_SESSION
                if (isWebMode && !crashLoopGuard.safeModeActive.value) {
                    crashLoopGuard.isWebSessionSetupRunning = true
                    try {
                        val ref = geminiClientFactory.activeWebAccountRef(prefs.activeWebAccountId)
                        if (ref.id.isNotBlank()) {
                            webSessionClient.init(
                                AccountRef(
                                    id = ref.id,
                                    label = ref.label,
                                    mode = GeminiConnectionMode.WEB_SESSION
                                )
                            )
                            geminiAccountSyncCoordinator.refreshUsage(ref, webSessionClient)
                        }
                    } finally {
                        crashLoopGuard.isWebSessionSetupRunning = false
                    }
                }
            }
            if (!ProcessIdentity.isWorkerProcess(appContext)) {
                runCatching {
                    if (database.offloadedTaskDao().listActive().isNotEmpty()) {
                        offloadTaskCoordinator.startForegroundWatcherIfNeeded()
                    }
                }
                runCatching {
                    networkMonitor.status.collect { net ->
                        if (net.isOnline) {
                            runCatching { cloudRuntimeSyncRepository.flushAllPendingOutbox() }
                        }
                    }
                }
            }
        }
    }

    suspend fun restoreEnabledCustomProviders() {
        val extensions = runCatching { database.extensionDao().listExtensions() }.getOrDefault(emptyList())
        val enabledCustom = extensions.lastOrNull { !it.builtIn && it.category == "PROVIDER" && it.enabled }
        if (enabledCustom != null) {
            registerCustomExtensionAdapter(enabledCustom)
        }
    }

    fun registerCustomExtensionAdapter(ext: com.example.data.local.ExtensionEntity): Boolean {
        if (ext.builtIn || ext.category != "PROVIDER" || !ext.enabled) return false
        val cfg = runCatching { org.json.JSONObject(ext.configJson) }.getOrNull() ?: return false
        val url = cfg.optString("url", "").trim()
        if (url.isBlank()) return false
        val modelId = cfg.optString("modelId", "").trim().ifBlank { "custom-model" }
        val adapter = OpenAiCompatibleAdapter(
            providerId = ProviderId.CUSTOM,
            baseUrl = url,
            secretKey = null,
            keyVault = keyVault,
            seedModels = listOf(
                com.example.ai.CatalogModel(
                    id = modelId,
                    providerId = ProviderId.CUSTOM,
                    displayName = "${ext.name} · $modelId",
                    description = "Extension provider at $url",
                    contextLength = 64_000,
                    promptPricePerMillion = null,
                    completionPricePerMillion = null,
                    isFree = false,
                    capabilities = setOf(
                        com.example.ai.ModelCapability.TEXT,
                        com.example.ai.ModelCapability.STREAMING
                    )
                )
            ),
            customBearerOverride = { keyVault.getCustomKey(ext.id) },
            client = httpClient
        )
        providerRegistry.register(adapter)
        return true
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
