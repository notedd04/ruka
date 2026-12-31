package com.example.ui.components

import android.media.AudioAttributes
import android.media.MediaPlayer
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BrokenImage
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import com.example.core.AioContainer
import com.example.gemini.protocol.GeminiMediaItem
import java.io.File
import java.io.FileInputStream
import kotlinx.coroutines.launch

/**
 * Inline media player card backed by the authenticated loopback proxy with explicit
 * Fetch failed — Retry states for both images and audio.
 */
@Composable
fun GeminiMediaPlayerCard(
    accountId: String,
    item: GeminiMediaItem,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val container = remember(context) { AioContainer.getInstance(context) }
    val scope = rememberCoroutineScope()
    var isSaving by remember { mutableStateOf(false) }
    var savedLabel by remember { mutableStateOf<String?>(null) }
    var retryNonce by remember { mutableIntStateOf(0) }

    val normalizedItemUrl = remember(item.url) {
        com.example.gemini.protocol.GeminiTextSanitizer.normalizeCandidateMediaUrl(item.url)
    }
    var resolvedImageFile by remember(accountId, item.id, normalizedItemUrl, retryNonce) { mutableStateOf<File?>(null) }
    var imageLoadFailed by remember(accountId, item.id, normalizedItemUrl, retryNonce) { mutableStateOf(false) }
    var imageErrorDetail by remember(accountId, item.id, normalizedItemUrl, retryNonce) { mutableStateOf<String?>(null) }

    if (item.kind == com.example.gemini.protocol.GeminiMediaKind.IMAGE) {
        androidx.compose.runtime.LaunchedEffect(accountId, item.id, normalizedItemUrl, retryNonce) {
            imageLoadFailed = false
            imageErrorDetail = null
            val u = normalizedItemUrl.trim()
            if (u.isBlank()) {
                imageLoadFailed = true
                imageErrorDetail = "Missing image link"
                return@LaunchedEffect
            }
            val res = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                runCatching {
                    when {
                        u.startsWith("aio-media://") || u.startsWith("file://") || u.startsWith("/") -> {
                            val path = when {
                                u.startsWith("aio-media://") -> u.removePrefix("aio-media://")
                                u.startsWith("file://") -> android.net.Uri.parse(u).path.orEmpty()
                                else -> u
                            }
                            val file = File(path)
                            if (!file.exists() || file.length() <= 0L) error("Image file unavailable")
                            file
                        }
                        else -> container.localMediaProxy.ensureMediaCached(
                            accountId = accountId,
                            item = item.copy(url = u),
                            forceRefresh = retryNonce > 0
                        ).getOrThrow()
                    }
                }
            }
            res.onSuccess { f ->
                resolvedImageFile = f
                imageLoadFailed = false
            }.onFailure { err ->
                resolvedImageFile = null
                imageLoadFailed = true
                imageErrorDetail = err.message?.take(60)
            }
        }

        Surface(
            modifier = modifier
                .fillMaxWidth()
                .testTag("gemini_media_image_card"),
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                val activeFile = resolvedImageFile
                if (imageLoadFailed) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(180.dp)
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                            .padding(16.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            Icons.Outlined.BrokenImage,
                            contentDescription = "Image fetch failed",
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(28.dp)
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "Fetch failed — tap Retry",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (!imageErrorDetail.isNullOrBlank()) {
                            Text(
                                text = imageErrorDetail.orEmpty(),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        TextButton(
                            onClick = { retryNonce++ },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("gemini_media_image_retry_btn")
                        ) {
                            Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Retry")
                        }
                    }
                } else if (activeFile == null) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(220.dp)
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 2.5.dp)
                    }
                } else {
                    val imageRequest = remember(context, activeFile.absolutePath, retryNonce) {
                        ImageRequest.Builder(context)
                            .data(activeFile)
                            .memoryCacheKey("${activeFile.absolutePath}#r$retryNonce")
                            .crossfade(true)
                            .build()
                    }
                    SubcomposeAsyncImage(
                        model = imageRequest,
                        contentDescription = item.title.ifBlank { "Generated image" },
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(220.dp),
                        loading = {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(220.dp)
                                    .background(MaterialTheme.colorScheme.surfaceVariant),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 2.5.dp)
                            }
                        },
                        error = {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(180.dp)
                                    .background(MaterialTheme.colorScheme.surfaceVariant)
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.Center,
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Icon(
                                    Icons.Outlined.BrokenImage,
                                    contentDescription = "Image decode failed",
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(28.dp)
                                )
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = "Fetch failed — tap Retry",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(Modifier.height(4.dp))
                                TextButton(
                                    onClick = { retryNonce++ },
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .defaultMinSize(minHeight = 48.dp)
                                        .testTag("gemini_media_image_retry_btn")
                                ) {
                                    Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Retry")
                                }
                            }
                        }
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = item.title.ifBlank { "Generated image" },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedButton(
                        enabled = !isSaving,
                        onClick = {
                            isSaving = true
                            scope.launch {
                                val res = container.localMediaProxy.saveMediaToProjectOrDownloads(
                                    accountId = accountId,
                                    item = item
                                )
                                isSaving = false
                                res.onSuccess {
                                    savedLabel = "Saved"
                                    Toast.makeText(context, "Saved image", Toast.LENGTH_SHORT).show()
                                }.onFailure {
                                    Toast.makeText(context, "Save failed: ${it.message}", Toast.LENGTH_SHORT).show()
                                }
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("gemini_media_image_save_btn")
                    ) {
                        Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(savedLabel ?: if (isSaving) "Saving…" else "Save")
                    }
                }
            }
        }
        return
    }

    val safeCoverUrl = remember(item.coverArtUrl, normalizedItemUrl) {
        val rawCover = com.example.gemini.protocol.GeminiTextSanitizer.normalizeCandidateMediaUrl(item.coverArtUrl)
        val path = rawCover.lowercase().substringBefore('?').substringBefore('#')
        val isAudioExt = path.endsWith(".mp3") || path.endsWith(".m4a") || path.endsWith(".wav") ||
            path.endsWith(".ogg") || path.endsWith(".aac") || path.endsWith(".flac")
        if (rawCover.isBlank() || rawCover == normalizedItemUrl || isAudioExt) "" else rawCover
    }
    var resolvedCoverFile by remember(accountId, item.id, safeCoverUrl, retryNonce) { mutableStateOf<File?>(null) }
    androidx.compose.runtime.LaunchedEffect(accountId, item.id, safeCoverUrl, retryNonce) {
        if (safeCoverUrl.isBlank()) {
            resolvedCoverFile = null
            return@LaunchedEffect
        }
        val res = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            container.localMediaProxy.ensureMediaCached(
                accountId = accountId,
                item = com.example.gemini.protocol.GeminiMediaItem(
                    id = "cover_${item.id}",
                    kind = com.example.gemini.protocol.GeminiMediaKind.IMAGE,
                    url = safeCoverUrl,
                    mimeType = "image/png",
                    title = item.title
                ),
                forceRefresh = retryNonce > 0
            )
        }
        resolvedCoverFile = res.getOrNull()
    }

    var isPlaying by remember { mutableStateOf(false) }
    var isBuffering by remember { mutableStateOf(false) }
    var audioFailed by remember { mutableStateOf(false) }
    var audioErrorDetail by remember { mutableStateOf<String?>(null) }
    var positionMs by remember { mutableIntStateOf(0) }
    var durationMs by remember { mutableIntStateOf(0) }
    val playerHolder = remember { mutableStateOf<MediaPlayer?>(null) }

    fun releasePlayer() {
        val mp = playerHolder.value
        playerHolder.value = null
        if (mp != null) {
            runCatching { mp.reset() }
            runCatching { mp.release() }
        }
        isPlaying = false
    }

    DisposableEffect(accountId, item.id, normalizedItemUrl) {
        onDispose {
            releasePlayer()
        }
    }

    androidx.compose.runtime.LaunchedEffect(isPlaying, playerHolder.value) {
        while (isPlaying) {
            val mp = playerHolder.value ?: break
            val cur = runCatching { mp.currentPosition.coerceAtLeast(0) }.getOrNull()
            val dur = runCatching { mp.duration.coerceAtLeast(0) }.getOrNull()
            if (cur != null) positionMs = cur
            if (dur != null && dur > 0) durationMs = dur
            kotlinx.coroutines.delay(250L)
        }
    }

    fun formatMs(ms: Int): String {
        val totalSec = (ms / 1000).coerceAtLeast(0)
        return String.format(java.util.Locale.US, "%d:%02d", totalSec / 60, totalSec % 60)
    }

    fun startPlayback(forceRecache: Boolean = false) {
        val current = playerHolder.value
        if (!forceRecache && current != null && isPlaying) {
            runCatching { current.pause() }
            isPlaying = false
            return
        }
        if (!forceRecache && current != null && !audioFailed) {
            val resumed = runCatching { current.start() }.isSuccess
            if (resumed) {
                isPlaying = true
                return
            }
        }
        releasePlayer()
        audioFailed = false
        audioErrorDetail = null
        isBuffering = true
        positionMs = 0

        scope.launch {
            val sourceResult = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                runCatching {
                    val u = normalizedItemUrl.trim()
                    when {
                        u.startsWith("aio-audio://") || u.startsWith("file://") || u.startsWith("/") -> {
                            val path = when {
                                u.startsWith("aio-audio://") -> u.removePrefix("aio-audio://")
                                u.startsWith("file://") -> android.net.Uri.parse(u).path.orEmpty()
                                else -> u
                            }
                            val file = File(path)
                            if (!file.exists() || file.length() <= 0L) error("Audio file unavailable")
                            file
                        }
                        u.isBlank() -> error("Empty audio source")
                        else -> container.localMediaProxy.ensureMediaCached(
                            accountId = accountId,
                            item = item.copy(url = u),
                            forceRefresh = forceRecache
                        ).getOrThrow()
                    }
                }
            }

            val cachedFile = sourceResult.getOrNull()
            if (cachedFile == null || !cachedFile.exists() || cachedFile.length() <= 0L) {
                isBuffering = false
                isPlaying = false
                audioFailed = true
                audioErrorDetail = sourceResult.exceptionOrNull()?.message?.take(48)
                return@launch
            }

            val mp = MediaPlayer()
            try {
                mp.setAudioAttributes(
                    AudioAttributes.Builder()
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .build()
                )
                runCatching {
                    mp.setDataSource(cachedFile.absolutePath)
                }.getOrElse {
                    FileInputStream(cachedFile).use { fis ->
                        mp.setDataSource(fis.fd)
                    }
                }
                mp.setOnPreparedListener { prepared ->
                    isBuffering = false
                    audioFailed = false
                    durationMs = runCatching { prepared.duration.coerceAtLeast(0) }.getOrDefault(0)
                    val started = runCatching { prepared.start() }.isSuccess
                    isPlaying = started
                    if (!started) audioFailed = true
                }
                mp.setOnCompletionListener {
                    isPlaying = false
                    positionMs = 0
                }
                mp.setOnErrorListener { _, _, _ ->
                    isBuffering = false
                    isPlaying = false
                    audioFailed = true
                    true
                }
                playerHolder.value = mp
                mp.prepareAsync()
            } catch (_: Throwable) {
                runCatching { mp.reset() }
                runCatching { mp.release() }
                playerHolder.value = null
                isBuffering = false
                isPlaying = false
                audioFailed = true
            }
        }
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("gemini_media_audio_card"),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, if (audioFailed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(52.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    if (resolvedCoverFile != null) {
                        SubcomposeAsyncImage(
                            model = resolvedCoverFile,
                            contentDescription = "Cover art",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(52.dp),
                            error = {
                                Icon(
                                    Icons.Outlined.MusicNote,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                        )
                    } else {
                        Icon(
                            Icons.Outlined.MusicNote,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.title.ifBlank { item.kind.name.lowercase().replaceFirstChar { it.uppercase() } },
                        style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = when {
                            audioFailed -> audioErrorDetail?.let { "Failed: $it" } ?: "Fetch failed — tap Retry"
                            isBuffering -> "Buffering audio…"
                            durationMs > 0 -> "${formatMs(positionMs)} / ${formatMs(durationMs)}"
                            savedLabel != null -> savedLabel.orEmpty()
                            else -> "Tap Play to listen · Save to keep"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (audioFailed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                IconButton(
                    onClick = {
                        if (audioFailed) {
                            retryNonce++
                            startPlayback(forceRecache = true)
                        } else {
                            startPlayback(forceRecache = false)
                        }
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (audioFailed) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.primaryContainer)
                        .testTag("gemini_media_audio_play_retry_btn")
                ) {
                    if (isBuffering) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(
                            when {
                                audioFailed -> Icons.Outlined.Refresh
                                isPlaying -> Icons.Outlined.Pause
                                else -> Icons.Outlined.PlayArrow
                            },
                            contentDescription = when {
                                audioFailed -> "Retry audio"
                                isPlaying -> "Pause"
                                else -> "Play"
                            },
                            tint = if (audioFailed) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }

                IconButton(
                    enabled = !isSaving,
                    onClick = {
                        isSaving = true
                        scope.launch {
                            val res = container.localMediaProxy.saveMediaToProjectOrDownloads(
                                accountId = accountId,
                                item = item
                            )
                            isSaving = false
                            res.onSuccess {
                                savedLabel = "Saved"
                                Toast.makeText(context, "Saved audio", Toast.LENGTH_SHORT).show()
                            }.onFailure {
                                Toast.makeText(context, "Save failed: ${it.message}", Toast.LENGTH_SHORT).show()
                            }
                        }
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("gemini_media_audio_save_btn")
                ) {
                    Icon(
                        Icons.Outlined.Download,
                        contentDescription = "Save audio",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (durationMs > 0) {
                androidx.compose.material3.Slider(
                    value = positionMs.toFloat().coerceIn(0f, durationMs.toFloat()),
                    onValueChange = { target ->
                        val clamped = target.toInt().coerceIn(0, durationMs)
                        positionMs = clamped
                        runCatching { playerHolder.value?.seekTo(clamped) }
                    },
                    valueRange = 0f..durationMs.toFloat().coerceAtLeast(1f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(24.dp)
                        .testTag("gemini_media_audio_seek_slider")
                )
            }
        }
    }
}
