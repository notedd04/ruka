package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.core.ProcessIdentity
import com.example.engine.AtomicDiskWriter
import com.example.ui.theme.IconCostume
import com.example.ui.theme.ThemePreference
import com.example.ui.theme.ThemeProfile
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import org.json.JSONObject
import java.io.File

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "aio_mobile_prefs")

object AioDefaults {
    const val DEFAULT_WORKSPACE_ID = "ws_aio_dev"
    const val DEFAULT_PROJECT_ID = "ws_aio_dev"
}

enum class VoiceNaturalnessMode(val label: String, val description: String) {
    AUTO_NEURAL_DEVICE(
        label = "Device Neural",
        description = "Instant offline phone voice with custom speed and pitch tuning."
    ),
    GEMINI_NATURAL(
        label = "Gemini Natural",
        description = "AIO's expressive human voice via Gemini Flash TTS (uses your connected Gemini API key; falls back offline if unreachable)."
    ),
    OPENAI_TTS(
        label = "OpenAI Cloud TTS",
        description = "Studio OpenAI TTS-1 voice using your configured OpenAI API key."
    )
}

enum class VoiceInputEngine(val label: String, val description: String) {
    AUTO_LIVE_SPEECH(
        label = "Auto Live Speech",
        description = "Instant live captions via Android Speech with automatic continuous cloud VAD fallback."
    ),
    CONTINUOUS_CLOUD_VAD(
        label = "Cloud VAD Mic",
        description = "Zero-chime continuous AudioRecord sent to Gemini/Whisper when you pause."
    ),
    MANUAL_TAP(
        label = "Tap to Speak",
        description = "Tap the center orb to start and finish each spoken turn."
    )
}

enum class AioTier(
    val label: String,
    val shortLabel: String,
    val tagline: String,
    val description: String
) {
    HIGH(
        label = "AIO High",
        shortLabel = "High",
        tagline = "Deep reasoning & complex builds",
        description = "Maximum accuracy for architecture, coding, 3D apps, and multi-step analysis."
    ),
    MEDIUM(
        label = "AIO Medium",
        shortLabel = "Medium",
        tagline = "Balanced daily intelligence",
        description = "Fast, capable everyday assistant for writing, research, and quick creations."
    ),
    LOW(
        label = "AIO Low",
        shortLabel = "Low",
        tagline = "Instant lightweight replies",
        description = "Lowest latency for rapid Q&A, summaries, and lightweight tasks."
    )
}

enum class ProjectStorageBackend(
    val id: String,
    val label: String,
    val shortLabel: String,
    val description: String
) {
    GITHUB(
        id = "github",
        label = "GitHub (Recommended)",
        shortLabel = "GitHub",
        description = "Versioned multi-file repos synced via GitHub REST API with free GitHub Actions Android APK builds."
    ),
    GOOGLE_DRIVE(
        id = "google_drive",
        label = "Google Drive",
        shortLabel = "Drive",
        description = "Structured project folders synced incrementally into your Google Drive workspace."
    ),
    DUSK_LOCAL(
        id = "dusk_local",
        label = "Local Workspace",
        shortLabel = "Local",
        description = "Private on-device workspace saved on your phone with instant export and sharing."
    );

    companion object {
        fun fromId(raw: String?): ProjectStorageBackend {
            val clean = raw?.trim()?.lowercase().orEmpty()
            return entries.firstOrNull { it.id == clean || it.name.equals(clean, true) } ?: DUSK_LOCAL
        }
    }
}

enum class GeminiConnectionMode(val id: String, val label: String, val subtitle: String) {
    GEMINI_API(
        id = "gemini_api",
        label = "Gemini API key",
        subtitle = "Use your own Google AI Studio key"
    ),
    GOOGLE_ACCOUNT(
        id = "google_account",
        label = "Firebase AI (Default)",
        subtitle = "Built-in Gemini with automatic failover — no key needed"
    ),
    WEB_SESSION(
        id = "web_session",
        label = "Web session (Advanced)",
        subtitle = "Optional signed-in Gemini web session"
    );

    companion object {
        fun fromId(raw: String?): GeminiConnectionMode {
            val clean = raw?.trim()?.lowercase().orEmpty()
            return entries.firstOrNull { it.id == clean || it.name.equals(clean, true) } ?: GOOGLE_ACCOUNT
        }
    }
}

enum class WebSessionLimitPolicy(val id: String, val label: String, val description: String) {
    ASK_ME(
        id = "ask_me",
        label = "Ask me",
        description = "Default. Shows reset time and offers one-tap switch or wait."
    ),
    AUTO_SWITCH(
        id = "auto_switch",
        label = "Auto-switch to next healthy account",
        description = "Moves to the next healthy saved account when limited. Switching accounts around limits may breach Google's terms of service."
    ),
    WAIT_FOR_RESET(
        id = "wait_for_reset",
        label = "Wait for reset",
        description = "Pauses cleanly until this account's reset time."
    );

    companion object {
        fun fromId(raw: String?): WebSessionLimitPolicy {
            val clean = raw?.trim()?.lowercase().orEmpty()
            return entries.firstOrNull { it.id == clean || it.name.equals(clean, true) } ?: ASK_ME
        }
    }
}

