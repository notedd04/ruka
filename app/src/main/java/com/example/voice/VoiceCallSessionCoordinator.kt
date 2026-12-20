package com.example.voice

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.UUID

import com.example.data.local.VoiceInputEngine
import com.example.data.local.VoiceNaturalnessMode
import com.example.ui.theme.ThemeProfile

enum class VoiceCallMode {
    UNIVERSAL,
    GEMINI_LIVE
}

enum class VoicePipelineMode(
    val title: String,
    val subtitle: String,
    val isExperimental: Boolean = false
) {
    CONTINUOUS_VAD(
        title = "Continuous Hands-Free",
        subtitle = "Zero-chime persistent mic + active chat model"
    ),
    GEMINI_LIVE_VERIFIED(
        title = "Gemini 3.8 Live",
        subtitle = "Verified bidirectional low-latency Live API"
    ),
    GEMINI_LIVE_EXPERIMENTAL(
        title = "Gemini Live 2.5 Preview",
        subtitle = "Experimental multimodal audio preview (auto-fallback)",
        isExperimental = true
    ),
    MANUAL_HOLD(
        title = "Manual Tap-to-Speak",
        subtitle = "Tap center orb to capture each turn cleanly"
    )
}

enum class VoiceCallPhase {
    IDLE,
    CONNECTING,
    RECONNECTING,
    WAITING,
    LISTENING,
    THINKING,
    SPEAKING,
    ERROR
}

enum class VoiceAudioRoute(val label: String) {
    SPEAKER("Speaker"),
    EARPIECE("Earpiece"),
    BLUETOOTH("Bluetooth")
}

data class VoiceTranscriptTurn(
    val id: String = UUID.randomUUID().toString(),
    val isUser: Boolean,
    val text: String,
    val timestampMillis: Long = System.currentTimeMillis()
)

data class VoiceCallUiState(
    val isOpen: Boolean = false,
    val isMinimized: Boolean = false,
    val mode: VoiceCallMode = VoiceCallMode.UNIVERSAL,
    val pipelineMode: VoicePipelineMode = VoicePipelineMode.CONTINUOUS_VAD,
    val phase: VoiceCallPhase = VoiceCallPhase.IDLE,
    val modelName: String = "AIO Voice",
    val accountLabel: String? = null,
    val boundConversationTitle: String? = null,
    val waitingResetHint: String? = null,
    val idlePromptVisible: Boolean = false,
    val activeVoiceLabel: String = "Device Neural",
    val voiceNaturalnessMode: VoiceNaturalnessMode = VoiceNaturalnessMode.GEMINI_NATURAL,
    val geminiVoiceName: String = "Aoede",
    val voiceInputEngine: VoiceInputEngine = VoiceInputEngine.AUTO_LIVE_SPEECH,
    val voiceSpeechRate: Float = 1.0f,
    val voicePitch: Float = 1.0f,
    val isUsingGeminiNaturalVoice: Boolean = true,
    val lastTtsNotice: String? = null,
    val activeActionReceipt: String? = null,
    val isMuted: Boolean = false,
    val audioRoute: VoiceAudioRoute = VoiceAudioRoute.SPEAKER,
    val extendedVisuals: Boolean = true,
    val themeProfile: ThemeProfile = ThemeProfile.COBALT_OBSIDIAN,
    val liveUserPartial: String = "",
    val currentReplyPartial: String = "",
    val amplitude: Float = 0f,
    val transcriptTurns: List<VoiceTranscriptTurn> = emptyList(),
    val errorMessage: String? = null,
    val isFallbackCaptureActive: Boolean = false
) {
    val isCallRunning: Boolean
        get() = phase == VoiceCallPhase.CONNECTING ||
            phase == VoiceCallPhase.RECONNECTING ||
            phase == VoiceCallPhase.WAITING ||
            phase == VoiceCallPhase.LISTENING ||
            phase == VoiceCallPhase.THINKING ||
            phase == VoiceCallPhase.SPEAKING

    val activeTtsEngineDisplay: String
        get() = when (voiceNaturalnessMode) {
            VoiceNaturalnessMode.AUTO_NEURAL_DEVICE -> activeVoiceLabel
            VoiceNaturalnessMode.GEMINI_NATURAL -> "Gemini Natural Voice"
            VoiceNaturalnessMode.OPENAI_TTS -> "OpenAI TTS-1"
        }

    val activeVoiceBadge: String
        get() = when (voiceNaturalnessMode) {
            VoiceNaturalnessMode.GEMINI_NATURAL -> "AIO · $geminiVoiceName"
            VoiceNaturalnessMode.OPENAI_TTS -> "OpenAI · Nova"
            VoiceNaturalnessMode.AUTO_NEURAL_DEVICE -> activeVoiceLabel
        }

    fun displayBadge(developerMode: Boolean): String = if (developerMode) {
        when (voiceNaturalnessMode) {
            VoiceNaturalnessMode.GEMINI_NATURAL -> "Gemini · $geminiVoiceName"
            VoiceNaturalnessMode.OPENAI_TTS -> "OpenAI · Nova"
            VoiceNaturalnessMode.AUTO_NEURAL_DEVICE -> activeVoiceLabel
        }
    } else {
        when (voiceNaturalnessMode) {
            VoiceNaturalnessMode.AUTO_NEURAL_DEVICE -> activeVoiceLabel
            else -> "AIO · $geminiVoiceName"
        }
    }

    fun displayTtsEngine(developerMode: Boolean): String = if (developerMode) {
        activeTtsEngineDisplay
    } else {
        when (voiceNaturalnessMode) {
            VoiceNaturalnessMode.AUTO_NEURAL_DEVICE -> activeVoiceLabel
            else -> "AIO Natural Voice"
        }
    }

    companion object {
        fun displayModeLabel(mode: VoiceNaturalnessMode, developerMode: Boolean): String = if (developerMode) {
            mode.label
        } else {
            when (mode) {
                VoiceNaturalnessMode.AUTO_NEURAL_DEVICE -> "Device Voice"
                VoiceNaturalnessMode.GEMINI_NATURAL -> "Natural Voice"
                VoiceNaturalnessMode.OPENAI_TTS -> "Studio Voice"
            }
        }
    }
}

