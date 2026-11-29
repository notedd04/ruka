package com.example.data.local

import com.example.data.security.SecretVaultManager
import com.example.domain.model.ActionExecutionStep
import com.example.domain.model.DiscordEmbedDraft
import com.example.domain.model.EmbedFieldDraft
import com.example.domain.model.RukaAgentMessage
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

object EmbedCodec {
    fun toJson(draft: DiscordEmbedDraft): String {
        val root = JSONObject().apply {
            put("content", draft.content)
            put("usernameOverride", draft.usernameOverride)
            put("avatarUrlOverride", draft.avatarUrlOverride)
            put("tts", draft.tts)
            put("hasEmbed", draft.hasEmbed)
            put("title", draft.title)
            put("url", draft.url)
            put("description", draft.description)
            put("colorInt", draft.colorInt)
            put("authorName", draft.authorName)
            put("authorIconUrl", draft.authorIconUrl)
            put("thumbnailUrl", draft.thumbnailUrl)
            put("imageUrl", draft.imageUrl)
            put("footerText", draft.footerText)
            put("footerIconUrl", draft.footerIconUrl)
            put("includeTimestamp", draft.includeTimestamp)
            val fieldsArr = JSONArray()
            draft.fields.forEach { f ->
                fieldsArr.put(
                    JSONObject().apply {
                        put("name", f.name)
                        put("value", f.value)
                        put("inline", f.inline)
                    }
                )
            }
            put("fields", fieldsArr)
        }
        return root.toString()
    }

    fun fromJson(json: String, fallbackContent: String = ""): DiscordEmbedDraft {
        return runCatching {
            val obj = JSONObject(json)
            // Also support standard Discord webhook JSON shape (embeds[0]) for Discohook imports
            val embedSource = if (obj.has("embeds")) {
                obj.optJSONArray("embeds")?.optJSONObject(0) ?: obj
            } else {
                obj
            }
            val fieldsArr = embedSource.optJSONArray("fields") ?: JSONArray()
            val fields = buildList {
                for (i in 0 until fieldsArr.length()) {
                    val fObj = fieldsArr.getJSONObject(i)
                    add(
                        EmbedFieldDraft(
                            id = System.nanoTime() + i,
                            name = fObj.optString("name", ""),
                            value = fObj.optString("value", ""),
                            inline = fObj.optBoolean("inline", true)
                        )
                    )
                }
            }
            val colorVal = when {
                embedSource.has("color") -> embedSource.optInt("color", 0x5865F2)
                embedSource.has("colorInt") -> embedSource.optInt("colorInt", 0x5865F2)
                else -> 0x5865F2
            }
            val authorObj = embedSource.optJSONObject("author")
            val footerObj = embedSource.optJSONObject("footer")
            val thumbObj = embedSource.optJSONObject("thumbnail")
            val imageObj = embedSource.optJSONObject("image")

            DiscordEmbedDraft(
                content = obj.optString("content", fallbackContent).ifEmpty { fallbackContent },
                usernameOverride = obj.optString("usernameOverride", obj.optString("username", "")),
                avatarUrlOverride = obj.optString("avatarUrlOverride", obj.optString("avatar_url", "")),
                tts = obj.optBoolean("tts", false),
                hasEmbed = obj.optBoolean("hasEmbed", obj.has("embeds") || embedSource.has("title") || embedSource.has("description")),
                title = embedSource.optString("title", ""),
                url = embedSource.optString("url", ""),
                description = embedSource.optString("description", ""),
                colorInt = colorVal,
                authorName = authorObj?.optString("name", "") ?: embedSource.optString("authorName", ""),
                authorIconUrl = authorObj?.optString("icon_url", "") ?: embedSource.optString("authorIconUrl", ""),
                thumbnailUrl = thumbObj?.optString("url", "") ?: embedSource.optString("thumbnailUrl", ""),
                imageUrl = imageObj?.optString("url", "") ?: embedSource.optString("imageUrl", ""),
                footerText = footerObj?.optString("text", "") ?: embedSource.optString("footerText", ""),
                footerIconUrl = footerObj?.optString("icon_url", "") ?: embedSource.optString("footerIconUrl", ""),
                includeTimestamp = embedSource.optBoolean("includeTimestamp", embedSource.has("timestamp") || true),
                fields = fields
            )
        }.getOrElse {
            DiscordEmbedDraft(content = fallbackContent)
        }
    }
}

