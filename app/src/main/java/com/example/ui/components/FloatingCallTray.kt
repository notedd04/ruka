package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.CallEnd
import androidx.compose.material.icons.outlined.ClosedCaption
import androidx.compose.material.icons.outlined.Fullscreen
import androidx.compose.material.icons.outlined.Headset
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.MicOff
import androidx.compose.material.icons.outlined.Send
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.voice.VoiceCallPhase
import com.example.voice.VoiceCallUiState
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

enum class CallTrayForm {
    DOT,
    PILL,
    PEEK
}

/**
 * Clean, Calm 4-form Floating Call Tray per Spec §10.8:
 * - [CallTrayForm.DOT]: 48 dp draggable orb alone, snaps to screen edge.
 * - [CallTrayForm.PILL]: 56 dp tall floating pill with mini-orb, state word, timer, Mute and End.
 * - [CallTrayForm.PEEK]: swipe up / pull up shows last 3 transcript lines, type-while-talking input,
 *   audio route, captions toggle, and chat title link.
 * - [Full]: reached by tapping the pill or the full-screen icon.
 */
@Composable
fun FloatingCallTray(
    state: VoiceCallUiState,
    boundChatTitle: String = "Active Chat",
    reducedMotion: Boolean = false,
    leftHandedMode: Boolean = false,
    onExpandToFull: () -> Unit,
    onToggleMute: () -> Unit,
    onEndCall: () -> Unit,
    onSendTypedMessage: (String) -> Unit = {},
    onJumpToChat: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current

    var form by rememberSaveable { mutableStateOf(CallTrayForm.PILL) }
    var captionsEnabled by rememberSaveable { mutableStateOf(true) }
    var audioRouteSpeaker by rememberSaveable { mutableStateOf(true) }
    var typedDraft by rememberSaveable { mutableStateOf("") }

    // Call duration timer in seconds
    var elapsedSeconds by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(state.isOpen) {
        while (state.isOpen) {
            delay(1000L)
            elapsedSeconds++
        }
    }

    val formattedTimer = remember(elapsedSeconds) {
        val mins = elapsedSeconds / 60
        val secs = elapsedSeconds % 60
        String.format(java.util.Locale.US, "%02d:%02d", mins, secs)
    }

    // Mini-orb pulse animation
    val infiniteTransition = rememberInfiniteTransition(label = "tray_orb")
    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 0.92f,
        targetValue = 1.08f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = if (state.phase == VoiceCallPhase.SPEAKING) 600 else 1400,
                easing = if (reducedMotion) LinearEasing else FastOutSlowInEasing
            ),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse_scale"
    )

    // State word per Spec §10.8
    val stateWord = when {
        state.isMuted -> "Muted"
        state.phase == VoiceCallPhase.LISTENING -> "Listening"
        state.phase == VoiceCallPhase.THINKING -> "Thinking"
        state.phase == VoiceCallPhase.SPEAKING -> "Speaking"
        state.phase == VoiceCallPhase.CONNECTING -> "Connecting"
        state.phase == VoiceCallPhase.ERROR -> "Reconnecting"
        else -> "Ready"
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .testTag("floating_call_tray_root")
    ) {
        val maxW = constraints.maxWidth.toFloat()
        val maxH = constraints.maxHeight.toFloat()

        var dotOffsetX by remember { mutableFloatStateOf(if (leftHandedMode) 16f else (maxW - 64f * density.density)) }
        var dotOffsetY by remember { mutableFloatStateOf(maxH * 0.45f) }

        when (form) {
            CallTrayForm.DOT -> {
                // Form 1: Dot (48 dp draggable orb alone, snaps to edge per Spec §10.8)
                Box(
                    modifier = Modifier
                        .offset { IntOffset(dotOffsetX.roundToInt(), dotOffsetY.roundToInt()) }
                        .size(48.dp)
                        .shadow(4.dp, CircleShape)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surface)
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
                        .pointerInput(Unit) {
                            detectDragGestures(
                                onDragEnd = {
                                    // Snap to nearest horizontal edge
                                    val screenMid = maxW / 2f
                                    dotOffsetX = if (dotOffsetX < screenMid) 16f else (maxW - 48f * density.density - 16f)
                                }
                            ) { change, dragAmount ->
                                change.consume()
                                dotOffsetX = (dotOffsetX + dragAmount.x).coerceIn(12f, maxW - 48f * density.density - 12f)
                                dotOffsetY = (dotOffsetY + dragAmount.y).coerceIn(60f, maxH - 120f * density.density)
                            }
                        }
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            form = CallTrayForm.PILL
                        }
                        .testTag("floating_call_tray_dot"),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size((26.dp * (if (reducedMotion) 1f else pulseScale)))
                            .clip(CircleShape)
                            .background(
                                if (state.isMuted) MaterialTheme.colorScheme.outline
                                else MaterialTheme.colorScheme.primary
                            )
                    )
                }
            }

            CallTrayForm.PILL -> {
                // Form 2: Pill (default, 56 dp tall, floating with 12 dp margins per Spec §10.8)
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 12.dp, vertical = 12.dp),
                    contentAlignment = Alignment.BottomCenter
                ) {
                    Surface(
                        shape = RoundedCornerShape(28.dp),
                        color = MaterialTheme.colorScheme.surface,
                        tonalElevation = 6.dp,
                        shadowElevation = 6.dp,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 520.dp)
                            .height(56.dp)
                            .clickable {
                                // Tap to expand to Peek
                                form = CallTrayForm.PEEK
                            }
                            .testTag("floating_call_tray_pill")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            // Left section (or right in left-handed mode): Mini orb + State word + timer
                            val infoSection = @Composable {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    // Mini orb
                                    Box(
                                        modifier = Modifier
                                            .size(28.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.surfaceVariant)
                                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size((16.dp * (if (reducedMotion) 1f else pulseScale)))
                                                .clip(CircleShape)
                                                .background(
                                                    if (state.isMuted) MaterialTheme.colorScheme.outline
                                                    else MaterialTheme.colorScheme.primary
                                                )
                                        )
                                    }

                                    Column(verticalArrangement = Arrangement.Center) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Text(
                                                text = stateWord,
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            Text(
                                                text = "·",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.outline
                                            )
                                            Text(
                                                text = formattedTimer,
                                                style = MaterialTheme.typography.bodySmall,
                                                fontFamily = FontFamily.Monospace,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }

                                        // Optional live caption line
                                        if (captionsEnabled && (state.liveUserPartial.isNotBlank() || state.currentReplyPartial.isNotBlank())) {
                                            val captionText = if (state.currentReplyPartial.isNotBlank()) state.currentReplyPartial else state.liveUserPartial
                                            Text(
                                                text = captionText,
                                                style = MaterialTheme.typography.labelSmall,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                color = MaterialTheme.colorScheme.outline
                                            )
                                        }
                                    }
                                }
                            }

                            // Controls section: Mute & End buttons (48 dp touch targets)
                            val controlsSection = @Composable {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    // Shrink to Dot icon
                                    IconButton(
                                        onClick = { form = CallTrayForm.DOT },
                                        modifier = Modifier
                                            .size(48.dp)
                                            .testTag("tray_shrink_to_dot_btn")
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(10.dp)
                                                .clip(CircleShape)
                                                .background(MaterialTheme.colorScheme.outline)
                                        )
                                    }

                                    // One-tap Mute
                                    IconButton(
                                        onClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            onToggleMute()
                                        },
                                        modifier = Modifier
                                            .size(48.dp)
                                            .testTag("tray_mute_btn")
                                    ) {
                                        Icon(
                                            imageVector = if (state.isMuted) Icons.Outlined.MicOff else Icons.Outlined.Mic,
                                            contentDescription = if (state.isMuted) "Unmute call" else "Mute call",
                                            tint = if (state.isMuted) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }

                                    // One-tap End (alarm red tint, firm haptic per Spec §10.8)
                                    IconButton(
                                        onClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            onEndCall()
                                        },
                                        modifier = Modifier
                                            .size(48.dp)
                                            .testTag("tray_end_call_btn")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.CallEnd,
                                            contentDescription = "End voice call",
                                            tint = MaterialTheme.colorScheme.error,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            }

                            if (leftHandedMode) {
                                controlsSection()
                                infoSection()
                            } else {
                                infoSection()
                                controlsSection()
                            }
                        }
                    }
                }
            }

            CallTrayForm.PEEK -> {
                // Form 3: Peek (pull up shows last 3 turns, type-while-talking, route selector, captions toggle)
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 12.dp, vertical = 12.dp),
                    contentAlignment = Alignment.BottomCenter
                ) {
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = MaterialTheme.colorScheme.surface,
                        tonalElevation = 8.dp,
                        shadowElevation = 8.dp,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 560.dp)
                            .testTag("floating_call_tray_peek")
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            // Header row: chat name link + timer + expand to full + collapse to pill
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.clickable {
                                        onJumpToChat()
                                    }
                                ) {
                                    Text(
                                        text = boundChatTitle,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.widthIn(max = 200.dp)
                                    )
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Outlined.ArrowForward,
                                        contentDescription = "Go to bound chat",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }

                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = formattedTimer,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontFamily = FontFamily.Monospace,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )

                                    // Expand to Full call screen
                                    IconButton(
                                        onClick = onExpandToFull,
                                        modifier = Modifier.size(48.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Fullscreen,
                                            contentDescription = "Open full call screen",
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }

                                    // Collapse back to Pill
                                    IconButton(
                                        onClick = { form = CallTrayForm.PILL },
                                        modifier = Modifier.size(48.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .width(16.dp)
                                                .height(3.dp)
                                                .clip(RoundedCornerShape(2.dp))
                                                .background(MaterialTheme.colorScheme.outline)
                                        )
                                    }
                                }
                            }

                            // Last 3 transcript turns (Spec §10.8)
                            val recentTurns = state.transcriptTurns.takeLast(3)
                            if (recentTurns.isNotEmpty()) {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    recentTurns.forEach { turn ->
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalAlignment = Alignment.Top
                                        ) {
                                            Text(
                                                text = if (turn.isUser) "You:" else "AIO:",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = if (turn.isUser) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary
                                            )
                                            Text(
                                                text = turn.text,
                                                style = MaterialTheme.typography.bodySmall,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                        }
                                    }
                                }
                            }

                            // Route Selector & Captions toggle
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                // Audio route toggle (Speaker vs Earpiece/Headset)
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = if (audioRouteSpeaker) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    modifier = Modifier.clickable {
                                        audioRouteSpeaker = !audioRouteSpeaker
                                    }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (audioRouteSpeaker) Icons.AutoMirrored.Outlined.VolumeUp else Icons.Outlined.Headset,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text(
                                            text = if (audioRouteSpeaker) "Speaker" else "Earpiece",
                                            style = MaterialTheme.typography.labelMedium
                                        )
                                    }
                                }

                                // Captions toggle
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = if (captionsEnabled) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    modifier = Modifier.clickable {
                                        captionsEnabled = !captionsEnabled
                                    }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.ClosedCaption,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text(
                                            text = if (captionsEnabled) "Captions ON" else "Captions OFF",
                                            style = MaterialTheme.typography.labelMedium
                                        )
                                    }
                                }
                            }

                            // Type while talking text field (Spec §10.8)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedTextField(
                                    value = typedDraft,
                                    onValueChange = { typedDraft = it },
                                    placeholder = { Text("Type while talking...", style = MaterialTheme.typography.bodySmall) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("tray_type_while_talking_input"),
                                    shape = RoundedCornerShape(12.dp),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                                        unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant
                                    ),
                                    singleLine = true
                                )
                                IconButton(
                                    onClick = {
                                        val text = typedDraft.trim()
                                        if (text.isNotBlank()) {
                                            onSendTypedMessage(text)
                                            typedDraft = ""
                                        }
                                    },
                                    enabled = typedDraft.isNotBlank(),
                                    modifier = Modifier
                                        .size(48.dp)
                                        .testTag("tray_send_typed_btn")
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Send,
                                        contentDescription = "Send typed message into call",
                                        tint = if (typedDraft.isNotBlank()) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }

                            // Bottom actions row: Mute & End Call
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (state.isMuted) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceVariant,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    modifier = Modifier
                                        .clickable {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            onToggleMute()
                                        }
                                        .testTag("peek_mute_btn")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (state.isMuted) Icons.Outlined.MicOff else Icons.Outlined.Mic,
                                            contentDescription = null,
                                            tint = if (state.isMuted) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Text(
                                            text = if (state.isMuted) "Unmute" else "Mute",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = if (state.isMuted) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }

                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.4f)),
                                    modifier = Modifier
                                        .clickable {
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            onEndCall()
                                        }
                                        .testTag("peek_end_call_btn")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.CallEnd,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.error,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Text(
                                            text = "End Call",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.error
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
