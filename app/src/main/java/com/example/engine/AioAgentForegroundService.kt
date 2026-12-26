package com.example.engine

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
import com.example.R

/**
 * Persistent dataSync foreground service keeping long-running agent/build loops alive while
 * backgrounded, with a Stop PendingIntent and checkpoint handoff on Android 14–16 timeout.
 */
class AioAgentForegroundService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            onStopRequested?.invoke()
            runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
            runCatching { stopSelf() }
            return START_NOT_STICKY
        }
        val title = intent?.getStringExtra(EXTRA_TITLE).orEmpty().ifBlank { "AIO is working in the background" }
        val detail = intent?.getStringExtra(EXTRA_DETAIL).orEmpty().ifBlank { "Building your project · checkpoints saved" }
        val notification = buildNotification(title, detail)
        val started = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        }.isSuccess
        if (!started) {
            onTimeoutHandoff?.invoke()
            stopSelf(startId)
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        // Android 15/16 dataSync time-limit reached: trigger safe checkpoint persistence & stop cleanly.
        runCatching { onTimeoutHandoff?.invoke() }
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        runCatching { stopSelf(startId) }
    }

    private fun buildNotification(title: String, detail: String): Notification {
        val stopIntent = Intent(this, AioAgentForegroundService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPending = PendingIntent.getService(
            this,
            901,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(detail)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .addAction(0, "Stop", stopPending)
            .build()
    }

    companion object {
        const val CHANNEL_ID = "aio_agent_builds"
        const val NOTIFICATION_ID = 4207
        const val ACTION_START = "com.example.aio.ACTION_START_AGENT_FGS"
        const val ACTION_STOP = "com.example.aio.ACTION_STOP_AGENT_FGS"
        const val EXTRA_TITLE = "extra_title"
        const val EXTRA_DETAIL = "extra_detail"

        @Volatile
        var onStopRequested: (() -> Unit)? = null

        @Volatile
        var onTimeoutHandoff: (() -> Unit)? = null

        fun ensureChannel(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val mgr = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
                if (mgr.getNotificationChannel(CHANNEL_ID) == null) {
                    val channel = NotificationChannel(
                        CHANNEL_ID,
                        "AIO Agent & Build Loops",
                        NotificationManager.IMPORTANCE_LOW
                    ).apply {
                        description = "Shows progress for active iterative builds and agent runs."
                    }
                    mgr.createNotificationChannel(channel)
                }
            }
        }

        fun start(context: Context, title: String, detail: String) {
            val intent = Intent(context, AioAgentForegroundService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_TITLE, title)
                putExtra(EXTRA_DETAIL, detail)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                runCatching { context.startForegroundService(intent) }
            } else {
                runCatching { context.startService(intent) }
            }
        }

        fun stop(context: Context) {
            runCatching { context.stopService(Intent(context, AioAgentForegroundService::class.java)) }
        }
    }
}
