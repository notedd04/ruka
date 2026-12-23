package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface WorkspaceDao {
    @Query("SELECT * FROM workspaces ORDER BY updatedAtMillis DESC")
    fun observeAll(): Flow<List<WorkspaceEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: WorkspaceEntity)

    @Query("DELETE FROM workspaces WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("SELECT COUNT(*) FROM workspaces")
    suspend fun count(): Int
}

@Dao
interface ConversationDao {
    @Query("SELECT * FROM conversations ORDER BY pinned DESC, updatedAtMillis DESC")
    fun observeAll(): Flow<List<ConversationEntity>>

    @Query("SELECT * FROM conversations WHERE workspaceId = :workspaceId ORDER BY pinned DESC, updatedAtMillis DESC")
    fun observeByWorkspace(workspaceId: String): Flow<List<ConversationEntity>>

    @Query("SELECT * FROM conversations WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): ConversationEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: ConversationEntity)

    @Query("DELETE FROM conversations WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM conversations WHERE workspaceId = :workspaceId")
    suspend fun deleteByWorkspace(workspaceId: String)
}

@Dao
interface MessageDao {
    @Query("SELECT * FROM messages WHERE conversationId = :conversationId ORDER BY createdAtMillis ASC")
    fun observeByConversation(conversationId: String): Flow<List<MessageEntity>>

    @Query("SELECT * FROM messages WHERE conversationId = :conversationId ORDER BY createdAtMillis ASC")
    suspend fun listByConversation(conversationId: String): List<MessageEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: MessageEntity)

    @Query("DELETE FROM messages WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM messages WHERE conversationId = :conversationId AND createdAtMillis > :afterMillis")
    suspend fun deleteAfter(conversationId: String, afterMillis: Long)

    @Query("DELETE FROM messages WHERE conversationId = :conversationId")
    suspend fun deleteByConversation(conversationId: String)

    @Query("SELECT * FROM messages WHERE role = 'assistant' AND (content LIKE '%```%' OR content LIKE '%<!doctype%' OR content LIKE '%<!DOCTYPE%' OR content LIKE '%@kind %') ORDER BY createdAtMillis DESC LIMIT 120")
    fun observeCreationCandidateMessages(): Flow<List<MessageEntity>>

    @Query("DELETE FROM messages WHERE conversationId IN (SELECT id FROM conversations WHERE workspaceId = :workspaceId)")
    suspend fun deleteByWorkspace(workspaceId: String)
}

@Dao
interface KnowledgeDao {
    @Query("SELECT * FROM knowledge_nodes ORDER BY updatedAtMillis DESC")
    fun observeNodes(): Flow<List<KnowledgeNodeEntity>>

    @Query("SELECT * FROM knowledge_edges")
    fun observeEdges(): Flow<List<KnowledgeEdgeEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertNode(node: KnowledgeNodeEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertEdge(edge: KnowledgeEdgeEntity)

    @Query("DELETE FROM knowledge_nodes WHERE id = :id")
    suspend fun deleteNodeById(id: String)

    @Query("DELETE FROM knowledge_edges WHERE fromNodeId = :nodeId OR toNodeId = :nodeId")
    suspend fun deleteEdgesForNode(nodeId: String)

    @Query("DELETE FROM knowledge_edges WHERE workspaceId = :workspaceId")
    suspend fun deleteEdgesByWorkspace(workspaceId: String)

    @Query("DELETE FROM knowledge_nodes WHERE workspaceId = :workspaceId")
    suspend fun deleteNodesByWorkspace(workspaceId: String)
}

@Dao
interface WorkflowDao {
    @Query("SELECT * FROM workflows ORDER BY updatedAtMillis DESC")
    fun observeAll(): Flow<List<WorkflowEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: WorkflowEntity)

    @Query("DELETE FROM workflows WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM workflows WHERE workspaceId = :workspaceId")
    suspend fun deleteByWorkspace(workspaceId: String)
}

@Dao
interface ModelCatalogDao {
    @Query("SELECT * FROM model_collections ORDER BY updatedAtMillis DESC")
    fun observeCollections(): Flow<List<ModelCollectionEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCollection(item: ModelCollectionEntity)

    @Query("DELETE FROM model_collections WHERE id = :id")
    suspend fun deleteCollection(id: String)

    @Query("SELECT * FROM recent_models ORDER BY lastUsedMillis DESC LIMIT 20")
    fun observeRecents(): Flow<List<RecentModelEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRecent(item: RecentModelEntity)