data class AppPreferences(
    val themePreference: ThemePreference = ThemePreference.SYSTEM,
    val themeProfile: ThemeProfile = ThemeProfile.STONE_INDIGO,
    val iconCostume: IconCostume = IconCostume.NEUMORPHIC_GLASS,
    val dynamicColor: Boolean = false,
    val useGoogleAvatarAccent: Boolean = false,
    val avatarAccentPrimaryArgb: Long = 0L,
    val avatarAccentSecondaryArgb: Long = 0L,
    val cachedGoogleUid: String = "",
    val cachedGoogleName: String = "",
    val cachedGoogleEmail: String = "",
    val cachedGoogleAvatarPath: String = "",
    val githubCodespacesUser: String = "",
    val hasSeenSignInPrompt: Boolean = false,
    val developerMode: Boolean = false,
    val autoApproveActions: Boolean = false,
    val aioTier: AioTier = AioTier.HIGH,
    val requirePaidApproval: Boolean = true,
    val activeWorkspaceId: String = "ws_aio_dev",
    val remoteCompanionUrl: String = "",
    val voiceNaturalnessMode: VoiceNaturalnessMode = VoiceNaturalnessMode.AUTO_NEURAL_DEVICE,
    val geminiVoiceName: String = "Aoede",
    val voiceInputEngine: VoiceInputEngine = VoiceInputEngine.AUTO_LIVE_SPEECH,
    val voiceSpeechRate: Float = 1.0f,
    val voicePitch: Float = 1.0f,
    val systemOverlayEnabled: Boolean = false,
    val extendedVisuals: Boolean = true,
    val selectedModelId: String = "gemini-4-hydrogen",
    val selectedProviderId: String = "gemini",
    val unstarredRetentionDays: Int = 14,
    val customWallpaperPrimaryArgb: Long = 0L,
    val customWallpaperSecondaryArgb: Long = 0L,
    val workspaceRepoFullName: String = "",
    val workspaceBootstrapped: Boolean = false,
    val syncedSecretNamesCsv: String = "",
    val lastSecretSyncMillis: Long = 0L,
    val showUnstarredDrafts: Boolean = false,
    val defaultStorageBackend: ProjectStorageBackend = ProjectStorageBackend.DUSK_LOCAL,
    val hasChosenProjectStorageBackend: Boolean = false,
    val geminiConnectionMode: GeminiConnectionMode = GeminiConnectionMode.GOOGLE_ACCOUNT,
    val webSessionLimitPolicy: WebSessionLimitPolicy = WebSessionLimitPolicy.ASK_ME,
    val mediaCacheLimitMb: Int = 64,
    val activeWebAccountId: String = "",
    val reducedMotionEnabled: Boolean = false,
    val leftHandedTrayEnabled: Boolean = false,
    val developerFrameLoggerEnabled: Boolean = false,
    val allowPollinationsImageFallback: Boolean = false
)

class UserPreferencesStore(context: Context) {
    private val appContext = context.applicationContext
    private val isWorkerProcess = ProcessIdentity.isWorkerProcess(appContext)
    private val snapshotFile = File(appContext.filesDir, "aio_prefs_snapshot.json")
    private val workerPatchFile = File(appContext.filesDir, "aio_worker_prefs_patch.json")
    private val store: DataStore<Preferences>? = if (isWorkerProcess) null else appContext.dataStore

    val preferences: Flow<AppPreferences> = if (store != null) {
        store.data.map { prefs ->
            val mapped = applyPendingWorkerPatch(mapPreferences(prefs))
            writeSnapshot(mapped)
            mapped
        }
    } else {
        flow {
            var lastModified = -1L
            while (true) {
                val curMod = (if (snapshotFile.exists()) snapshotFile.lastModified() else 0L) +
                    (if (workerPatchFile.exists()) workerPatchFile.lastModified() else 0L)
                if (curMod != lastModified) {
                    lastModified = curMod
                    emit(applyPendingWorkerPatch(readSnapshot()))
                }
                delay(750L)
            }
        }
    }

    private fun applyPendingWorkerPatch(base: AppPreferences): AppPreferences {
        if (!workerPatchFile.exists()) return base
        val patchedId = runCatching {
            val obj = JSONObject(workerPatchFile.readText(Charsets.UTF_8))
            if (obj.has("activeWebAccountId")) obj.optString("activeWebAccountId", "") else null
        }.getOrNull() ?: return base
        return base.copy(activeWebAccountId = patchedId)
    }

    suspend fun syncPendingWorkerUpdates() {
        val activeStore = store ?: return
        if (!workerPatchFile.exists()) return
        val patchedId = runCatching {
            val obj = JSONObject(workerPatchFile.readText(Charsets.UTF_8))
            if (obj.has("activeWebAccountId")) obj.optString("activeWebAccountId", "") else null
        }.getOrNull() ?: return
        val updated = activeStore.edit { it[KEY_ACTIVE_WEB_ACCOUNT_ID] = patchedId }
        runCatching { workerPatchFile.delete() }
        writeSnapshot(mapPreferences(updated))
    }

    suspend fun resetAllForAccountDeletion() {
        runCatching { workerPatchFile.delete() }
        val activeStore = store
        if (activeStore != null) {
            val cleared = activeStore.edit { it.clear() }
            writeSnapshot(mapPreferences(cleared))
        } else {
            runCatching { snapshotFile.delete() }
        }
    }

