package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AttachMoney
import androidx.compose.ui.draw.clip
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import com.example.ai.CatalogModel
import com.example.ai.ProviderId
import com.example.ui.theme.LocalAioVisualTokens
import com.example.ui.theme.PaidGuardColor

/**
 * Syncs status & navigation bar icon luminance inside a Compose ModalBottomSheet / Dialog window
 * so 3-button nav icons never turn invisible dark-on-dark in dark mode.
 */
@Composable
fun SyncSheetSystemBars(isDark: Boolean) {
    val view = LocalView.current
    SideEffect {
        val window = (view.parent as? DialogWindowProvider)?.window ?: return@SideEffect
        val controller = WindowCompat.getInsetsController(window, view)
        controller.isAppearanceLightStatusBars = !isDark
        controller.isAppearanceLightNavigationBars = !isDark
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }
    }
}

@Composable
fun ProviderBadge(
    providerId: ProviderId,
    modifier: Modifier = Modifier
) {
    val containerColor = when (providerId) {
        ProviderId.GEMINI -> MaterialTheme.colorScheme.primaryContainer
        ProviderId.POLLINATIONS -> MaterialTheme.colorScheme.tertiaryContainer
        ProviderId.OPENROUTER, ProviderId.GROQ, ProviderId.CEREBRAS, ProviderId.CLOUDFLARE ->
            MaterialTheme.colorScheme.secondaryContainer
        else -> MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val contentColor = when (providerId) {
        ProviderId.GEMINI -> MaterialTheme.colorScheme.onPrimaryContainer
        ProviderId.POLLINATIONS -> MaterialTheme.colorScheme.onTertiaryContainer
        ProviderId.OPENROUTER, ProviderId.GROQ, ProviderId.CEREBRAS, ProviderId.CLOUDFLARE ->
            MaterialTheme.colorScheme.onSecondaryContainer
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Surface(
        color = containerColor,
        shape = RoundedCornerShape(6.dp),
        modifier = modifier
    ) {
        Text(
            text = providerId.id.uppercase(),
            style = MaterialTheme.typography.labelSmall,
            color = contentColor,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}

@Composable
fun FreeTierBadge(
    isFree: Boolean,
    pricingSummary: String,
    modifier: Modifier = Modifier
) {
    val tokens = LocalAioVisualTokens.current
    val tint = if (isFree) tokens.freeBadge else tokens.paidBadge
    Surface(
        color = tint.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, tint.copy(alpha = 0.42f)),
        shape = RoundedCornerShape(6.dp),
        modifier = modifier
    ) {
        Text(
            text = if (isFree) "FREE" else pricingSummary,
            style = MaterialTheme.typography.labelSmall,
            color = tint,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}

@Composable
fun ErrorBanner(
    message: String,
    onDismiss: (() -> Unit)? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Surface(
        color = MaterialTheme.colorScheme.error.copy(alpha = 0.12f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.35f)),
        shape = RoundedCornerShape(16.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.ErrorOutline,
                    contentDescription = "Error",
                    tint = MaterialTheme.colorScheme.error
                )
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                if (onDismiss != null) {
                    IconButton(onClick = onDismiss, modifier = Modifier.testTag("dismiss_error_button")) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = "Dismiss error",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            if (!actionLabel.isNullOrBlank() && onAction != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    OutlinedButton(
                        onClick = onAction,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier
                            .heightIn(min = 36.dp)
                            .testTag("error_banner_action_btn")
                    ) {
                        Text(
                            text = actionLabel,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun EmptyStudioState(
    icon: ImageVector,
    title: String,
    subtitle: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shape = RoundedCornerShape(12.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 28.dp, vertical = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.size(52.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(26.dp)
                    )
                }
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (actionLabel != null && onAction != null) {
                Spacer(Modifier.height(4.dp))
                OutlinedButton(
                    onClick = onAction,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier
                        .heightIn(min = 36.dp)
                        .testTag("empty_state_action_button")
                ) {
                    Text(actionLabel)
                }
            }
        }
    }
}

@Composable
fun PaidApprovalDialog(
    model: CatalogModel,
    actionDescription: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Outlined.AttachMoney,
                contentDescription = "Paid model confirmation",
                tint = PaidGuardColor
            )
        },
        title = { Text("Confirm Usage-Billed Model") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "${model.displayName} (${model.providerId.displayName}) is not marked free.",
                    style = MaterialTheme.typography.bodyMedium
                )
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Rate: ${model.pricingSummary}", style = MaterialTheme.typography.labelMedium)
                        Text("Task: $actionDescription", style = MaterialTheme.typography.bodySmall)
                    }
                }
                Text(
                    text = "AIO Mobile never falls back from free models to paid models silently.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("confirm_paid_model_button")
            ) {
                Text("Proceed")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("cancel_paid_model_button")
            ) {
                Text("Cancel")
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ModelPickerBottomSheet(
    catalog: List<CatalogModel>,
    selectedModelId: String,
    selectedProviderId: ProviderId,
    onSelectModel: (CatalogModel) -> Unit,
    onDismiss: () -> Unit,
    connectedProviderIds: Set<ProviderId> = setOf(ProviderId.GEMINI),
    geminiConnectionMode: com.example.data.local.GeminiConnectionMode = com.example.data.local.GeminiConnectionMode.GOOGLE_ACCOUNT,
    activeWebAccountLabel: String? = null
) {
    val tokens = LocalAioVisualTokens.current
    var query by remember { mutableStateOf("") }
    var freeOnly by remember { mutableStateOf(false) }
    var readyOnly by remember { mutableStateOf(false) }
    val isWebSession = geminiConnectionMode == com.example.data.local.GeminiConnectionMode.WEB_SESSION
    var webSessionOnly by remember(isWebSession) { mutableStateOf(isWebSession) }
    val validWebSessionModelIds = remember {
        setOf(
            "gemini-4-hydrogen",
            "gemini-2.5-flash",
            "gemini-2.5-pro",
            "gemini-3.0-pro",
            "gemini-deep-research"
        )
    }

    val filtered = remember(catalog, query, freeOnly, readyOnly, connectedProviderIds, isWebSession, webSessionOnly) {
        catalog.filter { m ->
            val passesGeminiWebCheck = if (isWebSession && m.providerId == ProviderId.GEMINI) {
                m.id in validWebSessionModelIds
            } else {
                true
            }
            val passesProviderScope = if (isWebSession && webSessionOnly) {
                m.providerId == ProviderId.GEMINI && m.id in validWebSessionModelIds
            } else {
                true
            }
            val passesReadyCheck = !readyOnly || (m.providerId in connectedProviderIds)

            passesGeminiWebCheck && passesProviderScope && passesReadyCheck && (!freeOnly || m.isFree) &&
                (query.isBlank() || m.displayName.contains(query, true) ||
                    m.id.contains(query, true) || m.providerId.displayName.contains(query, true))
        }.sortedWith(
            compareByDescending<CatalogModel> { it.id == selectedModelId && it.providerId == selectedProviderId }
                .thenByDescending { it.providerId == ProviderId.GEMINI }
                .thenByDescending {
                    when {
                        it.id == "gemini-4-hydrogen" -> 5
                        it.id.startsWith("gemini-4") -> 4
                        it.id.startsWith("gemini-3") -> 3
                        it.id.startsWith("gemini-2.5") -> 2
                        it.id == "gemini-deep-research" -> 1
                        else -> 0
                    }
                }
                .thenByDescending { it.providerId == ProviderId.POLLINATIONS }
                .thenByDescending { it.providerId in connectedProviderIds }
                .thenByDescending { it.isFree }
        )
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = if (tokens.isDark) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    ) {
        SyncSheetSystemBars(isDark = tokens.isDark)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    NeumorphicGlassIconBadge(
                        size = 36.dp,
                        cornerRadius = 11.dp,
                        highlighted = true,
                        isMonogram = true,
                        iconSize = 20.dp
                    )
                    Column {
                        Text(
                            text = "Choose Model",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (isWebSession) {
                            Text(
                                text = "Web Session${activeWebAccountLabel?.let { " · $it" } ?: ""}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (isWebSession) {
                        FilterChip(
                            selected = webSessionOnly,
                            onClick = { webSessionOnly = !webSessionOnly },
                            label = { Text("Web Only") },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("picker_web_only_chip")
                        )
                    }
                    FilterChip(
                        selected = readyOnly,
                        onClick = { readyOnly = !readyOnly },
                        label = { Text("Ready") },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("picker_ready_only_chip")
                    )
                    FilterChip(
                        selected = freeOnly,
                        onClick = { freeOnly = !freeOnly },
                        label = { Text("Free") },
                        leadingIcon = { Icon(Icons.Outlined.Shield, null, Modifier.size(16.dp)) },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("picker_free_only_chip")
                    )
                }
            }
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = {
                    Text(
                        text = "Search models...",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                leadingIcon = { Icon(Icons.Outlined.Search, null) },
                trailingIcon = if (query.isNotEmpty()) {
                    {
                        androidx.compose.material3.IconButton(
                            onClick = { query = "" },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(Icons.Outlined.Close, contentDescription = "Clear search")
                        }
                    }
                } else null,
                singleLine = true,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("picker_search_input")
            )
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                val trimmedQuery = query.trim().removePrefix("models/")
                val looksLikeCustomModelId = !isWebSession && trimmedQuery.length >= 4 &&
                    !trimmedQuery.contains(' ') &&
                    filtered.none { it.id.equals(trimmedQuery, ignoreCase = true) } &&
                    trimmedQuery.startsWith("gemini", ignoreCase = true)
                if (looksLikeCustomModelId) {
                    item(key = "custom_gemini_model_pick") {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                            contentColor = MaterialTheme.colorScheme.onSurface,
                            border = BorderStroke(1.2.dp, MaterialTheme.colorScheme.primary),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(18.dp))
                                .clickable {
                                    onSelectModel(
                                        CatalogModel(
                                            id = trimmedQuery,
                                            providerId = ProviderId.GEMINI,
                                            displayName = trimmedQuery,
                                            description = "Direct Gemini API model ID selected manually.",
                                            contextLength = 1_048_576,
                                            promptPricePerMillion = 0.0,
                                            completionPricePerMillion = 0.0,
                                            isFree = true,
                                            isAvailable = true,
                                            capabilities = setOf(
                                                com.example.ai.ModelCapability.TEXT,
                                                com.example.ai.ModelCapability.STREAMING,
                                                com.example.ai.ModelCapability.VISION,
                                                com.example.ai.ModelCapability.CODING,
                                                com.example.ai.ModelCapability.REASONING,
                                                com.example.ai.ModelCapability.SEARCH_GROUNDING
                                            ),
                                            providerBadge = "Custom Gemini ID"
                                        )
                                    )
                                    onDismiss()
                                }
                                .testTag("pick_custom_gemini_model")
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = "Use custom Gemini model: $trimmedQuery",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "Route directly to $trimmedQuery with your connected Gemini API key.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
                items(filtered, key = { "${it.providerId.id}:${it.id}" }) { model ->
                    val isSelected = model.id == selectedModelId && model.providerId == selectedProviderId
                    val isConnected = model.providerId in connectedProviderIds
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (isSelected) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.surfaceContainerLow,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        border = BorderStroke(
                            width = 1.dp,
                            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                onSelectModel(model)
                                onDismiss()
                            }
                            .testTag("pick_model_${model.providerId.id}_${model.id.replace('/', '_')}")
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                ProviderBadge(model.providerId)
                                FreeTierBadge(model.isFree, model.pricingSummary)
                                if (isConnected) {
                                    Surface(
                                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                                        shape = RoundedCornerShape(6.dp)
                                    ) {
                                        Text(
                                            text = "Ready",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                } else {
                                    Surface(
                                        color = MaterialTheme.colorScheme.surfaceContainerHighest,
                                        shape = RoundedCornerShape(6.dp)
                                    ) {
                                        Text(
                                            text = "Key needed",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            fontWeight = FontWeight.Medium,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                                Spacer(Modifier.weight(1f))
                                if (isSelected) {
                                    Icon(
                                        imageVector = Icons.Outlined.CheckCircle,
                                        contentDescription = "Selected",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                            Text(
                                text = model.displayName,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = model.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                model.capabilities.take(3).forEach { cap ->
                                    Surface(
                                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        shape = RoundedCornerShape(6.dp)
                                    ) {
                                        Text(
                                            text = cap.label,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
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

@Composable
fun StudioBannerHeader(
    title: String,
    subtitle: String,
    badge: String = "AIO WORKSTATION",
    icon: ImageVector = Icons.Outlined.GridView,
    studioIconKind: StudioIconKind? = null,
    style: StudioGradientStyle = StudioGradientStyle.AURORA,
    modifier: Modifier = Modifier,
    trailingAction: (@Composable () -> Unit)? = null
) {
    VibrantStudioHeroBanner(
        title = title,
        subtitle = subtitle,
        badge = badge,
        icon = icon,
        studioIconKind = studioIconKind,
        style = style,
        modifier = modifier,
        trailingAction = trailingAction
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AioTierPickerBottomSheet(
    selectedTier: com.example.data.local.AioTier,
    onSelectTier: (com.example.data.local.AioTier) -> Unit,
    onDismiss: () -> Unit
) {
    val tokens = LocalAioVisualTokens.current
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    ) {
        SyncSheetSystemBars(isDark = tokens.isDark)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                NeumorphicGlassIconBadge(
                    size = 36.dp,
                    cornerRadius = 11.dp,
                    highlighted = true,
                    isMonogram = true,
                    iconSize = 20.dp
                )
                Column {
                    Text(
                        text = "Choose AIO Mode",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Automatic routing with instant fallback",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            com.example.data.local.AioTier.entries.forEach { tier ->
                val isSelected = tier == selectedTier
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (isSelected) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.surfaceContainerLow,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    border = BorderStroke(
                        width = 1.dp,
                        color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable {
                            onSelectTier(tier)
                            onDismiss()
                        }
                        .testTag("aio_tier_${tier.name.lowercase()}")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = tier.label,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    shape = RoundedCornerShape(999.dp)
                                ) {
                                    Text(
                                        text = tier.tagline,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            Text(
                                text = tier.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (isSelected) {
                            Icon(
                                imageVector = Icons.Outlined.CheckCircle,
                                contentDescription = "Selected",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

