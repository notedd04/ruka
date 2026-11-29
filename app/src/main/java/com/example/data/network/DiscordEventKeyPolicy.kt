package com.example.data.network

import java.security.MessageDigest

/** Builds stable event identities so Gateway replay does not double-count the same Discord event. */
object DiscordEventKeyPolicy {
    fun create(
        botId: Long,
        eventType: String,
        messageId: String = "",
        targetId: String = "",
        channelId: String = "",
        actorId: String = "",
        content: String = "",
        editedTimestamp: String = "",
        emojiKey: String = "",
        bulkMessageIds: List<String> = emptyList(),
        metadata: String = "",
        sequenceNumber: Int? = null,
        observedAt: Long
    ): String {
        val type = eventType.uppercase()
        val stablePart = when (type) {
            "MESSAGE_CREATE", "MESSAGE_DELETE" -> "message:$messageId"
            "MESSAGE_UPDATE" -> "message:$messageId:edit:${editedTimestamp.ifBlank { fingerprint(content) }}"
            "MESSAGE_REACTION_ADD", "MESSAGE_REACTION_REMOVE" ->
                "reaction:$messageId:$actorId:$emojiKey"
            "MESSAGE_DELETE_BULK" -> "bulk:${fingerprint(bulkMessageIds.sorted().joinToString(","))}"
            "CHANNEL_CREATE", "CHANNEL_DELETE", "THREAD_CREATE", "THREAD_DELETE",
            "GUILD_MEMBER_ADD", "GUILD_MEMBER_REMOVE" -> "target:${targetId.ifBlank { actorId }}"
            "CHANNEL_UPDATE", "THREAD_UPDATE", "GUILD_MEMBER_UPDATE", "GUILD_SCHEDULED_EVENT_UPDATE" ->
                "target:${targetId.ifBlank { actorId }}:${fingerprint(metadata)}"
            else -> "dispatch:${sequenceNumber ?: observedAt}:$channelId:$actorId:$targetId"
        }
        return "$botId:$type:$stablePart"
    }

    private fun fingerprint(value: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
        return digest.take(12).joinToString(separator = "") { byte -> "%02x".format(byte) }
    }
}
