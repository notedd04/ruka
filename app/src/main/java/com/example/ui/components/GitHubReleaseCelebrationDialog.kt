package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.ui.theme.JetBrainsMonoFamily
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun GitHubReleaseCelebrationDialog(
    releaseResultSummary: String,
    onDismiss: () -> Unit,
    onOpenUrl: (String) -> Unit
) {
    val url = releaseResultSummary.substringAfter("(", "").substringBefore(")", "").trim()
    val hasUrl = url.startsWith("https://")

    var entered by remember { mutableStateOf(false) }
    val checkProgress = remember { Animatable(0f) }
    val confettiProgress = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        entered = true
        confettiProgress.animateTo(1f, tween(durationMillis = 460, easing = FastOutSlowInEasing))
    }
    LaunchedEffect(Unit) {
        checkProgress.animateTo(1f, tween(durationMillis = 280, delayMillis = 60, easing = FastOutSlowInEasing))
    }

    val haloScale by animateFloatAsState(
        targetValue = if (entered) 1f else 0.85f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium),
        label = "release_halo_scale"
    )

    Dialog(onDismissRequest = onDismiss) {
        AnimatedVisibility(
            visible = entered,
            enter = fadeIn(tween(130)) + scaleIn(
                initialScale = 0.92f,
                animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium)
            ),
            exit = fadeOut(tween(90)) + scaleOut(targetScale = 0.94f)
        ) {
            val primaryColor = MaterialTheme.colorScheme.primary
            val tertiaryColor = MaterialTheme.colorScheme.tertiary
            val onPrimary = MaterialTheme.colorScheme.onPrimary
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 0.dp,
                border = BorderStroke(1.dp, primaryColor.copy(alpha = 0.35f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("github_release_celebration_dialog")
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(92.dp)
                            .semantics { contentDescription = "Celebratory release checkmark" },
                        contentAlignment = Alignment.Center
                    ) {
                        // Celebratory confetti burst + radial pulse
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val cx = size.width / 2f
                            val cy = size.height / 2f
                            val p = confettiProgress.value
                            val burstRadius = (size.minDimension * 0.48f) * (0.35f + 0.65f * p)
                            val dotAlpha = (1f - p * 0.55f).coerceIn(0f, 1f)
                            val colors = listOf(
                                primaryColor,
                                Color(0xFF10B981),
                                Color(0xFFF59E0B),
                                tertiaryColor
                            )
                            for (i in 0 until 8) {
                                val angle = (i * (2.0 * PI / 8.0)) - PI / 6.0
                                val dist = burstRadius * if (i % 2 == 0) 1.0f else 0.78f
                                val pt = Offset(
                                    x = cx + (cos(angle) * dist).toFloat(),
                                    y = cy + (sin(angle) * dist).toFloat()
                                )
                                drawCircle(
                                    color = colors[i % colors.size].copy(alpha = dotAlpha),
                                    radius = if (i % 2 == 0) 3.5.dp.toPx() else 2.5.dp.toPx(),
                                    center = pt
                                )
                            }
                        }

                        Box(
                            modifier = Modifier
                                .size((74f * haloScale).dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    Brush.radialGradient(
                                        listOf(
                                            Color(0xFF10B981).copy(alpha = 0.28f),
                                            primaryColor.copy(alpha = 0.04f)
                                        )
                                    )
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = Color(0xFF10B981),
                                modifier = Modifier.size(52.dp)
                            ) {
                                Canvas(modifier = Modifier.fillMaxSize()) {
                                    val w = size.width
                                    val h = size.height
                                    val fullPath = Path().apply {
                                        moveTo(w * 0.28f, h * 0.52f)
                                        lineTo(w * 0.44f, h * 0.68f)
                                        lineTo(w * 0.74f, h * 0.34f)
                                    }
                                    val pm = PathMeasure()
                                    pm.setPath(fullPath, false)
                                    val animatedPath = Path()
                                    pm.getSegment(0f, pm.length * checkProgress.value, animatedPath, true)
                                    drawPath(
                                        path = animatedPath,
                                        color = onPrimary,
                                        style = Stroke(
                                            width = 3.4.dp.toPx(),
                                            cap = StrokeCap.Square,
                                            join = StrokeJoin.Miter
                                        )
                                    )
                                }
                            }
                        }
                    }

                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "Release Successfully Published",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Tag generated, verified, and pushed to GitHub with release assets attached.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }

                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = releaseResultSummary,
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(12.dp),
                            maxLines = 4
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        OutlinedButton(
                            onClick = onDismiss,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("release_dialog_dismiss_btn")
                        ) {
                            Text("Done")
                        }
                        if (hasUrl) {
                            Button(
                                onClick = { onOpenUrl(url) },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("release_dialog_open_url_btn")
                            ) {
                                Icon(Icons.AutoMirrored.Outlined.OpenInNew, null, Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("View on GitHub")
                            }
                        }
                    }
                }
            }
        }
    }
}
