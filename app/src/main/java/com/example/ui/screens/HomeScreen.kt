package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ai.CatalogModel
import com.example.ai.ProviderHealth
import com.example.ai.ProviderId
import com.example.ai.TaskRoutingIntent
import com.example.data.local.ConversationEntity
import com.example.data.local.ProactiveJobEntity
import com.example.data.local.WorkspaceEntity
import com.example.ui.components.AioPrismMonogram
import com.example.ui.components.AioStudioIcon
import com.example.ui.components.NeumorphicGlassIconBadge
import com.example.ui.components.ProviderEmblemIcon
import com.example.ui.components.StudioCard
import com.example.ui.components.StudioIconKind
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalAioVisualTokens
import com.example.ui.theme.SpaceGroteskFamily
import com.example.ui.components.LocalExtendedVisuals
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.ui.unit.sp

data class StudioShortcut(
    val route: String,
    val title: String,
    val subtitle: String,
    val iconKind: StudioIconKind
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HomeScreen(
    workspaces: List<WorkspaceEntity>,
    activeWorkspaceId: String,
    conversations: List<ConversationEntity>,
    catalog: List<CatalogModel>,
    providerHealth: List<ProviderHealth>,
    proactiveJobs: List<ProactiveJobEntity>,
    signedInEmail: String?,
    onSelectWorkspace: (String) -> Unit,
    onQuickLaunchPrompt: (prompt: String, selectedModel: CatalogModel?) -> Unit,
    onOpenConversation: (ConversationEntity) -> Unit,
    onNavigate: (String) -> Unit,
    selectedModelId: String = "gemini-3.8-flash",
    selectedProviderId: ProviderId = ProviderId.GEMINI,
    connectedProviderIds: Set<ProviderId> = setOf(ProviderId.GEMINI),
    onSelectModel: (CatalogModel) -> Unit = {},
    modifier: Modifier = Modifier
) {
    var quickPrompt by remember { mutableStateOf("") }
    var selectedIntent by remember { mutableStateOf(TaskRoutingIntent.GENERAL) }
    var freeOnlyRoute by remember { mutableStateOf(true) }
    val tokens = LocalAioVisualTokens.current

    val activeWorkspace = remember(workspaces, activeWorkspaceId) {
        workspaces.firstOrNull { it.id == activeWorkspaceId } ?: workspaces.firstOrNull()
    }
    val freeModelCount = remember(catalog) { catalog.count { it.isFree } }
    val configuredProviders = remember(providerHealth) { providerHealth.count { it.configured } }
    val activeModel = remember(catalog, selectedModelId, selectedProviderId) {
        catalog.firstOrNull { it.id == selectedModelId && it.providerId == selectedProviderId }
            ?: catalog.firstOrNull { it.id == "gemini-3.8-flash" }
            ?: catalog.firstOrNull()
    }
    val quickConnectedModels = remember(catalog, connectedProviderIds) {
        val eligible = catalog.filter {
            it.providerId != ProviderId.PUTER || ProviderId.PUTER in connectedProviderIds
        }
        val curated = listOfNotNull(
            eligible.firstOrNull { it.id == "gemini-3.8-flash" },
            eligible.firstOrNull { it.providerId == ProviderId.POLLINATIONS && it.id == "openai" },
            eligible.firstOrNull { it.id == "gemini-4-argon" },
            eligible.firstOrNull { it.providerId == ProviderId.OPENROUTER && it.isFree },
            eligible.firstOrNull { it.providerId in connectedProviderIds && it.providerId != ProviderId.GEMINI }
        )
        (curated + eligible.filter { it.providerId in connectedProviderIds })
            .distinctBy { "${it.providerId.id}:${it.id}" }
            .take(5)
    }

    val studioShortcuts = remember {
        listOf(
            StudioShortcut("chat", "Conversation", "Chat, Voice Orb & Ark", StudioIconKind.CHAT),
            StudioShortcut("dev", "Ark Studio", "Playable Apps, Games & Code", StudioIconKind.ARK),
            StudioShortcut("language", "Language", "Symbolic .aio AI DSL", StudioIconKind.LANGUAGE),
            StudioShortcut("models", "AI Models", "Catalog & Provider Setup", StudioIconKind.MODELS),
            StudioShortcut("creative", "Creative Studio", "Images & Neural Voice", StudioIconKind.CREATIVE),
            StudioShortcut("research", "Web Research", "Grounded Search & Sources", StudioIconKind.RESEARCH),
            StudioShortcut("workspaces", "Projects", "Contexts & JSON Export", StudioIconKind.WORKSPACES),
            StudioShortcut("knowledge", "Knowledge Graph", "Verified Nodes & Links", StudioIconKind.KNOWLEDGE),
            StudioShortcut("workflows", "Workflows", "Multi-Step Pipelines", StudioIconKind.WORKFLOW),
            StudioShortcut("extensions", "Extensions", "Custom Endpoints", StudioIconKind.EXTENSIONS),
            StudioShortcut("settings", "Settings & Vault", "Visuals, Voice & Keys", StudioIconKind.SETTINGS)
        )
    }

    val extendedVisuals = LocalExtendedVisuals.current
    val canvasBaseColor = if (tokens.isDark) Color(0xFF020307) else MaterialTheme.colorScheme.background

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(canvasBaseColor)
    ) {
        if (extendedVisuals) {
            val auroraAnim = rememberInfiniteTransition(label = "home_aurora_pulse")
            val auroraPulse by auroraAnim.animateFloat(
                initialValue = 0.92f,
                targetValue = 1.08f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 5200, easing = LinearEasing),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "home_aurora_scale"
            )
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                val strength = if (tokens.isDark) 0.38f else 0.08f
                val c1 = Offset(w * 0.22f, h * 0.88f)
                val r1 = size.maxDimension * 0.58f * auroraPulse
                drawCircle(
                    brush = Brush.radialGradient(
                        0.0f to tokens.glowPrimary.copy(alpha = strength),
                        0.38f to tokens.glowSecondary.copy(alpha = strength * 0.55f),
                        1.0f to Color.Transparent,
                        center = c1,
                        radius = r1
                    ),
                    center = c1,
                    radius = r1
                )
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(22.dp)
        ) {
        // Tier 1: Hero Focal Deck
        item {
            StudioCard(highlighted = true) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            shape = RoundedCornerShape(999.dp)
                        ) {
                            Text(
                                text = "${catalog.size} MODELS · $freeModelCount FREE",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            shape = RoundedCornerShape(999.dp),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(999.dp))
                                .clickable { onNavigate("settings") }
                                .testTag("home_sync_status_pill")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    imageVector = if (signedInEmail != null) Icons.Outlined.CloudDone else Icons.Outlined.CloudOff,
                                    contentDescription = "Cloud sync state",
                                    tint = if (signedInEmail != null) tokens.glowPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = if (signedInEmail != null) "Synced" else "On Device",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        NeumorphicGlassIconBadge(
                            size = 50.dp,
                            cornerRadius = 15.dp,
                            highlighted = true,
                            isMonogram = true,
                            iconSize = 26.dp
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = "AIO Mobile Studio",
                                style = MaterialTheme.typography.headlineLarge,
                                fontFamily = SpaceGroteskFamily,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "${activeWorkspace?.name ?: "Default"} · $configuredProviders connected · Active: ${activeModel?.displayName ?: selectedModelId}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    if (quickConnectedModels.isNotEmpty()) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(quickConnectedModels, key = { "${it.providerId.id}:${it.id}" }) { m ->
                                val isActive = m.id == selectedModelId && m.providerId == selectedProviderId
                                Surface(
                                    color = if (isActive) tokens.glowPrimary.copy(alpha = 0.22f)
                                    else MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.72f),
                                    border = BorderStroke(
                                        1.dp,
                                        if (isActive) tokens.highlightRim else MaterialTheme.colorScheme.outlineVariant
                                    ),
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(14.dp))
                                        .clickable { onSelectModel(m) }
                                        .testTag("home_quick_model_${m.providerId.id}_${m.id.replace('/', '_')}")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        ProviderEmblemIcon(
                                            providerId = m.providerId.id,
                                            tint = if (isActive) tokens.highlightRim else MaterialTheme.colorScheme.onSurface,
                                            accent = tokens.glowPrimary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Column {
                                            Text(
                                                text = m.displayName,
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = "${m.providerId.displayName}${if (m.isFree) " · Free" else ""}",
                                                fontFamily = JetBrainsMonoFamily,
                                                fontSize = 10.sp,
                                                color = if (isActive) tokens.highlightRim else MaterialTheme.colorScheme.onSurfaceVariant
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

        // Projects Switcher
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Projects", style = MaterialTheme.typography.titleMedium, fontFamily = SpaceGroteskFamily)
                    TextButton(
                        onClick = { onNavigate("workspaces") },
                        modifier = Modifier.testTag("home_manage_workspaces_btn")
                    ) {
                        Text("Manage")
                    }
                }
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(workspaces, key = { it.id }) { ws ->
                        FilterChip(
                            selected = ws.id == activeWorkspaceId,
                            onClick = { onSelectWorkspace(ws.id) },
                            label = { Text(ws.name) },
                            modifier = Modifier.testTag("workspace_chip_${ws.id}")
                        )
                    }
                }
            }
        }

        // Quick Launcher Card
        item {
            StudioCard {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            NeumorphicGlassIconBadge(
                                size = 38.dp,
                                cornerRadius = 12.dp,
                                highlighted = false,
                                studioIconKind = StudioIconKind.HUB,
                                iconSize = 20.dp
                            )
                            Text(
                                text = "Quick Launcher",
                                style = MaterialTheme.typography.titleMedium,
                                fontFamily = SpaceGroteskFamily
                            )
                        }
                        FilterChip(
                            selected = freeOnlyRoute,
                            onClick = { freeOnlyRoute = !freeOnlyRoute },
                            label = { Text(if (freeOnlyRoute) "Free Only" else "All Tiers") },
                            modifier = Modifier.testTag("home_free_route_toggle")
                        )
                    }

                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(
                            TaskRoutingIntent.GENERAL,
                            TaskRoutingIntent.CODING,
                            TaskRoutingIntent.WEB_RESEARCH,
                            TaskRoutingIntent.DEEP_REASONING,
                            TaskRoutingIntent.FAST
                        ).forEach { intent ->
                            FilterChip(
                                selected = selectedIntent == intent,
                                onClick = { selectedIntent = intent },
                                label = { Text(intent.label, style = MaterialTheme.typography.labelSmall) },
                                modifier = Modifier.testTag("intent_chip_${intent.name.lowercase()}")
                            )
                        }
                    }

                    val routedModel = remember(catalog, selectedIntent, freeOnlyRoute, connectedProviderIds, activeModel) {
                        val basePool = catalog.filter { m ->
                            (!freeOnlyRoute || m.isFree) &&
                                (m.providerId != ProviderId.PUTER || ProviderId.PUTER in connectedProviderIds) &&
                                (m.providerId in connectedProviderIds || m.providerId == ProviderId.GEMINI || (m.providerId == ProviderId.OPENROUTER && m.isFree))
                        }.ifEmpty { catalog.filter { it.providerId == ProviderId.GEMINI } }
                        when (selectedIntent) {
                            TaskRoutingIntent.GENERAL -> activeModel?.takeIf { it in basePool }
                                ?: basePool.firstOrNull { it.id == "gemini-3.8-flash" }
                            TaskRoutingIntent.WEB_RESEARCH -> basePool.firstOrNull { it.id == "gemini-3.8-flash" }
                            TaskRoutingIntent.DEEP_REASONING -> basePool.firstOrNull { it.id == "gemini-4-argon" }
                                ?: basePool.firstOrNull { it.id.contains("r1", true) }
                            TaskRoutingIntent.CODING -> basePool.firstOrNull { it.id == "gemini-4-argon" }
                                ?: basePool.firstOrNull { it.id.contains("coder", true) }
                            TaskRoutingIntent.FAST -> basePool.firstOrNull { it.id == "gemini-3.5-flash-lite" }
                            else -> basePool.firstOrNull { it.id == "gemini-3.8-flash" }
                        } ?: basePool.firstOrNull()
                    }

                    if (routedModel != null) {
                        Text(
                            text = "${routedModel.displayName} · ${routedModel.providerId.displayName}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }

                    OutlinedTextField(
                        value = quickPrompt,
                        onValueChange = { quickPrompt = it },
                        placeholder = { Text("Ask anything, build an Ark stage, or explore...") },
                        maxLines = 3,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("home_quick_prompt_input")
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        Button(
                            onClick = {
                                if (quickPrompt.isNotBlank()) {
                                    val text = quickPrompt
                                    quickPrompt = ""
                                    onQuickLaunchPrompt(text, routedModel)
                                } else {
                                    onNavigate("chat")
                                }
                            },
                            shape = RoundedCornerShape(999.dp),
                            modifier = Modifier.testTag("home_launch_chat_button")
                        ) {
                            Icon(Icons.AutoMirrored.Outlined.Send, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (quickPrompt.isBlank()) "Open Chat" else "Send & Open")
                        }
                    }
                }
            }
        }

        // Tier 2: Asymmetric Bento Studio Surfaces
        item {
            Text(
                text = "Studios",
                style = MaterialTheme.typography.headlineSmall,
                fontFamily = SpaceGroteskFamily
            )
            Spacer(Modifier.height(12.dp))
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                val lead = studioShortcuts.first()
                StudioCard(
                    highlighted = true,
                    onClick = { onNavigate(lead.route) },
                    modifier = Modifier.testTag("hub_card_${lead.route}")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        NeumorphicGlassIconBadge(
                            size = 50.dp,
                            cornerRadius = 16.dp,
                            highlighted = true,
                            studioIconKind = lead.iconKind,
                            iconSize = 25.dp
                        )
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(lead.title, style = MaterialTheme.typography.titleMedium)
                            Text(
                                lead.subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Surface(
                            color = tokens.glowPrimary.copy(alpha = 0.16f),
                            border = BorderStroke(1.dp, tokens.highlightRim.copy(alpha = 0.42f)),
                            shape = RoundedCornerShape(999.dp)
                        ) {
                            Text(
                                text = "Open",
                                style = MaterialTheme.typography.labelMedium,
                                color = tokens.highlightRim,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                    }
                }

                studioShortcuts.drop(1).chunked(2).forEachIndexed { rowIdx, pair ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        pair.forEachIndexed { colIdx, item ->
                            val isDominant = (rowIdx + colIdx) % 2 == 0
                            StudioCard(
                                onClick = { onNavigate(item.route) },
                                modifier = Modifier
                                    .weight(if (pair.size == 1) 1f else if (isDominant) 1.18f else 0.92f)
                                    .testTag("hub_card_${item.route}")
                            ) {
                                Column(
                                    modifier = Modifier.padding(18.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    NeumorphicGlassIconBadge(
                                        size = 46.dp,
                                        cornerRadius = 15.dp,
                                        highlighted = false,
                                        studioIconKind = item.iconKind,
                                        iconSize = 22.dp
                                    )
                                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                        Text(
                                            text = item.title,
                                            style = MaterialTheme.typography.titleSmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = item.subtitle,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Recent Threads
        if (conversations.isNotEmpty()) {
            item {
                Text("Recent Threads", style = MaterialTheme.typography.titleMedium, fontFamily = SpaceGroteskFamily)
                Spacer(Modifier.height(8.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    conversations.take(4).forEach { conv ->
                        StudioCard(
                            onClick = { onOpenConversation(conv) },
                            modifier = Modifier.testTag("recent_conv_${conv.id}")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = conv.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${conv.providerId.uppercase()} · ${conv.modelId}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                AssistChip(
                                    onClick = { onOpenConversation(conv) },
                                    label = { Text("Resume") }
                                )
                            }
                        }
                    }
                }
            }
        }

        // Background Monitors Summary
        if (proactiveJobs.isNotEmpty()) {
            item {
                Text("Background Monitors", style = MaterialTheme.typography.titleSmall, fontFamily = SpaceGroteskFamily)
                Spacer(Modifier.height(6.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    proactiveJobs.take(3).forEach { job ->
                        StudioCard(onClick = { onNavigate("extensions") }) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(job.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                    Text(job.lastSummary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Text(
                                    text = if (job.active) "Running" else "Paused",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (job.active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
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

