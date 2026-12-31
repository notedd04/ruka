package com.example.engine

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaPlayer
import android.media.MediaRecorder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume

data class AudioPlaybackState(
    val filePath: String? = null,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Int = 0,
    val durationMs: Int = 0
)

class AudioMediaHelper(
    context: Context,
    private val localMediaProxyProvider: () -> com.example.gemini.android.LocalMediaStreamingProxy? = { null }
) {

    private val appContext = context.applicationContext
    private val recordingFlag = AtomicBoolean(false)
    private var activeRecorder: AudioRecord? = null
    private val recordedPcm = ByteArrayOutputStream()
    private var mediaPlayer: MediaPlayer? = null
    private val helperScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var progressJob: Job? = null

    private val _playingFilePath = MutableStateFlow<String?>(null)
    val playingFilePath: StateFlow<String?> = _playingFilePath.asStateFlow()

    private val _playbackState = MutableStateFlow(AudioPlaybackState())
    val playbackState: StateFlow<AudioPlaybackState> = _playbackState.asStateFlow()

    val assetDir: File by lazy {
        File(appContext.filesDir, "creative_assets").apply { mkdirs() }
    }

    @SuppressLint("MissingPermission")
    fun startMicCapture() {
        if (recordingFlag.get()) return
        val sampleRate = 16000
        val minBuf = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(4096)
        recordedPcm.reset()
        val recorder = AudioRecord(
            MediaRecorder.AudioSource.MIC,
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            minBuf
        )
        activeRecorder = recorder
        recordingFlag.set(true)
        recorder.startRecording()

        Thread {
            val buf = ByteArray(minBuf)
            while (recordingFlag.get()) {
                val read = recorder.read(buf, 0, buf.size)
                if (read > 0) {
                    synchronized(recordedPcm) {
                        recordedPcm.write(buf, 0, read)
                    }
                }
            }
        }.start()
    }

    fun stopMicCaptureAsWav(): ByteArray {
        recordingFlag.set(false)
        try {
            activeRecorder?.stop()
            activeRecorder?.release()
        } catch (_: Exception) {
        }
        activeRecorder = null
        val pcm = synchronized(recordedPcm) { recordedPcm.toByteArray() }
        return wrapPcmAsWav(pcm, sampleRate = 16000, channels = 1, bitsPerSample = 16)
    }

    suspend fun playAudioFile(file: File): Result<Unit> = playAudioSource(file.absolutePath)

    suspend fun playAudioSource(source: String): Result<Unit> = withContext(Dispatchers.Main) {
        try {
            val cleanSource = com.example.gemini.protocol.GeminiTextSanitizer.normalizeCandidateMediaUrl(source)
            val isRemoteOrProxy = cleanSource.startsWith("http://", ignoreCase = true) ||
                cleanSource.startsWith("https://", ignoreCase = true) ||
                cleanSource.startsWith("aio-media-ref://", ignoreCase = true) ||
                cleanSource.startsWith("data:", ignoreCase = true)

            stopPlaybackInternal()
            _playingFilePath.value = cleanSource

            val resolvedLocalFile: File? = if (isRemoteOrProxy) {
                _playbackState.value = AudioPlaybackState(
                    filePath = cleanSource,
                    isPlaying = false,
                    isBuffering = true
                )
                val proxy = localMediaProxyProvider()
                if (proxy != null) {
                    val item = com.example.gemini.protocol.GeminiMediaItem(
                        id = "audio_${cleanSource.hashCode().toUInt()}",
                        kind = com.example.gemini.protocol.GeminiMediaKind.AUDIO,
                        url = cleanSource,
                        mimeType = "audio/mpeg",
                        title = "Gemini Audio"
                    )
                    val cachedRes = withContext(Dispatchers.IO) {
                        proxy.ensureMediaCached("", item)
                    }
                    cachedRes.getOrElse { err ->
                        _playingFilePath.value = null
                        _playbackState.value = AudioPlaybackState()
                        return@withContext Result.failure(err)
                    }
                } else {
                    null
                }
            } else {
                val path = when {
                    cleanSource.startsWith("aio-audio://") -> cleanSource.removePrefix("aio-audio://")
                    cleanSource.startsWith("file://") -> android.net.Uri.parse(cleanSource).path.orEmpty()
                    else -> cleanSource
                }
                val f = File(path)
                if (!f.exists() || f.length() <= 0L) {
                    _playingFilePath.value = null
                    _playbackState.value = AudioPlaybackState()
                    return@withContext Result.failure(IllegalStateException("Audio file not found: $cleanSource"))
                }
                f
            }

            // If a newer source was selected while buffering, bail cleanly
            if (_playingFilePath.value != cleanSource) {
                return@withContext Result.success(Unit)
            }

            val player = MediaPlayer()
            mediaPlayer = player
            val isMusic = cleanSource.contains("music", ignoreCase = true) ||
                cleanSource.contains("song", ignoreCase = true) ||
                cleanSource.contains("synth", ignoreCase = true) ||
                cleanSource.contains("lyria", ignoreCase = true) ||
                cleanSource.endsWith(".mp3", ignoreCase = true) ||
                cleanSource.endsWith(".wav", ignoreCase = true)
            val attrs = AudioAttributes.Builder()
                .setUsage(if (isMusic) AudioAttributes.USAGE_MEDIA else AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
                .setContentType(if (isMusic) AudioAttributes.CONTENT_TYPE_MUSIC else AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()
            player.setAudioAttributes(attrs)
            if (resolvedLocalFile != null) {
                runCatching {
                    player.setDataSource(resolvedLocalFile.absolutePath)
                }.getOrElse {
                    FileInputStream(resolvedLocalFile).use { fis ->
                        player.setDataSource(fis.fd)
                    }
                }
            } else {
                player.setDataSource(cleanSource)
            }
            player.setOnCompletionListener { mp ->
                runCatching { mp.release() }
                if (mediaPlayer === mp) {
                    mediaPlayer = null
                    _playingFilePath.value = null
                    _playbackState.value = AudioPlaybackState()
                }
            }
            player.setOnErrorListener { mp, _, _ ->
                runCatching { mp.release() }
                if (mediaPlayer === mp) {
                    mediaPlayer = null
                    _playingFilePath.value = null
                    _playbackState.value = AudioPlaybackState()
                }
                true
            }
            if (resolvedLocalFile == null) {
                player.setOnPreparedListener { mp ->
                    if (mediaPlayer === mp) {
                        mp.start()
                        startProgressTicker(cleanSource, mp)
                    }
                }
                player.prepareAsync()
            } else {
                player.prepare()
                player.start()
                startProgressTicker(cleanSource, player)
            }
            Result.success(Unit)
        } catch (e: Exception) {
            _playingFilePath.value = null
            _playbackState.value = AudioPlaybackState()
            Result.failure(e)
        }
    }

    suspend fun playAudioBytes(bytes: ByteArray, fileNameHint: String = "tts_${System.currentTimeMillis()}.wav"): Result<File> =
        withContext(Dispatchers.IO) {
            try {
                val outFile = writePlayableFile(bytes, fileNameHint)
                withContext(Dispatchers.Main) {
                    stopPlaybackInternal()
                    val player = MediaPlayer()
                    mediaPlayer = player
                    _playingFilePath.value = outFile.absolutePath
                    player.setAudioAttributes(speechAudioAttributes())
                    player.setDataSource(outFile.absolutePath)
                    player.setOnCompletionListener { mp ->
                        runCatching { mp.release() }
                        if (mediaPlayer === mp) {
                            mediaPlayer = null
                            _playingFilePath.value = null
                        }
                    }
                    player.setOnErrorListener { mp, _, _ ->
                        runCatching { mp.release() }
                        if (mediaPlayer === mp) {
                            mediaPlayer = null
                            _playingFilePath.value = null
                        }
                        true
                    }
                    player.prepare()
                    player.start()
                }
                Result.success(outFile)
            } catch (e: Exception) {
                _playingFilePath.value = null
                fallbackPlayAudioTrack(bytes, fileNameHint, e)
            }
        }

    suspend fun playAudioBytesAndAwait(
        bytes: ByteArray,
        fileNameHint: String = "tts_call_${System.currentTimeMillis()}.wav"
    ): Result<File> = withContext(Dispatchers.IO) {
        try {
            val outFile = writePlayableFile(bytes, fileNameHint)
            withContext(Dispatchers.Main) {
                suspendCancellableCoroutine { cont ->
                    stopPlaybackInternal()
                    val player = MediaPlayer()
                    mediaPlayer = player
                    _playingFilePath.value = outFile.absolutePath
                    try {
                        player.setAudioAttributes(speechAudioAttributes())
                        player.setDataSource(outFile.absolutePath)
                        player.setOnCompletionListener { mp ->
                            runCatching { mp.release() }
                            if (mediaPlayer === mp) {
                                mediaPlayer = null
                                _playingFilePath.value = null
                            }
                            if (cont.isActive) cont.resume(Unit)
                        }
                        player.setOnErrorListener { mp, _, _ ->
                            runCatching { mp.release() }
                            if (mediaPlayer === mp) {
                                mediaPlayer = null
                                _playingFilePath.value = null
                            }
                            if (cont.isActive) cont.resume(Unit)
                            true
                        }
                        player.prepare()
                        player.start()
                        cont.invokeOnCancellation {
                            runCatching {
                                if (player.isPlaying) player.stop()
                                player.release()
                            }
                            if (mediaPlayer === player) {
                                mediaPlayer = null
                                _playingFilePath.value = null
                            }
                        }
                    } catch (_: Exception) {
                        runCatching { player.release() }
                        if (mediaPlayer === player) {
                            mediaPlayer = null
                            _playingFilePath.value = null
                        }
                        if (cont.isActive) cont.resume(Unit)
                    }
                }
            }
            Result.success(outFile)
        } catch (e: Exception) {
            _playingFilePath.value = null
            fallbackPlayAudioTrack(bytes, fileNameHint, e)
        }
    }

    fun seekTo(positionMs: Int) {
        val mp = mediaPlayer ?: return
        runCatching {
            val dur = mp.duration.coerceAtLeast(0)
            val clamped = positionMs.coerceIn(0, dur)
            mp.seekTo(clamped)
            _playbackState.value = _playbackState.value.copy(
                positionMs = clamped,
                durationMs = dur
            )
        }
    }

    private fun startProgressTicker(path: String, player: MediaPlayer) {
        progressJob?.cancel()
        val dur = runCatching { player.duration.coerceAtLeast(0) }.getOrDefault(0)
        _playbackState.value = AudioPlaybackState(
            filePath = path,
            isPlaying = true,
            positionMs = 0,
            durationMs = dur
        )
        progressJob = helperScope.launch {
            while (isActive && mediaPlayer === player) {
                val playing = runCatching { player.isPlaying }.getOrDefault(false)
                val pos = runCatching { player.currentPosition.coerceAtLeast(0) }.getOrDefault(0)
                val total = runCatching { player.duration.coerceAtLeast(0) }.getOrDefault(dur)
                _playbackState.value = AudioPlaybackState(
                    filePath = path,
                    isPlaying = playing,
                    positionMs = pos,
                    durationMs = total
                )
                if (!playing) break
                delay(180L)
            }
        }
    }

    fun stopPlayback() {
        runCatching { stopPlaybackInternal() }
    }

    fun release() {
        recordingFlag.set(false)
        runCatching {
            activeRecorder?.stop()
            activeRecorder?.release()
        }
        activeRecorder = null
        runCatching { stopPlaybackInternal() }
        runCatching { helperScope.coroutineContext[Job]?.cancel() }
    }

    private fun stopPlaybackInternal() {
        progressJob?.cancel()
        progressJob = null
        mediaPlayer?.let { mp ->
            runCatching {
                if (mp.isPlaying) mp.stop()
                mp.release()
            }
        }
        mediaPlayer = null
        _playingFilePath.value = null
        _playbackState.value = AudioPlaybackState()
    }

    private fun writePlayableFile(bytes: ByteArray, fileNameHint: String): File {
        val outFile = File(assetDir, fileNameHint)
        val playableBytes = if (bytes.size >= 4 &&
            (String(bytes, 0, 4) == "RIFF" || String(bytes, 0, 3) == "ID3" || String(bytes, 0, 4) == "fLaC" || String(bytes, 0, 4) == "OggS")
        ) {
            bytes
        } else {
            wrapPcmAsWav(bytes, sampleRate = 24000, channels = 1, bitsPerSample = 16)
        }
        FileOutputStream(outFile).use { it.write(playableBytes) }
        return outFile
    }

    private fun speechAudioAttributes(): AudioAttributes =
        AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()

    private fun fallbackPlayAudioTrack(bytes: ByteArray, fileNameHint: String, origError: Exception): Result<File> {
        return try {
            val track = AudioTrack.Builder()
                .setAudioAttributes(speechAudioAttributes())
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(24000)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(bytes.size.coerceAtLeast(4096))
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()
            track.write(bytes, 0, bytes.size)
            track.play()
            val fallbackFile = File(assetDir, fileNameHint)
            FileOutputStream(fallbackFile).use { it.write(bytes) }
            Result.success(fallbackFile)
        } catch (_: Exception) {
            Result.failure(origError)
        }
    }

    fun saveBitmapAsset(bitmap: Bitmap, name: String): File {
        val file = File(assetDir, "$name.png")
        FileOutputStream(file).use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        return file
    }

    fun saveBinaryAsset(bytes: ByteArray, fileName: String): File {
        val file = File(assetDir, fileName)
        FileOutputStream(file).use { it.write(bytes) }
        return file
    }

    fun saveTextAsset(text: String, fileName: String): File {
        val file = File(assetDir, fileName)
        file.writeText(text)
        return file
    }

    private fun wrapPcmAsWav(pcm: ByteArray, sampleRate: Int, channels: Int, bitsPerSample: Int): ByteArray {
        val totalDataLen = pcm.size + 36
        val byteRate = sampleRate * channels * bitsPerSample / 8
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray())
            putInt(totalDataLen)
            put("WAVE".toByteArray())
            put("fmt ".toByteArray())
            putInt(16)
            putShort(1.toShort())
            putShort(channels.toShort())
            putInt(sampleRate)
            putInt(byteRate)
            putShort((channels * bitsPerSample / 8).toShort())
            putShort(bitsPerSample.toShort())
            put("data".toByteArray())
            putInt(pcm.size)
        }.array()
        return header + pcm
    }
}
