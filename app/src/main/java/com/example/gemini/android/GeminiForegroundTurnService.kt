package com.example.gemini.android

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.core.AioContainer
import com.example.gemini.protocol.GeminiEvent
import com.example.gemini.protocol.SendRequest
import com.example.gemini.protocol.StreamPhase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

data class TurnServiceEvent(
    val requestId: String,
    val conversationId: String,
    val event: GeminiEvent
)

/**
 * Owns in-flight Gemini turns in a Foreground Service (`dataSync`) so leaving AIO mid-reply
 * does not lose or stall the stream on Android 8.1+ (Spec §§11.2, 11.3).
 * - Shows ongoing notification `"AIO is working with Gemini"` with a Stop action.
 * - Posts a completion notification opening the thread if the turn completes while in background.
 * - Shares events via [events] AND persists burst request journals via [RequestJournalStore].
 */
class GeminiForegroundTurnService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val activeJobs = ConcurrentHashMap<String, Job>()
    private val activeBuildIds = ConcurrentHashMap.newKeySet<String>()

    override fun onCreate() {
        super.onCreate()
        ensureChannels()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START_BUILD -> {
                val buildId = intent.getStringExtra(EXTRA_BUILD_ID).orEmpty().ifBlank { "build_default" }
                val status = intent.getStringExtra(EXTRA_BUILD_STATUS).orEmpty().ifBlank { "Running project build…" }
                activeBuildIds.add(buildId)
                startForegroundSafely(buildOngoingNotification(status, buildId, isBuildLoop = true))
                return START_NOT_STICKY
            }
            ACTION_UPDATE_BUILD -> {
                val buildId = intent.getStringExtra(EXTRA_BUILD_ID).orEmpty().ifBlank { "build_default" }
                val status = intent.getStringExtra(EXTRA_BUILD_STATUS).orEmpty().ifBlank { "Running project build…" }
                if (buildId in activeBuildIds) {
                    updateOngoingNotification(status, buildId, isBuildLoop = true)
                }
                return START_NOT_STICKY
            }
            ACTION_STOP_BUILD -> {
                val buildId = intent.getStringExtra(EXTRA_BUILD_ID).orEmpty()
                val fromUser = intent.getBooleanExtra(EXTRA_FROM_NOTIFICATION, false)
                if (fromUser) {
                    onBuildStopRequested?.invoke(buildId)
                }
                if (buildId.isBlank()) {
                    activeBuildIds.clear()
                } else {
                    activeBuildIds.remove(buildId)
                }
                if (activeJobs.isEmpty() && activeBuildIds.isEmpty()) {
                    stopForegroundAndSelf()
                }
                return START_NOT_STICKY
            }
            ACTION_STOP_TURN -> {
                val targetReqId = intent.getStringExtra(EXTRA_REQUEST_ID).orEmpty()
                val fromUser = intent.getBooleanExtra(EXTRA_FROM_NOTIFICATION, false)
                if (fromUser) {
                    onBuildStopRequested?.invoke(targetReqId)
                }
                val container = AioContainer.getInstance(applicationContext)
                if (targetReqId.isBlank()) {
                    activeJobs.keys.forEach { id -> container.requestJournalStore.delete(id) }
                    activeJobs.values.forEach { it.cancel() }
                    activeJobs.clear()
                    activeBuildIds.clear()
                    stopForegroundAndSelf()
                } else {
                    container.requestJournalStore.delete(targetReqId)
                    activeJobs.remove(targetReqId)?.cancel()
                    activeBuildIds.remove(targetReqId)
                    if (activeJobs.isEmpty() && activeBuildIds.isEmpty()) stopForegroundAndSelf()
                }
                return START_NOT_STICKY
            }
            ACTION_START_TURN -> {
                val reqId = intent.getStringExtra(EXTRA_REQUEST_ID).orEmpty()
                val convId = intent.getStringExtra(EXTRA_CONVERSATION_ID).orEmpty()
                val pendingReq = pendingRequests.remove(reqId)
                startForegroundSafely(buildOngoingNotification("Working on your request…", reqId))

                if (pendingReq == null) {
                    if (activeJobs.isEmpty() && activeBuildIds.isEmpty()) stopForegroundAndSelf()
                    return START_NOT_STICKY
                }

                val job = serviceScope.launch {
                    try {
                        val container = AioContainer.getInstance(applicationContext)
                        val client = container.geminiClientFactory.clientFor(pendingReq.mode)
                        client.init(pendingReq.account)
                        client.send(pendingReq.sendRequest).collect { ev ->
                            _events.emit(TurnServiceEvent(reqId, convId, ev))
                            when (ev) {
                                is GeminiEvent.Status -> updateOngoingNotification(ev.message, reqId)
                                is GeminiEvent.Done -> {
                                    if (!isAppInForeground) {
                                        postCompletionNotification(
                                            conversationId = convId,
                                            title = "AIO finished working",
                                            preview = ev.finalText.take(120)
                                        )
                                    }
                                }
                                is GeminiEvent.Error -> {
                                    if (!isAppInForeground) {
                                        postCompletionNotification(
                                            conversationId = convId,
                                            title = "AIO needs attention",
                                            preview = ev.message.take(120)
                                        )
                                    }
                                }
                                else -> Unit
                            }
                        }
                    } catch (ce: kotlinx.coroutines.CancellationException) {
                        throw ce
                    } catch (t: Throwable) {
                        val errMsg = t.localizedMessage?.takeIf { it.isNotBlank() } ?: "Background request interrupted."
                        runCatching {
                            _events.emit(
                                TurnServiceEvent(
                                    reqId,
                                    convId,
                                    GeminiEvent.Error(
                                        com.example.gemini.protocol.GeminiErrorCode.NETWORK,
                                        errMsg
                                    )
                                )
                            )
                        }
                        if (!isAppInForeground) {
                            postCompletionNotification(
                                conversationId = convId,
                                title = "AIO needs attention",
                                preview = errMsg.take(120)
                            )
                        }
                    } finally {
                        activeJobs.remove(reqId)
                        if (activeJobs.isEmpty() && activeBuildIds.isEmpty()) {
                            stopForegroundAndSelf()
                        }
                    }
                }
                activeJobs[reqId] = job
            }
        }
        return START_NOT_STICKY
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        activeJobs.values.forEach { it.cancel() }
        activeJobs.clear()
        activeBuildIds.clear()
        stopForegroundAndSelf()
    }

    override fun onDestroy() {
        activeJobs.values.forEach { it.cancel() }
        activeJobs.clear()
        activeBuildIds.clear()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun startForegroundSafely(notification: Notification) {
        val started = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(ONGOING_NOTIF_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
            } else {
                startForeground(ONGOING_NOTIF_ID, notification)
            }
            true
        }.getOrDefault(false)
        if (!started && activeJobs.isEmpty() && activeBuildIds.isEmpty()) {
            runCatching { stopSelf() }
        }
    }

    private fun updateOngoingNotification(status: String, reqId: String, isBuildLoop: Boolean = false) {
        if (!hasNotificationPermission(this)) return
        val nm = getSystemService(NOTIFICATION_SERVICE) as? NotificationManager ?: return
        runCatching {
            nm.notify(
                ONGOING_NOTIF_ID,
                buildOngoingNotification(status.ifBlank { "Working in the background…" }, reqId, isBuildLoop = isBuildLoop)
            )
        }
    }

    private fun buildOngoingNotification(status: String, reqId: String, isBuildLoop: Boolean = false): Notification {
        val openApp = PendingIntent.getActivity(
            this,
            601,
            Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopActionIntent = PendingIntent.getService(
            this,
            602,
            Intent(this, GeminiForegroundTurnService::class.java).apply {
                action = if (isBuildLoop) ACTION_STOP_BUILD else ACTION_STOP_TURN
                if (isBuildLoop) putExtra(EXTRA_BUILD_ID, reqId) else putExtra(EXTRA_REQUEST_ID, reqId)
                putExtra(EXTRA_FROM_NOTIFICATION, true)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ONGOING)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(if (isBuildLoop) "AIO is building in the background" else "AIO is running in the background")
            .setContentText(status.take(140))
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setShowWhen(true)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(openApp)
            .addAction(0, "Stop", stopActionIntent)
            .build()
    }

    private fun postCompletionNotification(conversationId: String, title: String, preview: String) {
        if (!hasNotificationPermission(this)) return
        val nm = getSystemService(NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val openIntent = PendingIntent.getActivity(
            this,
            conversationId.hashCode(),
            Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
                putExtra("extra_open_conversation_id", conversationId)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notif = NotificationCompat.Builder(this, CHANNEL_DONE)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(preview.ifBlank { "Tap to return to the chat." })
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(openIntent)
            .build()
        runCatching {
            nm.notify(DONE_NOTIF_BASE + (conversationId.hashCode() and 0x7FFF), notif)
        }
    }

    private fun ensureChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NOTIFICATION_SERVICE) as? NotificationManager ?: return
            if (nm.getNotificationChannel(CHANNEL_ONGOING) == null) {
                nm.createNotificationChannel(
                    NotificationChannel(
                        CHANNEL_ONGOING,
                        "AIO Background Activity",
                        NotificationManager.IMPORTANCE_LOW
                    ).apply {
                        description = "Shows when AIO is working or building in the background"
                        setShowBadge(false)
                    }
                )
            }
            if (nm.getNotificationChannel(CHANNEL_DONE) == null) {
                nm.createNotificationChannel(
                    NotificationChannel(
                        CHANNEL_DONE,
                        "AIO Task Updates",
                        NotificationManager.IMPORTANCE_DEFAULT
                    ).apply {
                        description = "Notifies when a background AIO task finishes"
                    }
                )
            }
        }
    }

    private fun stopForegroundAndSelf() {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                stopForeground(STOP_FOREGROUND_REMOVE)
            } else {
                @Suppress("DEPRECATION")
                stopForeground(true)
            }
        }
        runCatching { stopSelf() }
    }

    data class PendingTurn(
        val mode: com.example.gemini.protocol.GeminiConnectionMode,
        val account: com.example.gemini.protocol.AccountRef,
        val sendRequest: SendRequest
    )

    companion object {
        private const val CHANNEL_ONGOING = "aio_gemini_turn_ongoing"
        private const val CHANNEL_DONE = "aio_gemini_turn_done"
        private const val ONGOING_NOTIF_ID = 4610
        private const val DONE_NOTIF_BASE = 4700
        const val ACTION_START_TURN = "com.example.gemini.android.START_TURN"
        const val ACTION_STOP_TURN = "com.example.gemini.android.STOP_TURN"
        const val ACTION_START_BUILD = "com.example.gemini.android.START_BUILD"
        const val ACTION_UPDATE_BUILD = "com.example.gemini.android.UPDATE_BUILD"
        const val ACTION_STOP_BUILD = "com.example.gemini.android.STOP_BUILD"
        const val EXTRA_REQUEST_ID = "extra_request_id"
        const val EXTRA_CONVERSATION_ID = "extra_conversation_id"
        const val EXTRA_BUILD_ID = "extra_build_id"
        const val EXTRA_BUILD_STATUS = "extra_build_status"
        const val EXTRA_FROM_NOTIFICATION = "extra_from_notification"

        @Volatile
        var isAppInForeground: Boolean = true

        @Volatile
        var onBuildStopRequested: ((String) -> Unit)? = null

        private val pendingRequests = ConcurrentHashMap<String, PendingTurn>()
        private val _events = MutableSharedFlow<TurnServiceEvent>(extraBufferCapacity = 64)
        val events: SharedFlow<TurnServiceEvent> = _events.asSharedFlow()

        fun hasNotificationPermission(context: Context): Boolean {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
            return ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        }

        fun startTurn(
            context: Context,
            conversationId: String,
            pending: PendingTurn
        ) {
            pendingRequests[pending.sendRequest.requestId] = pending
            val intent = Intent(context.applicationContext, GeminiForegroundTurnService::class.java).apply {
                action = ACTION_START_TURN
                putExtra(EXTRA_REQUEST_ID, pending.sendRequest.requestId)
                putExtra(EXTRA_CONVERSATION_ID, conversationId)
            }
            runCatching {
                ContextCompat.startForegroundService(context.applicationContext, intent)
            }
        }

        fun stopTurn(context: Context, requestId: String? = null) {
            val intent = Intent(context.applicationContext, GeminiForegroundTurnService::class.java).apply {
                action = ACTION_STOP_TURN
                if (!requestId.isNullOrBlank()) putExtra(EXTRA_REQUEST_ID, requestId)
            }
            runCatching { context.applicationContext.startService(intent) }
        }

        fun startBuildLoop(
            context: Context,
            buildId: String,
            conversationId: String,
            status: String = "Running project build…"
        ) {
            val intent = Intent(context.applicationContext, GeminiForegroundTurnService::class.java).apply {
                action = ACTION_START_BUILD
                putExtra(EXTRA_BUILD_ID, buildId)
                putExtra(EXTRA_CONVERSATION_ID, conversationId)
                putExtra(EXTRA_BUILD_STATUS, status)
            }
            runCatching {
                ContextCompat.startForegroundService(context.applicationContext, intent)
            }
        }

        fun updateBuildLoop(
            context: Context,
            buildId: String,
            status: String
        ) {
            if (!hasNotificationPermission(context)) return
            val intent = Intent(context.applicationContext, GeminiForegroundTurnService::class.java).apply {
                action = ACTION_UPDATE_BUILD
                putExtra(EXTRA_BUILD_ID, buildId)
                putExtra(EXTRA_BUILD_STATUS, status)
            }
            runCatching { context.applicationContext.startService(intent) }
        }

        fun stopBuildLoop(context: Context, buildId: String) {
            val intent = Intent(context.applicationContext, GeminiForegroundTurnService::class.java).apply {
                action = ACTION_STOP_BUILD
                putExtra(EXTRA_BUILD_ID, buildId)
                putExtra(EXTRA_FROM_NOTIFICATION, false)
            }
            runCatching { context.applicationContext.startService(intent) }
        }

        fun isIgnoringBatteryOptimizations(context: Context): Boolean {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return true
            val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return true
            return pm.isIgnoringBatteryOptimizations(context.packageName)
        }

        fun buildBatteryExemptionIntent(context: Context): Intent {
            return Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                data = Uri.parse("package:${context.packageName}")
            }
        }
    }
}
