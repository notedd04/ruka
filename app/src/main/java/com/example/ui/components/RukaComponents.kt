package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.SmartToy
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.R
import com.example.domain.model.AiProviderType
import com.example.domain.model.DiscordEmbedDraft
import com.example.ui.theme.DiscordBlurple
import com.example.ui.theme.DiscordCyan
import com.example.ui.theme.DiscordDanger
import com.example.ui.theme.DiscordObsidian
import com.example.ui.theme.DiscordOnline
import com.example.ui.theme.DiscordRail
import com.example.ui.theme.DiscordSurface
import com.example.ui.theme.DiscordSurfaceElevated
import com.example.ui.theme.DiscordTextMuted
import com.example.ui.theme.DiscordTextPrimary
import com.example.ui.theme.DiscordTextSecondary

@Composable
fun RukaTopHeader(
    title: String,
    onlineBotCount: Int,
    onOpenLogs: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = DiscordObsidian,
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box {
                Image(
                    painter = painterResource(id = R.drawable.img_ruka_avatar),
                    contentDescription = "Ruka avatar",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .border(1.5.dp, DiscordBlurple, CircleShape)
                )
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .align(Alignment.BottomEnd)
                        .clip(CircleShape)
                        .background(if (onlineBotCount > 0) DiscordOnline else DiscordTextMuted)
                        .border(2.dp, DiscordObsidian, CircleShape)
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = DiscordTextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )

            if (onlineBotCount > 0) {
                Surface(
                    color = DiscordOnline.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(999.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(DiscordOnline)
                        )
                        Text(
                            text = "$onlineBotCount Live",
                            style = MaterialTheme.typography.labelMedium,
                            color = DiscordOnline
                        )
                    }
                }
                Spacer(modifier = Modifier.width(6.dp))
            }

            IconButton(
                onClick = onOpenLogs,
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(DiscordSurface)
                    .testTag("top_open_logs_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.History,
                    contentDescription = "Activity Logs & Templates",
                    tint = DiscordTextSecondary,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
fun RukaField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    singleLine: Boolean = true,
    minLines: Int = 1,
    maxLines: Int = if (singleLine) 1 else 6,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null
) {
    Column(modifier = modifier.fillMaxWidth()) {
        if (label.isNotBlank()) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = DiscordTextSecondary,
                modifier = Modifier.padding(start = 2.dp, bottom = 5.dp)
            )
        }
        TextField(
            value = value,
            onValueChange = onValueChange,
            placeholder = if (placeholder.isNotBlank()) {
                { Text(placeholder, color = DiscordTextMuted) }
            } else null,
            leadingIcon = leadingIcon,
            trailingIcon = trailingIcon,
            singleLine = singleLine,
            minLines = minLines,
            maxLines = maxLines,
            visualTransformation = visualTransformation,
            shape = RoundedCornerShape(14.dp),
            colors = TextFieldDefaults.colors(
                focusedContainerColor = DiscordRail,
                unfocusedContainerColor = DiscordRail,
                disabledContainerColor = DiscordRail,
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
                disabledIndicatorColor = Color.Transparent,
                focusedTextColor = DiscordTextPrimary,
                unfocusedTextColor = DiscordTextPrimary,
                cursorColor = DiscordBlurple
            ),
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
fun RukaBannerToast(
    banner: Pair<String, Boolean>?,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = banner != null,
        enter = slideInVertically { -it } + fadeIn(),
        exit = slideOutVertically { -it } + fadeOut(),
        modifier = modifier
    ) {
        if (banner != null) {
            val (message, isError) = banner
            Surface(
                color = if (isError) DiscordDanger else DiscordSurfaceElevated,
                shape = RoundedCornerShape(14.dp),
                shadowElevation = 8.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .clickable(onClick = onDismiss)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = if (isError) Icons.Rounded.ErrorOutline else Icons.Rounded.CheckCircle,
                        contentDescription = if (isError) "Error" else "Success",
                        tint = if (isError) Color.White else DiscordOnline,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White,
                        modifier = Modifier.weight(1f),
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .size(32.dp)
                            .testTag("dismiss_banner_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Dismiss notification",
                            tint = Color.White.copy(alpha = 0.8f),
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun ProviderBadgeChip(
    provider: AiProviderType,
    modifier: Modifier = Modifier
) {
    val accent = Color(provider.accentColorHex)
    Surface(
        color = accent.copy(alpha = 0.16f),
        shape = RoundedCornerShape(8.dp),
        modifier = modifier
    ) {
        Text(
            text = provider.badge,
            style = MaterialTheme.typography.labelMedium,
            color = accent,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

@Composable
fun StatusPill(
    label: String,
    color: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        color = color.copy(alpha = 0.16f),
        shape = RoundedCornerShape(999.dp),
        modifier = modifier
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = color,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DiscordEmbedPreviewCard(
    draft: DiscordEmbedDraft,
    botDisplayName: String,
    botAvatarUrl: String? = null,
    modifier: Modifier = Modifier
) {
    val displayAuthor = draft.usernameOverride.ifBlank { botDisplayName.ifBlank { "Ruka" } }
    val avatarToUse = draft.avatarUrlOverride.ifBlank { botAvatarUrl.orEmpty() }
    val embedAccent = Color(0xFF000000 or (draft.colorInt.toLong() and 0xFFFFFF))

    Surface(
        color = DiscordSurfaceElevated,
        shape = RoundedCornerShape(16.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.Top
        ) {
            if (avatarToUse.isNotBlank()) {
                AsyncImage(
                    model = avatarToUse,
                    contentDescription = "Bot avatar preview",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(DiscordSurface)
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(DiscordBlurple),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SmartToy,
                        contentDescription = "Bot icon",
                        tint = Color.White,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = displayAuthor,
                        style = MaterialTheme.typography.titleMedium,
                        color = DiscordTextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Surface(
                        color = DiscordBlurple,
                        shape = RoundedCornerShape(4.dp)
                    ) {
                        Text(
                            text = "APP",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                        )
                    }
                    Text(
                        text = "Today at now",
                        style = MaterialTheme.typography.bodySmall,
                        color = DiscordTextMuted
                    )
                }

                if (draft.content.isNotBlank()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = draft.content,
                        style = MaterialTheme.typography.bodyMedium,
                        color = DiscordTextPrimary
                    )
                }

                val showEmbed = draft.hasEmbed && (
                    draft.title.isNotBlank() ||
                        draft.description.isNotBlank() ||
                        draft.authorName.isNotBlank() ||
                        draft.footerText.isNotBlank() ||
                        draft.imageUrl.isNotBlank() ||
                        draft.thumbnailUrl.isNotBlank() ||
                        draft.fields.isNotEmpty()
                    )

                if (showEmbed) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Surface(
                        color = DiscordSurface,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(IntrinsicSize.Min)
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(4.dp)
                                    .fillMaxHeight()
                                    .background(embedAccent)
                            )
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(12.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        if (draft.authorName.isNotBlank()) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                if (draft.authorIconUrl.isNotBlank()) {
                                                    AsyncImage(
                                                        model = draft.authorIconUrl,
                                                        contentDescription = "Author icon",
                                                        contentScale = ContentScale.Crop,
                                                        modifier = Modifier
                                                            .size(18.dp)
                                                            .clip(CircleShape)
                                                    )
                                                }
                                                Text(
                                                    text = draft.authorName,
                                                    style = MaterialTheme.typography.titleSmall,
                                                    color = DiscordTextPrimary
                                                )
                                            }
                                            Spacer(modifier = Modifier.height(4.dp))
                                        }
                                        if (draft.title.isNotBlank()) {
                                            Text(
                                                text = draft.title,
                                                style = MaterialTheme.typography.titleMedium,
                                                color = if (draft.url.isNotBlank()) DiscordCyan else DiscordTextPrimary
                                            )
                                        }
                                    }
                                    if (draft.thumbnailUrl.isNotBlank()) {
                                        Spacer(modifier = Modifier.width(10.dp))
                                        AsyncImage(
                                            model = draft.thumbnailUrl,
                                            contentDescription = "Embed thumbnail",
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier
                                                .size(56.dp)
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(DiscordRail)
                                        )
                                    }
                                }

                                if (draft.description.isNotBlank()) {
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = draft.description,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = DiscordTextSecondary
                                    )
                                }

                                val validFields = draft.fields.filter { it.name.isNotBlank() || it.value.isNotBlank() }
                                if (validFields.isNotEmpty()) {
                                    Spacer(modifier = Modifier.height(10.dp))
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        validFields.forEach { f ->
                                            Column(
                                                modifier = if (f.inline) Modifier.width(115.dp) else Modifier.fillMaxWidth()
                                            ) {
                                                Text(
                                                    text = f.name.ifBlank { "\u200B" },
                                                    style = MaterialTheme.typography.titleSmall,
                                                    color = DiscordTextPrimary
                                                )
                                                Text(
                                                    text = f.value.ifBlank { "\u200B" },
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = DiscordTextSecondary
                                                )
                                            }
                                        }
                                    }
                                }

                                if (draft.imageUrl.isNotBlank()) {
                                    Spacer(modifier = Modifier.height(10.dp))
                                    AsyncImage(
                                        model = draft.imageUrl,
                                        contentDescription = "Embed main image",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(140.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(DiscordRail)
                                    )
                                }

                                if (draft.footerText.isNotBlank() || draft.includeTimestamp) {
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        if (draft.footerIconUrl.isNotBlank()) {
                                            AsyncImage(
                                                model = draft.footerIconUrl,
                                                contentDescription = "Footer icon",
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier
                                                    .size(16.dp)
                                                    .clip(CircleShape)
                                            )
                                        }
                                        val footerLabel = buildString {
                                            if (draft.footerText.isNotBlank()) append(draft.footerText)
                                            if (draft.footerText.isNotBlank() && draft.includeTimestamp) append(" • ")
                                            if (draft.includeTimestamp) append("Today")
                                        }
                                        Text(
                                            text = footerLabel,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = DiscordTextMuted
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private val discordMarkdownRegex = Regex(
    """(\*\*[^*\n]+\*\*)|(`[^`\n]+`)|(\*[^*\n]+\*)|(https?://\S+)|(#[a-zA-Z0-9_-]{2,}|@(?:everyone|here|[a-zA-Z0-9_.-]{2,}))"""
)

fun formatDiscordMarkdown(
    raw: String,
    linkColor: Color = DiscordCyan,
    codeBackground: Color = DiscordRail
): AnnotatedString = buildAnnotatedString {
    var cursor = 0
    for (match in discordMarkdownRegex.findAll(raw)) {
        if (match.range.first > cursor) {
            append(raw.substring(cursor, match.range.first))
        }
        val token = match.value
        when {
            token.startsWith("**") && token.endsWith("**") && token.length > 4 -> {
                pushStyle(SpanStyle(fontWeight = FontWeight.Bold))
                append(token.substring(2, token.length - 2))
                pop()
            }
            token.startsWith("`") && token.endsWith("`") && token.length > 2 -> {
                pushStyle(
                    SpanStyle(
                        fontFamily = FontFamily.Monospace,
                        background = codeBackground,
                        color = DiscordTextPrimary
                    )
                )
                append(" ${token.substring(1, token.length - 1)} ")
                pop()
            }
            token.startsWith("*") && token.endsWith("*") && token.length > 2 -> {
                pushStyle(SpanStyle(fontStyle = FontStyle.Italic))
                append(token.substring(1, token.length - 1))
                pop()
            }
            token.startsWith("http://") || token.startsWith("https://") -> {
                pushStyle(
                    SpanStyle(
                        color = linkColor,
                        textDecoration = TextDecoration.Underline
                    )
                )
                append(token)
                pop()
            }
            token.startsWith("#") || token.startsWith("@") -> {
                pushStyle(
                    SpanStyle(
                        color = DiscordBlurple,
                        fontWeight = FontWeight.SemiBold,
                        background = DiscordBlurple.copy(alpha = 0.16f)
                    )
                )
                append(token)
                pop()
            }
            else -> append(token)
        }
        cursor = match.range.last + 1
    }
    if (cursor < raw.length) {
        append(raw.substring(cursor))
    }
}

