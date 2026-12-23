package com.example.engine

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.sqrt
import com.example.voice.VoiceAudioRoute

sealed interface SpeechTurnResult {
    data class FinalText(val text: String) : SpeechTurnResult
    data class RecoverableSilence(val code: Int) : SpeechTurnResult
    data class Failure(val code: Int, val message: String) : SpeechTurnResult
}

data class NaturalVoiceOption(
    val name: String,
    val label: String,
    val quality: Int,
    val networkRequired: Boolean
)

class UniversalVoiceEngine(context: Context) {

    private val appContext = context.applicationContext
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val mainHandler = Handler(Looper.getMainLooper())
    private val audioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var speechRecognizer: SpeechRecognizer? = null
    private var activeRecognitionDeferred: CompletableDeferred<SpeechTurnResult>? = null

    private var tts: TextToSpeech? = null
    private var ttsInitDeferred: CompletableDeferred<Boolean>? = null
    private val pendingUtterances = ConcurrentHashMap<String, CompletableDeferred<Unit>>()
    private var activeAudioFocusRequest: AudioFocusRequest? = null
    @Volatile
    private var desiredSpeechRate: Float = 1.0f
    @Volatile
    private var desiredPitch: Float = 1.0f

    // Continuous zero-chime background AudioRecord VAD state
    private var continuousRecord: AudioRecord? = null
    private var aec: AcousticEchoCanceler? = null
    private var noiseSuppressor: NoiseSuppressor? = null
    private var continuousCaptureJob: Job? = null
    private var utteranceChannel: Channel<ByteArray>? = null
    private val continuousMicMuted = AtomicBoolean(false)
    private val continuousBotSpeaking = AtomicBoolean(false)

    private val _rmsLevel = MutableStateFlow(0f)
    val rmsLevel: StateFlow<Float> = _rmsLevel.asStateFlow()

    private val _partialText = MutableStateFlow("")
    val partialText: StateFlow<String> = _partialText.asStateFlow()

    private val _isSpeaking = MutableStateFlow(false)
    val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    private val _activeVoiceLabel = MutableStateFlow("Device Neural")
    val activeVoiceLabel: StateFlow<String> = _activeVoiceLabel.asStateFlow()

    private val _availableVoices = MutableStateFlow<List<NaturalVoiceOption>>(emptyList())
    val availableVoices: StateFlow<List<NaturalVoiceOption>> = _availableVoices.asStateFlow()

    fun isOnDeviceSpeechAvailable(): Boolean =
        SpeechRecognizer.isRecognitionAvailable(appContext)

    private val forceFlushVad = AtomicBoolean(false)

    @SuppressLint("MissingPermission")
    private fun openBestAudioRecord(sampleRate: Int, bufferBytes: Int, preferRawMic: Boolean = false): AudioRecord? {
        val sources = if (preferRawMic) {
            listOf(
                MediaRecorder.AudioSource.MIC,
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                MediaRecorder.AudioSource.VOICE_COMMUNICATION
            )
        } else {
            // VOICE_RECOGNITION avoids aggressive hardware attenuation from VOICE_COMMUNICATION outside telecom mode.
            listOf(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                MediaRecorder.AudioSource.MIC,
                MediaRecorder.AudioSource.VOICE_COMMUNICATION
            )
        }
        for (src in sources) {
            val rec = try {
                AudioRecord(
                    src,
                    sampleRate,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    bufferBytes
                )
            } catch (_: Exception) {
                null
            }
            if (rec != null && rec.state == AudioRecord.STATE_INITIALIZED) {
                return rec
            }
            runCatching { rec?.release() }
        }
        return null
    }

