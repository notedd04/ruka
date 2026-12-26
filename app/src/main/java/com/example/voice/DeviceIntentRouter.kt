package com.example.voice

import android.content.Context
import com.example.data.local.PendingVoiceActionDao
import com.example.data.local.PendingVoiceActionEntity
import com.example.engine.DeviceActionHelper
import com.example.engine.DeviceActionOutcome
import org.json.JSONObject
import java.util.Locale
import java.util.UUID

enum class IntentRiskTier {
    SAFE_IMMEDIATE,
    SAFE_AMBIGUOUS,
    SENSITIVE,
    BLOCKED
}

sealed interface VoiceIntentResolution {
    data class ExecutedImmediate(
        val intentName: String,
        val actionJson: String,
        val outcome: DeviceActionOutcome,
        val spokenReply: String
    ) : VoiceIntentResolution

    data class AwaitingSpokenConfirmation(
        val pendingAction: PendingVoiceActionEntity,
        val spokenQuestion: String
    ) : VoiceIntentResolution

    data class ConfirmationResolved(
        val confirmed: Boolean,
        val spokenReply: String,
        val outcome: DeviceActionOutcome? = null,
        val actionJson: String? = null
    ) : VoiceIntentResolution

    data class Blocked(
        val reason: String,
        val spokenReply: String
    ) : VoiceIntentResolution
}

/**
 * Deterministic 4-tier offline-capable device intent router & spoken confirmation manager
 * (TRD v22 Ticket 7).
 *
 * Guarantees:
 * - Zero confirmation cards/buttons for safe voice commands (flashlight, volume, media, timer,
 *   settings, diagnostics, open app) — executes immediately and replies naturally.
 * - Sensitive actions (calls, SMS, emails) require a spoken YES/NO gate stored in Room
 *   [PendingVoiceActionDao] with automatic expiration and barge-in cancellation.
 * - Blocked/destructive commands refuse immediately without invoking any external executor.
 */
object DeviceIntentRouter {

    private const val CONFIRMATION_TTL_MS = 45_000L
    private const val LOW_CONFIDENCE_THRESHOLD = 0.72f

    private val YES_WORDS = setOf(
        "yes", "yeah", "yep", "yup", "confirm", "confirmed", "do it",
        "go ahead", "sure", "ok", "okay", "please do", "yes please", "run it", "send it", "call"
    )
    private val NO_WORDS = setOf(
        "no", "nope", "cancel", "stop", "never mind", "nevermind", "abort", "dont", "don't", "no thanks"
    )

    data class ClassifiedIntent(
        val tier: IntentRiskTier,
        val normalizedIntent: String,
        val actionJson: String,
        val spokenPrompt: String = ""
    )

