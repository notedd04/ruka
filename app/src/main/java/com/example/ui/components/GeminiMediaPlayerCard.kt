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

    val proxiedUrl = remember(accountId, item.url, retryNonce) {
        val u = item.url
        val needsProxy = u.startsWith("https://") ||
            u.startsWith("aio-media-ref://") ||
            u.startsWith("http://127.0.0.1:") ||
            u.startsWith("http://localhost:") ||
            u.startsWith("data:")
        if (needsProxy) {
            container.localMediaProxy.registerPlayableUrl(accountId, item)
        } else {
            u
        }
    }

    if (item.kind == com.example.gemini.protocol.GeminiMediaKind.IMAGE) {
        Surface(
            modifier = modifier
                .fillMaxWidth()
                .testTag("gemini_media_image_card"),
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                val imageRequest = remember(context, proxiedUrl, retryNonce) {
                    ImageRequest.Builder(context)
                        .data(proxiedUrl)
                        .memoryCacheKey("${proxiedUrl}#r$retryNonce")
                        .diskCacheKey("${proxiedUrl}#r$retryNonce")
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

    var isPlaying by remember { mutableStateOf(false) }
    var isBuffering by remember { mutableStateOf(false) }
    var audioFailed by remember { mutableStateOf(false) }
    val playerHolder = remember { mutableStateOf<MediaPlayer?>(null) }

    fun releasePlayer() {
        val mp = playerHolder.value
        playerHolder.value = null
        if (mp != null) {
            runCatching { mp.reset() }
            runCatching { mp.release() }
        }
    }

    DisposableEffect(proxiedUrl) {
        onDispose {
            releasePlayer()
        }
    }

    fun togglePlayback(targetUrl: String = proxiedUrl) {
        val current = playerHolder.value
        if (current != null && isPlaying) {
            runCatching { current.pause() }
            isPlaying = false
            return
        }
        if (current != null && !audioFailed) {
            val resumed = runCatching { current.start() }.isSuccess
            if (resumed) {
                isPlaying = true
                return
            }
        }
        releasePlayer()
        audioFailed = false
        isBuffering = true
        val mp = MediaPlayer()
        var localFis: FileInputStream? = null
        try {
            mp.setAudioAttributes(
                AudioAttributes.Builder()
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .build()
            )
            when {
                targetUrl.startsWith("aio-audio://") || targetUrl.startsWith("file://") || targetUrl.startsWith("/") -> {
                    val path = when {
                        targetUrl.startsWith("aio-audio://") -> targetUrl.removePrefix("aio-audio://")
                        targetUrl.startsWith("file://") -> android.net.Uri.parse(targetUrl).path.orEmpty()
                        else -> targetUrl
                    }
                    val file = File(path)
                    if (!file.exists() || file.length() <= 0L) {
                        throw IllegalStateException("Audio file unavailable")
                    }
                    localFis = FileInputStream(file)
                    mp.setDataSource(localFis.fd)
                }
                targetUrl.isBlank() -> throw IllegalStateException("Empty audio source")
                else -> mp.setDataSource(targetUrl)
            }
            mp.setOnPreparedListener {
                runCatching { localFis?.close() }
                localFis = null
                isBuffering = false
                audioFailed = false
                val started = runCatching { it.start() }.isSuccess
                isPlaying = started
                if (!started) audioFailed = true
            }
            mp.setOnCompletionListener {
                isPlaying = false
            }
            mp.setOnErrorListener { _, _, _ ->
                runCatching { localFis?.close() }
                localFis = null
                isBuffering = false
                isPlaying = false
                audioFailed = true
                true
            }
            playerHolder.value = mp
            mp.prepareAsync()
        } catch (_: Throwable) {
            runCatching { localFis?.close() }
            runCatching { mp.reset() }
            runCatching { mp.release() }
            playerHolder.value = null
            isBuffering = false
            isPlaying = false
            audioFailed = true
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
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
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
                if (!item.coverArtUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = item.coverArtUrl,
                        contentDescription = "Cover art",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(52.dp)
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
                        audioFailed -> "Fetch failed — tap Retry"
                        savedLabel != null -> savedLabel.orEmpty()
                        else -> "Stream only · tap Save to keep"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (audioFailed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            IconButton(
                onClick = {
                    val target = if (audioFailed) {
                        val nextNonce = retryNonce + 1
                        retryNonce = nextNonce
                        releasePlayer()
                        audioFailed = false
                        val u = item.url
                        val needsProxy = u.startsWith("https://") ||
                            u.startsWith("aio-media-ref://") ||
                            u.startsWith("http://127.0.0.1:") ||
                            u.startsWith("http://localhost:") ||
                            u.startsWith("data:")
                        if (needsProxy) {
                            container.localMediaProxy.registerPlayableUrl(accountId, item)
                        } else {
                            u
                        }
                    } else {
                        proxiedUrl
                    }
                    togglePlayback(target)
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
    }
}
