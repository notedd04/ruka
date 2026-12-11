package com.example.ai

import android.graphics.Bitmap
import android.util.Base64
import java.io.ByteArrayOutputStream
import kotlin.math.roundToInt

/**
 * Encodes image bitmaps cleanly into bounded JPEG Base64 payloads for multimodal adapters
 * (OpenRouter, OpenAI-compatible, Anthropic, Pollinations) without risking OOM on 4K photos.
 */
object AttachmentMediaEncoder {

    fun encodeBitmapToJpegBase64(
        bitmap: Bitmap,
        maxDimension: Int = 1600,
        quality: Int = 86
    ): String {
        val scaled = scaleDownIfNeeded(bitmap, maxDimension)
        val out = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, quality.coerceIn(50, 95), out)
        if (scaled !== bitmap && !scaled.isRecycled) {
            scaled.recycle()
        }
        return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
    }

    fun toDataUrl(
        bitmap: Bitmap,
        maxDimension: Int = 1600,
        quality: Int = 86
    ): String = "data:image/jpeg;base64,${encodeBitmapToJpegBase64(bitmap, maxDimension, quality)}"

    private fun scaleDownIfNeeded(bitmap: Bitmap, maxDimension: Int): Bitmap {
        val w = bitmap.width
        val h = bitmap.height
        val longest = maxOf(w, h)
        if (longest <= maxDimension || w <= 0 || h <= 0) return bitmap
        val ratio = maxDimension.toFloat() / longest.toFloat()
        val targetW = (w * ratio).roundToInt().coerceAtLeast(1)
        val targetH = (h * ratio).roundToInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, targetW, targetH, true)
    }
}
