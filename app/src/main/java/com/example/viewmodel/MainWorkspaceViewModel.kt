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
                    val geminiModels = container.geminiAdapter.discoverModels(forceRefresh = true).getOrElse { emptyList() }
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
                        return@withContext "$fullName · ★$stars · $issues open issues · pushed ${pushed.ifBlank { "n/a" }} ($timeLabel)"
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
        @Suppress("UNCHECKED_CAST")
        fun parseWorkspaceBundle(rawJson: String): Result<List<WorkspaceEntity>> {
            val trimmed = rawJson.trim()
            if (trimmed.isBlank()) {
                return Result.failure(IllegalArgumentException("Paste a non-empty workspace JSON bundle."))
            }
            return try {
                val moshi = com.squareup.moshi.Moshi.Builder().build()
                val root = moshi.adapter(Any::class.java).fromJson(trimmed)
                    ?: return Result.failure(IllegalArgumentException("Empty workspace JSON."))
                val rawItems: List<Map<*, *>> = when (root) {
                    is List<*> -> root.filterIsInstance<Map<*, *>>()
                    is Map<*, *> -> {
                        val wsList = root["workspaces"] as? List<*>
                        wsList?.filterIsInstance<Map<*, *>>() ?: listOf(root)
                    }
                    else -> emptyList()
                }
                val parsed = rawItems.mapNotNull { w ->
                    val name = (w["name"] as? String)?.trim().orEmpty()
                    if (name.isBlank()) return@mapNotNull null
                    val target = (w["projectTarget"] as? String)?.trim().orEmpty().ifBlank {
                        (w["godotProjectName"] as? String)?.trim().orEmpty()
                    }
                    WorkspaceEntity(
                        id = (w["id"] as? String)?.trim().orEmpty().ifBlank { "ws_${UUID.randomUUID().toString().take(8)}" },
                        name = name,
                        description = (w["description"] as? String)?.trim().orEmpty(),
                        systemInstructions = (w["systemInstructions"] as? String)?.trim().orEmpty(),
                        projectTarget = target,
                        remoteEndpoint = (w["remoteEndpoint"] as? String)?.trim().orEmpty()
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