    private fun mapPreferences(prefs: Preferences): AppPreferences {
        val themeStr = prefs[KEY_THEME] ?: ThemePreference.SYSTEM.name
        val theme = ThemePreference.entries.firstOrNull { it.name == themeStr } ?: ThemePreference.SYSTEM

        val tierStr = prefs[KEY_AIO_TIER] ?: AioTier.HIGH.name
        val aioTier = AioTier.entries.firstOrNull { it.name == tierStr } ?: AioTier.HIGH

        val profileStr = prefs[KEY_THEME_PROFILE] ?: ThemeProfile.STONE_INDIGO.name
        val themeProfile = ThemeProfile.entries.firstOrNull { it.name == profileStr }
            ?: ThemeProfile.STONE_INDIGO

        val costumeStr = prefs[KEY_ICON_COSTUME] ?: IconCostume.NEUMORPHIC_GLASS.name
        val iconCostume = IconCostume.entries.firstOrNull { it.name == costumeStr }
            ?: IconCostume.NEUMORPHIC_GLASS

        val voiceStr = prefs[KEY_VOICE_MODE] ?: VoiceNaturalnessMode.AUTO_NEURAL_DEVICE.name
        val voiceMode = VoiceNaturalnessMode.entries.firstOrNull { it.name == voiceStr }
            ?: VoiceNaturalnessMode.AUTO_NEURAL_DEVICE

        val geminiVoiceName = com.example.ai.GeminiFirebaseAdapter.normalizeGeminiVoiceName(
            prefs[KEY_GEMINI_VOICE_NAME] ?: com.example.ai.GeminiFirebaseAdapter.DEFAULT_GEMINI_VOICE
        )

        val inputEngineStr = prefs[KEY_VOICE_INPUT_ENGINE] ?: VoiceInputEngine.AUTO_LIVE_SPEECH.name
        val voiceInputEngine = VoiceInputEngine.entries.firstOrNull { it.name == inputEngineStr }
            ?: VoiceInputEngine.AUTO_LIVE_SPEECH

        val storedModelId = prefs[KEY_SELECTED_MODEL_ID]?.takeIf { it.isNotBlank() } ?: "gemini-4-hydrogen"
        val storedProviderId = prefs[KEY_SELECTED_PROVIDER_ID]?.takeIf { it.isNotBlank() } ?: "gemini"

        return AppPreferences(
            themePreference = theme,
            themeProfile = themeProfile,
            iconCostume = iconCostume,
            dynamicColor = prefs[KEY_DYNAMIC_COLOR] ?: false,
            useGoogleAvatarAccent = prefs[KEY_USE_GOOGLE_AVATAR_ACCENT] ?: false,
            avatarAccentPrimaryArgb = prefs[KEY_AVATAR_PRIMARY_ARGB] ?: 0L,
            avatarAccentSecondaryArgb = prefs[KEY_AVATAR_SECONDARY_ARGB] ?: 0L,
            cachedGoogleUid = prefs[KEY_CACHED_GOOGLE_UID] ?: "",
            cachedGoogleName = prefs[KEY_CACHED_GOOGLE_NAME] ?: "",
            cachedGoogleEmail = prefs[KEY_CACHED_GOOGLE_EMAIL] ?: "",
            cachedGoogleAvatarPath = prefs[KEY_CACHED_GOOGLE_AVATAR_PATH] ?: "",
            githubCodespacesUser = prefs[KEY_GITHUB_CODESPACES_USER] ?: "",
            hasSeenSignInPrompt = prefs[KEY_HAS_SEEN_SIGN_IN_PROMPT] ?: false,
            developerMode = prefs[KEY_DEVELOPER_MODE] ?: false,
            autoApproveActions = prefs[KEY_AUTO_APPROVE_ACTIONS] ?: false,
            aioTier = aioTier,
            requirePaidApproval = prefs[KEY_PAID_APPROVAL] ?: true,
            activeWorkspaceId = prefs[KEY_ACTIVE_WORKSPACE] ?: "ws_aio_dev",
            remoteCompanionUrl = prefs[KEY_REMOTE_URL] ?: "",
            voiceNaturalnessMode = voiceMode,
            geminiVoiceName = geminiVoiceName,
            voiceInputEngine = voiceInputEngine,
            voiceSpeechRate = (prefs[KEY_VOICE_RATE] ?: 1.0f).coerceIn(0.65f, 1.55f),
            voicePitch = (prefs[KEY_VOICE_PITCH] ?: 1.0f).coerceIn(0.70f, 1.35f),
            systemOverlayEnabled = prefs[KEY_SYSTEM_OVERLAY] ?: false,
            extendedVisuals = prefs[KEY_EXTENDED_VISUALS] ?: true,
            selectedModelId = if (storedProviderId == "gemini") {
                com.example.ai.GeminiFirebaseAdapter.normalizeLegacyModelId(storedModelId)
            } else {
                storedModelId
            },
            selectedProviderId = storedProviderId,
            unstarredRetentionDays = (prefs[KEY_UNSTARRED_RETENTION_DAYS] ?: 14).coerceIn(0, 90),
            customWallpaperPrimaryArgb = prefs[KEY_WALLPAPER_PRIMARY_ARGB] ?: 0L,
            customWallpaperSecondaryArgb = prefs[KEY_WALLPAPER_SECONDARY_ARGB] ?: 0L,
            workspaceRepoFullName = prefs[KEY_WORKSPACE_REPO_FULL_NAME] ?: "",
            workspaceBootstrapped = prefs[KEY_WORKSPACE_BOOTSTRAPPED] ?: false,
            syncedSecretNamesCsv = prefs[KEY_SYNCED_SECRET_NAMES_CSV] ?: "",
            lastSecretSyncMillis = prefs[KEY_LAST_SECRET_SYNC_MILLIS] ?: 0L,
            showUnstarredDrafts = prefs[KEY_SHOW_UNSTARRED_DRAFTS] ?: false,
            defaultStorageBackend = ProjectStorageBackend.fromId(prefs[KEY_DEFAULT_STORAGE_BACKEND]),
            hasChosenProjectStorageBackend = prefs[KEY_HAS_CHOSEN_STORAGE_BACKEND] ?: false,
            geminiConnectionMode = GeminiConnectionMode.fromId(prefs[KEY_GEMINI_CONNECTION_MODE]),
            webSessionLimitPolicy = WebSessionLimitPolicy.fromId(prefs[KEY_WEB_SESSION_LIMIT_POLICY]),
            mediaCacheLimitMb = (prefs[KEY_MEDIA_CACHE_LIMIT_MB] ?: 64).coerceIn(16, 512),
            activeWebAccountId = prefs[KEY_ACTIVE_WEB_ACCOUNT_ID] ?: "",
            reducedMotionEnabled = prefs[KEY_REDUCED_MOTION] ?: false,
            leftHandedTrayEnabled = prefs[KEY_LEFT_HANDED_TRAY] ?: false,
            developerFrameLoggerEnabled = prefs[KEY_DEV_FRAME_LOGGER] ?: false,
            allowPollinationsImageFallback = prefs[KEY_ALLOW_POLLINATIONS_IMAGE_FALLBACK] ?: false
        )
    }

