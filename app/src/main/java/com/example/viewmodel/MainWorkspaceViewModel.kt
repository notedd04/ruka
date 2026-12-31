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
import com.example.data.local.FileCacheEntity
import com.example.data.local.ModelCollectionEntity
import com.example.data.local.PatchRecordEntity
import com.example.data.local.ProactiveJobEntity
import com.example.data.local.ProjectMemoryEntity
import com.example.data.local.RecentModelEntity
import com.example.data.local.WorkspaceEntity
import com.example.data.remote.SyncReport
import com.example.ui.theme.ThemePreference
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuthRecentLoginRequiredException
import com.google.firebase.auth.auth
import kotlinx.coroutines.tasks.await
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

sealed interface SyncStatusUi {
    data object Idle : SyncStatusUi
    data object Syncing : SyncStatusUi
    data class Success(val report: SyncReport) : SyncStatusUi
    data class Error(val message: String) : SyncStatusUi
}

data class DuskTerminalLine(
    val id: String = UUID.randomUUID().toString(),
    val command: String,
    val output: String,
    val exitCode: Int,
    val cwd: String,
    val timestampMillis: Long = System.currentTimeMillis()
)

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

    fun setDeveloperMode(enabled: Boolean) {
        viewModelScope.launch { container.preferencesStore.setDeveloperMode(enabled) }
    }

    fun setAutoApproveActions(enabled: Boolean) {
        viewModelScope.launch { container.preferencesStore.setAutoApproveActions(enabled) }
    }

    fun setAioTier(tier: com.example.data.local.AioTier) {
        viewModelScope.launch { container.preferencesStore.setAioTier(tier) }
    }

    fun setShowUnstarredDrafts(enabled: Boolean) {
        viewModelScope.launch { container.preferencesStore.setShowUnstarredDrafts(enabled) }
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

    @OptIn(ExperimentalCoroutinesApi::class)
    val activeSyncCursor: StateFlow<com.example.data.local.SyncCursorEntity?> = preferences
        .map { it.activeWorkspaceId.ifBlank { "ws_aio_dev" } }
        .distinctUntilChanged()
        .flatMapLatest { projectId ->
            container.cloudRuntimeSyncRepository.observeCursor(projectId)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    @OptIn(ExperimentalCoroutinesApi::class)
    val activeProjectMemories: StateFlow<List<ProjectMemoryEntity>> = preferences
        .map { it.activeWorkspaceId.ifBlank { "ws_aio_dev" } }
        .distinctUntilChanged()
        .flatMapLatest { projectId ->
            container.database.projectMemoryDao().observeActiveByProject(projectId)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    @OptIn(ExperimentalCoroutinesApi::class)
    val activeProjectCachedFiles: StateFlow<List<FileCacheEntity>> = preferences
        .map { it.activeWorkspaceId.ifBlank { "ws_aio_dev" } }
        .distinctUntilChanged()
        .flatMapLatest { projectId ->
            container.database.fileCacheDao().observeByProject(projectId)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    @OptIn(ExperimentalCoroutinesApi::class)
    val activeProjectPatches: StateFlow<List<PatchRecordEntity>> = preferences
        .map { it.activeWorkspaceId.ifBlank { "ws_aio_dev" } }
        .distinctUntilChanged()
        .flatMapLatest { projectId ->
            container.database.patchJournalDao().observeForProject(projectId)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _activeConstitutionText = MutableStateFlow("")
    val activeConstitutionText: StateFlow<String> = _activeConstitutionText.asStateFlow()

    val keyStatuses: StateFlow<List<KeySourceStatus>> = container.keyVault.statuses

    private val _catalog = MutableStateFlow<List<CatalogModel>>(emptyList())
    val catalog: StateFlow<List<CatalogModel>> = _catalog.asStateFlow()

    private val _providerHealth = MutableStateFlow<List<ProviderHealth>>(emptyList())
    val providerHealth: StateFlow<List<ProviderHealth>> = _providerHealth.asStateFlow()

    private val _connectedProviderIds = MutableStateFlow<Set<ProviderId>>(emptySet())
    val connectedProviderIds: StateFlow<Set<ProviderId>> = _connectedProviderIds.asStateFlow()

    private val _isRefreshingCatalog = MutableStateFlow(false)
    val isRefreshingCatalog: StateFlow<Boolean> = _isRefreshingCatalog.asStateFlow()

    private val _catalogError = MutableStateFlow<String?>(null)
    val catalogError: StateFlow<String?> = _catalogError.asStateFlow()

    private val _syncStatus = MutableStateFlow<SyncStatusUi>(SyncStatusUi.Idle)
    val syncStatus: StateFlow<SyncStatusUi> = _syncStatus.asStateFlow()

    private val _lastRoutingDecision = MutableStateFlow<RoutingDecision?>(null)
    val lastRoutingDecision: StateFlow<RoutingDecision?> = _lastRoutingDecision.asStateFlow()

    val networkStatus: StateFlow<com.example.core.NetworkStatus> = container.networkMonitor.status

    private val _workspaceSnapshot = MutableStateFlow(com.example.core.security.WorkspaceAuthSnapshot())
    val workspaceSnapshot: StateFlow<com.example.core.security.WorkspaceAuthSnapshot> =
        _workspaceSnapshot.asStateFlow()

    private val _pendingWorkspaceConsent = MutableStateFlow<android.content.IntentSender?>(null)
    val pendingWorkspaceConsent: StateFlow<android.content.IntentSender?> =
        _pendingWorkspaceConsent.asStateFlow()

    private val _workspaceActionMessage = MutableStateFlow<String?>(null)
    val workspaceActionMessage: StateFlow<String?> = _workspaceActionMessage.asStateFlow()

    private val _remoteComputeState = MutableStateFlow(com.example.engine.RemoteComputeState())
    val remoteComputeState: StateFlow<com.example.engine.RemoteComputeState> =
        _remoteComputeState.asStateFlow()

    private val _duskQuotaStatus = MutableStateFlow(
        com.example.engine.DuskQuotaStatus(
            usedBytes = 0L,
            projectCount = 0,
            fileCount = 0,
            snapshotCount = 0
        )
    )
    val duskQuotaStatus: StateFlow<com.example.engine.DuskQuotaStatus> = _duskQuotaStatus.asStateFlow()

    private val _duskProjects = MutableStateFlow<List<com.example.engine.VfsManifest>>(emptyList())
    val duskProjects: StateFlow<List<com.example.engine.VfsManifest>> = _duskProjects.asStateFlow()

    private val _activeDuskFiles = MutableStateFlow<List<com.example.engine.DuskFileEntry>>(emptyList())
    val activeDuskFiles: StateFlow<List<com.example.engine.DuskFileEntry>> = _activeDuskFiles.asStateFlow()

    private val _duskTerminalHistory = MutableStateFlow<List<DuskTerminalLine>>(emptyList())
    val duskTerminalHistory: StateFlow<List<DuskTerminalLine>> = _duskTerminalHistory.asStateFlow()

    private val _duskTerminalCwd = MutableStateFlow("/projects")
    val duskTerminalCwd: StateFlow<String> = _duskTerminalCwd.asStateFlow()

    private val _duskWorkflowRuns = MutableStateFlow<List<com.example.engine.WorkflowRunSummary>>(emptyList())
    val duskWorkflowRuns: StateFlow<List<com.example.engine.WorkflowRunSummary>> = _duskWorkflowRuns.asStateFlow()

    val duskBuildStatus: StateFlow<com.example.engine.DuskBackgroundBuildStatus?> =
        container.duskBackgroundBuildManager.status

    val activeDuskPlanState: StateFlow<com.example.engine.PlanState?> =
        container.planRoadmapManager.activePlanState

    init {
        refreshCatalog(forceRefresh = false)
        observeGoogleProfileAndAvatar()
        observeGeminiConnectionModeAndAccounts()
        refreshWorkspaceStatus()
        refreshRemoteComputeState()
        observeOffloadedTasksAndWorkspace()
        observeConstitutionForWorkspace()
        refreshDuskWorkspace()
    }

    private fun observeOffloadedTasksAndWorkspace() {
        viewModelScope.launch {
            container.offloadTaskCoordinator.observeAllTasks().collect { tasks ->
                _remoteComputeState.value = _remoteComputeState.value.copy(offloadedTasks = tasks)
            }
        }
        viewModelScope.launch {
            container.preferencesStore.preferences.collect { prefs ->
                val syncedList = prefs.syncedSecretNamesCsv
                    .split(',')
                    .map { it.trim() }
                    .filter { it.isNotBlank() }
                val repoConfigured = prefs.workspaceRepoFullName.isNotBlank()
                _remoteComputeState.value = _remoteComputeState.value.copy(
                    workspaceRepo = com.example.engine.WorkspaceRepoStatus(
                        configured = repoConfigured,
                        repoFullName = prefs.workspaceRepoFullName,
                        htmlUrl = if (repoConfigured) "https://github.com/${prefs.workspaceRepoFullName}" else "",
                        isPrivate = true,
                        bootstrapped = prefs.workspaceBootstrapped,
                        syncedSecretNames = syncedList,
                        lastSyncedMillis = prefs.lastSecretSyncMillis,
                        statusDetail = when {
                            repoConfigured && prefs.workspaceBootstrapped ->
                                "Private workspace ${prefs.workspaceRepoFullName} ready (${syncedList.size} secret(s) synced)"
                            repoConfigured ->
                                "Private repo ${prefs.workspaceRepoFullName} linked — tap Sync Template to bootstrap runner"
                            else ->
                                "Connect GitHub to initialize private aio-workspace repo"
                        }
                    )
                )
            }
        }
    }

    private fun observeGoogleProfileAndAvatar() {
        viewModelScope.launch {
            com.example.core.security.safeFirebaseUserFlow(container.appContext).collect { user ->
                if (user != null) {
                    val name = user.displayName.orEmpty().ifBlank { "Google User" }
                    val email = user.email.orEmpty()
                    container.preferencesStore.setCachedGoogleProfile(
                        uid = user.uid,
                        name = name,
                        email = email
                    )
                    val photoUrl = user.photoUrl?.toString()
                    val avatarResult = com.example.core.security.syncGoogleAvatarAndAccent(
                        context = container.appContext,
                        photoUrl = photoUrl,
                        uid = user.uid,
                        httpClient = container.httpClient
                    )
                    if (avatarResult != null) {
                        container.preferencesStore.setCachedGoogleProfile(
                            uid = user.uid,
                            name = name,
                            email = email,
                            avatarPath = avatarResult.localPath
                        )
                        container.preferencesStore.setAvatarAccentColors(
                            primaryArgb = avatarResult.primaryArgb,
                            secondaryArgb = avatarResult.secondaryArgb
                        )
                    }
                    refreshWorkspaceStatus()
                } else {
                    refreshWorkspaceStatus()
                }
            }
        }
    }

    private fun observeGeminiConnectionModeAndAccounts() {
        viewModelScope.launch {
            container.preferencesStore.preferences
                .map { Triple(it.geminiConnectionMode, it.activeWebAccountId, it.selectedModelId) }
                .distinctUntilChanged()
                .collect { (mode, _, currentModelId) ->
                    refreshCatalog(forceRefresh = false)
                    if (mode == com.example.data.local.GeminiConnectionMode.WEB_SESSION &&
                        currentModelId.isNotBlank() &&
                        currentModelId.startsWith("gemini")
                    ) {
                        val normalized = container.unifiedGeminiAdapter.normalizeWebModelId(currentModelId)
                        if (normalized != currentModelId) {
                            container.preferencesStore.setSelectedModel(normalized, ProviderId.GEMINI.id)
                        }
                    }
                }
        }
        viewModelScope.launch {
            container.webSessionVault.accounts.collect {
                refreshCatalog(forceRefresh = false)
            }
        }
    }

    fun refreshCatalog(forceRefresh: Boolean = true) {
        viewModelScope.launch {
            _isRefreshingCatalog.value = true
            _catalogError.value = null
            try {
                container.restoreEnabledCustomProviders()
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
                runCatching {
                    val convIds = container.database.conversationDao().observeByWorkspace(id).first().map { it.id }
                    val nodeIds = container.database.knowledgeDao().observeNodes().first()
                        .filter { it.workspaceId == id }.map { it.id }
                    val wfIds = container.database.workflowDao().observeAll().first()
                        .filter { it.workspaceId == id }.map { it.id }
                    val now = System.currentTimeMillis()
                    container.cloudTombstoneStore.recordDeletion(
                        com.example.data.remote.CloudDeletionTombstoneStore.COL_WORKSPACES,
                        id,
                        now
                    )
                    convIds.forEach { convId ->
                        container.cloudTombstoneStore.recordDeletion(
                            com.example.data.remote.CloudDeletionTombstoneStore.COL_CONVERSATIONS,
                            convId,
                            now
                        )
                    }
                    nodeIds.forEach { nodeId ->
                        container.cloudTombstoneStore.recordDeletion(
                            com.example.data.remote.CloudDeletionTombstoneStore.COL_KNOWLEDGE,
                            nodeId,
                            now
                        )
                    }
                    wfIds.forEach { wfId ->
                        container.cloudTombstoneStore.recordDeletion(
                            com.example.data.remote.CloudDeletionTombstoneStore.COL_WORKFLOWS,
                            wfId,
                            now
                        )
                    }
                }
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
        val parsed = parseWorkspaceBundle(rawJson).getOrElse { err ->
            return Result.failure(err)
        }
        viewModelScope.launch {
            parsed.forEach { ws ->
                container.database.workspaceDao().upsert(ws)
            }
        }
        return Result.success("Imported ${parsed.size} workspace${if (parsed.size == 1) "" else "s"}.")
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
                    val isWebNoKey = prefs.geminiConnectionMode == com.example.data.local.GeminiConnectionMode.WEB_SESSION &&
                        container.keyVault.getKey(com.example.core.security.SecretProviderKey.GEMINI).isBlank()
                    if (isWebNoKey) {
                        _voiceTestStatus.value = "Using phone neural voice (no API key needed in Web Session)"
                        container.universalVoiceEngine.auditionVoice(sampleText)
                    } else {
                        val voiceTag = if (prefs.developerMode) "Gemini Natural (${prefs.geminiVoiceName})" else "AIO Natural (${prefs.geminiVoiceName})"
                        _voiceTestStatus.value = "Synthesizing $voiceTag…"
                        val res = container.geminiAdapter.synthesizeSpeech(sampleText, prefs.geminiVoiceName)
                    res.fold(
                        onSuccess = { audio ->
                            val played = container.audioMediaHelper.playAudioBytes(audio)
                            _voiceTestStatus.value = if (played.isSuccess) {
                                "Playing ${if (prefs.developerMode) "Gemini Natural" else "Natural Voice"} · ${prefs.geminiVoiceName}"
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

    private fun invalidateProviderCatalog(providerKey: SecretProviderKey) {
        when (providerKey) {
            SecretProviderKey.GEMINI -> container.geminiAdapter.invalidateCatalogCache()
            SecretProviderKey.OPENROUTER -> container.openRouterAdapter.invalidateCatalogCache()
            SecretProviderKey.GROQ -> container.groqAdapter.invalidateCatalogCache()
            SecretProviderKey.CEREBRAS -> container.cerebrasAdapter.invalidateCatalogCache()
            SecretProviderKey.CLOUDFLARE -> container.cloudflareAdapter.invalidateCatalogCache()
            SecretProviderKey.DEEPSEEK -> container.deepSeekAdapter.invalidateCatalogCache()
            SecretProviderKey.XAI -> container.xaiAdapter.invalidateCatalogCache()
            SecretProviderKey.OPENAI -> container.openAiAdapter.invalidateCatalogCache()
            else -> Unit
        }
    }

    fun saveApiKey(providerKey: SecretProviderKey, key: String) {
        container.keyVault.saveVaultKey(providerKey, key)
        invalidateProviderCatalog(providerKey)
        refreshCatalog(forceRefresh = true)
    }

    fun clearApiKey(providerKey: SecretProviderKey) {
        container.keyVault.clearVaultKey(providerKey)
        invalidateProviderCatalog(providerKey)
        refreshCatalog(forceRefresh = true)
    }

    fun toggleExtension(ext: ExtensionEntity) {
        viewModelScope.launch {
            val updated = ext.copy(enabled = !ext.enabled)
            container.database.extensionDao().upsertExtension(updated)
            if (!ext.builtIn && ext.category == "PROVIDER") {
                if (updated.enabled) {
                    container.registerCustomExtensionAdapter(updated)
                } else {
                    val remaining = container.database.extensionDao().listExtensions()
                        .lastOrNull { !it.builtIn && it.category == "PROVIDER" && it.enabled }
                    if (remaining != null) {
                        container.registerCustomExtensionAdapter(remaining)
                    } else {
                        container.providerRegistry.unregister(ProviderId.CUSTOM)
                    }
                }
                refreshCatalog(forceRefresh = false)
            }
        }
    }

    fun registerCustomProviderExtension(
        name: String,
        endpointUrl: String,
        modelId: String,
        apiKey: String
    ) {
        val cleanUrl = endpointUrl.trim()
        if (cleanUrl.isBlank()) return
        val cleanName = name.trim().ifBlank { "Custom Endpoint" }
        val cleanModel = modelId.trim().ifBlank { "custom-model" }
        viewModelScope.launch {
            val extId = "ext_custom_${UUID.randomUUID().toString().take(6)}"
            container.keyVault.saveCustomKey(extId, apiKey)
            val entity = ExtensionEntity(
                id = extId,
                name = cleanName,
                version = "1.0.0",
                description = "User-authorized OpenAI-compatible extension ($cleanUrl)",
                category = "PROVIDER",
                permissionsCsv = "NETWORK_CUSTOM_ENDPOINT",
                operationsCsv = "discover_models,stream_chat",
                enabled = true,
                builtIn = false,
                configJson = JSONObject().apply {
                    put("url", cleanUrl)
                    put("modelId", cleanModel)
                }.toString()
            )
            container.database.extensionDao().upsertExtension(entity)
            container.registerCustomExtensionAdapter(entity)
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
            val targetLabel = job.target.ifBlank { job.name }
            container.database.extensionDao().upsertJob(
                job.copy(lastSummary = "Running check for $targetLabel...")
            )
            val now = System.currentTimeMillis()
            val timeLabel = java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT).format(java.util.Date(now))
            val summary = when (job.jobType.uppercase()) {
                "RESEARCH_FEED" -> {
                    val geminiModels = container.unifiedGeminiAdapter.discoverModels(forceRefresh = true).getOrElse { emptyList() }
                    val res = container.openRouterAdapter.discoverModels(forceRefresh = true)
                    res.fold(
                        onSuccess = { list ->
                            refreshCatalog(false)
                            "Synced ${geminiModels.size} Gemini + ${list.size} OpenRouter models (${list.count { it.isFree }} free) at $timeLabel."
                        },
                        onFailure = { err ->
                            refreshCatalog(false)
                            "Gemini ${geminiModels.size} synced at $timeLabel · OpenRouter: ${err.localizedMessage ?: "error"}"
                        }
                    )
                }
                "REPO_WATCH" -> executeRepoOrEndpointWatch(job.target.trim(), job.name, timeLabel)
                else -> executeTopicOrWebWatch(job.target.trim(), job.name, timeLabel)
            }
            container.database.extensionDao().upsertJob(
                job.copy(lastRunMillis = now, lastSummary = summary)
            )
        }
    }

    private suspend fun executeRepoOrEndpointWatch(
        target: String,
        fallbackName: String,
        timeLabel: String
    ): String = kotlinx.coroutines.withContext(Dispatchers.IO) {
        val clean = target.ifBlank { fallbackName }
        val githubSlugRegex = Regex("""^[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+$""")
        if (githubSlugRegex.matches(clean)) {
            val req = okhttp3.Request.Builder()
                .url("https://api.github.com/repos/$clean")
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "AIO-Mobile/2.0")
                .build()
            val repoResult = runCatching {
                container.httpClient.newCall(req).execute().use { resp ->
                    val code = resp.code
                    val raw = resp.body?.string().orEmpty()
                    code to raw
                }
            }.getOrNull()
            if (repoResult != null) {
                val (code, raw) = repoResult
                if (code in 200..299 && raw.isNotBlank()) {
                    val obj = runCatching { JSONObject(raw) }.getOrNull()
                    if (obj != null) {
                        val fullName = obj.optString("full_name", clean)
                        val stars = obj.optInt("stargazers_count", 0)
                        val issues = obj.optInt("open_issues_count", 0)
                        val pushed = obj.optString("pushed_at", "").take(10)
                        return@withContext "$fullName · $stars stars · $issues open issues · pushed ${pushed.ifBlank { "n/a" }} ($timeLabel)"
                    }
                }
                return@withContext "GitHub API returned HTTP $code for $clean at $timeLabel."
            }
        }

        if (com.example.engine.WebResearchClient.isSafePublicUrl(clean)) {
            val started = System.nanoTime()
            val req = okhttp3.Request.Builder()
                .url(clean)
                .header("User-Agent", "AIO-Mobile/2.0")
                .build()
            val check = runCatching {
                container.httpClient.newCall(req).execute().use { resp ->
                    val ms = ((System.nanoTime() - started) / 1_000_000L).coerceAtLeast(1L)
                    "HTTP ${resp.code} (${ms} ms) for $clean at $timeLabel."
                }
            }.getOrElse { err ->
                "Check failed for $clean at $timeLabel: ${err.localizedMessage ?: "unreachable"}"
            }
            return@withContext check
        }

        executeTopicOrWebWatch(clean, fallbackName, timeLabel)
    }

    private suspend fun executeTopicOrWebWatch(
        target: String,
        fallbackName: String,
        timeLabel: String
    ): String {
        val query = target.ifBlank { fallbackName }
        if (com.example.engine.WebResearchClient.isSafePublicUrl(query)) {
            val page = runCatching { com.example.engine.WebResearchClient.fetchAndReadUrl(query, maxChars = 600) }.getOrNull()
            return if (page != null) {
                val snippet = page.description.ifBlank { page.bodyText.lineSequence().firstOrNull().orEmpty() }.take(140)
                "${page.title} ($timeLabel): ${snippet.ifBlank { page.url }}"
            } else {
                "Could not fetch $query at $timeLabel (blocked or unreachable)."
            }
        }
        val hits = runCatching { com.example.engine.WebResearchClient.searchWeb(query, maxResults = 3) }
            .getOrDefault(emptyList())
        return if (hits.isNotEmpty()) {
            val top = hits.first()
            "${hits.size} live hit(s) at $timeLabel · Top: \"${top.title}\" (${top.url})"
        } else {
            "Checked \"$query\" at $timeLabel · No live web results returned."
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

    fun clearWorkspaceActionMessage() {
        _workspaceActionMessage.value = null
    }

    fun setUseGoogleAvatarAccent(enabled: Boolean) {
        viewModelScope.launch { container.preferencesStore.setUseGoogleAvatarAccent(enabled) }
    }

    fun clearCachedGoogleProfileOnSignOut() {
        viewModelScope.launch {
            container.preferencesStore.clearCachedGoogleProfile()
            com.example.engine.AioAuthEventBus.clearWebAuthData(container.appContext)
            refreshWorkspaceStatus()
        }
    }

    suspend fun deleteAccountAndAllData(credentialManager: CredentialManager?): Result<String> {
        val currentUser = com.example.core.security.safeCurrentFirebaseUser(container.appContext)
        if (currentUser != null) {
            val cloudDelete = container.firestoreSyncRepository.deleteAllUserCloudData()
            if (cloudDelete.isFailure) {
                return Result.failure(
                    cloudDelete.exceptionOrNull()
                        ?: IllegalStateException("Unable to delete cloud sync data. Check your internet connection and retry.")
                )
            }
            val authDelete = runCatching { currentUser.delete().await() }
            val authErr = authDelete.exceptionOrNull()
            if (authErr != null) {
                if (authErr is FirebaseAuthRecentLoginRequiredException) {
                    return Result.failure(
                        IllegalStateException("For security, please sign out, sign back in with Google, and tap Delete account again.")
                    )
                }
                return Result.failure(authErr)
            }
        }

        withContext(Dispatchers.IO) {
            runCatching { container.cloudTombstoneStore.clearAll() }
            runCatching { container.keyVault.clearAllSecrets() }
            runCatching { container.webSessionVault.clearAllSessions() }
            runCatching { container.localMediaProxy.clearAllForSignOut() }
            runCatching { com.example.gemini.android.WebSessionVault.clearAppWebViewCookies() }
            runCatching { com.example.engine.AioAuthEventBus.clearWebAuthData(container.appContext) }
            runCatching { com.example.core.security.clearWorkspaceAuthCaches() }
            runCatching { container.database.clearAllTables() }
            runCatching { com.example.data.local.SeedDataInitializer.ensureSeeded(container.database) }
            runCatching { container.preferencesStore.resetAllForAccountDeletion() }
            runCatching { credentialManager?.clearCredentialState(ClearCredentialStateRequest()) }
            runCatching { Firebase.auth.signOut() }
        }
        refreshWorkspaceStatus()
        refreshCatalog(forceRefresh = false)
        refreshDuskWorkspace()
        return Result.success("Your account, cloud sync records, and local workspace data have been deleted.")
    }

    fun markSignInPromptSeen() {
        viewModelScope.launch {
            container.preferencesStore.setHasSeenSignInPrompt(true)
        }
    }

    fun postWorkspaceMessage(msg: String) {
        _workspaceActionMessage.value = msg
    }

    fun refreshWorkspaceStatus() {
        viewModelScope.launch {
            val prefs = container.preferencesStore.preferences.first()
            _workspaceSnapshot.value = com.example.core.security.GoogleWorkspaceManager.fetchWorkspaceSnapshot(
                context = container.appContext,
                cachedEmail = prefs.cachedGoogleEmail,
                httpClient = container.httpClient
            )
        }
    }

    private var pendingConsentServiceKey: String? = null

    fun requestWorkspaceConsent(serviceKey: String? = null) {
        viewModelScope.launch {
            val prefs = container.preferencesStore.preferences.first()
            val user = com.example.core.security.safeCurrentFirebaseUser(container.appContext)
            if (user == null) {
                _workspaceActionMessage.value = "Sign in with Google first to connect Drive, Docs, Calendar, and Gmail."
                return@launch
            }
            val email = user.email?.takeIf { it.isNotBlank() } ?: prefs.cachedGoogleEmail
            val scopes = serviceKey?.let { com.example.core.security.GoogleWorkspaceScopes.scopesForService(it) }
                ?: com.example.core.security.GoogleWorkspaceScopes.ALL_WORKSPACE_SCOPES
            pendingConsentServiceKey = serviceKey
            when (
                val outcome = com.example.core.security.authorizeWorkspaceScopes(
                    context = container.appContext,
                    scopes = scopes,
                    accountEmail = email
                )
            ) {
                is com.example.core.security.WorkspaceAuthOutcome.Authorized -> {
                    val label = serviceKey?.replaceFirstChar { it.uppercase() } ?: "Google Workspace"
                    _workspaceActionMessage.value = "$label access verified."
                    pendingConsentServiceKey = null
                    refreshWorkspaceStatus()
                }
                is com.example.core.security.WorkspaceAuthOutcome.NeedsConsent -> {
                    _pendingWorkspaceConsent.value = outcome.intentSender
                }
                is com.example.core.security.WorkspaceAuthOutcome.Unavailable -> {
                    pendingConsentServiceKey = null
                    _workspaceActionMessage.value = outcome.reason
                    refreshWorkspaceStatus()
                }
            }
        }
    }

    fun onWorkspaceConsentResult(data: android.content.Intent?) {
        _pendingWorkspaceConsent.value = null
        val svc = pendingConsentServiceKey
        pendingConsentServiceKey = null
        val svcLabel = svc?.replaceFirstChar { it.uppercase() } ?: "Google Workspace"
        val outcome = com.example.core.security.parseWorkspaceAuthorizationResult(container.appContext, data)
        when (outcome) {
            is com.example.core.security.WorkspaceAuthOutcome.Authorized -> {
                _workspaceActionMessage.value = "$svcLabel connected cleanly."
                refreshWorkspaceStatus()
            }
            is com.example.core.security.WorkspaceAuthOutcome.Unavailable -> {
                _workspaceActionMessage.value = if (outcome.reason.contains("cancelled", ignoreCase = true)) {
                    "$svcLabel consent cancelled. If Google showed a 403/unverified error, open the 403 Troubleshooter below to add your Gmail as a Test User."
                } else {
                    outcome.reason
                }
                refreshWorkspaceStatus()
            }
            is com.example.core.security.WorkspaceAuthOutcome.NeedsConsent -> Unit
        }
    }

    fun backupWorkspacesToDrive() {
        viewModelScope.launch {
            if (!container.networkMonitor.refresh().isOnline) {
                _workspaceActionMessage.value = "Offline — connect to internet to back up workspaces to Drive."
                return@launch
            }
            val user = com.example.core.security.safeCurrentFirebaseUser(container.appContext)
            if (user == null) {
                _workspaceActionMessage.value = "Sign in with Google to save a backup to Google Drive."
                return@launch
            }
            val outcome = com.example.core.security.authorizeWorkspaceScopes(
                context = container.appContext,
                scopes = listOf(com.example.core.security.GoogleWorkspaceScopes.DRIVE_FILE),
                accountEmail = user.email
            )
            when (outcome) {
                is com.example.core.security.WorkspaceAuthOutcome.NeedsConsent -> {
                    _pendingWorkspaceConsent.value = outcome.intentSender
                }
                is com.example.core.security.WorkspaceAuthOutcome.Unavailable -> {
                    _workspaceActionMessage.value = outcome.reason
                }
                is com.example.core.security.WorkspaceAuthOutcome.Authorized -> {
                    _workspaceActionMessage.value = "Backing up workspaces to Google Drive..."
                    val payload = exportAllWorkspacesJson()
                    val dateStamp = java.text.SimpleDateFormat("yyyyMMdd-HHmm", java.util.Locale.US)
                        .format(java.util.Date())
                    val res = com.example.core.security.GoogleWorkspaceClient.uploadDriveJsonBackup(
                        accessToken = outcome.accessToken,
                        httpClient = container.httpClient,
                        fileName = "aio-workspaces-$dateStamp.json",
                        jsonPayload = payload
                    )
                    _workspaceActionMessage.value = res.fold(
                        onSuccess = { file -> "Saved ${file.name} to Google Drive." },
                        onFailure = { err ->
                            val msg = err.localizedMessage ?: "Google Drive backup failed."
                            if (com.example.core.security.GoogleWorkspaceClient.isApiActivationOrVerification403(msg)) {
                                val updatedStatuses = _workspaceSnapshot.value.statuses.map { row ->
                                    if (row.iconResName == "drive") {
                                        row.copy(
                                            connected = false,
                                            apiBlocked = true,
                                            helpUrl = com.example.core.security.GoogleWorkspaceManager.DRIVE_API_ENABLE_URL,
                                            details = "Google Drive API blocked (403) · Enable Drive API in Cloud Console or use Local Backup (.json)"
                                        )
                                    } else {
                                        row
                                    }
                                }
                                _workspaceSnapshot.value = _workspaceSnapshot.value.copy(statuses = updatedStatuses)
                                "Drive API blocked (403) — tap Save Backup (.json), Share Backup, or Enable API below."
                            } else {
                                msg
                            }
                        }
                    )
                }
            }
        }
    }

    fun refreshRemoteComputeState() {
        viewModelScope.launch {
            val prefs = container.preferencesStore.preferences.first()
            val hasPat = container.remoteComputeManager.hasGithubToken()
            val online = container.networkMonitor.refresh().isOnline
            val bridgeHealth = if (online && prefs.remoteCompanionUrl.isNotBlank()) {
                container.remoteComputeManager.checkBridgeHealth(prefs.remoteCompanionUrl)
            } else if (prefs.remoteCompanionUrl.isBlank()) {
                com.example.engine.ComputeBridgeHealth()
            } else {
                com.example.engine.ComputeBridgeHealth(
                    configured = true,
                    reachable = false,
                    statusLabel = "Offline",
                    detail = "Bridge saved (${prefs.remoteCompanionUrl}); offline right now."
                )
            }

            if (!hasPat) {
                _remoteComputeState.value = _remoteComputeState.value.copy(
                    githubConnected = false,
                    githubUsername = "",
                    codespaces = emptyList(),
                    githubRepos = emptyList(),
                    codespacesStatus = "Add a GitHub token to view repositories or wake cloud Codespaces",
                    bridgeHealth = bridgeHealth,
                    isBusy = false
                )
                return@launch
            }

            if (!online) {
                _remoteComputeState.value = _remoteComputeState.value.copy(
                    githubConnected = true,
                    githubUsername = prefs.githubCodespacesUser,
                    codespacesStatus = "Offline — GitHub token stored safely on device",
                    bridgeHealth = bridgeHealth,
                    isBusy = false
                )
                return@launch
            }

            _remoteComputeState.value = _remoteComputeState.value.copy(
                isBusy = true,
                bridgeHealth = bridgeHealth
            )
            val csDeferred = async(Dispatchers.IO) { container.remoteComputeManager.refreshCodespaces() }
            val reposDeferred = async(Dispatchers.IO) { container.remoteComputeManager.listUserRepos(limit = 12) }
            val csRes = csDeferred.await()
            val reposList = reposDeferred.await().getOrDefault(emptyList())
            csRes.fold(
                onSuccess = { (user, list) ->
                    container.preferencesStore.setGithubCodespacesUser(user)
                    _remoteComputeState.value = _remoteComputeState.value.copy(
                        githubConnected = true,
                        githubUsername = user,
                        codespaces = list,
                        githubRepos = reposList,
                        codespacesStatus = "@$user · ${reposList.size} repo${if (reposList.size == 1) "" else "s"} · ${list.size} Codespace${if (list.size == 1) "" else "s"}",
                        bridgeHealth = bridgeHealth,
                        isBusy = false
                    )
                },
                onFailure = { err ->
                    _remoteComputeState.value = _remoteComputeState.value.copy(
                        githubConnected = reposList.isNotEmpty(),
                        githubRepos = reposList,
                        codespacesStatus = err.localizedMessage ?: "Could not load GitHub Codespaces",
                        bridgeHealth = bridgeHealth,
                        isBusy = false
                    )
                }
            )
        }
    }

    private val _githubDevicePrompt = MutableStateFlow<com.example.engine.GithubDeviceCodePrompt?>(null)
    val githubDevicePrompt: StateFlow<com.example.engine.GithubDeviceCodePrompt?> = _githubDevicePrompt.asStateFlow()

    private val _githubDeviceStatus = MutableStateFlow<String?>(null)
    val githubDeviceStatus: StateFlow<String?> = _githubDeviceStatus.asStateFlow()

    private var githubDevicePollJob: kotlinx.coroutines.Job? = null

    fun saveGithubCodespacesToken(token: String) {
        val clean = token.trim()
        if (clean.isBlank()) return
        container.remoteComputeManager.saveGithubToken(clean)
        viewModelScope.launch {
            if (container.networkMonitor.refresh().isOnline) {
                val repoRes = container.codespaceWorkspaceManager.bootstrapWorkspaceTemplates(forceUpdate = false)
                repoRes.onSuccess { repo ->
                    container.preferencesStore.setWorkspaceRepoState(repo.fullName, bootstrapped = true)
                    _workspaceActionMessage.value = "GitHub connected · private ${repo.fullName} ready."
                }
            }
            refreshRemoteComputeState()
        }
    }

    fun startGithubDeviceFlow(clientId: String) {
        val clean = clientId.trim()
        if (clean.isBlank()) {
            _githubDeviceStatus.value = "Enter a GitHub OAuth App Client ID or use 1-Tap GitHub Token."
            return
        }
        githubDevicePollJob?.cancel()
        githubDevicePollJob = viewModelScope.launch {
            _githubDeviceStatus.value = "Requesting GitHub device code..."
            val startRes = container.remoteComputeManager.startGithubDeviceFlow(clean)
            startRes.fold(
                onFailure = { err ->
                    _githubDeviceStatus.value = err.localizedMessage ?: "Failed to start GitHub Device Flow."
                },
                onSuccess = { prompt ->
                    _githubDevicePrompt.value = prompt
                    _githubDeviceStatus.value = "Enter code ${prompt.userCode} in your browser to authorize AIO."
                    var intervalMs = prompt.intervalSec * 1000L
                    val deadline = System.currentTimeMillis() + prompt.expiresInSec * 1000L
                    while (System.currentTimeMillis() < deadline) {
                        kotlinx.coroutines.delay(intervalMs)
                        when (val outcome = container.remoteComputeManager.pollGithubDeviceFlowStep(clean, prompt.deviceCode)) {
                            com.example.engine.GithubDevicePollOutcome.Pending -> Unit
                            is com.example.engine.GithubDevicePollOutcome.SlowDown -> {
                                intervalMs = (outcome.newIntervalSec * 1000L).coerceAtLeast(5_000L)
                            }
                            is com.example.engine.GithubDevicePollOutcome.Authorized -> {
                                _githubDevicePrompt.value = null
                                _githubDeviceStatus.value = null
                                saveGithubCodespacesToken(outcome.accessToken)
                                return@launch
                            }
                            is com.example.engine.GithubDevicePollOutcome.Error -> {
                                _githubDevicePrompt.value = null
                                _githubDeviceStatus.value = outcome.message
                                return@launch
                            }
                        }
                    }
                    _githubDevicePrompt.value = null
                    _githubDeviceStatus.value = "Device authorization timed out. Try again."
                }
            )
        }
    }

    fun cancelGithubDeviceFlow() {
        githubDevicePollJob?.cancel()
        githubDevicePollJob = null
        _githubDevicePrompt.value = null
        _githubDeviceStatus.value = null
    }

    fun disconnectGithubCodespaces() {
        cancelGithubDeviceFlow()
        container.remoteComputeManager.clearGithubToken()
        viewModelScope.launch { container.preferencesStore.setGithubCodespacesUser("") }
        refreshRemoteComputeState()
    }

    fun controlCodespace(codespaceName: String, action: String) {
        viewModelScope.launch {
            _remoteComputeState.value = _remoteComputeState.value.copy(isBusy = true)
            val res = container.remoteComputeManager.controlCodespace(codespaceName, action)
            _workspaceActionMessage.value = res.fold(
                onSuccess = { it },
                onFailure = { it.localizedMessage ?: "Codespace command failed" }
            )
            refreshRemoteComputeState()
        }
    }

    fun pingRemoteBridge(urlOverride: String? = null) {
        viewModelScope.launch {
            val targetUrl = urlOverride?.trim() ?: container.preferencesStore.preferences.first().remoteCompanionUrl
            if (urlOverride != null) {
                container.preferencesStore.setRemoteCompanionUrl(targetUrl)
            }
            _remoteComputeState.value = _remoteComputeState.value.copy(isBusy = true)
            val health = container.remoteComputeManager.checkBridgeHealth(targetUrl)
            _remoteComputeState.value = _remoteComputeState.value.copy(
                bridgeHealth = health,
                isBusy = false
            )
        }
    }

    fun initializePrivateWorkspaceRepo(forceUpdateTemplates: Boolean = true) {
        viewModelScope.launch {
            if (!container.networkMonitor.refresh().isOnline) {
                _workspaceActionMessage.value = "Offline — connect to internet to initialize private aio-workspace."
                return@launch
            }
            _remoteComputeState.value = _remoteComputeState.value.copy(isBusy = true)
            val res = container.codespaceWorkspaceManager.bootstrapWorkspaceTemplates(forceUpdate = forceUpdateTemplates)
            res.fold(
                onSuccess = { repo ->
                    container.preferencesStore.setWorkspaceRepoState(repo.fullName, bootstrapped = true)
                    _workspaceActionMessage.value = "Private workspace ${repo.fullName} bootstrapped with autonomous runner & Actions fallback."
                },
                onFailure = { err ->
                    _workspaceActionMessage.value = err.localizedMessage ?: "Failed to initialize private aio-workspace repo."
                }
            )
            _remoteComputeState.value = _remoteComputeState.value.copy(isBusy = false)
            refreshRemoteComputeState()
        }
    }

    fun createWorkspaceCodespace() {
        viewModelScope.launch {
            if (!container.networkMonitor.refresh().isOnline) {
                _workspaceActionMessage.value = "Offline — connect to internet to launch a Codespace."
                return@launch
            }
            _remoteComputeState.value = _remoteComputeState.value.copy(isBusy = true)
            val res = runCatching {
                val repo = container.codespaceWorkspaceManager.bootstrapWorkspaceTemplates(forceUpdate = false).getOrThrow()
                container.preferencesStore.setWorkspaceRepoState(repo.fullName, bootstrapped = true)
                container.codespaceWorkspaceManager.createOrGetWorkspaceCodespace(repo).getOrThrow()
            }
            _workspaceActionMessage.value = res.fold(
                onSuccess = { cs -> "Workspace Codespace ready: ${cs.displayName} (${cs.state})" },
                onFailure = { it.localizedMessage ?: "Could not create workspace Codespace." }
            )
            _remoteComputeState.value = _remoteComputeState.value.copy(isBusy = false)
            refreshRemoteComputeState()
        }
    }

    fun syncKeysToGitHubSecrets(
        selectedProviders: Set<SecretProviderKey> = SecretProviderKey.entries.toSet()
    ) {
        viewModelScope.launch {
            if (!container.networkMonitor.refresh().isOnline) {
                _workspaceActionMessage.value = "Offline — connect to internet to encrypt and sync secrets."
                return@launch
            }
            _remoteComputeState.value = _remoteComputeState.value.copy(isBusy = true)
            val res = container.codespaceWorkspaceManager.syncKeysToGitHubSecrets(selectedProviders)
            res.fold(
                onSuccess = { report ->
                    val mergedNames = (report.codespaceSynced + report.actionsSynced).distinct()
                    container.preferencesStore.setWorkspaceRepoState(report.repoFullName, bootstrapped = true)
                    container.preferencesStore.setSyncedSecretNames(mergedNames, System.currentTimeMillis())
                    val detail = buildString {
                        append("Encrypted & synced ${mergedNames.size} key(s) to ${report.repoFullName}")
                        if (report.codespaceSynced.isNotEmpty()) append(" · Codespaces: ${report.codespaceSynced.size}")
                        if (report.actionsSynced.isNotEmpty()) append(" · Actions: ${report.actionsSynced.size}")
                        if (report.skippedReason.isNotBlank()) append(" (${report.skippedReason})")
                    }
                    _workspaceActionMessage.value = detail
                },
                onFailure = { err ->
                    _workspaceActionMessage.value = err.localizedMessage ?: "Failed to sync encrypted secrets."
                }
            )
            _remoteComputeState.value = _remoteComputeState.value.copy(isBusy = false)
        }
    }

    fun refreshOffloadTasksNow() {
        viewModelScope.launch {
            if (!container.networkMonitor.refresh().isOnline) return@launch
            container.offloadTaskCoordinator.syncAllActiveOnce()
        }
    }

    private var activeCloudSyncJob: kotlinx.coroutines.Job? = null

    fun triggerCloudSync(silent: Boolean = false) {
        if (activeCloudSyncJob?.isActive == true) return
        activeCloudSyncJob = viewModelScope.launch {
            if (!container.networkMonitor.refresh().isOnline) {
                if (!silent) {
                    _syncStatus.value = SyncStatusUi.Error("Offline — changes stay queued locally until internet returns.")
                }
                return@launch
            }
            if (!silent) {
                _syncStatus.value = SyncStatusUi.Syncing
            }
            val res = container.firestoreSyncRepository.syncAll()
            res.fold(
                onSuccess = { _syncStatus.value = SyncStatusUi.Success(it) },
                onFailure = { err ->
                    if (!silent || _syncStatus.value is SyncStatusUi.Syncing) {
                        _syncStatus.value = SyncStatusUi.Error(err.localizedMessage ?: "Cloud sync failed")
                    }
                }
            )
        }
    }

    private fun observeConstitutionForWorkspace() {
        viewModelScope.launch {
            preferences
                .map { it.activeWorkspaceId.ifBlank { "ws_aio_dev" } }
                .distinctUntilChanged()
                .collect { projectId ->
                    _activeConstitutionText.value = container.projectMemoryBank
                        .loadConstitutionExcerpt(projectId, maxChars = 4_000)
                }
        }
    }

    fun refreshProjectMemorySnapshot() {
        viewModelScope.launch {
            val projectId = preferences.value.activeWorkspaceId.ifBlank { "ws_aio_dev" }
            _activeConstitutionText.value = container.projectMemoryBank
                .loadConstitutionExcerpt(projectId, maxChars = 4_000)
        }
    }

    fun saveProjectConstitution(markdownText: String) {
        viewModelScope.launch {
            val projectId = preferences.value.activeWorkspaceId.ifBlank { "ws_aio_dev" }
            _activeConstitutionText.value = container.projectMemoryBank
                .saveConstitution(projectId, markdownText)
            _workspaceActionMessage.value = "Saved AIO.md rules for workspace $projectId."
        }
    }

    fun resetProjectConstitution() {
        viewModelScope.launch {
            val projectId = preferences.value.activeWorkspaceId.ifBlank { "ws_aio_dev" }
            _activeConstitutionText.value = container.projectMemoryBank.resetConstitution(projectId)
            _workspaceActionMessage.value = "Restored default AIO.md constitution."
        }
    }

    fun deleteProjectMemoryEntry(entry: ProjectMemoryEntity) {
        viewModelScope.launch {
            val projectId = entry.projectId.ifBlank {
                preferences.value.activeWorkspaceId.ifBlank { "ws_aio_dev" }
            }
            container.projectMemoryBank.deleteMemoryEntry(projectId, entry.id, entry.title)
        }
    }

    fun consolidateProjectMemoryNow() {
        viewModelScope.launch {
            val projectId = preferences.value.activeWorkspaceId.ifBlank { "ws_aio_dev" }
            runCatching {
                com.example.engine.DreamingConsolidationWorker.consolidateNow(
                    projectId = projectId,
                    conversationId = "",
                    container = container
                )
            }.onSuccess {
                _workspaceActionMessage.value = "Consolidated project memories & MEMORY.md index."
            }.onFailure { err ->
                _workspaceActionMessage.value = err.localizedMessage ?: "Memory consolidation failed."
            }
        }
    }

    fun clearActiveProjectMemory() {
        viewModelScope.launch {
            val projectId = preferences.value.activeWorkspaceId.ifBlank { "ws_aio_dev" }
            container.projectMemoryBank.clearProjectMemory(projectId)
            _activeConstitutionText.value = container.projectMemoryBank
                .loadConstitutionExcerpt(projectId, maxChars = 4_000)
            _workspaceActionMessage.value = "Reset project memory, file cache, and patch journal for $projectId."
        }
    }

    fun setDefaultStorageBackend(
        backend: com.example.data.local.ProjectStorageBackend,
        markChosen: Boolean = true
    ) {
        viewModelScope.launch {
            container.preferencesStore.setDefaultStorageBackend(backend, markChosen)
            _workspaceActionMessage.value = "Default project storage set to ${backend.label}."
        }
    }

    fun setProjectAndDefaultStorageBackend(
        projectId: String,
        backend: com.example.data.local.ProjectStorageBackend
    ) {
        viewModelScope.launch {
            container.preferencesStore.setDefaultStorageBackend(backend, markChosen = true)
            if (projectId.isNotBlank()) {
                val manifest = runCatching { container.aioSandboxVfs.ensureProjectWorkspace(projectId) }.getOrNull()
                if (manifest != null) {
                    val remoteRef = when (backend) {
                        com.example.data.local.ProjectStorageBackend.DUSK_LOCAL -> "dusk://${manifest.slug}"
                        com.example.data.local.ProjectStorageBackend.GOOGLE_DRIVE -> manifest.remoteRef.takeIf { it.startsWith("drive:") }.orEmpty()
                        com.example.data.local.ProjectStorageBackend.GITHUB -> manifest.remoteRef.takeIf { !it.startsWith("dusk://") && !it.startsWith("drive:") }.orEmpty()
                    }
                    runCatching {
                        container.aioSandboxVfs.setStorageTarget(projectId, backend.id, remoteRef)
                    }
                }
            }
            _workspaceActionMessage.value = "Project storage switched to ${backend.shortLabel}."
            refreshDuskWorkspace(projectId.ifBlank { null })
        }
    }

    fun refreshDuskQuota() {
        viewModelScope.launch {
            _duskQuotaStatus.value = container.aioSandboxVfs.computeQuotaStatus(pruneIfNeeded = false)
        }
    }

    fun refreshDuskWorkspace(projectIdOverride: String? = null) {
        viewModelScope.launch {
            val pid = projectIdOverride?.trim()?.ifBlank { null }
                ?: preferences.value.activeWorkspaceId.ifBlank { "ws_aio_dev" }
            _duskQuotaStatus.value = container.aioSandboxVfs.computeQuotaStatus(pruneIfNeeded = false)
            _duskProjects.value = container.aioSandboxVfs.listAllProjectManifests()
            _activeDuskFiles.value = container.aioSandboxVfs.listProjectFiles(pid)
            _duskTerminalCwd.value = container.aioLocalShellEngine.getProjectCwdDisplay(pid)
            runCatching { container.planRoadmapManager.loadOrRehydrate(pid) }
        }
    }

    fun executeDuskShellCommand(
        rawCommand: String,
        projectIdOverride: String? = null
    ) {
        val clean = rawCommand.trim()
        if (clean.isBlank()) return
        if (clean.equals("clear", ignoreCase = true) || clean.equals("cls", ignoreCase = true) || clean.equals("Clear-Host", ignoreCase = true)) {
            clearDuskTerminal()
            return
        }
        viewModelScope.launch {
            val pid = projectIdOverride?.trim()?.ifBlank { null }
                ?: preferences.value.activeWorkspaceId.ifBlank { "ws_aio_dev" }
            val result = container.aioLocalShellEngine.execute(pid, clean)
            _duskTerminalCwd.value = result.currentCwd
            _duskTerminalHistory.value = (_duskTerminalHistory.value + DuskTerminalLine(
                command = clean,
                output = result.output,
                exitCode = result.exitCode,
                cwd = result.currentCwd
            )).takeLast(60)
            _duskQuotaStatus.value = container.aioSandboxVfs.computeQuotaStatus(pruneIfNeeded = false)
            _activeDuskFiles.value = container.aioSandboxVfs.listProjectFiles(pid)
            _duskProjects.value = container.aioSandboxVfs.listAllProjectManifests()
        }
    }

    fun clearDuskTerminal() {
        _duskTerminalHistory.value = emptyList()
    }

    suspend fun exportDuskProjectAiop(projectId: String): Pair<String, ByteArray>? {
        return withContext(Dispatchers.IO) {
            runCatching {
                val manifest = container.aioSandboxVfs.readManifest(projectId)
                val slug = manifest?.slug ?: projectId.take(18)
                val bytes = container.aioSandboxVfs.exportProjectAiop(projectId)
                "$slug.aiop" to bytes
            }.getOrNull()
        }
    }

    suspend fun exportDuskProjectZip(projectId: String): Pair<String, ByteArray>? {
        return withContext(Dispatchers.IO) {
            runCatching {
                val manifest = container.aioSandboxVfs.readManifest(projectId)
                val slug = manifest?.slug ?: projectId.take(18)
                val bytes = container.aioSandboxVfs.exportProjectZip(projectId)
                "$slug.zip" to bytes
            }.getOrNull()
        }
    }

    suspend fun resolveDuskBundledHtml(projectId: String, title: String): String? {
        return withContext(Dispatchers.IO) {
            runCatching {
                val manifest = container.aioSandboxVfs.readManifest(projectId)
                val files = container.aioSandboxVfs.readTextFilesForCompile(projectId)
                if (files.isEmpty()) return@runCatching null
                val hasWebEntry = files.keys.any {
                    it.endsWith(".html", true) || it.endsWith(".htm", true) ||
                        it.endsWith(".js", true) || it.endsWith(".mjs", true) || it.endsWith(".ts", true)
                }
                if (!hasWebEntry) return@runCatching null
                val specs = files.entries
                    .filter { (k, _) ->
                        val l = k.lowercase()
                        l.endsWith(".html") || l.endsWith(".htm") || l.endsWith(".css") ||
                            l.endsWith(".js") || l.endsWith(".mjs") || l.endsWith(".ts") || l.endsWith(".json")
                    }
                    .map { (k, v) ->
                        com.example.engine.ProjectFileSpec(
                            path = k.replace('\\', '/'),
                            language = com.example.engine.ProjectAssetPackager.inferLanguage(k),
                            content = v
                        )
                    }
                val bundled = com.example.engine.ProjectAssetPackager.bundleSpecs(
                    specs = specs,
                    projectTitle = title.ifBlank { manifest?.title.orEmpty().ifBlank { "AIO App" } },
                    preferredEntryPath = manifest?.entryPath?.takeIf { it.isNotBlank() }
                )
                bundled.project.htmlContent.takeIf { it.isNotBlank() }
            }.getOrNull()
        }
    }

    fun runDuskProjectCheck(projectId: String) {
        viewModelScope.launch {
            val pid = projectId.trim().ifBlank { preferences.value.activeWorkspaceId.ifBlank { "ws_aio_dev" } }
            val files = container.aioSandboxVfs.readTextFilesForCompile(pid)
            container.duskBackgroundBuildManager.enqueueBuildAndCheck(
                projectId = pid,
                files = files,
                isExplicitUserRetry = true
            ) { report ->
                _workspaceActionMessage.value = if (report.passed) {
                    "Project checks passed (${report.projectKind}, hash ${report.contentHash.take(8)})."
                } else {
                    val errs = report.findings.count { it.severity == com.example.engine.FindingSeverity.ERROR }
                    "Project check found $errs error(s). Tap a finding to open the file."
                }
            }
        }
    }

    fun scaffoldDuskTemplate(
        title: String,
        templateType: String,
        projectIdOverride: String? = null
    ) {
        viewModelScope.launch {
            val pid = projectIdOverride?.trim()?.ifBlank { null }
                ?: "proj_${UUID.randomUUID().toString().take(8)}"
            val backend = preferences.value.defaultStorageBackend.id
            val files = container.aioSandboxVfs.scaffoldCleanProject(
                projectId = pid,
                title = title,
                templateType = templateType,
                storageBackend = backend
            )
            files.forEach { rel ->
                val content = container.aioSandboxVfs.readFileContent(pid, rel)
                if (content != null) {
                    container.projectFileCacheRepository.cacheFile(pid, rel, content, markRead = true)
                }
            }
            _workspaceActionMessage.value = "Scaffolded $title (${files.size} modular files) in Dusk Virtual OS."
            refreshDuskWorkspace(pid)
        }
    }

    suspend fun readDuskFileText(projectId: String, relativePath: String): String? {
        return container.aioSandboxVfs.readFileContent(projectId, relativePath)
            ?: container.projectFileCacheRepository.getCached(projectId, relativePath)?.content
    }

    fun saveDuskFileText(
        projectId: String,
        relativePath: String,
        content: String,
        reason: String = "Edited in Dusk File Inspector"
    ) {
        viewModelScope.launch {
            val outcome = container.aioPatchEngine.writeFile(
                projectId = projectId,
                filePath = relativePath,
                newContent = content,
                rewriteReason = reason
            )
            _workspaceActionMessage.value = outcome.message
            refreshDuskWorkspace(projectId)
        }
    }

    fun syncProjectToCloud(
        projectId: String,
        backend: com.example.data.local.ProjectStorageBackend,
        targetRepo: String = ""
    ) {
        viewModelScope.launch {
            val manifest = container.aioSandboxVfs.ensureProjectWorkspace(projectId)
            val files = container.aioSandboxVfs.collectSyncableFiles(projectId)
            if (files.isEmpty()) {
                _workspaceActionMessage.value = "No files found in ${manifest.title} to sync."
                return@launch
            }
            when (backend) {
                com.example.data.local.ProjectStorageBackend.DUSK_LOCAL -> {
                    container.aioSandboxVfs.setStorageTarget(projectId, "dusk_local", "dusk://${manifest.slug}")
                    _workspaceActionMessage.value = "Saved ${manifest.title} locally inside Dusk 4 GB container."
                    refreshDuskWorkspace(projectId)
                }
                com.example.data.local.ProjectStorageBackend.GOOGLE_DRIVE -> {
                    if (!container.networkMonitor.refresh().isOnline) {
                        _workspaceActionMessage.value = "Offline — connect to internet to sync with Google Drive."
                        return@launch
                    }
                    val user = com.example.core.security.safeCurrentFirebaseUser(container.appContext)
                    if (user == null) {
                        _workspaceActionMessage.value = "Sign in with Google first to sync to Google Drive."
                        return@launch
                    }
                    when (
                        val auth = com.example.core.security.authorizeWorkspaceScopes(
                            context = container.appContext,
                            scopes = listOf(com.example.core.security.GoogleWorkspaceScopes.DRIVE_FILE),
                            accountEmail = user.email
                        )
                    ) {
                        is com.example.core.security.WorkspaceAuthOutcome.NeedsConsent -> {
                            _pendingWorkspaceConsent.value = auth.intentSender
                        }
                        is com.example.core.security.WorkspaceAuthOutcome.Unavailable -> {
                            _workspaceActionMessage.value = auth.reason
                        }
                        is com.example.core.security.WorkspaceAuthOutcome.Authorized -> {
                            _workspaceActionMessage.value = "Syncing ${manifest.title} to Google Drive..."
                            com.example.core.security.GoogleWorkspaceClient.syncDuskProjectToDrive(
                                accessToken = auth.accessToken,
                                httpClient = container.httpClient,
                                projectTitle = manifest.title,
                                files = files
                            ).fold(
                                onSuccess = { report ->
                                    container.aioSandboxVfs.setStorageTarget(projectId, "google_drive", "drive:${report.projectFolderId}")
                                    _workspaceActionMessage.value = "Google Drive synced: +${report.uploadedCount} new, ${report.updatedCount} updated, ${report.skippedUnchangedCount} unchanged."
                                    refreshDuskWorkspace(projectId)
                                },
                                onFailure = { err ->
                                    _workspaceActionMessage.value = err.localizedMessage ?: "Google Drive sync failed."
                                }
                            )
                        }
                    }
                }
                com.example.data.local.ProjectStorageBackend.GITHUB -> {
                    if (!container.networkMonitor.refresh().isOnline) {
                        _workspaceActionMessage.value = "Offline — connect to internet to push to GitHub."
                        return@launch
                    }
                    val prefs = container.preferencesStore.preferences.first()
                    val repo = targetRepo.trim()
                        .ifBlank { manifest.remoteRef.takeIf { it.contains('/') && !it.startsWith("drive:") }.orEmpty() }
                        .ifBlank { prefs.workspaceRepoFullName }
                        .ifBlank { container.codespaceWorkspaceManager.ensurePrivateWorkspaceRepo().getOrNull()?.fullName.orEmpty() }
                    if (repo.isBlank()) {
                        _workspaceActionMessage.value = "Connect GitHub token in Settings to sync to GitHub."
                        return@launch
                    }
                    _workspaceActionMessage.value = "Syncing ${files.size} files to $repo..."
                    val payload = if (repo == prefs.workspaceRepoFullName || repo.endsWith("/${com.example.engine.WorkspaceTemplates.WORKSPACE_REPO_NAME}")) {
                        files.mapKeys { (k, _) -> "projects/${manifest.slug}/$k" }
                    } else {
                        files
                    }
                    container.codespaceWorkspaceManager.syncProjectTreeToGitHub(
                        ownerSlashRepo = repo,
                        files = payload,
                        commitMessage = "dusk-sync: ${manifest.title}"
                    ).fold(
                        onSuccess = { msg ->
                            container.aioSandboxVfs.setStorageTarget(projectId, "github", repo)
                            _workspaceActionMessage.value = msg
                            refreshDuskWorkspace(projectId)
                        },
                        onFailure = { err ->
                            _workspaceActionMessage.value = err.localizedMessage ?: "GitHub sync failed."
                        }
                    )
                }
            }
        }
    }

    fun triggerDuskAndroidApkBuild(projectId: String, targetRepo: String = "") {
        viewModelScope.launch {
            if (!container.networkMonitor.refresh().isOnline) {
                _workspaceActionMessage.value = "Offline — connect to internet to dispatch GitHub Actions APK build."
                return@launch
            }
            val prefs = container.preferencesStore.preferences.first()
            val manifest = container.aioSandboxVfs.ensureProjectWorkspace(projectId)
            val repo = targetRepo.trim()
                .ifBlank { manifest.remoteRef.takeIf { it.contains('/') && !it.startsWith("drive:") }.orEmpty() }
                .ifBlank { prefs.workspaceRepoFullName }
                .ifBlank { container.codespaceWorkspaceManager.ensurePrivateWorkspaceRepo().getOrNull()?.fullName.orEmpty() }
            if (repo.isBlank()) {
                _workspaceActionMessage.value = "Connect GitHub in Settings to build APKs on GitHub Actions."
                return@launch
            }
            val compileFiles = container.aioSandboxVfs.readTextFilesForCompile(projectId)
            val preflight = com.example.engine.DuskProjectCompiler.compileAndCheck(
                projectId = projectId,
                files = compileFiles,
                isExplicitUserRetry = true
            )
            if (!preflight.passed) {
                val errs = preflight.findings.count { it.severity == com.example.engine.FindingSeverity.ERROR }
                val first = preflight.findings.firstOrNull { it.severity == com.example.engine.FindingSeverity.ERROR }
                _workspaceActionMessage.value = "Fix $errs check error(s) before APK build${if (first != null) " (${first.file}:${first.line})" else ""}."
                return@launch
            }
            val files = container.aioSandboxVfs.collectSyncableFiles(projectId).toMutableMap()
            if (!files.containsKey(".github/workflows/aio-android-build.yml")) {
                val wf = com.example.engine.WorkspaceTemplates.ANDROID_BUILD_WORKFLOW_YML
                container.aioSandboxVfs.writeDocFile(projectId, ".github/workflows/aio-android-build.yml", wf)
                files[".github/workflows/aio-android-build.yml"] = wf.toByteArray(Charsets.UTF_8)
            }
            _workspaceActionMessage.value = "Pushing ${manifest.title} & starting GitHub Actions APK build..."
            val syncRes = container.codespaceWorkspaceManager.syncProjectTreeToGitHub(
                ownerSlashRepo = repo,
                files = files,
                commitMessage = "dusk-apk-ci: ${manifest.title}"
            )
            if (syncRes.isFailure) {
                _workspaceActionMessage.value = syncRes.exceptionOrNull()?.localizedMessage ?: "Push failed."
                return@launch
            }
            container.aioSandboxVfs.setStorageTarget(projectId, "github", repo)
            val wfRes = container.codespaceWorkspaceManager.triggerWorkflow(repo, "aio-android-build.yml")
            _duskWorkflowRuns.value = container.codespaceWorkspaceManager.listWorkflowRunsAndArtifacts(repo, 5).getOrDefault(emptyList())
            _workspaceActionMessage.value = wfRes.fold(
                onSuccess = { "$it · Check Actions for downloadable APK artifact." },
                onFailure = { it.localizedMessage ?: "Workflow dispatch failed." }
            )
        }
    }

    fun refreshDuskWorkflowRuns(repoOverride: String = "") {
        viewModelScope.launch {
            val repo = repoOverride.trim().ifBlank { preferences.value.workspaceRepoFullName }
            if (repo.isBlank() || !container.networkMonitor.refresh().isOnline) return@launch
            _duskWorkflowRuns.value = container.codespaceWorkspaceManager.listWorkflowRunsAndArtifacts(repo, 5).getOrDefault(emptyList())
        }
    }

    companion object {
        @Suppress("UNCHECKED_CAST")
        fun parseWorkspaceBundle(rawJson: String): Result<List<WorkspaceEntity>> {
            val trimmed = rawJson.trim()
            if (trimmed.isBlank()) {
                return Result.failure(IllegalArgumentException("Paste a non-empty workspace JSON bundle."))
            }
            return try {
                val parsedRoot = kotlinx.serialization.json.Json.parseToJsonElement(trimmed)
                val rawObjects: List<kotlinx.serialization.json.JsonObject> = when (parsedRoot) {
                    is kotlinx.serialization.json.JsonArray ->
                        parsedRoot.mapNotNull { it as? kotlinx.serialization.json.JsonObject }
                    is kotlinx.serialization.json.JsonObject -> {
                        val wsArray = parsedRoot["workspaces"] as? kotlinx.serialization.json.JsonArray
                        if (wsArray != null) {
                            wsArray.mapNotNull { it as? kotlinx.serialization.json.JsonObject }
                        } else {
                            listOf(parsedRoot)
                        }
                    }
                    else -> emptyList()
                }
                fun kotlinx.serialization.json.JsonObject.str(key: String): String {
                    val prim = this[key] as? kotlinx.serialization.json.JsonPrimitive ?: return ""
                    return if (prim is kotlinx.serialization.json.JsonNull) "" else prim.content.trim()
                }
                val parsed = rawObjects.mapNotNull { w ->
                    val name = w.str("name")
                    if (name.isBlank()) return@mapNotNull null
                    val target = w.str("projectTarget").ifBlank { w.str("godotProjectName") }
                    WorkspaceEntity(
                        id = w.str("id").ifBlank { "ws_${UUID.randomUUID().toString().take(8)}" },
                        name = name,
                        description = w.str("description"),
                        systemInstructions = w.str("systemInstructions"),
                        projectTarget = target,
                        remoteEndpoint = w.str("remoteEndpoint")
                    )
                }
                if (parsed.isEmpty()) {
                    Result.failure(IllegalArgumentException("No valid workspaces with a \"name\" field were found in the JSON."))
                } else {
                    Result.success(parsed)
                }
            } catch (e: Exception) {
                Result.failure(IllegalArgumentException("Invalid workspace JSON: ${e.localizedMessage ?: "syntax error"}"))
            }
        }

        fun provideFactory(container: AioContainer): ViewModelProvider.Factory = viewModelFactory {
            initializer { MainWorkspaceViewModel(container) }
        }
    }
}
