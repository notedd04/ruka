package com.example.ui.screens

import android.content.ClipData
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.core.content.FileProvider
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.MoreTime
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.ActivityLogEntity
import com.example.data.local.EmbedCodec
import com.example.data.local.ScheduledPostEntity
import com.example.data.local.TemplateEntity
import com.example.ui.components.RukaField
import com.example.ui.components.StatusPill
import com.example.ui.theme.DiscordBlurple
import com.example.ui.theme.DiscordCanvas
import com.example.ui.theme.DiscordCyan
import com.example.ui.theme.DiscordDanger
import com.example.ui.theme.DiscordIdle
import com.example.ui.theme.DiscordObsidian
import com.example.ui.theme.DiscordOnline
import com.example.ui.theme.DiscordSurface
import com.example.ui.theme.DiscordTextMuted
import com.example.ui.theme.DiscordTextPrimary
import com.example.ui.theme.DiscordTextSecondary
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun LogsScreen(
    logs: List<ActivityLogEntity>,
    scheduledPosts: List<ScheduledPostEntity>,
    templates: List<TemplateEntity>,
    onBack: () -> Unit,
    onCloneLogToStudio: (ActivityLogEntity) -> Unit,
    onClearLogs: () -> Unit,
    onSendScheduledNow: (ScheduledPostEntity) -> Unit,
    onDeleteScheduledPost: (Long) -> Unit,
    onLoadTemplate: (TemplateEntity) -> Unit,
    onDeleteTemplate: (Long) -> Unit,
    onDelayScheduledPost: (ScheduledPostEntity, Int) -> Unit = { _, _ -> },
    onRetryScheduledPost: (ScheduledPostEntity) -> Unit = {},
    onSeedStarterTemplates: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var mode by remember { mutableIntStateOf(0) }
    var categoryFilter by remember { mutableStateOf("ALL") }
    var resultFilter by remember { mutableStateOf("ALL") }
    var timeWindow by remember { mutableStateOf("7D") }
    var searchQuery by remember { mutableStateOf("") }
    var templateSearch by remember { mutableStateOf("") }
    var templateCategory by remember { mutableStateOf("ALL") }
    var expandedLogId by remember { mutableStateOf<Long?>(null) }
    var postAwaitingReviewRetry by remember { mutableStateOf<ScheduledPostEntity?>(null) }
    val dateFmt = remember { SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()) }
    val exportDateFmt = remember { SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US) }
    val filteredLogs = remember(logs, categoryFilter, resultFilter, timeWindow, searchQuery) {
        val now = System.currentTimeMillis()
        val cutoff = when (timeWindow) {
            "24H" -> now - 24L * 60L * 60L * 1000L
            "7D" -> now - 7L * 24L * 60L * 60L * 1000L
            else -> 0L
        }
        val query = searchQuery.trim()
        logs.filter { log ->
            val categoryMatches = categoryFilter == "ALL" || log.category == categoryFilter
            val resultMatches = when (resultFilter) {
                "SUCCESS" -> log.isSuccess
                "FAILED" -> !log.isSuccess
                else -> true
            }
            val textMatches = query.isBlank() || log.title.contains(query, true) ||
                log.targetLabel.contains(query, true) || log.detail.contains(query, true)
            categoryMatches && resultMatches && textMatches && log.createdAt >= cutoff
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(DiscordCanvas)
    ) {
        Surface(color = DiscordObsidian, modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack, modifier = Modifier.testTag("logs_back_button")) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back",
                        tint = DiscordTextPrimary
                    )
                }
                Text(
                    text = "History, Queue & Templates",
                    style = MaterialTheme.typography.titleLarge,
                    color = DiscordTextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (filteredLogs.isNotEmpty()) {
                    IconButton(
                        onClick = {
                            val csv = buildString {
                                appendLine("timestamp,category,title,target,status_code,success,detail")
                                filteredLogs.forEach { log ->
                                    val fields = listOf(
                                        exportDateFmt.format(Date(log.createdAt)),
                                        log.category,
                                        log.title,
                                        log.targetLabel,
                                        log.statusCode.toString(),
                                        log.isSuccess.toString(),
                                        log.detail
                                    )
                                    appendLine(fields.joinToString(",") { csvEscape(it) })
                                }
                            }
                            runCatching {
                                val exportDirectory = File(context.cacheDir, "exports").apply { mkdirs() }
                                val fileName = "Ruka_Activity_${SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())}.csv"
                                val exportFile = File(exportDirectory, fileName)
                                exportFile.writeText(csv, Charsets.UTF_8)
                                val uri = FileProvider.getUriForFile(
                                    context,
                                    "${context.packageName}.fileprovider",
                                    exportFile
                                )
                                val share = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/csv"
                                    putExtra(Intent.EXTRA_SUBJECT, "Ruka Activity Export (${filteredLogs.size} events)")
                                    putExtra(Intent.EXTRA_TEXT, "Filtered Ruka activity export • ${filteredLogs.size} events")
                                    putExtra(Intent.EXTRA_STREAM, uri)
                                    clipData = ClipData.newUri(context.contentResolver, "Ruka activity CSV", uri)
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                context.startActivity(Intent.createChooser(share, "Share filtered activity CSV"))
                            }.onFailure {
                                android.widget.Toast.makeText(context, "Could not create the activity CSV export", android.widget.Toast.LENGTH_LONG).show()
                            }
                        }
                    ) {
                        Icon(Icons.Rounded.Share, contentDescription = "Export logs", tint = DiscordCyan)
                    }
                }
            }
        }

        SingleChoiceSegmentedButtonRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp)
        ) {
            SegmentedButton(
                selected = mode == 0,
                onClick = { mode = 0 },
                shape = SegmentedButtonDefaults.itemShape(0, 3),
                label = { Text("Logs (${logs.size})", maxLines = 1) },
                modifier = Modifier.testTag("logs_activity_tab")
            )
            SegmentedButton(
                selected = mode == 1,
                onClick = { mode = 1 },
                shape = SegmentedButtonDefaults.itemShape(1, 3),
                label = { Text("Queue (${scheduledPosts.count { it.status == "PENDING" || it.status == "NEEDS_REVIEW" }})", maxLines = 1) },
                modifier = Modifier.testTag("logs_queue_tab")
            )
            SegmentedButton(
                selected = mode == 2,
                onClick = { mode = 2 },
                shape = SegmentedButtonDefaults.itemShape(2, 3),
                label = { Text("Templates", maxLines = 1) },
                modifier = Modifier.testTag("logs_templates_tab")
            )
        }

        when (mode) {
            0 -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (filteredLogs.isNotEmpty()) {
                        item {
                            val total = filteredLogs.size
                            val okCount = filteredLogs.count { it.isSuccess }
                            val ratePct = if (total > 0) (okCount * 100) / total else 100
                            val dispatches = filteredLogs.count { it.category == "DISPATCH" }
                            val botChats = filteredLogs.count { it.category == "BOT_CHAT" }
                            val modActions = filteredLogs.count { it.category == "MODERATION" }
                            Surface(
                                color = DiscordSurface,
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    LogsAnalyticsItem("Success", "$ratePct%", DiscordOnline)
                                    LogsAnalyticsItem("Dispatches", "$dispatches", DiscordBlurple)
                                    LogsAnalyticsItem("Bot Chats", "$botChats", DiscordCyan)
                                    LogsAnalyticsItem("Mod Hits", "$modActions", DiscordDanger)
                                }
                            }
                        }
                    }

                    item {
                        RukaField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            label = "",
                            placeholder = "Search logs by title, channel, or detail...",
                            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = DiscordTextMuted) },
                            trailingIcon = {
                                if (searchQuery.isNotEmpty()) {
                                    IconButton(onClick = { searchQuery = "" }) {
                                        Icon(Icons.Rounded.Clear, contentDescription = "Clear search", tint = DiscordTextMuted)
                                    }
                                }
                            }
                        )
                    }

                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            val cats = listOf("ALL", "DISPATCH", "BOT_CHAT", "MODERATION", "GATEWAY")
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                items(cats) { cat ->
                                    FilterChip(
                                        selected = categoryFilter == cat,
                                        onClick = { categoryFilter = cat },
                                        label = { Text(cat.replace("_", " ")) }
                                    )
                                }
                            }
                            if (logs.isNotEmpty()) {
                                TextButton(onClick = onClearLogs) {
                                    Text("Clear", color = DiscordDanger)
                                }
                            }
                        }
                    }

                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                            listOf("ALL" to "Any result", "FAILED" to "Failures", "SUCCESS" to "Successful").forEach { (key, label) ->
                                FilterChip(
                                    selected = resultFilter == key,
                                    onClick = { resultFilter = key },
                                    label = { Text(label) }
                                )
                            }
                        }
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(listOf("24H" to "24 hours", "7D" to "7 days", "ALL" to "All time")) { (key, label) ->
                                FilterChip(
                                    selected = timeWindow == key,
                                    onClick = { timeWindow = key },
                                    label = { Text(label) }
                                )
                            }
                        }
                    }

                    if (filteredLogs.isEmpty()) {
                        item {
                            Surface(
                                color = DiscordSurface,
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(24.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Icon(Icons.Rounded.History, contentDescription = null, tint = DiscordTextMuted, modifier = Modifier.size(36.dp))
                                    Spacer(Modifier.height(8.dp))
                                    Text("No matching activity", style = MaterialTheme.typography.titleMedium, color = DiscordTextPrimary)
                                    Text(
                                        "Server edits, bot chat replies, moderation actions, and webhook dispatches appear here.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = DiscordTextMuted
                                    )
                                }
                            }
                        }
                    } else {
                        items(filteredLogs, key = { it.id }) { log ->
                            val isExpanded = expandedLogId == log.id
                            Surface(
                                color = DiscordSurface,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        expandedLogId = if (isExpanded) null else log.id
                                    }
                            ) {
                                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        StatusPill(
                                            label = log.category,
                                            color = when (log.category) {
                                                "MODERATION" -> DiscordDanger
                                                "BOT_CHAT" -> DiscordBlurple
                                                "GATEWAY" -> DiscordCyan
                                                else -> DiscordOnline
                                            }
                                        )
                                        Text(
                                            text = log.title,
                                            style = MaterialTheme.typography.titleSmall,
                                            color = DiscordTextPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        if (log.statusCode > 0) {
                                            StatusPill(
                                                label = "HTTP ${log.statusCode}",
                                                color = if (log.isSuccess) DiscordOnline else DiscordDanger
                                            )
                                        }
                                    }
                                    Text(
                                        text = "${log.targetLabel} • ${dateFmt.format(Date(log.createdAt))}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = DiscordTextMuted
                                    )
                                    if (log.detail.isNotBlank()) {
                                        Text(
                                            text = log.detail,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = DiscordTextSecondary,
                                            maxLines = if (isExpanded) Int.MAX_VALUE else 3,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        if (log.payloadJson.isNotBlank()) {
                                            OutlinedButton(
                                                onClick = { onCloneLogToStudio(log) },
                                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                            ) {
                                                Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(14.dp))
                                                Spacer(Modifier.width(6.dp))
                                                Text("Clone to Studio")
                                            }
                                        }
                                        if (isExpanded && log.detail.isNotBlank()) {
                                            TextButton(
                                                onClick = { clipboard.setText(AnnotatedString("${log.title}\n${log.detail}")) },
                                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                                            ) {
                                                Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(14.dp), tint = DiscordCyan)
                                                Spacer(Modifier.width(4.dp))
                                                Text("Copy Detail", color = DiscordCyan)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            1 -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    item {
                        Surface(color = DiscordSurface, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                            Text(
                                "Android manages scheduled delivery in the background. Network and battery rules can delay a post; force-stopping Ruka can pause queued work until the app is opened again.",
                                modifier = Modifier.padding(13.dp),
                                style = MaterialTheme.typography.bodySmall,
                                color = DiscordTextMuted
                            )
                        }
                    }
                    if (scheduledPosts.isEmpty()) {
                        item {
                            Surface(color = DiscordSurface, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
                                Column(modifier = Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                    Icon(Icons.Rounded.Schedule, contentDescription = null, tint = DiscordTextMuted, modifier = Modifier.size(36.dp))
                                    Spacer(Modifier.height(8.dp))
                                    Text("No scheduled posts", style = MaterialTheme.typography.titleMedium, color = DiscordTextPrimary)
                                    Text("Schedule announcements from the Studio tab.", style = MaterialTheme.typography.bodySmall, color = DiscordTextMuted)
                                }
                            }
                        }
                    } else {
                        items(scheduledPosts, key = { it.id }) { post ->
                            val relCountdown = remember(post.scheduledAtMs, post.status) {
                                if (post.status != "PENDING") ""
                                else {
                                    val diffMins = ((post.scheduledAtMs - System.currentTimeMillis()) / 60_000L).toInt()
                                    when {
                                        diffMins < -1 -> "overdue"
                                        diffMins <= 1 -> "due soon"
                                        diffMins < 60 -> "in ${diffMins}m"
                                        else -> "in ${diffMins / 60}h ${diffMins % 60}m"
                                    }
                                }
                            }
                            Surface(color = DiscordSurface, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                                Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            StatusPill(
                                                label = post.status,
                                                color = when (post.status) {
                                                    "SENT" -> DiscordOnline
                                                    "FAILED", "NEEDS_REVIEW" -> DiscordDanger
                                                    "SENDING" -> DiscordCyan
                                                    else -> DiscordIdle
                                                }
                                            )
                                            if (relCountdown.isNotBlank()) {
                                                StatusPill(label = relCountdown, color = DiscordCyan)
                                            }
                                            Text(post.title, style = MaterialTheme.typography.titleSmall, color = DiscordTextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                        Text(
                                            text = "${post.targetLabel} • Due ${dateFmt.format(Date(post.scheduledAtMs))}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = DiscordTextMuted
                                        )
                                        if (post.errorDetail.isNotBlank()) {
                                            Text(post.errorDetail, style = MaterialTheme.typography.bodySmall, color = DiscordDanger)
                                        }
                                    }
                                    if (post.status == "PENDING") {
                                        IconButton(onClick = { onDelayScheduledPost(post, 15) }) {
                                            Icon(Icons.Rounded.MoreTime, contentDescription = "Delay +15m", tint = DiscordCyan)
                                        }
                                        IconButton(onClick = { onSendScheduledNow(post) }) {
                                            Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Send now", tint = DiscordOnline)
                                        }
                                    } else if (post.status == "NEEDS_REVIEW") {
                                        IconButton(
                                            onClick = { postAwaitingReviewRetry = post },
                                            modifier = Modifier.testTag("review_scheduled_${post.id}")
                                        ) {
                                            Icon(Icons.Rounded.Refresh, contentDescription = "Review before retrying scheduled post", tint = DiscordDanger)
                                        }
                                    } else if (post.status == "FAILED") {
                                        IconButton(
                                            onClick = { onRetryScheduledPost(post) },
                                            modifier = Modifier.testTag("retry_scheduled_${post.id}")
                                        ) {
                                            Icon(Icons.Rounded.Refresh, contentDescription = "Retry failed scheduled post", tint = DiscordCyan)
                                        }
                                    }
                                    IconButton(onClick = { onDeleteScheduledPost(post.id) }) {
                                        Icon(Icons.Rounded.Delete, contentDescription = "Delete scheduled post", tint = DiscordDanger)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            else -> {
                val categories = remember(templates) {
                    listOf("ALL") + templates.map { it.category }.filter { it.isNotBlank() }.distinct()
                }
                val tq = templateSearch.trim().lowercase()
                val shownTemplates = remember(templates, templateCategory, tq) {
                    templates.filter { tpl ->
                        val catOk = templateCategory == "ALL" || tpl.category == templateCategory
                        val qOk = tq.isBlank() ||
                            tpl.title.lowercase().contains(tq) ||
                            tpl.content.lowercase().contains(tq) ||
                            tpl.category.lowercase().contains(tq)
                        catOk && qOk
                    }
                }
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RukaField(
                                value = templateSearch,
                                onValueChange = { templateSearch = it },
                                label = "",
                                placeholder = "Search templates...",
                                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = DiscordTextMuted) },
                                trailingIcon = {
                                    if (templateSearch.isNotEmpty()) {
                                        IconButton(onClick = { templateSearch = "" }) {
                                            Icon(Icons.Rounded.Clear, contentDescription = "Clear", tint = DiscordTextMuted)
                                        }
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            )
                            Button(
                                onClick = onSeedStarterTemplates,
                                colors = ButtonDefaults.buttonColors(containerColor = DiscordBlurple),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.height(48.dp)
                            ) {
                                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Starters")
                            }
                        }
                    }

                    if (categories.size > 1) {
                        item {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(categories) { cat ->
                                    FilterChip(
                                        selected = templateCategory == cat,
                                        onClick = { templateCategory = cat },
                                        label = { Text(if (cat == "ALL") "All (${templates.size})" else cat) },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = DiscordBlurple,
                                            selectedLabelColor = Color.White
                                        )
                                    )
                                }
                            }
                        }
                    }

                    items(shownTemplates, key = { it.id }) { tpl ->
                        val parsedDraft = remember(tpl.id, tpl.embedJson) {
                            runCatching { EmbedCodec.fromJson(tpl.embedJson) }.getOrNull()
                        }
                        val stripeColor = parsedDraft?.let { Color(0xFF000000L or (it.colorInt.toLong() and 0xFFFFFFL)) }
                            ?: DiscordBlurple
                        val previewBody = tpl.content.ifBlank { parsedDraft?.description.orEmpty() }
                        Surface(
                            color = DiscordSurface,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(IntrinsicSize.Min),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .width(5.dp)
                                        .fillMaxHeight()
                                        .background(stripeColor)
                                )
                                Row(
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Text(
                                                text = tpl.title,
                                                style = MaterialTheme.typography.titleMedium,
                                                color = DiscordTextPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f, fill = false)
                                            )
                                            StatusPill(label = tpl.category, color = DiscordBlurple)
                                        }
                                        if (previewBody.isNotBlank()) {
                                            Spacer(Modifier.height(4.dp))
                                            Text(
                                                text = previewBody,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = DiscordTextSecondary,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                    if (tpl.embedJson.isNotBlank()) {
                                        IconButton(onClick = { clipboard.setText(AnnotatedString(tpl.embedJson)) }) {
                                            Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy template JSON", tint = DiscordTextSecondary)
                                        }
                                    }
                                    OutlinedButton(onClick = { onLoadTemplate(tpl) }) {
                                        Text("Use")
                                    }
                                    IconButton(onClick = { onDeleteTemplate(tpl.id) }) {
                                        Icon(Icons.Rounded.Delete, contentDescription = "Delete template", tint = DiscordDanger)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    val reviewPost = postAwaitingReviewRetry
    if (reviewPost != null) {
        AlertDialog(
            onDismissRequest = { postAwaitingReviewRetry = null },
            title = { Text("Check Discord before retrying") },
            text = {
                Text(
                    "Ruka was interrupted after delivery began. The message may already exist in ${reviewPost.targetLabel}. Check that channel first. Retrying without checking can create a duplicate.",
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    postAwaitingReviewRetry = null
                    onRetryScheduledPost(reviewPost)
                }) {
                    Text("Retry anyway", color = DiscordDanger)
                }
            },
            dismissButton = {
                TextButton(onClick = { postAwaitingReviewRetry = null }) {
                    Text("Cancel")
                }
            }
        )
    }
}

private fun csvEscape(value: String): String {
    return "\"${value.replace("\"", "\"\"").replace("\r", " ").replace("\n", " ")}\""
}

@Composable
private fun LogsAnalyticsItem(label: String, value: String, color: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(text = value, style = MaterialTheme.typography.titleMedium, color = color)
        Text(text = label, style = MaterialTheme.typography.labelSmall, color = DiscordTextMuted)
    }
}