    fun classifyUtterance(
        transcript: String,
        confidence: Float = 1.0f,
        inputSource: IntentInputSource = IntentInputSource.VOICE_TURN
    ): ClassifiedIntent? {
        val trimmed = transcript.trim()
        if (trimmed.isEmpty() || trimmed.length > 160) return null
        if (inputSource == IntentInputSource.TEXT_CHAT && trimmed.length > 64) return null
        val lower = trimmed.lowercase(Locale.ROOT)

        // Never intercept coding / creation / explanation queries
        val isCodingOrQa = TEXT_CREATION_EXCLUSION_REGEX.containsMatchIn(lower) || Regex(
            """\b(code|explain|how\s+does|why\s+is|javascript)\b"""
        ).containsMatchIn(lower)
        if (isCodingOrQa) return null

        // Tier 4: Blocked / destructive system intents
        if (Regex("""\b(factory reset|wipe phone|erase all data|format storage|rm -rf|delete everything on device|root device)\b""")
                .containsMatchIn(lower)
        ) {
            return ClassifiedIntent(
                tier = IntentRiskTier.BLOCKED,
                normalizedIntent = "blocked_destructive",
                actionJson = "",
                spokenPrompt = "I can't wipe or reset your device."
            )
        }

        // Tier 3: Sensitive / irreversible external communications
        Regex("""^(?:please\s+)?(?:call|dial|phone|ring)\s+(.+)$""").find(lower)?.let { m ->
            val target = m.groupValues[1].trim()
            val digits = target.filter { it.isDigit() || it == '+' || it == '*' || it == '#' }
            val payload = JSONObject().apply {
                put("type", "dial")
                put("number", digits)
                put("target", target)
            }.toString()
            return ClassifiedIntent(
                tier = IntentRiskTier.SENSITIVE,
                normalizedIntent = "dial",
                actionJson = payload,
                spokenPrompt = "Should I open the dialer for ${target.ifBlank { "that number" }}? Say yes or no."
            )
        }
        Regex("""^(?:please\s+)?(?:send\s+)?(?:a\s+)?(?:text|sms|message)\s+(?:to\s+)?(.+)$""").find(lower)?.let { m ->
            val target = m.groupValues[1].trim()
            val payload = JSONObject().apply {
                put("type", "draft_sms")
                put("to", target)
                put("body", "")
            }.toString()
            return ClassifiedIntent(
                tier = IntentRiskTier.SENSITIVE,
                normalizedIntent = "draft_sms",
                actionJson = payload,
                spokenPrompt = "Do you want me to open a message draft to $target? Say yes or no."
            )
        }
        Regex("""^(?:please\s+)?(?:send|compose|write)\s+(?:an\s+)?email\s+(?:to\s+)?(.+)$""").find(lower)?.let { m ->
            val target = m.groupValues[1].trim()
            val payload = JSONObject().apply {
                put("type", "send_email")
                put("to", target)
                put("subject", "")
                put("body", "")
            }.toString()
            return ClassifiedIntent(
                tier = IntentRiskTier.SENSITIVE,
                normalizedIntent = "send_email",
                actionJson = payload,
                spokenPrompt = "Should I start an email draft to $target? Say yes or no."
            )
        }

        // Match direct safe command payloads
        val safeMatch = matchSafeAction(lower, inputSource) ?: return null
        val isAmbiguous = confidence < LOW_CONFIDENCE_THRESHOLD ||
            Regex("""\b(open something|play something|turn it on|do that thing)\b""").containsMatchIn(lower)

        return if (isAmbiguous) {
            ClassifiedIntent(
                tier = IntentRiskTier.SAFE_AMBIGUOUS,
                normalizedIntent = safeMatch.first,
                actionJson = safeMatch.second,
                spokenPrompt = "Just to be sure, should I ${describeIntentShort(safeMatch.first, safeMatch.second)}? Say yes or no."
            )
        } else {
            ClassifiedIntent(
                tier = IntentRiskTier.SAFE_IMMEDIATE,
                normalizedIntent = safeMatch.first,
                actionJson = safeMatch.second
            )
        }
    }