    @Query("SELECT COUNT(*) FROM model_collections")
    suspend fun collectionCount(): Int
}

@Dao
interface DevFileDao {
    @Query("SELECT * FROM dev_files ORDER BY isStarred DESC, updatedAtMillis DESC, path ASC")
    fun observeAll(): Flow<List<DevFileEntity>>

    @Query("SELECT * FROM dev_files WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): DevFileEntity?

    @Query("SELECT * FROM dev_files ORDER BY updatedAtMillis DESC")
    suspend fun listAll(): List<DevFileEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: DevFileEntity)

    @Query("UPDATE dev_files SET isStarred = :starred WHERE id = :id")
    suspend fun setStarred(id: String, starred: Boolean)

    @Query("UPDATE dev_files SET isPinned = :pinned WHERE id = :id")
    suspend fun setPinned(id: String, pinned: Boolean)

    @Query("UPDATE dev_files SET approvalState = :approvalState WHERE id = :id")
    suspend fun setApprovalState(id: String, approvalState: String)

    @Query("SELECT id FROM dev_files WHERE isStarred = 1 OR isPinned = 1")
    fun observeStarredIds(): Flow<List<String>>

    @Query("SELECT * FROM dev_files WHERE isStarred = 0 AND isPinned = 0 AND path LIKE 'creations/%' AND updatedAtMillis < :cutoffMillis")
    suspend fun listExpiredUnstarredCreations(cutoffMillis: Long): List<DevFileEntity>

    @Query("DELETE FROM dev_files WHERE isStarred = 0 AND isPinned = 0 AND path LIKE 'creations/%' AND updatedAtMillis < :cutoffMillis")
    suspend fun deleteExpiredUnstarredCreations(cutoffMillis: Long): Int

    @Query("SELECT * FROM dev_files WHERE isStarred = 0 AND isPinned = 0 AND path LIKE 'creations/%'")
    suspend fun listAllUnstarredCreations(): List<DevFileEntity>

    @Query("DELETE FROM dev_files WHERE isStarred = 0 AND isPinned = 0 AND path LIKE 'creations/%'")
    suspend fun deleteAllUnstarredCreations(): Int

    @Query("DELETE FROM dev_files WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM dev_files WHERE workspaceId = :workspaceId")
    suspend fun deleteByWorkspace(workspaceId: String)
}

@Dao
interface CreationCheckpointDao {
    @Query("SELECT * FROM creation_checkpoints ORDER BY createdAtMillis DESC LIMIT 200")
    fun observeRecent(): Flow<List<CreationCheckpointEntity>>

    @Query("SELECT * FROM creation_checkpoints WHERE creationId = :creationId ORDER BY versionNumber DESC")
    fun observeForCreation(creationId: String): Flow<List<CreationCheckpointEntity>>

    @Query("SELECT * FROM creation_checkpoints WHERE creationId = :creationId ORDER BY versionNumber DESC")
    suspend fun listForCreation(creationId: String): List<CreationCheckpointEntity>

    @Query("SELECT COALESCE(MAX(versionNumber), 0) FROM creation_checkpoints WHERE creationId = :creationId")
    suspend fun latestVersion(creationId: String): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(item: CreationCheckpointEntity)

    @Query("DELETE FROM creation_checkpoints WHERE creationId = :creationId")
    suspend fun deleteByCreationId(creationId: String)

    @Query("DELETE FROM creation_checkpoints WHERE creationId = :creationId AND versionNumber NOT IN (SELECT versionNumber FROM creation_checkpoints WHERE creationId = :creationId ORDER BY versionNumber DESC LIMIT :keepCount)")
    suspend fun pruneOldVersions(creationId: String, keepCount: Int = 12)
}

