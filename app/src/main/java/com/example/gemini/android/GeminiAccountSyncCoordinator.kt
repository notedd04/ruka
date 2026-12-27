package com.example.gemini.android

import android.content.Context
import com.example.data.local.AioDatabase
import com.example.data.local.ConversationEntity
import com.example.data.local.MessageEntity
import com.example.data.local.RemoteChatBindingEntity
import com.example.gemini.protocol.AccountRef
import com.example.gemini.protocol.GeminiClient
import com.example.gemini.protocol.RemoteChatSummary
import com.example.gemini.protocol.UsageSnapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.UUID

/**
 * Coordinates 1:1 synchronization between AIO chats and remote Gemini conversations (Spec §§6.4, 15, 15.1):
 * - Keeps remote conversation ID, last response ID, and choice ID per account & per thread.
 * - Cross-checks on open: fetches missing turns from Gemini so local & site history stay identical.
 * - Lists & imports existing Gemini conversations directly as linked AIO threads.
 * - Handles account switches: seeds a new remote conversation with compact summary + last N turns.
 * - Deletes linked remote chats when explicitly confirmed by the user.
 */
class GeminiAccountSyncCoordinator(
    private val context: Context,
    private val database: AioDatabase,
    private val clientFactory: GeminiClientFactory,
    private val vault: WebSessionVault,
    private val diagnostics: DiagnosticsLogger? = null
) {
    private val remoteBindingDao = database.remoteChatBindingDao()
    private val conversationDao = database.conversationDao()
    private val messageDao = database.messageDao()

    suspend fun getBinding(localConversationId: String, accountId: String): RemoteChatBindingEntity? =
        withContext(Dispatchers.IO) {
            remoteBindingDao.getByConversationAndAccount(localConversationId, accountId)
        }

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

    suspend fun clearBinding(localConversationId: String, accountId: String) =
        withContext(Dispatchers.IO) {
            remoteBindingDao.deleteForConversationAndAccount(localConversationId, accountId)
        }

    /**
     * Cross-check on open (Spec §15.1 item 5):
     * Verifies session health and pulls any turns added on gemini.google.com since last sync.
     * Returns count of newly imported missing turns (or failure if unhealthy).
     */
    suspend fun crossCheckOnOpen(
        localConversationId: String,
        account: AccountRef,
        geminiClient: GeminiClient
    ): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val binding = remoteBindingDao.getByConversationAndAccount(localConversationId, account.id)
                ?: return@runCatching 0
            val health = geminiClient.health()
            if (!health.ok) {
                diagnostics?.logEvent(
                    tag = "sync",
                    message = "Cross-check skipped for ${account.id}: ${health.state.name}"
                )
                return@runCatching 0
            }

            val webClient = geminiClient as? WebSessionGeminiClient ?: return@runCatching 0
            val remoteTurns = webClient.fetchRemoteChatHistory(
                conversationId = binding.remoteConversationId,
                accountId = account.id,
                limit = 40
            )
            if (remoteTurns.isEmpty()) return@runCatching 0

            val localMessages = messageDao.listByConversation(localConversationId)
            val existingFingerprints = localMessages.map {
                "${it.role.lowercase()}:${it.content.trim().take(120)}"
            }.toHashSet()

            var inserted = 0
            var latestRespId = binding.lastResponseId
            var latestChoiceId = binding.lastChoiceId
            val baseTime = (localMessages.lastOrNull()?.createdAtMillis ?: System.currentTimeMillis()) + 1L

            val syncedModelId = webClient.models().firstOrNull()?.id?.takeIf { it.isNotBlank() } ?: "gemini-4-hydrogen"
            remoteTurns.forEachIndexed { idx, turn ->
                val roleNorm = if (turn.isUser) "user" else "assistant"
                val content = turn.text.trim()
                if (content.isNotBlank() || turn.mediaItems.isNotEmpty()) {
                    val fp = "$roleNorm:${content.take(120)}:${turn.mediaItems.size}"
                    if (existingFingerprints.add(fp)) {
                        val extrasJson = if (turn.mediaItems.isNotEmpty()) {
                            com.example.ui.components.serializeMessageExtrasJson(emptyList(), turn.mediaItems)
                        } else "[]"
                        messageDao.upsert(
                            MessageEntity(
                                id = UUID.randomUUID().toString(),
                                conversationId = localConversationId,
                                role = roleNorm,
                                content = content.ifBlank { "Generated media" },
                                citationsJson = extrasJson,
                                providerId = "gemini",
                                modelId = syncedModelId,
                                actualModelUsed = syncedModelId,
                                createdAtMillis = baseTime + idx * 10L
                            )
                        )
                        inserted++
                    }
                }
                if (turn.responseId.isNotBlank()) latestRespId = turn.responseId
                if (turn.choiceId.isNotBlank()) latestChoiceId = turn.choiceId
            }

            if (inserted > 0 || latestRespId != binding.lastResponseId || latestChoiceId != binding.lastChoiceId) {
                remoteBindingDao.upsert(
                    binding.copy(
                        lastResponseId = latestRespId,
                        lastChoiceId = latestChoiceId,
                        lastSyncedAtMillis = System.currentTimeMillis()
                    )
                )
            }
            inserted
        }
    }

    /** Lists existing conversations from the signed-in Gemini account. */
    suspend fun fetchRemoteChatList(
        account: AccountRef,
        geminiClient: GeminiClient,
        limit: Int = 30
    ): Result<List<RemoteChatSummary>> = withContext(Dispatchers.IO) {
        runCatching {
            val webClient = geminiClient as? WebSessionGeminiClient ?: return@runCatching emptyList()
            webClient.fetchRemoteChats(accountId = account.id, limit = limit)
        }
    }

    /**
     * Builds a compact seed prompt when switching accounts mid-thread (Spec §6.4 & §15.1 item 4).
     */
    suspend fun buildAccountSwitchSeedPrompt(
        localConversationId: String,
        lastNTurns: Int = 4
    ): String = withContext(Dispatchers.IO) {
        val messages = messageDao.listByConversation(localConversationId)
        if (messages.isEmpty()) return@withContext ""

        val recentMessages = messages.takeLast(lastNTurns * 2)
        buildString {
            append("[Context: Continuing conversation from previous account]\n")
            recentMessages.forEach { msg ->
                val role = if (msg.role.equals("user", ignoreCase = true)) "User" else "Assistant"
                append("$role: ${msg.content.take(400)}\n")
            }
        }
    }

    /**
     * Imports an existing remote Gemini chat (with its full turn history) as a linked local AIO thread.
     */
    suspend fun importRemoteChatAsThread(
        account: AccountRef,
        remoteConversationId: String,
        remoteTitle: String,
        workspaceId: String,
        geminiClient: GeminiClient? = null
    ): String = withContext(Dispatchers.IO) {
        val existingBinding = remoteBindingDao.getByRemoteId(remoteConversationId)
        if (existingBinding != null && conversationDao.getById(existingBinding.localConversationId) != null) {
            return@withContext existingBinding.localConversationId
        }

        val now = System.currentTimeMillis()
        val newConvId = UUID.randomUUID().toString()
        val webClient = geminiClient as? WebSessionGeminiClient
        val importedModelId = webClient?.models()?.firstOrNull()?.id?.takeIf { it.isNotBlank() } ?: "gemini-4-hydrogen"
        val conv = ConversationEntity(
            id = newConvId,
            workspaceId = workspaceId,
            title = remoteTitle.ifBlank { "Imported Gemini Chat" },
            providerId = "gemini",
            modelId = importedModelId,
            createdAtMillis = now,
            updatedAtMillis = now
        )
        conversationDao.upsert(conv)

        var lastRespId = ""
        var lastChoiceId = ""
        if (webClient != null) {
            val turns = runCatching {
                webClient.fetchRemoteChatHistory(
                    conversationId = remoteConversationId,
                    accountId = account.id,
                    limit = 40
                )
            }.getOrDefault(emptyList())
            turns.forEachIndexed { idx, turn ->
                val roleNorm = if (turn.isUser) "user" else "assistant"
                val content = turn.text.trim()
                if (content.isNotBlank() || turn.mediaItems.isNotEmpty()) {
                    val extrasJson = if (turn.mediaItems.isNotEmpty()) {
                        com.example.ui.components.serializeMessageExtrasJson(emptyList(), turn.mediaItems)
                    } else "[]"
                    messageDao.upsert(
                        MessageEntity(
                            id = UUID.randomUUID().toString(),
                            conversationId = newConvId,
                            role = roleNorm,
                            content = content.ifBlank { "Generated media" },
                            citationsJson = extrasJson,
                            providerId = "gemini",
                            modelId = importedModelId,
                            actualModelUsed = importedModelId,
                            createdAtMillis = now + idx * 10L
                        )
                    )
                }
                if (turn.responseId.isNotBlank()) lastRespId = turn.responseId
                if (turn.choiceId.isNotBlank()) lastChoiceId = turn.choiceId
            }
        }

        updateBinding(
            localConversationId = newConvId,
            accountId = account.id,
            remoteConversationId = remoteConversationId,
            lastResponseId = lastRespId,
            lastChoiceId = lastChoiceId,
            remoteTitle = remoteTitle
        )
        newConvId
    }

    /** Deletes the remote Gemini chat if linked to [localConversationId] and [alsoDeleteOnGemini] is true. */
    suspend fun deleteRemoteChatIfLinked(
        localConversationId: String,
        accountId: String,
        alsoDeleteOnGemini: Boolean,
        geminiClient: GeminiClient? = null
    ): Boolean = withContext(Dispatchers.IO) {
        val binding = remoteBindingDao.getByConversationAndAccount(localConversationId, accountId)
            ?: return@withContext false
        val deletedRemote = if (alsoDeleteOnGemini) {
            val webClient = geminiClient as? WebSessionGeminiClient
            runCatching {
                webClient?.deleteRemoteChat(binding.remoteConversationId, accountId) ?: false
            }.getOrDefault(false)
        } else {
            false
        }
        remoteBindingDao.deleteForConversation(localConversationId)
        deletedRemote
    }

    /** Reads usage snapshot from Gemini and updates the encrypted account vault (Spec §7.2). */
    suspend fun refreshUsage(account: AccountRef, geminiClient: GeminiClient): UsageSnapshot? =
        withContext(Dispatchers.IO) {
            runCatching {
                val usage = geminiClient.usage()
                if (usage != null && account.id.isNotBlank()) {
                    vault.updateUsageSnapshot(account.id, usage)
                }
                usage
            }.getOrNull()
        }
}