    private fun writeSnapshot(appPrefs: AppPreferences) {
        runCatching {
            val json = JSONObject().apply {
                put("themePreference", appPrefs.themePreference.name)
                put("themeProfile", appPrefs.themeProfile.name)
                put("iconCostume", appPrefs.iconCostume.name)
                put("dynamicColor", appPrefs.dynamicColor)
                put("useGoogleAvatarAccent", appPrefs.useGoogleAvatarAccent)
                put("avatarAccentPrimaryArgb", appPrefs.avatarAccentPrimaryArgb)
                put("avatarAccentSecondaryArgb", appPrefs.avatarAccentSecondaryArgb)
                put("cachedGoogleUid", appPrefs.cachedGoogleUid)
                put("cachedGoogleName", appPrefs.cachedGoogleName)
                put("cachedGoogleEmail", appPrefs.cachedGoogleEmail)
                put("cachedGoogleAvatarPath", appPrefs.cachedGoogleAvatarPath)
                put("githubCodespacesUser", appPrefs.githubCodespacesUser)
                put("hasSeenSignInPrompt", appPrefs.hasSeenSignInPrompt)
                put("developerMode", appPrefs.developerMode)
                put("autoApproveActions", appPrefs.autoApproveActions)
                put("aioTier", appPrefs.aioTier.name)
                put("requirePaidApproval", appPrefs.requirePaidApproval)
                put("activeWorkspaceId", appPrefs.activeWorkspaceId)
                put("remoteCompanionUrl", appPrefs.remoteCompanionUrl)
                put("voiceNaturalnessMode", appPrefs.voiceNaturalnessMode.name)
                put("geminiVoiceName", appPrefs.geminiVoiceName)
                put("voiceInputEngine", appPrefs.voiceInputEngine.name)
                put("voiceSpeechRate", appPrefs.voiceSpeechRate.toDouble())
                put("voicePitch", appPrefs.voicePitch.toDouble())
                put("systemOverlayEnabled", appPrefs.systemOverlayEnabled)
                put("extendedVisuals", appPrefs.extendedVisuals)
                put("selectedModelId", appPrefs.selectedModelId)
                put("selectedProviderId", appPrefs.selectedProviderId)
                put("unstarredRetentionDays", appPrefs.unstarredRetentionDays)
                put("customWallpaperPrimaryArgb", appPrefs.customWallpaperPrimaryArgb)
                put("customWallpaperSecondaryArgb", appPrefs.customWallpaperSecondaryArgb)
                put("workspaceRepoFullName", appPrefs.workspaceRepoFullName)
                put("workspaceBootstrapped", appPrefs.workspaceBootstrapped)
                put("syncedSecretNamesCsv", appPrefs.syncedSecretNamesCsv)
                put("lastSecretSyncMillis", appPrefs.lastSecretSyncMillis)
                put("showUnstarredDrafts", appPrefs.showUnstarredDrafts)
                put("defaultStorageBackend", appPrefs.defaultStorageBackend.id)
                put("hasChosenProjectStorageBackend", appPrefs.hasChosenProjectStorageBackend)
                put("geminiConnectionMode", appPrefs.geminiConnectionMode.id)
                put("webSessionLimitPolicy", appPrefs.webSessionLimitPolicy.id)
                put("mediaCacheLimitMb", appPrefs.mediaCacheLimitMb)
                put("activeWebAccountId", appPrefs.activeWebAccountId)
                put("reducedMotionEnabled", appPrefs.reducedMotionEnabled)
                put("leftHandedTrayEnabled", appPrefs.leftHandedTrayEnabled)
                put("developerFrameLoggerEnabled", appPrefs.developerFrameLoggerEnabled)
                put("allowPollinationsImageFallback", appPrefs.allowPollinationsImageFallback)
            }
            AtomicDiskWriter.writeTextAtomically(snapshotFile, json.toString())
        }
    }

