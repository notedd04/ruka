package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.BluetoothAudio
import androidx.compose.material.icons.outlined.CallEnd
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.ClosedCaption
import androidx.compose.material.icons.outlined.ClosedCaptionOff
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.MicOff
import androidx.compose.material.icons.outlined.OpenInFull
import androidx.compose.material.icons.outlined.PhoneInTalk
import androidx.compose.material.icons.outlined.VolumeUp
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.voice.VoiceAudioRoute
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
 * 4-form Floating Call Tray adhering to AIO v6 Spec v2 Section 10.8:
 * - Dot (48dp draggable edge-snapping orb)
 * - Pill (56dp calm default docked above tab bar / input)
 * - Peek (last 3 transcript lines, type-while-talking, audio route, captions, chat link)
 * - Full call screen (via tap / swipe up)
 *
 * Uses solid Material 3 theme surface, hairline border, single accent (error only on End),
 * tabular timer figures, and 220-280ms spring morph with reduced-motion fade fallback.
 */
@Composable
fun FloatingCallTray(
    state: VoiceCallUiState,
    owningChatTitle: String = "Current chat",
    buildProgressLabel: String? = null,
    reducedMotionEnabled: Boolean = false,
    leftHandedTrayEnabled: Boolean = false,
    initialForm: CallTrayForm = CallTrayForm.PILL,
    onExpandToFullCall: () -> Unit,
    onToggleMute: () -> Unit,
    onEndCall: () -> Unit,
    onCycleAudioRoute: () -> Unit = {},
    onInterruptSpeaking: () -> Unit = {},
    onSendTypedMessage: (String) -> Unit = {},
    onJumpToChat: () -> Unit = {},
    onOpenSummary: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    var form by remember { mutableStateOf(initialForm) }
    var captionsEnabled by remember { mutableStateOf(true) }
    var typedText by remember { mutableStateOf("") }

    var elapsedSeconds by remember { mutableLongStateOf(0L) }
    var idleSeconds by remember { mutableLongStateOf(0L) }

    // Track call duration & idle guard (5 min prompt / 10 min auto-end per Spec v2 10.8)
    LaunchedEffect(state.isCallRunning, state.phase, state.liveUserPartial) {
        if (!state.isCallRunning) return@LaunchedEffect
        while (state.isCallRunning) {
            delay(1000L)
            elapsedSeconds += 1L
            if (state.phase == VoiceCallPhase.LISTENING && state.liveUserPartial.isBlank()) {
                idleSeconds += 1L
                if (idleSeconds >= 600L) {
                    onEndCall()
                    break
                }
            } else {
                idleSeconds = 0L
            }
        }
    }

    val statusWord = remember(state.phase, state.isMuted, state.waitingResetHint) {
        when {
            state.isMuted -> "Muted"
            state.phase == VoiceCallPhase.CONNECTING || state.phase == VoiceCallPhase.RECONNECTING -> "Reconnecting"
            state.phase == VoiceCallPhase.WAITING -> state.waitingResetHint?.takeIf { it.isNotBlank() }?.let { "Waiting · $it" } ?: "Waiting"
            state.phase == VoiceCallPhase.LISTENING -> "Listening"
            state.phase == VoiceCallPhase.THINKING -> "Thinking"
            state.phase == VoiceCallPhase.SPEAKING -> "Speaking"
            state.phase == VoiceCallPhase.ERROR -> "Paused · Issue"
            else -> "Ready"
        }
    }

    val timerText = remember(elapsedSeconds) {
        val m = elapsedSeconds / 60
        val s = elapsedSeconds % 60
        "%d:%02d".format(m, s)
    }

    val pulseScale = if (!reducedMotionEnabled && (state.phase == VoiceCallPhase.SPEAKING || state.phase == VoiceCallPhase.LISTENING)) {
        val inf = rememberInfiniteTransition(label = "call_orb_pulse")
        val p by inf.animateFloat(
            initialValue = 0.94f,
            targetValue = 1.08f,
            animationSpec = infiniteRepeatable(tween(750), RepeatMode.Reverse),
            label = "orb_scale"
        )
        p + (state.amplitude.coerceIn(0f, 1f) * 0.14f)
    } else {
        1f
    }

    val showIdlePrompt = state.idlePromptVisible || idleSeconds in 300L..599L

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        val density = LocalDensity.current
        val maxWidthPx = with(density) { maxWidth.toPx() }
        val dotSizePx = with(density) { 48.dp.toPx() }
        val maxDotOffsetX = (maxWidthPx - dotSizePx).coerceAtLeast(0f)
        var dotOffsetX by remember(leftHandedTrayEnabled, maxDotOffsetX) {
            mutableFloatStateOf(if (leftHandedTrayEnabled) 0f else maxDotOffsetX)
        }
        var dotOffsetY by remember { mutableFloatStateOf(0f) }

        AnimatedContent(
            targetState = form,
            transitionSpec = {
                if (reducedMotionEnabled) {
                    fadeIn(tween(110)) togetherWith fadeOut(tween(90))
                } else {
                    (fadeIn(tween(130)) + scaleIn(tween(140), initialScale = 0.95f)) togetherWith
                        (fadeOut(tween(100)) + scaleOut(tween(100), targetScale = 0.96f))
                }
            },
            label = "floating_call_tray_morph"
        ) { targetForm ->
            when (targetForm) {
                CallTrayForm.DOT -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 2.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            shadowElevation = 2.dp,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier
                                .offset {
                                    IntOffset(
                                        x = dotOffsetX.roundToInt().coerceIn(0, maxDotOffsetX.roundToInt()),
                                        y = dotOffsetY.roundToInt().coerceIn(-200, 0)
                                    )
                                }
                                .size(48.dp)
                                .pointerInput(maxDotOffsetX) {
                                    detectDragGestures(
                                        onDrag = { change, dragAmount ->
                                            change.consume()
                                            dotOffsetX = (dotOffsetX + dragAmount.x).coerceIn(0f, maxDotOffsetX)
                                            dotOffsetY = (dotOffsetY + dragAmount.y).coerceIn(-200f, 0f)
                                        },
                                        onDragEnd = {
                                            dotOffsetX = if (dotOffsetX < maxDotOffsetX / 2f) 0f else maxDotOffsetX
                                        }
                                    )
                                }
                                .clickable {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    form = CallTrayForm.PILL
                                }
                                .semantics {
                                    contentDescription = "Voice call $statusWord, $timerText. Tap to expand."
                                    liveRegion = LiveRegionMode.Polite
                                }
                                .testTag("call_tray_dot")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Box(
                                    modifier = Modifier
                                        .size(22.dp)
                                        .scale(pulseScale)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(MaterialTheme.colorScheme.primary)
                                )
                                if (state.isMuted) {
                                    Icon(
                                        imageVector = Icons.Outlined.MicOff,
                                        contentDescription = "Muted",
                                        tint = MaterialTheme.colorScheme.onPrimary,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                CallTrayForm.PILL -> {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (showIdlePrompt) {
                            Surface(
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "Still there? Ending soon to save usage.",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.weight(1f)
                                    )
                                    TextButton(onClick = { idleSeconds = 0L }) {
                                        Text("Keep open")
                                    }
                                }
                            }
                        }

                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            shadowElevation = 2.dp,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 56.dp)
                                .pointerInput(Unit) {
                                    detectVerticalDragGestures { _, dragAmount ->
                                        if (dragAmount < -24f) form = CallTrayForm.PEEK
                                        else if (dragAmount > 24f) form = CallTrayForm.DOT
                                    }
                                }
                                .testTag("call_tray_pill")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                if (leftHandedTrayEnabled) {
                                    CallTrayEndAndMuteButtons(
                                        isMuted = state.isMuted,
                                        onToggleMute = {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            onToggleMute()
                                        },
                                        onEndCall = {
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            onEndCall()
                                        }
                                    )
                                }

                                // Mini orb (tapping interrupts speech or expands full call)
                                Box(
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable {
                                            if (state.phase == VoiceCallPhase.SPEAKING) {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                onInterruptSpeaking()
                                            } else {
                                                onExpandToFullCall()
                                            }
                                        }
                                        .testTag("call_tray_orb_btn"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(26.dp)
                                            .scale(pulseScale)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(MaterialTheme.colorScheme.primary)
                                    )
                                    if (state.isMuted) {
                                        Icon(
                                            imageVector = Icons.Outlined.MicOff,
                                            contentDescription = "Muted",
                                            tint = MaterialTheme.colorScheme.onPrimary,
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                }

                                // Status + tabular timer + optional build chip
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clickable { onExpandToFullCall() }
                                        .padding(horizontal = 4.dp)
                                        .semantics { liveRegion = LiveRegionMode.Polite }
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = statusWord,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Medium,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = timerText,
                                            style = MaterialTheme.typography.labelMedium.copy(
                                                fontFeatureSettings = "tnum"
                                            ),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1
                                        )
                                    }
                                    if (!buildProgressLabel.isNullOrBlank()) {
                                        Text(
                                            text = buildProgressLabel,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.clickable { onOpenSummary() }
                                        )
                                    } else if (captionsEnabled) {
                                        val caption = state.liveUserPartial.ifBlank { state.currentReplyPartial }
                                        if (caption.isNotBlank()) {
                                            Text(
                                                text = caption,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }

                                // Peek toggle
                                IconButton(
                                    onClick = { form = CallTrayForm.PEEK },
                                    modifier = Modifier.testTag("call_tray_peek_toggle")
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.KeyboardArrowUp,
                                        contentDescription = "Expand call preview",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }

                                if (!leftHandedTrayEnabled) {
                                    CallTrayEndAndMuteButtons(
                                        isMuted = state.isMuted,
                                        onToggleMute = {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            onToggleMute()
                                        },
                                        onEndCall = {
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            onEndCall()
                                        }
                                    )
                                }
                            }
                        }
                    }
                }

                CallTrayForm.PEEK -> {
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shadowElevation = 2.dp,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .fillMaxWidth()
                            .pointerInput(Unit) {
                                detectVerticalDragGestures { _, dragAmount ->
                                    if (dragAmount > 28f) form = CallTrayForm.PILL
                                    else if (dragAmount < -28f) onExpandToFullCall()
                                }
                            }
                            .testTag("call_tray_peek")
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .clickable { onJumpToChat() }
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(16.dp)
                                            .scale(pulseScale)
                                            .clip(RoundedCornerShape(2.dp))
                                            .background(MaterialTheme.colorScheme.primary)
                                    )
                                    Text(
                                        text = "$statusWord · $timerText",
                                        style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                                        fontWeight = FontWeight.Medium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Icon(
                                        imageVector = Icons.Outlined.ChatBubbleOutline,
                                        contentDescription = "Open owning chat",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Text(
                                        text = owningChatTitle,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Row {
                                    IconButton(
                                        onClick = { form = CallTrayForm.PILL },
                                        modifier = Modifier.testTag("call_tray_collapse_peek")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.KeyboardArrowDown,
                                            contentDescription = "Collapse preview"
                                        )
                                    }
                                    IconButton(
                                        onClick = onExpandToFullCall,
                                        modifier = Modifier.testTag("call_tray_open_full")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.OpenInFull,
                                            contentDescription = "Open full call screen"
                                        )
                                    }
                                }
                            }

                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                            // Last 3 transcript lines (respects captions toggle)
                            if (captionsEnabled) {
                                val recentTurns = state.transcriptTurns.takeLast(3)
                                if (recentTurns.isEmpty()) {
                                    Text(
                                        text = "Live transcript appears here as you speak.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                } else {
                                    recentTurns.forEach { turn ->
                                        Text(
                                            text = "${if (turn.isUser) "You" else "AIO"}: ${turn.text}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = if (turn.isUser) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            } else {
                                Text(
                                    text = "Captions hidden · Audio continues normally.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            // Type while talking
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedTextField(
                                    value = typedText,
                                    onValueChange = { typedText = it },
                                    placeholder = { Text("Type into this call…", style = MaterialTheme.typography.bodySmall) },
                                    singleLine = true,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("call_tray_typed_input")
                                )
                                IconButton(
                                    onClick = {
                                        val msg = typedText.trim()
                                        if (msg.isNotEmpty()) {
                                            idleSeconds = 0L
                                            onSendTypedMessage(msg)
                                            typedText = ""
                                        }
                                    },
                                    modifier = Modifier.testTag("call_tray_send_typed")
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Outlined.Send,
                                        contentDescription = "Send message to call",
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }

                            // Bottom control bar: route, captions, dot shrink, mute, end
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    IconButton(
                                        onClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            onCycleAudioRoute()
                                        },
                                        modifier = Modifier.testTag("call_tray_audio_route")
                                    ) {
                                        Icon(
                                            imageVector = when (state.audioRoute) {
                                                VoiceAudioRoute.SPEAKER -> Icons.Outlined.VolumeUp
                                                VoiceAudioRoute.EARPIECE -> Icons.Outlined.PhoneInTalk
                                                VoiceAudioRoute.BLUETOOTH -> Icons.Outlined.BluetoothAudio
                                            },
                                            contentDescription = "Audio route: ${state.audioRoute.label}",
                                            tint = if (state.audioRoute == VoiceAudioRoute.SPEAKER) {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            } else {
                                                MaterialTheme.colorScheme.primary
                                            }
                                        )
                                    }
                                    IconButton(
                                        onClick = { captionsEnabled = !captionsEnabled },
                                        modifier = Modifier.testTag("call_tray_captions_toggle")
                                    ) {
                                        Icon(
                                            imageVector = if (captionsEnabled) Icons.Outlined.ClosedCaption else Icons.Outlined.ClosedCaptionOff,
                                            contentDescription = if (captionsEnabled) "Hide captions" else "Show captions",
                                            tint = if (captionsEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    TextButton(
                                        onClick = { form = CallTrayForm.DOT },
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    ) {
                                        Text("Shrink")
                                    }
                                }
                                CallTrayEndAndMuteButtons(
                                    isMuted = state.isMuted,
                                    onToggleMute = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onToggleMute()
                                    },
                                    onEndCall = {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        onEndCall()
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CallTrayEndAndMuteButtons(
    isMuted: Boolean,
    onToggleMute: () -> Unit,
    onEndCall: () -> Unit
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(
            onClick = onToggleMute,
            modifier = Modifier.testTag("call_tray_mute_btn")
        ) {
            Icon(
                imageVector = if (isMuted) Icons.Outlined.MicOff else Icons.Outlined.Mic,
                contentDescription = if (isMuted) "Unmute microphone" else "Mute microphone",
                tint = if (isMuted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
            )
        }
        Spacer(Modifier.width(2.dp))
        IconButton(
            onClick = onEndCall,
            modifier = Modifier.testTag("call_tray_end_btn")
        ) {
            Surface(
                color = MaterialTheme.colorScheme.error,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.size(34.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Outlined.CallEnd,
                        contentDescription = "End call",
                        tint = MaterialTheme.colorScheme.onError,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}
