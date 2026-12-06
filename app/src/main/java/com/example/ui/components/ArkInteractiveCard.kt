package com.example.ui.components

import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Fullscreen
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.engine.ArkProject
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalAioVisualTokens

@Composable
fun ArkInteractiveCard(
    project: ArkProject,
    onOpenInStudio: (ArkProject) -> Unit,
    modifier: Modifier = Modifier
) {
    var isExpanded by remember { mutableStateOf(false) }
    var showFullscreenArcade by remember { mutableStateOf(false) }
    var showConsole by remember { mutableStateOf(false) }
    var reloadNonce by remember { mutableIntStateOf(0) }
    val consoleLogs = remember(project.id) { mutableStateListOf<StageConsoleEntry>() }
    val context = LocalContext.current
    val tokens = LocalAioVisualTokens.current

    StudioCard(
        highlighted = isExpanded,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    NeumorphicGlassIconBadge(
                        size = 40.dp,
                        cornerRadius = 12.dp,
                        highlighted = isExpanded,
                        studioIconKind = StudioIconKind.ARK,
                        iconSize = 20.dp
                    )
                    Column {
                        Text(project.title, style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = "${project.category.label} · Ark Engine",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                OutlinedButton(
                    onClick = { isExpanded = !isExpanded },
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier.testTag("ark_toggle_play_btn")
                ) {
                    Icon(
                        imageVector = if (isExpanded) Icons.Outlined.Close else Icons.Outlined.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(if (isExpanded) "Hide" else "Play")
                }
            }

            Text(
                text = project.description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            AnimatedVisibility(visible = isExpanded) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(360.dp),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, tokens.glowPrimary.copy(alpha = 0.28f))
                    ) {
                        ArkWebStageView(
                            project = project,
                            reloadNonce = reloadNonce,
                            onConsoleLog = { entry ->
                                if (consoleLogs.size >= 60) consoleLogs.removeAt(0)
                                consoleLogs.add(entry)
                            },
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    val errorCount = consoleLogs.count { it.level == "ERROR" }
                    AnimatedVisibility(visible = showConsole || errorCount > 0) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(
                                1.dp,
                                if (errorCount > 0) MaterialTheme.colorScheme.error.copy(alpha = 0.45f)
                                else MaterialTheme.colorScheme.outlineVariant
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = if (errorCount > 0) "Runtime Diagnostics ($errorCount errors)" else "Console (${consoleLogs.size})",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (errorCount > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                                    )
                                    TextButton(onClick = {
                                        consoleLogs.clear()
                                        showConsole = false
                                    }) { Text("Clear") }
                                }
                                consoleLogs.takeLast(5).forEach { entry ->
                                    Text(
                                        text = "[${entry.level} L${entry.line}] ${entry.message}",
                                        fontFamily = JetBrainsMonoFamily,
                                        fontSize = 10.sp,
                                        color = if (entry.level == "ERROR") MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            IconButton(
                                onClick = {
                                    consoleLogs.clear()
                                    reloadNonce++
                                },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(Icons.Outlined.Refresh, contentDescription = "Reset Stage")
                            }
                            IconButton(
                                onClick = { showFullscreenArcade = true },
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("ark_fullscreen_arcade_btn")
                            ) {
                                Icon(Icons.Outlined.Fullscreen, contentDescription = "Fullscreen Arcade Mode")
                            }
                            IconButton(
                                onClick = { showConsole = !showConsole },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(
                                    Icons.Outlined.BugReport,
                                    contentDescription = "Toggle Stage Console",
                                    tint = if (errorCount > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(
                                onClick = {
                                    com.example.engine.ArkProjectBundler.exportStandaloneHtml(
                                        context = context,
                                        title = project.title,
                                        htmlContent = project.htmlContent
                                    ).onSuccess { uri ->
                                        runCatching {
                                            com.example.engine.ArkProjectBundler.shareExportedUri(
                                                context = context,
                                                uri = uri,
                                                mimeType = "text/html",
                                                chooserTitle = "Export Ark HTML",
                                                subject = "${project.title}.html"
                                            )
                                        }
                                    }
                                },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(Icons.Outlined.Share, contentDescription = "Share HTML")
                            }
                        }

                        Button(
                            onClick = { onOpenInStudio(project) },
                            shape = RoundedCornerShape(999.dp),
                            modifier = Modifier.testTag("ark_open_studio_btn")
                        ) {
                            Text("Ark Studio")
                        }
                    }
                }
            }
        }
    }

    if (showFullscreenArcade) {
        FullscreenArcadeDialog(
            project = project,
            reloadNonce = reloadNonce,
            onReload = {
                consoleLogs.clear()
                reloadNonce++
            },
            onDismiss = { showFullscreenArcade = false }
        )
    }
}
