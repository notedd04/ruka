package com.example.engine

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.MediaPlayer
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.net.Uri
import android.os.Build
import android.os.IBinder
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

data class MediaPlaybackSnapshot(
    val queue: List<AioAudioTrack> = emptyList(),
    val currentIndex: Int = -1,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val shuffle: Boolean = false,
    val repeatMode: String = "off", // off | all | one
    val error: String? = null
) {
    val currentTrack: AioAudioTrack? get() = queue.getOrNull(currentIndex)

    fun toJsonString(): String {
        val obj = JSONObject()
            .put("currentIndex", currentIndex)
            .put("isPlaying", isPlaying)
            .put("isBuffering", isBuffering)
            .put("positionMs", positionMs)
            .put("durationMs", durationMs)
            .put("shuffle", shuffle)
            .put("repeatMode", repeatMode)
            .put("queueLength", queue.size)
            .put("error", error ?: JSONObject.NULL)
            .put("currentTrack", currentTrack?.toJson() ?: JSONObject.NULL)
        return obj.toString()
    }
}

object MediaPlaybackBus {
    private val _state = MutableStateFlow(MediaPlaybackSnapshot())
    val state: StateFlow<MediaPlaybackSnapshot> = _state.asStateFlow()

    internal fun update(snapshot: MediaPlaybackSnapshot) {
        _state.value = snapshot
    }
}

/**
 * Real foreground MediaPlayback + [MediaSession] service driving lock-screen, notification, and
 * headset transport controls for web apps using `window.AIO.media`.
 */
class MediaPlaybackService : Service() {