@Dao
interface CreativeAssetDao {
    @Query("SELECT * FROM creative_assets ORDER BY isStarred DESC, createdAtMillis DESC")
    fun observeAll(): Flow<List<CreativeAssetEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: CreativeAssetEntity)

    @Query("UPDATE creative_assets SET isStarred = :starred WHERE id = :id")
    suspend fun setStarred(id: String, starred: Boolean)

    @Query("UPDATE creative_assets SET isPinned = :pinned WHERE id = :id")
    suspend fun setPinned(id: String, pinned: Boolean)

    @Query("SELECT * FROM creative_assets WHERE isStarred = 0 AND isPinned = 0 AND createdAtMillis < :cutoffMillis")
    suspend fun listExpiredUnstarred(cutoffMillis: Long): List<CreativeAssetEntity>

    @Query("DELETE FROM creative_assets WHERE isStarred = 0 AND isPinned = 0 AND createdAtMillis < :cutoffMillis")
    suspend fun deleteExpiredUnstarred(cutoffMillis: Long): Int

    @Query("SELECT * FROM creative_assets WHERE isStarred = 0 AND isPinned = 0")
    suspend fun listAllUnstarred(): List<CreativeAssetEntity>

    @Query("DELETE FROM creative_assets WHERE isStarred = 0 AND isPinned = 0")
    suspend fun deleteAllUnstarred(): Int

    @Query("DELETE FROM creative_assets WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("SELECT * FROM creative_assets WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): CreativeAssetEntity?

    @Query("SELECT filePath FROM creative_assets WHERE workspaceId = :workspaceId")
    suspend fun filePathsForWorkspace(workspaceId: String): List<String>

    @Query("DELETE FROM creative_assets WHERE workspaceId = :workspaceId")
    suspend fun deleteByWorkspace(workspaceId: String)
}

@Dao
interface ExtensionDao {
    @Query("SELECT * FROM extensions ORDER BY builtIn DESC, name ASC")
    fun observeExtensions(): Flow<List<ExtensionEntity>>

    @Query("SELECT * FROM extensions ORDER BY builtIn DESC, name ASC")
    suspend fun listExtensions(): List<ExtensionEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertExtension(item: ExtensionEntity)

    @Query("DELETE FROM extensions WHERE id = :id")
    suspend fun deleteExtension(id: String)

    @Query("SELECT * FROM proactive_jobs ORDER BY name ASC")
    fun observeJobs(): Flow<List<ProactiveJobEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertJob(item: ProactiveJobEntity)

    @Query("DELETE FROM proactive_jobs WHERE id = :id")
    suspend fun deleteJob(id: String)

    @Query("DELETE FROM proactive_jobs WHERE workspaceId = :workspaceId")
    suspend fun deleteJobsByWorkspace(workspaceId: String)
}

@Dao
interface OffloadedTaskDao {
    @Query("SELECT * FROM offloaded_tasks ORDER BY updatedAtMillis DESC LIMIT 50")
    fun observeAll(): Flow<List<OffloadedTaskEntity>>

    @Query("SELECT * FROM offloaded_tasks WHERE conversationId = :conversationId ORDER BY createdAtMillis DESC")
    fun observeByConversation(conversationId: String): Flow<List<OffloadedTaskEntity>>

    @Query("SELECT * FROM offloaded_tasks WHERE phase NOT IN ('VERIFIED', 'FAILED') ORDER BY updatedAtMillis DESC")
    suspend fun listActive(): List<OffloadedTaskEntity>

    @Query("SELECT * FROM offloaded_tasks WHERE taskId = :taskId LIMIT 1")
    suspend fun getById(taskId: String): OffloadedTaskEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: OffloadedTaskEntity)

    @Query("DELETE FROM offloaded_tasks WHERE taskId = :taskId")
    suspend fun deleteById(taskId: String)
}

@Dao
interface LocalSourceArtifactDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: LocalSourceArtifactEntity)

    @Query("SELECT * FROM local_source_artifacts WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): LocalSourceArtifactEntity?

    @Query("SELECT * FROM local_source_artifacts WHERE conversationId = :conversationId ORDER BY createdAtMillis DESC")
    suspend fun listByConversation(conversationId: String): List<LocalSourceArtifactEntity>

    @Query("SELECT * FROM local_source_artifacts WHERE conversationId = :conversationId ORDER BY createdAtMillis DESC LIMIT 1")
    suspend fun latestByConversation(conversationId: String): LocalSourceArtifactEntity?

    @Query("DELETE FROM local_source_artifacts WHERE conversationId = :conversationId")
    suspend fun deleteByConversation(conversationId: String)

    @Query("DELETE FROM local_source_artifacts WHERE conversationId IN (SELECT id FROM conversations WHERE workspaceId = :workspaceId)")
    suspend fun deleteByWorkspace(workspaceId: String)
}

@Dao
interface FileCacheDao {
    @Query("SELECT * FROM file_cache WHERE projectId = :projectId AND path = :path LIMIT 1")
    suspend fun getByProjectAndPath(projectId: String, path: String): FileCacheEntity?

