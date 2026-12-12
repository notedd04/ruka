package com.example.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.provider.OpenableColumns
import com.example.ai.ChatAttachment
import com.example.ai.ProgressiveContextReader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import kotlin.math.min

/**
 * Reliable, non-blocking attachment ingestion pipeline supporting images, PDFs (both raw bytes for
 * native document models and rasterized page previews + metadata), audio, video, and UTF-8 text/code.
 */
object ChatAttachmentLoader {

    private const val MAX_BINARY_BYTES = 14 * 1024 * 1024
    private const val MAX_TEXT_CHARS = 240_000
    private const val MAX_IMAGE_DIM = 1600

    private val TEXT_EXTENSIONS = setOf(
        "txt", "md", "markdown", "json", "jsonl", "yaml", "yml", "xml", "html", "htm",
        "css", "scss", "js", "mjs", "ts", "tsx", "jsx", "kt", "kts", "java", "py",
        "rs", "go", "c", "cpp", "h", "hpp", "cs", "rb", "php", "sh", "bash", "sql",
        "csv", "tsv", "log", "env", "ini", "toml", "gradle", "properties", "svg", "aio"
    )

    suspend fun loadPhotoFromUri(context: Context, uri: Uri): ChatAttachment? =
        loadFromUri(context, uri, forceImage = true)

    suspend fun loadVideoFromUri(context: Context, uri: Uri): ChatAttachment? =
        loadFromUri(context, uri, forceVideo = true)

    suspend fun loadFromUri(
        context: Context,
        uri: Uri,
        forceImage: Boolean = false,
        forceVideo: Boolean = false
    ): ChatAttachment? = withContext(Dispatchers.IO) {
        val cr = context.contentResolver
        val (resolvedName, reportedSize) = queryDisplayNameAndSize(context, uri)
        val mime = cr.getType(uri)?.lowercase().orEmpty()
        val ext = resolvedName.substringAfterLast('.', "").lowercase()
        val displayName = resolvedName.ifBlank {
            when {
                forceImage || mime.startsWith("image/") -> "photo.jpg"
                forceVideo || mime.startsWith("video/") -> "video.mp4"
                mime == "application/pdf" || ext == "pdf" -> "document.pdf"
                else -> "attachment.${ext.ifBlank { "txt" }}"
            }
        }

        if (forceImage || mime.startsWith("image/")) {
            val bmp = decodeBoundedBitmap(context, uri, MAX_IMAGE_DIM) ?: return@withContext null
            return@withContext ChatAttachment(
                name = displayName,
                mimeType = mime.ifBlank { "image/jpeg" },
                bitmap = bmp
            )
        }

        if (forceVideo || mime.startsWith("video/")) {
            val bytes = readBoundedBytes(context, uri, MAX_BINARY_BYTES) ?: return@withContext null
            val kb = (bytes.size / 1024).coerceAtLeast(1)
            return@withContext ChatAttachment(
                name = "$displayName (${kb}KB)",
                mimeType = mime.ifBlank { "video/mp4" },
                bytes = bytes
            )
        }

        if (mime == "application/pdf" || ext == "pdf") {
            val pdfBytes = readBoundedBytes(context, uri, MAX_BINARY_BYTES)
            val previewBitmap = renderFirstPdfPageBitmap(context, uri)
            val pageCount = countPdfPages(context, uri)
            val sizeKb = ((reportedSize.takeIf { it > 0 } ?: pdfBytes?.size?.toLong() ?: 0L) / 1024L).coerceAtLeast(1L)
            val summaryNote = buildString {
                append("[PDF Document: $displayName")
                if (pageCount > 0) append(" · $pageCount page(s)")
                append(" · ${sizeKb}KB]")
                if (previewBitmap != null) {
                    append("\nFirst page rendered visually as attached image alongside full PDF binary payload.")
                }
            }
            return@withContext ChatAttachment(
                name = displayName,
                mimeType = "application/pdf",
                bitmap = previewBitmap,
                bytes = pdfBytes,
                textSnippet = summaryNote
            )
        }

        if (mime.startsWith("audio/") || ext in setOf("mp3", "wav", "m4a", "ogg", "aac", "flac")) {
            val audioBytes = readBoundedBytes(context, uri, MAX_BINARY_BYTES) ?: return@withContext null
            return@withContext ChatAttachment(
                name = displayName,
                mimeType = mime.ifBlank { "audio/mp4" },
                bytes = audioBytes
            )
        }

        val isLikelyText = mime.startsWith("text/") ||
            mime.contains("json") ||
            mime.contains("xml") ||
            mime.contains("javascript") ||
            mime.contains("yaml") ||
            mime.contains("csv") ||
            ext in TEXT_EXTENSIONS

        val rawBytes = readBoundedBytes(context, uri, 2 * 1024 * 1024) ?: return@withContext null
        if (isLikelyText || looksLikeUtf8Text(rawBytes)) {
            val decoded = rawBytes.toString(Charsets.UTF_8).trim()
            if (decoded.isBlank()) return@withContext null
            val finalName = if (resolvedName.isNotBlank()) {
                displayName
            } else {
                ProgressiveContextReader.detectPasteFilename(decoded, 1)
            }
            return@withContext ChatAttachment(
                name = finalName,
                mimeType = mime.ifBlank { "text/plain" },
                textSnippet = decoded.take(MAX_TEXT_CHARS)
            )
        }

        // Other binary documents (docx/xlsx/zip/etc.): attach bounded bytes + metadata header
        return@withContext ChatAttachment(
            name = displayName,
            mimeType = mime.ifBlank { "application/octet-stream" },
            bytes = rawBytes,
            textSnippet = "[Binary Attachment: $displayName · mime=${mime.ifBlank { "unknown" }} · ${rawBytes.size / 1024}KB]"
        )
    }