    /**
     * Opens ONE persistent 16kHz AudioRecord session with sensitive speech onset detection,
     * peak-relative trailing silence release, and automatic fallback to raw MIC if near-zero
     * audio is detected.
     */
    @SuppressLint("MissingPermission")
    fun startContinuousVadSession(): ReceiveChannel<ByteArray>? {
        stopContinuousVadSession()
        val sampleRate = 16_000
        val minBuf = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(3200)

        val initialRecord = openBestAudioRecord(sampleRate, minBuf * 2, preferRawMic = false) ?: return null

        val ch = Channel<ByteArray>(Channel.BUFFERED)
        utteranceChannel = ch
        continuousRecord = initialRecord
        continuousMicMuted.set(false)
        continuousBotSpeaking.set(false)
        forceFlushVad.set(false)

        continuousCaptureJob = audioScope.launch {
            var activeRecord = initialRecord
            var triedRawMicFallback = false

            fun attachEffects(rec: AudioRecord) {
                runCatching { aec?.release() }
                runCatching { noiseSuppressor?.release() }
                aec = if (AcousticEchoCanceler.isAvailable()) {
                    runCatching { AcousticEchoCanceler.create(rec.audioSessionId)?.apply { enabled = true } }.getOrNull()
                } else null
                noiseSuppressor = if (NoiseSuppressor.isAvailable()) {
                    runCatching { NoiseSuppressor.create(rec.audioSessionId)?.apply { enabled = true } }.getOrNull()
                } else null
            }

            attachEffects(activeRecord)

            val frameShorts = 320 // 20ms at 16kHz
            val readBuf = ShortArray(frameShorts)
            val preRoll = ArrayDeque<ByteArray>(16)
            val speechBytes = ByteArrayOutputStream()
            var inSpeech = false
            var consecutiveVoiceFrames = 0
            var silentFramesAfterSpeech = 0
            var noiseFloor = 0.0045f
            var peakSpeechRms = 0f
            var nearZeroFrames = 0

            try {
                activeRecord.startRecording()
                while (isActive) {
                    val read = activeRecord.read(readBuf, 0, frameShorts)
                    if (read <= 0) continue

                    if (continuousMicMuted.get() || continuousBotSpeaking.get()) {
                        _rmsLevel.value = 0f
                        forceFlushVad.set(false)
                        if (inSpeech) {
                            inSpeech = false
                            consecutiveVoiceFrames = 0
                            silentFramesAfterSpeech = 0
                            peakSpeechRms = 0f
                            speechBytes.reset()
                            _partialText.value = ""
                        }
                        preRoll.clear()
                        continue
                    }

                    var sumSq = 0.0
                    for (i in 0 until read) {
                        val norm = readBuf[i] / 32768.0
                        sumSq += norm * norm
                    }
                    val rms = sqrt(sumSq / read).toFloat()

                    // Auto-recover if selected audio source is muted/attenuated by OEM HAL
                    if (rms < 0.00035f) {
                        nearZeroFrames++
                        if (!triedRawMicFallback && nearZeroFrames >= 100) {
                            triedRawMicFallback = true
                            nearZeroFrames = 0
                            val replacement = openBestAudioRecord(sampleRate, minBuf * 2, preferRawMic = true)
                            if (replacement != null) {
                                runCatching { activeRecord.stop() }
                                runCatching { activeRecord.release() }
                                activeRecord = replacement
                                continuousRecord = replacement
                                attachEffects(replacement)
                                replacement.startRecording()
                                continue
                            }
                        }
                    } else {
                        nearZeroFrames = 0
                    }

                    val normalizedUi = (rms * 8.5f).coerceIn(0f, 1f)
                    _rmsLevel.value = (_rmsLevel.value * 0.50f + normalizedUi * 0.50f).coerceIn(0f, 1f)

                    val frameBytes = shortsToLittleEndianBytes(readBuf, read)
                    val triggerThreshold = (noiseFloor * 2.15f).coerceIn(0.0065f, 0.055f)

                    if (!inSpeech) {
                        noiseFloor = (noiseFloor * 0.96f + rms * 0.04f).coerceIn(0.002f, 0.032f)
                        if (preRoll.size >= 14) preRoll.removeFirst()
                        preRoll.addLast(frameBytes)

                        if (rms >= triggerThreshold) {
                            consecutiveVoiceFrames++
                            if (consecutiveVoiceFrames >= 3) { // ~60ms crisp onset so short words aren't missed
                                inSpeech = true
                                silentFramesAfterSpeech = 0
                                peakSpeechRms = rms
                                speechBytes.reset()
                                preRoll.forEach { speechBytes.write(it) }
                                preRoll.clear()
                                _partialText.value = "Hearing you…"
                            }
                        } else {
                            consecutiveVoiceFrames = 0
                        }
                    } else {
                        speechBytes.write(frameBytes)
                        if (rms > peakSpeechRms) peakSpeechRms = rms
                        // Dynamic release threshold lets noisy rooms still finalize turns cleanly
                        val releaseThreshold = maxOf(triggerThreshold * 0.68f, peakSpeechRms * 0.24f)
                        if (rms >= releaseThreshold) {
                            silentFramesAfterSpeech = 0
                        } else {
                            silentFramesAfterSpeech++
                        }

                        val flushedManually = forceFlushVad.getAndSet(false)
                        val maxFramesReached = speechBytes.size() >= sampleRate * 2 * 16
                        if (flushedManually || silentFramesAfterSpeech >= 24 || maxFramesReached) {
                            val pcm = speechBytes.toByteArray()
                            inSpeech = false
                            consecutiveVoiceFrames = 0
                            silentFramesAfterSpeech = 0
                            peakSpeechRms = 0f
                            speechBytes.reset()
                            _partialText.value = ""
                            // Emit turns >= ~0.26s so short phrases ("hey", "yes", "pause") still work
                            if (pcm.size > sampleRate * 2 * 26 / 100) {
                                ch.trySend(wrapPcm16kMonoAsWav(pcm))
                            }
                        }
                    }
                }
            } catch (_: Exception) {
                // Capture ends gracefully
            } finally {
                _rmsLevel.value = 0f
                _partialText.value = ""
                runCatching { activeRecord.stop() }
                runCatching { activeRecord.release() }
                runCatching { aec?.release() }
                runCatching { noiseSuppressor?.release() }
                aec = null
                noiseSuppressor = null
                continuousRecord = null
                ch.close()
            }
        }
        return ch
    }

