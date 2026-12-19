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
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.core.AioContainer
import com.example.gemini.protocol.GeminiMediaItem
import kotlinx.coroutines.launch

/**
 * Lyria-style inline media player card (Spec v2 Section 7.1):
 * - Streams through the local cookie-injecting loopback proxy so playback starts before full download.
 * - Nothing is written permanently until the user taps Save.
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

    val proxiedUrl = remember(accountId, item.url) {
        if (accountId.isNotBlank() && item.url.startsWith("https://")) {
            container.geminiMediaProxy.buildProxyUrl(accountId, item.url)
        } else {
            item.url
        }
    }

    if (item.mediaKind == "image") {
        Surface(
            modifier = modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                AsyncImage(
                    model = proxiedUrl,
                    contentDescription = item.title.ifBlank { "Generated image" },
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(220.dp)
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
                                val res = container.geminiMediaProxy.saveMediaPermanently(
                                    accountId = accountId,
                                    remoteUrl = item.url,
                                    suggestedName = "gemini_${System.currentTimeMillis()}.png"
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
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    ) {
                        Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(16.dp))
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
    val playerHolder = remember { mutableStateOf<MediaPlayer?>(null) }

    DisposableEffect(proxiedUrl) {
        onDispose {
            runCatching {
                playerHolder.value?.stop()
                playerHolder.value?.release()
            }
            playerHolder.value = null
        }
    }

    fun togglePlayback() {
        val current = playerHolder.value
        if (current != null && isPlaying) {
            runCatching { current.pause() }
            isPlaying = false
            return
        }
        if (current != null) {
            runCatching { current.start() }
            isPlaying = true
            return
        }
        isBuffering = true
        val mp = MediaPlayer().apply {
            setAudioAttributes(
                AudioAttributes.Builder()
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .build()
            )
            setDataSource(proxiedUrl)
            setOnPreparedListener {
                isBuffering = false
                it.start()
                isPlaying = true
            }
            setOnCompletionListener {
                isPlaying = false
            }
            setOnErrorListener { _, _, _ ->
                isBuffering = false
                isPlaying = false
                Toast.makeText(context, "Could not stream this audio clip.", Toast.LENGTH_SHORT).show()
                true
            }
            prepareAsync()
        }
        playerHolder.value = mp
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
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
                        Icons.Rounded.MusicNote,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.title.ifBlank { item.mediaKind.replaceFirstChar { it.uppercase() } },
                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = savedLabel ?: "Stream only · tap Save to keep",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            IconButton(
                onClick = ::togglePlayback,
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer)
            ) {
                if (isBuffering) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                } else {
                    Icon(
                        if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (isPlaying) "Pause" else "Play",
                        tint = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }

            IconButton(
                enabled = !isSaving,
                onClick = {
                    isSaving = true
                    scope.launch {
                        val res = container.geminiMediaProxy.saveMediaPermanently(
                            accountId = accountId,
                            remoteUrl = item.url,
                            suggestedName = "gemini_${System.currentTimeMillis()}.mp3"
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
                modifier = Modifier.size(48.dp)
            ) {
                Icon(
                    Icons.Rounded.Download,
                    contentDescription = "Save audio",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
