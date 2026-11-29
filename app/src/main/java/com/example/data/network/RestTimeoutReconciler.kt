package com.example.data.network

data class ReconcileMessageCandidate(
    val id: String,
    val isBot: Boolean,
    val content: String,
    val embedTitles: List<String> = emptyList(),
    val timestampMs: Long = 0L
)

data class ReconcileChannelCandidate(
    val id: String,
    val name: String,
    val type: Int,
    val parentId: String? = null
)

data class ReconcileRoleCandidate(
    val id: String,
    val name: String,
    val color: Int
)

data class ReconcileWebhookCandidate(
    val id: String,
    val name: String,
    val channelId: String,
    val url: String
)

/**
 * Pure matching utilities for verifying whether an HTTP write timed out after Discord
 * already committed the side effect, preventing duplicate posts or resources.
 */
object RestTimeoutReconciler {

    fun isTimeoutError(errorName: String?, message: String?): Boolean {
        val nameLower = errorName.orEmpty().lowercase()
        val msgLower = message.orEmpty().lowercase()
        return nameLower.contains("sockettimeoutexception") ||
            nameLower.contains("interruptedioexception") ||
            msgLower.contains("timeout") ||
            msgLower.contains("timed out")
    }

    private fun normalizeText(value: String): String =
        value.trim().replace(Regex("\\s+"), " ").lowercase()

    private fun normalizeChannelName(value: String): String =
        value.trim().lowercase().replace(Regex("[\\s_]+"), "-")

    fun matchRecentMessage(
        messages: List<ReconcileMessageCandidate>,
        expectedContent: String,
        expectedEmbedTitle: String,
        sentAfterMs: Long,
        clockSkewToleranceMs: Long = 10_000L
    ): ReconcileMessageCandidate? {
        val targetContent = normalizeText(expectedContent)
        val targetTitle = normalizeText(expectedEmbedTitle)
        if (targetContent.isBlank() && targetTitle.isBlank()) return null

        val minAcceptableTs = (sentAfterMs - clockSkewToleranceMs).coerceAtLeast(0L)
        return messages.firstOrNull { msg ->
            if (!msg.isBot) return@firstOrNull false
            if (msg.timestampMs > 0L && msg.timestampMs < minAcceptableTs) return@firstOrNull false
            val contentOk = if (targetContent.isNotBlank()) {
                normalizeText(msg.content) == targetContent ||
                    (targetContent.length >= 24 && normalizeText(msg.content).startsWith(targetContent.take(120)))
            } else {
                true
            }
            val titleOk = if (targetTitle.isNotBlank()) {
                msg.embedTitles.any { normalizeText(it) == targetTitle }
            } else {
                true
            }
            contentOk && titleOk
        }
    }

    fun matchCreatedChannel(
        channels: List<ReconcileChannelCandidate>,
        expectedName: String,
        expectedType: Int,
        expectedParentId: String?
    ): ReconcileChannelCandidate? {
        val normTarget = normalizeChannelName(expectedName)
        if (normTarget.isBlank()) return null
        val matches = channels.filter { ch ->
            ch.type == expectedType &&
                (normalizeChannelName(ch.name) == normTarget || ch.name.equals(expectedName.trim(), ignoreCase = true)) &&
                (expectedParentId.isNullOrBlank() || ch.parentId == expectedParentId)
        }
        return matches.singleOrNull() ?: matches.maxByOrNull { it.id.toLongOrNull() ?: 0L }
    }

    fun matchCreatedRole(
        roles: List<ReconcileRoleCandidate>,
        expectedName: String,
        expectedColor: Int
    ): ReconcileRoleCandidate? {
        val cleanName = expectedName.trim()
        if (cleanName.isBlank()) return null
        val normalizedColor = expectedColor and 0xFFFFFF
        val exact = roles.filter {
            it.name.equals(cleanName, ignoreCase = true) && (it.color and 0xFFFFFF) == normalizedColor
        }
        val pool = exact.ifEmpty { roles.filter { it.name.equals(cleanName, ignoreCase = true) } }
        return pool.singleOrNull() ?: pool.maxByOrNull { it.id.toLongOrNull() ?: 0L }
    }

    fun matchCreatedWebhook(
        webhooks: List<ReconcileWebhookCandidate>,
        expectedName: String,
        expectedChannelId: String
    ): ReconcileWebhookCandidate? {
        val cleanName = expectedName.trim()
        if (cleanName.isBlank()) return null
        val matches = webhooks.filter {
            it.channelId == expectedChannelId &&
                it.name.equals(cleanName, ignoreCase = true) &&
                it.url.isNotBlank()
        }
        return matches.singleOrNull() ?: matches.maxByOrNull { it.id.toLongOrNull() ?: 0L }
    }
}
