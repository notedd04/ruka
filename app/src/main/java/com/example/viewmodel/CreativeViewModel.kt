package com.example.viewmodel

import android.graphics.Bitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.core.AioContainer
import com.example.data.local.AppPreferences
import com.example.data.local.CreativeAssetEntity
import com.example.data.local.deleteCreativeAssetRow
import com.example.engine.AudioPlaybackState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID

sealed interface CreativeOpState {
    data object Idle : CreativeOpState
    data class Loading(val label: String) : CreativeOpState
    data class ImageReady(val bitmap: Bitmap, val modelId: String, val savedPath: String) : CreativeOpState
    data class AudioReady(val filePath: String, val modelId: String, val label: String) : CreativeOpState
    data class TranscriptReady(val text: String) : CreativeOpState
    data class Error(val message: String) : CreativeOpState
}

enum class CreativeImageEngine(val label: String, val badge: String) {
    POLLINATIONS_FLUX("Pollinations Flux", "KEYLESS FREE"),
    GEMINI_FAST("Gemini Fast Image", "FIREBASE AI LOGIC"),
    GEMINI_PRO("Gemini Pro 4K", "PRO TIER")
}

enum class CreativeVoiceEngine(val label: String, val badge: String) {
    GEMINI_NEURAL("Gemini Natural TTS", "GEMINI 3.1 TTS"),
    DEVICE_NEURAL("Device HD Neural", "ON-DEVICE FREE")
}