    private fun queryDisplayNameAndSize(context: Context, uri: Uri): Pair<String, Long> {
        var name = ""
        var size = -1L
        runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIdx >= 0 && !cursor.isNull(nameIdx)) name = cursor.getString(nameIdx).orEmpty()
                    if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) size = cursor.getLong(sizeIdx)
                }
            }
        }
        return name to size
    }

    private fun readBoundedBytes(context: Context, uri: Uri, maxBytes: Int): ByteArray? = runCatching {
        context.contentResolver.openInputStream(uri)?.use { stream ->
            val buf = ByteArrayOutputStream()
            val tmp = ByteArray(16 * 1024)
            var total = 0
            while (total < maxBytes) {
                val read = stream.read(tmp, 0, min(tmp.size, maxBytes - total))
                if (read <= 0) break
                buf.write(tmp, 0, read)
                total += read
            }
            buf.toByteArray()
        }
    }.getOrNull()

    private fun decodeBoundedBitmap(context: Context, uri: Uri, maxDim: Int): Bitmap? = runCatching {
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, boundsOpts) }
        val longest = maxOf(boundsOpts.outWidth, boundsOpts.outHeight).coerceAtLeast(1)
        var sample = 1
        while (longest / sample > maxDim) sample *= 2
        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, decodeOpts) }
    }.getOrNull()

    private fun countPdfPages(context: Context, uri: Uri): Int = runCatching {
        context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
            PdfRenderer(pfd).use { renderer -> renderer.pageCount }
        } ?: 0
    }.getOrDefault(0)

    private fun renderFirstPdfPageBitmap(context: Context, uri: Uri): Bitmap? = runCatching {
        context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
            PdfRenderer(pfd).use { renderer ->
                if (renderer.pageCount <= 0) return@use null
                renderer.openPage(0).use { page ->
                    val maxEdge = 1400f
                    val scale = (maxEdge / maxOf(page.width, page.height).coerceAtLeast(1)).coerceAtMost(2f)
                    val targetW = (page.width * scale).toInt().coerceIn(320, 1400)
                    val targetH = (page.height * scale).toInt().coerceIn(320, 1400)
                    val bmp = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
                    Canvas(bmp).drawColor(Color.WHITE)
                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    bmp
                }
            }
        }
    }.getOrNull()

    private fun looksLikeUtf8Text(bytes: ByteArray): Boolean {
        if (bytes.isEmpty()) return false
        val sampleLen = min(bytes.size, 4096)
        var controlCount = 0
        for (i in 0 until sampleLen) {
            val b = bytes[i].toInt() and 0xFF
            if (b == 0) return false
            if (b < 0x09 || (b in 0x0E..0x1F && b != 0x1B)) controlCount++
        }
        return controlCount.toFloat() / sampleLen.toFloat() < 0.04f
    }
}