    private fun readSnapshot(): AppPreferences {
        if (!snapshotFile.exists()) return AppPreferences()
        return runCatching {
            val obj = JSONObject(snapshotFile.readText(Charsets.UTF_8))
            val theme = ThemePreference.entries.firstOrNull {
                it.name == obj.optString("themePreference", ThemePreference.SYSTEM.name)
            } ?: ThemePreference.SYSTEM
            val profile = ThemeProfile.entries.firstOrNull {
                it.name == obj.optString("themeProfile", ThemeProfile.STONE_INDIGO.name)
            } ?: ThemeProfile.STONE_INDIGO
            val costume = IconCostume.entries.firstOrNull {
                it.name == obj.optString("iconCostume", IconCostume.NEUMORPHIC_GLASS.name)
            } ?: IconCostume.NEUMORPHIC_GLASS
            val tier = AioTier.entries.firstOrNull {
                it.name == obj.optString("aioTier", AioTier.HIGH.name)
            } ?: AioTier.HIGH
            val voiceMode = VoiceNaturalnessMode.entries.firstOrNull {
                it.name == obj.optString("voiceNaturalnessMode", VoiceNaturalnessMode.AUTO_NEURAL_DEVICE.name)
            } ?: VoiceNaturalnessMode.AUTO_NEURAL_DEVICE
            val inputEngine = VoiceInputEngine.entries.firstOrNull {
                it.name == obj.optString("voiceInputEngine", VoiceInputEngine.AUTO_LIVE_SPEECH.name)
            } ?: VoiceInputEngine.AUTO_LIVE_SPEECH
            val storedProviderId = obj.optString("selectedProviderId", "gemini").ifBlank { "gemini" }
            val storedModelId = obj.optString("selectedModelId", "gemini-4-hydrogen").ifBlank { "gemini-4-hydrogen" }

            AppPreferences(
                themePreference = theme,
                themeProfile = profile,
                iconCostume = costume,
                dynamicColor = obj.optBoolean("dynamicColor", false),
                useGoogleAvatarAccent = obj.optBoolean("useGoogleAvatarAccent", false),
                avatarAccentPrimaryArgb = obj.optLong("avatarAccentPrimaryArgb", 0L),
                avatarAccentSecondaryArgb = obj.optLong("avatarAccentSecondaryArgb", 0L),
                cachedGoogleUid = obj.optString("cachedGoogleUid", ""),
                cachedGoogleName = obj.optString("cachedGoogleName", ""),
                cachedGoogleEmail = obj.optString("cachedGoogleEmail", ""),
                cachedGoogleAvatarPath = obj.optString("cachedGoogleAvatarPath", ""),
                githubCodespacesUser = obj.optString("githubCodespacesUser", ""),
                hasSeenSignInPrompt = obj.optBoolean("hasSeenSignInPrompt", false),
                developerMode = obj.optBoolean("developerMode", false),
                autoApproveActions = obj.optBoolean("autoApproveActions", false),
                aioTier = tier,
                requirePaidApproval = obj.optBoolean("requirePaidApproval", true),
                activeWorkspaceId = obj.optString("activeWorkspaceId", "ws_aio_dev"),
                remoteCompanionUrl = obj.optString("remoteCompanionUrl", ""),
                voiceNaturalnessMode = voiceMode,
                geminiVoiceName = com.example.ai.GeminiFirebaseAdapter.normalizeGeminiVoiceName(
                    obj.optString("geminiVoiceName", com.example.ai.GeminiFirebaseAdapter.DEFAULT_GEMINI_VOICE)
                ),
                voiceInputEngine = inputEngine,
                voiceSpeechRate = obj.optDouble("voiceSpeechRate", 1.0).toFloat().coerceIn(0.65f, 1.55f),
                voicePitch = obj.optDouble("voicePitch", 1.0).toFloat().coerceIn(0.70f, 1.35f),
                systemOverlayEnabled = obj.optBoolean("systemOverlayEnabled", false),
                extendedVisuals = obj.optBoolean("extendedVisuals", true),
                selectedModelId = if (storedProviderId == "gemini") {
                    com.example.ai.GeminiFirebaseAdapter.normalizeLegacyModelId(storedModelId)
                } else {
                    storedModelId
                },
                selectedProviderId = storedProviderId,
                unstarredRetentionDays = obj.optInt("unstarredRetentionDays", 14).coerceIn(0, 90),
                customWallpaperPrimaryArgb = obj.optLong("customWallpaperPrimaryArgb", 0L),
                customWallpaperSecondaryArgb = obj.optLong("customWallpaperSecondaryArgb", 0L),
                workspaceRepoFullName = obj.optString("workspaceRepoFullName", ""),
                workspaceBootstrapped = obj.optBoolean("workspaceBootstrapped", false),
                syncedSecretNamesCsv = obj.optString("syncedSecretNamesCsv", ""),
                lastSecretSyncMillis = obj.optLong("lastSecretSyncMillis", 0L),
                showUnstarredDrafts = obj.optBoolean("showUnstarredDrafts", false),
                defaultStorageBackend = ProjectStorageBackend.fromId(obj.optString("defaultStorageBackend")),
                hasChosenProjectStorageBackend = obj.optBoolean("hasChosenProjectStorageBackend", false),
                geminiConnectionMode = GeminiConnectionMode.fromId(obj.optString("geminiConnectionMode")),
                webSessionLimitPolicy = WebSessionLimitPolicy.fromId(obj.optString("webSessionLimitPolicy")),
                mediaCacheLimitMb = obj.optInt("mediaCacheLimitMb", 64).coerceIn(16, 512),
                activeWebAccountId = obj.optString("activeWebAccountId", ""),
                reducedMotionEnabled = obj.optBoolean("reducedMotionEnabled", false),
                leftHandedTrayEnabled = obj.optBoolean("leftHandedTrayEnabled", false),
                developerFrameLoggerEnabled = obj.optBoolean("developerFrameLoggerEnabled", false),
                allowPollinationsImageFallback = obj.optBoolean("allowPollinationsImageFallback", false)
            )
        }.getOrDefault(AppPreferences())
    }