    suspend fun handleVoiceUtterance(
        context: Context,
        dao: PendingVoiceActionDao,
        transcript: String,
        confidence: Float = 1.0f,
        nowMillis: Long = System.currentTimeMillis(),
        inputSource: IntentInputSource = IntentInputSource.VOICE_TURN
    ): VoiceIntentResolution? {
        dao.expireOld(nowMillis)

        // 1. Check any awaiting spoken confirmation first (YES / NO / Barge-in cancellation)
        val awaiting = dao.latestAwaiting()
        if (awaiting != null) {
            if (awaiting.expiresAtMillis <= nowMillis) {
                dao.updateStatus(awaiting.id, "EXPIRED")
            } else {
                val normalized = transcript.trim().lowercase(Locale.ROOT).trimEnd('.', '!', '?')
                if (normalized in YES_WORDS || normalized.startsWith("yes ")) {
                    dao.updateStatus(awaiting.id, "CONFIRMED")
                    val outcome = DeviceActionHelper.executeActionJson(context, awaiting.targetAction)
                    return VoiceIntentResolution.ConfirmationResolved(
                        confirmed = true,
                        spokenReply = outcome.summary,
                        outcome = outcome,
                        actionJson = awaiting.targetAction
                    )
                }
                if (normalized in NO_WORDS || normalized.startsWith("no ") || normalized.startsWith("cancel")) {
                    dao.updateStatus(awaiting.id, "CANCELLED")
                    return VoiceIntentResolution.ConfirmationResolved(
                        confirmed = false,
                        spokenReply = "Cancelled."
                    )
                }
                // Unrelated barge-in utterance cancels pending confirmation immediately and continues routing
                dao.updateStatus(awaiting.id, "CANCELLED")
            }
        }

        val classified = classifyUtterance(transcript, confidence, inputSource) ?: return null
        return when (classified.tier) {
            IntentRiskTier.SAFE_IMMEDIATE -> {
                val outcome = DeviceActionHelper.executeActionJson(context, classified.actionJson)
                VoiceIntentResolution.ExecutedImmediate(
                    intentName = classified.normalizedIntent,
                    actionJson = classified.actionJson,
                    outcome = outcome,
                    spokenReply = outcome.summary
                )
            }
            IntentRiskTier.SAFE_AMBIGUOUS, IntentRiskTier.SENSITIVE -> {
                val pending = PendingVoiceActionEntity(
                    id = "vact_${UUID.randomUUID().toString().replace("-", "").take(12)}",
                    rawTranscript = transcript.take(300),
                    normalizedIntent = classified.normalizedIntent,
                    targetAction = classified.actionJson,
                    confidence = confidence,
                    classification = classified.tier.name,
                    spokenPrompt = classified.spokenPrompt,
                    status = "AWAITING_CONFIRM",
                    expiresAtMillis = nowMillis + CONFIRMATION_TTL_MS,
                    createdAtMillis = nowMillis
                )
                dao.upsert(pending)
                VoiceIntentResolution.AwaitingSpokenConfirmation(
                    pendingAction = pending,
                    spokenQuestion = classified.spokenPrompt
                )
            }
            IntentRiskTier.BLOCKED -> {
                VoiceIntentResolution.Blocked(
                    reason = "Blocked destructive command",
                    spokenReply = classified.spokenPrompt
                )
            }
        }
    }

    enum class IntentInputSource {
        VOICE_TURN,
        TEXT_CHAT
    }

    private val TEXT_CREATION_EXCLUSION_REGEX = Regex(
        """\b(build|create|make\s+(?:a|an|me)|write\s+(?:code|a|an|the)|html|css|javascript|react|vue|svelte|kotlin|python|component|button|page|website|web\s+app|app\s+that|game\s+that|script|song\s+about)\b""",
        RegexOption.IGNORE_CASE
    )

    private val POLITE_PREFIX_REGEX = Regex(
        """^(?:hey\s+aio[\s,!.]*|aio[\s,!.]*|please\s+|can\s+you\s+|could\s+you\s+|would\s+you\s+)+""",
        RegexOption.IGNORE_CASE
    )

