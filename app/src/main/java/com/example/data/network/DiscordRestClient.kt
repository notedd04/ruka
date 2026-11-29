package com.example.data.network

import com.example.domain.model.DiscordAuditLogEntry
import com.example.domain.model.DiscordAutoModerationRuleInfo
import com.example.domain.model.DiscordBanInfo
import com.example.domain.model.DiscordBotUser
import com.example.domain.model.DiscordChannelInfo
import com.example.domain.model.DiscordEmbedDraft
import com.example.domain.model.DiscordGuildInfo
import com.example.domain.model.DiscordPermissionOverwrite
import com.example.domain.model.DiscordRoleInfo
import com.example.domain.model.DiscordScheduledEventInfo
import com.example.domain.model.DiscordWebhookInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.io.InterruptedIOException
import java.net.SocketTimeoutException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit

data class DiscordApiResult<T>(
    val success: Boolean,
    val statusCode: Int,
    val data: T? = null,
    val errorMessage: String? = null,
    val payloadJson: String = "",
    val uncertainTimeout: Boolean = false,
    val reconciledAfterTimeout: Boolean = false
)

class DiscordRestClient {

    val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .build()

    private val jsonMedia = "application/json; charset=utf-8".toMediaType()
    private val baseUrl = "https://discord.com/api/v10"

    private suspend fun executeWithRateLimit(request: Request): Pair<Int, String> {
        var attempts = 0
        while (true) {
            val resp: Response = httpClient.newCall(request).execute()
            val code = resp.code
            val raw = resp.body?.string().orEmpty()
            resp.close()
            if (code == 429 && attempts < 3) {
                val retryAfterSec = runCatching {
                    JSONObject(raw).optDouble("retry_after", 1.2)
                }.getOrDefault(1.2)
                delay(((retryAfterSec * 1000).toLong() + 150L).coerceIn(300L, 10_000L))
                attempts++
                continue
            }
            return code to raw
        }
    }