    /** Manually flushes any active speech buffer or commits pending live partial immediately. */
    fun commitPendingSpeechNow(): Boolean {
        if (continuousRecord != null) {
            forceFlushVad.set(true)
            return true
        }
        val pending = _partialText.value.trim()
        val deferred = activeRecognitionDeferred
        if (pending.isNotBlank() && deferred != null && !deferred.isCompleted) {
            _partialText.value = ""
            deferred.complete(SpeechTurnResult.FinalText(pending))
            mainHandler.post { runCatching { speechRecognizer?.stopListening() } }
            return true
        }
        if (speechRecognizer != null) {
            mainHandler.post { runCatching { speechRecognizer?.stopListening() } }
            return true
        }
        return false
    }

    fun setContinuousMicMuted(muted: Boolean) {
        continuousMicMuted.set(muted)
        if (muted) _rmsLevel.value = 0f
    }

    fun setContinuousBotSpeaking(speaking: Boolean) {
        continuousBotSpeaking.set(speaking)
        if (speaking) _rmsLevel.value = 0f
    }

    fun stopContinuousVadSession() {
        forceFlushVad.set(false)
        continuousCaptureJob?.cancel()
        continuousCaptureJob = null
        utteranceChannel?.close()
        utteranceChannel = null
        runCatching { continuousRecord?.stop() }
        runCatching { continuousRecord?.release() }
        continuousRecord = null
        runCatching { aec?.release() }
        aec = null
        runCatching { noiseSuppressor?.release() }
        noiseSuppressor = null
        _rmsLevel.value = 0f
    }

