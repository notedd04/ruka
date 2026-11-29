package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface BotDao {
    @Query("SELECT * FROM bot_profiles ORDER BY isOnline DESC, createdAt DESC")
    fun observeAll(): Flow<List<BotProfileEntity>>

    @Query("SELECT * FROM bot_profiles ORDER BY isOnline DESC, createdAt DESC")
    suspend fun getAll(): List<BotProfileEntity>

    @Query("SELECT * FROM bot_profiles WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): BotProfileEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(bot: BotProfileEntity): Long

    @Update
    suspend fun update(bot: BotProfileEntity)

    @Query("UPDATE bot_profiles SET isOnline = :online WHERE id = :id")
    suspend fun setOnline(id: Long, online: Boolean)

    @Query("UPDATE bot_profiles SET isOnline = 0")
    suspend fun setAllOffline()

    @Query("DELETE FROM bot_profiles WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface AiProviderKeyDao {
    @Query("SELECT * FROM ai_provider_keys ORDER BY isFallback ASC, createdAt DESC")
    fun observeAll(): Flow<List<AiProviderKeyEntity>>

    @Query("SELECT * FROM ai_provider_keys ORDER BY isFallback ASC, createdAt DESC")
    suspend fun getAll(): List<AiProviderKeyEntity>

    @Query("SELECT * FROM ai_provider_keys WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): AiProviderKeyEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(key: AiProviderKeyEntity): Long

    @Update
    suspend fun update(key: AiProviderKeyEntity)

    @Query("DELETE FROM ai_provider_keys WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface PersonaDao {
    @Query("SELECT * FROM personas ORDER BY isBuiltIn DESC, createdAt ASC")
    fun observeAll(): Flow<List<PersonaEntity>>

    @Query("SELECT * FROM personas WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): PersonaEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(persona: PersonaEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(personas: List<PersonaEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(personas: List<PersonaEntity>)

    @Update
    suspend fun update(persona: PersonaEntity)

    @Query("DELETE FROM personas WHERE id = :id AND isBuiltIn = 0")
    suspend fun deleteCustom(id: Long)
}

@Dao
interface ModRuleDao {
    @Query("SELECT * FROM mod_rules WHERE botId = :botId ORDER BY createdAt DESC")
    fun observeForBot(botId: Long): Flow<List<ModRuleEntity>>

    @Query("SELECT * FROM mod_rules WHERE botId = :botId AND isEnabled = 1")
    suspend fun getEnabledForBot(botId: Long): List<ModRuleEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(rule: ModRuleEntity): Long

    @Update
    suspend fun update(rule: ModRuleEntity)

    @Query("DELETE FROM mod_rules WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface SlashCommandDao {
    @Query("SELECT * FROM slash_commands WHERE botId = :botId ORDER BY createdAt DESC")
    fun observeForBot(botId: Long): Flow<List<SlashCommandEntity>>

    @Query("SELECT * FROM slash_commands WHERE botId = :botId")
    suspend fun getForBot(botId: Long): List<SlashCommandEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(command: SlashCommandEntity): Long

    @Update
    suspend fun update(command: SlashCommandEntity)

    @Query("DELETE FROM slash_commands WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface WebhookDao {
    @Query("SELECT * FROM webhooks ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<WebhookEntity>>

    @Query("SELECT * FROM webhooks ORDER BY createdAt DESC")
    suspend fun getAll(): List<WebhookEntity>

    @Query("SELECT * FROM webhooks WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): WebhookEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(webhook: WebhookEntity): Long

    @Update
    suspend fun update(webhook: WebhookEntity)

    @Query("DELETE FROM webhooks WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface TemplateDao {
    @Query("SELECT * FROM templates ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<TemplateEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(template: TemplateEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(templates: List<TemplateEntity>)

    @Query("DELETE FROM templates WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface ActivityLogDao {
    @Query("SELECT * FROM activity_logs ORDER BY createdAt DESC LIMIT 300")
    fun observeRecent(): Flow<List<ActivityLogEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(log: ActivityLogEntity): Long

    @Query("DELETE FROM activity_logs")
    suspend fun clearAll()
}

@Dao
interface RukaChatDao {
    @Query("SELECT * FROM ruka_chat_messages ORDER BY createdAt ASC, id ASC LIMIT 200")
    fun observeAll(): Flow<List<RukaChatMessageEntity>>

    @Query("SELECT * FROM ruka_chat_messages WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): RukaChatMessageEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(message: RukaChatMessageEntity): Long

    @Update
    suspend fun update(message: RukaChatMessageEntity)

    @Query("UPDATE ruka_chat_messages SET generationStatus = 'INTERRUPTED' WHERE generationStatus = 'STREAMING'")
    suspend fun markAbandonedGenerationsInterrupted()

    @Query("DELETE FROM ruka_chat_messages WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("SELECT * FROM ruka_chat_messages ORDER BY createdAt DESC LIMIT :limit")
    suspend fun getRecent(limit: Int): List<RukaChatMessageEntity>

    @Query("DELETE FROM ruka_chat_messages")
    suspend fun clearAll()
}

@Dao
interface RukaMemoryDao {
    @Query("SELECT * FROM ruka_memories ORDER BY isPinned DESC, createdAt DESC")
    fun observeAll(): Flow<List<RukaMemoryEntity>>

    @Query("SELECT * FROM ruka_memories WHERE isPinned = 1 AND (guildId = '' OR guildId = :guildId) ORDER BY createdAt DESC")
    suspend fun getActiveForGuild(guildId: String): List<RukaMemoryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(memory: RukaMemoryEntity): Long

    @Update
    suspend fun update(memory: RukaMemoryEntity)

    @Query("DELETE FROM ruka_memories WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface ServerSnapshotDao {
    @Query("SELECT * FROM server_snapshots ORDER BY createdAt DESC LIMIT 30")
    fun observeAll(): Flow<List<ServerSnapshotEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(snapshot: ServerSnapshotEntity): Long

    @Query("DELETE FROM server_snapshots WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface ScheduledPostDao {
    @Query("SELECT * FROM scheduled_posts WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): ScheduledPostEntity?

    @Query("SELECT * FROM scheduled_posts WHERE status = 'PENDING' ORDER BY scheduledAtMs ASC")
    suspend fun getPending(): List<ScheduledPostEntity>

    @Query("SELECT * FROM scheduled_posts ORDER BY scheduledAtMs ASC")
    fun observeAll(): Flow<List<ScheduledPostEntity>>

    @Query("SELECT * FROM scheduled_posts WHERE status = 'PENDING' AND scheduledAtMs <= :nowMs ORDER BY scheduledAtMs ASC")
    suspend fun getDuePosts(nowMs: Long): List<ScheduledPostEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(post: ScheduledPostEntity): Long

    @Update
    suspend fun update(post: ScheduledPostEntity)

    @Query("DELETE FROM scheduled_posts WHERE id = :id")
    suspend fun deleteById(id: Long)
}


@Dao
interface DiscordContextEventDao {
    @Query("SELECT * FROM discord_context_events WHERE botId = :botId AND guildId = :guildId ORDER BY createdAt DESC, id DESC LIMIT 60")
    fun observeRecentForGuild(botId: Long, guildId: String): Flow<List<DiscordContextEventEntity>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(event: DiscordContextEventEntity): Long

    @Query("SELECT * FROM discord_context_events WHERE botId = :botId AND guildId = :guildId ORDER BY createdAt DESC, id DESC LIMIT :limit")
    suspend fun getRecentForGuild(botId: Long, guildId: String, limit: Int): List<DiscordContextEventEntity>

    @Query("SELECT * FROM discord_context_events WHERE botId = :botId AND guildId = :guildId AND channelId = :channelId ORDER BY createdAt DESC, id DESC LIMIT :limit")
    suspend fun getRecentForChannel(botId: Long, guildId: String, channelId: String, limit: Int): List<DiscordContextEventEntity>

    @Query("SELECT * FROM discord_context_events WHERE botId = :botId AND guildId = :guildId AND createdAt >= :fromMs AND createdAt < :untilMs ORDER BY createdAt DESC, id DESC LIMIT :limit")
    suspend fun getInTimeWindow(botId: Long, guildId: String, fromMs: Long, untilMs: Long, limit: Int): List<DiscordContextEventEntity>

    @Query("SELECT * FROM discord_context_events WHERE botId = :botId AND guildId = :guildId AND (:fromMs IS NULL OR createdAt >= :fromMs) AND (:untilMs IS NULL OR createdAt < :untilMs) AND (LOWER(content) LIKE '%' || LOWER(:needle) || '%' OR LOWER(actorName) LIKE '%' || LOWER(:needle) || '%' OR LOWER(channelName) LIKE '%' || LOWER(:needle) || '%') ORDER BY createdAt DESC, id DESC LIMIT :limit")
    suspend fun searchByTerm(botId: Long, guildId: String, needle: String, fromMs: Long?, untilMs: Long?, limit: Int): List<DiscordContextEventEntity>

    @Query("DELETE FROM discord_context_events WHERE createdAt < :cutoffMs")
    suspend fun deleteOlderThan(cutoffMs: Long)

    @Query("DELETE FROM discord_context_events WHERE id IN (SELECT id FROM discord_context_events WHERE botId = :botId AND guildId = :guildId ORDER BY createdAt DESC, id DESC LIMIT -1 OFFSET :keepCount)")
    suspend fun trimGuild(botId: Long, guildId: String, keepCount: Int)
}

@Dao
interface RukaOperationRunDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(run: RukaOperationRunEntity): Long

    @Query("SELECT * FROM ruka_operation_runs WHERE botId = :botId AND guildId = :guildId ORDER BY createdAt DESC, id DESC LIMIT :limit")
    suspend fun getRecent(botId: Long, guildId: String, limit: Int): List<RukaOperationRunEntity>
}
