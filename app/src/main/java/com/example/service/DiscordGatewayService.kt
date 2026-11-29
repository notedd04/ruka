package com.example.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import com.example.RukaApplication
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

class DiscordGatewayService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    @Volatile private var stopWhenIdle = false

    companion object {
        const val CHANNEL_ID = "ruka_gateway_channel"
        const val NOTIFICATION_ID = 4042
        const val ACTION_START_BOT = "com.example.action.START_BOT"
        const val ACTION_STOP_BOT = "com.example.action.STOP_BOT"
        const val ACTION_STOP_ALL = "com.example.action.STOP_ALL"
        const val EXTRA_BOT_ID = "extra_bot_id"

        fun startBotIntent(context: Context, botId: Long): Intent =
            Intent(context, DiscordGatewayService::class.java).apply {
                action = ACTION_START_BOT
                putExtra(EXTRA_BOT_ID, botId)
            }

        fun stopBotIntent(context: Context, botId: Long): Intent =
            Intent(context, DiscordGatewayService::class.java).apply {
                action = ACTION_STOP_BOT
                putExtra(EXTRA_BOT_ID, botId)
            }
    }

    override fun onCreate() {
        super.onCreate()
        createChannel()
        val app = application as RukaApplication
        serviceScope.launch {
            app.gatewayManager.activeBotIds.collectLatest { ids ->
                if (ids.isNotEmpty()) {
                    val manager = getSystemService(NotificationManager::class.java)
                    manager.notify(NOTIFICATION_ID, buildNotification(ids.size))
                } else if (stopWhenIdle) {
                    stopWhenIdle = false
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val app = application as RukaApplication

        // Android can recreate a START_STICKY service with a null Intent after process death.
        // Keep the service foreground immediately, then rebuild sessions from persisted online state.
        if (intent == null) {
            startForeground(
                NOTIFICATION_ID,
                buildNotification(app.gatewayManager.activeBotIds.value.size.coerceAtLeast(1))
            )
            serviceScope.launch {
                val recoverableBotIds = app.repository.getAllBots()
                    .filter { it.isOnline }
                    .map { it.id }
                recoverableBotIds.forEach { botId ->
                    val result = app.gatewayManager.startBot(botId)
                    if (result.isFailure) {
                        runCatching { app.repository.setBotOnline(botId, false) }
                    }
                }
                val activeCount = app.gatewayManager.activeBotIds.value.size
                if (activeCount > 0) {
                    stopWhenIdle = true
                    getSystemService(NotificationManager::class.java)
                        .notify(NOTIFICATION_ID, buildNotification(activeCount))
                } else {
                    app.repository.setAllBotsOffline()
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf(startId)
                }
            }
            return START_STICKY
        }

        when (intent.action) {
            ACTION_START_BOT -> {
                val botId = intent.getLongExtra(EXTRA_BOT_ID, -1L)
                startForeground(
                    NOTIFICATION_ID,
                    buildNotification(app.gatewayManager.activeBotIds.value.size.coerceAtLeast(1))
                )
                if (botId > 0L) {
                    stopWhenIdle = true
                    serviceScope.launch {
                        val result = app.gatewayManager.startBot(botId)
                        if (result.isFailure && app.gatewayManager.activeBotIds.value.isEmpty()) {
                            stopForeground(STOP_FOREGROUND_REMOVE)
                            stopSelf(startId)
                        }
                    }
                } else {
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf(startId)
                }
            }
            ACTION_STOP_BOT -> {
                val botId = intent.getLongExtra(EXTRA_BOT_ID, -1L)
                serviceScope.launch {
                    if (botId > 0L) {
                        try {
                            app.gatewayManager.stopBot(botId)
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                            // The manager still publishes the updated active-session set in finally.
                        }
                    }
                    if (app.gatewayManager.activeBotIds.value.isEmpty()) {
                        stopWhenIdle = false
                        stopForeground(STOP_FOREGROUND_REMOVE)
                        stopSelf(startId)
                    }
                }
            }
            ACTION_STOP_ALL -> {
                stopWhenIdle = false
                serviceScope.launch {
                    try {
                        app.gatewayManager.stopAll()
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        // Explicit shutdown should still remove the foreground service.
                    } finally {
                        stopForeground(STOP_FOREGROUND_REMOVE)
                        stopSelf(startId)
                    }
                }
            }
            else -> {
                stopSelf(startId)
                return START_NOT_STICKY
            }
        }
        return START_STICKY
    }

    /** Android 15+ enforces a six-hour/24-hour background budget for dataSync services. */
    override fun onTimeout(startId: Int, fgsType: Int) {
        stopWhenIdle = false
        serviceScope.launch {
            try {
                withTimeout(1_500L) {
                    (application as RukaApplication).gatewayManager.stopAll()
                }
            } catch (_: Exception) {
                // Android requires stopSelf even when bounded session cleanup cannot finish.
            } finally {
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf(startId)
            }
        }
    }

    private fun buildNotification(activeCount: Int): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopAllIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, DiscordGatewayService::class.java).setAction(ACTION_STOP_ALL),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("Ruka Bot Runtime Active")
            .setContentText("$activeCount Discord bot(s) connected via live Gateway")
            .setOngoing(true)
            .setContentIntent(openIntent)
            .addAction(0, "Stop All", stopAllIntent)
            .build()
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Ruka Live Bot Gateway",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Keeps active Discord bot Gateway sessions connected"
            }
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }
}