    @Query("SELECT * FROM file_cache WHERE projectId = :projectId ORDER BY lastModifiedAt DESC")
    suspend fun listByProject(projectId: String): List<FileCacheEntity>

    @Query("SELECT * FROM file_cache WHERE projectId = :projectId ORDER BY lastModifiedAt DESC")
    fun observeByProject(projectId: String): Flow<List<FileCacheEntity>>

    @Query("SELECT * FROM file_cache ORDER BY lastModifiedAt DESC")
    suspend fun listAll(): List<FileCacheEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: FileCacheEntity)

    @Query("UPDATE file_cache SET lastReadAt = :readAt WHERE projectId = :projectId AND path = :path")
    suspend fun touchReadAt(projectId: String, path: String, readAt: Long)

    @Query("DELETE FROM file_cache WHERE projectId = :projectId AND path = :path")
    suspend fun deleteByProjectAndPath(projectId: String, path: String)

    @Query("DELETE FROM file_cache WHERE projectId = :projectId")
    suspend fun deleteByProject(projectId: String)
}

@Dao
interface PatchJournalDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(item: PatchRecordEntity)

    @Query("SELECT * FROM patch_journal WHERE projectId = :projectId ORDER BY createdAt DESC LIMIT :limit")
    suspend fun listRecentForProject(projectId: String, limit: Int = 30): List<PatchRecordEntity>

    @Query("SELECT * FROM patch_journal WHERE filePath = :filePath ORDER BY createdAt DESC LIMIT :limit")
    suspend fun listRecentForFile(filePath: String, limit: Int = 20): List<PatchRecordEntity>

    @Query("SELECT * FROM patch_journal WHERE projectId = :projectId ORDER BY createdAt DESC")
    fun observeForProject(projectId: String): Flow<List<PatchRecordEntity>>

    @Query("SELECT * FROM patch_journal WHERE filePath = :filePath AND oldHash = :oldHash ORDER BY createdAt DESC LIMIT 1")
    suspend fun findByFileAndOldHash(filePath: String, oldHash: String): PatchRecordEntity?

    @Query("SELECT * FROM patch_journal WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): PatchRecordEntity?

    @Query("DELETE FROM patch_journal WHERE projectId = :projectId")
    suspend fun deleteByProject(projectId: String)
}

@Dao
interface ProjectMemoryDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: ProjectMemoryEntity)

    @Query("SELECT * FROM project_memory WHERE projectId = :projectId AND stale = 0 ORDER BY updatedAt DESC")
    suspend fun listActiveByProject(projectId: String): List<ProjectMemoryEntity>

    @Query("SELECT * FROM project_memory WHERE projectId = :projectId ORDER BY updatedAt DESC")
    suspend fun listAllByProject(projectId: String): List<ProjectMemoryEntity>

    @Query("SELECT * FROM project_memory WHERE projectId = :projectId AND stale = 0 ORDER BY updatedAt DESC")
    fun observeActiveByProject(projectId: String): Flow<List<ProjectMemoryEntity>>

    @Query("SELECT * FROM project_memory WHERE projectId = :projectId AND type = :type AND stale = 0 ORDER BY updatedAt DESC")
    suspend fun listByType(projectId: String, type: String): List<ProjectMemoryEntity>

    @Query("SELECT * FROM project_memory WHERE projectId = :projectId AND LOWER(title) = LOWER(:title) LIMIT 1")
    suspend fun getByTitle(projectId: String, title: String): ProjectMemoryEntity?

    @Query("UPDATE project_memory SET stale = 1 WHERE id = :id")
    suspend fun markStale(id: String)

    @Query("DELETE FROM project_memory WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM project_memory WHERE projectId = :projectId AND stale = 1 AND updatedAt < :olderThanMillis")
    suspend fun pruneStale(projectId: String, olderThanMillis: Long): Int

    @Query("DELETE FROM project_memory WHERE projectId = :projectId")
    suspend fun deleteByProject(projectId: String)
}

@Dao
interface EventCacheDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnore(item: EventCacheEntity): Long

    @Query("SELECT * FROM event_cache WHERE projectId = :projectId AND seq > :afterSeq ORDER BY seq ASC")
    suspend fun listAfterSeq(projectId: String, afterSeq: Long): List<EventCacheEntity>

    @Query("SELECT * FROM event_cache WHERE projectId = :projectId ORDER BY seq DESC LIMIT :limit")
    fun observeRecent(projectId: String, limit: Int = 100): Flow<List<EventCacheEntity>>

    @Query("SELECT COALESCE(MAX(seq), 0) FROM event_cache WHERE projectId = :projectId")
    suspend fun latestSeq(projectId: String): Long

    @Query("SELECT EXISTS(SELECT 1 FROM event_cache WHERE projectId = :projectId AND idempotencyKey = :idempotencyKey)")
    suspend fun existsByIdempotencyKey(projectId: String, idempotencyKey: String): Boolean

    @Query("DELETE FROM event_cache WHERE projectId = :projectId")
    suspend fun deleteByProject(projectId: String)
}

