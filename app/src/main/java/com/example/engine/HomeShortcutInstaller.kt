package com.example.engine

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.example.MainActivity
import java.io.File
import kotlin.math.abs

data class PinShortcutResult(
    val supported: Boolean,
    val requested: Boolean,
    val message: String
)

/**
 * Installs an interactive creation directly onto the user's Android home screen via
 * [ShortcutManagerCompat.requestPinShortcut] (Android 8.0+ / API 26+, zero extra permissions).
 * Copies the compiled HTML and captured thumbnail into durable `filesDir/pinned_creations/`
 * storage so system cache cleanup never breaks a pinned shortcut.
 */
object HomeShortcutInstaller {

    const val ACTION_LAUNCH_CREATION = "com.example.ACTION_LAUNCH_CREATION"

    fun pinCreation(
        context: Context,
        title: String,
        contentHash: String,
        compiledHtml: String,
        sourceThumbFile: File? = null,
        category: String = "",
        customIconBitmap: Bitmap? = null,
        projectId: String = ""
    ): PinShortcutResult {
        if (!ShortcutManagerCompat.isRequestPinShortcutSupported(context)) {
            return PinShortcutResult(
                supported = false,
                requested = false,
                message = "Your current launcher does not support pinned shortcuts."
            )
        }

        val safeHash = contentHash.replace(Regex("[^A-Za-z0-9_-]"), "").ifBlank {
            abs(title.hashCode()).toString(16)
        }
        val cleanTitle = title.trim().ifBlank { "AIO App" }.take(28)
        val resolvedCategory = category.trim().ifBlank {
            runCatching { AioCreationCatalog.inferFromCode(compiledHtml).name }.getOrDefault("MINI_APP")
        }

        return runCatching {
            val pinnedDir = File(context.filesDir, "pinned_creations").apply { mkdirs() }
            val htmlFile = File(pinnedDir, "app_$safeHash.html")
            if (compiledHtml.isNotBlank()) {
                htmlFile.writeText(compiledHtml, Charsets.UTF_8)
            }

            val durableThumb = File(pinnedDir, "thumb_$safeHash.png")
            if (sourceThumbFile != null && sourceThumbFile.exists() && sourceThumbFile.length() > 128L) {
                runCatching { sourceThumbFile.copyTo(durableThumb, overwrite = true) }
            }

            val iconBitmap = customIconBitmap ?: buildSquareShortcutBitmap(cleanTitle, resolvedCategory, safeHash, durableThumb)
            val artifactCategoryName = runCatching {
                com.example.ui.components.ArtifactClassifier.classify(
                    title = cleanTitle,
                    rawKind = resolvedCategory,
                    partialSource = compiledHtml
                ).category.name
            }.getOrDefault("GENERAL_AIO")

            // Route through exported MainActivity so GameWindowActivity stays android:exported="false"
            val launchIntent = Intent(context, MainActivity::class.java).apply {
                action = ACTION_LAUNCH_CREATION
                putExtra("EXTRA_GAME_PATH", htmlFile.absolutePath)
                putExtra("EXTRA_GAME_TITLE", cleanTitle)
                putExtra("EXTRA_THUMB_PATH", durableThumb.absolutePath)
                putExtra("EXTRA_APP_HASH", safeHash)
                putExtra("EXTRA_ARTIFACT_CATEGORY", artifactCategoryName)
                if (projectId.isNotBlank()) putExtra("EXTRA_PROJECT_ID", projectId)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }

            val shortcut = ShortcutInfoCompat.Builder(context, "aio_creation_$safeHash")
                .setShortLabel(cleanTitle.take(18))
                .setLongLabel(cleanTitle)
                .setIcon(IconCompat.createWithAdaptiveBitmap(iconBitmap))
                .setIntent(launchIntent)
                .build()

            val ok = ShortcutManagerCompat.requestPinShortcut(context, shortcut, null)
            if (ok) {
                PinShortcutResult(true, true, "Pinning \"$cleanTitle\" to Home Screen…")
            } else {
                PinShortcutResult(true, false, "Launcher declined pin request.")
            }
        }.getOrElse { err ->
            PinShortcutResult(false, false, "Could not pin shortcut: ${err.message ?: "unknown error"}")
        }
    }

    private fun buildSquareShortcutBitmap(title: String, category: String, hash: String, thumbFile: File): Bitmap {
        val size = 192
        val decoded = if (thumbFile.exists() && thumbFile.length() > 128L) {
            runCatching { BitmapFactory.decodeFile(thumbFile.absolutePath) }.getOrNull()
        } else null

        if (decoded != null && decoded.width >= 16 && decoded.height >= 16) {
            val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            val cropSize = minOf(decoded.width, decoded.height)
            val left = (decoded.width - cropSize) / 2
            val top = (decoded.height - cropSize) / 2
            val src = Rect(left, top, left + cropSize, top + cropSize)
            val dst = RectF(0f, 0f, size.toFloat(), size.toFloat())
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            canvas.drawBitmap(decoded, src, dst, paint)
            decoded.recycle()
            return out
        }

        return AioThumbnailPipeline.renderSquareBadgeBitmap(
            artifactTitle = title,
            category = category,
            contentHash = hash,
            size = size
        )
    }
}
