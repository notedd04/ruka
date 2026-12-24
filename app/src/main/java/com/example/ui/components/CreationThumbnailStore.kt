package com.example.ui.components

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.GameWindowActivity
import com.example.engine.CreationCategory
import com.example.engine.CreationLibraryHelper
import com.example.engine.CreationProject
import com.example.engine.LegacyHtmlNormalizer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.io.FileOutputStream

data class CoverPalette(
    val primary: Color,
    val secondary: Color,
    val accent: Color
)

/**
 * Local file cache & revision broadcaster for saved creation thumbnails and HTML snapshots.
 */
object CreationThumbnailStore {
    private val _thumbnailRevision = MutableStateFlow(0)
    val thumbnailRevision: StateFlow<Int> = _thumbnailRevision.asStateFlow()

    fun contentHash(html: String): String = CreationLibraryHelper.sha256Short(html)

    private fun storeDir(context: Context): File =
        File(context.filesDir, "creation_thumbs").apply { mkdirs() }

    fun thumbFile(context: Context, hash: String): File =
        File(storeDir(context), "${hash.replace(Regex("[^a-zA-Z0-9_-]"), "_")}.png")

    fun htmlFile(context: Context, hash: String): File =
        File(storeDir(context), "${hash.replace(Regex("[^a-zA-Z0-9_-]"), "_")}.html")

    fun notifyThumbnailUpdated(hash: String) {
        _thumbnailRevision.value = _thumbnailRevision.value + 1
    }
}

fun extractPaletteFromHtml(html: String, category: CreationCategory): CoverPalette {
    val hexColors = Regex("#([0-9a-fA-F]{6})").findAll(html)
        .mapNotNull { m -> runCatching { Color(android.graphics.Color.parseColor("#${m.groupValues[1]}")) }.getOrNull() }
        .take(3)
        .toList()
    if (hexColors.size >= 2) {
        return CoverPalette(
            primary = hexColors[0],
            secondary = hexColors[1],
            accent = hexColors.getOrElse(2) { hexColors[1] }
        )
    }
    return when (category) {
        CreationCategory.GAME, CreationCategory.OPEN_WORLD -> CoverPalette(Color(0xFF1E293B), Color(0xFF0F172A), Color(0xFF38BDF8))
        CreationCategory.MUSIC_PLAYER -> CoverPalette(Color(0xFF312E81), Color(0xFF1E1B4B), Color(0xFFA78BFA))
        CreationCategory.MOTION_GRAPHIC -> CoverPalette(Color(0xFF164E63), Color(0xFF083344), Color(0xFF22D3EE))
        else -> CoverPalette(Color(0xFF27272A), Color(0xFF18181B), Color(0xFF94A3B8))
    }
}

@Composable
fun ProceduralCoverArt(
    title: String,
    category: CreationCategory,
    palette: CoverPalette,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier.background(
            Brush.linearGradient(listOf(palette.primary, palette.secondary))
        ),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = category.label.uppercase(),
                style = MaterialTheme.typography.labelSmall,
                color = palette.accent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = title.ifBlank { category.label },
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = Color.White,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun LegacyCreationCard(
    project: CreationProject,
    isStarred: Boolean,
    rawSource: String,
    onToggleStar: ((contentHash: String, title: String, rawSource: String) -> Unit)? = null
) {
    val context = LocalContext.current
    val hash = CreationThumbnailStore.contentHash(project.htmlContent)
    val isMotion = project.category == CreationCategory.MOTION_GRAPHIC ||
        LegacyHtmlNormalizer.isMotionStageHtml(project.htmlContent, project.category)
    val actionLabel = if (isMotion) "Watch" else "Open"
    val subtitleText = when {
        isMotion -> "Animation · Motion Stage"
        project.category == CreationCategory.GAME || project.category == CreationCategory.OPEN_WORLD -> "${project.category.label} · Interactive"
        else -> "${project.category.label} · Preview"
    }
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .testTag("legacy_creation_card_$hash")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .clickable {
                    runCatching {
                        val htmlFile = CreationThumbnailStore.htmlFile(context, hash)
                        FileOutputStream(htmlFile).use { it.write(project.htmlContent.toByteArray(Charsets.UTF_8)) }
                        val intent = Intent(context, GameWindowActivity::class.java).apply {
                            data = Uri.parse("aio://app/$hash")
                            putExtra("EXTRA_GAME_PATH", htmlFile.absolutePath)
                            putExtra("EXTRA_GAME_TITLE", project.title)
                            putExtra(
                                "EXTRA_ARTIFACT_CATEGORY",
                                if (isMotion) ArtifactCategory.ANIMATION_MOTION.name else project.category.name
                            )
                        }
                        context.startActivity(intent)
                    }
                }
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.size(36.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Outlined.PlayArrow,
                        contentDescription = "$actionLabel ${project.title}",
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = project.title.ifBlank { if (isMotion) "Animation" else project.category.label },
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitleText,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f),
                shape = RoundedCornerShape(999.dp)
            ) {
                Text(
                    text = actionLabel,
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                )
            }
            if (onToggleStar != null) {
                IconButton(
                    onClick = { onToggleStar(hash, project.title, rawSource) },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("legacy_creation_star_$hash")
                ) {
                    Icon(
                        imageVector = if (isStarred) Icons.Rounded.Star else Icons.Outlined.StarBorder,
                        contentDescription = if (isStarred) "Unstar creation" else "Star creation",
                        tint = if (isStarred) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}