    /** Direct zero-button safe match for text chat and voice turn fast-path. */
    fun matchSafeAction(
        lower: String,
        source: IntentInputSource = IntentInputSource.VOICE_TURN
    ): Pair<String, String>? {
        val trimmed = lower.trim().replace(Regex("""[.!?]+$"""), "").trim()
        if (trimmed.isBlank()) return null
        if (source == IntentInputSource.TEXT_CHAT && trimmed.length > 64) return null
        if (TEXT_CREATION_EXCLUSION_REGEX.containsMatchIn(trimmed)) return null

        val cmd = trimmed.replace(POLITE_PREFIX_REGEX, "").trim()
        if (cmd.isBlank()) return null

        return when {
            Regex("""^(?:turn\s+on|switch\s+on|enable|start)\s+(?:the\s+)?(?:flashlight|flash\s*light|torch)$|^(?:flashlight|flash\s*light|torch)\s+on$""").matches(cmd) ->
                "flashlight_on" to """{"type":"flashlight","state":"on"}"""
            Regex("""^(?:turn\s+off|switch\s+off|disable|stop)\s+(?:the\s+)?(?:flashlight|flash\s*light|torch)$|^(?:flashlight|flash\s*light|torch)\s+off$""").matches(cmd) ->
                "flashlight_off" to """{"type":"flashlight","state":"off"}"""
            Regex("""^(?:toggle|flash)\s+(?:the\s+)?(?:flashlight|flash\s*light|torch)$""").matches(cmd) || cmd == "flashlight" || cmd == "torch" ->
                "flashlight_toggle" to """{"type":"flashlight","state":"toggle"}"""
            Regex("""^(?:volume\s+up|turn\s+up(?:\s+the)?\s+volume|louder|increase(?:\s+the)?\s+volume)$""").matches(cmd) ->
                "volume_up" to """{"type":"volume","direction":"up"}"""
            Regex("""^(?:volume\s+down|lower(?:\s+the)?\s+volume|quieter|decrease(?:\s+the)?\s+volume|turn\s+down(?:\s+the)?\s+volume)$""").matches(cmd) ->
                "volume_down" to """{"type":"volume","direction":"down"}"""
            Regex("""^(?:mute(?:\s+the)?\s+(?:volume|sound|audio)|silence\s+volume)$""").matches(cmd) || cmd == "mute" ->
                "volume_mute" to """{"type":"volume","direction":"mute"}"""
            Regex("""^(?:unmute(?:\s+the)?\s*(?:volume|sound|audio)?|restore\s+sound)$""").matches(cmd) ->
                "volume_unmute" to """{"type":"volume","direction":"unmute"}"""
            Regex("""^(?:pause\s+music|stop\s+music|pause\s+media|pause\s+song)$""").matches(cmd) ->
                "media_pause" to """{"type":"media_control","command":"pause"}"""
            Regex("""^(?:resume\s+music|resume\s+media|play\s+music)$""").matches(cmd) ->
                "media_play" to """{"type":"media_control","command":"play"}"""
            Regex("""^(?:next\s+song|skip\s+song|skip\s+track|next\s+track)$""").matches(cmd) ->
                "media_next" to """{"type":"media_control","command":"next"}"""
            Regex("""^(?:previous\s+song|prev\s+song|previous\s+track|last\s+track)$""").matches(cmd) ->
                "media_previous" to """{"type":"media_control","command":"previous"}"""
            Regex("""^(?:open\s+)?(?:wifi|wi-fi)(?:\s+settings)?$""").matches(cmd) ->
                "open_settings_wifi" to """{"type":"open_settings","section":"wifi"}"""
            Regex("""^(?:open\s+)?bluetooth(?:\s+settings)?$""").matches(cmd) ->
                "open_settings_bluetooth" to """{"type":"open_settings","section":"bluetooth"}"""
            Regex("""^(?:open\s+)?(?:phone|device)\s+settings$|^open\s+settings$""").matches(cmd) ->
                "open_settings_main" to """{"type":"open_settings","section":"main"}"""
            Regex("""^(?:check\s+)?(?:device\s+health|battery\s+status|phone\s+diagnostics|check\s+ram|check\s+storage)$""").matches(cmd) ->
                "device_diagnostics" to """{"type":"device_diagnostics"}"""
            else -> {
                val timerMatch = Regex("""^(?:set\s+(?:a\s+)?)?timer\s+(?:for\s+)?(\d+)\s*(seconds?|secs?|minutes?|mins?|hours?|hrs?)(?:\s+(?:called|for|named)\s+(.+))?$""").find(cmd)
                val openMatch = Regex("""^(?:open|launch)\s+([a-z0-9 ._-]{2,32})$""").find(cmd)
                when {
                    timerMatch != null -> {
                        val num = (timerMatch.groupValues[1].toIntOrNull() ?: 5).coerceAtLeast(1)
                        val unit = timerMatch.groupValues[2].lowercase(Locale.ROOT)
                        val secs = when {
                            unit.startsWith("h") -> num * 3600
                            unit.startsWith("m") -> num * 60
                            else -> num
                        }
                        val label = timerMatch.groupValues[3].trim().ifBlank { "Timer" }
                        val json = JSONObject().apply {
                            put("type", "set_timer")
                            put("seconds", secs)
                            put("message", label)
                        }.toString()
                        "set_timer" to json
                    }
                    openMatch != null -> {
                        val appName = openMatch.groupValues[1].trim()
                        val json = JSONObject().apply {
                            put("type", "open_app")
                            put("app", appName)
                        }.toString()
                        "open_app" to json
                    }
                    else -> null
                }
            }
        }
    }

    private fun describeIntentShort(intentName: String, actionJson: String): String {
        val spec = DeviceActionHelper.parseActionSpec(actionJson)
        return spec?.title?.lowercase(Locale.ROOT) ?: intentName.replace('_', ' ')
    }
}
