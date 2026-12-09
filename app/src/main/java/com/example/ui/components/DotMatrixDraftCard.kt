package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalAioVisualTokens
import com.example.ui.theme.SpaceGroteskFamily
import kotlin.math.roundToInt
import kotlin.math.sqrt

data class StreamingDraftInfo(
    val title: String,
    val kindLabel: String,
    val progressPercent: Int,
    val isFinalizing: Boolean = false,
    val isVerifying: Boolean = false,
    val category: ArtifactCategory = ArtifactCategory.GENERAL_AIO,
    val lifecycleState: ThumbnailLifecycleState = ThumbnailLifecycleState.CLASSIFYING
)

private val TITLE_JSON_REGEX = Regex(""""title"\s*:\s*"([^"]+)"""")
private val KIND_JSON_REGEX = Regex(""""kind"\s*:\s*"([^"]+)"""")

fun estimateDraftProgressPercent(bodyLength: Int): Int {
    if (bodyLength <= 0) return 12
    val scaled = 12 + (sqrt(bodyLength.toFloat()) * 2.15f).roundToInt()
    return scaled.coerceIn(12, 99)
}

fun detectStreamingDraftInfo(lang: String, partialBody: String): StreamingDraftInfo? {
    val cleanLang = lang.lowercase().trim()
    val linesCount = partialBody.lines().size
    val isActionFence = cleanLang in setOf("aio-action", "action", "tool", "device-action", "aio-widget", "widget")
    if (isActionFence) return null
    val trimmedHead = partialBody.trimStart().take(320)
    val looksLikeWebOrAio = trimmedHead.contains("<!doctype", ignoreCase = true) ||
        trimmedHead.contains("<html", ignoreCase = true) ||
        trimmedHead.startsWith("@title") ||
        trimmedHead.startsWith("@kind") ||
        trimmedHead.contains("<svg", ignoreCase = true)
    val isArkOrWeb = cleanLang in setOf("aio-ark", "aio", "ark", "html", "svg", "htm") || looksLikeWebOrAio
    val isSubstantialCode = linesCount >= 3 && cleanLang != "json"
    if (!isArkOrWeb && !isSubstantialCode) return null

    val title = TITLE_JSON_REGEX.find(partialBody)?.groupValues?.getOrNull(1)?.trim().orEmpty()
        .ifBlank { Regex("(?m)^(?:@title|title:)[ \\t]*(.+)$").find(partialBody)?.groupValues?.getOrNull(1)?.trim().orEmpty() }
        .ifBlank { Regex("<title>([^<\\n]{1,42})</title>", RegexOption.IGNORE_CASE).find(partialBody)?.groupValues?.getOrNull(1)?.trim().orEmpty() }
        .ifBlank {
            when (cleanLang) {
                "aio-ark", "aio" -> "Making your creation"
                "html", "htm" -> "Interactive Draft"
                "svg" -> "Vector Graphic"
                else -> "${cleanLang.uppercase().ifBlank { "Code" }} Draft"
            }
        }
    val rawKind = KIND_JSON_REGEX.find(partialBody)?.groupValues?.getOrNull(1)?.trim().orEmpty()
        .ifBlank { Regex("(?m)^(?:@kind|kind:)[ \\t]*(\\S+)").find(partialBody)?.groupValues?.getOrNull(1).orEmpty() }

    val resolvedArk = com.example.engine.AioCreationCatalog.resolve(rawKind)
    val classified = ArtifactClassifier.classify(
        title = title,
        rawKind = rawKind,
        arkCategory = resolvedArk,
        fileNameOrExt = cleanLang,
        partialSource = partialBody
    )
    val pct = estimateDraftProgressPercent(partialBody.length)
    val lifecycle = when {
        classified.category == ArtifactCategory.GENERAL_AIO && partialBody.length < 180 -> ThumbnailLifecycleState.GENERAL
        classified.category == ArtifactCategory.GENERAL_AIO -> ThumbnailLifecycleState.CLASSIFYING
        pct < 40 -> ThumbnailLifecycleState.CATEGORY_ASSIGNED
        else -> ThumbnailLifecycleState.PROVISIONAL
    }

    val kindLabel = if (classified.category != ArtifactCategory.GENERAL_AIO) {
        classified.category.badge
    } else if (cleanLang == "aio-ark" || cleanLang == "aio") {
        "AIO"
    } else {
        cleanLang.uppercase().ifBlank { "DRAFT" }
    }

    return StreamingDraftInfo(
        title = title,
        kindLabel = kindLabel,
        progressPercent = pct,
        category = classified.category,
        lifecycleState = lifecycle
    )
}

/**
 * Category-Specific Creation Preview Card rendered during artifact generation.
 * Replaces dot-matrix animations with the matched art-directed category thumbnail composition,
 * a gentle angled surface shine sweep, and a restrained frosted progress pill.
 */
@Composable
fun DotMatrixDraftCard(
    progressPercent: Int,
    draftTitle: String = "Making your creation",
    kindLabel: String = "DRAFT",
    isFinalizing: Boolean = false,
    isVerifying: Boolean = false,
    modifier: Modifier = Modifier,
    categoryHint: ArtifactCategory? = null,
    lifecycleHint: ThumbnailLifecycleState? = null
) {
    val tokens = LocalAioVisualTokens.current
    val resolvedCategory = remember(categoryHint, kindLabel, draftTitle) {
        categoryHint ?: ArtifactClassifier.classify(title = draftTitle, rawKind = kindLabel).category
    }
    val resolvedState = remember(lifecycleHint, isVerifying, isFinalizing, resolvedCategory, progressPercent) {
        when {
            lifecycleHint != null -> lifecycleHint
            isVerifying -> ThumbnailLifecycleState.REGENERATING
            isFinalizing -> ThumbnailLifecycleState.FINAL
            resolvedCategory == ArtifactCategory.GENERAL_AIO && progressPercent < 25 -> ThumbnailLifecycleState.GENERAL
            resolvedCategory == ArtifactCategory.GENERAL_AIO -> ThumbnailLifecycleState.CLASSIFYING
            progressPercent < 40 -> ThumbnailLifecycleState.CATEGORY_ASSIGNED
            else -> ThumbnailLifecycleState.PROVISIONAL
        }
    }

    val spec = remember(resolvedCategory, resolvedState) {
        ThumbnailRegistry.specFor(resolvedCategory, resolvedState)
    }

    val shape = RoundedCornerShape(24.dp)
    val borderColor = if (tokens.isDark) {
        Color.White.copy(alpha = 0.14f)
    } else {
        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)
    }

    val headline = when {
        isVerifying -> "Inspecting & verifying render…"
        isFinalizing -> "Finishing creation…"
        resolvedState == ThumbnailLifecycleState.GENERAL -> "Starting creation…"
        resolvedState == ThumbnailLifecycleState.CLASSIFYING -> "Composing direction…"
        else -> "Building ${resolvedCategory.label.lowercase()}…"
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .widthIn(max = 420.dp)
            .testTag("creation_draft_card"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = headline,
                style = MaterialTheme.typography.titleMedium,
                fontFamily = SpaceGroteskFamily,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Surface(
                color = spec.accent.copy(alpha = if (tokens.isDark) 0.18f else 0.12f),
                shape = RoundedCornerShape(999.dp)
            ) {
                Text(
                    text = if (draftTitle.isNotBlank() && draftTitle != "Making your creation") {
                        "${resolvedCategory.badge} · ${draftTitle.take(18)}"
                    } else {
                        resolvedCategory.badge
                    },
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 10.sp,
                    color = spec.accent,
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                )
            }
        }

        Surface(
            color = spec.bgStart,
            shape = shape,
            border = BorderStroke(1.dp, borderColor),
            shadowElevation = if (tokens.isDark) 8.dp else 3.dp,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 10f)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(shape)
                    .subtleCardShine(seedKey = "$draftTitle-$kindLabel", isOnScreen = true)
            ) {
                ThumbnailRenderer(
                    category = resolvedCategory,
                    lifecycleState = resolvedState,
                    seedKey = draftTitle,
                    modifier = Modifier.fillMaxSize()
                )

                // Restrained progress indicator bar along bottom edge
                LinearProgressIndicator(
                    progress = { (progressPercent.coerceIn(1, 100) / 100f) },
                    color = spec.accent,
                    trackColor = Color.White.copy(alpha = 0.14f),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp)
                )

                // Frosted lifecycle/progress badge in bottom-right above track
                androidx.compose.animation.AnimatedVisibility(
                    visible = true,
                    enter = fadeIn(),
                    exit = fadeOut(),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 14.dp, bottom = 24.dp)
                ) {
                    Surface(
                        color = Color(0xCC0A101D),
                        border = BorderStroke(1.dp, spec.accent.copy(alpha = 0.40f)),
                        shape = RoundedCornerShape(999.dp),
                        modifier = Modifier.testTag("creation_draft_progress_pill")
                    ) {
                        Text(
                            text = when {
                                isVerifying -> "VERIFYING"
                                isFinalizing -> "READY"
                                else -> "${progressPercent.coerceIn(1, 99)}%"
                            },
                            fontFamily = JetBrainsMonoFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 11.sp,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 4.dp)
                        )
                    }
                }
            }
        }
    }
}