    private suspend inline fun editStore(crossinline block: (androidx.datastore.preferences.core.MutablePreferences) -> Unit) {
        val activeStore = store ?: return
        val updated = activeStore.edit { block(it) }
        writeSnapshot(applyPendingWorkerPatch(mapPreferences(updated)))
    }

    suspend fun setTheme(theme: ThemePreference) {
        editStore { it[KEY_THEME] = theme.name }
    }

    suspend fun setThemeProfile(profile: ThemeProfile) {
        editStore {
            it[KEY_THEME_PROFILE] = profile.name
            it[KEY_DYNAMIC_COLOR] = false
            it[KEY_USE_GOOGLE_AVATAR_ACCENT] = false
        }
    }

    suspend fun setIconCostume(costume: IconCostume) {
        editStore { it[KEY_ICON_COSTUME] = costume.name }
    }

    suspend fun setDynamicColor(enabled: Boolean) {
        editStore { it[KEY_DYNAMIC_COLOR] = enabled }
    }

    suspend fun setUseGoogleAvatarAccent(enabled: Boolean) {
        editStore { it[KEY_USE_GOOGLE_AVATAR_ACCENT] = enabled }
    }

    suspend fun setAvatarAccentColors(primaryArgb: Long, secondaryArgb: Long) {
        editStore {
            it[KEY_AVATAR_PRIMARY_ARGB] = primaryArgb
            it[KEY_AVATAR_SECONDARY_ARGB] = secondaryArgb
        }
    }

    suspend fun setCachedGoogleProfile(
        uid: String,
        name: String,
        email: String,
        avatarPath: String? = null
    ) {
        editStore {
            it[KEY_CACHED_GOOGLE_UID] = uid
            it[KEY_CACHED_GOOGLE_NAME] = name
            it[KEY_CACHED_GOOGLE_EMAIL] = email
            if (avatarPath != null) {
                it[KEY_CACHED_GOOGLE_AVATAR_PATH] = avatarPath
            }
        }
    }

    suspend fun clearCachedGoogleProfile() {
        editStore {
            it.remove(KEY_CACHED_GOOGLE_UID)
            it.remove(KEY_CACHED_GOOGLE_NAME)
            it.remove(KEY_CACHED_GOOGLE_EMAIL)
            it.remove(KEY_CACHED_GOOGLE_AVATAR_PATH)
            it.remove(KEY_AVATAR_PRIMARY_ARGB)
            it.remove(KEY_AVATAR_SECONDARY_ARGB)
        }
    }

    suspend fun setGithubCodespacesUser(username: String) {
        editStore { it[KEY_GITHUB_CODESPACES_USER] = username.trim() }
    }

    suspend fun setHasSeenSignInPrompt(seen: Boolean) {
        editStore { it[KEY_HAS_SEEN_SIGN_IN_PROMPT] = seen }
    }

    suspend fun setDeveloperMode(enabled: Boolean) {
        editStore { it[KEY_DEVELOPER_MODE] = enabled }
    }

    suspend fun setAutoApproveActions(enabled: Boolean) {
        editStore { it[KEY_AUTO_APPROVE_ACTIONS] = enabled }
    }

    suspend fun setAioTier(tier: AioTier) {
        editStore { it[KEY_AIO_TIER] = tier.name }
    }

    suspend fun setRequirePaidApproval(enabled: Boolean) {
        editStore { it[KEY_PAID_APPROVAL] = enabled }
    }

    suspend fun setActiveWorkspace(workspaceId: String) {
        editStore { it[KEY_ACTIVE_WORKSPACE] = workspaceId }
    }

    suspend fun setRemoteCompanionUrl(url: String) {
        editStore { it[KEY_REMOTE_URL] = url.trim() }
    }

