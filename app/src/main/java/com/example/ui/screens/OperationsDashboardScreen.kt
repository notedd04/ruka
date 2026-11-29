package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoAwesomeMosaic
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.SmartToy
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.ActivityLogEntity
import com.example.data.local.AiProviderKeyEntity
import com.example.data.local.BotProfileEntity
import com.example.data.local.ScheduledPostEntity
import com.example.domain.model.GatewayTelemetry
import com.example.ui.components.StatusPill
import com.example.ui.theme.DiscordBlurple
import com.example.ui.theme.DiscordCyan
import com.example.ui.theme.DiscordDanger
import com.example.ui.theme.DiscordIdle
import com.example.ui.theme.DiscordOnline
import com.example.ui.theme.DiscordRail
import com.example.ui.theme.DiscordSurface
import com.example.ui.theme.DiscordSurfaceElevated
import com.example.ui.theme.DiscordTextMuted
import com.example.ui.theme.DiscordTextPrimary
import com.example.ui.theme.DiscordTextSecondary
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun OperationsDashboardScreen(
    bots: List<BotProfileEntity>,
    providerKeys: List<AiProviderKeyEntity>,
    logs: List<ActivityLogEntity>,
    scheduledPosts: List<ScheduledPostEntity>,
    activeGatewayIds: Set<Long>,
    gatewayTelemetry: Map<Long, GatewayTelemetry>,
    onOpenAgent: () -> Unit,
    onOpenBots: () -> Unit,
    onOpenStudio: () -> Unit,
    onOpenVault: () -> Unit,
    onOpenLogs: () -> Unit,
    onOpenBot: (Long) -> Unit,
    onToggleBot: (BotProfileEntity) -> Unit,
    onStartAll: () -> Unit,
    onStopAll: () -> Unit,
    modifier: Modifier = Modifier
) {
    val liveCount = activeGatewayIds.size
    val pendingPosts = remember(scheduledPosts) {
        scheduledPosts.filter { it.status == "PENDING" || it.status == "NEEDS_REVIEW" }
            .sortedBy { it.scheduledAtMs }
    }
    val failedActionCount = remember(logs) { logs.count { !it.isSuccess } }
    val incidents = remember(logs) { logs.filterNot { it.isSuccess }.take(4) }
    val verifiedProviders = providerKeys.count { it.lastVerifiedOk == true }
    val failedProviders = providerKeys.count { it.lastVerifiedOk == false }
    val dateFormatter = remember { SimpleDateFormat("EEE, d MMM • HH:mm", Locale.getDefault()) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(
                    text = "OPERATIONS OVERVIEW",
                    style = MaterialTheme.typography.labelMedium,
                    color = DiscordCyan,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "Your control room.",
                    style = MaterialTheme.typography.headlineMedium,
                    color = DiscordTextPrimary,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Fleet status, publishing and AI services in one place.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = DiscordTextMuted
                )
            }
        }

        item {
            Surface(
                color = DiscordSurfaceElevated,
                shape = RoundedCornerShape(22.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(13.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(11.dp)
                                .clip(CircleShape)
                                .background(if (liveCount > 0) DiscordOnline else DiscordIdle)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = when {
                                bots.isEmpty() -> "Fleet not configured"
                                liveCount == 0 -> "No live Gateway sessions"
                                liveCount >= bots.size -> "Fleet operational"
                                else -> "Fleet partially online"
                            },
                            style = MaterialTheme.typography.titleMedium,
                            color = DiscordTextPrimary,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(Modifier.weight(1f))
                        StatusPill(
                            label = "$liveCount / ${bots.size} LIVE",
                            color = if (liveCount > 0) DiscordOnline else DiscordIdle
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MetricTile("Connected", liveCount.toString(), DiscordOnline, Modifier.weight(1f))
                        MetricTile("Configured", bots.size.toString(), DiscordBlurple, Modifier.weight(1f))
                        MetricTile("Needs attention", (failedActionCount + failedProviders).toString(), if (failedActionCount > 0 || failedProviders > 0) DiscordDanger else DiscordCyan, Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = onStartAll,
                            enabled = bots.any { !activeGatewayIds.contains(it.id) },
                            colors = ButtonDefaults.buttonColors(containerColor = DiscordBlurple),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("Start fleet")
                        }
                        OutlinedButton(
                            onClick = onStopAll,
                            enabled = liveCount > 0,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Stop, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("Stop all")
                        }
                    }
                }
            }
        }

        item {
            SectionHeading("Quick access", "Jump straight into an operation")
            Row(horizontalArrangement = Arrangement.spacedBy(9.dp), modifier = Modifier.fillMaxWidth()) {
                QuickAction("Ruka Agent", "Plan and operate", Icons.Rounded.AutoAwesome, DiscordCyan, onOpenAgent, Modifier.weight(1f))
                QuickAction("Bot fleet", "Manage connections", Icons.Rounded.SmartToy, DiscordBlurple, onOpenBots, Modifier.weight(1f))
            }
            Spacer(Modifier.height(9.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(9.dp), modifier = Modifier.fillMaxWidth()) {
                QuickAction("Studio", "Create broadcasts", Icons.Rounded.AutoAwesomeMosaic, DiscordOnline, onOpenStudio, Modifier.weight(1f))
                QuickAction("AI Vault", "Keys and personas", Icons.Rounded.Key, DiscordCyan, onOpenVault, Modifier.weight(1f))
            }
        }

        item {
            SectionHeading("Live connections", "Gateway telemetry from active bots", onAction = onOpenBots, actionLabel = "All bots")
        }
        if (activeGatewayIds.isEmpty()) {
            item {
                EmptyDashboardCard(
                    icon = Icons.Rounded.SmartToy,
                    title = "Nothing is connected yet",
                    message = if (bots.isEmpty()) "Add your first Discord bot to bring the fleet online." else "Start one of your configured bots to see its live latency and event activity here."
                )
            }
        } else {
            items(bots.filter { activeGatewayIds.contains(it.id) }.take(5), key = { "live_${it.id}" }) { bot ->
                val telemetry = gatewayTelemetry[bot.id]
                Surface(
                    color = DiscordSurface,
                    shape = RoundedCornerShape(15.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenBot(bot.id) }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(DiscordOnline.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Rounded.SmartToy, contentDescription = null, tint = DiscordOnline)
                        }
                        Spacer(Modifier.width(11.dp))
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(bot.name, style = MaterialTheme.typography.titleSmall, color = DiscordTextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                text = telemetry?.lastEvent ?: "Gateway active",
                                style = MaterialTheme.typography.bodySmall,
                                color = DiscordTextMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(
                                text = telemetry?.pingMs?.let { "$it ms" } ?: "— ms",
                                style = MaterialTheme.typography.titleSmall,
                                color = when {
                                    telemetry?.pingMs == null -> DiscordTextMuted
                                    telemetry.pingMs <= 150L -> DiscordOnline
                                    telemetry.pingMs <= 350L -> DiscordCyan
                                    else -> DiscordDanger
                                }
                            )
                            Text(
                                text = telemetry?.let { "${it.eventsHandled} events • up ${formatUptime(System.currentTimeMillis() - it.connectedAtMs)}" } ?: "Connected",
                                style = MaterialTheme.typography.labelSmall,
                                color = DiscordTextMuted
                            )
                        }
                        IconButton(onClick = { onToggleBot(bot) }) {
                            Icon(Icons.Rounded.Stop, contentDescription = "Stop ${bot.name}", tint = DiscordDanger)
                        }
                    }
                }
            }
        }

        item {
            SectionHeading("Publishing queue", "Posts waiting for delivery", onAction = onOpenLogs, actionLabel = "Open queue")
            Text(
                "Queued posts are managed by Android and can survive ordinary app-process closure. Delivery still depends on network availability and Android power scheduling.",
                style = MaterialTheme.typography.bodySmall,
                color = DiscordTextMuted
            )
        }
        if (pendingPosts.isEmpty()) {
            item {
                EmptyDashboardCard(
                    icon = Icons.Rounded.Schedule,
                    title = "Queue is clear",
                    message = "Scheduled announcements will appear here with their next delivery time."
                )
            }
        } else {
            items(pendingPosts.take(3), key = { "post_${it.id}" }) { post ->
                Surface(color = DiscordSurface, shape = RoundedCornerShape(15.dp), modifier = Modifier.fillMaxWidth()) {
                    Row(modifier = Modifier.padding(13.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                                StatusPill(
                                    label = if (post.status == "NEEDS_REVIEW") "REVIEW" else "QUEUED",
                                    color = if (post.status == "NEEDS_REVIEW") DiscordDanger else DiscordCyan
                                )
                                Text(post.title, style = MaterialTheme.typography.titleSmall, color = DiscordTextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Text(post.targetLabel, style = MaterialTheme.typography.bodySmall, color = DiscordTextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(dateFormatter.format(Date(post.scheduledAtMs)), style = MaterialTheme.typography.labelSmall, color = DiscordTextMuted)
                        }
                        if (post.status == "NEEDS_REVIEW") {
                            OutlinedButton(onClick = onOpenLogs, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 5.dp)) {
                                Text("Inspect")
                            }
                        }
                    }
                }
            }
        }

        item {
            SectionHeading("AI provider health", "Saved connections and latest verification", onAction = onOpenVault, actionLabel = "Open vault")
            Surface(color = DiscordSurface, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("${providerKeys.size} saved provider keys", style = MaterialTheme.typography.titleSmall, color = DiscordTextPrimary)
                            Text("$verifiedProviders verified • $failedProviders need attention", style = MaterialTheme.typography.bodySmall, color = DiscordTextMuted)
                        }
                        StatusPill(
                            label = when {
                                providerKeys.isEmpty() -> "NOT SET UP"
                                failedProviders > 0 -> "CHECK KEYS"
                                verifiedProviders == providerKeys.size -> "HEALTHY"
                                else -> "UNVERIFIED"
                            },
                            color = when {
                                failedProviders > 0 -> DiscordDanger
                                verifiedProviders == providerKeys.size && providerKeys.isNotEmpty() -> DiscordOnline
                                else -> DiscordIdle
                            }
                        )
                    }
                    if (providerKeys.isNotEmpty()) {
                        providerKeys.take(3).forEach { key ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(modifier = Modifier.size(7.dp).clip(CircleShape).background(
                                    when (key.lastVerifiedOk) {
                                        true -> DiscordOnline
                                        false -> DiscordDanger
                                        null -> DiscordIdle
                                    }
                                ))
                                Spacer(Modifier.width(8.dp))
                                Text(key.label, style = MaterialTheme.typography.bodySmall, color = DiscordTextSecondary, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    text = key.lastPingMs?.let { "${it}ms" } ?: "Not tested",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = DiscordTextMuted
                                )
                            }
                        }
                    }
                }
            }
        }

        item {
            SectionHeading("Recent incidents", "Latest failed actions and connection events", onAction = onOpenLogs, actionLabel = "View activity")
        }
        if (incidents.isEmpty()) {
            item {
                EmptyDashboardCard(
                    icon = Icons.Rounded.CheckCircle,
                    title = "No recent failures",
                    message = "Failed deliveries and bot actions will be surfaced here for faster triage."
                )
            }
        } else {
            items(incidents, key = { "incident_${it.id}" }) { incident ->
                Surface(color = DiscordSurface, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth().clickable(onClick = onOpenLogs)) {
                    Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = DiscordDanger)
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(incident.title, style = MaterialTheme.typography.titleSmall, color = DiscordTextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${incident.category} • ${incident.targetLabel}", style = MaterialTheme.typography.labelSmall, color = DiscordTextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (incident.detail.isNotBlank()) {
                                Text(incident.detail, style = MaterialTheme.typography.bodySmall, color = DiscordTextSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun formatUptime(durationMs: Long): String {
    val safeMinutes = (durationMs.coerceAtLeast(0L) / 60_000L)
    val hours = safeMinutes / 60L
    val minutes = safeMinutes % 60L
    return if (hours > 0L) "${hours}h ${minutes}m" else "${minutes}m"
}

@Composable
private fun SectionHeading(
    title: String,
    description: String,
    onAction: (() -> Unit)? = null,
    actionLabel: String = ""
) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = DiscordTextPrimary, fontWeight = FontWeight.SemiBold)
            Text(description, style = MaterialTheme.typography.bodySmall, color = DiscordTextMuted)
        }
        if (onAction != null) {
            androidx.compose.material3.TextButton(onClick = onAction, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)) {
                Text(actionLabel, color = DiscordCyan)
            }
        }
    }
}