@Dao
interface OutboxCommandDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun enqueue(item: OutboxCommandEntity): Long

    @Query("SELECT * FROM outbox_commands WHERE status IN ('PENDING', 'FAILED') ORDER BY createdAtMillis ASC")
    suspend fun listPendingAll(): List<OutboxCommandEntity>

    @Query("SELECT * FROM outbox_commands WHERE projectId = :projectId AND status IN ('PENDING', 'FAILED') ORDER BY createdAtMillis ASC")
    suspend fun listPendingForProject(projectId: String): List<OutboxCommandEntity>

    @Query("SELECT * FROM outbox_commands ORDER BY updatedAtMillis DESC LIMIT 50")
    fun observeRecent(): Flow<List<OutboxCommandEntity>>

    @Query("UPDATE outbox_commands SET status = :status, errorCode = :errorCode, retryCount = retryCount + :retryInc, updatedAtMillis = :updatedAt WHERE clientCommandId = :id")
    suspend fun updateStatus(id: String, status: String, errorCode: String = "", retryInc: Int = 0, updatedAt: Long = System.currentTimeMillis())

    @Query("DELETE FROM outbox_commands WHERE projectId = :projectId")
    suspend fun deleteByProject(projectId: String)
}

@Dao
interface CodeIndexCacheDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: CodeIndexCacheEntity)

    @Query("SELECT * FROM code_index_cache WHERE projectId = :projectId AND filePath = :filePath LIMIT 1")
    suspend fun get(projectId: String, filePath: String): CodeIndexCacheEntity?

    @Query("SELECT * FROM code_index_cache WHERE projectId = :projectId ORDER BY updatedAtMillis DESC")
    suspend fun listByProject(projectId: String): List<CodeIndexCacheEntity>

    @Query("DELETE FROM code_index_cache WHERE projectId = :projectId")
    suspend fun deleteByProject(projectId: String)
}

@Dao
interface PendingVoiceActionDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: PendingVoiceActionEntity)

    @Query("SELECT * FROM pending_voice_actions WHERE status = 'AWAITING_CONFIRM' ORDER BY createdAtMillis DESC LIMIT 1")
    suspend fun latestAwaiting(): PendingVoiceActionEntity?

    @Query("UPDATE pending_voice_actions SET status = :status WHERE id = :id")
    suspend fun updateStatus(id: String, status: String)

    @Query("UPDATE pending_voice_actions SET status = 'EXPIRED' WHERE status = 'AWAITING_CONFIRM' AND expiresAtMillis < :nowMillis")
    suspend fun expireOld(nowMillis: Long)
}

@Dao
interface SyncCursorDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: SyncCursorEntity)

    @Query("SELECT * FROM sync_cursors WHERE projectId = :projectId LIMIT 1")
    suspend fun get(projectId: String): SyncCursorEntity?

    @Query("SELECT * FROM sync_cursors WHERE projectId = :projectId LIMIT 1")
    fun observe(projectId: String): Flow<SyncCursorEntity?>

    @Query("SELECT * FROM sync_cursors ORDER BY updatedAtMillis DESC")
    fun observeAll(): Flow<List<SyncCursorEntity>>

    @Query("DELETE FROM sync_cursors WHERE projectId = :projectId")
    suspend fun deleteByProject(projectId: String)
}

