package com.example.core.security

import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

data class DriveFileSummary(
    val id: String,
    val name: String,
    val mimeType: String,
    val modifiedTime: String,
    val webViewLink: String
)

data class CalendarEventSummary(
    val id: String,
    val summary: String,
    val startTime: String,
    val endTime: String,
    val htmlLink: String
)

data class GmailMessageSummary(
    val id: String,
    val subject: String,
    val from: String,
    val snippet: String,
    val date: String
)

data class GoogleDocSummary(
    val id: String,
    val title: String,
    val revisionId: String = "",
    val webUrl: String = "",
    val previewText: String = ""
)

data class DriveProjectSyncReport(
    val rootFolderId: String,
    val projectFolderId: String,
    val projectFolderName: String,
    val uploadedCount: Int,
    val updatedCount: Int,
    val skippedUnchangedCount: Int
)

object GoogleWorkspaceClient {

    fun isApiActivationOrVerification403(errorMessage: String?): Boolean {
        if (errorMessage.isNullOrBlank()) return false
        val lower = errorMessage.lowercase()
        return "403" in lower ||
            "accessnotconfigured" in lower ||
            "has not been used in project" in lower ||
            "api is not enabled" in lower ||
            "access_denied" in lower ||
            "insufficient" in lower ||
            "unverified" in lower ||
            "verification" in lower
    }

