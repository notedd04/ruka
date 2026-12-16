package com.example.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.example.ai.ChatAttachment
import com.example.data.local.ChatAttachmentEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import java.util.UUID
import kotlin.math.min

/**
 * Durable disk + Room storage for user chat attachments (images, thumbnails, videos, audio, docs).
 *
 * Ensures attached photos/files survive process restarts, screen rotation, and message
 * retry/edit-and-resend actions without storing large blobs in RAM.
 */
object ChatAttachmentStore {

    private const val MAX_REHYDRATE_BINARY_BYTES = 14 * 1024 * 1024
    private const val MAX_REHYDRATE_TEXT_CHARS = 240_000
    private const val MAX_FULL_IMAGE_DIM = 1600
    private const val MAX_THUMB_DIM = 360

    suspend fun persistAttachments(
        context: Context,
        conversationId: String,
        messageId: String,
        attachments: List<ChatAttachment>,
        createdAtMillis: Long = System.currentTimeMillis()
    ): List<ChatAttachmentEntity> = withContext(Dispatchers.IO) {
        if (attachments.isEmpty()) return@withContext emptyList()
        val safeConv = conversationId.replace(Regex("[^a-zA-Z0-9._-]"), "_").ifBlank { "default" }
        val convDir = File(File(context.filesDir, "chat_attachments"), safeConv)
        if (!convDir.exists()) convDir.mkdirs()

        val persisted = mutableListOf<ChatAttachmentEntity>()
        attachments.forEachIndexed { idx, att ->
            runCatching {
                val attId = "att_${UUID.randomUUID().toString().take(12)}"
                val itemDir = File(convDir, attId).apply { mkdirs() }
                val safeName = att.name
                    .substringBefore(" (")
                    .replace(Regex("[^a-zA-Z0-9._-]"), "_")
                    .take(64)
                    .ifBlank { "attachment_$idx" }

                val mimeLower = att.mimeType.lowercase()
                val isImage = mimeLower.startsWith("image/") ||
                    (att.bitmap != null && mimeLower != "application/pdf" && !mimeLower.startsWith("video/"))

                var localFilePath = ""
                var thumbPath = ""
                var byteSize = 0L
                var widthPx = att.bitmap?.width ?: 0
                var heightPx = att.bitmap?.height ?: 0
                var sha = ""

                val bmp = att.bitmap
                if (bmp != null) {
                    val thumbFile = File(itemDir, "thumb.jpg")
                    writeScaledBitmap(bmp, MAX_THUMB_DIM, Bitmap.CompressFormat.JPEG, 82, thumbFile)
                    if (thumbFile.exists()) thumbPath = thumbFile.absolutePath
                }

                when {
                    isImage && bmp != null -> {
                        val usePng = mimeLower.contains("png") || bmp.hasAlpha()
                        val ext = if (usePng) "png" else "jpg"
                        val outFile = File(itemDir, "original.$ext")
                        writeScaledBitmap(
                            bmp = bmp,
                            maxDim = MAX_FULL_IMAGE_DIM,
                            format = if (usePng) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG,
                            quality = if (usePng) 100 else 88,
                            dest = outFile
                        )
                        val bytes = if (outFile.exists()) outFile.readBytes() else ByteArray(0)
                        localFilePath = outFile.absolutePath
                        byteSize = bytes.size.toLong()
                        sha = sha256Hex(bytes)
                    }
                    att.bytes != null && att.bytes.isNotEmpty() -> {
                        val outFile = File(itemDir, safeName)
                        outFile.writeBytes(att.bytes)
                        localFilePath = outFile.absolutePath
                        byteSize = att.bytes.size.toLong()
                        sha = sha256Hex(att.bytes)
                    }
                    !att.textSnippet.isNullOrBlank() -> {
                        val outFile = File(itemDir, if (safeName.contains('.')) safeName else "$safeName.txt")
                        val rawBytes = att.textSnippet.toByteArray(Charsets.UTF_8)
                        outFile.writeBytes(rawBytes)
                        localFilePath = outFile.absolutePath
                        byteSize = rawBytes.size.toLong()
                        sha = sha256Hex(rawBytes)
                    }
                }

                if (localFilePath.isNotBlank() || thumbPath.isNotBlank()) {
                    persisted += ChatAttachmentEntity(
                        id = attId,
                        messageId = messageId,
                        conversationId = conversationId,
                        mimeType = att.mimeType.ifBlank { if (isImage) "image/jpeg" else "application/octet-stream" },
                        displayName = att.name.ifBlank { safeName },
                        localFilePath = localFilePath.ifBlank { thumbPath },
                        thumbnailPath = thumbPath,
                        byteSize = byteSize,
                        widthPx = widthPx,
                        heightPx = heightPx,
                        sha256 = sha,
                        createdAtMillis = createdAtMillis + idx
                    )
                }
            }
        }
        persisted
    }

