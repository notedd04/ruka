package com.example.gemini.android

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.core.stability.AioDiagnosticsLogger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Foreground service owning active in-flight Gemini web turns and downloads (Spec v2 Section 11.2).
 * Streams ongoing progress notification with Stop action and posts completion notification
 * when a reply finishes while the app is in the background.
 */
class GeminiTurnForegroundService : Service() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ensureNotificationChannel(this)
        when (intent?.action) {
            ACTION_STOP -> {
                activeCancelAction?.invoke()
                activeTurnJob?.cancel(CancellationException("User stopped Gemini turn"))
                _activeStatus.value = null
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }

            ACTION_UPDATE -> {
                val label = intent.getStringExtra(EXTRA_LABEL).orEmpty().ifBlank { "AIO is working with Gemini" }
                val convId = intent.getStringExtra(EXTRA_CONV_ID).orEmpty()
                startForegroundCompat(buildOngoingNotification(label, convId))
                _activeStatus.value = label
            }

            ACTION_FINISH -> {
                val completedText = intent.getStringExtra(EXTRA_LABEL).orEmpty().ifBlank { "Gemini reply ready" }
                val convId = intent.getStringExtra(EXTRA_CONV_ID).orEmpty()
                val notify = intent.getBooleanExtra(EXTRA_NOTIFY_COMPLETE, false)
                _activeStatus.value = null
                stopForeground(STOP_FOREGROUND_REMOVE)
                if (notify) {
                    postCompletionNotification(completedText, convId)
                }
                stopSelf()
                return START_NOT_STICKY
            }

            else -> {
                startForegroundCompat(buildOngoingNotification("AIO is working with Gemini", ""))
            }
        }
        return START_NOT_STICKY
    }

    private fun startForegroundCompat(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIF_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(NOTIF_ID, notification)
        }
    }

    private fun buildOngoingNotification(label: String, convId: String): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            if (convId.isNotBlank()) putExtra("open_conversation_id", convId)
        }
        val openPending = PendingIntent.getActivity(
            this,
            101,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = Intent(this, GeminiTurnForegroundService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPending = PendingIntent.getService(
            this,
            102,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("AIO is working with Gemini")
            .setContentText(label)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openPending)
            .addAction(0, "Stop", stopPending)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    private fun postCompletionNotification(label: String, convId: String) {
        val mgr = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            if (convId.isNotBlank()) putExtra("open_conversation_id", convId)
        }
        val openPending = PendingIntent.getActivity(
            this,
            103,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notif = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Gemini reply ready")
            .setContentText(label)
            .setAutoCancel(true)
            .setContentIntent(openPending)
            .build()
        mgr.notify(COMPLETE_NOTIF_ID, notif)
    }

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL_ID = "aio_gemini_turn"
        private const val NOTIF_ID = 4201
        private const val COMPLETE_NOTIF_ID = 4202
        const val ACTION_UPDATE = "com.example.gemini.TURN_UPDATE"
        const val ACTION_STOP = "com.example.gemini.TURN_STOP"
        const val ACTION_FINISH = "com.example.gemini.TURN_FINISH"
        const val EXTRA_LABEL = "extra_label"
        const val EXTRA_CONV_ID = "extra_conv_id"
        const val EXTRA_NOTIFY_COMPLETE = "extra_notify_complete"

        private val _activeStatus = MutableStateFlow<String?>(null)
        val activeStatus: StateFlow<String?> = _activeStatus.asStateFlow()

        @Volatile
        private var activeTurnJob: Job? = null

        @Volatile
        private var activeCancelAction: (() -> Unit)? = null

        fun attachTurn(job: Job, onCancel: () -> Unit = {}) {
            activeTurnJob = job
            activeCancelAction = onCancel
        }

        fun startOrUpdate(context: Context, label: String, convId: String = "") {
            runCatching {
                val intent = Intent(context, GeminiTurnForegroundService::class.java).apply {
                    action = ACTION_UPDATE
                    putExtra(EXTRA_LABEL, label)
                    putExtra(EXTRA_CONV_ID, convId)
                }
                ContextCompat.startForegroundService(context, intent)
            }.onFailure {
                AioDiagnosticsLogger.log("WARN", "GeminiTurnService", "Could not start foreground service: ${it.message}")
            }
        }

        fun finish(context: Context, label: String, convId: String = "", notifyUser: Boolean = false) {
            activeTurnJob = null
            activeCancelAction = null
            runCatching {
                val intent = Intent(context, GeminiTurnForegroundService::class.java).apply {
                    action = ACTION_FINISH
                    putExtra(EXTRA_LABEL, label)
                    putExtra(EXTRA_CONV_ID, convId)
                    putExtra(EXTRA_NOTIFY_COMPLETE, notifyUser)
                }
                context.startService(intent)
            }
        }

        private fun ensureNotificationChannel(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val mgr = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
                if (mgr.getNotificationChannel(CHANNEL_ID) == null) {
                    val channel = NotificationChannel(
                        CHANNEL_ID,
                        "Gemini Active Turns",
                        NotificationManager.IMPORTANCE_LOW
                    ).apply {
                        description = "Shows when AIO is streaming a reply or downloading media from Gemini."
                    }
                    mgr.createNotificationChannel(channel)
                }
            }
        }
    }
}
