package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.withTransaction
import androidx.room.migration.Migration
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

@Database(
    entities = [
        WorkspaceEntity::class,
        ConversationEntity::class,
        MessageEntity::class,
        KnowledgeNodeEntity::class,
        KnowledgeEdgeEntity::class,
        WorkflowEntity::class,
        ModelCollectionEntity::class,
        RecentModelEntity::class,
        DevFileEntity::class,
        CreationCheckpointEntity::class,
        CreativeAssetEntity::class,
        ExtensionEntity::class,
        ProactiveJobEntity::class,
        OffloadedTaskEntity::class,
        LocalSourceArtifactEntity::class,
        FileCacheEntity::class,
        PatchRecordEntity::class,
        ProjectMemoryEntity::class,
        EventCacheEntity::class,
        OutboxCommandEntity::class,
        CodeIndexCacheEntity::class,
        PendingVoiceActionEntity::class,
        SyncCursorEntity::class,
        ProviderCooldownEntity::class,
        DraftBuildEntity::class,
        ChatAttachmentEntity::class,
        DeletedCreationTombstoneEntity::class,
        ModelCallDiagnosticEntity::class,
        ExternalSyncStateEntity::class,
        RemoteChatBindingEntity::class,
        ChatTaskRecordEntity::class,
        WorkLogEntity::class,
        CreationRegistryEntity::class,
        UserPreferenceEntity::class,
        ConversationDraftEntity::class,
        AgentRunEntity::class,
        AgentStepCheckpointEntity::class,
        AgentEventEntity::class
    ],
    version = AioDatabase.CURRENT_VERSION,
    exportSchema = true
)
abstract class AioDatabase : RoomDatabase() {
    abstract fun workspaceDao(): WorkspaceDao
    abstract fun conversationDao(): ConversationDao
    abstract fun messageDao(): MessageDao
    abstract fun knowledgeDao(): KnowledgeDao
    abstract fun workflowDao(): WorkflowDao
    abstract fun modelCatalogDao(): ModelCatalogDao
    abstract fun devFileDao(): DevFileDao
    abstract fun creationCheckpointDao(): CreationCheckpointDao
    abstract fun creativeAssetDao(): CreativeAssetDao
    abstract fun extensionDao(): ExtensionDao
    abstract fun offloadedTaskDao(): OffloadedTaskDao
    abstract fun localSourceArtifactDao(): LocalSourceArtifactDao
    abstract fun fileCacheDao(): FileCacheDao
    abstract fun patchJournalDao(): PatchJournalDao
    abstract fun projectMemoryDao(): ProjectMemoryDao
    abstract fun eventCacheDao(): EventCacheDao
    abstract fun outboxCommandDao(): OutboxCommandDao
    abstract fun codeIndexCacheDao(): CodeIndexCacheDao
    abstract fun pendingVoiceActionDao(): PendingVoiceActionDao
    abstract fun syncCursorDao(): SyncCursorDao
    abstract fun providerCooldownDao(): ProviderCooldownDao
    abstract fun draftBuildDao(): DraftBuildDao
    abstract fun chatAttachmentDao(): ChatAttachmentDao
    abstract fun deletedCreationTombstoneDao(): DeletedCreationTombstoneDao
    abstract fun modelCallDiagnosticDao(): ModelCallDiagnosticDao
    abstract fun externalSyncStateDao(): ExternalSyncStateDao
    abstract fun remoteChatBindingDao(): RemoteChatBindingDao
    abstract fun chatTaskRecordDao(): ChatTaskRecordDao
    abstract fun workLogDao(): WorkLogDao
    abstract fun creationRegistryDao(): CreationRegistryDao
    abstract fun userPreferenceDao(): UserPreferenceDao
    abstract fun conversationDraftDao(): ConversationDraftDao
    abstract fun agentPersistenceDao(): AgentPersistenceDao