class CreativeViewModel(
    private val container: AioContainer
) : ViewModel() {

    val assets: StateFlow<List<CreativeAssetEntity>> = container.database.creativeAssetDao().observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val preferences: StateFlow<AppPreferences> = container.preferencesStore.preferences
        .stateIn(viewModelScope, SharingStarted.Eagerly, AppPreferences())

    private val _opState = MutableStateFlow<CreativeOpState>(CreativeOpState.Idle)
    val opState: StateFlow<CreativeOpState> = _opState.asStateFlow()

    private val _isRecordingMic = MutableStateFlow(false)
    val isRecordingMic: StateFlow<Boolean> = _isRecordingMic.asStateFlow()

    val playingFilePath: StateFlow<String?> = container.audioMediaHelper.playingFilePath
    val audioPlaybackState: StateFlow<AudioPlaybackState> = container.audioMediaHelper.playbackState

    fun generateOrEditImage(
        workspaceId: String,
        prompt: String,
        engine: CreativeImageEngine,
        resolution: String = "1K",
        aspectRatio: String = "1:1",
        sourceBitmap: Bitmap? = null
    ) {
        if (prompt.isBlank()) return
        val cleanPrompt = prompt.trim()

        if (engine == CreativeImageEngine.POLLINATIONS_FLUX && sourceBitmap == null) {
            viewModelScope.launch {
                _opState.value = CreativeOpState.Loading("Synthesizing free Flux artwork via Pollinations...")
                val pollRes = container.pollinationsAdapter.generateImage(cleanPrompt, "flux")
                pollRes.fold(
                    onSuccess = { bmp ->
                        saveGeneratedBitmap(workspaceId, cleanPrompt, "pollinations-flux", bmp, "1K", aspectRatio)
                    },
                    onFailure = { pollErr ->
                        _opState.value = CreativeOpState.Error(
                            message = pollErr.localizedMessage ?: "Pollinations Flux synthesis failed. Try Gemini Fast or check network."
                        )
                    }
                )
            }
            return
        }

        val isWeb = runCatching {
            preferences.value.geminiConnectionMode == com.example.data.local.GeminiConnectionMode.WEB_SESSION
        }.getOrDefault(false)
        val hasKey = container.keyVault.getKey(com.example.core.security.SecretProviderKey.GEMINI).isNotBlank()

        if (isWeb && !hasKey) {
            viewModelScope.launch {
                _opState.value = CreativeOpState.Loading("Web session active: synthesizing via keyless Flux...")
                val pollRes = container.pollinationsAdapter.generateImage(prompt = cleanPrompt, model = "flux")
                pollRes.fold(
                    onSuccess = { bmp ->
                        saveGeneratedBitmap(workspaceId, cleanPrompt, "pollinations-flux", bmp, resolution, aspectRatio)
                    },
                    onFailure = { pollErr ->
                        _opState.value = CreativeOpState.Error(
                            message = pollErr.localizedMessage ?: "Image synthesis failed."
                        )
                    }
                )
            }
            return
        }

        val modelId = if (engine == CreativeImageEngine.GEMINI_PRO) "gemini-3-pro-image" else "gemini-nano-banana-2.1"
        viewModelScope.launch {
            _opState.value = CreativeOpState.Loading("Synthesizing $resolution image with $modelId...")
            val res = container.geminiAdapter.generateOrEditImage(
                prompt = cleanPrompt,
                modelName = modelId,
                resolution = resolution,
                aspectRatioLabel = aspectRatio,
                inputBitmap = sourceBitmap
            )
            res.fold(
                onSuccess = { bmp ->
                    saveGeneratedBitmap(workspaceId, cleanPrompt, modelId, bmp, resolution, aspectRatio)
                },
                onFailure = { err ->
                    _opState.value = CreativeOpState.Error(err.localizedMessage ?: "Image generation failed.")
                }
            )
        }
    }

    private suspend fun saveGeneratedBitmap(
        workspaceId: String,
        prompt: String,
        modelId: String,
        bmp: Bitmap,
        resolution: String,
        aspectRatio: String
    ) {
        val id = "img_${UUID.randomUUID().toString().take(8)}"
        val file = container.audioMediaHelper.saveBitmapAsset(bmp, id)
        container.database.creativeAssetDao().upsert(
            CreativeAssetEntity(
                id = id,
                workspaceId = workspaceId,
                mediaType = "IMAGE",
                title = prompt.take(40),
                prompt = prompt,
                modelId = modelId,
                filePath = file.absolutePath,
                metadataJson = """{"resolution":"$resolution","aspectRatio":"$aspectRatio"}"""
            )
        )
        _opState.value = CreativeOpState.ImageReady(bmp, modelId, file.absolutePath)
    }

    fun synthesizeTts(
        workspaceId: String,
        text: String,
        styleLabel: String = "",
        voiceEngine: CreativeVoiceEngine = CreativeVoiceEngine.GEMINI_NEURAL
    ) {
        if (text.isBlank()) return
        val cleanText = text.trim()

        if (voiceEngine == CreativeVoiceEngine.DEVICE_NEURAL) {
            viewModelScope.launch {
                _opState.value = CreativeOpState.Loading("Speaking via Device HD Neural voice...")
                container.universalVoiceEngine.auditionVoice(cleanText)
                _opState.value = CreativeOpState.Idle
            }
            return
        }

        val isWeb = runCatching {
            preferences.value.geminiConnectionMode == com.example.data.local.GeminiConnectionMode.WEB_SESSION
        }.getOrDefault(false)
        val hasKey = container.keyVault.getKey(com.example.core.security.SecretProviderKey.GEMINI).isNotBlank()

        if (isWeb && !hasKey) {
            viewModelScope.launch {
                _opState.value = CreativeOpState.Loading("Speaking via Device HD voice...")
                container.universalVoiceEngine.auditionVoice(cleanText)
                _opState.value = CreativeOpState.Idle
            }
            return
        }

        val promptForTts = if (styleLabel.isBlank() || styleLabel == "Natural") {
            cleanText
        } else {
            "Speak in a $styleLabel tone: $cleanText"
        }
        viewModelScope.launch {
            _opState.value = CreativeOpState.Loading("Synthesizing speech via gemini-3.1-flash-tts-preview...")
            val res = container.geminiAdapter.synthesizeSpeech(promptForTts)
            res.fold(
                onSuccess = { bytes ->
                    val id = "tts_${UUID.randomUUID().toString().take(8)}"
                    val playRes = container.audioMediaHelper.playAudioBytes(bytes, "$id.wav")
                    val path = playRes.getOrNull()?.absolutePath
                        ?: container.audioMediaHelper.saveBinaryAsset(bytes, "$id.wav").absolutePath
                    container.database.creativeAssetDao().upsert(
                        CreativeAssetEntity(
                            id = id,
                            workspaceId = workspaceId,
                            mediaType = "AUDIO",
                            title = cleanText.take(40),
                            prompt = cleanText,
                            modelId = "gemini-3.1-flash-tts-preview",
                            filePath = path,
                            metadataJson = if (styleLabel.isNotBlank()) """{"style":"$styleLabel"}""" else ""
                        )
                    )
                    _opState.value = CreativeOpState.AudioReady(path, "gemini-3.1-flash-tts-preview", "Speech synthesized & playing")
                },
                onFailure = { err ->
                    _opState.value = CreativeOpState.Error(err.localizedMessage ?: "TTS failed.")
                }
            )
        }
    }

    fun togglePlayAudioPath(filePath: String) {
        if (playingFilePath.value == filePath) {
            container.audioMediaHelper.stopPlayback()
            return
        }
        viewModelScope.launch {
            val res = container.audioMediaHelper.playAudioFile(File(filePath))
            res.onFailure { err ->
                _opState.value = CreativeOpState.Error(err.localizedMessage ?: "Unable to play audio clip.")
            }
        }
    }

    fun stopAudioPlayback() {
        container.audioMediaHelper.stopPlayback()
    }

    fun seekAudio(positionMs: Int) {
        container.audioMediaHelper.seekTo(positionMs)
    }

    fun startMicTranscription() {
        try {
            container.audioMediaHelper.startMicCapture()
            _isRecordingMic.value = true
            _opState.value = CreativeOpState.Idle
        } catch (e: Exception) {
            _opState.value = CreativeOpState.Error("Mic recording failed: ${e.localizedMessage}")
        }
    }

    fun stopAndTranscribeMic() {
        _isRecordingMic.value = false
        val wav = container.audioMediaHelper.stopMicCaptureAsWav()
        if (wav.size <= 44) return
        viewModelScope.launch {
            _opState.value = CreativeOpState.Loading("Transcribing audio via gemini-3.8-flash...")
            val res = container.geminiAdapter.transcribeAudio(wav)
            res.fold(
                onSuccess = { _opState.value = CreativeOpState.TranscriptReady(it) },
                onFailure = { err -> _opState.value = CreativeOpState.Error(err.localizedMessage ?: "Transcription failed.") }
            )
        }
    }

    fun saveTranscriptToVault(workspaceId: String, transcriptText: String) {
        val clean = transcriptText.trim()
        if (clean.isBlank()) return
        viewModelScope.launch {
            val id = "tr_${UUID.randomUUID().toString().take(8)}"
            val file = container.audioMediaHelper.saveTextAsset(clean, "$id.txt")
            container.database.creativeAssetDao().upsert(
                CreativeAssetEntity(
                    id = id,
                    workspaceId = workspaceId,
                    mediaType = "TRANSCRIPT",
                    title = clean.take(40),
                    prompt = clean,
                    modelId = "gemini-3.8-flash",
                    filePath = file.absolutePath
                )
            )
        }
    }

    fun toggleStarAsset(id: String) {
        viewModelScope.launch {
            val current = container.database.creativeAssetDao().getById(id) ?: return@launch
            container.database.creativeAssetDao().setStarred(id, !current.isStarred)
        }
    }

    fun deleteAsset(id: String) {
        viewModelScope.launch {
            try {
                val target = assets.value.firstOrNull { it.id == id }
                if (target != null && playingFilePath.value == target.filePath) {
                    container.audioMediaHelper.stopPlayback()
                }
                val removedPath = container.database.deleteCreativeAssetRow(id)
                com.example.data.local.deleteManagedMediaFile(container.appContext, removedPath)
            } catch (e: CancellationException) {
                throw e
            }
        }
    }

    companion object {
        fun provideFactory(container: AioContainer): ViewModelProvider.Factory = viewModelFactory {
            initializer { CreativeViewModel(container) }
        }
    }
}
