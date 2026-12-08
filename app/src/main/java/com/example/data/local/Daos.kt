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
    @Query("SELECT * FROM dev_files ORDER BY path ASC")
    fun observeAll(): Flow<List<DevFileEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: DevFileEntity)

    @Query("DELETE FROM dev_files WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM dev_files WHERE workspaceId = :workspaceId")
    suspend fun deleteByWorkspace(workspaceId: String)
}

@Dao
interface CreativeAssetDao {
    @Query("SELECT * FROM creative_assets ORDER BY createdAtMillis DESC")
    fun observeAll(): Flow<List<CreativeAssetEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: CreativeAssetEntity)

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
