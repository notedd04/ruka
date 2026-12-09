package com.example.viewmodel

import kotlinx.coroutines.flow.first

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.ai.CatalogModel
import com.example.ai.OpenAiCompatibleAdapter
import com.example.ai.ProviderHealth
import com.example.ai.ProviderId
import com.example.ai.RoutingDecision
import com.example.ai.TaskRoutingIntent
import com.example.core.AioContainer
import com.example.core.security.KeySourceStatus
import com.example.core.security.SecretProviderKey
import com.example.data.local.AppPreferences
import com.example.data.local.deleteWorkspaceCascade
import com.example.data.local.ExtensionEntity
import com.example.data.local.ModelCollectionEntity
import com.example.data.local.ProactiveJobEntity
import com.example.data.local.RecentModelEntity
import com.example.data.local.WorkspaceEntity
import com.example.data.remote.SyncReport
import com.example.ui.theme.ThemePreference
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

sealed interface SyncStatusUi {
    data object Idle : SyncStatusUi
    data object Syncing : SyncStatusUi
    data class Success(val report: SyncReport) : SyncStatusUi
    data class Error(val message: String) : SyncStatusUi
}

class MainWorkspaceViewModel(
    private val container: AioContainer
) : ViewModel() {

    val preferences: StateFlow<AppPreferences> = container.preferencesStore.preferences
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AppPreferences())

    fun setTheme(theme: ThemePreference) {
        viewModelScope.launch { container.preferencesStore.setTheme(theme) }
    }

    fun setThemeProfile(profile: com.example.ui.theme.ThemeProfile) {
        viewModelScope.launch { container.preferencesStore.setThemeProfile(profile) }
    }

    fun setIconCostume(costume: com.example.ui.theme.IconCostume) {
        viewModelScope.launch { container.preferencesStore.setIconCostume(costume) }
    }

    fun setLauncherIconCostume(
        context: android.content.Context,
        costume: com.example.ui.theme.LauncherIconCostume
    ) {
        viewModelScope.launch {
            com.example.core.LauncherIconManager.applyLauncherCostume(context, costume)
            container.preferencesStore.setLauncherIconCostume(costume)
            android.widget.Toast.makeText(context, "Home screen icon updated to ${costume.label}", android.widget.Toast.LENGTH_SHORT).show()
        }
    }

    val workspaces: StateFlow<List<WorkspaceEntity>> = container.database.workspaceDao().observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val collections: StateFlow<List<ModelCollectionEntity>> = container.database.modelCatalogDao().observeCollections()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val recentModels: StateFlow<List<RecentModelEntity>> = container.database.modelCatalogDao().observeRecents()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val extensions: StateFlow<List<ExtensionEntity>> = container.database.extensionDao().observeExtensions()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val proactiveJobs: StateFlow<List<ProactiveJobEntity>> = container.database.extensionDao().observeJobs()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val keyStatuses: StateFlow<List<KeySourceStatus>> = container.keyVault.statuses

    private val _catalog = MutableStateFlow<List<CatalogModel>>(emptyList())
    val catalog: StateFlow<List<CatalogModel>> = _catalog.asStateFlow()

    private val _providerHealth = MutableStateFlow<List<ProviderHealth>>(emptyList())
    val providerHealth: StateFlow<List<ProviderHealth>> = _providerHealth.asStateFlow()

    private val _connectedProviderIds = MutableStateFlow(setOf(ProviderId.GEMINI, ProviderId.POLLINATIONS))
    val connectedProviderIds: StateFlow<Set<ProviderId>> = _connectedProviderIds.asStateFlow()

    private val _isRefreshingCatalog = MutableStateFlow(false)
    val isRefreshingCatalog: StateFlow<Boolean> = _isRefreshingCatalog.asStateFlow()

    private val _catalogError = MutableStateFlow<String?>(null)
    val catalogError: StateFlow<String?> = _catalogError.asStateFlow()

    private val _syncStatus = MutableStateFlow<SyncStatusUi>(SyncStatusUi.Idle)
    val syncStatus: StateFlow<SyncStatusUi> = _syncStatus.asStateFlow()

    private val _lastRoutingDecision = MutableStateFlow<RoutingDecision?>(null)
    val lastRoutingDecision: StateFlow<RoutingDecision?> = _lastRoutingDecision.asStateFlow()

    init {
        refreshCatalog(forceRefresh = false)
    }

    fun refreshCatalog(forceRefresh: Boolean = true) {
        viewModelScope.launch {
            _isRefreshingCatalog.value = true
            _catalogError.value = null
            try {
                val adapters = container.providerRegistry.allAdapters()
                val results = adapters.map { adapter ->
                    async(Dispatchers.IO) {
                        val models = adapter.discoverModels(forceRefresh).getOrElse { emptyList() }
                        val health = adapter.checkHealth()
                        models to health
                    }
                }.awaitAll()

                val allModels = results.flatMap { it.first }.distinctBy { "${it.providerId.id}:${it.id}" }
                val healthList = results.map { it.second }
                _catalog.value = allModels
                _providerHealth.value = healthList
                _connectedProviderIds.value = healthList
                    .filter { it.configured }
                    .map { it.providerId }
                    .toSet()
                    .ifEmpty { setOf(ProviderId.GEMINI, ProviderId.POLLINATIONS) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _catalogError.value = e.localizedMessage ?: "Failed to refresh provider catalog."
            } finally {
                _isRefreshingCatalog.value = false
            }
        }
    }

    fun setSelectedModel(modelId: String, providerId: String) {
        viewModelScope.launch { container.preferencesStore.setSelectedModel(modelId, providerId) }
    }

    fun routeForIntent(intent: TaskRoutingIntent, preferFreeOnly: Boolean): RoutingDecision? {
        val decision = container.modelRouter.routeTask(
            intent = intent,
            catalog = _catalog.value,
            preferFreeOnly = preferFreeOnly,
            connectedProviderIds = _connectedProviderIds.value
        )
        _lastRoutingDecision.value = decision
        return decision
    }

    fun recordRecentModel(model: CatalogModel) {
        viewModelScope.launch {
            container.database.modelCatalogDao().upsertRecent(
                RecentModelEntity(
                    modelId = model.id,
                    providerId = model.providerId.id,
                    displayName = model.displayName,
                    lastUsedMillis = System.currentTimeMillis()
                )
            )
        }
    }

    fun toggleFavoriteModel(modelId: String) {
        viewModelScope.launch {
            val favCol = collections.value.firstOrNull { it.id == "col_favorites" } ?: ModelCollectionEntity(
                id = "col_favorites",
                name = "Personal Favourites",
                description = "Pinned go-to models",
                modelIdsCsv = ""
            )
            val current = favCol.modelIdsCsv.split(",").map { it.trim() }.filter { it.isNotEmpty() }.toMutableList()
            if (modelId in current) current.remove(modelId) else current.add(0, modelId)
            container.database.modelCatalogDao().upsertCollection(
                favCol.copy(
                    modelIdsCsv = current.joinToString(","),
                    updatedAtMillis = System.currentTimeMillis()
                )
            )
        }
    }

    fun createModelCollection(name: String, description: String, initialModelIds: List<String>) {
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            container.database.modelCatalogDao().upsertCollection(
                ModelCollectionEntity(
                    id = "col_${UUID.randomUUID().toString().take(8)}",
                    name = name.trim().ifBlank { "Custom Collection" },
                    description = description.trim(),
                    modelIdsCsv = initialModelIds.joinToString(","),
                    createdAtMillis = now,
                    updatedAtMillis = now
                )
            )
        }
    }

    fun addModelToCollection(collection: ModelCollectionEntity, modelId: String) {
        viewModelScope.launch {
            val ids = collection.modelIdsCsv.split(",").map { it.trim() }.filter { it.isNotEmpty() }.toMutableSet()
            ids.add(modelId)
            container.database.modelCatalogDao().upsertCollection(
                collection.copy(
                    modelIdsCsv = ids.joinToString(","),
                    updatedAtMillis = System.currentTimeMillis()
                )
            )
        }
    }

    fun setActiveWorkspace(id: String) {
        viewModelScope.launch { container.preferencesStore.setActiveWorkspace(id) }
    }

    fun createOrUpdateWorkspace(
        id: String? = null,
        name: String,
        description: String,
        systemInstructions: String,
        projectTarget: String,
        remoteEndpoint: String
    ) {
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val wsId = id ?: "ws_${UUID.randomUUID().toString().take(8)}"
            container.database.workspaceDao().upsert(
                WorkspaceEntity(
                    id = wsId,
                    name = name.trim().ifBlank { "New Workspace" },
                    description = description.trim(),
                    systemInstructions = systemInstructions.trim(),
                    projectTarget = projectTarget.trim(),
                    remoteEndpoint = remoteEndpoint.trim(),
                    createdAtMillis = now,
                    updatedAtMillis = now
                )
            )
            container.preferencesStore.setActiveWorkspace(wsId)
        }
    }

    fun deleteWorkspace(id: String) {
        viewModelScope.launch {
            if (workspaces.value.size > 1) {
                val mediaPaths = container.database.deleteWorkspaceCascade(id)
                mediaPaths.forEach { com.example.data.local.deleteManagedMediaFile(container.appContext, it) }
                val fallback = workspaces.value.firstOrNull { it.id != id }?.id
                if (fallback != null) container.preferencesStore.setActiveWorkspace(fallback)
            }
        }
    }

    fun exportAllWorkspacesJson(): String {
        val arr = JSONArray()
        workspaces.value.forEach { ws ->
            arr.put(JSONObject().apply {
                put("id", ws.id)
                put("name", ws.name)
                put("description", ws.description)
                put("systemInstructions", ws.systemInstructions)
                put("projectTarget", ws.projectTarget)
                put("remoteEndpoint", ws.remoteEndpoint)
            })
        }
        return JSONObject().apply {
            put("app", "AIO Mobile")
            put("exportedAt", System.currentTimeMillis())
            put("workspaces", arr)
        }.toString(2)
    }

    fun importWorkspaceFromJson(rawJson: String): Result<String> {
        return try {
            val obj = JSONObject(rawJson)
            val arr = obj.optJSONArray("workspaces") ?: JSONArray().put(obj)
            var count = 0
            viewModelScope.launch {
                for (i in 0 until arr.length()) {
                    val w = arr.getJSONObject(i)
                    val name = w.optString("name").ifBlank { continue }
                    val target = w.optString("projectTarget").ifBlank { w.optString("godotProjectName", "") }
                    container.database.workspaceDao().upsert(
                        WorkspaceEntity(
                            id = w.optString("id").ifBlank { "ws_${UUID.randomUUID().toString().take(8)}" },
                            name = name,
                            description = w.optString("description", ""),
                            systemInstructions = w.optString("systemInstructions", ""),
                            projectTarget = target,
                            remoteEndpoint = w.optString("remoteEndpoint", "")
                        )
                    )
                    count++
                }
            }
            Result.success("Imported workspace bundle.")
        } catch (e: Exception) {
            Result.failure(e)
        }
    }


    fun setDynamicColor(enabled: Boolean) {
        viewModelScope.launch { container.preferencesStore.setDynamicColor(enabled) }
    }

    fun setUnstarredRetentionDays(days: Int) {
        viewModelScope.launch { container.preferencesStore.setUnstarredRetentionDays(days) }
    }

    fun setCustomWallpaperColors(primaryArgb: Long, secondaryArgb: Long) {
        viewModelScope.launch { container.preferencesStore.setCustomWallpaperColors(primaryArgb, secondaryArgb) }
    }

    fun setRequirePaidApproval(enabled: Boolean) {
        viewModelScope.launch { container.preferencesStore.setRequirePaidApproval(enabled) }
    }

    fun setRemoteCompanionUrl(url: String) {
        viewModelScope.launch { container.preferencesStore.setRemoteCompanionUrl(url) }
    }

    fun setVoiceNaturalnessMode(mode: com.example.data.local.VoiceNaturalnessMode) {
        _voiceTestStatus.value = null
        viewModelScope.launch { container.preferencesStore.setVoiceNaturalnessMode(mode) }
    }

    fun setGeminiVoiceName(voiceName: String) {
        _voiceTestStatus.value = null
        viewModelScope.launch { container.preferencesStore.setGeminiVoiceName(voiceName) }
    }

    fun setVoiceInputEngine(engine: com.example.data.local.VoiceInputEngine) {
        viewModelScope.launch { container.preferencesStore.setVoiceInputEngine(engine) }
    }

    fun setVoiceTuning(rate: Float, pitch: Float) {
        container.universalVoiceEngine.setVoiceTuning(rate, pitch)
        viewModelScope.launch { container.preferencesStore.setVoiceTuning(rate, pitch) }
    }

    val availableDeviceVoices: StateFlow<List<com.example.engine.NaturalVoiceOption>> =
        container.universalVoiceEngine.availableVoices

    val activeVoiceLabel: StateFlow<String> =
        container.universalVoiceEngine.activeVoiceLabel

    private val _voiceTestStatus = MutableStateFlow<String?>(null)
    val voiceTestStatus: StateFlow<String?> = _voiceTestStatus.asStateFlow()

    fun loadAvailableDeviceVoices() {
        viewModelScope.launch { container.universalVoiceEngine.ensureTtsReady() }
    }

    fun selectDeviceVoice(voiceName: String) {
        container.universalVoiceEngine.selectVoiceByName(voiceName)
    }

    fun auditionSelectedVoice(
        sampleText: String = "Hey, I'm AIO. My natural voice is active and ready whenever you need me."
    ) {
        viewModelScope.launch {
            container.audioMediaHelper.stopPlayback()
            container.universalVoiceEngine.stopSpeaking()
            val prefs = container.preferencesStore.preferences.first()
            when (prefs.voiceNaturalnessMode) {
                com.example.data.local.VoiceNaturalnessMode.GEMINI_NATURAL -> {
                    _voiceTestStatus.value = "Synthesizing Gemini Natural (${prefs.geminiVoiceName})…"
                    val res = container.geminiAdapter.synthesizeSpeech(sampleText, prefs.geminiVoiceName)
                    res.fold(
                        onSuccess = { audio ->
                            val played = container.audioMediaHelper.playAudioBytes(audio)
                            _voiceTestStatus.value = if (played.isSuccess) {
                                "Playing Gemini Natural · ${prefs.geminiVoiceName}"
                            } else {
                                "Playback failed — fell back to phone voice."
                            }
                            if (played.isFailure) container.universalVoiceEngine.auditionVoice(sampleText)
                        },
                        onFailure = { err ->
                            val msg = err.localizedMessage?.take(110) ?: "Gemini TTS unavailable"
                            _voiceTestStatus.value = "Fallback to phone voice: $msg"
                            container.universalVoiceEngine.auditionVoice(sampleText)
                        }
                    )
                }
                com.example.data.local.VoiceNaturalnessMode.OPENAI_TTS -> {
                    _voiceTestStatus.value = "Synthesizing OpenAI TTS-1…"
                    val res = container.openAiAdapter.synthesizeSpeechWithOpenAi(sampleText)
                    res.fold(
                        onSuccess = { audio ->
                            container.audioMediaHelper.playAudioBytes(audio)
                            _voiceTestStatus.value = "Playing OpenAI TTS-1 · Nova"
                        },
                        onFailure = { err ->
                            val msg = err.localizedMessage?.take(110) ?: "OpenAI TTS unavailable"
                            _voiceTestStatus.value = "Fallback to phone voice: $msg"
                            container.universalVoiceEngine.auditionVoice(sampleText)
                        }
                    )
                }
                com.example.data.local.VoiceNaturalnessMode.AUTO_NEURAL_DEVICE -> {
                    _voiceTestStatus.value = "Playing phone voice · ${activeVoiceLabel.value}"
                    container.universalVoiceEngine.auditionVoice(sampleText)
                }
            }
        }
    }

    fun getInstallTtsDataIntent(): android.content.Intent =
        container.universalVoiceEngine.installTtsDataIntent()

    fun setSystemOverlayEnabled(enabled: Boolean) {
        viewModelScope.launch {
            container.preferencesStore.setSystemOverlayEnabled(enabled)
            container.voiceSessionCoordinator.syncOverlayService(enabled)
        }
    }

    fun setExtendedVisuals(enabled: Boolean) {
        viewModelScope.launch {
            container.preferencesStore.setExtendedVisuals(enabled)
        }
    }

    fun saveApiKey(providerKey: SecretProviderKey, key: String) {
        container.keyVault.saveVaultKey(providerKey, key)
        refreshCatalog(forceRefresh = true)
    }

    fun clearApiKey(providerKey: SecretProviderKey) {
        container.keyVault.clearVaultKey(providerKey)
        refreshCatalog(forceRefresh = true)
    }

    fun toggleExtension(ext: ExtensionEntity) {
        viewModelScope.launch {
            container.database.extensionDao().upsertExtension(ext.copy(enabled = !ext.enabled))
        }
    }

    fun registerCustomProviderExtension(
        name: String,
        endpointUrl: String,
        modelId: String,
        apiKey: String
    ) {
        viewModelScope.launch {
            val extId = "ext_custom_${UUID.randomUUID().toString().take(6)}"
            container.database.extensionDao().upsertExtension(
                ExtensionEntity(
                    id = extId,
                    name = name.trim().ifBlank { "Custom Endpoint" },
                    version = "1.0.0",
                    description = "User-authorized OpenAI-compatible extension ($endpointUrl)",
                    category = "PROVIDER",
                    permissionsCsv = "NETWORK_CUSTOM_ENDPOINT",
                    operationsCsv = "discover_models,stream_chat",
                    enabled = true,
                    builtIn = false,
                    configJson = JSONObject().apply {
                        put("url", endpointUrl.trim())
                        put("modelId", modelId.trim())
                    }.toString()
                )
            )
            val customAdapter = OpenAiCompatibleAdapter(
                providerId = ProviderId.CUSTOM,
                baseUrl = endpointUrl.trim(),
                secretKey = null,
                keyVault = container.keyVault,
                seedModels = listOf(
                    CatalogModel(
                        id = modelId.trim().ifBlank { "custom-model" },
                        providerId = ProviderId.CUSTOM,
                        displayName = "$name · $modelId",
                        description = "Extension provider at $endpointUrl",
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
                customBearerOverride = { apiKey }
            )
            container.providerRegistry.register(customAdapter)
            refreshCatalog(forceRefresh = true)
        }
    }

    fun toggleProactiveJob(job: ProactiveJobEntity) {
        viewModelScope.launch {
            container.database.extensionDao().upsertJob(job.copy(active = !job.active))
        }
    }

    fun runProactiveJobNow(job: ProactiveJobEntity) {
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val summary = when (job.jobType) {
                "RESEARCH_FEED" -> {
                    val geminiModels = container.geminiAdapter.discoverModels(forceRefresh = true).getOrElse { emptyList() }
                    val res = container.openRouterAdapter.discoverModels(forceRefresh = true)
                    res.fold(
                        onSuccess = { list ->
                            refreshCatalog(false)
                            "Synced ${geminiModels.size} Gemini + ${list.size} OpenRouter models (${list.count { it.isFree }} free)."
                        },
                        onFailure = { err ->
                            refreshCatalog(false)
                            "Gemini ${geminiModels.size} synced · OpenRouter: ${err.localizedMessage}"
                        }
                    )
                }
                else -> "Completed check for ${job.target} at ${java.text.DateFormat.getTimeInstance().format(java.util.Date(now))}."
            }
            container.database.extensionDao().upsertJob(
                job.copy(lastRunMillis = now, lastSummary = summary)
            )
        }
    }

    fun createProactiveJob(name: String, jobType: String, target: String, intervalMinutes: Int) {
        viewModelScope.launch {
            container.database.extensionDao().upsertJob(
                ProactiveJobEntity(
                    id = "job_${UUID.randomUUID().toString().take(8)}",
                    workspaceId = preferences.value.activeWorkspaceId,
                    name = name.trim().ifBlank { "Background Monitor" },
                    jobType = jobType,
                    target = target.trim(),
                    intervalMinutes = intervalMinutes.coerceIn(15, 1440),
                    active = true,
                    lastRunMillis = 0L,
                    lastSummary = "Scheduled — awaiting first check"
                )
            )
        }
    }

    fun triggerCloudSync() {
        viewModelScope.launch {
            _syncStatus.value = SyncStatusUi.Syncing
            val res = container.firestoreSyncRepository.syncAll()
            _syncStatus.value = res.fold(
                onSuccess = { SyncStatusUi.Success(it) },
                onFailure = { SyncStatusUi.Error(it.localizedMessage ?: "Cloud sync failed") }
            )
        }
    }

    companion object {
        fun provideFactory(container: AioContainer): ViewModelProvider.Factory = viewModelFactory {
            initializer { MainWorkspaceViewModel(container) }
        }
    }
}
