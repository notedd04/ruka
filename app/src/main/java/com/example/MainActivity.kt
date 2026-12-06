package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.core.AioContainer
import com.example.ui.AioAppShell
import com.example.ui.theme.ThemeProvider
import com.example.viewmodel.ChatViewModel
import com.example.viewmodel.CreativeViewModel
import com.example.viewmodel.MainWorkspaceViewModel
import com.example.viewmodel.StudiosViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as? AioApplication
        val container = app?.container ?: AioContainer.getInstance(applicationContext)

        setContent {
            val mainViewModel: MainWorkspaceViewModel = viewModel(
                factory = MainWorkspaceViewModel.provideFactory(container)
            )
            val chatViewModel: ChatViewModel = viewModel(
                factory = ChatViewModel.provideFactory(container)
            )
            val creativeViewModel: CreativeViewModel = viewModel(
                factory = CreativeViewModel.provideFactory(container)
            )
            val studiosViewModel: StudiosViewModel = viewModel(
                factory = StudiosViewModel.provideFactory(container)
            )

            val prefs = mainViewModel.preferences.collectAsStateWithLifecycle().value

            ThemeProvider(
                themePreference = prefs.themePreference,
                themeProfile = prefs.themeProfile,
                iconCostume = prefs.iconCostume,
                moreVisualsEnabled = prefs.extendedVisuals,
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
                    voiceCoordinator = container.voiceSessionCoordinator
                )
            }
        }
    }
}
