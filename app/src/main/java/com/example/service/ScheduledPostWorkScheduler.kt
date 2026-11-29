package com.example.service

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import java.util.concurrent.TimeUnit

/** Durable scheduling for a single queued Discord publication. */
object ScheduledPostWorkScheduler {
    const val INPUT_POST_ID = "scheduled_post_id"
    private const val UNIQUE_PREFIX = "ruka_scheduled_post_"

    fun enqueue(context: Context, postId: Long, scheduledAtMs: Long) {
        enqueueInternal(context, postId, scheduledAtMs, ExistingWorkPolicy.REPLACE)
    }

    fun ensureEnqueued(context: Context, postId: Long, scheduledAtMs: Long) {
        enqueueInternal(context, postId, scheduledAtMs, ExistingWorkPolicy.KEEP)
    }

    private fun enqueueInternal(
        context: Context,
        postId: Long,
        scheduledAtMs: Long,
        policy: ExistingWorkPolicy
    ) {
        val delayMs = (scheduledAtMs - System.currentTimeMillis()).coerceAtLeast(0L)
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        val request = OneTimeWorkRequestBuilder<ScheduledPostWorker>()
            .setInputData(workDataOf(INPUT_POST_ID to postId))
            .setConstraints(constraints)
            .setInitialDelay(delayMs, TimeUnit.MILLISECONDS)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30L, TimeUnit.SECONDS)
            .addTag("ruka_scheduled_posts")
            .build()

        WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
            uniqueName(postId),
            policy,
            request
        )
    }

    fun cancel(context: Context, postId: Long) {
        WorkManager.getInstance(context.applicationContext).cancelUniqueWork(uniqueName(postId))
    }

    private fun uniqueName(postId: Long): String = "$UNIQUE_PREFIX$postId"
}