    suspend fun listenSingleTurn(): SpeechTurnResult {
        val resultDeferred = CompletableDeferred<SpeechTurnResult>()
        mainHandler.post {
            cancelActiveRecognizerInternal()
            _partialText.value = ""
            _rmsLevel.value = 0f

            if (!SpeechRecognizer.isRecognitionAvailable(appContext)) {
                resultDeferred.complete(
                    SpeechTurnResult.Failure(
                        SpeechRecognizer.ERROR_CLIENT,
                        "On-device speech service unavailable; using continuous audio capture."
                    )
                )
                return@post
            }

            try {
                val recognizer = SpeechRecognizer.createSpeechRecognizer(appContext)
                speechRecognizer = recognizer
                activeRecognitionDeferred = resultDeferred

                recognizer.setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) {
                        _rmsLevel.value = 0.10f
                    }

                    override fun onBeginningOfSpeech() {
                        _rmsLevel.value = 0.30f
                    }

                    override fun onRmsChanged(rmsdB: Float) {
                        val normalized = ((rmsdB + 2f) / 11f).coerceIn(0f, 1f)
                        _rmsLevel.value = normalized
                    }

                    override fun onBufferReceived(buffer: ByteArray?) {}

                    override fun onEndOfSpeech() {
                        _rmsLevel.value = 0.05f
                    }

                    override fun onError(error: Int) {
                        _rmsLevel.value = 0f
                        val recovered = resolveSpokenTurnText(null, _partialText.value)
                        _partialText.value = ""
                        if (!resultDeferred.isCompleted) {
                            if (recovered != null && error != SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) {
                                resultDeferred.complete(SpeechTurnResult.FinalText(recovered))
                                return
                            }
                            val outcome = when (error) {
                                SpeechRecognizer.ERROR_NO_MATCH,
                                SpeechRecognizer.ERROR_SPEECH_TIMEOUT,
                                SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> SpeechTurnResult.RecoverableSilence(error)
                                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ->
                                    SpeechTurnResult.Failure(error, "Microphone permission is required for voice calls.")
                                else -> SpeechTurnResult.Failure(error, mapSpeechError(error))
                            }
                            resultDeferred.complete(outcome)
                        }
                    }

                    override fun onResults(results: Bundle?) {
                        _rmsLevel.value = 0f
                        val best = results
                            ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            ?.firstOrNull()
                        val resolved = resolveSpokenTurnText(best, _partialText.value)
                        _partialText.value = ""
                        if (!resultDeferred.isCompleted) {
                            if (resolved != null) {
                                resultDeferred.complete(SpeechTurnResult.FinalText(resolved))
                            } else {
                                resultDeferred.complete(SpeechTurnResult.RecoverableSilence(SpeechRecognizer.ERROR_NO_MATCH))
                            }
                        }
                    }

                    override fun onPartialResults(partialResults: Bundle?) {
                        val partial = partialResults
                            ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            ?.firstOrNull()
                            ?.trim()
                            .orEmpty()
                        if (partial.isNotBlank()) {
                            _partialText.value = partial
                        }
                    }

                    override fun onEvent(eventType: Int, params: Bundle?) {}
                })

                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                    putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, appContext.packageName)
                    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 750L)
                    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 560L)
                    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 300L)
                }
                recognizer.startListening(intent)
            } catch (e: Exception) {
                if (!resultDeferred.isCompleted) {
                    resultDeferred.complete(
                        SpeechTurnResult.Failure(
                            SpeechRecognizer.ERROR_CLIENT,
                            e.localizedMessage ?: "Speech recognizer failed to start."
                        )
                    )
                }
            }
        }
        // Guard against OEM SpeechRecognizer services that silently hang without firing onError/onResults
        val awaited = kotlinx.coroutines.withTimeoutOrNull(18_000L) {
            resultDeferred.await()
        }
        if (awaited != null) return awaited

        val recovered = resolveSpokenTurnText(null, _partialText.value)
        mainHandler.post {
            cancelActiveRecognizerInternal()
            _partialText.value = ""
            _rmsLevel.value = 0f
        }
        return if (recovered != null) {
            SpeechTurnResult.FinalText(recovered)
        } else {
            SpeechTurnResult.RecoverableSilence(SpeechRecognizer.ERROR_SPEECH_TIMEOUT)
        }
    }

    fun stopListening() {
        stopContinuousVadSession()
        mainHandler.post {
            cancelActiveRecognizerInternal()
            _partialText.value = ""
            _rmsLevel.value = 0f
        }
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    suspend fun ensureTtsReady(): Boolean {
        if (tts != null && ttsInitDeferred?.isCompleted == true) {
            return runCatching { ttsInitDeferred?.getCompleted() == true }.getOrDefault(false)
        }
        val deferred = ttsInitDeferred ?: CompletableDeferred<Boolean>().also { created ->
            ttsInitDeferred = created
            mainHandler.post {
                try {
                    tts = TextToSpeech(appContext) { status ->
                        val ok = status == TextToSpeech.SUCCESS
                        if (ok) {
                            runCatching {
                                val engine = tts
                                if (engine != null) {
                                    configureBestNaturalVoice(engine)
                                    engine.setSpeechRate(desiredSpeechRate)
                                    engine.setPitch(desiredPitch)
                                    engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                                        override fun onStart(utteranceId: String?) {
                                            _isSpeaking.value = true
                                        }

                                        override fun onDone(utteranceId: String?) {
                                            utteranceId?.let { id ->
                                                pendingUtterances.remove(id)?.complete(Unit)
                                            }
                                            if (pendingUtterances.isEmpty()) {
                                                _isSpeaking.value = false
                                            }
                                        }

                                        @Deprecated("Deprecated in Java")
                                        override fun onError(utteranceId: String?) {
                                            utteranceId?.let { id ->
                                                pendingUtterances.remove(id)?.complete(Unit)
                                            }
                                            if (pendingUtterances.isEmpty()) {
                                                _isSpeaking.value = false
                                            }
                                        }

                                        override fun onError(utteranceId: String?, errorCode: Int) {
                                            utteranceId?.let { id ->
                                                pendingUtterances.remove(id)?.complete(Unit)
                                            }
                                            if (pendingUtterances.isEmpty()) {
                                                _isSpeaking.value = false
                                            }
                                        }
                                    })
                                }
                            }
                        }
                        if (!created.isCompleted) created.complete(ok)
                    }
                } catch (_: Exception) {
                    if (!created.isCompleted) created.complete(false)
                }
            }
        }
        return deferred.await()
    }

    fun selectVoiceByName(voiceName: String) {
        mainHandler.post {
            val engine = tts ?: return@post
            val match = engine.voices?.firstOrNull { it.name == voiceName } ?: return@post
            engine.voice = match
            _activeVoiceLabel.value = formatVoiceDisplayName(match)
        }
    }

    fun setVoiceTuning(rate: Float, pitch: Float) {
        val safeRate = rate.coerceIn(0.65f, 1.55f)
        val safePitch = pitch.coerceIn(0.70f, 1.35f)
        desiredSpeechRate = safeRate
        desiredPitch = safePitch
        mainHandler.post {
            tts?.setSpeechRate(safeRate)
            tts?.setPitch(safePitch)
        }
    }

    private fun configureBestNaturalVoice(engine: TextToSpeech) {
        val targetLocale = Locale.getDefault()
        engine.language = targetLocale
        val allVoices = runCatching { engine.voices?.toList().orEmpty() }.getOrDefault(emptyList())
        if (allVoices.isEmpty()) {
            _activeVoiceLabel.value = "System Voice"
            return
        }

        val matchingLocaleVoices = allVoices.filter { v ->
            v.locale.language.equals(targetLocale.language, ignoreCase = true)
        }.ifEmpty {
            allVoices.filter { it.locale.language.equals("en", ignoreCase = true) }
        }.ifEmpty { allVoices }

        val ranked = matchingLocaleVoices.sortedByDescending { scoreVoiceNaturalness(it, targetLocale) }
        _availableVoices.value = ranked.take(8).map { v ->
            NaturalVoiceOption(
                name = v.name,
                label = formatVoiceDisplayName(v),
                quality = v.quality,
                networkRequired = v.isNetworkConnectionRequired
            )
        }

        val best = ranked.firstOrNull()
        if (best != null) {
            engine.voice = best
            _activeVoiceLabel.value = formatVoiceDisplayName(best)
        }
    }

    private fun scoreVoiceNaturalness(voice: Voice, targetLocale: Locale): Int {
        var score = 0
        val nameLower = voice.name.lowercase()
        if (voice.locale.language.equals(targetLocale.language, ignoreCase = true)) score += 30
        if (voice.locale.country.equals(targetLocale.country, ignoreCase = true)) score += 18
        score += when (voice.quality) {
            Voice.QUALITY_VERY_HIGH -> 60
            Voice.QUALITY_HIGH -> 42
            Voice.QUALITY_NORMAL -> 16
            else -> 0
        }
        if (!voice.isNetworkConnectionRequired) score += 14
        if (voice.latency <= Voice.LATENCY_NORMAL) score += 10
        if ("neural" in nameLower || "wavenet" in nameLower || "natural" in nameLower || "studio" in nameLower) {
            score += 22
        }
        if ("espeak" in nameLower || "pico" in nameLower || "legacy" in nameLower) {
            score -= 45
        }
        return score
    }

    private fun formatVoiceDisplayName(voice: Voice): String {
        val qualityTag = when {
            voice.quality >= Voice.QUALITY_VERY_HIGH -> "HD Neural"
            voice.quality >= Voice.QUALITY_HIGH -> "Neural"
            else -> "Standard"
        }
        val shortRegion = voice.locale.displayLanguage.take(10)
        return "$shortRegion · $qualityTag"
    }

    private fun requestTransientVoiceFocus() {
        val am = audioManager ?: return
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val req = activeAudioFocusRequest ?: AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ASSISTANT)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build()
                    )
                    .setOnAudioFocusChangeListener { }
                    .build()
                    .also { activeAudioFocusRequest = it }
                am.requestAudioFocus(req)
            } else {
                @Suppress("DEPRECATION")
                am.requestAudioFocus(null, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            }
        }
    }

    private fun abandonTransientVoiceFocus() {
        val am = audioManager ?: return
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                activeAudioFocusRequest?.let { am.abandonAudioFocusRequest(it) }
            } else {
                @Suppress("DEPRECATION")
                am.abandonAudioFocus(null)
            }
        }
    }

    fun applyVoiceAudioRoute(route: VoiceAudioRoute) {
        val am = audioManager ?: return
        runCatching {
            am.mode = AudioManager.MODE_IN_COMMUNICATION
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val devices = am.availableCommunicationDevices
                val targetDevice = when (route) {
                    VoiceAudioRoute.BLUETOOTH -> devices.firstOrNull {
                        it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                            it.type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                            it.type == AudioDeviceInfo.TYPE_HEARING_AID
                    } ?: devices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
                    VoiceAudioRoute.EARPIECE -> devices.firstOrNull {
                        it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                            it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                            it.type == AudioDeviceInfo.TYPE_USB_HEADSET ||
                            it.type == AudioDeviceInfo.TYPE_BUILTIN_EARPIECE
                    } ?: devices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
                    VoiceAudioRoute.SPEAKER -> devices.firstOrNull {
                        it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
                    }
                }
                if (targetDevice != null) {
                    am.setCommunicationDevice(targetDevice)
                }
            } else {
                @Suppress("DEPRECATION")
                when (route) {
                    VoiceAudioRoute.SPEAKER -> {
                        if (am.isBluetoothScoOn) {
                            am.stopBluetoothSco()
                            am.isBluetoothScoOn = false
                        }
                        am.isSpeakerphoneOn = true
                    }
                    VoiceAudioRoute.EARPIECE -> {
                        if (am.isBluetoothScoOn) {
                            am.stopBluetoothSco()
                            am.isBluetoothScoOn = false
                        }
                        am.isSpeakerphoneOn = false
                    }
                    VoiceAudioRoute.BLUETOOTH -> {
                        am.isSpeakerphoneOn = false
                        am.startBluetoothSco()
                        am.isBluetoothScoOn = true
                    }
                }
            }
        }
    }

    fun resetAudioRouting() {
        val am = audioManager ?: return
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                am.clearCommunicationDevice()
            } else {
                @Suppress("DEPRECATION")
                if (am.isBluetoothScoOn) {
                    am.stopBluetoothSco()
                    am.isBluetoothScoOn = false
                }
                @Suppress("DEPRECATION")
                am.isSpeakerphoneOn = false
            }
            am.mode = AudioManager.MODE_NORMAL
        }
    }

    suspend fun speakSentenceAndAwait(rawText: String) {
        val clean = sanitizeSpeechText(rawText)
        if (clean.isBlank()) return
        val ready = ensureTtsReady()
        if (!ready) return

        val utteranceId = "utt_${UUID.randomUUID()}"
        val done = CompletableDeferred<Unit>()
        pendingUtterances[utteranceId] = done
        _isSpeaking.value = true
        requestTransientVoiceFocus()

        mainHandler.post {
            val engine = tts
            if (engine == null) {
                pendingUtterances.remove(utteranceId)?.complete(Unit)
                _isSpeaking.value = false
                return@post
            }
            val params = Bundle().apply {
                putString(TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID, utteranceId)
            }
            val code = engine.speak(clean, TextToSpeech.QUEUE_ADD, params, utteranceId)
            if (code != TextToSpeech.SUCCESS) {
                pendingUtterances.remove(utteranceId)?.complete(Unit)
                if (pendingUtterances.isEmpty()) _isSpeaking.value = false
            }
        }
        try {
            done.await()
        } finally {
            if (pendingUtterances.isEmpty()) {
                abandonTransientVoiceFocus()
            }
        }
    }

    /**
     * Synthesizes spoken text offline into a standard WAV file via Android TextToSpeech so voice
     * generation tools always succeed reliably without external API credit limits.
     */
    suspend fun synthesizeToWavFile(rawText: String, outFile: File): Boolean {
        val clean = sanitizeSpeechText(rawText).take(1200)
        if (clean.isBlank()) return false
        val ready = ensureTtsReady()
        if (!ready) return false
        outFile.parentFile?.mkdirs()

        val utteranceId = "synth_${UUID.randomUUID()}"
        val done = CompletableDeferred<Unit>()
        pendingUtterances[utteranceId] = done

        mainHandler.post {
            val engine = tts
            if (engine == null) {
                pendingUtterances.remove(utteranceId)?.complete(Unit)
                return@post
            }
            val params = Bundle().apply {
                putString(TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID, utteranceId)
            }
            val code = engine.synthesizeToFile(clean, params, outFile, utteranceId)
            if (code != TextToSpeech.SUCCESS) {
                pendingUtterances.remove(utteranceId)?.complete(Unit)
            }
        }
        val completed = kotlinx.coroutines.withTimeoutOrNull(15_000L) { done.await() } != null
        pendingUtterances.remove(utteranceId)
        return completed && outFile.exists() && outFile.length() > 44L
    }

    suspend fun auditionVoice(
        sampleText: String = "AIO Mobile calibrated. Crystal-clear voice synthesis is ready."
    ) {
        stopSpeaking()
        speakSentenceAndAwait(sampleText)
    }

    fun installTtsDataIntent(): Intent =
        Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

    fun stopSpeaking() {
        _isSpeaking.value = false
        val remaining = pendingUtterances.values.toList()
        pendingUtterances.clear()
        remaining.forEach { if (!it.isCompleted) it.complete(Unit) }
        abandonTransientVoiceFocus()
        mainHandler.post {
            runCatching { tts?.stop() }
        }
    }

    fun shutdown() {
        stopListening()
        stopSpeaking()
        mainHandler.post {
            runCatching {
                tts?.shutdown()
                tts = null
                ttsInitDeferred = null
            }
        }
    }

    private fun cancelActiveRecognizerInternal() {
        activeRecognitionDeferred?.let { def ->
            if (!def.isCompleted) def.complete(SpeechTurnResult.RecoverableSilence(0))
        }
        activeRecognitionDeferred = null
        runCatching {
            speechRecognizer?.cancel()
            speechRecognizer?.destroy()
        }
        speechRecognizer = null
    }

    private fun mapSpeechError(code: Int): String = when (code) {
        SpeechRecognizer.ERROR_AUDIO -> "Microphone audio input error."
        SpeechRecognizer.ERROR_NETWORK,
        SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Speech service connection interrupted."
        SpeechRecognizer.ERROR_SERVER -> "Speech recognizer returned an error."
        else -> "Speech capture unavailable (code $code)."
    }

    private fun shortsToLittleEndianBytes(samples: ShortArray, count: Int): ByteArray {
        val out = ByteArray(count * 2)
        for (i in 0 until count) {
            val v = samples[i].toInt()
            out[i * 2] = (v and 0xFF).toByte()
            out[i * 2 + 1] = ((v ushr 8) and 0xFF).toByte()
        }
        return out
    }

    private fun wrapPcm16kMonoAsWav(pcm: ByteArray): ByteArray {
        val totalDataLen = pcm.size + 36
        val byteRate = 16_000 * 2
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray())
            putInt(totalDataLen)
            put("WAVE".toByteArray())
            put("fmt ".toByteArray())
            putInt(16)
            putShort(1)
            putShort(1)
            putInt(16_000)
            putInt(byteRate)
            putShort(2)
            putShort(16)
            put("data".toByteArray())
            putInt(pcm.size)
        }.array()
        return header + pcm
    }

    companion object {
        private val INTERNAL_STATUS_PARTIALS = setOf(
            "hearing you…",
            "hearing you...",
            "listening…",
            "listening...",
            "transcribing speech..."
        )

        /**
         * Returns the best non-blank spoken text from a final recognizer result,
         * falling back to the last live partial transcript when Android fires
         * ERROR_NO_MATCH or ERROR_SPEECH_TIMEOUT right after hearing words.
         */
        fun resolveSpokenTurnText(finalResult: String?, lastPartial: String?): String? {
            val cleanFinal = finalResult?.trim().orEmpty()
            if (cleanFinal.isNotBlank() && cleanFinal.lowercase() !in INTERNAL_STATUS_PARTIALS) {
                return cleanFinal
            }
            val cleanPartial = lastPartial?.trim().orEmpty()
            if (cleanPartial.isNotBlank() && cleanPartial.lowercase() !in INTERNAL_STATUS_PARTIALS) {
                return cleanPartial
            }
            return null
        }

        fun sanitizeSpeechText(input: String): String {
            val cleaned = input
                .replace(Regex("<(?:think|thought)>([\\s\\S]*?)</(?:think|thought)>", RegexOption.IGNORE_CASE), " ")
                .replace(Regex("<(?:tool_call|offload_codespace|invoke)[^>]*>[\\s\\S]*?</(?:tool_call|offload_codespace|invoke)>", RegexOption.IGNORE_CASE), " ")
                .replace(Regex("<(?:think|thought|tool_call|offload_codespace|invoke)[\\s\\S]*$", RegexOption.IGNORE_CASE), " ")
                .replace(Regex("```(?:aio-action|aio-widget|widget)\\b[\\s\\S]*?```", RegexOption.IGNORE_CASE), " ")
                .replace(Regex("```(?:aio-action|aio-widget|widget)\\b[\\s\\S]*$", RegexOption.IGNORE_CASE), " ")
                .replace(Regex("```[\\s\\S]*$"), " ")
            return com.example.engine.IntentAndSpeechRouter.cleanTextForSpeech(cleaned)
        }

        /**
         * Strips complete and still-streaming fenced code/action blocks so live captions
         * on the Voice Call overlay never display raw JSON or code syntax.
         */
        fun sanitizeLiveCaption(input: String): String = sanitizeSpeechText(input)
    }
}

