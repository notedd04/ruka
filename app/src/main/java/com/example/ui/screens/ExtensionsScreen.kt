package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.ExtensionEntity
import com.example.data.local.ProactiveJobEntity
import com.example.ui.components.StudioBannerHeader
import com.example.ui.components.StudioCard
import com.example.ui.components.StudioGradientStyle
import com.example.ui.components.StudioIconKind
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.SpaceGroteskFamily

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ExtensionsScreen(
    extensions: List<ExtensionEntity>,
    proactiveJobs: List<ProactiveJobEntity>,
    onToggleExtension: (ExtensionEntity) -> Unit,
    onRegisterCustomProvider: (name: String, endpointUrl: String, modelId: String, apiKey: String) -> Unit,
    onToggleJob: (ProactiveJobEntity) -> Unit,
    onRunJobNow: (ProactiveJobEntity) -> Unit,
    onCreateJob: (name: String, jobType: String, target: String, intervalMin: Int) -> Unit,
    modifier: Modifier = Modifier
) {
    var showAddProviderDialog by remember { mutableStateOf(false) }
    var extName by remember { mutableStateOf("") }
    var extUrl by remember { mutableStateOf("") }
    var extModel by remember { mutableStateOf("") }
    var extKey by remember { mutableStateOf("") }

    var showAddJobDialog by remember { mutableStateOf(false) }
    var jobName by remember { mutableStateOf("") }
    var jobType by remember { mutableStateOf("WEB_TOPIC") }
    var jobTarget by remember { mutableStateOf("") }
    var jobIntervalMinutes by remember { mutableStateOf(60) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            StudioBannerHeader(
                title = "Add-ons & Background Monitors",
                subtitle = "Connect custom AI endpoints and scheduled research or repo checks.",
                badge = "EXTENSIBLE PLATFORM",
                studioIconKind = StudioIconKind.EXTENSIONS,
                style = StudioGradientStyle.AURORA
            )
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Installed Extensions (${extensions.size})",
                    style = MaterialTheme.typography.titleMedium,
                    fontFamily = SpaceGroteskFamily
                )
                Button(
                    onClick = { showAddProviderDialog = true },
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier.testTag("extension_add_provider_btn")
                ) {
                    Icon(Icons.Outlined.Add, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Custom Provider")
                }
            }
        }

        items(extensions, key = { it.id }) { ext ->
            StudioCard {
                Row(
                    modifier = Modifier.padding(18.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("${ext.name} v${ext.version}", style = MaterialTheme.typography.titleSmall, fontFamily = SpaceGroteskFamily)
                        Text(ext.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            text = "Permissions: ${ext.permissionsCsv}",
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 10.5.sp,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Switch(
                        checked = ext.enabled,
                        onCheckedChange = { onToggleExtension(ext) },
                        modifier = Modifier.testTag("toggle_ext_${ext.id}")
                    )
                }
            }
        }

        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Proactive Background Monitors",
                    style = MaterialTheme.typography.titleMedium,
                    fontFamily = SpaceGroteskFamily
                )
                OutlinedButton(
                    onClick = { showAddJobDialog = true },
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier.testTag("proactive_add_job_btn")
                ) {
                    Icon(Icons.Outlined.Add, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Add Monitor")
                }
            }
        }

        items(proactiveJobs, key = { it.id }) { job ->
            StudioCard {
                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(job.name, style = MaterialTheme.typography.titleSmall, fontFamily = SpaceGroteskFamily)
                            Text(
                                text = "${job.jobType} · Every ${job.intervalMinutes}m",
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 10.5.sp,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Switch(checked = job.active, onCheckedChange = { onToggleJob(job) })
                    }
                    Text(job.lastSummary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    OutlinedButton(
                        onClick = { onRunJobNow(job) },
                        shape = RoundedCornerShape(999.dp),
                        modifier = Modifier.testTag("run_job_now_${job.id}")
                    ) {
                        Icon(Icons.Outlined.PlayArrow, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Run Check Now")
                    }
                }
            }
        }
    }

    if (showAddProviderDialog) {
        AlertDialog(
            onDismissRequest = { showAddProviderDialog = false },
            title = { Text("Register OpenAI-Compatible Provider") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = extName, onValueChange = { extName = it }, label = { Text("Provider Name") }, singleLine = true)
                    OutlinedTextField(value = extUrl, onValueChange = { extUrl = it }, label = { Text("Base URL (https://.../v1)") }, singleLine = true)
                    OutlinedTextField(value = extModel, onValueChange = { extModel = it }, label = { Text("Default Model ID") }, singleLine = true)
                    OutlinedTextField(value = extKey, onValueChange = { extKey = it }, label = { Text("Bearer Key (Optional)") }, singleLine = true)
                }
            },
            confirmButton = {
                Button(
                    enabled = extUrl.isNotBlank(),
                    onClick = {
                        onRegisterCustomProvider(extName, extUrl, extModel, extKey)
                        extName = ""; extUrl = ""; extModel = ""; extKey = ""
                        showAddProviderDialog = false
                    }
                ) { Text("Authorize & Register") }
            },
            dismissButton = {
                TextButton(onClick = { showAddProviderDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showAddJobDialog) {
        AlertDialog(
            onDismissRequest = { showAddJobDialog = false },
            title = { Text("Create Proactive Monitor") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(value = jobName, onValueChange = { jobName = it }, label = { Text("Monitor Name") }, singleLine = true)
                    Text("Monitor Type", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(
                            "WEB_TOPIC" to "Web Topic",
                            "REPO_WATCH" to "Repo / URL",
                            "RESEARCH_FEED" to "Model Feed"
                        ).forEach { (typeKey, typeLabel) ->
                            FilterChip(
                                selected = jobType == typeKey,
                                onClick = { jobType = typeKey },
                                label = { Text(typeLabel, style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }
                    OutlinedTextField(
                        value = jobTarget,
                        onValueChange = { jobTarget = it },
                        label = {
                            Text(
                                when (jobType) {
                                    "REPO_WATCH" -> "GitHub owner/repo or URL"
                                    "RESEARCH_FEED" -> "Catalog feed URL (optional)"
                                    else -> "Topic query or URL"
                                }
                            )
                        },
                        singleLine = true
                    )
                    Text("Check Interval", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(15 to "15m", 60 to "1h", 360 to "6h", 1440 to "24h").forEach { (mins, label) ->
                            FilterChip(
                                selected = jobIntervalMinutes == mins,
                                onClick = { jobIntervalMinutes = mins },
                                label = { Text(label, style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = jobName.isNotBlank() || jobTarget.isNotBlank(),
                    onClick = {
                        onCreateJob(jobName, jobType, jobTarget, jobIntervalMinutes)
                        jobName = ""; jobTarget = ""
                        showAddJobDialog = false
                    }
                ) { Text("Schedule") }
            },
            dismissButton = {
                TextButton(onClick = { showAddJobDialog = false }) { Text("Cancel") }
            }
        )
    }
}