@Dao
interface ProviderCooldownDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: ProviderCooldownEntity)

    @Query("SELECT * FROM provider_cooldowns WHERE resetAtMillis > :nowMillis ORDER BY resetAtMillis ASC")
    fun observeActive(nowMillis: Long = System.currentTimeMillis()): Flow<List<ProviderCooldownEntity>>

    @Query("SELECT * FROM provider_cooldowns ORDER BY resetAtMillis ASC")
    fun observeAll(): Flow<List<ProviderCooldownEntity>>

    @Query("SELECT * FROM provider_cooldowns WHERE cooldownKey = :cooldownKey LIMIT 1")
    suspend fun getByKey(cooldownKey: String): ProviderCooldownEntity?

    @Query("SELECT * FROM provider_cooldowns WHERE providerId = :providerId AND modelId = :modelId AND accountKeyHash = :accountKeyHash LIMIT 1")
    suspend fun get(providerId: String, modelId: String = "", accountKeyHash: String = ""): ProviderCooldownEntity?

    @Query("SELECT * FROM provider_cooldowns WHERE providerId = :providerId AND modelId = :modelId AND resetAtMillis > :nowMillis ORDER BY resetAtMillis DESC LIMIT 1")
    suspend fun getActiveForModel(providerId: String, modelId: String, nowMillis: Long = System.currentTimeMillis()): ProviderCooldownEntity?

    @Query("DELETE FROM provider_cooldowns WHERE cooldownKey = :cooldownKey")
    suspend fun clearByKey(cooldownKey: String)

    @Query("DELETE FROM provider_cooldowns WHERE providerId = :providerId AND (:modelId = '' OR modelId = :modelId)")
    suspend fun clear(providerId: String, modelId: String = "")

    @Query("DELETE FROM provider_cooldowns WHERE resetAtMillis <= :nowMillis")
    suspend fun clearExpired(nowMillis: Long)
}

@Dao
interface DraftBuildDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: DraftBuildEntity)

    @Query("SELECT * FROM draft_builds ORDER BY updatedAtMillis DESC")
    fun observeAll(): Flow<List<DraftBuildEntity>>

    @Query("SELECT * FROM draft_builds WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): DraftBuildEntity?

    @Query("SELECT * FROM draft_builds WHERE linkedCreationId = '' OR linkedCreationId NOT IN (SELECT id FROM dev_files)")
    suspend fun listUnreferenced(): List<DraftBuildEntity>

    @Query("DELETE FROM draft_builds WHERE linkedCreationId = '' OR linkedCreationId NOT IN (SELECT id FROM dev_files)")
    suspend fun deleteUnreferenced(): Int

    @Query("DELETE FROM draft_builds WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM draft_builds WHERE workspaceId = :workspaceId")
    suspend fun deleteByWorkspace(workspaceId: String)
}

@Dao
interface ChatAttachmentDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: ChatAttachmentEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<ChatAttachmentEntity>)

    @Query("SELECT * FROM chat_attachments WHERE conversationId = :conversationId ORDER BY createdAtMillis ASC")
    fun observeByConversation(conversationId: String): Flow<List<ChatAttachmentEntity>>

    @Query("SELECT * FROM chat_attachments WHERE messageId = :messageId ORDER BY createdAtMillis ASC")
    suspend fun listByMessage(messageId: String): List<ChatAttachmentEntity>

    @Query("SELECT * FROM chat_attachments WHERE conversationId = :conversationId ORDER BY createdAtMillis ASC")
    suspend fun listByConversation(conversationId: String): List<ChatAttachmentEntity>

    @Query("DELETE FROM chat_attachments WHERE conversationId = :conversationId")
    suspend fun deleteByConversation(conversationId: String)

    @Query("DELETE FROM chat_attachments WHERE conversationId IN (SELECT id FROM conversations WHERE workspaceId = :workspaceId)")
    suspend fun deleteByWorkspace(workspaceId: String)
}

