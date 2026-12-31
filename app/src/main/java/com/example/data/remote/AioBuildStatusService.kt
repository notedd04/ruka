package com.example.data.remote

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
import com.example.core.AioContainer
import com.example.engine.CloudSyncWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Short-lived foreground status service (`dataSync`) displaying live cloud build & sync
 * progress on API 27–36. Hands off to [CloudSyncWorker] if Android 15 (API 35+) fires `onTimeout`.
 */
class AioBuildStatusService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var syncJob: Job? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelfCleanly()
            return START_NOT_STICKY
        }

        val projectId = intent?.getStringExtra(EXTRA_PROJECT_ID).orEmpty().ifBlank { "default_project" }
        val focusingOn = intent?.getStringExtra(EXTRA_FOCUSING_ON).orEmpty().ifBlank { "Syncing cloud runtime…" }
        if (!startForegroundSafely(buildNotification(focusingOn))) {
            CloudSyncWorker.schedule(applicationContext, projectId, delaySeconds = 5L)
            stopSelfCleanly()
            return START_NOT_STICKY
        }

        syncJob?.cancel()
        syncJob = scope.launch {
            try {
                val container = AioContainer.getInstance(applicationContext)
                var idleTicks = 0
                while (isActive && idleTicks < 4) {
                    runCatching {
                        if (container.networkMonitor.refresh().isOnline) {
                            container.cloudRuntimeSyncRepository.flushOutbox(projectId)
                            container.cloudRuntimeSyncRepository.pullEvents(projectId)
                            container.offloadTaskCoordinator.syncAllActiveOnce()
                        }
                    }
                    val cursor = runCatching { container.database.syncCursorDao().get(projectId) }.getOrNull()
                    val activeOffloads = runCatching { container.database.offloadedTaskDao().listActive() }.getOrDefault(emptyList())
                    val label = cursor?.focusingOn?.takeIf { it.isNotBlank() } ?: focusingOn
                    updateNotification(label)

                    val isStillBuilding = activeOffloads.isNotEmpty() ||
                        cursor?.activeBuildPhase in setOf("SCOPE", "VISUAL", "ROADMAP", "BUILD", "VERIFY")
                    if (isStillBuilding) {
                        idleTicks = 0
                    } else {
                        idleTicks++
                    }
                    delay(4_500L)
                }
            } catch (ce: kotlinx.coroutines.CancellationException) {
                throw ce
            } catch (_: Throwable) {
                // Swallow unexpected sync errors so the background service never crashes the app
            } finally {
                runCatching { CloudSyncWorker.schedule(applicationContext, projectId) }
                stopSelfCleanly()
            }
        }
        return START_NOT_STICKY
    }

    /**
     * Android 15 (API 35+) dataSync timeout callback: release FGS cleanly and hand off to WorkManager.
     */
    override fun onTimeout(startId: Int, fgsType: Int) {
        CloudSyncWorker.schedule(applicationContext, "default_project", delaySeconds = 5L)
        stopSelfCleanly()
    }

    private fun startForegroundSafely(notification: Notification): Boolean {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(NOTIF_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
            } else {
                startForeground(NOTIF_ID, notification)
            }
            true
        }.getOrDefault(false)
    }

    private fun updateNotification(contentText: String) {
        val nm = getSystemService(NOTIFICATION_SERVICE) as? NotificationManager ?: return
        runCatching { nm.notify(NOTIF_ID, buildNotification(contentText)) }
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NOTIFICATION_SERVICE) as? NotificationManager ?: return
            if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                nm.createNotificationChannel(
                    NotificationChannel(
                        CHANNEL_ID,
                        "Cloud Build & Sync",
                        NotificationManager.IMPORTANCE_LOW
                    ).apply {
                        description = "Displays brief cloud build synchronization progress"
                        setShowBadge(false)
                    }
                )
            }
        }
    }

    private fun buildNotification(focusingOn: String): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            510,
            Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("AIO is running in the background")
            .setContentText(focusingOn.take(160))
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setShowWhen(true)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(openIntent)
            .build()
    }

    private fun stopSelfCleanly() {
        syncJob?.cancel()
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

    override fun onDestroy() {
        syncJob?.cancel()
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL_ID = "aio_cloud_build_sync"
        private const val NOTIF_ID = 4409
        const val ACTION_STOP = "com.example.data.remote.ACTION_STOP_BUILD_STATUS"
        const val EXTRA_PROJECT_ID = "extra_project_id"
        const val EXTRA_FOCUSING_ON = "extra_focusing_on"

        fun start(context: Context, projectId: String, focusingOn: String) {
            val intent = Intent(context, AioBuildStatusService::class.java).apply {
                putExtra(EXTRA_PROJECT_ID, projectId)
                putExtra(EXTRA_FOCUSING_ON, focusingOn)
            }
            runCatching { ContextCompat.startForegroundService(context.applicationContext, intent) }
        }

        fun stop(context: Context) {
            val intent = Intent(context, AioBuildStatusService::class.java).setAction(ACTION_STOP)
            runCatching { context.applicationContext.startService(intent) }
        }
    }
}
