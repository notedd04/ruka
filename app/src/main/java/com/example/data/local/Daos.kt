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

    @Query("SELECT * FROM workspaces ORDER BY updatedAtMillis DESC")
    suspend fun getAll(): List<WorkspaceEntity>

    @Query("SELECT COUNT(*) FROM workspaces")
    suspend fun count(): Int

    @Query("SELECT * FROM workspaces WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): WorkspaceEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(workspace: WorkspaceEntity)

    @Query("DELETE FROM workspaces WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface ConversationDao {
    @Query("SELECT * FROM conversations WHERE workspaceId = :workspaceId ORDER BY pinned DESC, updatedAtMillis DESC")
    fun observeForWorkspace(workspaceId: String): Flow<List<ConversationEntity>>

    @Query("SELECT * FROM conversations ORDER BY pinned DESC, updatedAtMillis DESC")
    fun observeAll(): Flow<List<ConversationEntity>>

    @Query("SELECT * FROM conversations WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): ConversationEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(conversation: ConversationEntity)

    @Query("DELETE FROM conversations WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM conversations WHERE workspaceId = :workspaceId")
    suspend fun deleteForWorkspace(workspaceId: String)
}

@Dao
interface MessageDao {
    @Query("SELECT * FROM messages WHERE conversationId = :conversationId ORDER BY createdAtMillis ASC")
    fun observeForConversation(conversationId: String): Flow<List<MessageEntity>>

    @Query("SELECT * FROM messages WHERE conversationId = :conversationId ORDER BY createdAtMillis ASC")
    fun observeByConversation(conversationId: String): Flow<List<MessageEntity>>

    @Query("SELECT * FROM messages WHERE conversationId = :conversationId ORDER BY createdAtMillis ASC")
    suspend fun listByConversation(conversationId: String): List<MessageEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(message: MessageEntity)

    @Query("DELETE FROM messages WHERE conversationId = :conversationId")
    suspend fun deleteForConversation(conversationId: String)

    @Query("DELETE FROM messages WHERE conversationId = :conversationId AND createdAtMillis >= :afterMillis")
    suspend fun deleteAfter(conversationId: String, afterMillis: Long)
}

@Dao
interface KnowledgeDao {
    @Query("SELECT * FROM knowledge_nodes WHERE workspaceId = :workspaceId ORDER BY updatedAtMillis DESC")
    fun observeNodesForWorkspace(workspaceId: String): Flow<List<KnowledgeNodeEntity>>

    @Query("SELECT * FROM knowledge_nodes ORDER BY updatedAtMillis DESC")
    fun observeNodes(): Flow<List<KnowledgeNodeEntity>>

    @Query("SELECT * FROM knowledge_edges WHERE workspaceId = :workspaceId")
    fun observeEdgesForWorkspace(workspaceId: String): Flow<List<KnowledgeEdgeEntity>>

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
}

@Dao
interface WorkflowDao {
    @Query("SELECT * FROM workflows WHERE workspaceId = :workspaceId ORDER BY updatedAtMillis DESC")
    fun observeForWorkspace(workspaceId: String): Flow<List<WorkflowEntity>>

    @Query("SELECT * FROM workflows ORDER BY updatedAtMillis DESC")
    fun observeAll(): Flow<List<WorkflowEntity>>

    @Query("SELECT * FROM workflows WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): WorkflowEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(workflow: WorkflowEntity)

    @Query("DELETE FROM workflows WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface ModelCatalogDao {
    @Query("SELECT * FROM model_collections ORDER BY updatedAtMillis DESC")
    fun observeCollections(): Flow<List<ModelCollectionEntity>>

    @Query("SELECT COUNT(*) FROM model_collections")
    suspend fun collectionCount(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCollection(collection: ModelCollectionEntity)

    @Query("SELECT * FROM recent_models ORDER BY lastUsedMillis DESC LIMIT 20")
    fun observeRecents(): Flow<List<RecentModelEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRecent(recent: RecentModelEntity)
}

@Dao
interface DevFileDao {
    @Query("SELECT * FROM dev_files WHERE workspaceId = :workspaceId ORDER BY updatedAtMillis DESC")
    fun observeForWorkspace(workspaceId: String): Flow<List<DevFileEntity>>

    @Query("SELECT * FROM dev_files ORDER BY updatedAtMillis DESC")
    fun observeAll(): Flow<List<DevFileEntity>>

    @Query("SELECT * FROM dev_files WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): DevFileEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(file: DevFileEntity)

    @Query("DELETE FROM dev_files WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface CreativeAssetDao {
    @Query("SELECT * FROM creative_assets WHERE workspaceId = :workspaceId ORDER BY createdAtMillis DESC")
    fun observeForWorkspace(workspaceId: String): Flow<List<CreativeAssetEntity>>

    @Query("SELECT * FROM creative_assets ORDER BY createdAtMillis DESC")
    fun observeAll(): Flow<List<CreativeAssetEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(asset: CreativeAssetEntity)

    @Query("DELETE FROM creative_assets WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface ExtensionDao {
    @Query("SELECT * FROM extensions ORDER BY name ASC")
    fun observeExtensions(): Flow<List<ExtensionEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertExtension(extension: ExtensionEntity)

    @Query("SELECT * FROM proactive_jobs ORDER BY name ASC")
    fun observeJobs(): Flow<List<ProactiveJobEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertJob(job: ProactiveJobEntity)
}
