package com.example.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "bot_profiles")
data class BotProfileEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val applicationId: String = "",
    val discordUserId: String = "",
    val avatarUrl: String = "",
    val role: String = "CHATBOT", // BotRole.name
    val presenceType: String = "PLAYING", // PresenceType.name
    val presenceText: String = "with Ruka Command Center",
    val assignedProviderKeyId: Long? = null,
    val assignedModelId: String = "",
    val personaId: Long = 1L,
    val watchedGuildId: String = "",
    val watchedGuildName: String = "",
    val watchedChannelIds: String = "", // Comma-separated channel IDs (empty = all)
    val respondToMentions: Boolean = true,
    val respondToDms: Boolean = true,
    val respondInWatchedChannels: Boolean = false,
    val requireMentionInWatched: Boolean = false,
    val autoModEnabled: Boolean = false,
    val modLogChannelId: String = "",
    val welcomeEnabled: Boolean = false,
    val welcomeChannelId: String = "",
    val welcomeMessage: String = "Welcome to the server, {user}! Glad to have you here.",
    val allowDiscordAdminAgent: Boolean = true,
    val adminUserIds: String = "",
    val isOnline: Boolean = false,
    val tokenPreview: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "ai_provider_keys")
data class AiProviderKeyEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val providerType: String, // AiProviderType.name
    val label: String,
    val baseUrl: String,
    val defaultModel: String,
    val keyPreview: String,
    val isFallback: Boolean = false,
    val lastPingMs: Long? = null,
    val lastVerifiedOk: Boolean? = null,
    val lastError: String? = null,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "personas")
data class PersonaEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val tagline: String,
    val systemPrompt: String,
    val warmth: Float = 0.7f,      // 0..1
    val humor: Float = 0.6f,       // 0..1
    val strictness: Float = 0.3f,  // 0..1
    val temperature: Float = 0.75f,// 0..1.5
    val memoryTurns: Int = 8,
    val accentColorHex: Long = 0xFF5865F2,
    val isBuiltIn: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "mod_rules")
data class ModRuleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val botId: Long,
    val name: String,
    val triggerType: String, // ModTriggerType.name
    val pattern: String,
    val actionType: String,  // ModActionType.name
    val reason: String = "Auto-moderated by Ruka",
    val isEnabled: Boolean = true,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "slash_commands")
data class SlashCommandEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val botId: Long,
    val commandName: String,
    val description: String,
    val responseMode: String, // SlashResponseMode.name
    val promptOrBody: String,
    val isSyncedToDiscord: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "webhooks")
data class WebhookEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val url: String,
    val defaultUsername: String = "",
    val defaultAvatarUrl: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "templates")
data class TemplateEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val category: String,
    val content: String,
    val embedJson: String,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "activity_logs")
data class ActivityLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val category: String, // DISPATCH, BOT_CHAT, MODERATION, GATEWAY
    val title: String,
    val targetLabel: String,
    val detail: String,
    val statusCode: Int = 0,
    val isSuccess: Boolean = true,
    val payloadJson: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "ruka_chat_messages")
data class RukaChatMessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val isUser: Boolean,
    val text: String,
    val reasoningText: String = "",
    val stepsJson: String = "[]",
    val plannedActionsJson: String = "",
    val modelLabel: String? = null,
    val latencyMs: Long? = null,
    // STREAMING drafts are persisted while generation is in flight. If Android or a
    // provider connection disappears, the partial answer remains recoverable.
    val generationStatus: String = "COMPLETE", // STREAMING, COMPLETE, INTERRUPTED, FAILED
    val generationPrompt: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "ruka_memories")
data class RukaMemoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val guildId: String = "", // empty = global across all servers
    val title: String,
    val fact: String,
    val isPinned: Boolean = true,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "server_snapshots")
data class ServerSnapshotEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val guildId: String,
    val guildName: String,
    val summary: String,
    val snapshotJson: String,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "scheduled_posts")
data class ScheduledPostEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val targetLabel: String,
    val destinationMode: String, // WEBHOOK or BOT_CHANNEL
    val webhookId: Long? = null,
    val botId: Long? = null,
    val channelId: String = "",
    val embedJson: String,
    val scheduledAtMs: Long,
    val status: String = "PENDING", // PENDING, SENT, FAILED, CANCELLED
    val errorDetail: String = "",
    val createdAt: Long = System.currentTimeMillis()
)


@Entity(
    tableName = "discord_context_events",
    indices = [
        Index(value = ["eventKey"], unique = true),
        Index(value = ["botId", "guildId", "createdAt"]),
        Index(value = ["guildId", "channelId", "createdAt"])
    ]
)
data class DiscordContextEventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val eventKey: String,
    val botId: Long,
    val guildId: String = "",
    val channelId: String = "",
    val channelName: String = "",
    val eventType: String,
    val actorId: String = "",
    val actorName: String = "",
    val actorIsBot: Boolean = false,
    val targetId: String = "",
    val targetName: String = "",
    val messageId: String = "",
    val replyToMessageId: String = "",
    val content: String = "",
    val metadataJson: String = "{}",
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "ruka_operation_runs",
    indices = [Index(value = ["botId", "guildId", "createdAt"])]
)
data class RukaOperationRunEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val botId: Long,
    val guildId: String,
    val channelId: String = "",
    val actorId: String = "",
    val actorName: String = "",
    val requestText: String,
    val replyText: String,
    val actionsJson: String,
    val stepsJson: String,
    val status: String,
    val createdAt: Long = System.currentTimeMillis(),
    val completedAt: Long = System.currentTimeMillis()
)