    private suspend inline fun <T> executeWithAuthRetry(
        initialToken: String,
        httpClient: OkHttpClient,
        noinline onUnauthorizedRefresh: (suspend (staleToken: String) -> String?)? = null,
        crossinline buildRequest: (token: String) -> Request,
        crossinline handleResponse: (code: Int, body: String) -> T
    ): T {
        var activeToken = initialToken
        httpClient.newCall(buildRequest(activeToken)).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (resp.code == 401 && onUnauthorizedRefresh != null) {
                val refreshed = onUnauthorizedRefresh(activeToken)
                if (!refreshed.isNullOrBlank()) {
                    activeToken = refreshed
                    httpClient.newCall(buildRequest(activeToken)).execute().use { retryResp ->
                        val retryRaw = retryResp.body?.string().orEmpty()
                        return handleResponse(retryResp.code, retryRaw)
                    }
                }
            }
            return handleResponse(resp.code, raw)
        }
    }

    suspend fun probeDriveService(
        accessToken: String,
        httpClient: OkHttpClient,
        onUnauthorizedRefresh: (suspend (String) -> String?)? = null
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            executeWithAuthRetry(
                initialToken = accessToken,
                httpClient = httpClient,
                onUnauthorizedRefresh = onUnauthorizedRefresh,
                buildRequest = { token ->
                    Request.Builder()
                        .url("https://www.googleapis.com/drive/v3/files?pageSize=1&fields=files(id)")
                        .header("Authorization", "Bearer $token")
                        .build()
                },
                handleResponse = { code, raw ->
                    if (code !in 200..299) {
                        throw IllegalStateException("Drive API HTTP $code: ${extractGoogleError(raw)}")
                    }
                }
            )
        }
    }

    suspend fun probeDocsService(
        accessToken: String,
        httpClient: OkHttpClient,
        onUnauthorizedRefresh: (suspend (String) -> String?)? = null
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val q = URLEncoder.encode("mimeType='application/vnd.google-apps.document' and trashed=false", "UTF-8")
            executeWithAuthRetry(
                initialToken = accessToken,
                httpClient = httpClient,
                onUnauthorizedRefresh = onUnauthorizedRefresh,
                buildRequest = { token ->
                    Request.Builder()
                        .url("https://www.googleapis.com/drive/v3/files?pageSize=1&q=$q&fields=files(id,name)")
                        .header("Authorization", "Bearer $token")
                        .build()
                },
                handleResponse = { code, raw ->
                    if (code !in 200..299) {
                        throw IllegalStateException("Docs API HTTP $code: ${extractGoogleError(raw)}")
                    }
                }
            )
        }
    }

    suspend fun createGoogleDoc(
        accessToken: String,
        httpClient: OkHttpClient,
        title: String,
        initialBody: String = ""
    ): Result<GoogleDocSummary> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanTitle = title.trim().ifBlank { "AIO Document" }
            val createJson = JSONObject().put("title", cleanTitle).toString()
            val createReq = Request.Builder()
                .url("https://docs.googleapis.com/v1/documents")
                .header("Authorization", "Bearer $accessToken")
                .post(createJson.toRequestBody("application/json; charset=UTF-8".toMediaType()))
                .build()
            val (docId, revisionId, resolvedTitle) = httpClient.newCall(createReq).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    throw IllegalStateException("Docs create HTTP ${resp.code}: ${extractGoogleError(raw)}")
                }
                val obj = JSONObject(raw)
                Triple(
                    obj.optString("documentId"),
                    obj.optString("revisionId", ""),
                    obj.optString("title", cleanTitle)
                )
            }
            require(docId.isNotBlank()) { "Google Docs returned empty documentId." }

            if (initialBody.isNotBlank()) {
                val batchBody = JSONObject().put(
                    "requests",
                    JSONArray().put(
                        JSONObject().put(
                            "insertText",
                            JSONObject().apply {
                                put("location", JSONObject().put("index", 1))
                                put("text", initialBody)
                            }
                        )
                    )
                ).toString()
                val updateReq = Request.Builder()
                    .url("https://docs.googleapis.com/v1/documents/${URLEncoder.encode(docId, "UTF-8")}:batchUpdate")
                    .header("Authorization", "Bearer $accessToken")
                    .post(batchBody.toRequestBody("application/json; charset=UTF-8".toMediaType()))
                    .build()
                httpClient.newCall(updateReq).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        val raw = resp.body?.string().orEmpty()
                        throw IllegalStateException("Docs insertText HTTP ${resp.code}: ${extractGoogleError(raw)}")
                    }
                }
            }

            GoogleDocSummary(
                id = docId,
                title = resolvedTitle,
                revisionId = revisionId,
                webUrl = "https://docs.google.com/document/d/$docId/edit",
                previewText = initialBody.take(600)
            )
        }
    }

    suspend fun readGoogleDoc(
        accessToken: String,
        httpClient: OkHttpClient,
        documentId: String,
        maxChars: Int = 5000
    ): Result<GoogleDocSummary> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanId = documentId.trim()
                .removePrefix("https://docs.google.com/document/d/")
                .substringBefore('/')
                .substringBefore('?')
            require(cleanId.isNotBlank()) { "Google Doc ID cannot be blank" }
            val req = Request.Builder()
                .url("https://docs.googleapis.com/v1/documents/${URLEncoder.encode(cleanId, "UTF-8")}")
                .header("Authorization", "Bearer $accessToken")
                .build()
            httpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val exportRes = readDriveFilePreview(accessToken, httpClient, cleanId, maxChars).getOrNull()
                    if (exportRes != null) {
                        return@runCatching GoogleDocSummary(
                            id = cleanId,
                            title = exportRes.lineSequence().firstOrNull()?.removePrefix("File: ").orEmpty().ifBlank { cleanId },
                            webUrl = "https://docs.google.com/document/d/$cleanId/edit",
                            previewText = exportRes.take(maxChars)
                        )
                    }
                    throw IllegalStateException("Docs read HTTP ${resp.code}: ${extractGoogleError(raw)}")
                }
                val obj = JSONObject(raw)
                val title = obj.optString("title", "Untitled Doc")
                val revision = obj.optString("revisionId", "")
                val contentArr = obj.optJSONObject("body")?.optJSONArray("content") ?: JSONArray()
                val textBuilder = StringBuilder()
                for (i in 0 until contentArr.length()) {
                    if (textBuilder.length >= maxChars) break
                    val elem = contentArr.optJSONObject(i) ?: continue
                    val pElements = elem.optJSONObject("paragraph")?.optJSONArray("elements") ?: continue
                    for (j in 0 until pElements.length()) {
                        val txt = pElements.optJSONObject(j)
                            ?.optJSONObject("textRun")
                            ?.optString("content")
                            .orEmpty()
                        if (txt.isNotEmpty()) {
                            textBuilder.append(txt)
                            if (textBuilder.length >= maxChars) break
                        }
                    }
                }
                GoogleDocSummary(
                    id = cleanId,
                    title = title,
                    revisionId = revision,
                    webUrl = "https://docs.google.com/document/d/$cleanId/edit",
                    previewText = textBuilder.toString().take(maxChars)
                )
            }
        }
    }

    suspend fun probeCalendarService(
        accessToken: String,
        httpClient: OkHttpClient,
        onUnauthorizedRefresh: (suspend (String) -> String?)? = null
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            executeWithAuthRetry(
                initialToken = accessToken,
                httpClient = httpClient,
                onUnauthorizedRefresh = onUnauthorizedRefresh,
                buildRequest = { token ->
                    Request.Builder()
                        .url("https://www.googleapis.com/calendar/v3/calendars/primary/events?maxResults=1")
                        .header("Authorization", "Bearer $token")
                        .build()
                },
                handleResponse = { code, raw ->
                    if (code !in 200..299) {
                        throw IllegalStateException("Calendar API HTTP $code: ${extractGoogleError(raw)}")
                    }
                }
            )
        }
    }

    suspend fun probeGmailService(
        accessToken: String,
        httpClient: OkHttpClient,
        onUnauthorizedRefresh: (suspend (String) -> String?)? = null
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            executeWithAuthRetry(
                initialToken = accessToken,
                httpClient = httpClient,
                onUnauthorizedRefresh = onUnauthorizedRefresh,
                buildRequest = { token ->
                    Request.Builder()
                        .url("https://gmail.googleapis.com/gmail/v1/users/me/messages?maxResults=1")
                        .header("Authorization", "Bearer $token")
                        .build()
                },
                handleResponse = { code, raw ->
                    if (code !in 200..299) {
                        throw IllegalStateException("Gmail API HTTP $code: ${extractGoogleError(raw)}")
                    }
                }
            )
        }
    }

    suspend fun listDriveFiles(
        accessToken: String,
        httpClient: OkHttpClient,
        query: String = "",
        maxResults: Int = 8
    ): Result<List<DriveFileSummary>> = withContext(Dispatchers.IO) {
        runCatching {
            val escapedQuery = query.trim().replace("'", "\\'")
            val qClause = buildString {
                append("trashed = false")
                if (escapedQuery.isNotBlank()) {
                    append(" and (name contains '").append(escapedQuery)
                        .append("' or fullText contains '").append(escapedQuery).append("')")
                }
            }
            val encodedQ = URLEncoder.encode(qClause, "UTF-8")
            val fields = URLEncoder.encode("files(id,name,mimeType,modifiedTime,webViewLink)", "UTF-8")
            val url = "https://www.googleapis.com/drive/v3/files?pageSize=${maxResults.coerceIn(1, 25)}&orderBy=modifiedTime%20desc&q=$encodedQ&fields=$fields"
            val req = Request.Builder()
                .url(url)
                .header("Authorization", "Bearer $accessToken")
                .build()
            httpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    throw IllegalStateException("Drive API HTTP ${resp.code}: ${extractGoogleError(raw)}")
                }
                val files = JSONObject(raw).optJSONArray("files") ?: JSONArray()
                buildList {
                    for (i in 0 until files.length()) {
                        val obj = files.optJSONObject(i) ?: continue
                        add(
                            DriveFileSummary(
                                id = obj.optString("id"),
                                name = obj.optString("name", "Untitled"),
                                mimeType = obj.optString("mimeType", ""),
                                modifiedTime = obj.optString("modifiedTime", ""),
                                webViewLink = obj.optString("webViewLink", "")
                            )
                        )
                    }
                }
            }
        }
    }

    suspend fun readDriveFilePreview(
        accessToken: String,
        httpClient: OkHttpClient,
        fileId: String,
        maxChars: Int = 4500
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanId = fileId.trim()
            require(cleanId.isNotBlank()) { "Drive fileId cannot be blank" }
            val metaReq = Request.Builder()
                .url("https://www.googleapis.com/drive/v3/files/${URLEncoder.encode(cleanId, "UTF-8")}?fields=id,name,mimeType")
                .header("Authorization", "Bearer $accessToken")
                .build()
            val (name, mime) = httpClient.newCall(metaReq).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) throw IllegalStateException("Drive metadata HTTP ${resp.code}: ${extractGoogleError(raw)}")
                val obj = JSONObject(raw)
                obj.optString("name", cleanId) to obj.optString("mimeType", "")
            }

            val downloadUrl = if (mime == "application/vnd.google-apps.document") {
                "https://www.googleapis.com/drive/v3/files/${URLEncoder.encode(cleanId, "UTF-8")}/export?mimeType=text/plain"
            } else if (mime == "application/vnd.google-apps.spreadsheet") {
                "https://www.googleapis.com/drive/v3/files/${URLEncoder.encode(cleanId, "UTF-8")}/export?mimeType=text/csv"
            } else {
                "https://www.googleapis.com/drive/v3/files/${URLEncoder.encode(cleanId, "UTF-8")}?alt=media"
            }

            val req = Request.Builder()
                .url(downloadUrl)
                .header("Authorization", "Bearer $accessToken")
                .build()
            httpClient.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) throw IllegalStateException("Drive read HTTP ${resp.code}: ${extractGoogleError(body)}")
                "File: $name ($mime)\n\n${body.take(maxChars)}"
            }
        }
    }

    suspend fun uploadDriveJsonBackup(
        accessToken: String,
        httpClient: OkHttpClient,
        fileName: String,
        jsonPayload: String
    ): Result<DriveFileSummary> = uploadDriveFile(
        accessToken = accessToken,
        httpClient = httpClient,
        fileName = fileName.trim().ifBlank { "aio-backup.json" },
        bytes = jsonPayload.toByteArray(Charsets.UTF_8),
        mimeType = "application/json"
    )

    suspend fun uploadDriveFile(
        accessToken: String,
        httpClient: OkHttpClient,
        fileName: String,
        bytes: ByteArray,
        mimeType: String = "application/octet-stream",
        description: String = ""
    ): Result<DriveFileSummary> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanName = fileName.trim().ifBlank { "aio-upload.txt" }
            val cleanMime = mimeType.trim().ifBlank { "application/octet-stream" }
            val boundary = "aio_drive_boundary_${System.currentTimeMillis()}"
            val metadataJson = JSONObject().apply {
                put("name", cleanName)
                put("mimeType", cleanMime)
                if (description.isNotBlank()) put("description", description.trim())
            }.toString()
            val headerPart = buildString {
                append("--").append(boundary).append("\r\n")
                append("Content-Type: application/json; charset=UTF-8\r\n\r\n")
                append(metadataJson).append("\r\n")
                append("--").append(boundary).append("\r\n")
                append("Content-Type: ").append(cleanMime).append("\r\n\r\n")
            }.toByteArray(Charsets.UTF_8)
            val footerPart = "\r\n--$boundary--".toByteArray(Charsets.UTF_8)
            val payloadStream = java.io.ByteArrayOutputStream(headerPart.size + bytes.size + footerPart.size).apply {
                write(headerPart)
                write(bytes)
                write(footerPart)
            }
            val req = Request.Builder()
                .url("https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart&fields=id,name,mimeType,modifiedTime,webViewLink")
                .header("Authorization", "Bearer $accessToken")
                .post(payloadStream.toByteArray().toRequestBody("multipart/related; boundary=$boundary".toMediaType()))
                .build()
            httpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    throw IllegalStateException("Drive upload HTTP ${resp.code}: ${extractGoogleError(raw)}")
                }
                val obj = JSONObject(raw)
                DriveFileSummary(
                    id = obj.optString("id"),
                    name = obj.optString("name", cleanName),
                    mimeType = obj.optString("mimeType", cleanMime),
                    modifiedTime = obj.optString("modifiedTime", ""),
                    webViewLink = obj.optString("webViewLink", "")
                )
            }
        }
    }

    suspend fun syncDuskProjectToDrive(
        accessToken: String,
        httpClient: OkHttpClient,
        projectTitle: String,
        files: Map<String, ByteArray>
    ): Result<DriveProjectSyncReport> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanTitle = projectTitle.trim().replace(Regex("[/\\\\]+"), "-").ifBlank { "AIO-Project" }
            val rootFolderId = ensureDriveFolder(accessToken, httpClient, "AIO Dusk Projects", parentId = null)
            val projectFolderId = ensureDriveFolder(accessToken, httpClient, cleanTitle, parentId = rootFolderId)

            val existingFiles = listChildrenInDriveFolder(accessToken, httpClient, projectFolderId)
            var uploaded = 0
            var updated = 0
            var skipped = 0

            files.forEach { (relPath, bytes) ->
                val cleanRel = relPath.trim().replace('\\', '/').trimStart('/')
                if (cleanRel.isBlank()) return@forEach
                val sha = sha256Hex(bytes)
                val existing = existingFiles[cleanRel]
                if (existing != null && existing.second == sha) {
                    skipped++
                    return@forEach
                }
                val mime = when (cleanRel.substringAfterLast('.', "").lowercase()) {
                    "html", "htm" -> "text/html"
                    "json" -> "application/json"
                    "css" -> "text/css"
                    "js" -> "application/javascript"
                    else -> "text/plain"
                }
                if (existing != null) {
                    patchDriveFileContent(accessToken, httpClient, existing.first, cleanRel, bytes, mime, sha)
                    updated++
                } else {
                    createDriveFileInFolder(accessToken, httpClient, projectFolderId, cleanRel, bytes, mime, sha)
                    uploaded++
                }
            }

            DriveProjectSyncReport(
                rootFolderId = rootFolderId,
                projectFolderId = projectFolderId,
                projectFolderName = cleanTitle,
                uploadedCount = uploaded,
                updatedCount = updated,
                skippedUnchangedCount = skipped
            )
        }
    }

    private fun ensureDriveFolder(
        accessToken: String,
        httpClient: OkHttpClient,
        name: String,
        parentId: String?
    ): String {
        val escName = name.replace("'", "\\'")
        val parentClause = if (!parentId.isNullOrBlank()) " and '$parentId' in parents" else ""
        val q = URLEncoder.encode(
            "name = '$escName' and mimeType = 'application/vnd.google-apps.folder' and trashed = false$parentClause",
            "UTF-8"
        )
        val findReq = Request.Builder()
            .url("https://www.googleapis.com/drive/v3/files?pageSize=1&q=$q&fields=files(id,name)")
            .header("Authorization", "Bearer $accessToken")
            .build()
        httpClient.newCall(findReq).execute().use { resp ->
            if (resp.isSuccessful) {
                val arr = JSONObject(resp.body?.string().orEmpty()).optJSONArray("files")
                val id = arr?.optJSONObject(0)?.optString("id").orEmpty()
                if (id.isNotBlank()) return id
            }
        }
        val meta = JSONObject().apply {
            put("name", name)
            put("mimeType", "application/vnd.google-apps.folder")
            if (!parentId.isNullOrBlank()) put("parents", JSONArray().put(parentId))
        }.toString()
        val createReq = Request.Builder()
            .url("https://www.googleapis.com/drive/v3/files?fields=id")
            .header("Authorization", "Bearer $accessToken")
            .post(meta.toRequestBody("application/json; charset=UTF-8".toMediaType()))
            .build()
        return httpClient.newCall(createReq).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) throw IllegalStateException("Drive folder HTTP ${resp.code}: ${extractGoogleError(raw)}")
            JSONObject(raw).optString("id").ifBlank { throw IllegalStateException("Drive returned empty folder id") }
        }
    }

    private fun listChildrenInDriveFolder(
        accessToken: String,
        httpClient: OkHttpClient,
        folderId: String
    ): Map<String, Pair<String, String>> {
        val q = URLEncoder.encode("'$folderId' in parents and trashed = false", "UTF-8")
        val fields = URLEncoder.encode("files(id,name,appProperties)", "UTF-8")
        val req = Request.Builder()
            .url("https://www.googleapis.com/drive/v3/files?pageSize=100&q=$q&fields=$fields")
            .header("Authorization", "Bearer $accessToken")
            .build()
        return httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return emptyMap()
            val arr = JSONObject(resp.body?.string().orEmpty()).optJSONArray("files") ?: return emptyMap()
            buildMap {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val id = o.optString("id")
                    val name = o.optString("name")
                    val sha = o.optJSONObject("appProperties")?.optString("aioSha256").orEmpty()
                    if (id.isNotBlank() && name.isNotBlank()) {
                        put(name, id to sha)
                    }
                }
            }
        }
    }

    private fun createDriveFileInFolder(
        accessToken: String,
        httpClient: OkHttpClient,
        folderId: String,
        name: String,
        bytes: ByteArray,
        mimeType: String,
        sha256: String
    ) {
        val boundary = "aio_dusk_drive_${System.currentTimeMillis()}"
        val metadata = JSONObject().apply {
            put("name", name)
            put("mimeType", mimeType)
            put("parents", JSONArray().put(folderId))
            put("appProperties", JSONObject().put("aioSha256", sha256))
        }.toString()
        val head = "--$boundary\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n$metadata\r\n--$boundary\r\nContent-Type: $mimeType\r\n\r\n".toByteArray(Charsets.UTF_8)
        val tail = "\r\n--$boundary--".toByteArray(Charsets.UTF_8)
        val body = java.io.ByteArrayOutputStream(head.size + bytes.size + tail.size).apply {
            write(head); write(bytes); write(tail)
        }.toByteArray()
        val req = Request.Builder()
            .url("https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart&fields=id")
            .header("Authorization", "Bearer $accessToken")
            .post(body.toRequestBody("multipart/related; boundary=$boundary".toMediaType()))
            .build()
        httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw IllegalStateException("Drive create $name HTTP ${resp.code}: ${extractGoogleError(resp.body?.string().orEmpty())}")
            }
        }
    }

    private fun patchDriveFileContent(
        accessToken: String,
        httpClient: OkHttpClient,
        fileId: String,
        name: String,
        bytes: ByteArray,
        mimeType: String,
        sha256: String
    ) {
        val boundary = "aio_dusk_patch_${System.currentTimeMillis()}"
        val metadata = JSONObject().apply {
            put("name", name)
            put("appProperties", JSONObject().put("aioSha256", sha256))
        }.toString()
        val head = "--$boundary\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n$metadata\r\n--$boundary\r\nContent-Type: $mimeType\r\n\r\n".toByteArray(Charsets.UTF_8)
        val tail = "\r\n--$boundary--".toByteArray(Charsets.UTF_8)
        val body = java.io.ByteArrayOutputStream(head.size + bytes.size + tail.size).apply {
            write(head); write(bytes); write(tail)
        }.toByteArray()
        val req = Request.Builder()
            .url("https://www.googleapis.com/upload/drive/v3/files/${URLEncoder.encode(fileId, "UTF-8")}?uploadType=multipart&fields=id")
            .header("Authorization", "Bearer $accessToken")
            .patch(body.toRequestBody("multipart/related; boundary=$boundary".toMediaType()))
            .build()
        httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw IllegalStateException("Drive update $name HTTP ${resp.code}: ${extractGoogleError(resp.body?.string().orEmpty())}")
            }
        }
    }

    private fun sha256Hex(bytes: ByteArray): String {
        val digest = java.security.MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
    }

    suspend fun listUpcomingEvents(
        accessToken: String,
        httpClient: OkHttpClient,
        maxResults: Int = 8
    ): Result<List<CalendarEventSummary>> = withContext(Dispatchers.IO) {
        runCatching {
            val sdf = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
            }
            val timeMin = URLEncoder.encode(sdf.format(Date()), "UTF-8")
            val url = "https://www.googleapis.com/calendar/v3/calendars/primary/events?timeMin=$timeMin&singleEvents=true&orderBy=startTime&maxResults=${maxResults.coerceIn(1, 20)}"
            val req = Request.Builder()
                .url(url)
                .header("Authorization", "Bearer $accessToken")
                .build()
            httpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    throw IllegalStateException("Calendar API HTTP ${resp.code}: ${extractGoogleError(raw)}")
                }
                val items = JSONObject(raw).optJSONArray("items") ?: JSONArray()
                buildList {
                    for (i in 0 until items.length()) {
                        val obj = items.optJSONObject(i) ?: continue
                        val startObj = obj.optJSONObject("start")
                        val endObj = obj.optJSONObject("end")
                        add(
                            CalendarEventSummary(
                                id = obj.optString("id"),
                                summary = obj.optString("summary", "(Untitled event)"),
                                startTime = startObj?.optString("dateTime")?.ifBlank { startObj.optString("date") } ?: "",
                                endTime = endObj?.optString("dateTime")?.ifBlank { endObj.optString("date") } ?: "",
                                htmlLink = obj.optString("htmlLink", "")
                            )
                        )
                    }
                }
            }
        }
    }

    suspend fun createCalendarEvent(
        accessToken: String,
        httpClient: OkHttpClient,
        summary: String,
        startIso: String,
        endIso: String,
        description: String = ""
    ): Result<CalendarEventSummary> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanSummary = summary.trim().ifBlank { "AIO Scheduled Event" }
            val startText = startIso.trim()
            val endText = endIso.trim().ifBlank { startText }
            val isAllDay = startText.length == 10 && !startText.contains("T")
            val bodyJson = JSONObject().apply {
                put("summary", cleanSummary)
                if (description.isNotBlank()) put("description", description.trim())
                if (isAllDay) {
                    put("start", JSONObject().put("date", startText))
                    put("end", JSONObject().put("date", endText))
                } else {
                    put("start", JSONObject().put("dateTime", startText))
                    put("end", JSONObject().put("dateTime", endText))
                }
            }
            val req = Request.Builder()
                .url("https://www.googleapis.com/calendar/v3/calendars/primary/events")
                .header("Authorization", "Bearer $accessToken")
                .post(bodyJson.toString().toRequestBody("application/json; charset=UTF-8".toMediaType()))
                .build()
            httpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    throw IllegalStateException("Calendar create HTTP ${resp.code}: ${extractGoogleError(raw)}")
                }
                val obj = JSONObject(raw)
                val startObj = obj.optJSONObject("start")
                val endObj = obj.optJSONObject("end")
                CalendarEventSummary(
                    id = obj.optString("id"),
                    summary = obj.optString("summary", cleanSummary),
                    startTime = startObj?.optString("dateTime")?.ifBlank { startObj.optString("date") } ?: startText,
                    endTime = endObj?.optString("dateTime")?.ifBlank { endObj.optString("date") } ?: endText,
                    htmlLink = obj.optString("htmlLink", "")
                )
            }
        }
    }

    suspend fun listGmailMessages(
        accessToken: String,
        httpClient: OkHttpClient,
        query: String = "",
        maxResults: Int = 6
    ): Result<List<GmailMessageSummary>> = withContext(Dispatchers.IO) {
        runCatching {
            val qParam = if (query.isNotBlank()) "&q=${URLEncoder.encode(query.trim(), "UTF-8")}" else ""
            val listUrl = "https://gmail.googleapis.com/gmail/v1/users/me/messages?maxResults=${maxResults.coerceIn(1, 15)}$qParam"
            val listReq = Request.Builder()
                .url(listUrl)
                .header("Authorization", "Bearer $accessToken")
                .build()
            val ids = httpClient.newCall(listReq).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    throw IllegalStateException("Gmail list HTTP ${resp.code}: ${extractGoogleError(raw)}")
                }
                val arr = JSONObject(raw).optJSONArray("messages") ?: JSONArray()
                buildList {
                    for (i in 0 until arr.length()) {
                        val id = arr.optJSONObject(i)?.optString("id").orEmpty()
                        if (id.isNotBlank()) add(id)
                    }
                }
            }

            ids.mapNotNull { id ->
                runCatching {
                    val msgUrl = "https://gmail.googleapis.com/gmail/v1/users/me/messages/${URLEncoder.encode(id, "UTF-8")}?format=metadata&metadataHeaders=Subject&metadataHeaders=From&metadataHeaders=Date"
                    val msgReq = Request.Builder()
                        .url(msgUrl)
                        .header("Authorization", "Bearer $accessToken")
                        .build()
                    httpClient.newCall(msgReq).execute().use { resp ->
                        if (!resp.isSuccessful) return@use null
                        val obj = JSONObject(resp.body?.string().orEmpty())
                        val headers = obj.optJSONObject("payload")?.optJSONArray("headers") ?: JSONArray()
                        var subject = "(No subject)"
                        var from = ""
                        var date = ""
                        for (h in 0 until headers.length()) {
                            val hdr = headers.optJSONObject(h) ?: continue
                            when (hdr.optString("name").lowercase()) {
                                "subject" -> subject = hdr.optString("value", subject)
                                "from" -> from = hdr.optString("value", "")
                                "date" -> date = hdr.optString("value", "")
                            }
                        }
                        GmailMessageSummary(
                            id = id,
                            subject = subject,
                            from = from,
                            snippet = obj.optString("snippet", ""),
                            date = date
                        )
                    }
                }.getOrNull()
            }
        }
    }

    suspend fun createGmailDraft(
        accessToken: String,
        httpClient: OkHttpClient,
        to: String,
        subject: String,
        body: String
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val encodedRaw = encodeMimeMessage(to, subject, body)
            val payload = JSONObject().put("message", JSONObject().put("raw", encodedRaw))
            val req = Request.Builder()
                .url("https://gmail.googleapis.com/gmail/v1/users/me/drafts")
                .header("Authorization", "Bearer $accessToken")
                .post(payload.toString().toRequestBody("application/json; charset=UTF-8".toMediaType()))
                .build()
            httpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) throw IllegalStateException("Gmail draft HTTP ${resp.code}: ${extractGoogleError(raw)}")
                JSONObject(raw).optString("id", "draft_created")
            }
        }
    }

    suspend fun sendGmailMessage(
        accessToken: String,
        httpClient: OkHttpClient,
        to: String,
        subject: String,
        body: String
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val encodedRaw = encodeMimeMessage(to, subject, body)
            val payload = JSONObject().put("raw", encodedRaw)
            val req = Request.Builder()
                .url("https://gmail.googleapis.com/gmail/v1/users/me/messages/send")
                .header("Authorization", "Bearer $accessToken")
                .post(payload.toString().toRequestBody("application/json; charset=UTF-8".toMediaType()))
                .build()
            httpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) throw IllegalStateException("Gmail send HTTP ${resp.code}: ${extractGoogleError(raw)}")
                JSONObject(raw).optString("id", "sent")
            }
        }
    }

    private fun encodeMimeMessage(to: String, subject: String, body: String): String {
        val cleanTo = to.trim().replace("\r", "").replace("\n", "")
        val cleanSubject = subject.trim().replace("\r", "").replace("\n", "")
        val mime = buildString {
            append("To: ").append(cleanTo).append("\r\n")
            append("Subject: ").append(cleanSubject).append("\r\n")
            append("Content-Type: text/plain; charset=UTF-8\r\n\r\n")
            append(body)
        }
        return Base64.encodeToString(
            mime.toByteArray(Charsets.UTF_8),
            Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING
        )
    }

    private fun extractGoogleError(raw: String): String {
        return runCatching {
            JSONObject(raw).optJSONObject("error")?.optString("message")?.take(160)
        }.getOrNull().orEmpty().ifBlank { raw.take(140).ifBlank { "Request error" } }
    }
}