@Dao
interface DeletedCreationTombstoneDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: DeletedCreationTombstoneEntity)

    @Query("SELECT * FROM deleted_creation_tombstones WHERE expiresAtMillis > :nowMillis ORDER BY deletedAtMillis DESC")
    fun observeActive(nowMillis: Long = System.currentTimeMillis()): Flow<List<DeletedCreationTombstoneEntity>>

    @Query("SELECT * FROM deleted_creation_tombstones WHERE (creationId = :key OR projectId = :key) AND expiresAtMillis > :nowMillis LIMIT 1")
    suspend fun getActiveByKey(key: String, nowMillis: Long = System.currentTimeMillis()): DeletedCreationTombstoneEntity?

    @Query("SELECT * FROM deleted_creation_tombstones WHERE (creationId = :key OR projectId = :key) AND expiresAtMillis > :nowMillis LIMIT 1")
    fun observeActiveByKey(key: String, nowMillis: Long = System.currentTimeMillis()): Flow<DeletedCreationTombstoneEntity?>

    @Query("SELECT * FROM deleted_creation_tombstones WHERE creationId = :creationId AND expiresAtMillis > :nowMillis LIMIT 1")
    suspend fun getActiveByCreationId(creationId: String, nowMillis: Long = System.currentTimeMillis()): DeletedCreationTombstoneEntity?

    @Query("SELECT * FROM deleted_creation_tombstones WHERE conversationId = :conversationId AND expiresAtMillis > :nowMillis ORDER BY deletedAtMillis DESC")
    suspend fun listActiveByConversation(conversationId: String, nowMillis: Long = System.currentTimeMillis()): List<DeletedCreationTombstoneEntity>

    @Query("SELECT creationId FROM deleted_creation_tombstones WHERE expiresAtMillis > :nowMillis")
    suspend fun listActiveIds(nowMillis: Long = System.currentTimeMillis()): List<String>

    @Query("SELECT sourceHash FROM deleted_creation_tombstones WHERE expiresAtMillis > :nowMillis AND sourceHash != ''")
    suspend fun listActiveSourceHashes(nowMillis: Long = System.currentTimeMillis()): List<String>

    @Query("DELETE FROM deleted_creation_tombstones WHERE creationId = :creationId")
    suspend fun deleteByCreationId(creationId: String)

    @Query("DELETE FROM deleted_creation_tombstones WHERE expiresAtMillis <= :nowMillis")
    suspend fun pruneExpired(nowMillis: Long)
}

@Dao
interface ModelCallDiagnosticDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(item: ModelCallDiagnosticEntity)

    @Query("SELECT * FROM model_call_diagnostics ORDER BY createdAtMillis DESC LIMIT :limit")
    fun observeRecent(limit: Int = 50): Flow<List<ModelCallDiagnosticEntity>>

    @Query("SELECT * FROM model_call_diagnostics ORDER BY createdAtMillis DESC LIMIT :limit")
    suspend fun listRecent(limit: Int = 50): List<ModelCallDiagnosticEntity>

    @Query("DELETE FROM model_call_diagnostics WHERE id NOT IN (SELECT id FROM model_call_diagnostics ORDER BY createdAtMillis DESC LIMIT :keepCount)")
    suspend fun pruneOlderThan(keepCount: Int = 200)

    @Query("DELETE FROM model_call_diagnostics")
    suspend fun clearAll()
}

@Dao
interface ExternalSyncStateDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: ExternalSyncStateEntity)

    @Query("SELECT * FROM external_sync_state WHERE projectId = :projectId AND targetType = :targetType ORDER BY relativePath ASC")
    fun observeForProject(projectId: String, targetType: String): Flow<List<ExternalSyncStateEntity>>

    @Query("SELECT * FROM external_sync_state WHERE projectId = :projectId AND targetType = :targetType ORDER BY relativePath ASC")
    suspend fun listForProject(projectId: String, targetType: String): List<ExternalSyncStateEntity>

    @Query("DELETE FROM external_sync_state WHERE projectId = :projectId AND targetType = :targetType")
    suspend fun clearForProject(projectId: String, targetType: String)
}

@Dao
interface RemoteChatBindingDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(binding: RemoteChatBindingEntity)

    @Query("SELECT * FROM remote_chat_bindings WHERE localConversationId = :convId AND accountId = :accountId LIMIT 1")
    suspend fun getByConversationAndAccount(convId: String, accountId: String): RemoteChatBindingEntity?

    @Query("SELECT * FROM remote_chat_bindings WHERE localConversationId = :convId")
    fun observeForConversation(convId: String): Flow<List<RemoteChatBindingEntity>>

    @Query("SELECT * FROM remote_chat_bindings WHERE remoteConversationId = :remoteId LIMIT 1")
    suspend fun getByRemoteId(remoteId: String): RemoteChatBindingEntity?

    @Query("DELETE FROM remote_chat_bindings WHERE localConversationId = :convId")
    suspend fun deleteForConversation(convId: String)

    @Query("DELETE FROM remote_chat_bindings WHERE localConversationId = :convId AND accountId = :accountId")
    suspend fun deleteForConversationAndAccount(convId: String, accountId: String)
}

@Dao
interface ChatTaskRecordDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(record: ChatTaskRecordEntity)

    @Query("SELECT * FROM chat_task_records WHERE conversationId = :convId LIMIT 1")
    suspend fun getByConversationId(convId: String): ChatTaskRecordEntity?

    @Query("SELECT * FROM chat_task_records WHERE conversationId = :convId LIMIT 1")
    fun observeByConversationId(convId: String): Flow<ChatTaskRecordEntity?>

    @Query("DELETE FROM chat_task_records WHERE conversationId = :convId")
    suspend fun deleteByConversationId(convId: String)
}