    suspend fun setVoiceNaturalnessMode(mode: VoiceNaturalnessMode) {
        editStore { it[KEY_VOICE_MODE] = mode.name }
    }

    suspend fun setGeminiVoiceName(voiceName: String) {
        editStore {
            it[KEY_GEMINI_VOICE_NAME] = com.example.ai.GeminiFirebaseAdapter.normalizeGeminiVoiceName(voiceName)
        }
    }

    suspend fun setVoiceInputEngine(engine: VoiceInputEngine) {
        editStore { it[KEY_VOICE_INPUT_ENGINE] = engine.name }
    }

    suspend fun setVoiceTuning(rate: Float, pitch: Float) {
        editStore {
            it[KEY_VOICE_RATE] = rate.coerceIn(0.65f, 1.55f)
            it[KEY_VOICE_PITCH] = pitch.coerceIn(0.70f, 1.35f)
        }
    }

    suspend fun setSystemOverlayEnabled(enabled: Boolean) {
        editStore { it[KEY_SYSTEM_OVERLAY] = enabled }
    }

    suspend fun setExtendedVisuals(enabled: Boolean) {
        editStore { it[KEY_EXTENDED_VISUALS] = enabled }
    }

    suspend fun setSelectedModel(modelId: String, providerId: String) {
        val cleanProvider = providerId.trim()
        val cleanModel = modelId.trim()
        val normalizedId = if (cleanProvider == "gemini") {
            com.example.ai.GeminiFirebaseAdapter.normalizeLegacyModelId(cleanModel)
        } else {
            cleanModel
        }
        if (normalizedId.isBlank() || cleanProvider.isBlank()) return
        editStore {
            it[KEY_SELECTED_MODEL_ID] = normalizedId
            it[KEY_SELECTED_PROVIDER_ID] = cleanProvider
        }
    }

    suspend fun setUnstarredRetentionDays(days: Int) {
        editStore { it[KEY_UNSTARRED_RETENTION_DAYS] = days.coerceIn(0, 90) }
    }

    suspend fun setCustomWallpaperColors(primaryArgb: Long, secondaryArgb: Long) {
        editStore {
            it[KEY_WALLPAPER_PRIMARY_ARGB] = primaryArgb
            it[KEY_WALLPAPER_SECONDARY_ARGB] = secondaryArgb
            if (primaryArgb != 0L) {
                it[KEY_DYNAMIC_COLOR] = true
            }
        }
    }

    suspend fun setWorkspaceRepoState(repoFullName: String, bootstrapped: Boolean) {
        editStore {
            it[KEY_WORKSPACE_REPO_FULL_NAME] = repoFullName.trim()
            it[KEY_WORKSPACE_BOOTSTRAPPED] = bootstrapped
        }
    }

    suspend fun setSyncedSecretNames(names: List<String>, syncedAtMillis: Long) {
        editStore {
            it[KEY_SYNCED_SECRET_NAMES_CSV] = names.distinct().joinToString(",")
            it[KEY_LAST_SECRET_SYNC_MILLIS] = syncedAtMillis
        }
    }

    suspend fun setShowUnstarredDrafts(enabled: Boolean) {
        editStore { it[KEY_SHOW_UNSTARRED_DRAFTS] = enabled }
    }

    suspend fun setDefaultStorageBackend(
        backend: ProjectStorageBackend,
        markChosen: Boolean = true
    ) {
        editStore {
            it[KEY_DEFAULT_STORAGE_BACKEND] = backend.id
            if (markChosen) {
                it[KEY_HAS_CHOSEN_STORAGE_BACKEND] = true
            }
        }
    }

    suspend fun setHasChosenProjectStorageBackend(chosen: Boolean) {
        editStore { it[KEY_HAS_CHOSEN_STORAGE_BACKEND] = chosen }
    }

    suspend fun setGeminiConnectionMode(mode: GeminiConnectionMode) {
        editStore { it[KEY_GEMINI_CONNECTION_MODE] = mode.id }
    }

    suspend fun setWebSessionLimitPolicy(policy: WebSessionLimitPolicy) {
        editStore { it[KEY_WEB_SESSION_LIMIT_POLICY] = policy.id }
    }

    suspend fun setMediaCacheLimitMb(limitMb: Int) {
        editStore { it[KEY_MEDIA_CACHE_LIMIT_MB] = limitMb.coerceIn(16, 512) }
    }

    suspend fun setActiveWebAccountId(accountId: String) {
        val clean = accountId.trim()
        if (store != null) {
            runCatching { workerPatchFile.delete() }
            editStore { it[KEY_ACTIVE_WEB_ACCOUNT_ID] = clean }
        } else {
            runCatching {
                val patch = JSONObject().put("activeWebAccountId", clean)
                AtomicDiskWriter.writeTextAtomically(workerPatchFile, patch.toString())
                val updatedSnap = readSnapshot().copy(activeWebAccountId = clean)
                writeSnapshot(updatedSnap)
            }
        }
    }

    suspend fun setReducedMotionEnabled(enabled: Boolean) {
        editStore { it[KEY_REDUCED_MOTION] = enabled }
    }

    suspend fun setLeftHandedTrayEnabled(enabled: Boolean) {
        editStore { it[KEY_LEFT_HANDED_TRAY] = enabled }
    }

