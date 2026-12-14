package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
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

    @Query("SELECT id FROM dev_files WHERE isStarred = 1")
    fun observeStarredIds(): Flow<List<String>>

    @Query("SELECT * FROM dev_files WHERE isStarred = 0 AND path LIKE 'creations/%' AND updatedAtMillis < :cutoffMillis")
    suspend fun listExpiredUnstarredCreations(cutoffMillis: Long): List<DevFileEntity>

    @Query("DELETE FROM dev_files WHERE isStarred = 0 AND path LIKE 'creations/%' AND updatedAtMillis < :cutoffMillis")
    suspend fun deleteExpiredUnstarredCreations(cutoffMillis: Long): Int

    @Query("SELECT * FROM dev_files WHERE isStarred = 0 AND path LIKE 'creations/%'")
    suspend fun listAllUnstarredCreations(): List<DevFileEntity>

    @Query("DELETE FROM dev_files WHERE isStarred = 0 AND path LIKE 'creations/%'")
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

    @Query("SELECT * FROM creative_assets WHERE isStarred = 0 AND createdAtMillis < :cutoffMillis")
    suspend fun listExpiredUnstarred(cutoffMillis: Long): List<CreativeAssetEntity>

    @Query("DELETE FROM creative_assets WHERE isStarred = 0 AND createdAtMillis < :cutoffMillis")
    suspend fun deleteExpiredUnstarred(cutoffMillis: Long): Int

    @Query("SELECT * FROM creative_assets WHERE isStarred = 0")
    suspend fun listAllUnstarred(): List<CreativeAssetEntity>

    @Query("DELETE FROM creative_assets WHERE isStarred = 0")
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
    @Query("SELECT * FROM file_cache WHERE path = :path LIMIT 1")
    suspend fun getByPath(path: String): FileCacheEntity?

    @Query("SELECT * FROM file_cache WHERE projectId = :projectId ORDER BY lastModifiedAt DESC")
    suspend fun listByProject(projectId: String): List<FileCacheEntity>

    @Query("SELECT * FROM file_cache WHERE projectId = :projectId ORDER BY lastModifiedAt DESC")
    fun observeByProject(projectId: String): Flow<List<FileCacheEntity>>

    @Query("SELECT * FROM file_cache ORDER BY lastModifiedAt DESC")
    suspend fun listAll(): List<FileCacheEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: FileCacheEntity)

    @Query("UPDATE file_cache SET lastReadAt = :readAt WHERE path = :path")
    suspend fun touchReadAt(path: String, readAt: Long)

    @Query("DELETE FROM file_cache WHERE path = :path")
    suspend fun deleteByPath(path: String)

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


