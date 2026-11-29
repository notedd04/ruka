package com.example.service

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.RukaApplication
import com.example.data.local.EmbedCodec
import com.example.data.local.ScheduledPostEntity

/**
 * Delivers queued Studio posts even after the app process is closed.
 * A persisted SENDING state is treated as ambiguous after process death rather than replayed
 * blindly, because Discord webhooks do not expose an idempotency key for message creation.
 */
class ScheduledPostWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val postId = inputData.getLong(ScheduledPostWorkScheduler.INPUT_POST_ID, -1L)
        if (postId <= 0L) return Result.failure()

        val app = applicationContext as? RukaApplication ?: return Result.failure()
        val repository = app.repository
        val post = repository.getScheduledPost(postId) ?: return Result.success()

        when (post.status) {
            "SENT", "CANCELLED", "FAILED" -> return Result.success()
            "SENDING" -> {
                val review = post.copy(
                    status = "NEEDS_REVIEW",
                    errorDetail = "Delivery was interrupted after it started. Check Discord before retrying to avoid a duplicate."
                )
                repository.updateScheduledPost(review)
                repository.logActivity(
                    category = "DISPATCH",
                    title = "Delivery needs review: ${post.title}",
                    targetLabel = post.targetLabel,
                    detail = review.errorDetail,
                    statusCode = 0,
                    isSuccess = false,
                    payloadJson = post.embedJson
                )
                return Result.success()
            }
            "PENDING" -> Unit
            else -> return Result.success()
        }

        repository.updateScheduledPost(post.copy(status = "SENDING", errorDetail = ""))
        val draft = EmbedCodec.fromJson(post.embedJson)
        val result = if (post.destinationMode == "WEBHOOK") {
            val webhook = post.webhookId?.let { repository.getWebhook(it) }
            if (webhook == null) {
                repository.updateScheduledPost(post.copy(status = "FAILED", errorDetail = "The destination webhook no longer exists."))
                return Result.failure()
            }
            app.discordRest.sendWebhook(webhook.url, draft)
        } else {
            val botId = post.botId
            val token = botId?.let { repository.getBotToken(it) }
            if (token.isNullOrBlank() || post.channelId.isBlank()) {
                repository.updateScheduledPost(post.copy(status = "FAILED", errorDetail = "The bot token or destination channel is missing."))
                return Result.failure()
            }
            app.discordRest.sendBotChannelMessage(token, post.channelId, draft)
        }

        if (result.success) {
            repository.updateScheduledPost(post.copy(status = "SENT", errorDetail = ""))
            repository.logActivity(
                category = "DISPATCH",
                title = "Scheduled: ${post.title}",
                targetLabel = post.targetLabel,
                detail = "Scheduled post delivered",
                statusCode = result.statusCode,
                isSuccess = true,
                payloadJson = post.embedJson
            )
            return Result.success()
        }

        val failureDetail = result.errorMessage ?: "Discord rejected the scheduled post (HTTP ${result.statusCode})."
        val retryable = result.statusCode == 0 || result.statusCode == 429 || result.statusCode in 500..599
        if (retryable && runAttemptCount < 4) {
            repository.updateScheduledPost(post.copy(status = "PENDING", errorDetail = failureDetail))
            return Result.retry()
        }

        repository.updateScheduledPost(post.copy(status = "FAILED", errorDetail = failureDetail))
        repository.logActivity(
            category = "DISPATCH",
            title = "Scheduled post failed: ${post.title}",
            targetLabel = post.targetLabel,
            detail = failureDetail,
            statusCode = result.statusCode,
            isSuccess = false,
            payloadJson = post.embedJson
        )
        return Result.failure()
    }
}