    suspend fun setDeveloperFrameLoggerEnabled(enabled: Boolean) {
        editStore { it[KEY_DEV_FRAME_LOGGER] = enabled }
    }

    suspend fun setAllowPollinationsImageFallback(enabled: Boolean) {
        editStore { it[KEY_ALLOW_POLLINATIONS_IMAGE_FALLBACK] = enabled }
    }

    private companion object {
        val KEY_THEME = stringPreferencesKey("theme_preference")
        val KEY_THEME_PROFILE = stringPreferencesKey("theme_profile")
        val KEY_ICON_COSTUME = stringPreferencesKey("icon_costume")
        val KEY_DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
        val KEY_USE_GOOGLE_AVATAR_ACCENT = booleanPreferencesKey("use_google_avatar_accent")
        val KEY_AVATAR_PRIMARY_ARGB = longPreferencesKey("avatar_accent_primary_argb")
        val KEY_AVATAR_SECONDARY_ARGB = longPreferencesKey("avatar_accent_secondary_argb")
        val KEY_CACHED_GOOGLE_UID = stringPreferencesKey("cached_google_uid")
        val KEY_CACHED_GOOGLE_NAME = stringPreferencesKey("cached_google_name")
        val KEY_CACHED_GOOGLE_EMAIL = stringPreferencesKey("cached_google_email")
        val KEY_CACHED_GOOGLE_AVATAR_PATH = stringPreferencesKey("cached_google_avatar_path")
        val KEY_GITHUB_CODESPACES_USER = stringPreferencesKey("github_codespaces_user")
        val KEY_HAS_SEEN_SIGN_IN_PROMPT = booleanPreferencesKey("has_seen_sign_in_prompt")
        val KEY_DEVELOPER_MODE = booleanPreferencesKey("developer_mode_enabled")
        val KEY_AUTO_APPROVE_ACTIONS = booleanPreferencesKey("auto_approve_actions")
        val KEY_AIO_TIER = stringPreferencesKey("aio_intelligence_tier")
        val KEY_PAID_APPROVAL = booleanPreferencesKey("require_paid_approval")
        val KEY_ACTIVE_WORKSPACE = stringPreferencesKey("active_workspace_id")
        val KEY_REMOTE_URL = stringPreferencesKey("remote_companion_url")
        val KEY_VOICE_MODE = stringPreferencesKey("voice_naturalness_mode")
        val KEY_GEMINI_VOICE_NAME = stringPreferencesKey("gemini_voice_name")
        val KEY_VOICE_INPUT_ENGINE = stringPreferencesKey("voice_input_engine")
        val KEY_VOICE_RATE = floatPreferencesKey("voice_speech_rate")
        val KEY_VOICE_PITCH = floatPreferencesKey("voice_speech_pitch")
        val KEY_SYSTEM_OVERLAY = booleanPreferencesKey("system_overlay_enabled")
        val KEY_EXTENDED_VISUALS = booleanPreferencesKey("extended_visuals_enabled")
        val KEY_SELECTED_MODEL_ID = stringPreferencesKey("selected_model_id")
        val KEY_SELECTED_PROVIDER_ID = stringPreferencesKey("selected_provider_id")
        val KEY_UNSTARRED_RETENTION_DAYS = intPreferencesKey("unstarred_retention_days")
        val KEY_WALLPAPER_PRIMARY_ARGB = longPreferencesKey("custom_wallpaper_primary_argb")
        val KEY_WALLPAPER_SECONDARY_ARGB = longPreferencesKey("custom_wallpaper_secondary_argb")
        val KEY_WORKSPACE_REPO_FULL_NAME = stringPreferencesKey("workspace_repo_full_name")
        val KEY_WORKSPACE_BOOTSTRAPPED = booleanPreferencesKey("workspace_bootstrapped")
        val KEY_SYNCED_SECRET_NAMES_CSV = stringPreferencesKey("synced_secret_names_csv")
        val KEY_LAST_SECRET_SYNC_MILLIS = longPreferencesKey("last_secret_sync_millis")
        val KEY_SHOW_UNSTARRED_DRAFTS = booleanPreferencesKey("show_unstarred_drafts")
        val KEY_DEFAULT_STORAGE_BACKEND = stringPreferencesKey("default_storage_backend")
        val KEY_HAS_CHOSEN_STORAGE_BACKEND = booleanPreferencesKey("has_chosen_project_storage_backend")
        val KEY_GEMINI_CONNECTION_MODE = stringPreferencesKey("gemini_connection_mode")
        val KEY_WEB_SESSION_LIMIT_POLICY = stringPreferencesKey("web_session_limit_policy")
        val KEY_MEDIA_CACHE_LIMIT_MB = intPreferencesKey("media_cache_limit_mb")
        val KEY_ACTIVE_WEB_ACCOUNT_ID = stringPreferencesKey("active_web_account_id")
        val KEY_REDUCED_MOTION = booleanPreferencesKey("reduced_motion_enabled")
        val KEY_LEFT_HANDED_TRAY = booleanPreferencesKey("left_handed_tray_enabled")
        val KEY_DEV_FRAME_LOGGER = booleanPreferencesKey("developer_frame_logger_enabled")
        val KEY_ALLOW_POLLINATIONS_IMAGE_FALLBACK = booleanPreferencesKey("allow_pollinations_image_fallback")
    }
}