@Dao
interface WorkLogDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(item: WorkLogEntity)

    @Update
    suspend fun update(item: WorkLogEntity)

    @Query("SELECT * FROM work_logs WHERE messageId = :messageId ORDER BY stepIndex ASC")
    suspend fun listForMessage(messageId: String): List<WorkLogEntity>

    @Query("SELECT * FROM work_logs WHERE messageId = :messageId ORDER BY stepIndex ASC")
    fun observeForMessage(messageId: String): Flow<List<WorkLogEntity>>

    @Query("SELECT * FROM work_logs WHERE conversationId = :conversationId ORDER BY createdAtMillis ASC")
    suspend fun listForConversation(conversationId: String): List<WorkLogEntity>

    @Query("DELETE FROM work_logs WHERE conversationId = :conversationId")
    suspend fun deleteForConversation(conversationId: String)
}

@Dao
interface CreationRegistryDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: CreationRegistryEntity)

    @Query("SELECT * FROM creation_registry WHERE creationId = :creationId LIMIT 1")
    suspend fun getByCreationId(creationId: String): CreationRegistryEntity?

    @Query("SELECT * FROM creation_registry WHERE projectId = :projectId")
    suspend fun getByProjectId(projectId: String): List<CreationRegistryEntity>

    @Query("SELECT * FROM creation_registry WHERE creationId = :target OR relativeFilePath = :target OR projectId = :target LIMIT 1")
    suspend fun findSourceForTarget(target: String): CreationRegistryEntity?

    @Query("DELETE FROM creation_registry WHERE creationId = :creationId")
    suspend fun deleteByCreationId(creationId: String)
}

@Dao
interface UserPreferenceDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(pref: UserPreferenceEntity)

    @Query("SELECT * FROM user_preferences ORDER BY updatedAtMillis DESC")
    suspend fun listAll(): List<UserPreferenceEntity>

    @Query("SELECT * FROM user_preferences ORDER BY updatedAtMillis DESC")
    fun observeAll(): Flow<List<UserPreferenceEntity>>

    @Query("SELECT * FROM user_preferences WHERE `key` = :key LIMIT 1")
    suspend fun getByKey(key: String): UserPreferenceEntity?

    @Query("DELETE FROM user_preferences WHERE `key` = :key")
    suspend fun deleteByKey(key: String)
}

@Dao
interface ConversationDraftDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(draft: ConversationDraftEntity)

    @Query("SELECT * FROM conversation_drafts WHERE conversationId = :conversationId LIMIT 1")
    suspend fun getByConversationId(conversationId: String): ConversationDraftEntity?

    @Query("DELETE FROM conversation_drafts WHERE conversationId = :conversationId")
    suspend fun deleteByConversationId(conversationId: String)
}

@Dao
interface AgentPersistenceDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRun(run: AgentRunEntity)

    @Query("SELECT * FROM agent_runs WHERE runId = :runId LIMIT 1")
    suspend fun getRunById(runId: String): AgentRunEntity?

    @Query("SELECT * FROM agent_runs WHERE status = 'RUNNING' ORDER BY updatedAtMillis DESC")
    suspend fun listActiveRuns(): List<AgentRunEntity>

    @Query("SELECT * FROM agent_runs WHERE conversationId = :conversationId ORDER BY updatedAtMillis DESC LIMIT 1")
    suspend fun latestRunForConversation(conversationId: String): AgentRunEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCheckpoint(checkpoint: AgentStepCheckpointEntity)

    @Query("SELECT * FROM agent_step_checkpoints WHERE runId = :runId ORDER BY stepIndex ASC")
    suspend fun listCheckpointsForRun(runId: String): List<AgentStepCheckpointEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertEvent(event: AgentEventEntity)

    @Query("SELECT * FROM agent_events WHERE runId = :runId ORDER BY createdAtMillis ASC")
    fun observeEventsForRun(runId: String): Flow<List<AgentEventEntity>>

    @Query("SELECT * FROM agent_events WHERE runId = :runId ORDER BY createdAtMillis ASC")
    suspend fun listEventsForRun(runId: String): List<AgentEventEntity>

    @Query("SELECT * FROM agent_events WHERE conversationId = :conversationId ORDER BY createdAtMillis ASC")
    fun observeEventsForConversation(conversationId: String): Flow<List<AgentEventEntity>>
}


