package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.example.core.AioContainer
import com.example.core.security.configureAppCheck
import com.example.ui.AioAppShell
import com.example.ui.theme.ThemeProvider
import com.example.viewmodel.ChatViewModel
import com.example.viewmodel.CreativeViewModel
import com.example.viewmodel.MainWorkspaceViewModel
import com.example.viewmodel.StudiosViewModel
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val appContainer: AioContainer by lazy { AioContainer.getInstance(applicationContext) }

    private val mainViewModel: MainWorkspaceViewModel by viewModels {
        MainWorkspaceViewModel.provideFactory(appContainer)
    }
    private val chatViewModel: ChatViewModel by viewModels {
        ChatViewModel.provideFactory(appContainer)
    }
    private val creativeViewModel: CreativeViewModel by viewModels {
        CreativeViewModel.provideFactory(appContainer)
    }
    private val studiosViewModel: StudiosViewModel by viewModels {
        StudiosViewModel.provideFactory(appContainer)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Must configure App Check before any Firebase AI Logic / Auth / Firestore call.
        configureAppCheck(this, intent)
        enableEdgeToEdge()
        androidx.core.view.WindowCompat.setDecorFitsSystemWindows(window, false)
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
                    android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                } else {
                    android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                }
            }
        }
        @Suppress("DEPRECATION")
        window.statusBarColor = android.graphics.Color.TRANSPARENT
        @Suppress("DEPRECATION")
        window.navigationBarColor = android.graphics.Color.TRANSPARENT
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
            window.isStatusBarContrastEnforced = false
            window.isNavigationBarContrastEnforced = false
        }
        handleVoiceLaunchIntent(intent)
        handlePinnedCreationIntent(intent)
        handleOpenConversationIntent(intent)

        setContent {
            val preferences by mainViewModel.preferences.collectAsStateWithLifecycle()
            ThemeProvider(
                themePreference = preferences.themePreference,
                themeProfile = preferences.themeProfile,
                iconCostume = preferences.iconCostume,
                moreVisualsEnabled = preferences.extendedVisuals,
                dynamicColor = preferences.dynamicColor,
                useGoogleAvatarAccent = preferences.useGoogleAvatarAccent,
                avatarAccentPrimaryArgb = preferences.avatarAccentPrimaryArgb,
                avatarAccentSecondaryArgb = preferences.avatarAccentSecondaryArgb,
                customWallpaperPrimaryArgb = preferences.customWallpaperPrimaryArgb,
                customWallpaperSecondaryArgb = preferences.customWallpaperSecondaryArgb,
                renderAmbientBackdrop = true,
                onSetThemeProfile = { mainViewModel.setThemeProfile(it) },
                onSetThemePreference = { mainViewModel.setTheme(it) },
                onSetMoreVisuals = { mainViewModel.setExtendedVisuals(it) },
                onSetIconCostume = { mainViewModel.setIconCostume(it) }
            ) {
                AioAppShell(
                    mainViewModel = mainViewModel,
                    chatViewModel = chatViewModel,
                    creativeViewModel = creativeViewModel,
                    studiosViewModel = studiosViewModel,
                    voiceCoordinator = appContainer.voiceSessionCoordinator
                )
            }
        }
    }

    override fun onStart() {
        super.onStart()
        com.example.gemini.android.GeminiForegroundTurnService.isAppInForeground = true
        appContainer.voiceSessionCoordinator.setAppForeground(true)
        chatViewModel.onAppResumeSync()
    }

    override fun onResume() {
        super.onResume()
        lifecycleScope.launch {
            appContainer.preferencesStore.syncPendingWorkerUpdates()
        }
    }

    override fun onStop() {
        super.onStop()
        com.example.gemini.android.GeminiForegroundTurnService.isAppInForeground = false
        appContainer.voiceSessionCoordinator.setAppForeground(false)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.hasExtra("FIREBASE_APPCHECK_DEBUG_TOKEN")) {
            configureAppCheck(this, intent)
        }
        handleVoiceLaunchIntent(intent)
        handlePinnedCreationIntent(intent)
        handleOpenConversationIntent(intent)
    }

    private fun handleVoiceLaunchIntent(launchIntent: Intent?) {
        if (launchIntent?.getBooleanExtra("extra_expand_voice", false) == true) {
            appContainer.voiceSessionCoordinator.requestExpandFromSystem()
        }
    }

    private fun handleOpenConversationIntent(launchIntent: Intent?) {
        val convId = launchIntent?.getStringExtra("extra_open_conversation_id").orEmpty()
        if (convId.isNotBlank()) {
            chatViewModel.openConversationById(convId)
        }
    }

    private fun handlePinnedCreationIntent(launchIntent: Intent?) {
        if (launchIntent?.action != com.example.engine.HomeShortcutInstaller.ACTION_LAUNCH_CREATION) return
        val gamePath = launchIntent.getStringExtra("EXTRA_GAME_PATH").orEmpty()
        if (gamePath.isBlank()) return
        val gameTitle = launchIntent.getStringExtra("EXTRA_GAME_TITLE").orEmpty().ifBlank { "App" }
        val thumbPath = launchIntent.getStringExtra("EXTRA_THUMB_PATH").orEmpty()
        val appHash = launchIntent.getStringExtra("EXTRA_APP_HASH").orEmpty()
        val artifactCategory = launchIntent.getStringExtra("EXTRA_ARTIFACT_CATEGORY").orEmpty()
        val projectId = launchIntent.getStringExtra("EXTRA_PROJECT_ID").orEmpty()
        val gwIntent = Intent(this, GameWindowActivity::class.java).apply {
            data = android.net.Uri.parse("aio://app/${appHash.ifBlank { "pinned" }}")
            putExtra("EXTRA_GAME_PATH", gamePath)
            putExtra("EXTRA_GAME_TITLE", gameTitle)
            putExtra("EXTRA_THUMB_PATH", thumbPath)
            putExtra("EXTRA_APP_HASH", appHash)
            if (artifactCategory.isNotBlank()) {
                putExtra("EXTRA_ARTIFACT_CATEGORY", artifactCategory)
            }
            if (projectId.isNotBlank()) {
                putExtra("EXTRA_PROJECT_ID", projectId)
            }
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP
            )
        }
        runCatching { startActivity(gwIntent) }
    }
}
