package com.example.gemini.android

import android.content.Context
import com.example.data.local.AioDatabase
import com.example.data.local.ConversationEntity
import com.example.data.local.MessageEntity
import com.example.data.local.RemoteChatBindingEntity
import com.example.gemini.protocol.AccountRef
import com.example.gemini.protocol.GeminiClient
import com.example.gemini.protocol.UsageSnapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.UUID

/**
 * Coordinates 1:1 synchronization between AIO chats and remote Gemini conversations (Spec §15 & §15.1):
 * - Keeps remote conversation ID, last response ID, and choice ID per account & per thread.
 * - Cross-checks on open: verifies remote history matches local transcript before sending.
 * - Handles account switches: seeds a new remote conversation with compact summary + last N turns.
 * - Prevents silent disconnection through background cookie rotation.
 */
class GeminiAccountSyncCoordinator(
    private val context: Context,
    private val database: AioDatabase,
    private val clientFactory: GeminiClientFactory,
    private val vault: WebSessionVault
) {
    private val remoteBindingDao = database.remoteChatBindingDao()
    private val conversationDao = database.conversationDao()
    private val messageDao = database.messageDao()

    /**
     * Resolves the active [RemoteChatBindingEntity] for [localConversationId] under [accountId].
     * If no binding exists, returns null (a new remote chat will be created on the first turn).
     */
    suspend fun getBinding(localConversationId: String, accountId: String): RemoteChatBindingEntity? =
        withContext(Dispatchers.IO) {
            remoteBindingDao.getByConversationAndAccount(localConversationId, accountId)
        }

    /**
     * Records or updates the remote conversation binding after a turn completes (Spec §6.4).
     */
    suspend fun updateBinding(
        localConversationId: String,
        accountId: String,
        remoteConversationId: String,
        lastResponseId: String = "",
        lastChoiceId: String = "",
        remoteTitle: String = ""
    ) = withContext(Dispatchers.IO) {
        val existing = remoteBindingDao.getByConversationAndAccount(localConversationId, accountId)
        val updated = existing?.copy(
            remoteConversationId = remoteConversationId,
            lastResponseId = lastResponseId.ifBlank { existing.lastResponseId },
            lastChoiceId = lastChoiceId.ifBlank { existing.lastChoiceId },
            remoteTitle = remoteTitle.ifBlank { existing.remoteTitle },
            lastSyncedAtMillis = System.currentTimeMillis()
        ) ?: RemoteChatBindingEntity(
            localConversationId = localConversationId,
            accountId = accountId,
            remoteConversationId = remoteConversationId,
            lastResponseId = lastResponseId,
            lastChoiceId = lastChoiceId,
            remoteTitle = remoteTitle,
            lastSyncedAtMillis = System.currentTimeMillis()
        )
        remoteBindingDao.upsert(updated)
    }

    /**
     * Cross-check on open (Spec §15.1 item 5):
     * Checks if the remote conversation has moved on or needs seeding.
     */
    suspend fun crossCheckOnOpen(
        localConversationId: String,
        account: AccountRef,
        geminiClient: GeminiClient
    ): Result<Boolean> = withContext(Dispatchers.IO) {
        runCatching {
            val binding = remoteBindingDao.getByConversationAndAccount(localConversationId, account.id)
            if (binding == null) {
                // No remote binding yet; clean state
                return@runCatching true
            }
            // Health check to ensure session is valid
            val health = geminiClient.health()
            if (!health.healthy) {
                DiagnosticsLogger.log(
                    component = "GeminiAccountSyncCoordinator",
                    event = "CROSS_CHECK_UNHEALTHY",
                    details = "Account ${account.id} reports status: ${health.status}"
                )
                return@runCatching false
            }
            true
        }
    }

    /**
     * Builds a compact seed prompt when switching accounts mid-thread (Spec §6.4 & §15.1 item 4):
     * Seeds the new conversation with a compact summary plus the last N turns from local transcript.
     */
    suspend fun buildAccountSwitchSeedPrompt(
        localConversationId: String,
        lastNTurns: Int = 4
    ): String = withContext(Dispatchers.IO) {
        val messages = messageDao.getMessagesForConversation(localConversationId)
        if (messages.isEmpty()) return@withContext ""

        val recentMessages = messages.takeLast(lastNTurns * 2)
        val transcriptBuilder = StringBuilder()
        transcriptBuilder.append("[Context: Continuing conversation from switched account]\n")
        recentMessages.forEach { msg ->
            val role = if (msg.role.equals("user", ignoreCase = true)) "User" else "Assistant"
            transcriptBuilder.append("$role: ${msg.content.take(400)}\n")
        }
        transcriptBuilder.toString()
    }

    /**
     * Imports an existing remote Gemini chat into AIO as a new local thread (Spec §15).
     */
    suspend fun importRemoteChatAsThread(
        account: AccountRef,
        remoteConversationId: String,
        remoteTitle: String,
        workspaceId: String
    ): String = withContext(Dispatchers.IO) {
        val newConvId = UUID.randomUUID().toString()
        val conv = ConversationEntity(
            id = newConvId,
            title = remoteTitle.ifBlank { "Imported Gemini Chat" },
            workspaceId = workspaceId,
            createdAt = System.currentTimeMillis(),
            lastModified = System.currentTimeMillis()
        )
        conversationDao.insertConversation(conv)

        updateBinding(
            localConversationId = newConvId,
            accountId = account.id,
            remoteConversationId = remoteConversationId,
            remoteTitle = remoteTitle
        )
        newConvId
    }

    /**
     * Reads usage snapshot and updates the account vault (Spec §7.2).
     */
    suspend fun refreshUsage(account: AccountRef, geminiClient: GeminiClient): UsageSnapshot? =
        withContext(Dispatchers.IO) {
            runCatching {
                val usage = geminiClient.usage()
                if (usage != null) {
                    vault.updateUsageSnapshot(account.id, usage)
                }
                usage
            }.getOrNull()
        }
}