    private fun isoNow(): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US)
        sdf.timeZone = TimeZone.getTimeZone("UTC")
        return sdf.format(Date())
    }

    fun buildPayloadJson(draft: DiscordEmbedDraft, includeWebhookOverrides: Boolean): JSONObject {
        val root = JSONObject()
        if (draft.content.isNotBlank()) {
            root.put("content", draft.content.take(2000))
        }
        if (draft.tts) {
            root.put("tts", true)
        }
        if (includeWebhookOverrides) {
            if (draft.usernameOverride.isNotBlank()) {
                root.put("username", draft.usernameOverride.take(80))
            }
            if (draft.avatarUrlOverride.isNotBlank()) {
                root.put("avatar_url", draft.avatarUrlOverride.trim())
            }
        }

        val hasAnyEmbedField = draft.hasEmbed && (
            draft.title.isNotBlank() ||
                draft.description.isNotBlank() ||
                draft.authorName.isNotBlank() ||
                draft.footerText.isNotBlank() ||
                draft.imageUrl.isNotBlank() ||
                draft.thumbnailUrl.isNotBlank() ||
                draft.fields.any { it.name.isNotBlank() && it.value.isNotBlank() }
            )

        if (hasAnyEmbedField) {
            val embed = JSONObject()
            if (draft.title.isNotBlank()) embed.put("title", draft.title.take(256))
            if (draft.url.isNotBlank()) embed.put("url", draft.url.trim())
            if (draft.description.isNotBlank()) embed.put("description", draft.description.take(4096))
            embed.put("color", draft.colorInt and 0xFFFFFF)

            if (draft.authorName.isNotBlank()) {
                val author = JSONObject().put("name", draft.authorName.take(256))
                if (draft.authorIconUrl.isNotBlank()) author.put("icon_url", draft.authorIconUrl.trim())
                embed.put("author", author)
            }
            if (draft.thumbnailUrl.isNotBlank()) {
                embed.put("thumbnail", JSONObject().put("url", draft.thumbnailUrl.trim()))
            }
            if (draft.imageUrl.isNotBlank()) {
                embed.put("image", JSONObject().put("url", draft.imageUrl.trim()))
            }
            if (draft.footerText.isNotBlank()) {
                val footer = JSONObject().put("text", draft.footerText.take(2048))
                if (draft.footerIconUrl.isNotBlank()) footer.put("icon_url", draft.footerIconUrl.trim())
                embed.put("footer", footer)
            }
            if (draft.includeTimestamp) {
                embed.put("timestamp", isoNow())
            }
            val validFields = draft.fields.filter { it.name.isNotBlank() && it.value.isNotBlank() }.take(25)
            if (validFields.isNotEmpty()) {
                val arr = JSONArray()
                validFields.forEach { f ->
                    arr.put(
                        JSONObject().apply {
                            put("name", f.name.take(256))
                            put("value", f.value.take(1024))
                            put("inline", f.inline)
                        }
                    )
                }
                embed.put("fields", arr)
            }
            root.put("embeds", JSONArray().put(embed))
        }
        return root
    }

    suspend fun verifyBotToken(rawToken: String): DiscordApiResult<DiscordBotUser> = withContext(Dispatchers.IO) {
        val token = rawToken.trim().removePrefix("Bot ").trim()
        try {
            val userReq = Request.Builder()
                .url("$baseUrl/users/@me")
                .header("Authorization", "Bot $token")
                .get()
                .build()

            val (code, raw) = executeWithRateLimit(userReq)
            if (code !in 200..299) {
                return@withContext DiscordApiResult(
                    success = false,
                    statusCode = code,
                    errorMessage = parseDiscordError(raw, "Invalid bot token (HTTP $code)")
                )
            }
            val u = JSONObject(raw)
            val id = u.getString("id")
            val username = u.getString("username")
            val discriminator = u.optString("discriminator", "0")
            val avatarHash = u.optString("avatar", "")
            val avatarUrl = if (avatarHash.isNotBlank()) {
                "https://cdn.discordapp.com/avatars/$id/$avatarHash.png"
            } else null

            var appId = id
            val appReq = Request.Builder()
                .url("$baseUrl/oauth2/applications/@me")
                .header("Authorization", "Bot $token")
                .get()
                .build()
            runCatching {
                val (appCode, appRaw) = executeWithRateLimit(appReq)
                if (appCode in 200..299) {
                    appId = JSONObject(appRaw).optString("id", id)
                }
            }

            DiscordApiResult(
                success = true,
                statusCode = code,
                data = DiscordBotUser(
                    id = id,
                    username = username,
                    discriminator = discriminator,
                    avatarUrl = avatarUrl,
                    applicationId = appId
                )
            )
        } catch (e: Exception) {
            DiscordApiResult(success = false, statusCode = 0, errorMessage = e.message ?: "Connection failed")
        }
    }

    suspend fun fetchGuilds(rawToken: String): DiscordApiResult<List<DiscordGuildInfo>> = withContext(Dispatchers.IO) {
        val token = rawToken.trim().removePrefix("Bot ").trim()
        try {
            val req = Request.Builder()
                .url("$baseUrl/users/@me/guilds")
                .header("Authorization", "Bot $token")
                .get()
                .build()
            val (code, raw) = executeWithRateLimit(req)
            if (code !in 200..299) {
                return@withContext DiscordApiResult(
                    success = false,
                    statusCode = code,
                    errorMessage = parseDiscordError(raw, "Failed to load servers (HTTP $code)")
                )
            }
            val arr = JSONArray(raw)
            val guilds = buildList {
                for (i in 0 until arr.length()) {
                    val g = arr.getJSONObject(i)
                    val gid = g.getString("id")
                    val icon = g.optString("icon", "")
                    add(
                        DiscordGuildInfo(
                            id = gid,
                            name = g.getString("name"),
                            iconUrl = if (icon.isNotBlank()) "https://cdn.discordapp.com/icons/$gid/$icon.png" else null
                        )
                    )
                }
            }
            DiscordApiResult(success = true, statusCode = code, data = guilds)
        } catch (e: Exception) {
            DiscordApiResult(success = false, statusCode = 0, errorMessage = e.message)
        }
    }

    suspend fun fetchAllChannels(rawToken: String, guildId: String): DiscordApiResult<List<DiscordChannelInfo>> =
        withContext(Dispatchers.IO) {
            val token = rawToken.trim().removePrefix("Bot ").trim()
            try {
                val req = Request.Builder()
                    .url("$baseUrl/guilds/$guildId/channels")
                    .header("Authorization", "Bot $token")
                    .get()
                    .build()
                val (code, raw) = executeWithRateLimit(req)
                if (code !in 200..299) {
                    return@withContext DiscordApiResult(
                        success = false,
                        statusCode = code,
                        errorMessage = parseDiscordError(raw, "Failed to load channels (HTTP $code)")
                    )
                }
                val arr = JSONArray(raw)
                val channels = buildList {
                    for (i in 0 until arr.length()) {
                        val c = arr.getJSONObject(i)
                        add(parseChannelInfo(c))
                    }
                }.sortedBy { it.position }
                DiscordApiResult(success = true, statusCode = code, data = channels)
            } catch (e: Exception) {
                DiscordApiResult(success = false, statusCode = 0, errorMessage = e.message, uncertainTimeout = isTimeoutException(e))
            }
        }

    suspend fun fetchActiveGuildThreads(
        rawToken: String,
        guildId: String
    ): DiscordApiResult<List<DiscordChannelInfo>> = withContext(Dispatchers.IO) {
        val token = rawToken.trim().removePrefix("Bot ").trim()
        try {
            val req = Request.Builder()
                .url("$baseUrl/guilds/$guildId/threads/active")
                .header("Authorization", "Bot $token")
                .get()
                .build()
            val (code, raw) = executeWithRateLimit(req)
            if (code !in 200..299) {
                return@withContext DiscordApiResult(
                    success = false,
                    statusCode = code,
                    errorMessage = parseDiscordError(raw, "Fetch active threads HTTP $code")
                )
            }
            val threadsJson = JSONObject(raw).optJSONArray("threads") ?: JSONArray()
            val threads = buildList {
                for (index in 0 until threadsJson.length()) {
                    val thread = threadsJson.optJSONObject(index) ?: continue
                    val id = thread.optString("id", "")
                    val name = thread.optString("name", "")
                    if (id.isBlank() || name.isBlank()) continue
                    add(
                        DiscordChannelInfo(
                            id = id,
                            name = name,
                            type = thread.optInt("type", 11),
                            parentId = thread.optString("parent_id", "").ifBlank { null },
                            position = 0,
                            topic = null
                        )
                    )
                }
            }
            DiscordApiResult(success = true, statusCode = code, data = threads)
        } catch (error: Exception) {
            DiscordApiResult(false, 0, errorMessage = error.message)
        }
    }

    suspend fun fetchTextChannels(rawToken: String, guildId: String): DiscordApiResult<List<DiscordChannelInfo>> {
        val all = fetchAllChannels(rawToken, guildId)
        return if (all.success) {
            all.copy(data = all.data.orEmpty().filter { it.type == 0 || it.type == 5 })
        } else {
            all
        }
    }

    suspend fun createChannel(
        rawToken: String,
        guildId: String,
        name: String,
        type: Int = 0,
        parentId: String? = null,
        topic: String? = null,
        slowmodeSeconds: Int? = null
    ): DiscordApiResult<DiscordChannelInfo> = withContext(Dispatchers.IO) {
        val token = rawToken.trim().removePrefix("Bot ").trim()
        val body = JSONObject().apply {
            put("name", name.take(100))
            put("type", type)
            if (!parentId.isNullOrBlank() && type != 4) put("parent_id", parentId)
            if (!topic.isNullOrBlank() && (type == 0 || type == 5 || type == 15)) put("topic", topic.take(1024))
            if (slowmodeSeconds != null && slowmodeSeconds >= 0 && (type == 0 || type == 2)) {
                put("rate_limit_per_user", slowmodeSeconds.coerceAtMost(21600))
            }
        }.toString()
        try {
            val req = Request.Builder()
                .url("$baseUrl/guilds/$guildId/channels")
                .header("Authorization", "Bot $token")
                .post(body.toRequestBody(jsonMedia))
                .build()
            val (code, raw) = executeWithRateLimit(req)
            if (code !in 200..299) {
                return@withContext DiscordApiResult(
                    success = false,
                    statusCode = code,
                    errorMessage = parseDiscordError(raw, "Create channel HTTP $code")
                )
            }
            val c = JSONObject(raw)
            DiscordApiResult(
                success = true,
                statusCode = code,
                data = parseChannelInfo(c, fallbackType = type)
            )
        } catch (e: Exception) {
            if (isTimeoutException(e)) {
                delay(350)
                val existing = fetchAllChannels(token, guildId).data.orEmpty()
                val matched = RestTimeoutReconciler.matchCreatedChannel(
                    channels = existing.map { ReconcileChannelCandidate(it.id, it.name, it.type, it.parentId) },
                    expectedName = name,
                    expectedType = type,
                    expectedParentId = parentId
                )
                val recovered = matched?.let { m -> existing.firstOrNull { it.id == m.id } }
                if (recovered != null) {
                    return@withContext DiscordApiResult(
                        success = true,
                        statusCode = 200,
                        data = recovered,
                        reconciledAfterTimeout = true
                    )
                }
                return@withContext DiscordApiResult(
                    success = false,
                    statusCode = 0,
                    errorMessage = "Request timed out; could not verify whether #$name was created.",
                    uncertainTimeout = true
                )
            }
            DiscordApiResult(false, 0, errorMessage = e.message)
        }
    }

    suspend fun modifyChannel(
        rawToken: String,
        channelId: String,
        name: String? = null,
        topic: String? = null,
        parentId: String? = null,
        position: Int? = null,
        slowmodeSeconds: Int? = null
    ): DiscordApiResult<DiscordChannelInfo> = withContext(Dispatchers.IO) {
        val token = rawToken.trim().removePrefix("Bot ").trim()
        val body = JSONObject().apply {
            if (!name.isNullOrBlank()) put("name", name.take(100))
            if (topic != null) put("topic", topic.take(1024))
            if (parentId != null) {
                if (parentId.isBlank()) put("parent_id", JSONObject.NULL) else put("parent_id", parentId)
            }
            if (position != null) put("position", position)
            if (slowmodeSeconds != null && slowmodeSeconds >= 0) {
                put("rate_limit_per_user", slowmodeSeconds.coerceAtMost(21600))
            }
        }.toString()
        try {
            val req = Request.Builder()
                .url("$baseUrl/channels/$channelId")
                .header("Authorization", "Bot $token")
                .patch(body.toRequestBody(jsonMedia))
                .build()
            val (code, raw) = executeWithRateLimit(req)
            if (code !in 200..299) {
                return@withContext DiscordApiResult(
                    success = false,
                    statusCode = code,
                    errorMessage = parseDiscordError(raw, "Edit channel HTTP $code")
                )
            }
            val c = JSONObject(raw)
            DiscordApiResult(
                success = true,
                statusCode = code,
                data = DiscordChannelInfo(
                    id = c.getString("id"),
                    name = c.getString("name"),
                    type = c.optInt("type", 0),
                    parentId = if (c.isNull("parent_id")) null else c.optString("parent_id", "").ifBlank { null },
                    position = c.optInt("position", 0),
                    topic = if (c.isNull("topic")) null else c.optString("topic", "").ifBlank { null }
                )
            )
        } catch (e: Exception) {
            DiscordApiResult(false, 0, errorMessage = e.message)
        }
    }

    suspend fun deleteChannel(
        rawToken: String,
        channelId: String,
        reason: String = "Updated by Ruka"
    ): DiscordApiResult<Unit> = withContext(Dispatchers.IO) {
        val token = rawToken.trim().removePrefix("Bot ").trim()
        try {
            val req = Request.Builder()
                .url("$baseUrl/channels/$channelId")
                .header("Authorization", "Bot $token")
                .header("X-Audit-Log-Reason", reason.take(200))
                .delete()
                .build()
            val (code, raw) = executeWithRateLimit(req)
            DiscordApiResult(
                success = code in 200..299,
                statusCode = code,
                data = if (code in 200..299) Unit else null,
                errorMessage = if (code !in 200..299) parseDiscordError(raw, "Delete channel HTTP $code") else null
            )
        } catch (e: Exception) {
            DiscordApiResult(false, 0, errorMessage = e.message)
        }
    }

    suspend fun modifyGuild(
        rawToken: String,
        guildId: String,
        newName: String
    ): DiscordApiResult<Unit> = withContext(Dispatchers.IO) {
        val token = rawToken.trim().removePrefix("Bot ").trim()
        val body = JSONObject().put("name", newName.take(100)).toString()
        try {
            val req = Request.Builder()
                .url("$baseUrl/guilds/$guildId")
                .header("Authorization", "Bot $token")
                .patch(body.toRequestBody(jsonMedia))
                .build()
            val (code, raw) = executeWithRateLimit(req)
            DiscordApiResult(
                success = code in 200..299,
                statusCode = code,
                data = if (code in 200..299) Unit else null,
                errorMessage = if (code !in 200..299) parseDiscordError(raw, "Rename server HTTP $code") else null
            )
        } catch (e: Exception) {
            DiscordApiResult(false, 0, errorMessage = e.message)
        }
    }

    suspend fun fetchRoles(rawToken: String, guildId: String): DiscordApiResult<List<DiscordRoleInfo>> =
        withContext(Dispatchers.IO) {
            val token = rawToken.trim().removePrefix("Bot ").trim()
            try {
                val req = Request.Builder()
                    .url("$baseUrl/guilds/$guildId/roles")
                    .header("Authorization", "Bot $token")
                    .get()
                    .build()
                val (code, raw) = executeWithRateLimit(req)
                if (code !in 200..299) {
                    return@withContext DiscordApiResult(
                        success = false,
                        statusCode = code,
                        errorMessage = parseDiscordError(raw, "Roles HTTP $code")
                    )
                }
                val arr = JSONArray(raw)
                val roles = buildList {
                    for (i in 0 until arr.length()) {
                        val r = arr.getJSONObject(i)
                        add(
                            DiscordRoleInfo(
                                id = r.getString("id"),
                                name = r.getString("name"),
                                color = r.optInt("color", 0),
                                position = r.optInt("position", 0),
                                permissions = r.optString("permissions", "0")
                            )
                        )
                    }
                }.sortedByDescending { it.position }
                DiscordApiResult(success = true, statusCode = code, data = roles)
            } catch (e: Exception) {
                DiscordApiResult(false, 0, errorMessage = e.message, uncertainTimeout = isTimeoutException(e))
            }
        }

    suspend fun createRole(
        rawToken: String,
        guildId: String,
        name: String,
        colorInt: Int = 0x5865F2,
        hoist: Boolean = false,
        mentionable: Boolean = true
    ): DiscordApiResult<DiscordRoleInfo> = withContext(Dispatchers.IO) {
        val token = rawToken.trim().removePrefix("Bot ").trim()
        val body = JSONObject().apply {
            put("name", name.take(100))
            put("color", colorInt and 0xFFFFFF)
            put("hoist", hoist)
            put("mentionable", mentionable)
        }.toString()
        try {
            val req = Request.Builder()
                .url("$baseUrl/guilds/$guildId/roles")
                .header("Authorization", "Bot $token")
                .post(body.toRequestBody(jsonMedia))
                .build()
            val (code, raw) = executeWithRateLimit(req)
            if (code !in 200..299) {
                return@withContext DiscordApiResult(
                    success = false,
                    statusCode = code,
                    errorMessage = parseDiscordError(raw, "Create role HTTP $code")
                )
            }
            val r = JSONObject(raw)
            DiscordApiResult(
                success = true,
                statusCode = code,
                data = DiscordRoleInfo(
                    id = r.getString("id"),
                    name = r.getString("name"),
                    color = r.optInt("color", 0),
                    position = r.optInt("position", 0),
                    permissions = r.optString("permissions", "0")
                )
            )
        } catch (e: Exception) {
            if (isTimeoutException(e)) {
                delay(350)
                val existing = fetchRoles(token, guildId).data.orEmpty()
                val matched = RestTimeoutReconciler.matchCreatedRole(
                    roles = existing.map { ReconcileRoleCandidate(it.id, it.name, it.color) },
                    expectedName = name,
                    expectedColor = colorInt
                )
                val recovered = matched?.let { m -> existing.firstOrNull { it.id == m.id } }
                if (recovered != null) {
                    return@withContext DiscordApiResult(
                        success = true,
                        statusCode = 200,
                        data = recovered,
                        reconciledAfterTimeout = true
                    )
                }
                return@withContext DiscordApiResult(
                    success = false,
                    statusCode = 0,
                    errorMessage = "Request timed out; could not verify whether role @$name was created.",
                    uncertainTimeout = true
                )
            }
            DiscordApiResult(false, 0, errorMessage = e.message)
        }
    }

    suspend fun modifyRole(
        rawToken: String,
        guildId: String,
        roleId: String,
        newName: String? = null,
        colorInt: Int? = null
    ): DiscordApiResult<DiscordRoleInfo> = withContext(Dispatchers.IO) {
        val token = rawToken.trim().removePrefix("Bot ").trim()
        val body = JSONObject().apply {
            if (!newName.isNullOrBlank()) put("name", newName.take(100))
            if (colorInt != null) put("color", colorInt and 0xFFFFFF)
        }.toString()
        try {
            val req = Request.Builder()
                .url("$baseUrl/guilds/$guildId/roles/$roleId")
                .header("Authorization", "Bot $token")
                .patch(body.toRequestBody(jsonMedia))
                .build()
            val (code, raw) = executeWithRateLimit(req)
            if (code !in 200..299) {
                return@withContext DiscordApiResult(
                    success = false,
                    statusCode = code,
                    errorMessage = parseDiscordError(raw, "Edit role HTTP $code")
                )
            }
            val r = JSONObject(raw)
            DiscordApiResult(
                success = true,
                statusCode = code,
                data = DiscordRoleInfo(
                    id = r.getString("id"),
                    name = r.getString("name"),
                    color = r.optInt("color", 0),
                    position = r.optInt("position", 0)
                )
            )
        } catch (e: Exception) {
            DiscordApiResult(false, 0, errorMessage = e.message)
        }
    }

    suspend fun sendWebhook(webhookUrl: String, draft: DiscordEmbedDraft): DiscordApiResult<String> =
        withContext(Dispatchers.IO) {
            val cleanUrl = webhookUrl.trim()
            if (!cleanUrl.startsWith("https://")) {
                return@withContext DiscordApiResult(
                    success = false,
                    statusCode = 400,
                    errorMessage = "Webhook URL must start with https://"
                )
            }
            val payload = buildPayloadJson(draft, includeWebhookOverrides = true).toString()
            val targetUrl = if (cleanUrl.contains("?")) "$cleanUrl&wait=true" else "$cleanUrl?wait=true"
            try {
                val req = Request.Builder()
                    .url(targetUrl)
                    .post(payload.toRequestBody(jsonMedia))
                    .build()
                val (code, raw) = executeWithRateLimit(req)
                if (code !in 200..299) {
                    return@withContext DiscordApiResult(
                        success = false,
                        statusCode = code,
                        errorMessage = parseDiscordError(raw, "Webhook HTTP $code"),
                        payloadJson = payload
                    )
                }
                DiscordApiResult(success = true, statusCode = code, data = "Dispatched", payloadJson = payload)
            } catch (e: Exception) {
                DiscordApiResult(
                    success = false,
                    statusCode = 0,
                    errorMessage = e.message ?: "Webhook request failed",
                    payloadJson = payload
                )
            }
        }

    suspend fun sendBotChannelMessage(
        rawToken: String,
        channelId: String,
        draft: DiscordEmbedDraft
    ): DiscordApiResult<String> = withContext(Dispatchers.IO) {
        val token = rawToken.trim().removePrefix("Bot ").trim()
        val payload = buildPayloadJson(draft, includeWebhookOverrides = false).toString()
        val sentAtMs = System.currentTimeMillis()
        try {
            val req = Request.Builder()
                .url("$baseUrl/channels/$channelId/messages")
                .header("Authorization", "Bot $token")
                .post(payload.toRequestBody(jsonMedia))
                .build()
            val (code, raw) = executeWithRateLimit(req)
            if (code !in 200..299) {
                return@withContext DiscordApiResult(
                    success = false,
                    statusCode = code,
                    errorMessage = parseDiscordError(raw, "Channel send HTTP $code"),
                    payloadJson = payload
                )
            }
            val msgId = runCatching { JSONObject(raw).optString("id", "sent") }.getOrDefault("sent")
            DiscordApiResult(success = true, statusCode = code, data = msgId, payloadJson = payload)
        } catch (e: Exception) {
            if (isTimeoutException(e)) {
                delay(400)
                val recent = fetchRecentMessages(token, channelId, limit = 10).data.orEmpty()
                val matched = RestTimeoutReconciler.matchRecentMessage(
                    messages = recent.map {
                        ReconcileMessageCandidate(
                            id = it.id,
                            isBot = it.isBot,
                            content = it.content,
                            embedTitles = it.embedTitles,
                            timestampMs = parseDiscordTimestampMs(it.timestamp) ?: 0L
                        )
                    },
                    expectedContent = draft.content,
                    expectedEmbedTitle = if (draft.hasEmbed) draft.title else "",
                    sentAfterMs = sentAtMs
                )
                if (matched != null) {
                    return@withContext DiscordApiResult(
                        success = true,
                        statusCode = 200,
                        data = matched.id,
                        payloadJson = payload,
                        reconciledAfterTimeout = true
                    )
                }
                return@withContext DiscordApiResult(
                    success = false,
                    statusCode = 0,
                    errorMessage = "Timed out; delivery to #$channelId could not be confirmed — check channel before retrying.",
                    payloadJson = payload,
                    uncertainTimeout = true
                )
            }
            DiscordApiResult(success = false, statusCode = 0, errorMessage = e.message, payloadJson = payload)
        }
    }

    suspend fun sendBotTextReply(
        rawToken: String,
        channelId: String,
        text: String,
        replyToMessageId: String? = null
    ): DiscordApiResult<String> = withContext(Dispatchers.IO) {
        val token = rawToken.trim().removePrefix("Bot ").trim()
        val clipped = text.take(1950)
        val body = JSONObject().apply {
            put("content", clipped)
            if (!replyToMessageId.isNullOrBlank()) {
                put("message_reference", JSONObject().put("message_id", replyToMessageId))
            }
        }.toString()
        val sentAtMs = System.currentTimeMillis()
        try {
            val req = Request.Builder()
                .url("$baseUrl/channels/$channelId/messages")
                .header("Authorization", "Bot $token")
                .post(body.toRequestBody(jsonMedia))
                .build()
            val (code, raw) = executeWithRateLimit(req)
            DiscordApiResult(
                success = code in 200..299,
                statusCode = code,
                data = if (code in 200..299) runCatching { JSONObject(raw).optString("id").takeIf { it.isNotBlank() } }.getOrNull() else null,
                errorMessage = if (code !in 200..299) parseDiscordError(raw, "HTTP $code") else null,
                payloadJson = body
            )
        } catch (e: Exception) {
            if (isTimeoutException(e)) {
                delay(400)
                val recent = fetchRecentMessages(token, channelId, limit = 10).data.orEmpty()
                val matched = RestTimeoutReconciler.matchRecentMessage(
                    messages = recent.map {
                        ReconcileMessageCandidate(
                            id = it.id,
                            isBot = it.isBot,
                            content = it.content,
                            embedTitles = it.embedTitles,
                            timestampMs = parseDiscordTimestampMs(it.timestamp) ?: 0L
                        )
                    },
                    expectedContent = clipped,
                    expectedEmbedTitle = "",
                    sentAfterMs = sentAtMs
                )
                if (matched != null) {
                    return@withContext DiscordApiResult(
                        success = true,
                        statusCode = 200,
                        data = matched.id,
                        payloadJson = body,
                        reconciledAfterTimeout = true
                    )
                }
                return@withContext DiscordApiResult(
                    success = false,
                    statusCode = 0,
                    errorMessage = "Timed out; reply delivery in #$channelId could not be verified.",
                    payloadJson = body,
                    uncertainTimeout = true
                )
            }
            DiscordApiResult(success = false, statusCode = 0, errorMessage = e.message, payloadJson = body)
        }
    }

    suspend fun editBotTextMessage(
        rawToken: String,
        channelId: String,
        messageId: String,
        text: String
    ): DiscordApiResult<String> = withContext(Dispatchers.IO) {
        val token = rawToken.trim().removePrefix("Bot ").trim()
        val payload = JSONObject().put("content", text.take(1950)).toString()
        try {
            val request = Request.Builder()
                .url("$baseUrl/channels/$channelId/messages/$messageId")
                .header("Authorization", "Bot $token")
                .patch(payload.toRequestBody(jsonMedia))
                .build()
            val (code, raw) = executeWithRateLimit(request)
            DiscordApiResult(
                success = code in 200..299,
                statusCode = code,
                data = if (code in 200..299) messageId else null,
                errorMessage = if (code !in 200..299) parseDiscordError(raw, "Message edit HTTP $code") else null,
                payloadJson = payload
            )
        } catch (error: Exception) {
            DiscordApiResult(success = false, statusCode = 0, errorMessage = error.message, payloadJson = payload)
        }
    }

    suspend fun sendTypingIndicator(rawToken: String, channelId: String) = withContext(Dispatchers.IO) {
        val token = rawToken.trim().removePrefix("Bot ").trim()
        runCatching {
            val req = Request.Builder()
                .url("$baseUrl/channels/$channelId/typing")
                .header("Authorization", "Bot $token")
                .post("".toRequestBody(jsonMedia))
                .build()
            httpClient.newCall(req).execute().close()
        }
    }

    suspend fun deleteMessage(rawToken: String, channelId: String, messageId: String): DiscordApiResult<Unit> =
        withContext(Dispatchers.IO) {
            val token = rawToken.trim().removePrefix("Bot ").trim()
            try {
                val req = Request.Builder()
                    .url("$baseUrl/channels/$channelId/messages/$messageId")
                    .header("Authorization", "Bot $token")
                    .delete()
                    .build()
                val (code, _) = executeWithRateLimit(req)
                DiscordApiResult(
                    success = code in 200..299,
                    statusCode = code,
                    data = if (code in 200..299) Unit else null,
                    errorMessage = if (code !in 200..299) "Delete HTTP $code" else null
                )
            } catch (e: Exception) {
                DiscordApiResult(false, 0, errorMessage = e.message)
            }
        }

    suspend fun timeoutMember(
        rawToken: String,
        guildId: String,
        userId: String,
        minutes: Int,
        reason: String
    ): DiscordApiResult<Unit> = withContext(Dispatchers.IO) {
        val token = rawToken.trim().removePrefix("Bot ").trim()
        val sdf = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        val untilIso = sdf.format(Date(System.currentTimeMillis() + minutes * 60_000L))
        val body = JSONObject().put("communication_disabled_until", untilIso).toString()
        try {
            val req = Request.Builder()
                .url("$baseUrl/guilds/$guildId/members/$userId")
                .header("Authorization", "Bot $token")
                .header("X-Audit-Log-Reason", reason.take(200))
                .patch(body.toRequestBody(jsonMedia))
                .build()
            val (code, _) = executeWithRateLimit(req)
            DiscordApiResult(
                success = code in 200..299,
                statusCode = code,
                data = if (code in 200..299) Unit else null,
                errorMessage = if (code !in 200..299) "Timeout HTTP $code" else null
            )
        } catch (e: Exception) {
            DiscordApiResult(false, 0, errorMessage = e.message)
        }
    }

    suspend fun kickMember(rawToken: String, guildId: String, userId: String, reason: String): DiscordApiResult<Unit> =
        withContext(Dispatchers.IO) {
            val token = rawToken.trim().removePrefix("Bot ").trim()
            try {
                val req = Request.Builder()
                    .url("$baseUrl/guilds/$guildId/members/$userId")
                    .header("Authorization", "Bot $token")
                    .header("X-Audit-Log-Reason", reason.take(200))
                    .delete()
                    .build()
                val (code, _) = executeWithRateLimit(req)
                DiscordApiResult(
                    success = code in 200..299,
                    statusCode = code,
                    data = if (code in 200..299) Unit else null,
                    errorMessage = if (code !in 200..299) "Kick HTTP $code" else null
                )
            } catch (e: Exception) {
                DiscordApiResult(false, 0, errorMessage = e.message)
            }
        }

    suspend fun banMember(rawToken: String, guildId: String, userId: String, reason: String): DiscordApiResult<Unit> =
        withContext(Dispatchers.IO) {
            val token = rawToken.trim().removePrefix("Bot ").trim()
            val body = JSONObject().put("delete_message_seconds", 300).toString()
            try {
                val req = Request.Builder()
                    .url("$baseUrl/guilds/$guildId/bans/$userId")
                    .header("Authorization", "Bot $token")
                    .header("X-Audit-Log-Reason", reason.take(200))
                    .put(body.toRequestBody(jsonMedia))
                    .build()
                val (code, _) = executeWithRateLimit(req)
                DiscordApiResult(
                    success = code in 200..299,
                    statusCode = code,
                    data = if (code in 200..299) Unit else null,
                    errorMessage = if (code !in 200..299) "Ban HTTP $code" else null
                )
            } catch (e: Exception) {
                DiscordApiResult(false, 0, errorMessage = e.message)
            }
        }

    suspend fun registerSlashCommand(
        rawToken: String,
        applicationId: String,
        guildId: String?,
        name: String,
        description: String
    ): DiscordApiResult<String> = withContext(Dispatchers.IO) {
        val token = rawToken.trim().removePrefix("Bot ").trim()
        val endpoint = if (!guildId.isNullOrBlank()) {
            "$baseUrl/applications/$applicationId/guilds/$guildId/commands"
        } else {
            "$baseUrl/applications/$applicationId/commands"
        }
        val cleanName = name.lowercase(Locale.US).replace(Regex("[^a-z0-9_-]"), "").take(32)
        val body = JSONObject().apply {
            put("name", cleanName)
            put("description", description.take(100).ifBlank { "Ruka slash command" })
            put("type", 1)
            put(
                "options",
                JSONArray().put(
                    JSONObject().apply {
                        put("name", "input")
                        put("description", "Optional prompt or argument")
                        put("type", 3)
                        put("required", false)
                    }
                )
            )
        }.toString()

        try {
            val req = Request.Builder()
                .url(endpoint)
                .header("Authorization", "Bot $token")
                .post(body.toRequestBody(jsonMedia))
                .build()
            val (code, raw) = executeWithRateLimit(req)
            if (code !in 200..299) {
                return@withContext DiscordApiResult(
                    success = false,
                    statusCode = code,
                    errorMessage = parseDiscordError(raw, "Command sync HTTP $code")
                )
            }
            val id = runCatching { JSONObject(raw).optString("id", "synced") }.getOrDefault("synced")
            DiscordApiResult(success = true, statusCode = code, data = id, payloadJson = body)
        } catch (e: Exception) {
            DiscordApiResult(success = false, statusCode = 0, errorMessage = e.message)
        }
    }

    suspend fun respondToInteraction(
        interactionId: String,
        interactionToken: String,
        content: String
    ): DiscordApiResult<Unit> = withContext(Dispatchers.IO) {
        val body = JSONObject().apply {
            put("type", 4)
            put("data", JSONObject().put("content", content.take(1950)))
        }.toString()
        try {
            val req = Request.Builder()
                .url("$baseUrl/interactions/$interactionId/$interactionToken/callback")
                .post(body.toRequestBody(jsonMedia))
                .build()
            val (code, _) = executeWithRateLimit(req)
            DiscordApiResult(
                success = code in 200..299,
                statusCode = code,
                data = if (code in 200..299) Unit else null
            )
        } catch (e: Exception) {
            DiscordApiResult(false, 0, errorMessage = e.message)
        }
    }

    suspend fun respondDeferredInteraction(
        interactionId: String,
        interactionToken: String
    ): DiscordApiResult<Unit> = withContext(Dispatchers.IO) {
        val body = JSONObject().put("type", 5).toString()
        try {
            val req = Request.Builder()
                .url("$baseUrl/interactions/$interactionId/$interactionToken/callback")
                .post(body.toRequestBody(jsonMedia))
                .build()
            val (code, _) = executeWithRateLimit(req)
            DiscordApiResult(
                success = code in 200..299,
                statusCode = code,
                data = if (code in 200..299) Unit else null
            )
        } catch (e: Exception) {
            DiscordApiResult(false, 0, errorMessage = e.message)
        }
    }

    suspend fun editOriginalInteractionResponse(
        applicationId: String,
        interactionToken: String,
        content: String
    ): DiscordApiResult<Unit> = withContext(Dispatchers.IO) {
        val body = JSONObject().put("content", content.take(1950)).toString()
        try {
            val req = Request.Builder()
                .url("$baseUrl/webhooks/$applicationId/$interactionToken/messages/@original")
                .patch(body.toRequestBody(jsonMedia))
                .build()
            val (code, raw) = executeWithRateLimit(req)
            DiscordApiResult(
                success = code in 200..299,
                statusCode = code,
                data = if (code in 200..299) Unit else null,
                errorMessage = if (code !in 200..299) parseDiscordError(raw, "Followup HTTP $code") else null
            )
        } catch (e: Exception) {
            DiscordApiResult(false, 0, errorMessage = e.message)
        }
    }

    suspend fun editOriginalInteractionEmbed(
        applicationId: String,
        interactionToken: String,
        draft: DiscordEmbedDraft
    ): DiscordApiResult<Unit> = withContext(Dispatchers.IO) {
        val payload = buildPayloadJson(draft, includeWebhookOverrides = false).toString()
        try {
            val req = Request.Builder()
                .url("$baseUrl/webhooks/$applicationId/$interactionToken/messages/@original")
                .patch(payload.toRequestBody(jsonMedia))
                .build()
            val (code, raw) = executeWithRateLimit(req)
            DiscordApiResult(
                success = code in 200..299,
                statusCode = code,
                data = if (code in 200..299) Unit else null,
                errorMessage = if (code !in 200..299) parseDiscordError(raw, "Followup embed HTTP $code") else null
            )
        } catch (e: Exception) {
            DiscordApiResult(false, 0, errorMessage = e.message)
        }
    }

    suspend fun setChannelSendPermission(
        rawToken: String,
        channelId: String,
        roleOrGuildId: String,
        allowSend: Boolean
    ): DiscordApiResult<Unit> = withContext(Dispatchers.IO) {
        val token = rawToken.trim().removePrefix("Bot ").trim()
        val sendBit = "2048" // SEND_MESSAGES permission bit
        val body = JSONObject().apply {
            put("type", 0) // role overwrite
            if (allowSend) {
                put("allow", "0")
                put("deny", "0")
            } else {
                put("allow", "0")
                put("deny", sendBit)
            }
        }.toString()
        try {
            val req = Request.Builder()
                .url("$baseUrl/channels/$channelId/permissions/$roleOrGuildId")
                .header("Authorization", "Bot $token")
                .put(body.toRequestBody(jsonMedia))
                .build()
            val (code, raw) = executeWithRateLimit(req)
            DiscordApiResult(
                success = code in 200..299,
                statusCode = code,
                data = if (code in 200..299) Unit else null,
                errorMessage = if (code !in 200..299) parseDiscordError(raw, "Permission HTTP $code") else null
            )
        } catch (e: Exception) {
            DiscordApiResult(false, 0, errorMessage = e.message)
        }
    }

    suspend fun sendDirectMessage(
        rawToken: String,
        userId: String,
        content: String
    ): DiscordApiResult<String> = withContext(Dispatchers.IO) {
        val token = rawToken.trim().removePrefix("Bot ").trim()
        try {
            val dmReq = Request.Builder()
                .url("$baseUrl/users/@me/channels")
                .header("Authorization", "Bot $token")
                .post(JSONObject().put("recipient_id", userId).toString().toRequestBody(jsonMedia))
                .build()
            val (dmCode, dmRaw) = executeWithRateLimit(dmReq)
            if (dmCode !in 200..299) {
                return@withContext DiscordApiResult(false, dmCode, errorMessage = parseDiscordError(dmRaw, "Open DM HTTP $dmCode"))
            }
            val dmChannelId = JSONObject(dmRaw).optString("id", "")
            if (dmChannelId.isBlank()) {
                return@withContext DiscordApiResult(false, dmCode, errorMessage = "Missing DM channel ID")
            }
            sendBotTextReply(token, dmChannelId, content)
        } catch (e: Exception) {
            DiscordApiResult(false, 0, errorMessage = e.message)
        }
    }

    suspend fun deleteRole(
        rawToken: String,
        guildId: String,
        roleId: String
    ): DiscordApiResult<Unit> = withContext(Dispatchers.IO) {
        val token = rawToken.trim().removePrefix("Bot ").trim()
        try {
            val req = Request.Builder()
                .url("$baseUrl/guilds/$guildId/roles/$roleId")
                .header("Authorization", "Bot $token")
                .delete()
                .build()
            val (code, raw) = executeWithRateLimit(req)
            DiscordApiResult(
                success = code in 200..299,
                statusCode = code,
                data = if (code in 200..299) Unit else null,
                errorMessage = if (code !in 200..299) parseDiscordError(raw, "Delete role HTTP $code") else null
            )
        } catch (e: Exception) {
            DiscordApiResult(false, 0, errorMessage = e.message)
        }
    }

    suspend fun searchMembers(
        rawToken: String,
        guildId: String,
        query: String,
        limit: Int = 10
    ): DiscordApiResult<List<com.example.domain.model.DiscordMemberInfo>> = withContext(Dispatchers.IO) {
        val token = rawToken.trim().removePrefix("Bot ").trim()
        val encoded = java.net.URLEncoder.encode(query.trim(), "UTF-8")
        try {
            val req = Request.Builder()
                .url("$baseUrl/guilds/$guildId/members/search?query=$encoded&limit=${limit.coerceIn(1, 25)}")
                .header("Authorization", "Bot $token")
                .get()
                .build()
            val (code, raw) = executeWithRateLimit(req)
            if (code !in 200..299) {
                return@withContext DiscordApiResult(false, code, errorMessage = parseDiscordError(raw, "Member search HTTP $code"))
            }
            val arr = JSONArray(raw)
            val members = buildList {
                for (i in 0 until arr.length()) {
                    val m = arr.getJSONObject(i)
                    val u = m.optJSONObject("user") ?: continue
                    val rolesArr = m.optJSONArray("roles") ?: JSONArray()
                    val roleIds = buildList {
                        for (r in 0 until rolesArr.length()) add(rolesArr.optString(r))
                    }
                    val username = u.optString("username", "User")
                    val nick = m.optString("nick", "").ifBlank { u.optString("global_name", "").ifBlank { username } }
                    add(
                        com.example.domain.model.DiscordMemberInfo(
                            userId = u.getString("id"),
                            username = username,
                            displayName = nick,
                            roleIds = roleIds
                        )
                    )
                }
            }
            DiscordApiResult(true, code, data = members)
        } catch (e: Exception) {
            DiscordApiResult(false, 0, errorMessage = e.message)
        }
    }

    suspend fun assignRole(
        rawToken: String,
        guildId: String,
        userId: String,
        roleId: String
    ): DiscordApiResult<Unit> = withContext(Dispatchers.IO) {
        val token = rawToken.trim().removePrefix("Bot ").trim()
        try {
            val req = Request.Builder()
                .url("$baseUrl/guilds/$guildId/members/$userId/roles/$roleId")
                .header("Authorization", "Bot $token")
                .put("".toRequestBody(jsonMedia))
                .build()
            val (code, raw) = executeWithRateLimit(req)
            DiscordApiResult(
                success = code in 200..299,
                statusCode = code,
                data = if (code in 200..299) Unit else null,
                errorMessage = if (code !in 200..299) parseDiscordError(raw, "Assign role HTTP $code") else null
            )
        } catch (e: Exception) {
            DiscordApiResult(false, 0, errorMessage = e.message)
        }
    }

    suspend fun removeRole(
        rawToken: String,
        guildId: String,
        userId: String,
        roleId: String
    ): DiscordApiResult<Unit> = withContext(Dispatchers.IO) {
        val token = rawToken.trim().removePrefix("Bot ").trim()
        try {
            val req = Request.Builder()
                .url("$baseUrl/guilds/$guildId/members/$userId/roles/$roleId")
                .header("Authorization", "Bot $token")
                .delete()
                .build()
            val (code, raw) = executeWithRateLimit(req)
            DiscordApiResult(
                success = code in 200..299,
                statusCode = code,
                data = if (code in 200..299) Unit else null,
                errorMessage = if (code !in 200..299) parseDiscordError(raw, "Remove role HTTP $code") else null
            )
        } catch (e: Exception) {
            DiscordApiResult(false, 0, errorMessage = e.message)
        }
    }

    suspend fun fetchRecentMessages(
        rawToken: String,
        channelId: String,
        limit: Int = 25
    ): DiscordApiResult<List<com.example.domain.model.DiscordChannelMessage>> = withContext(Dispatchers.IO) {
        val token = rawToken.trim().removePrefix("Bot ").trim()
        try {
            val req = Request.Builder()
                .url("$baseUrl/channels/$channelId/messages?limit=${limit.coerceIn(1, 100)}")
                .header("Authorization", "Bot $token")
                .get()
                .build()
            val (code, raw) = executeWithRateLimit(req)
            if (code !in 200..299) {
                return@withContext DiscordApiResult(false, code, errorMessage = parseDiscordError(raw, "Fetch messages HTTP $code"))
            }
            val arr = JSONArray(raw)
            val msgs = buildList {
                for (i in 0 until arr.length()) {
                    val m = arr.getJSONObject(i)
                    val author = m.optJSONObject("author")
                    val embedsArr = m.optJSONArray("embeds")
                    val embedTitles = buildList {
                        if (embedsArr != null) {
                            for (eIdx in 0 until embedsArr.length()) {
                                val t = embedsArr.optJSONObject(eIdx)?.optString("title", "").orEmpty().trim()
                                if (t.isNotBlank()) add(t)
                            }
                        }
                    }
                    add(
                        com.example.domain.model.DiscordChannelMessage(
                            id = m.getString("id"),
                            authorName = author?.optString("username", "User") ?: "User",
                            isBot = author?.optBoolean("bot", false) ?: false,
                            content = m.optString("content", ""),
                            timestamp = m.optString("timestamp", ""),
                            authorId = author?.optString("id", "") ?: "",
                            referenceMessageId = m.optJSONObject("message_reference")?.optString("message_id", "") ?: "",
                            editedTimestamp = m.optString("edited_timestamp", ""),
                            embedTitles = embedTitles
                        )
                    )
                }
            }
            DiscordApiResult(true, code, data = msgs)
        } catch (e: Exception) {
            DiscordApiResult(false, 0, errorMessage = e.message, uncertainTimeout = isTimeoutException(e))
        }
    }

    suspend fun bulkDeleteMessages(
        rawToken: String,
        channelId: String,
        messageIds: List<String>
    ): DiscordApiResult<Int> = withContext(Dispatchers.IO) {
        if (messageIds.isEmpty()) return@withContext DiscordApiResult(true, 200, data = 0)
        if (messageIds.size == 1) {
            val single = deleteMessage(rawToken, channelId, messageIds.first())
            return@withContext DiscordApiResult(single.success, single.statusCode, data = if (single.success) 1 else 0, errorMessage = single.errorMessage)
        }
        val token = rawToken.trim().removePrefix("Bot ").trim()
        val chunk = messageIds.take(100)
        val body = JSONObject().put("messages", JSONArray(chunk)).toString()
        try {
            val req = Request.Builder()
                .url("$baseUrl/channels/$channelId/messages/bulk-delete")
                .header("Authorization", "Bot $token")
                .post(body.toRequestBody(jsonMedia))
                .build()
            val (code, raw) = executeWithRateLimit(req)
            DiscordApiResult(
                success = code in 200..299,
                statusCode = code,
                data = if (code in 200..299) chunk.size else 0,
                errorMessage = if (code !in 200..299) parseDiscordError(raw, "Bulk delete HTTP $code") else null
            )
        } catch (e: Exception) {
            DiscordApiResult(false, 0, errorMessage = e.message)
        }
    }

    suspend fun pinMessage(rawToken: String, channelId: String, messageId: String): DiscordApiResult<Unit> =
        withContext(Dispatchers.IO) {
            val token = rawToken.trim().removePrefix("Bot ").trim()
            try {
                val req = Request.Builder()
                    .url("$baseUrl/channels/$channelId/messages/pins/$messageId")
                    .header("Authorization", "Bot $token")
                    .put("".toRequestBody(jsonMedia))
                    .build()
                val (code, raw) = executeWithRateLimit(req)
                DiscordApiResult(
                    success = code in 200..299,
                    statusCode = code,
                    data = if (code in 200..299) Unit else null,
                    errorMessage = if (code !in 200..299) parseDiscordError(raw, "Pin HTTP $code") else null
                )
            } catch (e: Exception) {
                DiscordApiResult(false, 0, errorMessage = e.message)
            }
        }

    suspend fun addReaction(
        rawToken: String,
        channelId: String,
        messageId: String,
        emoji: String
    ): DiscordApiResult<Unit> = withContext(Dispatchers.IO) {
        val token = rawToken.trim().removePrefix("Bot ").trim()
        val encoded = java.net.URLEncoder.encode(emoji.trim(), "UTF-8")
        try {
            val req = Request.Builder()
                .url("$baseUrl/channels/$channelId/messages/$messageId/reactions/$encoded/@me")
                .header("Authorization", "Bot $token")
                .put("".toRequestBody(jsonMedia))
                .build()
            val (code, raw) = executeWithRateLimit(req)
            DiscordApiResult(
                success = code in 200..299,
                statusCode = code,
                data = if (code in 200..299) Unit else null,
                errorMessage = if (code !in 200..299) parseDiscordError(raw, "React HTTP $code") else null
            )
        } catch (e: Exception) {
            DiscordApiResult(false, 0, errorMessage = e.message)
        }
    }

    suspend fun createThread(
        rawToken: String,
        channelId: String,
        name: String,
        messageId: String? = null
    ): DiscordApiResult<DiscordChannelInfo> = withContext(Dispatchers.IO) {
        val token = rawToken.trim().removePrefix("Bot ").trim()
        val endpoint = if (!messageId.isNullOrBlank()) {
            "$baseUrl/channels/$channelId/messages/$messageId/threads"
        } else {
            "$baseUrl/channels/$channelId/threads"
        }
        val body = JSONObject().apply {
            put("name", name.take(100).ifBlank { "Discussion" })
            put("auto_archive_duration", 1440)
            if (messageId.isNullOrBlank()) put("type", 11)
        }.toString()
        try {
            val req = Request.Builder()
                .url(endpoint)
                .header("Authorization", "Bot $token")
                .post(body.toRequestBody(jsonMedia))
                .build()
            val (code, raw) = executeWithRateLimit(req)
            if (code !in 200..299) {
                return@withContext DiscordApiResult(false, code, errorMessage = parseDiscordError(raw, "Thread HTTP $code"))
            }
            val t = JSONObject(raw)
            DiscordApiResult(
                true,
                code,
                data = DiscordChannelInfo(id = t.getString("id"), name = t.optString("name", name), type = 11)
            )
        } catch (e: Exception) {
            DiscordApiResult(false, 0, errorMessage = e.message)
        }
    }

    suspend fun createChannelInvite(
        rawToken: String,
        channelId: String,
        maxAgeSeconds: Int = 86400,
        maxUses: Int = 0
    ): DiscordApiResult<String> = withContext(Dispatchers.IO) {
        val token = rawToken.trim().removePrefix("Bot ").trim()
        val body = JSONObject().apply {
            put("max_age", maxAgeSeconds.coerceIn(0, 604800))
            put("max_uses", maxUses.coerceIn(0, 100))
            put("unique", true)
        }.toString()
        try {
            val req = Request.Builder()
                .url("$baseUrl/channels/$channelId/invites")
                .header("Authorization", "Bot $token")
                .post(body.toRequestBody(jsonMedia))
                .build()
            val (code, raw) = executeWithRateLimit(req)
            if (code !in 200..299) {
                return@withContext DiscordApiResult(false, code, errorMessage = parseDiscordError(raw, "Invite HTTP $code"))
            }
            val codeStr = JSONObject(raw).optString("code", "")
            DiscordApiResult(true, code, data = "https://discord.gg/$codeStr")
        } catch (e: Exception) {
            DiscordApiResult(false, 0, errorMessage = e.message)
        }
    }

    suspend fun fetchChannelWebhooks(
        rawToken: String,
        channelId: String
    ): DiscordApiResult<List<DiscordWebhookInfo>> = withContext(Dispatchers.IO) {
        val token = rawToken.trim().removePrefix("Bot ").trim()
        try {
            val req = Request.Builder()
                .url("$baseUrl/channels/$channelId/webhooks")
                .header("Authorization", "Bot $token")
                .get()
                .build()
            val (code, raw) = executeWithRateLimit(req)
            if (code !in 200..299) {
                return@withContext DiscordApiResult(false, code, errorMessage = parseDiscordError(raw, "Webhooks HTTP $code"))
            }
            val arr = JSONArray(raw)
            val hooks = buildList {
                for (i in 0 until arr.length()) {
                    val w = arr.optJSONObject(i) ?: continue
                    val id = w.optString("id", "")
                    val hookToken = w.optString("token", "")
                    if (id.isBlank() || hookToken.isBlank()) continue
                    add(
                        DiscordWebhookInfo(
                            id = id,
                            name = w.optString("name", "Webhook").ifBlank { "Webhook" },
                            channelId = w.optString("channel_id", channelId),
                            url = "https://discord.com/api/webhooks/$id/$hookToken"
                        )
                    )
                }
            }
            DiscordApiResult(true, code, data = hooks)
        } catch (e: Exception) {
            DiscordApiResult(false, 0, errorMessage = e.message)
        }
    }

    suspend fun createChannelWebhook(
        rawToken: String,
        channelId: String,
        name: String = "Ruka Studio"
    ): DiscordApiResult<DiscordWebhookInfo> = withContext(Dispatchers.IO) {
        val token = rawToken.trim().removePrefix("Bot ").trim()
        val body = JSONObject().put("name", name.take(80).ifBlank { "Ruka Studio" }).toString()
        try {
            val req = Request.Builder()
                .url("$baseUrl/channels/$channelId/webhooks")
                .header("Authorization", "Bot $token")
                .post(body.toRequestBody(jsonMedia))
                .build()
            val (code, raw) = executeWithRateLimit(req)
            if (code !in 200..299) {
                return@withContext DiscordApiResult(false, code, errorMessage = parseDiscordError(raw, "Create webhook HTTP $code"))
            }
            val w = JSONObject(raw)
            val id = w.getString("id")
            val hookToken = w.optString("token", "")
            if (hookToken.isBlank()) {
                return@withContext DiscordApiResult(false, code, errorMessage = "Discord returned webhook without token")
            }
            DiscordApiResult(
                true,
                code,
                data = DiscordWebhookInfo(
                    id = id,
                    name = w.optString("name", name),
                    channelId = w.optString("channel_id", channelId),
                    url = "https://discord.com/api/webhooks/$id/$hookToken"
                )
            )
        } catch (e: Exception) {
            if (isTimeoutException(e)) {
                delay(350)
                val existing = fetchChannelWebhooks(token, channelId).data.orEmpty()
                val matched = RestTimeoutReconciler.matchCreatedWebhook(
                    webhooks = existing.map { ReconcileWebhookCandidate(it.id, it.name, it.channelId, it.url) },
                    expectedName = name,
                    expectedChannelId = channelId
                )
                val recovered = matched?.let { m -> existing.firstOrNull { it.id == m.id } }
                if (recovered != null) {
                    return@withContext DiscordApiResult(
                        success = true,
                        statusCode = 200,
                        data = recovered,
                        reconciledAfterTimeout = true
                    )
                }
                return@withContext DiscordApiResult(
                    success = false,
                    statusCode = 0,
                    errorMessage = "Timed out; could not verify whether webhook '$name' was created.",
                    uncertainTimeout = true
                )
            }
            DiscordApiResult(false, 0, errorMessage = e.message)
        }
    }

    suspend fun fetchGuildBans(
        rawToken: String,
        guildId: String,
        limit: Int = 50
    ): DiscordApiResult<List<DiscordBanInfo>> = withContext(Dispatchers.IO) {
        val token = rawToken.trim().removePrefix("Bot ").trim()
        try {
            val req = Request.Builder()
                .url("$baseUrl/guilds/$guildId/bans?limit=${limit.coerceIn(1, 100)}")
                .header("Authorization", "Bot $token")
                .get()
                .build()
            val (code, raw) = executeWithRateLimit(req)
            if (code !in 200..299) {
                return@withContext DiscordApiResult(false, code, errorMessage = parseDiscordError(raw, "Fetch bans HTTP $code"))
            }
            val arr = JSONArray(raw)
            val bans = buildList {
                for (i in 0 until arr.length()) {
                    val b = arr.optJSONObject(i) ?: continue
                    val u = b.optJSONObject("user") ?: continue
                    add(
                        DiscordBanInfo(
                            userId = u.optString("id", ""),
                            username = u.optString("username", "User"),
                            reason = b.optString("reason", "")
                        )
                    )
                }
            }.filter { it.userId.isNotBlank() }
            DiscordApiResult(true, code, data = bans)
        } catch (e: Exception) {
            DiscordApiResult(false, 0, errorMessage = e.message)
        }
    }

    suspend fun unbanMember(
        rawToken: String,
        guildId: String,
        userId: String,
        reason: String = "Unbanned by Ruka"
    ): DiscordApiResult<Unit> = withContext(Dispatchers.IO) {
        val token = rawToken.trim().removePrefix("Bot ").trim()
        try {
            val req = Request.Builder()
                .url("$baseUrl/guilds/$guildId/bans/$userId")
                .header("Authorization", "Bot $token")
                .header("X-Audit-Log-Reason", reason.take(200))
                .delete()
                .build()
            val (code, raw) = executeWithRateLimit(req)
            DiscordApiResult(
                success = code in 200..299,
                statusCode = code,
                data = if (code in 200..299) Unit else null,
                errorMessage = if (code !in 200..299) parseDiscordError(raw, "Unban HTTP $code") else null
            )
        } catch (e: Exception) {
            DiscordApiResult(false, 0, errorMessage = e.message)
        }
    }

    suspend fun setMemberNickname(
        rawToken: String,
        guildId: String,
        userId: String,
        nickname: String
    ): DiscordApiResult<Unit> = withContext(Dispatchers.IO) {
        val token = rawToken.trim().removePrefix("Bot ").trim()
        val body = JSONObject().apply {
            if (nickname.isBlank()) put("nick", JSONObject.NULL) else put("nick", nickname.take(32))
        }.toString()
        try {
            val req = Request.Builder()
                .url("$baseUrl/guilds/$guildId/members/$userId")
                .header("Authorization", "Bot $token")
                .patch(body.toRequestBody(jsonMedia))
                .build()
            val (code, raw) = executeWithRateLimit(req)
            DiscordApiResult(
                success = code in 200..299,
                statusCode = code,
                data = if (code in 200..299) Unit else null,
                errorMessage = if (code !in 200..299) parseDiscordError(raw, "Nickname HTTP $code") else null
            )
        } catch (e: Exception) {
            DiscordApiResult(false, 0, errorMessage = e.message)
        }
    }

    suspend fun setChannelViewPermission(
        rawToken: String,
        channelId: String,
        roleOrGuildId: String,
        hideFromTarget: Boolean
    ): DiscordApiResult<Unit> = setChannelPermissionOverwrite(
        rawToken = rawToken,
        channelId = channelId,
        targetId = roleOrGuildId,
        targetType = 0,
        allowBits = if (hideFromTarget) "0" else PermissionAuditPolicy.PERM_VIEW_CHANNEL.toString(),
        denyBits = if (hideFromTarget) PermissionAuditPolicy.PERM_VIEW_CHANNEL.toString() else "0"
    )

    suspend fun setChannelPermissionOverwrite(
        rawToken: String,
        channelId: String,
        targetId: String,
        targetType: Int = 0,
        allowBits: String = "0",
        denyBits: String = "0"
    ): DiscordApiResult<Unit> = withContext(Dispatchers.IO) {
        val token = rawToken.trim().removePrefix("Bot ").trim()
        val body = JSONObject().apply {
            put("type", targetType.coerceIn(0, 1))
            put("allow", allowBits.ifBlank { "0" })
            put("deny", denyBits.ifBlank { "0" })
        }.toString()
        try {
            val req = Request.Builder()
                .url("$baseUrl/channels/$channelId/permissions/$targetId")
                .header("Authorization", "Bot $token")
                .put(body.toRequestBody(jsonMedia))
                .build()
            val (code, raw) = executeWithRateLimit(req)
            DiscordApiResult(
                success = code in 200..299,
                statusCode = code,
                data = if (code in 200..299) Unit else null,
                errorMessage = if (code !in 200..299) parseDiscordError(raw, "Channel overwrite HTTP $code") else null
            )
        } catch (e: Exception) {
            DiscordApiResult(false, 0, errorMessage = e.message, uncertainTimeout = isTimeoutException(e))
        }
    }

    suspend fun fetchAuditLog(
        rawToken: String,
        guildId: String,
        limit: Int = 15
    ): DiscordApiResult<List<DiscordAuditLogEntry>> = withContext(Dispatchers.IO) {
        val token = rawToken.trim().removePrefix("Bot ").trim()
        try {
            val req = Request.Builder()
                .url("$baseUrl/guilds/$guildId/audit-logs?limit=${limit.coerceIn(1, 50)}")
                .header("Authorization", "Bot $token")
                .get()
                .build()
            val (code, raw) = executeWithRateLimit(req)
            if (code !in 200..299) {
                return@withContext DiscordApiResult(false, code, errorMessage = parseDiscordError(raw, "Audit log HTTP $code"))
            }
            val arr = JSONObject(raw).optJSONArray("audit_log_entries") ?: JSONArray()
            val entries = buildList {
                for (i in 0 until arr.length()) {
                    val e = arr.optJSONObject(i) ?: continue
                    val id = e.optString("id", "")
                    if (id.isBlank()) continue
                    val actionType = e.optInt("action_type", 0)
                    val idMs = id.toLongOrNull()?.let { ((it ushr 22) + 1420070400000L) } ?: 0L
                    add(
                        DiscordAuditLogEntry(
                            id = id,
                            actionType = actionType,
                            actionLabel = auditActionLabel(actionType),
                            targetId = e.optString("target_id", ""),
                            userId = e.optString("user_id", ""),
                            reason = e.optString("reason", ""),
                            timestampMs = idMs
                        )
                    )
                }
            }
            DiscordApiResult(true, code, data = entries)
        } catch (e: Exception) {
            DiscordApiResult(false, 0, errorMessage = e.message)
        }
    }

    suspend fun fetchScheduledEvents(
        rawToken: String,
        guildId: String
    ): DiscordApiResult<List<DiscordScheduledEventInfo>> = withContext(Dispatchers.IO) {
        val token = rawToken.trim().removePrefix("Bot ").trim()
        try {
            val req = Request.Builder()
                .url("$baseUrl/guilds/$guildId/scheduled-events?with_user_count=true")
                .header("Authorization", "Bot $token")
                .get()
                .build()
            val (code, raw) = executeWithRateLimit(req)
            if (code !in 200..299) {
                return@withContext DiscordApiResult(false, code, errorMessage = parseDiscordError(raw, "Events HTTP $code"))
            }
            val arr = JSONArray(raw)
            val events = buildList {
                for (i in 0 until arr.length()) {
                    val ev = arr.optJSONObject(i) ?: continue
                    add(parseScheduledEvent(ev))
                }
            }
            DiscordApiResult(true, code, data = events)
        } catch (e: Exception) {
            DiscordApiResult(false, 0, errorMessage = e.message)
        }
    }

    suspend fun createScheduledEvent(
        rawToken: String,
        guildId: String,
        name: String,
        scheduledStartTimeIso: String,
        scheduledEndTimeIso: String? = null,
        description: String = "",
        entityType: Int = 3,
        channelId: String? = null,
        location: String = "Discord Community"
    ): DiscordApiResult<DiscordScheduledEventInfo> = withContext(Dispatchers.IO) {
        val token = rawToken.trim().removePrefix("Bot ").trim()
        val resolvedEntityType = if (!channelId.isNullOrBlank() && entityType in listOf(1, 2)) entityType else 3
        val body = JSONObject().apply {
            put("name", name.take(100).ifBlank { "Community Event" })
            put("privacy_level", 2) // GUILD_ONLY
            put("scheduled_start_time", scheduledStartTimeIso)
            put("entity_type", resolvedEntityType)
            if (description.isNotBlank()) put("description", description.take(1000))
            if (resolvedEntityType == 3) {
                val endIso = scheduledEndTimeIso?.takeIf { it.isNotBlank() }
                    ?: offsetIsoHours(scheduledStartTimeIso, 2)
                put("scheduled_end_time", endIso)
                put("entity_metadata", JSONObject().put("location", location.take(100).ifBlank { "Discord" }))
            } else if (!channelId.isNullOrBlank()) {
                put("channel_id", channelId)
                if (!scheduledEndTimeIso.isNullOrBlank()) put("scheduled_end_time", scheduledEndTimeIso)
            }
        }.toString()
        try {
            val req = Request.Builder()
                .url("$baseUrl/guilds/$guildId/scheduled-events")
                .header("Authorization", "Bot $token")
                .post(body.toRequestBody(jsonMedia))
                .build()
            val (code, raw) = executeWithRateLimit(req)
            if (code !in 200..299) {
                return@withContext DiscordApiResult(false, code, errorMessage = parseDiscordError(raw, "Create event HTTP $code"))
            }
            DiscordApiResult(true, code, data = parseScheduledEvent(JSONObject(raw)))
        } catch (e: Exception) {
            DiscordApiResult(false, 0, errorMessage = e.message, uncertainTimeout = isTimeoutException(e))
        }
    }

    suspend fun cancelScheduledEvent(
        rawToken: String,
        guildId: String,
        eventId: String
    ): DiscordApiResult<Unit> = withContext(Dispatchers.IO) {
        val token = rawToken.trim().removePrefix("Bot ").trim()
        try {
            val req = Request.Builder()
                .url("$baseUrl/guilds/$guildId/scheduled-events/$eventId")
                .header("Authorization", "Bot $token")
                .delete()
                .build()
            val (code, raw) = executeWithRateLimit(req)
            DiscordApiResult(
                success = code in 200..299,
                statusCode = code,
                data = if (code in 200..299) Unit else null,
                errorMessage = if (code !in 200..299) parseDiscordError(raw, "Cancel event HTTP $code") else null
            )
        } catch (e: Exception) {
            DiscordApiResult(false, 0, errorMessage = e.message)
        }
    }

    suspend fun fetchAutoModRules(
        rawToken: String,
        guildId: String
    ): DiscordApiResult<List<DiscordAutoModerationRuleInfo>> = withContext(Dispatchers.IO) {
        val token = rawToken.trim().removePrefix("Bot ").trim()
        try {
            val req = Request.Builder()
                .url("$baseUrl/guilds/$guildId/auto-moderation/rules")
                .header("Authorization", "Bot $token")
                .get()
                .build()
            val (code, raw) = executeWithRateLimit(req)
            if (code !in 200..299) {
                return@withContext DiscordApiResult(false, code, errorMessage = parseDiscordError(raw, "AutoMod HTTP $code"))
            }
            val arr = JSONArray(raw)
            val rules = buildList {
                for (i in 0 until arr.length()) {
                    val r = arr.optJSONObject(i) ?: continue
                    val triggerMeta = r.optJSONObject("trigger_metadata")
                    val kwCount = triggerMeta?.optJSONArray("keyword_filter")?.length() ?: 0
                    add(
                        DiscordAutoModerationRuleInfo(
                            id = r.optString("id", ""),
                            name = r.optString("name", "Rule"),
                            triggerType = r.optInt("trigger_type", 1),
                            enabled = r.optBoolean("enabled", true),
                            keywordCount = kwCount
                        )
                    )
                }
            }
            DiscordApiResult(true, code, data = rules)
        } catch (e: Exception) {
            DiscordApiResult(false, 0, errorMessage = e.message)
        }
    }

    fun buildBotInviteUrl(applicationId: String, administrator: Boolean = true): String {
        val perms = if (administrator) "8" else "268437504"
        return "https://discord.com/oauth2/authorize?client_id=$applicationId&permissions=$perms&scope=bot%20applications.commands"
    }

    private fun parseChannelInfo(c: JSONObject, fallbackType: Int = 0): DiscordChannelInfo {
        val overwritesArr = c.optJSONArray("permission_overwrites")
        val overwrites = buildList {
            if (overwritesArr != null) {
                for (j in 0 until overwritesArr.length()) {
                    val ow = overwritesArr.optJSONObject(j) ?: continue
                    val owId = ow.optString("id", "")
                    if (owId.isBlank()) continue
                    add(
                        DiscordPermissionOverwrite(
                            id = owId,
                            type = ow.optInt("type", 0),
                            allow = ow.optString("allow", "0"),
                            deny = ow.optString("deny", "0")
                        )
                    )
                }
            }
        }
        return DiscordChannelInfo(
            id = c.getString("id"),
            name = c.getString("name"),
            type = c.optInt("type", fallbackType),
            parentId = if (c.isNull("parent_id")) null else c.optString("parent_id", "").ifBlank { null },
            position = c.optInt("position", 0),
            topic = if (c.isNull("topic")) null else c.optString("topic", "").ifBlank { null },
            permissionOverwrites = overwrites,
            nsfw = c.optBoolean("nsfw", false),
            slowmodeSeconds = c.optInt("rate_limit_per_user", 0)
        )
    }

    private fun parseScheduledEvent(ev: JSONObject): DiscordScheduledEventInfo {
        val meta = ev.optJSONObject("entity_metadata")
        return DiscordScheduledEventInfo(
            id = ev.optString("id", ""),
            name = ev.optString("name", "Scheduled Event"),
            description = ev.optString("description", ""),
            scheduledStartTime = ev.optString("scheduled_start_time", ""),
            scheduledEndTime = ev.optString("scheduled_end_time", ""),
            status = ev.optInt("status", 1),
            entityType = ev.optInt("entity_type", 3),
            channelId = if (ev.isNull("channel_id")) "" else ev.optString("channel_id", ""),
            location = meta?.optString("location", "").orEmpty(),
            userCount = ev.optInt("user_count", 0)
        )
    }

    private fun offsetIsoHours(startIso: String, hours: Int): String {
        val baseMs = parseDiscordTimestampMs(startIso) ?: System.currentTimeMillis()
        val sdf = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        return sdf.format(Date(baseMs + hours * 3_600_000L))
    }

    private fun auditActionLabel(code: Int): String = when (code) {
        1 -> "Server Updated"
        10 -> "Channel Created"
        11 -> "Channel Updated"
        12 -> "Channel Deleted"
        13, 14, 15 -> "Channel Overwrite Changed"
        20 -> "Member Kicked"
        21 -> "Members Pruned"
        22 -> "Member Banned"
        23 -> "Member Unbanned"
        24 -> "Member Updated"
        25 -> "Member Roles Updated"
        30 -> "Role Created"
        31 -> "Role Updated"
        32 -> "Role Deleted"
        40 -> "Invite Created"
        50 -> "Webhook Created"
        72 -> "Message Deleted"
        73 -> "Messages Bulk Deleted"
        100 -> "Scheduled Event Created"
        101 -> "Scheduled Event Updated"
        102 -> "Scheduled Event Cancelled"
        140 -> "AutoMod Rule Created"
        else -> "Action #$code"
    }

    private fun isTimeoutException(t: Throwable): Boolean {
        return t is SocketTimeoutException ||
            t is InterruptedIOException ||
            RestTimeoutReconciler.isTimeoutError(t::class.java.simpleName, t.message)
    }

    private fun parseDiscordTimestampMs(raw: String): Long? {
        if (raw.isBlank()) return null
        val normalized = raw.trim().replace(Regex("([+-]\\d{2}):(\\d{2})$"), "$1$2")
        val patterns = listOf(
            "yyyy-MM-dd'T'HH:mm:ss.SSSSSSZ",
            "yyyy-MM-dd'T'HH:mm:ss.SSSZ",
            "yyyy-MM-dd'T'HH:mm:ssZ",
            "yyyy-MM-dd'T'HH:mm:ss.SSSSSS'Z'",
            "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
            "yyyy-MM-dd'T'HH:mm:ss'Z'"
        )
        for (pattern in patterns) {
            val parsed = runCatching {
                SimpleDateFormat(pattern, Locale.US).apply {
                    timeZone = TimeZone.getTimeZone("UTC")
                }.parse(normalized)?.time
            }.getOrNull()
            if (parsed != null) return parsed
        }
        return null
    }

    private fun parseDiscordError(raw: String, fallback: String): String {
        return runCatching {
            val obj = JSONObject(raw)
            obj.optString("message", fallback)
        }.getOrDefault(fallback)
    }
}