    companion object {
        const val CURRENT_VERSION = 13
        const val DB_NAME = "aio_mobile_studio.db"
        private const val MAX_BACKUPS = 3

        val MIGRATION_2_3: Migration = object : Migration(2, 3) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE dev_files ADD COLUMN isStarred INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE creative_assets ADD COLUMN isStarred INTEGER NOT NULL DEFAULT 0")
            }
        }

        val MIGRATION_3_4: Migration = object : Migration(3, 4) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `creation_checkpoints` (
                        `id` TEXT NOT NULL,
                        `creationId` TEXT NOT NULL,
                        `versionNumber` INTEGER NOT NULL,
                        `title` TEXT NOT NULL,
                        `language` TEXT NOT NULL,
                        `rawSource` TEXT NOT NULL,
                        `note` TEXT NOT NULL,
                        `createdAtMillis` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_creation_checkpoints_creationId_versionNumber` ON `creation_checkpoints` (`creationId`, `versionNumber`)"
                )
            }
        }

        val MIGRATION_4_5: Migration = object : Migration(4, 5) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `offloaded_tasks` (
                        `taskId` TEXT NOT NULL,
                        `conversationId` TEXT NOT NULL,
                        `messageId` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `prompt` TEXT NOT NULL,
                        `targetType` TEXT NOT NULL,
                        `repoFullName` TEXT NOT NULL,
                        `runnerMode` TEXT NOT NULL,
                        `phase` TEXT NOT NULL,
                        `seq` INTEGER NOT NULL,
                        `lastEtag` TEXT NOT NULL,
                        `reasoningSummary` TEXT NOT NULL,
                        `stepsJson` TEXT NOT NULL,
                        `activityJson` TEXT NOT NULL,
                        `screenshotPathsJson` TEXT NOT NULL,
                        `localScreenshotPathsJson` TEXT NOT NULL,
                        `verificationJson` TEXT NOT NULL,
                        `artifactRepoPath` TEXT NOT NULL,
                        `localArtifactPath` TEXT NOT NULL,
                        `localCreationId` TEXT NOT NULL,
                        `workflowRunUrl` TEXT NOT NULL,
                        `codespaceName` TEXT NOT NULL,
                        `errorMessage` TEXT NOT NULL,
                        `createdAtMillis` INTEGER NOT NULL,
                        `updatedAtMillis` INTEGER NOT NULL,
                        PRIMARY KEY(`taskId`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_offloaded_tasks_conversationId_updatedAtMillis` ON `offloaded_tasks` (`conversationId`, `updatedAtMillis`)"
                )
            }
        }

        val MIGRATION_5_6: Migration = object : Migration(5, 6) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE messages ADD COLUMN isPastedText INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE messages ADD COLUMN pastedArtifactId TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE messages ADD COLUMN pastedLineCount INTEGER NOT NULL DEFAULT 0")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `local_source_artifacts` (
                        `id` TEXT NOT NULL,
                        `conversationId` TEXT NOT NULL,
                        `label` TEXT NOT NULL,
                        `language` TEXT NOT NULL,
                        `content` TEXT NOT NULL,
                        `lineCount` INTEGER NOT NULL,
                        `charCount` INTEGER NOT NULL,
                        `createdAtMillis` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_local_source_artifacts_conversationId_createdAtMillis` ON `local_source_artifacts` (`conversationId`, `createdAtMillis`)"
                )
            }
        }

        val MIGRATION_6_7: Migration = object : Migration(6, 7) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `file_cache` (
                        `path` TEXT NOT NULL,
                        `projectId` TEXT NOT NULL,
                        `content` TEXT NOT NULL,
                        `contentHash` TEXT NOT NULL,
                        `lineCount` INTEGER NOT NULL,
                        `structureSummary` TEXT NOT NULL,
                        `lastReadAt` INTEGER NOT NULL,
                        `lastModifiedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`path`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_file_cache_projectId_lastModifiedAt` ON `file_cache` (`projectId`, `lastModifiedAt`)"
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `patch_journal` (
                        `id` TEXT NOT NULL,
                        `projectId` TEXT NOT NULL,
                        `filePath` TEXT NOT NULL,
                        `oldHash` TEXT NOT NULL,
                        `newHash` TEXT NOT NULL,
                        `oldString` TEXT NOT NULL,
                        `newString` TEXT NOT NULL,
                        `unifiedDiff` TEXT NOT NULL,
                        `reason` TEXT,
                        `syntaxOk` INTEGER NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_patch_journal_projectId_createdAt` ON `patch_journal` (`projectId`, `createdAt`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_patch_journal_filePath_createdAt` ON `patch_journal` (`filePath`, `createdAt`)"
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `project_memory` (
                        `id` TEXT NOT NULL,
                        `projectId` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `content` TEXT NOT NULL,
                        `type` TEXT NOT NULL,
                        `tags` TEXT NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        `stale` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_project_memory_projectId_type_updatedAt` ON `project_memory` (`projectId`, `type`, `updatedAt`)"
                )
            }
        }

        val MIGRATION_7_8: Migration = object : Migration(7, 8) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE dev_files ADD COLUMN isPinned INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE dev_files ADD COLUMN approvalState TEXT NOT NULL DEFAULT 'APPROVED'")
                db.execSQL("ALTER TABLE dev_files ADD COLUMN thumbnailPath TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE dev_files ADD COLUMN identityHash TEXT NOT NULL DEFAULT ''")

                db.execSQL("ALTER TABLE creative_assets ADD COLUMN isPinned INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE creative_assets ADD COLUMN thumbnailPath TEXT NOT NULL DEFAULT ''")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `event_cache` (
                        `id` TEXT NOT NULL,
                        `projectId` TEXT NOT NULL,
                        `seq` INTEGER NOT NULL,
                        `type` TEXT NOT NULL,
                        `payloadJson` TEXT NOT NULL,
                        `idempotencyKey` TEXT NOT NULL,
                        `actor` TEXT NOT NULL,
                        `applied` INTEGER NOT NULL,
                        `createdAtMillis` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_event_cache_projectId_seq` ON `event_cache` (`projectId`, `seq`)"
                )

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `outbox_commands` (
                        `clientCommandId` TEXT NOT NULL,
                        `projectId` TEXT NOT NULL,
                        `commandType` TEXT NOT NULL,
                        `payloadJson` TEXT NOT NULL,
                        `baseVersionHash` TEXT NOT NULL,
                        `status` TEXT NOT NULL,
                        `retryCount` INTEGER NOT NULL,
                        `errorCode` TEXT NOT NULL,
                        `createdAtMillis` INTEGER NOT NULL,
                        `updatedAtMillis` INTEGER NOT NULL,
                        PRIMARY KEY(`clientCommandId`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_outbox_commands_projectId_status_createdAtMillis` ON `outbox_commands` (`projectId`, `status`, `createdAtMillis`)"
                )

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `code_index_cache` (
                        `cacheKey` TEXT NOT NULL,
                        `projectId` TEXT NOT NULL,
                        `filePath` TEXT NOT NULL,
                        `fileHash` TEXT NOT NULL,
                        `indexVersion` INTEGER NOT NULL,
                        `coveragePercent` INTEGER NOT NULL,
                        `indexJson` TEXT NOT NULL,
                        `updatedAtMillis` INTEGER NOT NULL,
                        PRIMARY KEY(`cacheKey`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_code_index_cache_projectId_filePath` ON `code_index_cache` (`projectId`, `filePath`)"
                )

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `pending_voice_actions` (
                        `id` TEXT NOT NULL,
                        `rawTranscript` TEXT NOT NULL,
                        `normalizedIntent` TEXT NOT NULL,
                        `targetAction` TEXT NOT NULL,
                        `confidence` REAL NOT NULL,
                        `classification` TEXT NOT NULL,
                        `spokenPrompt` TEXT NOT NULL,
                        `status` TEXT NOT NULL,
                        `expiresAtMillis` INTEGER NOT NULL,
                        `createdAtMillis` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `sync_cursors` (
                        `projectId` TEXT NOT NULL,
                        `lastAppliedSeq` INTEGER NOT NULL,
                        `lastSnapshotHash` TEXT NOT NULL,
                        `activeBuildJobId` TEXT NOT NULL,
                        `activeBuildPhase` TEXT NOT NULL,
                        `focusingOn` TEXT NOT NULL,
                        `issueCount` INTEGER NOT NULL,
                        `progressPercent` INTEGER NOT NULL,
                        `updatedAtMillis` INTEGER NOT NULL,
                        PRIMARY KEY(`projectId`)
                    )
                    """.trimIndent()
                )

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `provider_cooldowns` (
                        `providerId` TEXT NOT NULL,
                        `reason` TEXT NOT NULL,
                        `retryAfterMillis` INTEGER NOT NULL,
                        `resetAtMillis` INTEGER NOT NULL,
                        `fallbackProviderId` TEXT NOT NULL,
                        `updatedAtMillis` INTEGER NOT NULL,
                        PRIMARY KEY(`providerId`)
                    )
                    """.trimIndent()
                )

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `draft_builds` (
                        `id` TEXT NOT NULL,
                        `workspaceId` TEXT NOT NULL,
                        `projectId` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `creationType` TEXT NOT NULL,
                        `status` TEXT NOT NULL,
                        `entryPath` TEXT NOT NULL,
                        `rawSource` TEXT NOT NULL,
                        `versionHash` TEXT NOT NULL,
                        `issueCount` INTEGER NOT NULL,
                        `linkedCreationId` TEXT NOT NULL,
                        `createdAtMillis` INTEGER NOT NULL,
                        `updatedAtMillis` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_draft_builds_workspaceId_updatedAtMillis` ON `draft_builds` (`workspaceId`, `updatedAtMillis`)"
                )
            }
        }

        val MIGRATION_8_9: Migration = object : Migration(8, 9) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE conversations ADD COLUMN boundProjectId TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE conversations ADD COLUMN autoFallbackEnabled INTEGER NOT NULL DEFAULT 0")

                db.execSQL("ALTER TABLE messages ADD COLUMN actualModelUsed TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE messages ADD COLUMN switchNotice TEXT NOT NULL DEFAULT ''")

                db.execSQL("ALTER TABLE dev_files ADD COLUMN projectId TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE dev_files ADD COLUMN versionNumber INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE dev_files ADD COLUMN fileTreeJson TEXT NOT NULL DEFAULT '[]'")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `provider_cooldowns_v9` (
                        `cooldownKey` TEXT NOT NULL,
                        `providerId` TEXT NOT NULL,
                        `modelId` TEXT NOT NULL,
                        `accountKeyHash` TEXT NOT NULL,
                        `reason` TEXT NOT NULL,
                        `statusCode` INTEGER NOT NULL,
                        `sourceHeader` TEXT NOT NULL,
                        `retryAfterMillis` INTEGER NOT NULL,
                        `resetAtMillis` INTEGER NOT NULL,
                        `fallbackProviderId` TEXT NOT NULL,
                        `updatedAtMillis` INTEGER NOT NULL,
                        PRIMARY KEY(`cooldownKey`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT OR IGNORE INTO `provider_cooldowns_v9` (
                        `cooldownKey`, `providerId`, `modelId`, `accountKeyHash`, `reason`,
                        `statusCode`, `sourceHeader`, `retryAfterMillis`, `resetAtMillis`,
                        `fallbackProviderId`, `updatedAtMillis`
                    )
                    SELECT
                        `providerId` || '____',
                        `providerId`,
                        '',
                        '',
                        `reason`,
                        429,
                        '',
                        `retryAfterMillis`,
                        `resetAtMillis`,
                        `fallbackProviderId`,
                        `updatedAtMillis`
                    FROM `provider_cooldowns`
                    """.trimIndent()
                )
                db.execSQL("DROP TABLE IF EXISTS `provider_cooldowns`")
                db.execSQL("ALTER TABLE `provider_cooldowns_v9` RENAME TO `provider_cooldowns`")
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_provider_cooldowns_providerId_modelId` ON `provider_cooldowns` (`providerId`, `modelId`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_provider_cooldowns_resetAtMillis` ON `provider_cooldowns` (`resetAtMillis`)"
                )

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `chat_attachments` (
                        `id` TEXT NOT NULL,
                        `messageId` TEXT NOT NULL,
                        `conversationId` TEXT NOT NULL,
                        `mimeType` TEXT NOT NULL,
                        `displayName` TEXT NOT NULL,
                        `localFilePath` TEXT NOT NULL,
                        `thumbnailPath` TEXT NOT NULL,
                        `byteSize` INTEGER NOT NULL,
                        `widthPx` INTEGER NOT NULL,
                        `heightPx` INTEGER NOT NULL,
                        `sha256` TEXT NOT NULL,
                        `createdAtMillis` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_chat_attachments_conversationId_messageId` ON `chat_attachments` (`conversationId`, `messageId`)"
                )

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `deleted_creation_tombstones` (
                        `creationId` TEXT NOT NULL,
                        `projectId` TEXT NOT NULL,
                        `conversationId` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `entryPath` TEXT NOT NULL,
                        `sourceHash` TEXT NOT NULL,
                        `backupJson` TEXT NOT NULL,
                        `deletedAtMillis` INTEGER NOT NULL,
                        `expiresAtMillis` INTEGER NOT NULL,
                        PRIMARY KEY(`creationId`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_deleted_creation_tombstones_expiresAtMillis` ON `deleted_creation_tombstones` (`expiresAtMillis`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_deleted_creation_tombstones_conversationId` ON `deleted_creation_tombstones` (`conversationId`)"
                )

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `model_call_diagnostics` (
                        `id` TEXT NOT NULL,
                        `conversationId` TEXT NOT NULL,
                        `requestedProviderId` TEXT NOT NULL,
                        `requestedModelId` TEXT NOT NULL,
                        `actualProviderId` TEXT NOT NULL,
                        `actualModelId` TEXT NOT NULL,
                        `routePath` TEXT NOT NULL,
                        `thinkingLevel` TEXT NOT NULL,
                        `statusCode` INTEGER NOT NULL,
                        `latencyMs` INTEGER NOT NULL,
                        `promptTokens` INTEGER NOT NULL,
                        `cachedTokens` INTEGER NOT NULL,
                        `outputTokens` INTEGER NOT NULL,
                        `success` INTEGER NOT NULL,
                        `errorSummary` TEXT NOT NULL,
                        `createdAtMillis` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_model_call_diagnostics_createdAtMillis` ON `model_call_diagnostics` (`createdAtMillis`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_model_call_diagnostics_conversationId_createdAtMillis` ON `model_call_diagnostics` (`conversationId`, `createdAtMillis`)"
                )

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `external_sync_state` (
                        `syncKey` TEXT NOT NULL,
                        `projectId` TEXT NOT NULL,
                        `targetType` TEXT NOT NULL,
                        `relativePath` TEXT NOT NULL,
                        `localHash` TEXT NOT NULL,
                        `remoteHash` TEXT NOT NULL,
                        `lastSyncedAtMillis` INTEGER NOT NULL,
                        `conflictState` TEXT NOT NULL,
                        PRIMARY KEY(`syncKey`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_external_sync_state_projectId_targetType` ON `external_sync_state` (`projectId`, `targetType`)"
                )
            }
        }

        val MIGRATION_9_10: Migration = object : Migration(9, 10) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `remote_chat_bindings` (
                        `id` TEXT NOT NULL,
                        `localConversationId` TEXT NOT NULL,
                        `accountId` TEXT NOT NULL,
                        `remoteConversationId` TEXT NOT NULL,
                        `lastResponseId` TEXT NOT NULL,
                        `lastChoiceId` TEXT NOT NULL,
                        `remoteTitle` TEXT NOT NULL,
                        `lastSyncedAtMillis` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_remote_chat_bindings_localConversationId_accountId` ON `remote_chat_bindings` (`localConversationId`, `accountId`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_remote_chat_bindings_remoteConversationId` ON `remote_chat_bindings` (`remoteConversationId`)"
                )

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `chat_task_records` (
                        `conversationId` TEXT NOT NULL,
                        `currentRequest` TEXT NOT NULL,
                        `planJson` TEXT NOT NULL,
                        `currentStepIndex` INTEGER NOT NULL,
                        `currentStepTitle` TEXT NOT NULL,
                        `pendingToolCallJson` TEXT NOT NULL,
                        `lastGoodSnapshotHash` TEXT NOT NULL,
                        `remoteChatIdsJson` TEXT NOT NULL,
                        `status` TEXT NOT NULL,
                        `activeCreationId` TEXT NOT NULL,
                        `updatedAtMillis` INTEGER NOT NULL,
                        PRIMARY KEY(`conversationId`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_chat_task_records_conversationId` ON `chat_task_records` (`conversationId`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_chat_task_records_updatedAtMillis` ON `chat_task_records` (`updatedAtMillis`)"
                )

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `work_logs` (
                        `id` TEXT NOT NULL,
                        `conversationId` TEXT NOT NULL,
                        `messageId` TEXT NOT NULL,
                        `stepIndex` INTEGER NOT NULL,
                        `stepTitle` TEXT NOT NULL,
                        `toolName` TEXT NOT NULL,
                        `inputSummary` TEXT NOT NULL,
                        `outputSummary` TEXT NOT NULL,
                        `exitCode` INTEGER NOT NULL,
                        `durationMs` INTEGER NOT NULL,
                        `findingsJson` TEXT NOT NULL,
                        `status` TEXT NOT NULL,
                        `createdAtMillis` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_work_logs_messageId` ON `work_logs` (`messageId`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_work_logs_conversationId_stepIndex` ON `work_logs` (`conversationId`, `stepIndex`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_work_logs_createdAtMillis` ON `work_logs` (`createdAtMillis`)"
                )

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `creation_registry` (
                        `creationId` TEXT NOT NULL,
                        `projectId` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `relativeFilePath` TEXT NOT NULL,
                        `entryPath` TEXT NOT NULL,
                        `sourceHash` TEXT NOT NULL,
                        `updatedAtMillis` INTEGER NOT NULL,
                        PRIMARY KEY(`creationId`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_creation_registry_creationId` ON `creation_registry` (`creationId`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_creation_registry_projectId` ON `creation_registry` (`projectId`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_creation_registry_relativeFilePath` ON `creation_registry` (`relativeFilePath`)"
                )
            }
        }

        val MIGRATION_10_11: Migration = object : Migration(10, 11) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `user_preferences` (
                        `key` TEXT NOT NULL,
                        `category` TEXT NOT NULL,
                        `value` TEXT NOT NULL,
                        `sourcePrompt` TEXT NOT NULL,
                        `updatedAtMillis` INTEGER NOT NULL,
                        PRIMARY KEY(`key`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_user_preferences_category` ON `user_preferences` (`category`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_user_preferences_updatedAtMillis` ON `user_preferences` (`updatedAtMillis`)"
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `conversation_drafts` (
                        `conversationId` TEXT NOT NULL,
                        `draftText` TEXT NOT NULL,
                        `updatedAtMillis` INTEGER NOT NULL,
                        PRIMARY KEY(`conversationId`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_conversation_drafts_updatedAtMillis` ON `conversation_drafts` (`updatedAtMillis`)"
                )
            }
        }

        val MIGRATION_11_12: Migration = object : Migration(11, 12) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `agent_runs` (
                        `runId` TEXT NOT NULL,
                        `conversationId` TEXT NOT NULL,
                        `projectId` TEXT NOT NULL,
                        `geminiSessionId` TEXT NOT NULL,
                        `prompt` TEXT NOT NULL,
                        `status` TEXT NOT NULL,
                        `mediaManifestJson` TEXT NOT NULL,
                        `createdAtMillis` INTEGER NOT NULL,
                        `updatedAtMillis` INTEGER NOT NULL,
                        PRIMARY KEY(`runId`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_agent_runs_conversationId` ON `agent_runs` (`conversationId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_agent_runs_projectId` ON `agent_runs` (`projectId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_agent_runs_status` ON `agent_runs` (`status`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_agent_runs_updatedAtMillis` ON `agent_runs` (`updatedAtMillis`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `agent_step_checkpoints` (
                        `id` TEXT NOT NULL,
                        `runId` TEXT NOT NULL,
                        `stepIndex` INTEGER NOT NULL,
                        `stepId` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `status` TEXT NOT NULL,
                        `detail` TEXT NOT NULL,
                        `updatedAtMillis` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_agent_step_checkpoints_runId_stepIndex` ON `agent_step_checkpoints` (`runId`, `stepIndex`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_agent_step_checkpoints_updatedAtMillis` ON `agent_step_checkpoints` (`updatedAtMillis`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `agent_events` (
                        `id` TEXT NOT NULL,
                        `runId` TEXT NOT NULL,
                        `conversationId` TEXT NOT NULL,
                        `projectId` TEXT NOT NULL,
                        `eventType` TEXT NOT NULL,
                        `payloadJson` TEXT NOT NULL,
                        `createdAtMillis` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_agent_events_runId_createdAtMillis` ON `agent_events` (`runId`, `createdAtMillis`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_agent_events_conversationId` ON `agent_events` (`conversationId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_agent_events_eventType` ON `agent_events` (`eventType`)")
            }
        }

        val MIGRATION_12_13: Migration = object : Migration(12, 13) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `file_cache_new` (
                        `path` TEXT NOT NULL,
                        `projectId` TEXT NOT NULL,
                        `content` TEXT NOT NULL,
                        `contentHash` TEXT NOT NULL,
                        `lineCount` INTEGER NOT NULL,
                        `structureSummary` TEXT NOT NULL,
                        `lastReadAt` INTEGER NOT NULL,
                        `lastModifiedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`projectId`, `path`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT OR IGNORE INTO `file_cache_new` (
                        `path`, `projectId`, `content`, `contentHash`, `lineCount`,
                        `structureSummary`, `lastReadAt`, `lastModifiedAt`
                    )
                    SELECT
                        `path`, `projectId`, `content`, `contentHash`, `lineCount`,
                        `structureSummary`, `lastReadAt`, `lastModifiedAt`
                    FROM `file_cache`
                    """.trimIndent()
                )
                db.execSQL("DROP TABLE `file_cache`")
                db.execSQL("ALTER TABLE `file_cache_new` RENAME TO `file_cache`")
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_file_cache_projectId_lastModifiedAt` ON `file_cache` (`projectId`, `lastModifiedAt`)"
                )

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `recent_models_new` (
                        `modelId` TEXT NOT NULL,
                        `providerId` TEXT NOT NULL,
                        `displayName` TEXT NOT NULL,
                        `lastUsedMillis` INTEGER NOT NULL,
                        PRIMARY KEY(`providerId`, `modelId`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT OR IGNORE INTO `recent_models_new` (
                        `modelId`, `providerId`, `displayName`, `lastUsedMillis`
                    )
                    SELECT
                        `modelId`, `providerId`, `displayName`, `lastUsedMillis`
                    FROM `recent_models`
                    """.trimIndent()
                )
                db.execSQL("DROP TABLE `recent_models`")
                db.execSQL("ALTER TABLE `recent_models_new` RENAME TO `recent_models`")
            }
        }

        /**
         * Every schema change from here on must add a [Migration] to this list and a matching
         * schema JSON (exported to app/schemas). Destructive fallback is deliberately NOT enabled
         * for any version except the unreleased-schema v1, whose layout was never exported and
         * cannot be migrated safely; it is backed up first (see [backupBeforeUpgrade]).
         */
        val MIGRATIONS: Array<Migration> = arrayOf(
            MIGRATION_2_3,
            MIGRATION_3_4,
            MIGRATION_4_5,
            MIGRATION_5_6,
            MIGRATION_6_7,
            MIGRATION_7_8,
            MIGRATION_8_9,
            MIGRATION_9_10,
            MIGRATION_10_11,
            MIGRATION_11_12,
            MIGRATION_12_13
        )

        @Volatile
        private var INSTANCE: AioDatabase? = null

        fun getInstance(context: Context): AioDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: run {
                    val appContext = context.applicationContext
                    backupBeforeUpgrade(appContext)
                    Room.databaseBuilder(appContext, AioDatabase::class.java, DB_NAME)
                        .enableMultiInstanceInvalidation()
                        .addMigrations(*MIGRATIONS)
                        .fallbackToDestructiveMigrationFrom(dropAllTables = true, 1)
                        .build()
                }.also { INSTANCE = it }
            }
        }

        /**
         * If the on-disk database is older than [CURRENT_VERSION], copy it (with its WAL/SHM
         * sidecars) into databases/backups before Room touches it. Never throws: a failed backup
         * must not stop the app from opening.
         */
        private fun backupBeforeUpgrade(context: Context) {
            try {
                val dbFile = context.getDatabasePath(DB_NAME)
                if (!dbFile.exists()) return
                val onDisk = android.database.sqlite.SQLiteDatabase.openDatabase(
                    dbFile.path, null, android.database.sqlite.SQLiteDatabase.OPEN_READONLY
                ).use { it.version }
                if (onDisk <= 0 || onDisk >= CURRENT_VERSION) return

                val dir = File(dbFile.parentFile, "backups").apply { mkdirs() }
                val stamp = System.currentTimeMillis()
                listOf("", "-wal", "-shm").forEach { suffix ->
                    val src = File(dbFile.path + suffix)
                    if (src.exists()) src.copyTo(File(dir, "pre_v${onDisk}_to_v${CURRENT_VERSION}_${stamp}.db$suffix"), overwrite = true)
                }
                dir.listFiles { f -> f.name.endsWith(".db") }
                    ?.sortedByDescending { it.lastModified() }
                    ?.drop(MAX_BACKUPS)
                    ?.forEach { old ->
                        old.delete()
                        File(old.path + "-wal").delete()
                        File(old.path + "-shm").delete()
                    }
            } catch (_: Throwable) {
                // Best effort only. Never log database contents.
            }
        }
    }
}

/**
 * Deletes a workspace and every row that belongs to it in one transaction.
 * Returns the media file paths of removed creative assets so the caller can delete the files
 * only after the commit succeeded.
 */
suspend fun AioDatabase.deleteWorkspaceCascade(workspaceId: String): List<String> =
    withTransaction {
        val mediaPaths = creativeAssetDao().filePathsForWorkspace(workspaceId)
        chatAttachmentDao().deleteByWorkspace(workspaceId)
        localSourceArtifactDao().deleteByWorkspace(workspaceId)
        messageDao().deleteByWorkspace(workspaceId)
        conversationDao().deleteByWorkspace(workspaceId)
        knowledgeDao().deleteEdgesByWorkspace(workspaceId)
        knowledgeDao().deleteNodesByWorkspace(workspaceId)
        workflowDao().deleteByWorkspace(workspaceId)
        devFileDao().deleteByWorkspace(workspaceId)
        fileCacheDao().deleteByProject(workspaceId)
        patchJournalDao().deleteByProject(workspaceId)
        projectMemoryDao().deleteByProject(workspaceId)
        eventCacheDao().deleteByProject(workspaceId)
        outboxCommandDao().deleteByProject(workspaceId)
        codeIndexCacheDao().deleteByProject(workspaceId)
        syncCursorDao().deleteByProject(workspaceId)
        draftBuildDao().deleteByWorkspace(workspaceId)
        creativeAssetDao().deleteByWorkspace(workspaceId)
        extensionDao().deleteJobsByWorkspace(workspaceId)
        workspaceDao().deleteById(workspaceId)
        mediaPaths
    }

data class UnstarredWipeSnapshot(
    val deletedDevFiles: List<DevFileEntity>,
    val deletedCreativeAssets: List<CreativeAssetEntity>,
    val deletedDraftBuilds: List<DraftBuildEntity>,
    val deletedMediaPaths: List<String>
) {
    val totalDeletedCount: Int
        get() = deletedDevFiles.size + deletedCreativeAssets.size + deletedDraftBuilds.size
}

/**
 * Transactionally deletes all unstarred and unpinned creations, unstarred media assets, and
 * unreferenced draft builds, returning a snapshot for Undo and private file cleanup after commit.
 */
suspend fun AioDatabase.wipeUnstarredCreationsAndAssets(): UnstarredWipeSnapshot = withTransaction {
    val unstarredFiles = devFileDao().listAllUnstarredCreations()
    val unstarredAssets = creativeAssetDao().listAllUnstarred()
    val unrefDrafts = draftBuildDao().listUnreferenced()
    val now = System.currentTimeMillis()

    unstarredFiles.forEach { file ->
        val backupJson = org.json.JSONObject().apply {
            put("creationId", file.id)
            put("projectId", file.projectId)
            put("title", file.path.substringAfterLast('/'))
            put("path", file.path)
            put("language", file.language)
            put("content", file.content)
            put("workspaceId", file.workspaceId)
        }.toString()
        deletedCreationTombstoneDao().upsert(
            DeletedCreationTombstoneEntity(
                creationId = file.id,
                projectId = file.projectId,
                conversationId = "",
                title = file.path.substringAfterLast('/'),
                entryPath = file.path,
                sourceHash = file.identityHash,
                backupJson = backupJson,
                deletedAtMillis = now,
                expiresAtMillis = now + 30L * 24L * 3600_000L
            )
        )
        creationCheckpointDao().deleteByCreationId(file.id)
    }
    devFileDao().deleteAllUnstarredCreations()
    creativeAssetDao().deleteAllUnstarred()
    draftBuildDao().deleteUnreferenced()

    val paths = buildList {
        unstarredAssets.forEach {
            if (it.filePath.isNotBlank()) add(it.filePath)
            if (it.thumbnailPath.isNotBlank()) add(it.thumbnailPath)
        }
        unstarredFiles.forEach {
            if (it.thumbnailPath.isNotBlank()) add(it.thumbnailPath)
        }
    }.distinct()

    UnstarredWipeSnapshot(
        deletedDevFiles = unstarredFiles,
        deletedCreativeAssets = unstarredAssets,
        deletedDraftBuilds = unrefDrafts,
        deletedMediaPaths = paths
    )
}

suspend fun AioDatabase.restoreWipedUnstarred(snapshot: UnstarredWipeSnapshot) = withTransaction {
    snapshot.deletedDevFiles.forEach {
        devFileDao().upsert(it)
        deletedCreationTombstoneDao().deleteByCreationId(it.id)
    }
    snapshot.deletedCreativeAssets.forEach { creativeAssetDao().upsert(it) }
    snapshot.deletedDraftBuilds.forEach { draftBuildDao().upsert(it) }
}

suspend fun AioDatabase.tombstoneAndDeleteCreation(
    creationId: String,
    projectId: String = "",
    conversationId: String = "",
    titleHint: String = "",
    sourceHashHint: String = ""
): DeletedCreationTombstoneEntity? = withTransaction {
    val allDev = devFileDao().listAll()
    val devFile = devFileDao().getById(creationId)
        ?: allDev.firstOrNull { projectId.isNotBlank() && it.projectId == projectId }
        ?: allDev.firstOrNull { sourceHashHint.isNotBlank() && it.identityHash == sourceHashHint }
    val targetId = devFile?.id ?: creationId
    val projId = devFile?.projectId?.ifBlank { projectId } ?: projectId
    val title = devFile?.path?.substringAfterLast('/')?.substringBeforeLast('.')
        ?.takeIf { it.isNotBlank() }
        ?: titleHint.ifBlank { "Deleted Project" }
    val content = devFile?.content.orEmpty()
    val hash = devFile?.identityHash?.ifBlank { sourceHashHint } ?: sourceHashHint
    val now = System.currentTimeMillis()

    val backupJson = org.json.JSONObject().apply {
        put("creationId", targetId)
        put("projectId", projId)
        put("title", title)
        put("path", devFile?.path.orEmpty())
        put("language", devFile?.language.orEmpty())
        put("content", content)
        put("workspaceId", devFile?.workspaceId.orEmpty())
    }.toString()

    val tombstone = DeletedCreationTombstoneEntity(
        creationId = targetId,
        projectId = projId,
        conversationId = conversationId,
        title = title,
        entryPath = devFile?.path.orEmpty(),
        sourceHash = hash,
        backupJson = backupJson,
        deletedAtMillis = now,
        expiresAtMillis = now + 30L * 24L * 3600_000L
    )
    deletedCreationTombstoneDao().upsert(tombstone)

    devFileDao().deleteById(targetId)
    allDev.filter {
        (projId.isNotBlank() && it.projectId == projId) ||
            (hash.isNotBlank() && it.identityHash == hash)
    }.forEach { twin ->
        devFileDao().deleteById(twin.id)
        creationCheckpointDao().deleteByCreationId(twin.id)
        draftBuildDao().deleteById("draft_${twin.id}")
    }
    creationCheckpointDao().deleteByCreationId(targetId)
    draftBuildDao().deleteById("draft_$targetId")
    if (projId.isNotBlank()) {
        fileCacheDao().deleteByProject(projId)
        patchJournalDao().deleteByProject(projId)
        projectMemoryDao().deleteByProject(projId)
    }

    tombstone
}

suspend fun AioDatabase.restoreTombstonedCreation(creationId: String): Boolean = withTransaction {
    val tombstone = deletedCreationTombstoneDao().getActiveByCreationId(creationId)
        ?: deletedCreationTombstoneDao().getActiveByKey(creationId)
        ?: return@withTransaction false
    val json = runCatching { org.json.JSONObject(tombstone.backupJson) }.getOrNull()
        ?: return@withTransaction false

    val entity = DevFileEntity(
        id = json.optString("creationId", tombstone.creationId),
        workspaceId = json.optString("workspaceId", "ws_ark_studio"),
        path = json.optString("path", tombstone.entryPath.ifBlank { "index.html" }),
        language = json.optString("language", "html"),
        content = json.optString("content", ""),
        updatedAtMillis = System.currentTimeMillis(),
        identityHash = tombstone.sourceHash,
        projectId = json.optString("projectId", tombstone.projectId)
    )
    devFileDao().upsert(entity)
    deletedCreationTombstoneDao().deleteByCreationId(tombstone.creationId)
    true
}

suspend fun AioDatabase.deleteConversationCascade(conversationId: String) = withTransaction {
    chatAttachmentDao().deleteByConversation(conversationId)
    localSourceArtifactDao().deleteByConversation(conversationId)
    messageDao().deleteByConversation(conversationId)
    conversationDao().deleteById(conversationId)
}

suspend fun AioDatabase.deleteKnowledgeNodeCascade(nodeId: String) = withTransaction {
    knowledgeDao().deleteEdgesForNode(nodeId)
    knowledgeDao().deleteNodeById(nodeId)
}

/** Deletes the row first; returns the file path to remove after commit (null if unknown). */
suspend fun AioDatabase.deleteCreativeAssetRow(assetId: String): String? = withTransaction {
    val path = creativeAssetDao().getById(assetId)?.filePath
    creativeAssetDao().deleteById(assetId)
    path
}

/** Removes a media file only if it lives inside the app's private storage. */
fun deleteManagedMediaFile(context: Context, path: String?) {
    if (path.isNullOrBlank()) return
    try {
        val file = File(path).canonicalFile
        val roots = listOfNotNull(context.filesDir, context.cacheDir, context.getExternalFilesDir(null))
            .map { it.canonicalFile }
        if (roots.any { file.path.startsWith(it.path + File.separator) } && file.isFile) file.delete()
    } catch (_: Throwable) {
    }
}

object SeedDataInitializer {
    suspend fun ensureSeeded(db: AioDatabase) = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        if (db.workspaceDao().count() == 0) {
            db.workspaceDao().upsert(
                WorkspaceEntity(
                    id = "ws_aio_dev",
                    name = "AIO Core",
                    description = "General multi-provider intelligence workspace across Gemini, OpenRouter, Groq, Cerebras, DeepSeek, and Claude.",
                    systemInstructions = "You are operating inside AIO Mobile. Deliver direct, verified, well-structured responses.",
                    createdAtMillis = now,
                    updatedAtMillis = now
                )
            )
            db.workspaceDao().upsert(
                WorkspaceEntity(
                    id = "ws_ark_studio",
                    name = "Creation Studio",
                    description = "Build playable arcade games, interactive fiction, micro-apps, and motion art directly on-device.",
                    systemInstructions = "Generate self-contained, touch-responsive interactive HTML5/Canvas creations with crisp visuals.",
                    projectTarget = "CobaltDeflector",
                    createdAtMillis = now - 2000,
                    updatedAtMillis = now - 2000
                )
            )
            db.workspaceDao().upsert(
                WorkspaceEntity(
                    id = "ws_creative_studio",
                    name = "Creative Projects",
                    description = "Free cloud & Gemini image synthesis, neural voice output, and audio transcription.",
                    systemInstructions = "Focus on cohesive art direction, structured visual prompts, and clean asset metadata.",
                    createdAtMillis = now - 3000,
                    updatedAtMillis = now - 3000
                )
            )

            // Residual starter Ark templates removed per user request for clean creations gallery

            // Seed starter Knowledge Graph linking AIO Architecture & zero-cost guardrails
            db.knowledgeDao().upsertNode(
                KnowledgeNodeEntity(
                    id = "kn_aio_boundary",
                    workspaceId = "ws_aio_dev",
                    kind = "DECISION",
                    title = "Provider Abstraction Boundary",
                    body = "AIO Mobile isolates Gemini, OpenRouter, Groq, Cerebras, Cloudflare AI, DeepSeek, Claude, OpenAI, and Grok behind a normalized ProviderAdapter interface.",
                    sourceOrigin = "Architecture Specification",
                    verificationStatus = "VERIFIED",
                    tagsCsv = "architecture,providers,aio",
                    createdAtMillis = now,
                    updatedAtMillis = now
                )
            )
            db.knowledgeDao().upsertNode(
                KnowledgeNodeEntity(
                    id = "kn_openrouter_free_rule",
                    workspaceId = "ws_aio_dev",
                    kind = "FACT",
                    title = "Zero-Cost Routing Guardrail",
                    body = "Free-tier routing across Gemini and OpenRouter :free endpoints never silently falls back to billed API tiers.",
                    sourceOrigin = "Observed API Specification",
                    verificationStatus = "OBSERVED",
                    tagsCsv = "free,guardrail,routing",
                    createdAtMillis = now,
                    updatedAtMillis = now
                )
            )
            db.knowledgeDao().upsertEdge(
                KnowledgeEdgeEntity(
                    id = "edge_1",
                    workspaceId = "ws_aio_dev",
                    fromNodeId = "kn_aio_boundary",
                    toNodeId = "kn_openrouter_free_rule",
                    relationLabel = "enforces"
                )
            )

            // Seed starter Workflow
            db.workflowDao().upsert(
                WorkflowEntity(
                    id = "wf_grounded_brief",
                    workspaceId = "ws_aio_dev",
                    name = "Search-Grounded Synthesis Pipeline",
                    description = "Retrieves live Google Search grounded findings, refines insight, and archives a verified note.",
                    nodesJson = """[{"id":"n1","type":"SEARCH_RESEARCH","title":"Web Grounding Query","config":"Latest developments in open-weight reasoning models"},{"id":"n2","type":"MODEL_CALL","title":"Deep Synthesis","config":"gemini-4-argon"},{"id":"n3","type":"APPROVAL_GATE","title":"Human Review Gate","config":"Confirm saving finding to Knowledge Graph"},{"id":"n4","type":"KNOWLEDGE_SAVE","title":"Archive Verified Note","config":"FACT"}]""",
                    edgesJson = """[{"from":"n1","to":"n2"},{"from":"n2","to":"n3"},{"from":"n3","to":"n4"}]""",
                    lastRunStatus = "READY",
                    createdAtMillis = now,
                    updatedAtMillis = now
                )
            )

            // Seed built-in Modular Extensions
            db.extensionDao().upsertExtension(
                ExtensionEntity(
                    id = "ext_ark_engine",
                    name = "Creation Runtime",
                    version = "2.0.0",
                    description = "Compiles interactive games, branching stories, micro-apps, and motion scenes in an isolated WebView stage.",
                    category = "DEV",
                    permissionsCsv = "READ_WORKSPACE_FILES,MODEL_CODE_ASSIST",
                    operationsCsv = "build_ark_stage,export_html_bundle",
                    enabled = true,
                    builtIn = true
                )
            )
            db.extensionDao().upsertExtension(
                ExtensionEntity(
                    id = "ext_openrouter_free_guard",
                    name = "Free-Tier Cost Shield",
                    version = "1.0.1",
                    description = "Enforces strict zero-cost filtering and prevents silent fallback to paid endpoints.",
                    category = "PROVIDER",
                    permissionsCsv = "NETWORK_OPENROUTER,READ_MODEL_CATALOG",
                    operationsCsv = "filter_free_models,block_paid_fallback",
                    enabled = true,
                    builtIn = true
                )
            )

            db.extensionDao().upsertJob(
                ProactiveJobEntity(
                    id = "job_openrouter_catalog_sync",
                    workspaceId = "ws_aio_dev",
                    name = "OpenRouter Free Catalog Refresh",
                    jobType = "RESEARCH_FEED",
                    target = "https://openrouter.ai/api/v1/models",
                    intervalMinutes = 120,
                    active = false,
                    lastRunMillis = 0L,
                    lastSummary = "Paused (requires user activation)"
                )
            )
        } else {
            val existingFiles = db.devFileDao().observeAll().first()
            val legacyPointscape = existingFiles.firstOrNull { it.id == "file_pointscape_demo" }
            if (legacyPointscape != null &&
                legacyPointscape.content.contains("const rx = x * cosY - z * sinY;")
            ) {
                db.devFileDao().upsert(
                    legacyPointscape.copy(
                        content = com.example.engine.GameShowcasePreset.POINTSCAPE_ROOM.htmlContent,
                        updatedAtMillis = now
                    )
                )
                if (existingFiles.none { it.id == "file_pointscape_corridor" }) {
                    db.devFileDao().upsert(
                        DevFileEntity(
                            id = "file_pointscape_corridor",
                            workspaceId = legacyPointscape.workspaceId,
                            path = "pointscape_corridor_pt.html",
                            language = "html",
                            content = com.example.engine.GameShowcasePreset.POINTSCAPE_PT_HORROR.htmlContent,
                            updatedAtMillis = now
                        )
                    )
                }
            }
        }

        if (db.modelCatalogDao().collectionCount() == 0) {
            val collections = listOf(
                ModelCollectionEntity(
                    id = "col_favorites",
                    name = "Personal Favourites",
                    description = "Pinned go-to models across providers",
                    modelIdsCsv = "gemini-3.8-flash,claude-sonnet-4,deepseek-chat",
                    createdAtMillis = now,
                    updatedAtMillis = now
                ),
                ModelCollectionEntity(
                    id = "col_best_free",
                    name = "Best Free Models",
                    description = "Zero-cost models across Gemini, Groq, and OpenRouter :free",
                    modelIdsCsv = "gemini-4-helium,gemini-3.8-flash,openrouter/free,llama-3.3-70b-versatile",
                    createdAtMillis = now,
                    updatedAtMillis = now
                ),
                ModelCollectionEntity(
                    id = "col_reasoning",
                    name = "Reasoning Models",
                    description = "High-thinking & chain-of-thought architectures",
                    modelIdsCsv = "deepseek-reasoner,claude-sonnet-4,gemini-4-argon,o3-mini",
                    createdAtMillis = now,
                    updatedAtMillis = now
                ),
                ModelCollectionEntity(
                    id = "col_coding",
                    name = "Coding Models",
                    description = "Software engineering, .aio scripting, and creation specialists",
                    modelIdsCsv = "claude-sonnet-4,deepseek-chat,gemini-4-argon,qwen/qwen3-coder:free",
                    createdAtMillis = now,
                    updatedAtMillis = now
                ),
                ModelCollectionEntity(
                    id = "col_fast",
                    name = "Fast Models",
                    description = "Low-latency interactive & voice models",
                    modelIdsCsv = "gemini-3.5-flash-lite,gemini-3.8-flash,gpt-4o-mini",
                    createdAtMillis = now,
                    updatedAtMillis = now
                ),
                ModelCollectionEntity(
                    id = "col_research",
                    name = "Research Models",
                    description = "Search-grounded & multimodal analysis models",
                    modelIdsCsv = "gemini-3.8-flash,gemini-4-argon,claude-3-7-sonnet",
                    createdAtMillis = now,
                    updatedAtMillis = now
                )
            )
            collections.forEach { db.modelCatalogDao().upsertCollection(it) }
        }
    }
}