/**
 * Fence-aware incremental sentence chunker for low-latency streaming voice replies.
 * Skips markdown fenced blocks (e.g. `aio-action` JSON or code) without halting speech
 * for text that precedes or follows them, and splits long opening clauses early so
 * first-audio playback starts as soon as a natural phrase completes.
 */
class VoiceSpeechChunker(
    private val minSentenceChars: Int = 10,
    private val firstClauseSplitChars: Int = 58
) {
    private val buffer = StringBuilder()
    private val fenceCarry = StringBuilder()
    private var inFence = false
    private var emittedAny = false

    fun append(delta: String): List<String> {
        if (delta.isEmpty()) return emptyList()
        val combined = if (fenceCarry.isNotEmpty()) {
            val s = fenceCarry.toString() + delta
            fenceCarry.clear()
            s
        } else {
            delta
        }

        var i = 0
        while (i < combined.length) {
            if (combined.startsWith("```", i)) {
                inFence = !inFence
                if (!inFence && buffer.isNotEmpty() && !buffer.last().isWhitespace()) {
                    buffer.append(' ')
                }
                i += 3
                continue
            }
            // Hold 1–2 trailing backticks in case a ``` marker is split across chunks
            if (combined[i] == '`' && i >= combined.length - 2) {
                fenceCarry.append(combined.substring(i))
                break
            }
            if (!inFence) {
                buffer.append(combined[i])
            }
            i++
        }

        return drainReadyChunks()
    }

    fun flush(): List<String> {
        if (fenceCarry.isNotEmpty() && !inFence) {
            buffer.append(fenceCarry)
        }
        fenceCarry.clear()
        val out = drainReadyChunks().toMutableList()
        val tail = UniversalVoiceEngine.sanitizeSpeechText(buffer.toString())
        buffer.clear()
        if (tail.isNotBlank()) {
            emittedAny = true
            out.add(tail)
        }
        return out
    }

    private fun drainReadyChunks(): List<String> {
        val ready = mutableListOf<String>()
        while (true) {
            val text = buffer.toString()
            val cut = findBoundary(text)
            if (cut <= 0) break
            val slice = UniversalVoiceEngine.sanitizeSpeechText(text.substring(0, cut))
            val remainder = text.substring(cut).trimStart()
            buffer.clear()
            buffer.append(remainder)
            if (slice.isNotBlank()) {
                emittedAny = true
                ready.add(slice)
            }
        }
        return ready
    }

    private fun findBoundary(text: String): Int {
        if (text.length <= minSentenceChars) return -1
        for (i in minSentenceChars until text.length - 1) {
            val ch = text[i]
            val next = text[i + 1]
            if ((ch == '.' || ch == '!' || ch == '?' || ch == '\n') && next.isWhitespace()) {
                // Avoid splitting abbreviations like "e.g. " or decimals like "3.5"
                if (ch == '.' && i > 0 && text[i - 1].isDigit() && next.isDigit()) continue
                return i + 1
            }
            if ((ch == ';' || ch == ':') && next.isWhitespace() && i >= 26) {
                return i + 1
            }
        }
        // For fast time-to-first-audio, allow a natural comma/dash split on the opening chunk
        if (!emittedAny && text.length >= firstClauseSplitChars) {
            for (i in 24 until text.length - 1) {
                val ch = text[i]
                if ((ch == ',' || ch == '—') && text[i + 1].isWhitespace()) {
                    return i + 1
                }
            }
        }
        return -1
    }
}