@Composable
private fun MetricTile(label: String, value: String, color: Color, modifier: Modifier = Modifier) {
    Surface(color = DiscordRail, shape = RoundedCornerShape(13.dp), modifier = modifier) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(value, style = MaterialTheme.typography.titleLarge, color = color, fontWeight = FontWeight.Bold)
            Text(label, style = MaterialTheme.typography.labelSmall, color = DiscordTextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun QuickAction(
    title: String,
    subtitle: String,
    icon: ImageVector,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = DiscordSurface,
        shape = RoundedCornerShape(16.dp),
        modifier = modifier.clickable(onClick = onClick)
    ) {
        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier.size(36.dp).clip(RoundedCornerShape(11.dp)).background(accent.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(19.dp))
            }
            Spacer(Modifier.width(9.dp))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall, color = DiscordTextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(subtitle, style = MaterialTheme.typography.labelSmall, color = DiscordTextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun EmptyDashboardCard(icon: ImageVector, title: String, message: String) {
    Surface(color = DiscordSurface, shape = RoundedCornerShape(15.dp), modifier = Modifier.fillMaxWidth()) {
        Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, tint = DiscordTextMuted, modifier = Modifier.size(25.dp))
            Spacer(Modifier.width(11.dp))
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall, color = DiscordTextPrimary)
                Text(message, style = MaterialTheme.typography.bodySmall, color = DiscordTextMuted)
            }
        }
    }
}
