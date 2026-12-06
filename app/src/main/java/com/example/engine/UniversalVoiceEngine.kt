package com.example.engine

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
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
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.sqrt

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
    private val mainHandler = Handler(Looper.getMainLooper())
    private val audioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var speechRecognizer: SpeechRecognizer? = null
    private var activeRecognitionDeferred: CompletableDeferred<SpeechTurnResult>? = null

    private var tts: TextToSpeech? = null
    private var ttsInitDeferred: CompletableDeferred<Boolean>? = null
    private val pendingUtterances = ConcurrentHashMap<String, CompletableDeferred<Unit>>()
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

    /**
     * Opens ONE persistent 16kHz AudioRecord session with hardware AcousticEchoCanceler &
     * NoiseSuppressor (when supported). Stays continuously alive across turns without
     * stop/start restarts or system microphone chimes.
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

        val record = try {
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                minBuf * 2
            )
        } catch (_: Exception) {
            null
        }

        if (record == null || record.state != AudioRecord.STATE_INITIALIZED) {
            runCatching { record?.release() }
            return null
        }

        if (AcousticEchoCanceler.isAvailable()) {
            aec = runCatching {
                AcousticEchoCanceler.create(record.audioSessionId)?.apply { enabled = true }
            }.getOrNull()
        }
        if (NoiseSuppressor.isAvailable()) {
            noiseSuppressor = runCatching {
                NoiseSuppressor.create(record.audioSessionId)?.apply { enabled = true }
            }.getOrNull()
        }

        val ch = Channel<ByteArray>(Channel.BUFFERED)
        utteranceChannel = ch
        continuousRecord = record
        continuousMicMuted.set(false)
        continuousBotSpeaking.set(false)

        continuousCaptureJob = audioScope.launch {
            val frameShorts = 320 // 20ms at 16kHz
            val readBuf = ShortArray(frameShorts)
            val preRoll = ArrayDeque<ByteArray>(16)
            val speechBytes = ByteArrayOutputStream()
            var inSpeech = false
            var consecutiveVoiceFrames = 0
            var silentFramesAfterSpeech = 0
            var noiseFloor = 0.014f

            try {
                record.startRecording()
                while (isActive) {
                    val read = record.read(readBuf, 0, frameShorts)
                    if (read <= 0) continue

                    if (continuousMicMuted.get() || continuousBotSpeaking.get()) {
                        _rmsLevel.value = 0f
                        if (inSpeech) {
                            inSpeech = false
                            consecutiveVoiceFrames = 0
                            silentFramesAfterSpeech = 0
                            speechBytes.reset()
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
                    val normalizedUi = (rms * 5.2f).coerceIn(0f, 1f)
                    _rmsLevel.value = (_rmsLevel.value * 0.55f + normalizedUi * 0.45f).coerceIn(0f, 1f)

                    val frameBytes = shortsToLittleEndianBytes(readBuf, read)
                    val triggerThreshold = (noiseFloor * 2.6f).coerceIn(0.022f, 0.095f)

                    if (!inSpeech) {
                        noiseFloor = (noiseFloor * 0.97f + rms * 0.03f).coerceIn(0.008f, 0.045f)
                        if (preRoll.size >= 12) preRoll.removeFirst()
                        preRoll.addLast(frameBytes)

                        if (rms >= triggerThreshold) {
                            consecutiveVoiceFrames++
                            if (consecutiveVoiceFrames >= 6) { // ~120ms onset prevents clicks/pops
                                inSpeech = true
                                silentFramesAfterSpeech = 0
                                speechBytes.reset()
                                preRoll.forEach { speechBytes.write(it) }
                                preRoll.clear()
                            }
                        } else {
                            consecutiveVoiceFrames = 0
                        }
                    } else {
                        speechBytes.write(frameBytes)
                        if (rms >= triggerThreshold * 0.72f) {
                            silentFramesAfterSpeech = 0
                        } else {
                            silentFramesAfterSpeech++
                        }

                        // End utterance after ~900ms trailing silence OR 18s max single turn
                        val maxFramesReached = speechBytes.size() >= sampleRate * 2 * 18
                        if (silentFramesAfterSpeech >= 45 || maxFramesReached) {
                            val pcm = speechBytes.toByteArray()
                            inSpeech = false
                            consecutiveVoiceFrames = 0
                            silentFramesAfterSpeech = 0
                            speechBytes.reset()
                            // Only emit turns > ~0.4s of audio
                            if (pcm.size > sampleRate * 2 * 4 / 10) {
                                ch.trySend(wrapPcm16kMonoAsWav(pcm))
                            }
                        }
                    }
                }
            } catch (_: Exception) {
                // Capture ends gracefully
            } finally {
                _rmsLevel.value = 0f
                runCatching { record.stop() }
                runCatching { record.release() }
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

    fun setContinuousMicMuted(muted: Boolean) {
        continuousMicMuted.set(muted)
        if (muted) _rmsLevel.value = 0f
    }

    fun setContinuousBotSpeaking(speaking: Boolean) {
        continuousBotSpeaking.set(speaking)
        if (speaking) _rmsLevel.value = 0f
    }

    fun stopContinuousVadSession() {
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
                        _rmsLevel.value = 0.08f
                    }

                    override fun onBeginningOfSpeech() {
                        _rmsLevel.value = 0.28f
                    }

                    override fun onRmsChanged(rmsdB: Float) {
                        val normalized = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
                        _rmsLevel.value = normalized
                    }

                    override fun onBufferReceived(buffer: ByteArray?) {}

                    override fun onEndOfSpeech() {
                        _rmsLevel.value = 0.05f
                    }

                    override fun onError(error: Int) {
                        _rmsLevel.value = 0f
                        val outcome = when (error) {
                            SpeechRecognizer.ERROR_NO_MATCH,
                            SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> SpeechTurnResult.RecoverableSilence(error)
                            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ->
                                SpeechTurnResult.Failure(error, "Microphone permission is required for voice calls.")
                            SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> SpeechTurnResult.RecoverableSilence(error)
                            else -> SpeechTurnResult.Failure(error, mapSpeechError(error))
                        }
                        if (!resultDeferred.isCompleted) {
                            resultDeferred.complete(outcome)
                        }
                    }

                    override fun onResults(results: Bundle?) {
                        _rmsLevel.value = 0f
                        val best = results
                            ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            ?.firstOrNull()
                            ?.trim()
                            .orEmpty()
                        _partialText.value = ""
                        if (!resultDeferred.isCompleted) {
                            if (best.isNotBlank()) {
                                resultDeferred.complete(SpeechTurnResult.FinalText(best))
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
        return resultDeferred.await()
    }

    fun stopListening() {
        stopContinuousVadSession()
        mainHandler.post {
            cancelActiveRecognizerInternal()
            _partialText.value = ""
            _rmsLevel.value = 0f
        }
    }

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

    suspend fun speakSentenceAndAwait(rawText: String) {
        val clean = sanitizeSpeechText(rawText)
        if (clean.isBlank()) return
        val ready = ensureTtsReady()
        if (!ready) return

        val utteranceId = "utt_${UUID.randomUUID()}"
        val done = CompletableDeferred<Unit>()
        pendingUtterances[utteranceId] = done
        _isSpeaking.value = true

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
        done.await()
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
        fun sanitizeSpeechText(input: String): String {
            return input
                .replace(Regex("```[\\s\\S]*?```"), " ")
                .replace(Regex("\\[([^\\]]+)]\\([^)]+\\)"), "$1")
                .replace(Regex("https?://\\S+"), " ")
                .replace(Regex("`([^`]*)`"), "$1")
                .replace(Regex("\\*\\*([^*]*)\\*\\*"), "$1")
                .replace(Regex("[#>*_]"), " ")
                .replace(Regex("\\s*[•\\-]\\s+"), ", ")
                .replace(Regex("\\s+"), " ")
                .trim()
        }
    }
}
