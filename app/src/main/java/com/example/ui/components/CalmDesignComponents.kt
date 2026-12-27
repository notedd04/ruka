package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * Legacy-compatible aliases delegating directly to canonical DesignSystem primitives
 * (eliminating duplicated layout/card/badge logic across settings sub-screens).
 */
enum class CalmBadgeTone {
    NEUTRAL,
    ACCENT,
    SUCCESS,
    WARNING,
    ERROR;

    fun toAioTone(): AioBadgeTone = when (this) {
        NEUTRAL -> AioBadgeTone.NEUTRAL
        ACCENT -> AioBadgeTone.ACCENT
        SUCCESS -> AioBadgeTone.POSITIVE
        WARNING -> AioBadgeTone.WARNING
        ERROR -> AioBadgeTone.DANGER
    }
}

@Composable
fun CalmSectionLabel(
    text: String,
    modifier: Modifier = Modifier
) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 8.dp),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
    )
}

@Composable
fun CalmSettingsGroup(
    modifier: Modifier = Modifier,
    header: String? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    AioSettingsGroup(
        title = header,
        modifier = modifier.padding(horizontal = 16.dp),
        content = content
    )
}

@Composable
fun CalmRowDivider(modifier: Modifier = Modifier) {
    AioGroupDivider()
}

@Composable
fun CalmSettingsRow(
    title: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    subtitle: String? = null,
    value: String? = null,
    badgeText: String? = null,
    badgeTone: CalmBadgeTone = CalmBadgeTone.NEUTRAL,
    showChevron: Boolean = false,
    destructive: Boolean = false,
    enabled: Boolean = true,
    trailing: (@Composable () -> Unit)? = null,
    testTag: String? = null,
    onClick: (() -> Unit)? = null
) {
    if (trailing == null && enabled) {
        AioSettingsRow(
            title = title,
            subtitle = subtitle,
            value = value,
            badgeText = badgeText,
            badgeTone = badgeTone.toAioTone(),
            icon = icon,
            destructive = destructive,
            showChevron = showChevron,
            testTag = testTag,
            onClick = onClick
        )
        return
    }

    val contentAlpha = if (enabled) 1f else 0.5f
    val titleColor = if (destructive) {
        MaterialTheme.colorScheme.error.copy(alpha = contentAlpha)
    } else {
        MaterialTheme.colorScheme.onSurface.copy(alpha = contentAlpha)
    }
    val iconColor = if (destructive) {
        MaterialTheme.colorScheme.error.copy(alpha = contentAlpha)
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = contentAlpha)
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 56.dp)
            .let { if (testTag != null) it.testTag(testTag) else it }
            .let { if (onClick != null && enabled) it.clickable(onClick = onClick) else it }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconColor,
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(12.dp))
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                color = titleColor,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = contentAlpha),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (!value.isNullOrBlank()) {
            Spacer(Modifier.width(10.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = contentAlpha),
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (!badgeText.isNullOrBlank()) {
            Spacer(Modifier.width(10.dp))
            AioStatusBadge(text = badgeText, tone = badgeTone.toAioTone())
        }
        if (trailing != null) {
            Spacer(Modifier.width(8.dp))
            trailing()
        }
        if (showChevron) {
            Spacer(Modifier.width(6.dp))
            Icon(
                imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
fun CalmDangerRow(
    title: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    subtitle: String? = null,
    testTag: String? = null,
    onClick: () -> Unit
) {
    AioSettingsRow(
        title = title,
        icon = icon,
        subtitle = subtitle,
        destructive = true,
        showChevron = false,
        testTag = testTag,
        onClick = onClick
    )
}

@Composable
fun CalmStatusBadge(
    text: String,
    tone: CalmBadgeTone = CalmBadgeTone.NEUTRAL,
    modifier: Modifier = Modifier
) {
    AioStatusBadge(text = text, tone = tone.toAioTone(), modifier = modifier)
}

@Composable
fun CalmEmptyState(
    heading: String,
    body: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    actionTestTag: String? = null
) {
    AioEmptyState(
        icon = icon ?: Icons.AutoMirrored.Outlined.KeyboardArrowRight,
        heading = heading,
        sentence = body,
        actionLabel = actionLabel,
        onAction = onAction,
        modifier = if (actionTestTag != null) modifier.testTag(actionTestTag) else modifier
    )
}

@Composable
fun CalmErrorCard(
    heading: String,
    body: String,
    primaryActionLabel: String,
    onPrimaryAction: () -> Unit,
    modifier: Modifier = Modifier,
    secondaryActionLabel: String? = null,
    onSecondaryAction: (() -> Unit)? = null,
    tertiaryActionLabel: String? = null,
    onTertiaryAction: (() -> Unit)? = null,
    testTag: String? = null
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .let { if (testTag != null) it.testTag(testTag) else it },
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = heading,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = body,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(4.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AioPrimaryButton(text = primaryActionLabel, onClick = onPrimaryAction)
                if (!secondaryActionLabel.isNullOrBlank() && onSecondaryAction != null) {
                    AioSecondaryButton(text = secondaryActionLabel, onClick = onSecondaryAction)
                }
                if (!tertiaryActionLabel.isNullOrBlank() && onTertiaryAction != null) {
                    TextButton(
                        onClick = onTertiaryAction,
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    ) {
                        Text(tertiaryActionLabel, maxLines = 1, softWrap = false)
                    }
                }
            }
        }
    }
}

@Composable
fun CalmConfirmationDialog(
    title: String,
    body: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    destructive: Boolean = false,
    dismissLabel: String = "Cancel"
) {
    AioConfirmDialog(
        title = title,
        message = body,
        confirmLabel = confirmLabel,
        dismissLabel = dismissLabel,
        destructive = destructive,
        onConfirm = onConfirm,
        onDismiss = onDismiss
    )
}