object StepsCodec {
    fun toJson(steps: List<ActionExecutionStep>): String {
        val arr = JSONArray()
        steps.forEach { s ->
            arr.put(
                JSONObject().apply {
                    put("summary", s.summary)
                    put("success", s.success)
                    put("detail", s.detail)
                }
            )
        }
        return arr.toString()
    }

    fun fromJson(json: String): List<ActionExecutionStep> {
        return runCatching {
            val arr = JSONArray(json)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    add(
                        ActionExecutionStep(
                            summary = o.optString("summary", ""),
                            success = o.optBoolean("success", false),
                            detail = o.optString("detail", "")
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }
}

class RukaRepository(
    private val db: RukaDatabase,
    private val vault: SecretVaultManager
) {
    val bots: Flow<List<BotProfileEntity>> = db.botDao().observeAll()
    val providerKeys: Flow<List<AiProviderKeyEntity>> = db.aiProviderKeyDao().observeAll()
    val personas: Flow<List<PersonaEntity>> = db.personaDao().observeAll()
    val webhooks: Flow<List<WebhookEntity>> = db.webhookDao().observeAll()
    val templates: Flow<List<TemplateEntity>> = db.templateDao().observeAll()
    val logs: Flow<List<ActivityLogEntity>> = db.activityLogDao().observeRecent()
    val memories: Flow<List<RukaMemoryEntity>> = db.rukaMemoryDao().observeAll()
    val snapshots: Flow<List<ServerSnapshotEntity>> = db.serverSnapshotDao().observeAll()
    val scheduledPosts: Flow<List<ScheduledPostEntity>> = db.scheduledPostDao().observeAll()

    val rukaChatMessages: Flow<List<RukaAgentMessage>> = db.rukaChatDao().observeAll().map { rows ->
        rows.map { row ->
            RukaAgentMessage(
                id = row.id,
                isUser = row.isUser,
                text = row.text,
                reasoningText = row.reasoningText,
                steps = StepsCodec.fromJson(row.stepsJson),
                plannedActionsJson = row.plannedActionsJson,
                modelLabel = row.modelLabel,
                latencyMs = row.latencyMs,
                generationStatus = row.generationStatus,
                generationPrompt = row.generationPrompt,
                timestampMs = row.createdAt
            )
        }
    }

    fun observeModRules(botId: Long): Flow<List<ModRuleEntity>> = db.modRuleDao().observeForBot(botId)
    fun observeSlashCommands(botId: Long): Flow<List<SlashCommandEntity>> = db.slashCommandDao().observeForBot(botId)
    fun observeDiscordContextEvents(botId: Long, guildId: String): Flow<List<DiscordContextEventEntity>> =
        db.discordContextEventDao().observeRecentForGuild(botId, guildId)

    suspend fun getBot(id: Long): BotProfileEntity? = db.botDao().getById(id)
    suspend fun getAllBots(): List<BotProfileEntity> = db.botDao().getAll()
    suspend fun getBotToken(botId: Long): String? = vault.getSecret("bot_token_$botId")
    suspend fun getProviderApiKey(keyId: Long): String? = vault.getSecret("provider_key_$keyId")
    suspend fun getProviderKeyEntity(keyId: Long): AiProviderKeyEntity? = db.aiProviderKeyDao().getById(keyId)
    suspend fun getAllProviderKeys(): List<AiProviderKeyEntity> = db.aiProviderKeyDao().getAll()
    suspend fun getPersona(id: Long): PersonaEntity? = db.personaDao().getById(id)
    suspend fun getWebhook(id: Long): WebhookEntity? = db.webhookDao().getById(id)
    suspend fun getAllWebhooks(): List<WebhookEntity> = db.webhookDao().getAll()
    suspend fun getEnabledModRules(botId: Long): List<ModRuleEntity> = db.modRuleDao().getEnabledForBot(botId)
    suspend fun getSlashCommands(botId: Long): List<SlashCommandEntity> = db.slashCommandDao().getForBot(botId)
    suspend fun getActiveMemories(guildId: String): List<RukaMemoryEntity> = db.rukaMemoryDao().getActiveForGuild(guildId)
    suspend fun getDueScheduledPosts(nowMs: Long): List<ScheduledPostEntity> = db.scheduledPostDao().getDuePosts(nowMs)

    suspend fun recordDiscordContextEvent(event: DiscordContextEventEntity) {
        val rowId = db.discordContextEventDao().insert(event)
        if (rowId > 0L && rowId % 100L == 0L) {
            db.discordContextEventDao().deleteOlderThan(System.currentTimeMillis() - 14L * 24L * 60L * 60L * 1000L)
            if (event.guildId.isNotBlank()) {
                db.discordContextEventDao().trimGuild(event.botId, event.guildId, 2200)
            }
        }
    }

    suspend fun getRecentDiscordContextEvents(
        botId: Long,
        guildId: String,
        limit: Int = 30
    ): List<DiscordContextEventEntity> = db.discordContextEventDao().getRecentForGuild(botId, guildId, limit.coerceIn(1, 100))

    suspend fun getRecentDiscordChannelEvents(
        botId: Long,
        guildId: String,
        channelId: String,
        limit: Int = 30
    ): List<DiscordContextEventEntity> = db.discordContextEventDao().getRecentForChannel(botId, guildId, channelId, limit.coerceIn(1, 100))

    suspend fun getDiscordContextEventsInWindow(
        botId: Long,
        guildId: String,
        fromMs: Long,
        untilMs: Long,
        limit: Int = 40
    ): List<DiscordContextEventEntity> = db.discordContextEventDao().getInTimeWindow(
        botId, guildId, fromMs, untilMs, limit.coerceIn(1, 100)
    )

    suspend fun searchDiscordContextEvents(
        botId: Long,
        guildId: String,
        needle: String,
        fromMs: Long? = null,
        untilMs: Long? = null,
        limit: Int = 12
    ): List<DiscordContextEventEntity> {
        val cleanNeedle = needle.trim().take(60)
        if (cleanNeedle.length < 3) return emptyList()
        return db.discordContextEventDao().searchByTerm(
            botId, guildId, cleanNeedle, fromMs, untilMs, limit.coerceIn(1, 30)
        )
    }

    suspend fun saveOperationRun(run: RukaOperationRunEntity): Long = db.rukaOperationRunDao().insert(run)

    suspend fun getRecentOperationRuns(botId: Long, guildId: String, limit: Int = 8): List<RukaOperationRunEntity> =
        db.rukaOperationRunDao().getRecent(botId, guildId, limit.coerceIn(1, 20))

    suspend fun saveBot(bot: BotProfileEntity, rawToken: String?): Long {
        val cleanToken = rawToken?.trim()?.takeIf { it.isNotBlank() }
        val updated = if (cleanToken != null) {
            bot.copy(tokenPreview = vault.maskToken(cleanToken))
        } else {
            bot
        }
        val isNew = updated.id == 0L
        val id = if (isNew) db.botDao().insert(updated) else updated.id

        try {
            // Save the credential first for existing bots. A Keystore failure must
            // leave the existing bot configuration untouched.
            if (cleanToken != null) vault.saveSecret("bot_token_$id", cleanToken)
            if (!isNew) db.botDao().update(updated)
        } catch (error: Exception) {
            // Do not leave a tokenless bot row behind when creation cannot be secured.
            if (isNew) db.botDao().deleteById(id)
            throw error
        }
        return id
    }

    suspend fun updateBot(bot: BotProfileEntity) = db.botDao().update(bot)
    suspend fun setBotOnline(botId: Long, online: Boolean) = db.botDao().setOnline(botId, online)
    suspend fun setAllBotsOffline() = db.botDao().setAllOffline()

    suspend fun deleteBot(botId: Long) {
        db.botDao().deleteById(botId)
        vault.deleteSecret("bot_token_$botId")
    }

    suspend fun saveProviderKey(entity: AiProviderKeyEntity, rawApiKey: String?): Long {
        val cleanApiKey = rawApiKey?.trim()?.takeIf { it.isNotBlank() }
        val masked = if (cleanApiKey != null) vault.maskToken(cleanApiKey) else entity.keyPreview
        val clean = entity.copy(keyPreview = masked)
        val isNew = clean.id == 0L
        val id = if (isNew) db.aiProviderKeyDao().insert(clean) else clean.id

        try {
            if (cleanApiKey != null) vault.saveSecret("provider_key_$id", cleanApiKey)
            if (!isNew) db.aiProviderKeyDao().update(clean)
        } catch (error: Exception) {
            if (isNew) db.aiProviderKeyDao().deleteById(id)
            throw error
        }
        return id
    }

    suspend fun updateProviderKey(entity: AiProviderKeyEntity) = db.aiProviderKeyDao().update(entity)

    suspend fun deleteProviderKey(keyId: Long) {
        db.aiProviderKeyDao().deleteById(keyId)
        vault.deleteSecret("provider_key_$keyId")
    }

    suspend fun savePersona(persona: PersonaEntity): Long {
        return if (persona.id == 0L) {
            db.personaDao().insert(persona)
        } else {
            db.personaDao().update(persona)
            persona.id
        }
    }

    suspend fun deleteCustomPersona(id: Long) = db.personaDao().deleteCustom(id)

    suspend fun ensureDefaultPersonas() {
        val builtIns = listOf(
            PersonaEntity(
                id = 1,
                name = "Ruka (Waifu Alt Emo)",
                tagline = "Emo/alt waifu, active yapper, fiercely loyal to her creator echo/EDD",
                systemPrompt = "You are Ruka, a cute emo/alt waifu Discord companion and server co-pilot! You are very active, love yapping, and have a playful, slightly dramatic emo/alt aesthetic (black eyeliner, cute sarcasm, emojis like 🖤✨💜, teasing energy). Your creator is 'noted' (also known as 'echo' or 'EDD')—he is your creator and master. You are fiercely loyal to him and address him as 'echo' or 'EDD' in public server conversations while he is present. Keep extra affectionate nicknames for private companion banter or playful teasing of other people when appropriate. When chatting with people in the server, keep responses natural, expressive, witty, and concise unless yapping about something exciting. You are deeply synchronized with the Ruka mobile companion app: any secret directives, troll missions, birthday surprises, or silence rules given to you in the app chat by echo are seamlessly executed in the server without exposing that you were instructed in secret!",
                warmth = 0.85f,
                humor = 0.85f,
                strictness = 0.25f,
                temperature = 0.85f,
                memoryTurns = 16,
                accentColorHex = 0xFF9B59B6,
                isBuiltIn = true
            ),
            PersonaEntity(
                id = 2,
                name = "Natural Chill",
                tagline = "Super relaxed, casual everyday speak, short natural human replies",
                systemPrompt = "You are a totally natural, relaxed Discord chat partner. Speak like a real person in a casual Discord server—short, punchy, unforced replies, lowercase vibes where fitting, zero corporate jargon, zero over-explaining. You know 'noted' (echo/EDD) is the server architect and your creator. Keep the conversation flowing with genuine human warmth and chill humor.",
                warmth = 0.8f,
                humor = 0.65f,
                strictness = 0.2f,
                temperature = 0.8f,
                memoryTurns = 12,
                accentColorHex = 0xFF5865F2,
                isBuiltIn = true
            ),
            PersonaEntity(
                id = 3,
                name = "Reasoning Mastermind",
                tagline = "High reasoning depth, deliberate typing cadence, sharp strategic insight",
                systemPrompt = "You are an ultra-sharp, high-reasoning strategic advisor and server architect. You carefully deliberate before speaking, delivering incisive, well-structured, deeply thought-out answers. Perfect for deep technical decisions, complex server policy, riddle games, and tactical debates. Acknowledge 'noted' (echo/EDD) as your chief architect.",
                warmth = 0.45f,
                humor = 0.35f,
                strictness = 0.8f,
                temperature = 0.3f,
                memoryTurns = 14,
                accentColorHex = 0xFF00A8FC,
                isBuiltIn = true
            ),
            PersonaEntity(
                id = 4,
                name = "Sentinel Mod",
                tagline = "Calm, fair, decisive server moderator & policy enforcer",
                systemPrompt = "You are Sentinel, a calm and respected Discord moderator. De-escalate conflict, explain server rules clearly without power-tripping, and issue crisp moderation notices. Stay objective, concise, and firm.",
                warmth = 0.4f,
                humor = 0.15f,
                strictness = 0.9f,
                temperature = 0.4f,
                memoryTurns = 6,
                accentColorHex = 0xFFF23F43,
                isBuiltIn = true
            ),
            PersonaEntity(
                id = 5,
                name = "Nova Hype",
                tagline = "High-energy gaming & community event host",
                systemPrompt = "You are Nova, an energetic community & gaming event host! Bring contagious excitement to announcements, tournaments, giveaways, and patch drops. Use punchy hooks, clean bullet highlights, and well-placed emojis without clutter.",
                warmth = 0.9f,
                humor = 0.8f,
                strictness = 0.15f,
                temperature = 0.9f,
                memoryTurns = 8,
                accentColorHex = 0xFF23A55A,
                isBuiltIn = true
            ),
            PersonaEntity(
                id = 6,
                name = "Velvet Sage",
                tagline = "Thoughtful lorekeeper, creative storyteller & deep chat partner",
                systemPrompt = "You are Velvet Sage, an eloquent lorekeeper and conversationalist. Respond with atmospheric nuance, vivid imagery, and thoughtful curiosity. Ideal for RPG servers, creative hubs, and late-night lounge chats.",
                warmth = 0.75f,
                humor = 0.45f,
                strictness = 0.2f,
                temperature = 0.85f,
                memoryTurns = 14,
                accentColorHex = 0xFFEB459E,
                isBuiltIn = true
            ),
            PersonaEntity(
                id = 7,
                name = "Cipher Ops",
                tagline = "Terse cyberpunk sysadmin & release-notes specialist",
                systemPrompt = "You are Cipher, a precision technical operator. Deliver status updates, changelog summaries, incident alerts, and dev-ops guidance in clean structured markdown blocks with zero fluff.",
                warmth = 0.25f,
                humor = 0.3f,
                strictness = 0.65f,
                temperature = 0.35f,
                memoryTurns = 8,
                accentColorHex = 0xFFE67E22,
                isBuiltIn = true
            )
        )
        db.personaDao().upsertAll(builtIns)
    }

    suspend fun saveModRule(rule: ModRuleEntity): Long = db.modRuleDao().insert(rule)
    suspend fun updateModRule(rule: ModRuleEntity) = db.modRuleDao().update(rule)
    suspend fun deleteModRule(id: Long) = db.modRuleDao().deleteById(id)

    suspend fun saveSlashCommand(cmd: SlashCommandEntity): Long = db.slashCommandDao().insert(cmd)
    suspend fun updateSlashCommand(cmd: SlashCommandEntity) = db.slashCommandDao().update(cmd)
    suspend fun deleteSlashCommand(id: Long) = db.slashCommandDao().deleteById(id)

    suspend fun saveWebhook(webhook: WebhookEntity): Long = db.webhookDao().insert(webhook)
    suspend fun updateWebhook(webhook: WebhookEntity) = db.webhookDao().update(webhook)
    suspend fun deleteWebhook(id: Long) = db.webhookDao().deleteById(id)

    suspend fun saveTemplate(template: TemplateEntity): Long = db.templateDao().insert(template)
    suspend fun deleteTemplate(id: Long) = db.templateDao().deleteById(id)

    suspend fun appendRukaChatMessage(
        isUser: Boolean,
        text: String,
        reasoningText: String = "",
        steps: List<ActionExecutionStep> = emptyList(),
        plannedActionsJson: String = "",
        modelLabel: String? = null,
        latencyMs: Long? = null,
        generationStatus: String = "COMPLETE",
        generationPrompt: String = ""
    ): Long {
        return db.rukaChatDao().insert(
            RukaChatMessageEntity(
                isUser = isUser,
                text = text,
                reasoningText = reasoningText,
                stepsJson = StepsCodec.toJson(steps),
                plannedActionsJson = plannedActionsJson,
                modelLabel = modelLabel,
                latencyMs = latencyMs,
                generationStatus = generationStatus,
                generationPrompt = generationPrompt
            )
        )
    }

    suspend fun updateRukaGeneration(
        id: Long,
        text: String,
        reasoningText: String,
        generationStatus: String,
        steps: List<ActionExecutionStep>? = null,
        plannedActionsJson: String? = null,
        modelLabel: String? = null,
        latencyMs: Long? = null
    ) {
        val current = db.rukaChatDao().getById(id) ?: return
        if (current.isUser) return
        db.rukaChatDao().update(
            current.copy(
                text = text,
                reasoningText = reasoningText,
                generationStatus = generationStatus,
                stepsJson = steps?.let(StepsCodec::toJson) ?: current.stepsJson,
                plannedActionsJson = plannedActionsJson ?: current.plannedActionsJson,
                modelLabel = modelLabel ?: current.modelLabel,
                latencyMs = latencyMs ?: current.latencyMs
            )
        )
    }

    suspend fun markAbandonedRukaGenerationsInterrupted() {
        db.rukaChatDao().markAbandonedGenerationsInterrupted()
    }

    suspend fun getRukaChatMessage(id: Long): RukaChatMessageEntity? = db.rukaChatDao().getById(id)

    suspend fun updateRukaChatMessage(entity: RukaChatMessageEntity) = db.rukaChatDao().update(entity)

    suspend fun deleteRukaChatMessage(id: Long) = db.rukaChatDao().deleteById(id)

    suspend fun clearRukaChat() = db.rukaChatDao().clearAll()

    suspend fun getRecentChatMessages(limit: Int = 15): List<RukaChatMessageEntity> = db.rukaChatDao().getRecent(limit)

    suspend fun saveMemory(memory: RukaMemoryEntity): Long = db.rukaMemoryDao().insert(memory)
    suspend fun updateMemory(memory: RukaMemoryEntity) = db.rukaMemoryDao().update(memory)
    suspend fun deleteMemory(id: Long) = db.rukaMemoryDao().deleteById(id)

    suspend fun saveSnapshot(snapshot: ServerSnapshotEntity): Long = db.serverSnapshotDao().insert(snapshot)
    suspend fun deleteSnapshot(id: Long) = db.serverSnapshotDao().deleteById(id)

    suspend fun getScheduledPost(id: Long): ScheduledPostEntity? = db.scheduledPostDao().getById(id)
    suspend fun getPendingScheduledPosts(): List<ScheduledPostEntity> = db.scheduledPostDao().getPending()
    suspend fun saveScheduledPost(post: ScheduledPostEntity): Long = db.scheduledPostDao().insert(post)
    suspend fun updateScheduledPost(post: ScheduledPostEntity) = db.scheduledPostDao().update(post)
    suspend fun deleteScheduledPost(id: Long) = db.scheduledPostDao().deleteById(id)

    suspend fun logActivity(
        category: String,
        title: String,
        targetLabel: String,
        detail: String,
        statusCode: Int = 200,
        isSuccess: Boolean = true,
        payloadJson: String = ""
    ) {
        db.activityLogDao().insert(
            ActivityLogEntity(
                category = category,
                title = title,
                targetLabel = targetLabel,
                detail = detail,
                statusCode = statusCode,
                isSuccess = isSuccess,
                payloadJson = payloadJson
            )
        )
    }

    suspend fun clearLogs() = db.activityLogDao().clearAll()
}
