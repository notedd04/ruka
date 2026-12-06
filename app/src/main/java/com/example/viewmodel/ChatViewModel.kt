package com.example.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.ai.CatalogModel
import com.example.ai.ChatAttachment
import com.example.ai.ChatTurn
import com.example.ai.ConversationContextCompactor
import com.example.ai.GroundingCitation
import com.example.ai.ModelCapability
import com.example.ai.NormalizedChatRequest
import com.example.ai.NormalizedStreamEvent
import com.example.ai.ProviderId
import com.example.core.AioContainer
import com.example.data.local.ConversationEntity
import com.example.data.local.MessageEntity
import com.example.data.local.VoiceNaturalnessMode
import com.example.engine.SpeechTurnResult
import com.example.engine.UniversalVoiceEngine
import com.example.voice.VoiceCallMode
import com.example.voice.VoiceCallPhase
import com.example.voice.VoiceCallUiState
import com.example.voice.VoicePipelineMode
import com.example.voice.VoiceTranscriptTurn
import com.google.firebase.ai.type.LiveSession
import com.google.firebase.ai.type.PublicPreviewAPI
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

@OptIn(ExperimentalCoroutinesApi::class, PublicPreviewAPI::class)
class ChatViewModel(
    private val container: AioContainer
) : ViewModel() {

    private val _activeConversationId = MutableStateFlow<String?>(null)
    val activeConversationId: StateFlow<String?> = _activeConversationId.asStateFlow()

    val conversations: StateFlow<List<ConversationEntity>> =
        container.database.conversationDao().observeAll()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val activeMessages: StateFlow<List<MessageEntity>> = _activeConversationId
        .flatMapLatest { id ->
            if (id == null) flowOf(emptyList())
            else container.database.messageDao().observeByConversation(id)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _selectedModelId = MutableStateFlow("gemini-3.8-flash")
    val selectedModelId: StateFlow<String> = _selectedModelId.asStateFlow()

    private val _selectedProviderId = MutableStateFlow(ProviderId.GEMINI)
    val selectedProviderId: StateFlow<ProviderId> = _selectedProviderId.asStateFlow()

    private val _searchGroundingEnabled = MutableStateFlow(false)
    val searchGroundingEnabled: StateFlow<Boolean> = _searchGroundingEnabled.asStateFlow()

    private val _highThinkingEnabled = MutableStateFlow(false)
    val highThinkingEnabled: StateFlow<Boolean> = _highThinkingEnabled.asStateFlow()

    private val _streamingContent = MutableStateFlow("")
    val streamingContent: StateFlow<String> = _streamingContent.asStateFlow()

    private val _streamingReasoning = MutableStateFlow("")
    val streamingReasoning: StateFlow<String> = _streamingReasoning.asStateFlow()

    private val _isGenerating = MutableStateFlow(false)
    val isGenerating: StateFlow<Boolean> = _isGenerating.asStateFlow()

    private val _chatError = MutableStateFlow<String?>(null)
    val chatError: StateFlow<String?> = _chatError.asStateFlow()

    private val _compactionNotice = MutableStateFlow<String?>(null)
    val compactionNotice: StateFlow<String?> = _compactionNotice.asStateFlow()

    private val _pendingAttachments = MutableStateFlow<List<ChatAttachment>>(emptyList())
    val pendingAttachments: StateFlow<List<ChatAttachment>> = _pendingAttachments.asStateFlow()

    private val _customInstructions = MutableStateFlow("")
    val customInstructions: StateFlow<String> = _customInstructions.asStateFlow()

    private val _includeWorkspaceKnowledge = MutableStateFlow(true)
    val includeWorkspaceKnowledge: StateFlow<Boolean> = _includeWorkspaceKnowledge.asStateFlow()

    private val _isRecordingAudio = MutableStateFlow(false)
    val isRecordingAudio: StateFlow<Boolean> = _isRecordingAudio.asStateFlow()

    private val _transcribedDraft = MutableStateFlow<String?>(null)
    val transcribedDraft: StateFlow<String?> = _transcribedDraft.asStateFlow()

    val voiceCallState: StateFlow<VoiceCallUiState> = container.voiceSessionCoordinator.state

    private val _compareResults = MutableStateFlow<List<Pair<String, String>>>(emptyList())
    val compareResults: StateFlow<List<Pair<String, String>>> = _compareResults.asStateFlow()

    private var activeGenerationJob: Job? = null
    private var activeLiveSession: LiveSession? = null
    private var activeVoiceCallJob: Job? = null
    private var activeVoiceTurnJob: Job? = null

    private var lastVoiceWorkspaceId: String = "default"
    private var lastVoiceSystemPrompt: String = ""
    private var lastVoiceKnowledgeSummary: String = ""
    private var lastVoiceCatalog: List<CatalogModel> = emptyList()
    private var hasRestoredPersistedModel: Boolean = false

    init {
        viewModelScope.launch {
            container.voiceSessionCoordinator.endCallRequests.collect {
                stopVoiceCall()
            }
        }
        viewModelScope.launch {
            container.voiceSessionCoordinator.toggleMuteRequests.collect {
                toggleMuteVoice()
            }
        }
        viewModelScope.launch {
            container.universalVoiceEngine.activeVoiceLabel.collect { label ->
                container.voiceSessionCoordinator.updateState { st ->
                    st.copy(activeVoiceLabel = label)
                }
            }
        }
        viewModelScope.launch {
            container.preferencesStore.preferences.collect { prefs ->
                if (!hasRestoredPersistedModel) {
                    hasRestoredPersistedModel = true
                    if (_activeConversationId.value == null) {
                        _selectedModelId.value = com.example.ai.GeminiFirebaseAdapter.normalizeLegacyModelId(prefs.selectedModelId)
                        _selectedProviderId.value = ProviderId.entries.firstOrNull { it.id == prefs.selectedProviderId }
                            ?: ProviderId.GEMINI
                    }
                }
                container.universalVoiceEngine.setVoiceTuning(prefs.voiceSpeechRate, prefs.voicePitch)
                val geminiNatural = prefs.voiceNaturalnessMode == VoiceNaturalnessMode.GEMINI_NATURAL
                container.voiceSessionCoordinator.updateState { st ->
                    st.copy(
                        voiceNaturalnessMode = prefs.voiceNaturalnessMode,
                        voiceSpeechRate = prefs.voiceSpeechRate,
                        voicePitch = prefs.voicePitch,
                        isUsingGeminiNaturalVoice = geminiNatural,
                        extendedVisuals = prefs.extendedVisuals,
                        themeProfile = prefs.themeProfile
                    )
                }
            }
        }
    }

    fun selectConversation(conversation: ConversationEntity) {
        val normalizedModelId = com.example.ai.GeminiFirebaseAdapter.normalizeLegacyModelId(conversation.modelId)
        val provider = ProviderId.entries.firstOrNull { it.id == conversation.providerId }
            ?: ProviderId.GEMINI
        _activeConversationId.value = conversation.id
        _selectedModelId.value = normalizedModelId
        _selectedProviderId.value = provider
        viewModelScope.launch {
            container.preferencesStore.setSelectedModel(normalizedModelId, provider.id)
        }
        _chatError.value = null
        _compactionNotice.value = null
    }

    fun startNewConversation(workspaceId: String) {
        _activeConversationId.value = null
        _chatError.value = null
        _compactionNotice.value = null
        _streamingContent.value = ""
        _streamingReasoning.value = ""
    }

    fun selectModel(model: CatalogModel) {
        _selectedModelId.value = model.id
        _selectedProviderId.value = model.providerId
        viewModelScope.launch {
            container.preferencesStore.setSelectedModel(model.id, model.providerId.id)
        }
        if (ModelCapability.SEARCH_GROUNDING in model.capabilities && model.id == "gemini-3.8-flash") {
            // Leave grounding user-controlled unless specifically requested
        }
        if (model.id == "gemini-4-argon") _highThinkingEnabled.value = true
    }

    fun toggleSearchGrounding() {
        _searchGroundingEnabled.value = !_searchGroundingEnabled.value
    }

    fun toggleHighThinking() {
        _highThinkingEnabled.value = !_highThinkingEnabled.value
    }

    fun setCustomInstructions(text: String) {
        _customInstructions.value = text
    }

    fun setIncludeWorkspaceKnowledge(enabled: Boolean) {
        _includeWorkspaceKnowledge.value = enabled
    }

    fun addAttachment(attachment: ChatAttachment) {
        _pendingAttachments.value = _pendingAttachments.value + attachment
    }

    fun removeAttachment(index: Int) {
        _pendingAttachments.value = _pendingAttachments.value.toMutableList().apply {
            if (index in indices) removeAt(index)
        }
    }

    fun clearError() {
        _chatError.value = null
    }

    fun consumeTranscribedDraft() {
        _transcribedDraft.value = null
    }

    fun pinConversation(conv: ConversationEntity) {
        viewModelScope.launch {
            container.database.conversationDao().upsert(conv.copy(pinned = !conv.pinned))
        }
    }

    fun renameConversation(conv: ConversationEntity, newTitle: String) {
        viewModelScope.launch {
            container.database.conversationDao().upsert(
                conv.copy(title = newTitle.trim().ifBlank { conv.title }, updatedAtMillis = System.currentTimeMillis())
            )
        }
    }

    fun deleteConversation(id: String) {
        if (_activeConversationId.value == id) {
            activeGenerationJob?.cancel()
            activeGenerationJob = null
            _isGenerating.value = false
            _streamingContent.value = ""
            _streamingReasoning.value = ""
            _activeConversationId.value = null
        }
        viewModelScope.launch {
            container.database.messageDao().deleteByConversation(id)
            container.database.conversationDao().deleteById(id)
        }
    }

    fun sendMessage(
        userText: String,
        workspaceId: String,
        workspaceSystemPrompt: String,
        knowledgeContextSummary: String,
        catalog: List<CatalogModel>
    ) {
        val trimmed = userText.trim()
        val attachments = _pendingAttachments.value
        if (trimmed.isEmpty() && attachments.isEmpty()) return

        val model = resolveEffectiveModel(catalog, attachments)
        activeGenerationJob?.cancel()
        activeGenerationJob = viewModelScope.launch {
            _chatError.value = null
            _isGenerating.value = true
            _streamingContent.value = ""
            _streamingReasoning.value = ""

            val now = System.currentTimeMillis()
            val convId = ensureActiveConversationId(
                workspaceId = workspaceId,
                model = model,
                titleHint = trimmed.take(48).ifBlank { "Multimodal Thread" },
                nowMillis = now
            )

            val userMsg = MessageEntity(
                id = "msg_${UUID.randomUUID().toString().take(10)}",
                conversationId = convId,
                role = "user",
                content = trimmed.ifBlank { "[Sent ${attachments.size} attachment(s)]" },
                providerId = model.providerId.id,
                modelId = model.id,
                attachmentsSummary = attachments.joinToString(", ") { it.name },
                createdAtMillis = now
            )
            container.database.messageDao().upsert(userMsg)
            _pendingAttachments.value = emptyList()

            executeStreamingCompletion(
                convId = convId,
                model = model,
                attachments = attachments,
                workspaceSystemPrompt = workspaceSystemPrompt,
                knowledgeContextSummary = knowledgeContextSummary
            )
        }
    }

    fun regenerateLastResponse(
        workspaceSystemPrompt: String,
        knowledgeContextSummary: String,
        catalog: List<CatalogModel>
    ) {
        val convId = _activeConversationId.value ?: return
        val msgs = activeMessages.value
        val lastUser = msgs.lastOrNull { it.role == "user" } ?: return
        val model = resolveEffectiveModel(catalog, emptyList())

        activeGenerationJob?.cancel()
        activeGenerationJob = viewModelScope.launch {
            container.database.messageDao().deleteAfter(convId, lastUser.createdAtMillis)
            _isGenerating.value = true
            _streamingContent.value = ""
            _streamingReasoning.value = ""
            _chatError.value = null

            executeStreamingCompletion(
                convId = convId,
                model = model,
                attachments = emptyList(),
                workspaceSystemPrompt = workspaceSystemPrompt,
                knowledgeContextSummary = knowledgeContextSummary
            )
        }
    }

    fun editAndResend(
        message: MessageEntity,
        newContent: String,
        workspaceSystemPrompt: String,
        knowledgeContextSummary: String,
        catalog: List<CatalogModel>
    ) {
        val convId = _activeConversationId.value ?: return
        val model = resolveEffectiveModel(catalog, emptyList())
        activeGenerationJob?.cancel()
        activeGenerationJob = viewModelScope.launch {
            container.database.messageDao().deleteAfter(convId, message.createdAtMillis)
            container.database.messageDao().upsert(message.copy(content = newContent.trim()))
            _isGenerating.value = true
            _streamingContent.value = ""
            _streamingReasoning.value = ""
            _chatError.value = null
            executeStreamingCompletion(
                convId = convId,
                model = model,
                attachments = emptyList(),
                workspaceSystemPrompt = workspaceSystemPrompt,
                knowledgeContextSummary = knowledgeContextSummary
            )
        }
    }

    fun stopGeneration() {
        val partialText = _streamingContent.value.trim()
        val partialReasoning = _streamingReasoning.value.trim()
        val convId = _activeConversationId.value
        val provId = _selectedProviderId.value.id
        val modId = _selectedModelId.value
        activeGenerationJob?.cancel()
        activeGenerationJob = null
        _isGenerating.value = false
        _streamingContent.value = ""
        _streamingReasoning.value = ""
        if (partialText.isNotBlank() && convId != null) {
            viewModelScope.launch {
                runCatching {
                    container.database.messageDao().upsert(
                        MessageEntity(
                            id = "msg_${UUID.randomUUID().toString().take(10)}",
                            conversationId = convId,
                            role = "assistant",
                            content = "$partialText\n\n_(Generation stopped)_",
                            reasoningTrace = partialReasoning,
                            providerId = provId,
                            modelId = modId,
                            tokenCount = (partialText.length / 4).coerceAtLeast(1),
                            createdAtMillis = System.currentTimeMillis()
                        )
                    )
                }
            }
        }
    }

    fun runMultiModelComparison(
        prompt: String,
        models: List<CatalogModel>,
        systemPrompt: String
    ) {
        if (prompt.isBlank() || models.isEmpty()) return
        viewModelScope.launch {
            _isGenerating.value = true
            _compareResults.value = emptyList()
            try {
                val results = coroutineScope {
                    models.take(3).map { m ->
                        async {
                            val adapter = container.providerRegistry.get(m.providerId)
                                ?: return@async m.displayName to "Provider adapter unavailable."
                            val acc = StringBuilder()
                            var err: String? = null
                            adapter.streamChat(
                                NormalizedChatRequest(
                                    model = m,
                                    messages = listOf(ChatTurn("user", prompt)),
                                    systemPrompt = systemPrompt
                                )
                            ).collect { ev ->
                                when (ev) {
                                    is NormalizedStreamEvent.Delta -> acc.append(ev.textDelta)
                                    is NormalizedStreamEvent.Completed -> if (acc.isEmpty()) acc.append(ev.fullText)
                                    is NormalizedStreamEvent.Error -> err = ev.message
                                }
                            }
                            m.displayName to (err ?: acc.toString().ifBlank { "No response." })
                        }
                    }.awaitAll()
                }
                _compareResults.value = results
            } catch (e: CancellationException) {
                throw e
            } finally {
                _isGenerating.value = false
            }
        }
    }

    fun setVoiceNaturalnessMode(mode: VoiceNaturalnessMode) {
        viewModelScope.launch {
            container.preferencesStore.setVoiceNaturalnessMode(mode)
        }
    }

    fun setVoiceTuning(rate: Float, pitch: Float) {
        container.universalVoiceEngine.setVoiceTuning(rate, pitch)
        viewModelScope.launch {
            container.preferencesStore.setVoiceTuning(rate, pitch)
        }
    }

    fun toggleVoiceNaturalnessMode() {
        viewModelScope.launch {
            val prefs = container.preferencesStore.preferences.first()
            val allModes = VoiceNaturalnessMode.entries
            val next = allModes[(allModes.indexOf(prefs.voiceNaturalnessMode) + 1) % allModes.size]
            container.preferencesStore.setVoiceNaturalnessMode(next)
        }
    }

    fun loadDeviceVoices() {
        viewModelScope.launch {
            container.universalVoiceEngine.ensureTtsReady()
        }
    }

    fun selectDeviceVoice(voiceName: String) {
        container.universalVoiceEngine.selectVoiceByName(voiceName)
    }

    fun installSystemVoicesIntent(): android.content.Intent =
        container.universalVoiceEngine.installTtsDataIntent()

    fun auditionActiveVoice(sampleText: String = "AIO Mobile acoustic check. Neural voice pipeline is ready.") {
        viewModelScope.launch {
            val prefs = container.preferencesStore.preferences.first()
            container.universalVoiceEngine.stopSpeaking()
            container.audioMediaHelper.stopPlayback()
            val playedCloud = speakCloudAudioIfSelected(
                cleanSpeech = sampleText,
                mode = prefs.voiceNaturalnessMode,
                awaitPlayback = false
            )
            if (!playedCloud) {
                container.universalVoiceEngine.auditionVoice(sampleText)
            }
        }
    }

    fun speakMessageTts(text: String) {
        viewModelScope.launch {
            _chatError.value = null
            val clean = UniversalVoiceEngine.sanitizeSpeechText(text).take(1500)
            if (clean.isBlank()) return@launch
            val prefs = container.preferencesStore.preferences.first()
            val playedCloud = speakCloudAudioIfSelected(
                cleanSpeech = clean,
                mode = prefs.voiceNaturalnessMode,
                awaitPlayback = false
            )
            if (!playedCloud) {
                speakViaDeviceNeural(clean)
            }
        }
    }

    private suspend fun speakCloudAudioIfSelected(
        cleanSpeech: String,
        mode: VoiceNaturalnessMode,
        awaitPlayback: Boolean
    ): Boolean {
        val audioBytes: ByteArray? = when (mode) {
            VoiceNaturalnessMode.AUTO_NEURAL_DEVICE -> null
            VoiceNaturalnessMode.GEMINI_NATURAL ->
                container.geminiAdapter.synthesizeSpeech(cleanSpeech).getOrNull()
            VoiceNaturalnessMode.OPENAI_TTS ->
                container.openAiAdapter.synthesizeSpeechWithOpenAi(cleanSpeech).getOrNull()
        }
        if (audioBytes == null || audioBytes.isEmpty()) return false
        return if (awaitPlayback) {
            container.audioMediaHelper.playAudioBytesAndAwait(audioBytes).isSuccess
        } else {
            container.audioMediaHelper.playAudioBytes(audioBytes).isSuccess
        }
    }

    private suspend fun speakViaDeviceNeural(cleanText: String) {
        val ok = container.universalVoiceEngine.ensureTtsReady()
        if (ok) {
            container.universalVoiceEngine.speakSentenceAndAwait(cleanText)
        } else {
            val res = container.geminiAdapter.synthesizeSpeech(cleanText)
            res.fold(
                onSuccess = { audio -> container.audioMediaHelper.playAudioBytes(audio) },
                onFailure = { _chatError.value = "Speech playback unavailable on this device." }
            )
        }
    }

    private suspend fun transcribeAudioWithFallbacks(wavBytes: ByteArray): Result<String> {
        val geminiRes = container.geminiAdapter.transcribeAudio(wavBytes)
        if (geminiRes.isSuccess) return geminiRes

        val openAiKey = container.keyVault.getKey(com.example.core.security.SecretProviderKey.OPENAI)
        if (openAiKey.isNotBlank()) {
            val whisperRes = container.openAiAdapter.transcribeAudioWithOpenAi(wavBytes)
            if (whisperRes.isSuccess) return whisperRes
        }

        return geminiRes
    }

    fun startMicRecording() {
        try {
            container.audioMediaHelper.startMicCapture()
            _isRecordingAudio.value = true
            _chatError.value = null
        } catch (e: Exception) {
            _chatError.value = "Microphone capture failed: ${e.localizedMessage}"
        }
    }

    fun stopMicAndTranscribe() {
        _isRecordingAudio.value = false
        val wavBytes = container.audioMediaHelper.stopMicCaptureAsWav()
        if (wavBytes.size <= 44) return
        viewModelScope.launch {
            _isGenerating.value = true
            val res = transcribeAudioWithFallbacks(wavBytes)
            _isGenerating.value = false
            res.fold(
                onSuccess = { text -> _transcribedDraft.value = text },
                onFailure = { err -> _chatError.value = "Transcription failed: ${err.localizedMessage}" }
            )
        }
    }

    fun setVoiceCallMinimized(minimized: Boolean) {
        container.voiceSessionCoordinator.updateState {
            if (!it.isOpen) it else it.copy(isMinimized = minimized)
        }
        viewModelScope.launch {
            val prefs = container.preferencesStore.preferences.first()
            container.voiceSessionCoordinator.syncOverlayService(prefs.systemOverlayEnabled)
        }
    }

    fun toggleMuteVoice() {
        val current = voiceCallState.value
        if (!current.isOpen) return
        val nextMuted = !current.isMuted
        container.universalVoiceEngine.setContinuousMicMuted(nextMuted)
        container.voiceSessionCoordinator.updateState {
            it.copy(
                isMuted = nextMuted,
                amplitude = if (nextMuted) 0f else it.amplitude,
                liveUserPartial = if (nextMuted) "Microphone muted" else ""
            )
        }
        viewModelScope.launch {
            val prefs = container.preferencesStore.preferences.first()
            container.voiceSessionCoordinator.syncOverlayService(prefs.systemOverlayEnabled)
        }
    }

    fun selectVoicePipeline(pipeline: VoicePipelineMode) {
        container.voiceSessionCoordinator.updateState {
            it.copy(pipelineMode = pipeline, errorMessage = null)
        }
        if (voiceCallState.value.isOpen) {
            startVoiceCall(
                workspaceId = lastVoiceWorkspaceId,
                workspaceSystemPrompt = lastVoiceSystemPrompt,
                knowledgeContextSummary = lastVoiceKnowledgeSummary,
                catalog = lastVoiceCatalog,
                forceUniversalMode = pipeline == VoicePipelineMode.CONTINUOUS_VAD || pipeline == VoicePipelineMode.MANUAL_HOLD
            )
        }
    }

    fun startVoiceCall(
        workspaceId: String,
        workspaceSystemPrompt: String,
        knowledgeContextSummary: String,
        catalog: List<CatalogModel>,
        forceUniversalMode: Boolean = false
    ) {
        lastVoiceWorkspaceId = workspaceId
        lastVoiceSystemPrompt = workspaceSystemPrompt
        lastVoiceKnowledgeSummary = knowledgeContextSummary
        lastVoiceCatalog = catalog

        val selected = resolveEffectiveModel(catalog, emptyList())
        val requestedPipeline = when {
            forceUniversalMode -> VoicePipelineMode.CONTINUOUS_VAD
            selected.id == "gemini-3.8-live" -> VoicePipelineMode.GEMINI_LIVE_VERIFIED
            selected.id == "gemini-live-2.5-flash-preview" -> VoicePipelineMode.GEMINI_LIVE_EXPERIMENTAL
            else -> voiceCallState.value.pipelineMode.let {
                if (it == VoicePipelineMode.MANUAL_HOLD) VoicePipelineMode.MANUAL_HOLD else VoicePipelineMode.CONTINUOUS_VAD
            }
        }
        val useGeminiLive = requestedPipeline == VoicePipelineMode.GEMINI_LIVE_VERIFIED ||
            requestedPipeline == VoicePipelineMode.GEMINI_LIVE_EXPERIMENTAL

        activeVoiceTurnJob?.cancel()
        activeVoiceCallJob?.cancel()
        val previousSession = activeLiveSession
        activeLiveSession = null
        if (previousSession != null) {
            viewModelScope.launch { runCatching { previousSession.close() } }
        }
        container.universalVoiceEngine.stopListening()
        container.universalVoiceEngine.stopSpeaking()
        container.universalVoiceEngine.setContinuousMicMuted(false)
        container.universalVoiceEngine.setContinuousBotSpeaking(false)
        container.audioMediaHelper.stopPlayback()

        container.voiceSessionCoordinator.updateState { prev ->
            prev.copy(
                isOpen = true,
                isMinimized = false,
                mode = if (useGeminiLive) VoiceCallMode.GEMINI_LIVE else VoiceCallMode.UNIVERSAL,
                pipelineMode = requestedPipeline,
                phase = VoiceCallPhase.CONNECTING,
                modelName = when (requestedPipeline) {
                    VoicePipelineMode.GEMINI_LIVE_VERIFIED -> "Gemini 3.8 Live"
                    VoicePipelineMode.GEMINI_LIVE_EXPERIMENTAL -> "Gemini Live 2.5 Preview"
                    else -> selected.displayName
                },
                isMuted = false,
                liveUserPartial = "",
                currentReplyPartial = "",
                errorMessage = null,
                isFallbackCaptureActive = false
            )
        }

        viewModelScope.launch {
            val prefs = container.preferencesStore.preferences.first()
            container.voiceSessionCoordinator.syncOverlayService(prefs.systemOverlayEnabled)
        }

        if (useGeminiLive) {
            val liveModelId = if (requestedPipeline == VoicePipelineMode.GEMINI_LIVE_EXPERIMENTAL) {
                "gemini-live-2.5-flash-preview"
            } else {
                "gemini-3.8-live"
            }
            activeVoiceCallJob = viewModelScope.launch {
                val sessionRes = container.geminiAdapter.startLiveVoiceSession(liveModelId)
                sessionRes.fold(
                    onSuccess = { session ->
                        activeLiveSession = session
                        container.voiceSessionCoordinator.updateState {
                            it.copy(phase = VoiceCallPhase.LISTENING, amplitude = 0.25f)
                        }
                        try {
                            session.startAudioConversation()
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            // Auto-fallback to zero-chime continuous VAD if Live audio drops
                            container.voiceSessionCoordinator.updateState {
                                it.copy(
                                    mode = VoiceCallMode.UNIVERSAL,
                                    pipelineMode = VoicePipelineMode.CONTINUOUS_VAD,
                                    modelName = selected.displayName,
                                    errorMessage = null
                                )
                            }
                            runUniversalVoiceSession(
                                model = selected,
                                workspaceId = workspaceId,
                                workspaceSystemPrompt = workspaceSystemPrompt,
                                knowledgeContextSummary = knowledgeContextSummary,
                                pipeline = VoicePipelineMode.CONTINUOUS_VAD
                            )
                        }
                    },
                    onFailure = {
                        // Seamless fallback to zero-chime continuous VAD so user is never blocked
                        container.voiceSessionCoordinator.updateState {
                            it.copy(
                                mode = VoiceCallMode.UNIVERSAL,
                                pipelineMode = VoicePipelineMode.CONTINUOUS_VAD,
                                modelName = selected.displayName,
                                errorMessage = null
                            )
                        }
                        runUniversalVoiceSession(
                            model = selected,
                            workspaceId = workspaceId,
                            workspaceSystemPrompt = workspaceSystemPrompt,
                            knowledgeContextSummary = knowledgeContextSummary,
                            pipeline = VoicePipelineMode.CONTINUOUS_VAD
                        )
                    }
                )
            }
        } else {
            activeVoiceCallJob = viewModelScope.launch {
                runUniversalVoiceSession(
                    model = selected,
                    workspaceId = workspaceId,
                    workspaceSystemPrompt = workspaceSystemPrompt,
                    knowledgeContextSummary = knowledgeContextSummary,
                    pipeline = requestedPipeline
                )
            }
        }
    }

    fun interruptVoiceAndListen() {
        val state = voiceCallState.value
        if (!state.isOpen) return
        if (state.mode == VoiceCallMode.GEMINI_LIVE) {
            startVoiceCall(
                workspaceId = lastVoiceWorkspaceId,
                workspaceSystemPrompt = lastVoiceSystemPrompt,
                knowledgeContextSummary = lastVoiceKnowledgeSummary,
                catalog = lastVoiceCatalog,
                forceUniversalMode = false
            )
            return
        }

        activeVoiceTurnJob?.cancel()
        activeVoiceTurnJob = null
        container.universalVoiceEngine.stopSpeaking()
        container.universalVoiceEngine.setContinuousBotSpeaking(false)
        container.audioMediaHelper.stopPlayback()

        if (state.pipelineMode == VoicePipelineMode.CONTINUOUS_VAD) {
            container.voiceSessionCoordinator.updateState {
                it.copy(
                    phase = VoiceCallPhase.LISTENING,
                    currentReplyPartial = "",
                    liveUserPartial = if (it.isMuted) "Microphone muted" else "",
                    errorMessage = null
                )
            }
            return
        }

        container.universalVoiceEngine.stopListening()
        if (state.phase == VoiceCallPhase.SPEAKING ||
            state.phase == VoiceCallPhase.THINKING ||
            state.phase == VoiceCallPhase.ERROR
        ) {
            val selected = resolveEffectiveModel(lastVoiceCatalog, emptyList())
            activeVoiceCallJob?.cancel()
            activeVoiceCallJob = viewModelScope.launch {
                runUniversalVoiceSession(
                    model = selected,
                    workspaceId = lastVoiceWorkspaceId,
                    workspaceSystemPrompt = lastVoiceSystemPrompt,
                    knowledgeContextSummary = lastVoiceKnowledgeSummary,
                    pipeline = state.pipelineMode
                )
            }
        }
    }

    fun triggerFallbackVoiceRecording(finishAndSend: Boolean) {
        if (!finishAndSend) {
            try {
                container.audioMediaHelper.startMicCapture()
                container.voiceSessionCoordinator.updateState {
                    it.copy(
                        isFallbackCaptureActive = true,
                        phase = VoiceCallPhase.LISTENING,
                        liveUserPartial = "Recording audio turn... tap Send when done."
                    )
                }
            } catch (e: Exception) {
                container.voiceSessionCoordinator.updateState {
                    it.copy(phase = VoiceCallPhase.ERROR, errorMessage = e.localizedMessage)
                }
            }
        } else {
            val wav = container.audioMediaHelper.stopMicCaptureAsWav()
            container.voiceSessionCoordinator.updateState {
                it.copy(
                    isFallbackCaptureActive = false,
                    phase = VoiceCallPhase.THINKING,
                    liveUserPartial = "Transcribing audio..."
                )
            }
            if (wav.size <= 44) {
                container.voiceSessionCoordinator.updateState {
                    it.copy(phase = VoiceCallPhase.LISTENING, liveUserPartial = "")
                }
                return
            }
            viewModelScope.launch {
                val transcribed = transcribeAudioWithFallbacks(wav)
                transcribed.fold(
                    onSuccess = { text ->
                        val clean = text.trim()
                        if (clean.isNotBlank()) {
                            val selected = resolveEffectiveModel(lastVoiceCatalog, emptyList())
                            executeSingleVoiceTurn(
                                userSpokenText = clean,
                                model = selected,
                                workspaceId = lastVoiceWorkspaceId,
                                workspaceSystemPrompt = lastVoiceSystemPrompt,
                                knowledgeContextSummary = lastVoiceKnowledgeSummary
                            )
                        } else {
                            container.voiceSessionCoordinator.updateState {
                                it.copy(phase = VoiceCallPhase.LISTENING, liveUserPartial = "")
                            }
                        }
                    },
                    onFailure = { err ->
                        container.voiceSessionCoordinator.updateState {
                            it.copy(
                                phase = VoiceCallPhase.ERROR,
                                errorMessage = err.localizedMessage ?: "Audio transcription failed."
                            )
                        }
                    }
                )
            }
        }
    }

    fun stopVoiceCall() {
        activeVoiceTurnJob?.cancel()
        activeVoiceTurnJob = null
        activeVoiceCallJob?.cancel()
        activeVoiceCallJob = null
        runCatching { container.audioMediaHelper.stopMicCaptureAsWav() }
        container.audioMediaHelper.stopPlayback()
        container.universalVoiceEngine.stopListening()
        container.universalVoiceEngine.stopSpeaking()
        viewModelScope.launch {
            runCatching { activeLiveSession?.close() }
            activeLiveSession = null
        }
        container.voiceSessionCoordinator.setState(VoiceCallUiState())
        container.voiceSessionCoordinator.syncOverlayService(false)
    }

    private suspend fun runUniversalVoiceSession(
        model: CatalogModel,
        workspaceId: String,
        workspaceSystemPrompt: String,
        knowledgeContextSummary: String,
        pipeline: VoicePipelineMode = VoicePipelineMode.CONTINUOUS_VAD
    ) = coroutineScope {
        val voiceEngine = container.universalVoiceEngine
        voiceEngine.ensureTtsReady()

        val partialObserver = launch {
            voiceEngine.partialText.collect { partial ->
                container.voiceSessionCoordinator.updateState { state ->
                    if (state.phase == VoiceCallPhase.LISTENING) state.copy(liveUserPartial = partial) else state
                }
            }
        }
        val rmsObserver = launch {
            voiceEngine.rmsLevel.collect { level ->
                container.voiceSessionCoordinator.updateState { state ->
                    if (state.phase == VoiceCallPhase.LISTENING && !state.isMuted) state.copy(amplitude = level) else state
                }
            }
        }
        val speakingObserver = launch {
            voiceEngine.isSpeaking.collect { speaking ->
                voiceEngine.setContinuousBotSpeaking(speaking)
                container.voiceSessionCoordinator.updateState { state ->
                    if (speaking && state.phase != VoiceCallPhase.IDLE) {
                        state.copy(phase = VoiceCallPhase.SPEAKING, amplitude = 0.65f)
                    } else state
                }
            }
        }

        try {
            if (pipeline == VoicePipelineMode.MANUAL_HOLD) {
                container.voiceSessionCoordinator.updateState {
                    it.copy(
                        phase = VoiceCallPhase.LISTENING,
                        isFallbackCaptureActive = false,
                        errorMessage = null,
                        liveUserPartial = "Tap the center orb to speak a turn."
                    )
                }
                return@coroutineScope
            }

            // Primary continuous zero-chime mic path: single persistent AudioRecord PCM VAD session
            val vadChannel = voiceEngine.startContinuousVadSession()
            var fellBackToDeviceSpeech = false
            if (vadChannel != null) {
                container.voiceSessionCoordinator.updateState {
                    it.copy(
                        phase = VoiceCallPhase.LISTENING,
                        liveUserPartial = "",
                        currentReplyPartial = "",
                        errorMessage = null
                    )
                }
                var consecutiveSttFailures = 0
                for (wavBytes in vadChannel) {
                    if (!isActive) break
                    if (voiceCallState.value.isMuted) continue

                    container.voiceSessionCoordinator.updateState {
                        it.copy(
                            phase = VoiceCallPhase.THINKING,
                            liveUserPartial = "Transcribing speech..."
                        )
                    }
                    val transcribed = transcribeAudioWithFallbacks(wavBytes)
                    val clean = transcribed.getOrNull()?.trim().orEmpty()
                    if (clean.isNotBlank()) {
                        consecutiveSttFailures = 0
                        voiceEngine.setContinuousBotSpeaking(true)
                        try {
                            executeSingleVoiceTurn(
                                userSpokenText = clean,
                                model = model,
                                workspaceId = workspaceId,
                                workspaceSystemPrompt = workspaceSystemPrompt,
                                knowledgeContextSummary = knowledgeContextSummary
                            )
                        } finally {
                            voiceEngine.setContinuousBotSpeaking(false)
                        }
                    } else if (transcribed.isFailure) {
                        consecutiveSttFailures++
                        if (voiceEngine.isOnDeviceSpeechAvailable()) {
                            // Seamlessly hand off to Android on-device SpeechRecognizer so voice turns aren't silently dropped
                            fellBackToDeviceSpeech = true
                            voiceEngine.stopContinuousVadSession()
                            container.voiceSessionCoordinator.updateState { st ->
                                st.copy(
                                    phase = VoiceCallPhase.LISTENING,
                                    liveUserPartial = "Switched to on-device speech recognition"
                                )
                            }
                            break
                        } else if (consecutiveSttFailures >= 1) {
                            val errText = transcribed.exceptionOrNull()?.localizedMessage
                                ?: "Cloud speech transcription unavailable. Add a Gemini/OpenAI key in Setup or use Manual mode."
                            voiceEngine.stopContinuousVadSession()
                            container.voiceSessionCoordinator.updateState { st ->
                                st.copy(
                                    phase = VoiceCallPhase.ERROR,
                                    errorMessage = errText
                                )
                            }
                            return@coroutineScope
                        }
                    }
                    if (isActive && !fellBackToDeviceSpeech) {
                        container.voiceSessionCoordinator.updateState { st ->
                            st.copy(
                                phase = VoiceCallPhase.LISTENING,
                                liveUserPartial = if (st.isMuted) "Microphone muted" else "",
                                currentReplyPartial = ""
                            )
                        }
                    }
                }
                if (!fellBackToDeviceSpeech) return@coroutineScope
            }

            // Graceful fallback if AudioRecord could not initialize
            if (!voiceEngine.isOnDeviceSpeechAvailable()) {
                container.voiceSessionCoordinator.updateState {
                    it.copy(
                        phase = VoiceCallPhase.LISTENING,
                        isFallbackCaptureActive = false,
                        errorMessage = null,
                        liveUserPartial = "Tap the orb to record a voice turn."
                    )
                }
                return@coroutineScope
            }

            var silentTurns = 0
            while (isActive) {
                if (voiceCallState.value.isMuted) {
                    delay(200L)
                    continue
                }
                container.voiceSessionCoordinator.updateState {
                    it.copy(
                        phase = VoiceCallPhase.LISTENING,
                        liveUserPartial = "",
                        currentReplyPartial = "",
                        errorMessage = null
                    )
                }

                when (val speech = voiceEngine.listenSingleTurn()) {
                    is SpeechTurnResult.RecoverableSilence -> {
                        silentTurns++
                        delay(if (silentTurns > 3) 450L else 220L)
                    }
                    is SpeechTurnResult.Failure -> {
                        container.voiceSessionCoordinator.updateState {
                            it.copy(
                                phase = VoiceCallPhase.ERROR,
                                errorMessage = speech.message
                            )
                        }
                        break
                    }
                    is SpeechTurnResult.FinalText -> {
                        silentTurns = 0
                        executeSingleVoiceTurn(
                            userSpokenText = speech.text,
                            model = model,
                            workspaceId = workspaceId,
                            workspaceSystemPrompt = workspaceSystemPrompt,
                            knowledgeContextSummary = knowledgeContextSummary
                        )
                    }
                }
            }
        } finally {
            partialObserver.cancel()
            rmsObserver.cancel()
            speakingObserver.cancel()
            voiceEngine.setContinuousBotSpeaking(false)
            voiceEngine.stopListening()
        }
    }

    private suspend fun executeSingleVoiceTurn(
        userSpokenText: String,
        model: CatalogModel,
        workspaceId: String,
        workspaceSystemPrompt: String,
        knowledgeContextSummary: String
    ) = coroutineScope {
        val now = System.currentTimeMillis()
        val convId = ensureActiveConversationId(
            workspaceId = workspaceId,
            model = model,
            titleHint = "Voice: ${userSpokenText.take(40)}",
            nowMillis = now
        )

        val userTurn = VoiceTranscriptTurn(isUser = true, text = userSpokenText, timestampMillis = now)
        container.voiceSessionCoordinator.updateState {
            it.copy(
                phase = VoiceCallPhase.THINKING,
                liveUserPartial = "",
                currentReplyPartial = "",
                transcriptTurns = (it.transcriptTurns + userTurn).takeLast(40)
            )
        }

        container.database.messageDao().upsert(
            MessageEntity(
                id = "msg_${UUID.randomUUID().toString().take(10)}",
                conversationId = convId,
                role = "user",
                content = userSpokenText,
                providerId = model.providerId.id,
                modelId = model.id,
                createdAtMillis = now
            )
        )

        val rawHistory = container.database.messageDao().listByConversation(convId)
            .map { ChatTurn(if (it.role == "assistant") "assistant" else "user", it.content) }

        val voicePrompt = buildString {
            append("You are an external intelligence model (${model.displayName}) in a live spoken conversation inside AIO Mobile.")
            append("\nKeep replies concise, natural, clear, and conversational for spoken playback unless detailed structure is requested.")
            append(toolSchemaPromptSuffix())
            if (workspaceSystemPrompt.isNotBlank()) append("\n\nWorkspace Context:\n$workspaceSystemPrompt")
            if (_customInstructions.value.isNotBlank()) append("\n\nUser Instructions:\n${_customInstructions.value}")
            if (_includeWorkspaceKnowledge.value && knowledgeContextSummary.isNotBlank()) {
                append("\n\nPinned Workspace Knowledge:\n$knowledgeContextSummary")
            }
        }

        val compactedHistory = ConversationContextCompactor.compactForRequest(
            messages = rawHistory,
            systemPrompt = voicePrompt,
            model = model,
            maxRecentTurns = 8
        ).turns

        val adapter = container.providerRegistry.get(model.providerId)
        if (adapter == null) {
            container.voiceSessionCoordinator.updateState {
                it.copy(phase = VoiceCallPhase.ERROR, errorMessage = "Provider unavailable for ${model.displayName}")
            }
            return@coroutineScope
        }

        val prefs = container.preferencesStore.preferences.first()
        val voiceMode = prefs.voiceNaturalnessMode
        val streamSentenceToDevice = voiceMode == VoiceNaturalnessMode.AUTO_NEURAL_DEVICE

        val sentenceChannel = Channel<String>(Channel.UNLIMITED)
        val ttsSpeakerJob = if (streamSentenceToDevice) {
            launch {
                for (sentence in sentenceChannel) {
                    if (!isActive) break
                    container.voiceSessionCoordinator.updateState {
                        it.copy(phase = VoiceCallPhase.SPEAKING, amplitude = 0.72f)
                    }
                    container.universalVoiceEngine.speakSentenceAndAwait(sentence)
                }
            }
        } else null

        val fullBuffer = StringBuilder()
        val pendingSpeech = StringBuilder()
        var streamError: String? = null

        activeVoiceTurnJob = coroutineContext[Job]
        try {
            adapter.streamChat(
                NormalizedChatRequest(
                    model = model,
                    messages = compactedHistory,
                    systemPrompt = voicePrompt,
                    enableSearchGrounding = _searchGroundingEnabled.value,
                    enableHighThinking = false,
                    allowPaidFallback = false
                )
            ).collect { ev ->
                when (ev) {
                    is NormalizedStreamEvent.Delta -> {
                        fullBuffer.append(ev.textDelta)
                        pendingSpeech.append(ev.textDelta)
                        container.voiceSessionCoordinator.updateState {
                            it.copy(currentReplyPartial = fullBuffer.toString())
                        }

                        if (streamSentenceToDevice) {
                            val bufferedText = pendingSpeech.toString()
                            val boundaryIdx = findSentenceBoundary(bufferedText)
                            if (boundaryIdx > 0) {
                                val readySentence = bufferedText.substring(0, boundaryIdx).trim()
                                val remainder = bufferedText.substring(boundaryIdx)
                                pendingSpeech.clear()
                                pendingSpeech.append(remainder)
                                if (readySentence.isNotBlank() && !readySentence.contains("```")) {
                                    sentenceChannel.trySend(readySentence)
                                }
                            }
                        }
                    }
                    is NormalizedStreamEvent.Completed -> {
                        if (fullBuffer.isEmpty()) {
                            fullBuffer.append(ev.fullText)
                            pendingSpeech.append(ev.fullText)
                        }
                    }
                    is NormalizedStreamEvent.Error -> {
                        streamError = ev.message
                    }
                }
            }

            if (streamSentenceToDevice) {
                val tail = pendingSpeech.toString().trim()
                if (tail.isNotBlank()) {
                    sentenceChannel.trySend(tail)
                }
                sentenceChannel.close()
            } else {
                sentenceChannel.close()
            }

            val replyText = fullBuffer.toString().trim()
            if (replyText.isNotBlank()) {
                container.database.messageDao().upsert(
                    MessageEntity(
                        id = "msg_${UUID.randomUUID().toString().take(10)}",
                        conversationId = convId,
                        role = "assistant",
                        content = replyText,
                        providerId = model.providerId.id,
                        modelId = model.id,
                        createdAtMillis = System.currentTimeMillis()
                    )
                )
                val assistantTurn = VoiceTranscriptTurn(isUser = false, text = replyText)
                container.voiceSessionCoordinator.updateState {
                    it.copy(
                        currentReplyPartial = "",
                        transcriptTurns = (it.transcriptTurns + assistantTurn).takeLast(40)
                    )
                }

                if (!streamSentenceToDevice) {
                    val cleanSpeech = UniversalVoiceEngine.sanitizeSpeechText(replyText).take(1400)
                    if (cleanSpeech.isNotBlank()) {
                        container.voiceSessionCoordinator.updateState {
                            it.copy(phase = VoiceCallPhase.SPEAKING, amplitude = 0.78f)
                        }
                        val playedCloud = speakCloudAudioIfSelected(
                            cleanSpeech = cleanSpeech,
                            mode = voiceMode,
                            awaitPlayback = true
                        )
                        if (!playedCloud && isActive) {
                            container.universalVoiceEngine.speakSentenceAndAwait(cleanSpeech)
                        }
                    }
                }
            } else if (streamError != null) {
                container.voiceSessionCoordinator.updateState {
                    it.copy(phase = VoiceCallPhase.ERROR, errorMessage = streamError)
                }
            }

            ttsSpeakerJob?.join()
        } catch (e: CancellationException) {
            sentenceChannel.close()
            ttsSpeakerJob?.cancel()
            throw e
        } finally {
            activeVoiceTurnJob = null
        }
    }

    private fun findSentenceBoundary(text: String): Int {
        if (text.contains("```")) return -1
        for (i in 18 until text.length - 1) {
            val ch = text[i]
            val next = text[i + 1]
            if ((ch == '.' || ch == '!' || ch == '?' || ch == '\n') && next.isWhitespace()) {
                return i + 1
            }
        }
        return -1
    }

    fun exportConversationMarkdown(conv: ConversationEntity, messages: List<MessageEntity>): String =
        buildString {
            append("# ${conv.title}\n")
            append("- Provider: ${conv.providerId} | Model: ${conv.modelId}\n")
            append("- Workspace ID: ${conv.workspaceId}\n\n---\n\n")
            messages.forEach { msg ->
                append("### ${msg.role.uppercase()} (${msg.modelId})\n\n")
                if (msg.reasoningTrace.isNotBlank()) {
                    append("> Reasoning: ${msg.reasoningTrace}\n\n")
                }
                append("${msg.content}\n\n")
            }
        }

    private suspend fun ensureActiveConversationId(
        workspaceId: String,
        model: CatalogModel,
        titleHint: String,
        nowMillis: Long
    ): String {
        val existing = _activeConversationId.value
        if (existing != null) return existing
        val newId = "conv_${UUID.randomUUID().toString().take(10)}"
        _activeConversationId.value = newId
        container.database.conversationDao().upsert(
            ConversationEntity(
                id = newId,
                workspaceId = workspaceId,
                title = titleHint,
                pinned = false,
                providerId = model.providerId.id,
                modelId = model.id,
                createdAtMillis = nowMillis,
                updatedAtMillis = nowMillis
            )
        )
        return newId
    }

    private suspend fun executeStreamingCompletion(
        convId: String,
        model: CatalogModel,
        attachments: List<ChatAttachment>,
        workspaceSystemPrompt: String,
        knowledgeContextSummary: String
    ) {
        try {
            val rawHistory = container.database.messageDao().listByConversation(convId)
                .map { ChatTurn(if (it.role == "assistant") "assistant" else "user", it.content) }

            val systemPrompt = buildString {
                append("You are an external intelligence model (${model.displayName}) operating inside AIO Mobile. Do not claim to be AIO itself.")
                append(toolSchemaPromptSuffix())
                if (workspaceSystemPrompt.isNotBlank()) append("\n\nWorkspace Context:\n$workspaceSystemPrompt")
                if (_customInstructions.value.isNotBlank()) append("\n\nUser Instructions:\n${_customInstructions.value}")
                if (_includeWorkspaceKnowledge.value && knowledgeContextSummary.isNotBlank()) {
                    append("\n\nPinned Workspace Knowledge:\n$knowledgeContextSummary")
                }
            }

            val compacted = ConversationContextCompactor.compactForRequest(
                messages = rawHistory,
                systemPrompt = systemPrompt,
                model = model,
                maxRecentTurns = 8
            )
            _compactionNotice.value = if (compacted.summarizedTurnCount > 0) {
                "Sliding window active · ${compacted.summarizedTurnCount} earlier messages summarized (~${compacted.estimatedInputTokens} tok)"
            } else {
                null
            }

            val adapter = container.providerRegistry.get(model.providerId)
                ?: throw IllegalStateException("Adapter not registered for ${model.providerId.displayName}")

            val request = NormalizedChatRequest(
                model = model,
                messages = compacted.turns,
                systemPrompt = systemPrompt,
                attachments = attachments,
                enableSearchGrounding = _searchGroundingEnabled.value,
                enableHighThinking = _highThinkingEnabled.value,
                allowPaidFallback = false
            )

            val contentAcc = StringBuilder()
            val reasoningAcc = StringBuilder()
            var finalContent = ""
            var finalReasoning = ""
            var citations: List<GroundingCitation> = emptyList()
            var tokenEstimate = 0
            var receivedError = false

            adapter.streamChat(request).collect { event ->
                when (event) {
                    is NormalizedStreamEvent.Delta -> {
                        if (event.textDelta.isNotEmpty()) {
                            contentAcc.append(event.textDelta)
                            _streamingContent.value = contentAcc.toString()
                        }
                        if (event.reasoningDelta.isNotEmpty()) {
                            reasoningAcc.append(event.reasoningDelta)
                            _streamingReasoning.value = reasoningAcc.toString()
                        }
                    }
                    is NormalizedStreamEvent.Completed -> {
                        finalContent = event.fullText.ifBlank { contentAcc.toString() }
                        finalReasoning = event.reasoningTrace.ifBlank { reasoningAcc.toString() }
                        citations = event.citations
                        tokenEstimate = event.estimatedTokens
                    }
                    is NormalizedStreamEvent.Error -> {
                        receivedError = true
                        _chatError.value = event.message
                    }
                }
            }

            if (finalContent.isBlank() && contentAcc.isNotBlank()) {
                finalContent = contentAcc.toString()
                finalReasoning = reasoningAcc.toString()
            }

            if (finalContent.isNotBlank()) {
                val citationsJson = JSONArray().apply {
                    citations.forEach { c ->
                        put(JSONObject().apply {
                            put("title", c.title)
                            put("url", c.url)
                        })
                    }
                }.toString()

                container.database.messageDao().upsert(
                    MessageEntity(
                        id = "msg_${UUID.randomUUID().toString().take(10)}",
                        conversationId = convId,
                        role = "assistant",
                        content = finalContent,
                        reasoningTrace = finalReasoning,
                        providerId = model.providerId.id,
                        modelId = model.id,
                        citationsJson = citationsJson,
                        tokenCount = tokenEstimate.coerceAtLeast((finalContent.length / 4).coerceAtLeast(1)),
                        createdAtMillis = System.currentTimeMillis()
                    )
                )
                val conv = conversations.value.firstOrNull { it.id == convId }
                if (conv != null) {
                    container.database.conversationDao().upsert(
                        conv.copy(
                            providerId = model.providerId.id,
                            modelId = model.id,
                            updatedAtMillis = System.currentTimeMillis()
                        )
                    )
                }
            } else if (!receivedError) {
                _chatError.value = "${model.displayName} returned an empty response. Please retry or switch models."
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _chatError.value = e.localizedMessage ?: "Failed to generate response."
        } finally {
            _isGenerating.value = false
            _streamingContent.value = ""
            _streamingReasoning.value = ""
        }
    }

    private fun toolSchemaPromptSuffix(): String =
        "\n\nTools (use ONLY when explicitly requested): " +
            "Calendar ```aio-action {\"type\":\"add_calendar_event\",\"title\":\"\",\"startIso\":\"2026-11-23T10:00\",\"durationMinutes\":60,\"location\":\"\"}```, " +
            "Alarm ```aio-action {\"type\":\"set_alarm\",\"hour\":7,\"minute\":30,\"message\":\"\"}```, " +
            "Timer ```aio-action {\"type\":\"set_timer\",\"seconds\":300,\"message\":\"\"}```, " +
            "Checklist ```aio-widget {\"type\":\"checklist\",\"title\":\"\",\"items\":[\"\"]}```, " +
            "Flashcards ```aio-widget {\"type\":\"flashcards\",\"title\":\"\",\"cards\":[{\"front\":\"\",\"back\":\"\"}]}```, " +
            "Interactive Ark Mini-App/Game/Story ```aio-ark {\"kind\":\"game|open_world|story|app|motion\",\"lang\":\"ts|html\",\"title\":\"\",\"subtitle\":\"\",\"code\":\"TypeScript using @aio/game,@aio/world,@aio/audio,@aio/fx,@aio/motion,@aio/physics,@aio/svg,@aio/net or <html>...\"}```."

    private fun resolveEffectiveModel(
        catalog: List<CatalogModel>,
        attachments: List<ChatAttachment>
    ): CatalogModel {
        val rawProvider = _selectedProviderId.value
        val normalizedId = if (rawProvider == ProviderId.GEMINI) {
            com.example.ai.GeminiFirebaseAdapter.normalizeLegacyModelId(_selectedModelId.value)
        } else {
            _selectedModelId.value
        }
        val current = catalog.firstOrNull {
            it.id == normalizedId && it.providerId == rawProvider
        } ?: if (normalizedId.isNotBlank()) {
            CatalogModel(
                id = normalizedId,
                providerId = rawProvider,
                displayName = normalizedId.substringAfterLast('/'),
                description = "Selected ${rawProvider.displayName} model",
                contextLength = 128_000,
                promptPricePerMillion = 0.0,
                completionPricePerMillion = 0.0,
                isFree = rawProvider == ProviderId.POLLINATIONS || normalizedId.endsWith(":free"),
                capabilities = setOf(ModelCapability.TEXT, ModelCapability.STREAMING)
            )
        } else {
            catalog.firstOrNull {
                it.id == "gemini-4-hydrogen" || it.id == "gemini-3.8-flash" || it.id == "gemini-2.5-flash"
            } ?: CatalogModel(
                id = "gemini-4-hydrogen",
                providerId = ProviderId.GEMINI,
                displayName = "Gemini 4 Hydrogen",
                description = "Default fast Gemini 4 multimodal & coding model",
                contextLength = 1_048_576,
                promptPricePerMillion = 0.0,
                completionPricePerMillion = 0.0,
                isFree = true,
                capabilities = setOf(ModelCapability.TEXT, ModelCapability.STREAMING, ModelCapability.VISION, ModelCapability.CODING)
            )
        }

        val hasMedia = attachments.any { it.bitmap != null || (it.bytes != null && it.mimeType.startsWith("video/")) }
        if (hasMedia && current.providerId != ProviderId.GEMINI) {
            return catalog.firstOrNull { it.providerId == ProviderId.GEMINI && it.isAvailable && ModelCapability.VISION in it.capabilities }
                ?: current
        }
        return current
    }

    override fun onCleared() {
        activeVoiceTurnJob?.cancel()
        activeVoiceCallJob?.cancel()
        val live = activeLiveSession
        activeLiveSession = null
        if (live != null) {
            CoroutineScope(Dispatchers.IO).launch { runCatching { live.close() } }
        }
        container.audioMediaHelper.stopPlayback()
        container.universalVoiceEngine.shutdown()
        super.onCleared()
    }

    companion object {
        fun provideFactory(container: AioContainer): ViewModelProvider.Factory = viewModelFactory {
            initializer { ChatViewModel(container) }
        }
    }
}