/**
 * Shared singleton session bridge inside AioContainer so both the in-app Compose UI
 * and the system-wide FloatingVoiceOverlayService stay synchronized across
 * backgrounding, screen navigation, mute toggles, and notification actions.
 */
class VoiceCallSessionCoordinator(context: Context) {
    private val appContext = context.applicationContext

    private val _state = MutableStateFlow(VoiceCallUiState())
    val state: StateFlow<VoiceCallUiState> = _state.asStateFlow()

    private val _isAppForeground = MutableStateFlow(true)
    val isAppForeground: StateFlow<Boolean> = _isAppForeground.asStateFlow()

    private val _endCallRequests = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
    val endCallRequests: SharedFlow<Unit> = _endCallRequests.asSharedFlow()

    private val _expandRequests = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
    val expandRequests: SharedFlow<Unit> = _expandRequests.asSharedFlow()

    private val _toggleMuteRequests = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
    val toggleMuteRequests: SharedFlow<Unit> = _toggleMuteRequests.asSharedFlow()

    fun updateState(transform: (VoiceCallUiState) -> VoiceCallUiState) {
        _state.update(transform)
    }

    fun setState(newState: VoiceCallUiState) {
        _state.value = newState
    }

    fun setAppForeground(foreground: Boolean) {
        _isAppForeground.value = foreground
    }

    fun requestEndCall() {
        _endCallRequests.tryEmit(Unit)
    }

    fun requestToggleMute() {
        _toggleMuteRequests.tryEmit(Unit)
    }

    fun requestExpandFromSystem() {
        _state.update { if (it.isOpen) it.copy(isMinimized = false) else it }
        _expandRequests.tryEmit(Unit)
    }

    fun canDrawSystemOverlay(): Boolean {
        return Settings.canDrawOverlays(appContext)
    }

    fun buildOverlayPermissionIntent(): Intent {
        return Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:${appContext.packageName}")
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun syncOverlayService(overlayAllowedByPref: Boolean) {
        val current = _state.value
        if (current.isOpen && (current.isCallRunning || current.isMinimized) && overlayAllowedByPref) {
            FloatingVoiceOverlayService.startOrUpdate(appContext)
        } else if (!current.isOpen) {
            FloatingVoiceOverlayService.stop(appContext)
        }
    }
}
