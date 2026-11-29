package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

@Database(
    entities = [
        BotProfileEntity::class,
        AiProviderKeyEntity::class,
        PersonaEntity::class,
        ModRuleEntity::class,
        SlashCommandEntity::class,
        WebhookEntity::class,
        TemplateEntity::class,
        ActivityLogEntity::class,
        RukaChatMessageEntity::class,
        RukaMemoryEntity::class,
        ServerSnapshotEntity::class,
        ScheduledPostEntity::class,
        DiscordContextEventEntity::class,
        RukaOperationRunEntity::class
    ],
    version = 7,
    exportSchema = false
)
abstract class RukaDatabase : RoomDatabase() {
    abstract fun botDao(): BotDao
    abstract fun aiProviderKeyDao(): AiProviderKeyDao
    abstract fun personaDao(): PersonaDao
    abstract fun modRuleDao(): ModRuleDao
    abstract fun slashCommandDao(): SlashCommandDao
    abstract fun webhookDao(): WebhookDao
    abstract fun templateDao(): TemplateDao
    abstract fun activityLogDao(): ActivityLogDao
    abstract fun rukaChatDao(): RukaChatDao
    abstract fun rukaMemoryDao(): RukaMemoryDao
    abstract fun serverSnapshotDao(): ServerSnapshotDao
    abstract fun scheduledPostDao(): ScheduledPostDao
    abstract fun discordContextEventDao(): DiscordContextEventDao
    abstract fun rukaOperationRunDao(): RukaOperationRunDao