    companion object {
        private const val CHANNEL_ID = "aio_media_playback"
        private const val NOTIF_ID = 4401

        const val ACTION_SET_QUEUE = "com.example.media.SET_QUEUE"
        const val ACTION_PLAY_PAUSE = "com.example.media.PLAY_PAUSE"
        const val ACTION_PAUSE = "com.example.media.PAUSE"
        const val ACTION_RESUME = "com.example.media.RESUME"
        const val ACTION_NEXT = "com.example.media.NEXT"
        const val ACTION_PREV = "com.example.media.PREV"
        const val ACTION_SEEK = "com.example.media.SEEK"
        const val ACTION_SHUFFLE = "com.example.media.SHUFFLE"
        const val ACTION_REPEAT = "com.example.media.REPEAT"
        const val ACTION_STOP = "com.example.media.STOP"

        private const val EXTRA_QUEUE_JSON = "extra_queue_json"
        private const val EXTRA_INDEX = "extra_index"
        private const val EXTRA_SEEK_MS = "extra_seek_ms"
        private const val EXTRA_SHUFFLE = "extra_shuffle"
        private const val EXTRA_REPEAT = "extra_repeat"

        fun setQueueAndPlay(context: Context, queueJson: String, startIndex: Int) {
            val intent = Intent(context, MediaPlaybackService::class.java).apply {
                action = ACTION_SET_QUEUE
                putExtra(EXTRA_QUEUE_JSON, queueJson)
                putExtra(EXTRA_INDEX, startIndex)
            }
            runCatching {
                ContextCompat.startForegroundService(context, intent)
            }
        }

        fun sendAction(context: Context, actionName: String, configure: Intent.() -> Unit = {}) {
            val intent = Intent(context, MediaPlaybackService::class.java).apply {
                action = actionName
                configure()
            }
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                    MediaPlaybackBus.state.value.queue.isNotEmpty()
                ) {
                    ContextCompat.startForegroundService(context, intent)
                } else {
                    context.startService(intent)
                }
            }
        }

        fun seekTo(context: Context, positionMs: Long) {
            sendAction(context, ACTION_SEEK) { putExtra(EXTRA_SEEK_MS, positionMs) }
        }

        fun setShuffle(context: Context, enabled: Boolean) {
            sendAction(context, ACTION_SHUFFLE) { putExtra(EXTRA_SHUFFLE, enabled) }
        }

        fun setRepeat(context: Context, mode: String) {
            sendAction(context, ACTION_REPEAT) { putExtra(EXTRA_REPEAT, mode) }
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var tickerJob: Job? = null
    private var mediaSession: MediaSession? = null
    private var mediaPlayer: MediaPlayer? = null
    private var isPrepared = false
    private var audioManager: AudioManager? = null
    private var focusRequest: AudioFocusRequest? = null

    private var queue: List<AioAudioTrack> = emptyList()
    private var currentIndex: Int = -1
    private var shuffle: Boolean = false
    private var repeatMode: String = "off"

    private val audioFocusListener = AudioManager.OnAudioFocusChangeListener { change ->
        when (change) {
            AudioManager.AUDIOFOCUS_LOSS,
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> pausePlayback()
            AudioManager.AUDIOFOCUS_GAIN -> if (!isPrepared && currentIndex in queue.indices) {
                playAtIndex(currentIndex)
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        audioManager = getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        ensureChannel()
        mediaSession = MediaSession(this, "AioMediaSession").apply {
            setCallback(object : MediaSession.Callback() {
                override fun onPlay() { resumePlayback() }
                override fun onPause() { pausePlayback() }
                override fun onSkipToNext() { nextTrack() }
                override fun onSkipToPrevious() { prevTrack() }
                override fun onSeekTo(pos: Long) { seekPlayback(pos) }
                override fun onStop() { stopSelfCleanly() }
            })
            isActive = true
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ensureForeground(MediaPlaybackBus.state.value)
        when (intent?.action) {
            ACTION_SET_QUEUE -> {
                val raw = intent.getStringExtra(EXTRA_QUEUE_JSON).orEmpty()
                val parsed = parseQueue(raw)
                val idx = intent.getIntExtra(EXTRA_INDEX, 0).coerceIn(0, (parsed.size - 1).coerceAtLeast(0))
                if (parsed.isNotEmpty()) {
                    queue = parsed
                    playAtIndex(idx)
                }
            }
            ACTION_PLAY_PAUSE -> {
                if (mediaPlayer?.isPlaying == true) pausePlayback() else resumePlayback()
            }
            ACTION_PAUSE -> pausePlayback()
            ACTION_RESUME -> resumePlayback()
            ACTION_NEXT -> nextTrack()
            ACTION_PREV -> prevTrack()
            ACTION_SEEK -> seekPlayback(intent.getLongExtra(EXTRA_SEEK_MS, 0L))
            ACTION_SHUFFLE -> {
                shuffle = intent.getBooleanExtra(EXTRA_SHUFFLE, !shuffle)
                publishSnapshot()
            }
            ACTION_REPEAT -> {
                repeatMode = intent.getStringExtra(EXTRA_REPEAT)?.lowercase()
                    ?.takeIf { it in setOf("off", "all", "one") } ?: "off"
                publishSnapshot()
            }
            ACTION_STOP -> stopSelfCleanly()
        }
        return START_NOT_STICKY
    }

    private fun parseQueue(json: String): List<AioAudioTrack> = runCatching {
        val arr = JSONArray(json)
        buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val uri = o.optString("uri", "").trim()
                if (uri.isBlank()) continue
                add(
                    AioAudioTrack(
                        id = o.optString("id", "t_$i"),
                        title = o.optString("title", "Track"),
                        artist = o.optString("artist", "Artist"),
                        album = o.optString("album", "Album"),
                        durationMs = o.optLong("durationMs", 0L),
                        uri = uri,
                        artwork = o.optString("artwork", ""),
                        source = o.optString("source", "local")
                    )
                )
            }
        }
    }.getOrDefault(emptyList())

    private fun playAtIndex(index: Int) {
        if (index !in queue.indices) return
        currentIndex = index
        val track = queue[index]
        isPrepared = false
        releasePlayer()
        requestAudioFocus()
        publishSnapshot(isBuffering = true, positionMs = 0L, error = null)

        val mp = MediaPlayer().apply {
            setAudioAttributes(
                AudioAttributes.Builder()
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .build()
            )
            setOnPreparedListener { player ->
                isPrepared = true
                runCatching { player.start() }
                startTicker()
                publishSnapshot(isBuffering = false, error = null)
            }
            setOnCompletionListener {
                when (repeatMode) {
                    "one" -> playAtIndex(currentIndex)
                    else -> nextTrack(fromCompletion = true)
                }
            }
            setOnErrorListener { _, what, extra ->
                isPrepared = false
                publishSnapshot(
                    isBuffering = false,
                    error = "Playback unavailable ($what/$extra)"
                )
                true
            }
        }
        mediaPlayer = mp

        runCatching {
            val parsedUri = Uri.parse(track.uri)
            if (parsedUri.scheme.equals("content", ignoreCase = true) ||
                parsedUri.scheme.equals("file", ignoreCase = true)
            ) {
                mp.setDataSource(this, parsedUri)
            } else {
                mp.setDataSource(track.uri)
            }
            mp.prepareAsync()
        }.onFailure { err ->
            isPrepared = false
            publishSnapshot(isBuffering = false, error = err.message ?: "Cannot load track")
        }
    }

    private fun pausePlayback() {
        runCatching {
            if (mediaPlayer?.isPlaying == true) mediaPlayer?.pause()
        }
        stopTicker()
        abandonAudioFocus()
        publishSnapshot()
    }

    private fun resumePlayback() {
        val mp = mediaPlayer
        if (mp != null && isPrepared) {
            requestAudioFocus()
            runCatching { mp.start() }
            startTicker()
            publishSnapshot()
        } else if (currentIndex in queue.indices) {
            playAtIndex(currentIndex)
        } else if (queue.isNotEmpty()) {
            playAtIndex(0)
        }
    }

    private fun nextTrack(fromCompletion: Boolean = false) {
        if (queue.isEmpty()) return
        val next = when {
            shuffle && queue.size > 1 -> (queue.indices.filter { it != currentIndex }).random()
            currentIndex + 1 < queue.size -> currentIndex + 1
            repeatMode == "all" || !fromCompletion -> 0
            else -> {
                pausePlayback()
                return
            }
        }
        playAtIndex(next)
    }

    private fun prevTrack() {
        if (queue.isEmpty()) return
        val pos = runCatching { if (isPrepared) mediaPlayer?.currentPosition ?: 0 else 0 }.getOrDefault(0)
        if (pos > 3500) {
            seekPlayback(0L)
            return
        }
        val prev = if (currentIndex > 0) currentIndex - 1 else queue.lastIndex
        playAtIndex(prev)
    }

    private fun seekPlayback(ms: Long) {
        if (!isPrepared) return
        val mp = mediaPlayer ?: return
        val clamped = ms.coerceIn(0L, mp.duration.toLong().coerceAtLeast(1L))
        runCatching { mp.seekTo(clamped.toInt()) }
        publishSnapshot(positionMs = clamped)
    }

    private fun startTicker() {
        tickerJob?.cancel()
        tickerJob = scope.launch {
            while (isActive) {
                publishSnapshot()
                delay(450L)
            }
        }
    }

    private fun stopTicker() {
        tickerJob?.cancel()
        tickerJob = null
    }

    private fun publishSnapshot(
        isBuffering: Boolean = false,
        positionMs: Long? = null,
        error: String? = null
    ) {
        val mp = mediaPlayer
        val playing = isPrepared && runCatching { mp?.isPlaying == true }.getOrDefault(false)
        val curPos = positionMs ?: runCatching {
            if (isPrepared) mp?.currentPosition?.toLong()?.coerceAtLeast(0L) ?: 0L else 0L
        }.getOrDefault(0L)
        val dur = runCatching {
            if (isPrepared) mp?.duration?.toLong()?.coerceAtLeast(0L) ?: 0L
            else queue.getOrNull(currentIndex)?.durationMs ?: 0L
        }.getOrDefault(queue.getOrNull(currentIndex)?.durationMs ?: 0L)

        val snap = MediaPlaybackSnapshot(
            queue = queue,
            currentIndex = currentIndex,
            isPlaying = playing,
            isBuffering = isBuffering,
            positionMs = curPos,
            durationMs = dur,
            shuffle = shuffle,
            repeatMode = repeatMode,
            error = error
        )
        MediaPlaybackBus.update(snap)
        updateMediaSession(snap)
        ensureForeground(snap)
    }

    private fun updateMediaSession(snap: MediaPlaybackSnapshot) {
        val track = snap.currentTrack
        val stateCode = when {
            snap.isBuffering -> PlaybackState.STATE_BUFFERING
            snap.isPlaying -> PlaybackState.STATE_PLAYING
            track != null -> PlaybackState.STATE_PAUSED
            else -> PlaybackState.STATE_NONE
        }
        val state = PlaybackState.Builder()
            .setActions(
                PlaybackState.ACTION_PLAY or
                    PlaybackState.ACTION_PAUSE or
                    PlaybackState.ACTION_PLAY_PAUSE or
                    PlaybackState.ACTION_SKIP_TO_NEXT or
                    PlaybackState.ACTION_SKIP_TO_PREVIOUS or
                    PlaybackState.ACTION_SEEK_TO
            )
            .setState(stateCode, snap.positionMs, if (snap.isPlaying) 1f else 0f)
            .build()
        mediaSession?.setPlaybackState(state)

        if (track != null) {
            val meta = MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, track.title)
                .putString(MediaMetadata.METADATA_KEY_ARTIST, track.artist)
                .putString(MediaMetadata.METADATA_KEY_ALBUM, track.album)
                .putLong(MediaMetadata.METADATA_KEY_DURATION, snap.durationMs)
                .build()
            mediaSession?.setMetadata(meta)
        }
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java)
            val existing = nm.getNotificationChannel(CHANNEL_ID)
            if (existing == null) {
                nm.createNotificationChannel(
                    NotificationChannel(
                        CHANNEL_ID,
                        "AIO Media Playback",
                        NotificationManager.IMPORTANCE_LOW
                    ).apply {
                        setShowBadge(false)
                    }
                )
            }
        }
    }

    private fun ensureForeground(snap: MediaPlaybackSnapshot) {
        val track = snap.currentTrack
        val openIntent = PendingIntent.getActivity(
            this,
            1,
            Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val prevIntent = actionPendingIntent(ACTION_PREV, 11)
        val toggleIntent = actionPendingIntent(ACTION_PLAY_PAUSE, 12)
        val nextIntent = actionPendingIntent(ACTION_NEXT, 13)

        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }

        val notification = builder
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(track?.title ?: "AIO Music")
            .setContentText(track?.let { "${it.artist} · ${it.album}" } ?: "Ready to play")
            .setContentIntent(openIntent)
            .setOngoing(snap.isPlaying)
            .addAction(
                Notification.Action.Builder(
                    Icon.createWithResource(this, android.R.drawable.ic_media_previous),
                    "Previous",
                    prevIntent
                ).build()
            )
            .addAction(
                Notification.Action.Builder(
                    Icon.createWithResource(
                        this,
                        if (snap.isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play
                    ),
                    if (snap.isPlaying) "Pause" else "Play",
                    toggleIntent
                ).build()
            )
            .addAction(
                Notification.Action.Builder(
                    Icon.createWithResource(this, android.R.drawable.ic_media_next),
                    "Next",
                    nextIntent
                ).build()
            )
            .setStyle(
                Notification.MediaStyle()
                    .setMediaSession(mediaSession?.sessionToken)
                    .setShowActionsInCompactView(0, 1, 2)
            )
            .build()

        val started = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(NOTIF_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
            } else {
                startForeground(NOTIF_ID, notification)
            }
            true
        }.getOrDefault(false)
        if (!started) {
            runCatching { stopSelf() }
        }
    }

    private fun actionPendingIntent(actionName: String, requestCode: Int): PendingIntent =
        PendingIntent.getService(
            this,
            requestCode,
            Intent(this, MediaPlaybackService::class.java).apply { action = actionName },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    private fun requestAudioFocus() {
        val am = audioManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                .setOnAudioFocusChangeListener(audioFocusListener)
                .build()
            focusRequest = req
            am.requestAudioFocus(req)
        } else {
            @Suppress("DEPRECATION")
            am.requestAudioFocus(audioFocusListener, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN)
        }
    }

    private fun abandonAudioFocus() {
        val am = audioManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            focusRequest?.let { am.abandonAudioFocusRequest(it) }
        } else {
            @Suppress("DEPRECATION")
            am.abandonAudioFocus(audioFocusListener)
        }
    }

    private fun releasePlayer() {
        runCatching {
            mediaPlayer?.stop()
        }
        runCatching {
            mediaPlayer?.release()
        }
        mediaPlayer = null
    }

    private fun stopSelfCleanly() {
        stopTicker()
        releasePlayer()
        abandonAudioFocus()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
        stopSelf()
    }

    @Suppress("OVERRIDE_DEPRECATION")
    override fun onTimeout(startId: Int, fgsType: Int) {
        stopSelfCleanly()
    }

    override fun onDestroy() {
        stopTicker()
        releasePlayer()
        abandonAudioFocus()
        mediaSession?.release()
        mediaSession = null
        scope.cancel()
        super.onDestroy()
    }
}