    suspend fun rehydrateAttachments(entities: List<ChatAttachmentEntity>): List<ChatAttachment> =
        withContext(Dispatchers.IO) {
            entities.mapNotNull { entity ->
                runCatching {
                    val mime = entity.mimeType.lowercase()
                    val mainFile = entity.localFilePath.takeIf { it.isNotBlank() }?.let(::File)
                    val thumbFile = entity.thumbnailPath.takeIf { it.isNotBlank() }?.let(::File)

                    when {
                        mime.startsWith("image/") -> {
                            val bmp = decodeBoundedBitmap(mainFile ?: thumbFile, MAX_FULL_IMAGE_DIM)
                                ?: return@runCatching null
                            ChatAttachment(
                                name = entity.displayName,
                                mimeType = entity.mimeType,
                                bitmap = bmp
                            )
                        }
                        mime == "application/pdf" -> {
                            val pdfBytes = mainFile?.takeIf { it.exists() && it.length() <= MAX_REHYDRATE_BINARY_BYTES }?.readBytes()
                            val previewBmp = decodeBoundedBitmap(thumbFile, MAX_FULL_IMAGE_DIM)
                            ChatAttachment(
                                name = entity.displayName,
                                mimeType = entity.mimeType,
                                bitmap = previewBmp,
                                bytes = pdfBytes,
                                textSnippet = "[PDF Document: ${entity.displayName} · ${(entity.byteSize / 1024L).coerceAtLeast(1L)}KB]"
                            )
                        }
                        mime.startsWith("video/") || mime.startsWith("audio/") -> {
                            val mediaBytes = mainFile?.takeIf { it.exists() && it.length() <= MAX_REHYDRATE_BINARY_BYTES }?.readBytes()
                                ?: return@runCatching null
                            val previewBmp = decodeBoundedBitmap(thumbFile, MAX_THUMB_DIM)
                            ChatAttachment(
                                name = entity.displayName,
                                mimeType = entity.mimeType,
                                bitmap = previewBmp,
                                bytes = mediaBytes
                            )
                        }
                        else -> {
                            val text = mainFile?.takeIf { it.exists() && it.length() <= 2L * 1024L * 1024L }
                                ?.readText(Charsets.UTF_8)
                                ?.take(MAX_REHYDRATE_TEXT_CHARS)
                            val rawBytes = if (text == null) {
                                mainFile?.takeIf { it.exists() && it.length() <= MAX_REHYDRATE_BINARY_BYTES }?.readBytes()
                            } else null
                            if (text == null && rawBytes == null) return@runCatching null
                            ChatAttachment(
                                name = entity.displayName,
                                mimeType = entity.mimeType,
                                bytes = rawBytes,
                                textSnippet = text
                            )
                        }
                    }
                }.getOrNull()
            }
        }

    fun deleteConversationFiles(context: Context, conversationId: String) {
        val safeConv = conversationId.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        if (safeConv.isBlank()) return
        val dir = File(File(context.filesDir, "chat_attachments"), safeConv)
        if (dir.exists()) dir.deleteRecursively()
    }

    private fun writeScaledBitmap(
        bmp: Bitmap,
        maxDim: Int,
        format: Bitmap.CompressFormat,
        quality: Int,
        dest: File
    ) {
        val longest = maxOf(bmp.width, bmp.height).coerceAtLeast(1)
        val scaled = if (longest > maxDim) {
            val scale = maxDim.toFloat() / longest.toFloat()
            val w = (bmp.width * scale).toInt().coerceAtLeast(1)
            val h = (bmp.height * scale).toInt().coerceAtLeast(1)
            Bitmap.createScaledBitmap(bmp, w, h, true)
        } else {
            bmp
        }
        try {
            val out = ByteArrayOutputStream()
            scaled.compress(format, quality, out)
            dest.writeBytes(out.toByteArray())
        } finally {
            if (scaled !== bmp) scaled.recycle()
        }
    }

    private fun decodeBoundedBitmap(file: File?, maxDim: Int): Bitmap? {
        if (file == null || !file.exists()) return null
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, boundsOpts)
        val longest = maxOf(boundsOpts.outWidth, boundsOpts.outHeight).coerceAtLeast(1)
        var sample = 1
        while (longest / sample > maxDim) sample *= 2
        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
        return BitmapFactory.decodeFile(file.absolutePath, decodeOpts)
    }

    private fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { b -> "%02x".format(b.toInt() and 0xFF) }
    }

    fun isImageMime(mimeType: String): Boolean = mimeType.lowercase().startsWith("image/")

    fun formatByteSize(bytes: Long): String {
        if (bytes <= 0L) return ""
        val kb = bytes / 1024.0
        return if (kb >= 1024.0) String.format(java.util.Locale.US, "%.1f MB", kb / 1024.0)
        else String.format(java.util.Locale.US, "%d KB", min(kb.toLong().coerceAtLeast(1L), 1023L))
    }
}