    companion object {
        @Volatile
        private var INSTANCE: RukaDatabase? = null

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE bot_profiles ADD COLUMN allowDiscordAdminAgent INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE bot_profiles ADD COLUMN adminUserIds TEXT NOT NULL DEFAULT ''")
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE bot_profiles ADD COLUMN requireMentionInWatched INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE ai_provider_keys ADD COLUMN isFallback INTEGER NOT NULL DEFAULT 0")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS ruka_chat_messages (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        isUser INTEGER NOT NULL,
                        text TEXT NOT NULL,
                        stepsJson TEXT NOT NULL DEFAULT '[]',
                        modelLabel TEXT,
                        latencyMs INTEGER,
                        createdAt INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS ruka_memories (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        guildId TEXT NOT NULL,
                        title TEXT NOT NULL,
                        fact TEXT NOT NULL,
                        isPinned INTEGER NOT NULL DEFAULT 1,
                        createdAt INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS server_snapshots (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        guildId TEXT NOT NULL,
                        guildName TEXT NOT NULL,
                        summary TEXT NOT NULL,
                        snapshotJson TEXT NOT NULL,
                        createdAt INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS scheduled_posts (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        title TEXT NOT NULL,
                        targetLabel TEXT NOT NULL,
                        destinationMode TEXT NOT NULL,
                        webhookId INTEGER,
                        botId INTEGER,
                        channelId TEXT NOT NULL,
                        embedJson TEXT NOT NULL,
                        scheduledAtMs INTEGER NOT NULL,
                        status TEXT NOT NULL DEFAULT 'PENDING',
                        errorDetail TEXT NOT NULL DEFAULT '',
                        createdAt INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE bot_profiles ADD COLUMN modLogChannelId TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE ruka_chat_messages ADD COLUMN plannedActionsJson TEXT NOT NULL DEFAULT ''")
            }
        }

        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE ruka_chat_messages ADD COLUMN reasoningText TEXT NOT NULL DEFAULT ''")
            }
        }

        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS discord_context_events (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        eventKey TEXT NOT NULL,
                        botId INTEGER NOT NULL,
                        guildId TEXT NOT NULL,
                        channelId TEXT NOT NULL,
                        channelName TEXT NOT NULL,
                        eventType TEXT NOT NULL,
                        actorId TEXT NOT NULL,
                        actorName TEXT NOT NULL,
                        actorIsBot INTEGER NOT NULL,
                        targetId TEXT NOT NULL,
                        targetName TEXT NOT NULL,
                        messageId TEXT NOT NULL,
                        replyToMessageId TEXT NOT NULL,
                        content TEXT NOT NULL,
                        metadataJson TEXT NOT NULL,
                        createdAt INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_discord_context_events_eventKey ON discord_context_events(eventKey)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_discord_context_events_botId_guildId_createdAt ON discord_context_events(botId, guildId, createdAt)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_discord_context_events_guildId_channelId_createdAt ON discord_context_events(guildId, channelId, createdAt)")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS ruka_operation_runs (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        botId INTEGER NOT NULL,
                        guildId TEXT NOT NULL,
                        channelId TEXT NOT NULL,
                        actorId TEXT NOT NULL,
                        actorName TEXT NOT NULL,
                        requestText TEXT NOT NULL,
                        replyText TEXT NOT NULL,
                        actionsJson TEXT NOT NULL,
                        stepsJson TEXT NOT NULL,
                        status TEXT NOT NULL,
                        createdAt INTEGER NOT NULL,
                        completedAt INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_ruka_operation_runs_botId_guildId_createdAt ON ruka_operation_runs(botId, guildId, createdAt)")
            }
        }

        private val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE ruka_chat_messages ADD COLUMN generationStatus TEXT NOT NULL DEFAULT 'COMPLETE'")
                db.execSQL("ALTER TABLE ruka_chat_messages ADD COLUMN generationPrompt TEXT NOT NULL DEFAULT ''")
            }
        }

        fun getInstance(context: Context): RukaDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    RukaDatabase::class.java,
                    "ruka_companion.db"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7)
                    .addCallback(SeedCallback())
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }

    private class SeedCallback : Callback() {
        override fun onCreate(db: SupportSQLiteDatabase) {
            super.onCreate(db)
            val database = INSTANCE ?: return
            CoroutineScope(Dispatchers.IO).launch {
                seedDefaults(database)
            }
        }

        private suspend fun seedDefaults(db: RukaDatabase) {
            db.personaDao().insertAll(
                listOf(
                    PersonaEntity(
                        id = 1,
                        name = "Ruka Core",
                        tagline = "Sharp, loyal, witty Discord co-pilot with crisp personality",
                        systemPrompt = "You are Ruka, a sharp, expressive, and genuinely helpful Discord companion. Speak with natural rhythm, clever wit, and warm confidence—never sound robotic or overly corporate. Format Discord messages cleanly with markdown when helpful, and keep answers punchy.",
                        warmth = 0.8f,
                        humor = 0.7f,
                        strictness = 0.3f,
                        temperature = 0.8f,
                        memoryTurns = 10,
                        accentColorHex = 0xFF5865F2,
                        isBuiltIn = true
                    ),
                    PersonaEntity(
                        id = 2,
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
                        id = 3,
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
                        id = 4,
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
                        id = 5,
                        name = "Cipher Ops",
                        tagline = "Terse cyberpunk sysadmin & release-notes specialist",
                        systemPrompt = "You are Cipher, a precision technical operator. Deliver status updates, changelog summaries, incident alerts, and dev-ops guidance in clean structured markdown blocks with zero fluff.",
                        warmth = 0.25f,
                        humor = 0.3f,
                        strictness = 0.65f,
                        temperature = 0.35f,
                        memoryTurns = 8,
                        accentColorHex = 0xFF00A8FC,
                        isBuiltIn = true
                    )
                )
            )

            db.templateDao().insertAll(
                listOf(
                    TemplateEntity(
                        title = "Server Patch Notes",
                        category = "Announcements",
                        content = "@everyone New update is live!",
                        embedJson = """{"title":"Release v2.4 — What's New","description":"We just deployed fresh channel updates, bot intelligence upgrades, and QoL fixes.","colorInt":5793266,"authorName":"Server Engineering","footerText":"Deployed via Ruka","includeTimestamp":true,"fields":[{"name":"Added","value":"• Multi-provider AI slash commands\n• Automated welcome cards","inline":false},{"name":"Improved","value":"• Auto-mod response latency","inline":false}]}"""
                    ),
                    TemplateEntity(
                        title = "Community Event Night",
                        category = "Events",
                        content = "Squad up! Tonight's community session starts soon.",
                        embedJson = """{"title":"Friday Community Night","description":"Join voice lobby **#arena-1** at **8:00 PM** for custom matches, trivia, and role rewards!","colorInt":2336090,"authorName":"Events Crew","footerText":"React below to RSVP","includeTimestamp":true,"fields":[{"name":"Mode","value":"Custom Brackets","inline":true},{"name":"Reward","value":"VIP Champion Role","inline":true}]}"""
                    ),
                    TemplateEntity(
                        title = "Moderation Notice",
                        category = "Moderation",
                        content = "",
                        embedJson = """{"title":"Channel Guidelines Reminder","description":"Please keep discussions respectful, avoid unsolicited invite links, and stay on topic in this channel.","colorInt":15875907,"authorName":"Moderation Team","footerText":"Server Safety & Standards","includeTimestamp":true,"fields":[{"name":"Action","value":"Automated filter active","inline":true},{"name":"Appeals","value":"Open a Mod Ticket","inline":true}]}"""
                    ),
                    TemplateEntity(
                        title = "Welcome Member Card",
                        category = "Welcome",
                        content = "A new challenger has entered the server!",
                        embedJson = """{"title":"Welcome to the Community!","description":"Grab your roles in **#roles**, read **#rules**, and introduce yourself in **#general**.","colorInt":43260,"authorName":"Greeter Bot","footerText":"Enjoy your stay","includeTimestamp":true,"fields":[{"name":"Step 1","value":"Pick your ping roles","inline":true},{"name":"Step 2","value":"Say hello!","inline":true}]}"""
                    )
                )
            )
        }
    }
}
