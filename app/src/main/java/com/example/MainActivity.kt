package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.AioContainer
import com.example.core.security.configureAppCheck
import com.example.ui.AioAppShell
import com.example.ui.theme.ThemeProvider
import com.example.viewmodel.ChatViewModel
import com.example.viewmodel.CreativeViewModel
import com.example.viewmodel.MainWorkspaceViewModel
import com.example.viewmodel.StudiosViewModel
import com.example.voice.FloatingVoiceOverlayService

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

        setContent {
            val preferences by mainViewModel.preferences.collectAsStateWithLifecycle()
            ThemeProvider(
                themePreference = preferences.themePreference,
                themeProfile = preferences.themeProfile,
                iconCostume = preferences.iconCostume,
                moreVisualsEnabled = preferences.extendedVisuals,
                dynamicColor = preferences.dynamicColor,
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
        appContainer.voiceSessionCoordinator.setAppForeground(true)
    }

    override fun onStop() {
        super.onStop()
        appContainer.voiceSessionCoordinator.setAppForeground(false)
        appContainer.voiceSessionCoordinator.syncOverlayService(
            mainViewModel.preferences.value.systemOverlayEnabled
        )
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleVoiceLaunchIntent(intent)
    }

    private fun handleVoiceLaunchIntent(launchIntent: Intent?) {
        if (launchIntent?.getBooleanExtra(FloatingVoiceOverlayService.EXTRA_EXPAND_VOICE, false) == true) {
            appContainer.voiceSessionCoordinator.requestExpandFromSystem()
        }
    }
}
