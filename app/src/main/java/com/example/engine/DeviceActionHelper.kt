package com.example.engine

import android.app.Activity
import android.app.ActivityManager
import android.app.SearchManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.PowerManager
import android.os.StatFs
import android.os.SystemClock
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.provider.MediaStore
import android.provider.Settings
import android.view.KeyEvent
import android.widget.Toast
import org.json.JSONObject
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

import android.Manifest
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class DeviceActionOutcome(
    val launched: Boolean,
    val summary: String,
    val detail: String? = null,
    val requiredPermission: String? = null
)

data class PendingPermissionAction(
    val permission: String,
    val rawJson: String,
    val rationale: String
)

/**
 * lightweight one-shot bus so any auto-run device command that needs a runtime Android
 * permission (such as CAMERA for torch on restrictive OEM ROMs) opens the system dialog
 * immediately and retries the exact action once granted.
 */
object PendingDevicePermissionBus {
    private val _pending = MutableStateFlow<PendingPermissionAction?>(null)
    val pending: StateFlow<PendingPermissionAction?> = _pending.asStateFlow()

    fun request(permission: String, rawJson: String, rationale: String) {
        _pending.value = PendingPermissionAction(permission, rawJson, rationale)
    }

    fun consume(): PendingPermissionAction? {
        val current = _pending.value
        _pending.value = null
        return current
    }
}

data class DeviceDiagnosticsSnapshot(
    val deviceModel: String,
    val androidVersion: String,
    val sdkInt: Int,
    val totalRamMb: Long,
    val availableRamMb: Long,
    val lowMemory: Boolean,
    val freeStorageGb: Double,
    val totalStorageGb: Double,
    val batteryPercent: Int,
    val isCharging: Boolean,
    val batteryTempC: Double?,
    val networkTransport: String,
    val thermalNote: String?
) {
    fun toCompactPromptLine(): String = buildString {
        append("Device: $deviceModel · Android $androidVersion (API $sdkInt)")
        append(" | RAM: ${availableRamMb}MB free / ${totalRamMb}MB total")
        if (lowMemory) append(" [LOW RAM]")
        append(String.format(Locale.US, " | Storage: %.1fGB free / %.1fGB total", freeStorageGb, totalStorageGb))
        if (batteryPercent >= 0) {
            append(" | Battery: $batteryPercent%${if (isCharging) " (charging)" else ""}")
        }
        if (batteryTempC != null) {
            append(String.format(Locale.US, " %.1f°C", batteryTempC))
        }
        append(" | Network: $networkTransport")
        if (!thermalNote.isNullOrBlank()) append(" | Thermal: $thermalNote")
    }

    fun toDisplaySummary(): String = buildString {
        append("RAM: ${availableRamMb} MB free of ${totalRamMb} MB")
        if (lowMemory) append(" (Low memory pressure)")
        append(String.format(Locale.US, "\nStorage: %.1f GB free of %.1f GB", freeStorageGb, totalStorageGb))
        if (batteryPercent >= 0) {
            append("\nBattery: $batteryPercent%${if (isCharging) " · Charging" else ""}")
            if (batteryTempC != null) append(String.format(Locale.US, " · %.1f°C", batteryTempC))
        }
        append("\nNetwork: $networkTransport · Android $androidVersion ($deviceModel)")
        if (!thermalNote.isNullOrBlank()) append("\nThermal: $thermalNote")
    }
}

data class ParsedAioAction(
    val type: String,
    val title: String,
    val subtitle: String,
    val buttonLabel: String,
    val rawJson: String,
    val targetApp: String? = null,
    val query: String? = null
)

object DeviceActionHelper {

    private var torchEnabledState = false

    private val ACTION_FENCE_REGEX = Regex(
        "```(?:aio-action|device-action|action|tool|json)?[ \\t]*\\r?\\n([\\s\\S]*?)```",
        RegexOption.IGNORE_CASE
    )

    val KNOWN_ACTION_TYPES: Set<String> = setOf(
        "play_music",
        "media_control",
        "media",
        "open_app",
        "open_app_settings",
        "diagnose_app",
        "device_diagnostics",
        "open_settings",
        "search_web",
        "search_youtube",
        "open_url",
        "navigate_maps",
        "open_play_store",
        "set_alarm",
        "set_timer",
        "add_calendar_event",
        "flashlight",
        "volume",
        "copy_text",
        "share_text",
        "send_email",
        "draft_sms",
        "dial"
    )

    private fun extractJsonActionType(jsonCandidate: String): String? {
        val match = Regex("\"type\"\\s*:\\s*\"([a-zA-Z0-9_-]+)\"").find(jsonCandidate) ?: return null
        return match.groupValues[1].lowercase().trim()
    }

    private val DIAGNOSTIC_TRIGGER_REGEX = Regex(
        "\\b(crash|crashes|crashing|crashed|freeze|freezes|freezing|frozen|lag|lagging|laggy|slow|keeps closing|keeps stopping|force close|won't open|wont open|not responding|anr|overheat|overheating|hot|battery drain|storage full|out of memory|low memory|low ram|troubleshoot|diagnose|phone health|device status)\\b",
        RegexOption.IGNORE_CASE
    )

    private val COMMON_APP_PACKAGES: Map<String, List<String>> = mapOf(
        "spotify" to listOf("com.spotify.music", "com.spotify.lite"),
        "youtube" to listOf("com.google.android.youtube"),
        "youtube music" to listOf("com.google.android.apps.youtube.music"),
        "yt music" to listOf("com.google.android.apps.youtube.music"),
        "apple music" to listOf("com.apple.android.music"),
        "soundcloud" to listOf("com.soundcloud.android"),
        "whatsapp" to listOf("com.whatsapp", "com.whatsapp.w4b"),
        "instagram" to listOf("com.instagram.android", "com.instagram.lite"),
        "tiktok" to listOf("com.zhiliaoapp.musically", "com.ss.android.ugc.trill"),
        "discord" to listOf("com.discord"),
        "telegram" to listOf("org.telegram.messenger"),
        "snapchat" to listOf("com.snapchat.android"),
        "facebook" to listOf("com.facebook.katana", "com.facebook.lite"),
        "messenger" to listOf("com.facebook.orca"),
        "x" to listOf("com.twitter.android"),
        "twitter" to listOf("com.twitter.android"),
        "reddit" to listOf("com.reddit.frontpage"),
        "chrome" to listOf("com.android.chrome"),
        "gmail" to listOf("com.google.android.gm"),
        "maps" to listOf("com.google.android.apps.maps"),
        "google maps" to listOf("com.google.android.apps.maps"),
        "play store" to listOf("com.android.vending"),
        "google play" to listOf("com.android.vending"),
        "settings" to listOf("com.android.settings"),
        "netflix" to listOf("com.netflix.mediaclient"),
        "twitch" to listOf("tv.twitch.android.app"),
        "roblox" to listOf("com.roblox.client"),
        "minecraft" to listOf("com.mojang.minecraftpe"),
        "files" to listOf("com.google.android.apps.nbu.files"),
        "photos" to listOf("com.google.android.apps.photos"),
        "calendar" to listOf("com.google.android.calendar"),
        "clock" to listOf("com.google.android.deskclock"),
        "calculator" to listOf("com.google.android.calculator")
    )

    fun needsDiagnosticsContext(userText: String): Boolean =
        DIAGNOSTIC_TRIGGER_REGEX.containsMatchIn(userText)

    fun extractActionBlocks(markdown: String): List<String> {
        val explicitFences = Regex("```aio-action\\s*([\\s\\S]*?)```", RegexOption.IGNORE_CASE)
            .findAll(markdown)
            .map { it.groupValues[1].trim() }
            .filter { it.startsWith("{") && it.endsWith("}") && extractJsonActionType(it) in KNOWN_ACTION_TYPES }
            .toList()
        if (explicitFences.isNotEmpty()) return explicitFences

        val fromAnyFence = ACTION_FENCE_REGEX.findAll(markdown)
            .map { it.groupValues[1].trim() }
            .filter { it.startsWith("{") && it.endsWith("}") && extractJsonActionType(it) in KNOWN_ACTION_TYPES }
            .distinct()
            .toList()
        if (fromAnyFence.isNotEmpty()) return fromAnyFence

        val rawJsonRegex = Regex("\\{\\s*\"type\"\\s*:\\s*\"([a-zA-Z0-9_-]+)\"[^\\{\\}]*\\}")
        return rawJsonRegex.findAll(markdown)
            .filter { it.groupValues[1].lowercase().trim() in KNOWN_ACTION_TYPES }
            .map { it.value.trim() }
            .distinct()
            .toList()
    }

    /**
     * Actions that are safe and expected to run automatically when spoken during a live voice call
     * (never auto-dials phone calls or sends messages without user interaction).
     */
    fun isSafeForVoiceAutoRun(actionType: String): Boolean = when (actionType.lowercase().trim()) {
        "play_music",
        "media_control",
        "open_app",
        "open_app_settings",
        "diagnose_app",
        "device_diagnostics",
        "open_settings",
        "search_web",
        "search_youtube",
        "open_url",
        "navigate_maps",
        "open_play_store",
        "set_alarm",
        "set_timer",
        "add_calendar_event",
        "flashlight",
        "volume",
        "copy_text" -> true
        else -> false
    }

    fun parseActionSpec(rawJson: String): ParsedAioAction? = runCatching {
        val obj = JSONObject(rawJson.trim())
        val type = obj.optString("type").lowercase().trim()
        if (type.isBlank()) return null
        when (type) {
            "play_music" -> {
                val query = obj.optString("query", obj.optString("song", "")).trim()
                val artist = obj.optString("artist", "").trim()
                val appHint = obj.optString("app", "").trim()
                val full = listOf(query, artist).filter { it.isNotBlank() }.joinToString(" — ")
                ParsedAioAction(
                    type = type,
                    title = if (full.isNotBlank()) "Play $full" else "Play Music",
                    subtitle = if (appHint.isNotBlank()) "Open in $appHint or music player" else "Launch music player search",
                    buttonLabel = "Play Now",
                    rawJson = rawJson,
                    targetApp = appHint.ifBlank { null },
                    query = listOf(query, artist).filter { it.isNotBlank() }.joinToString(" ")
                )
            }
            "media_control" -> {
                val cmd = obj.optString("command", obj.optString("action", "toggle")).lowercase().trim()
                val label = when (cmd) {
                    "play" -> "Resume Playback"
                    "pause" -> "Pause Media"
                    "next", "skip" -> "Next Track"
                    "previous", "prev", "back" -> "Previous Track"
                    "stop" -> "Stop Playback"
                    else -> "Play / Pause Media"
                }
                ParsedAioAction(
                    type = type,
                    title = label,
                    subtitle = "Send system media control command",
                    buttonLabel = label.substringBefore(' '),
                    rawJson = rawJson
                )
            }
            "open_app" -> {
                val app = obj.optString("app", obj.optString("name", obj.optString("package", ""))).trim()
                ParsedAioAction(
                    type = type,
                    title = "Open ${app.ifBlank { "App" }}",
                    subtitle = "Launch installed application on device",
                    buttonLabel = "Open App",
                    rawJson = rawJson,
                    targetApp = app.ifBlank { null }
                )
            }
            "open_app_settings", "diagnose_app" -> {
                val app = obj.optString("app", obj.optString("name", obj.optString("package", ""))).trim()
                ParsedAioAction(
                    type = type,
                    title = if (app.isNotBlank()) "Troubleshoot $app" else "App Info & Cache",
                    subtitle = "Open App Info to Force Stop, Clear Cache, or inspect permissions",
                    buttonLabel = "App Info",
                    rawJson = rawJson,
                    targetApp = app.ifBlank { null },
                    query = if (app.isNotBlank()) "$app keeps crashing android fix" else "android app keeps crashing fix"
                )
            }
            "device_diagnostics" -> ParsedAioAction(
                type = type,
                title = "Live Device Health Check",
                subtitle = "Inspect RAM, free storage, battery temperature, and network state",
                buttonLabel = "Run Check",
                rawJson = rawJson
            )
            "open_play_store" -> {
                val app = obj.optString("app", obj.optString("query", "")).trim()
                ParsedAioAction(
                    type = type,
                    title = if (app.isNotBlank()) "Check Updates · $app" else "Open Play Store",
                    subtitle = "Verify latest app version & crash patches",
                    buttonLabel = "Play Store",
                    rawJson = rawJson,
                    targetApp = app.ifBlank { null },
                    query = app.ifBlank { null }
                )
            }
            "open_settings" -> {
                val section = obj.optString("section", "main").lowercase().trim()
                val pretty = section.replaceFirstChar { it.uppercase() }
                ParsedAioAction(
                    type = type,
                    title = "$pretty Settings",
                    subtitle = "Jump straight to Android system settings",
                    buttonLabel = "Open",
                    rawJson = rawJson
                )
            }
            "search_web" -> {
                val q = obj.optString("query", "").trim()
                ParsedAioAction(
                    type = type,
                    title = "Search Web",
                    subtitle = q.ifBlank { "Open browser search" },
                    buttonLabel = "Search",
                    rawJson = rawJson,
                    query = q
                )
            }
            "search_youtube" -> {
                val q = obj.optString("query", "").trim()
                ParsedAioAction(
                    type = type,
                    title = "Search YouTube",
                    subtitle = q.ifBlank { "Open YouTube" },
                    buttonLabel = "Watch",
                    rawJson = rawJson,
                    query = q
                )
            }
            "open_url" -> {
                val url = obj.optString("url", "").trim()
                ParsedAioAction(
                    type = type,
                    title = obj.optString("title", "Open Link").ifBlank { "Open Link" },
                    subtitle = url.take(64),
                    buttonLabel = "Open Link",
                    rawJson = rawJson
                )
            }
            "navigate_maps" -> {
                val dest = obj.optString("destination", obj.optString("query", "")).trim()
                ParsedAioAction(
                    type = type,
                    title = "Maps · ${dest.ifBlank { "Nearby" }}",
                    subtitle = "Open turn-by-turn search in Maps",
                    buttonLabel = "Open Maps",
                    rawJson = rawJson,
                    query = dest
                )
            }
            "add_calendar_event" -> {
                val title = obj.optString("title", "Calendar Event").ifBlank { "Calendar Event" }
                val startIso = obj.optString("startIso").takeIf { it.isNotBlank() }
                val mins = obj.optInt("durationMinutes", 60)
                val loc = obj.optString("location").takeIf { it.isNotBlank() }
                ParsedAioAction(
                    type = type,
                    title = title,
                    subtitle = buildString {
                        append(startIso?.replace('T', ' ') ?: "Starts next hour")
                        append(" · $mins min")
                        if (!loc.isNullOrBlank()) append(" · $loc")
                    },
                    buttonLabel = "Add Event",
                    rawJson = rawJson
                )
            }
            "set_alarm" -> {
                val h = obj.optInt("hour", 7).coerceIn(0, 23)
                val m = obj.optInt("minute", 0).coerceIn(0, 59)
                val msg = obj.optString("message").ifBlank { "Alarm" }
                ParsedAioAction(
                    type = type,
                    title = msg,
                    subtitle = String.format(Locale.US, "Scheduled for %02d:%02d", h, m),
                    buttonLabel = "Set Alarm",
                    rawJson = rawJson
                )
            }
            "set_timer" -> {
                val secs = obj.optInt("seconds", 300).coerceAtLeast(1)
                val msg = obj.optString("message").ifBlank { "Countdown Timer" }
                ParsedAioAction(
                    type = type,
                    title = msg,
                    subtitle = "Duration: ${formatDuration(secs)}",
                    buttonLabel = "Start Timer",
                    rawJson = rawJson
                )
            }
            "send_email" -> {
                val to = obj.optString("to", "").trim()
                val subject = obj.optString("subject", "").trim()
                ParsedAioAction(
                    type = type,
                    title = "Draft Email${if (to.isNotBlank()) " to $to" else ""}",
                    subtitle = subject.ifBlank { "Opens your email app with draft ready" },
                    buttonLabel = "Draft",
                    rawJson = rawJson
                )
            }
            "draft_sms" -> {
                val to = obj.optString("to", "").trim()
                val body = obj.optString("body", "").trim()
                ParsedAioAction(
                    type = type,
                    title = "Draft Message${if (to.isNotBlank()) " to $to" else ""}",
                    subtitle = body.take(64).ifBlank { "Opens Messages app" },
                    buttonLabel = "Compose",
                    rawJson = rawJson
                )
            }
            "dial" -> {
                val phone = obj.optString("number", obj.optString("phone", "")).trim()
                ParsedAioAction(
                    type = type,
                    title = "Open Dialer",
                    subtitle = phone.ifBlank { "Launch Phone app" },
                    buttonLabel = "Dialer",
                    rawJson = rawJson
                )
            }
            "flashlight" -> {
                val state = obj.optString("state", "toggle").lowercase().trim()
                ParsedAioAction(
                    type = type,
                    title = "Flashlight (${state.replaceFirstChar { it.uppercase() }})",
                    subtitle = "Toggle rear camera torch LED",
                    buttonLabel = if (state == "off") "Turn Off" else if (state == "on") "Turn On" else "Toggle",
                    rawJson = rawJson
                )
            }
            "volume" -> {
                val dir = obj.optString("direction", "up").lowercase().trim()
                ParsedAioAction(
                    type = type,
                    title = "Media Volume · ${dir.replaceFirstChar { it.uppercase() }}",
                    subtitle = "Adjust phone media stream volume",
                    buttonLabel = "Adjust",
                    rawJson = rawJson
                )
            }
            "copy_text" -> {
                val text = obj.optString("text", "").trim()
                ParsedAioAction(
                    type = type,
                    title = "Copy to Clipboard",
                    subtitle = text.take(60).ifBlank { "Copy snippet" },
                    buttonLabel = "Copy",
                    rawJson = rawJson
                )
            }
            "share_text" -> {
                val text = obj.optString("text", "").trim()
                ParsedAioAction(
                    type = type,
                    title = "Share Text",
                    subtitle = text.take(60).ifBlank { "Open Android share sheet" },
                    buttonLabel = "Share",
                    rawJson = rawJson
                )
            }
            else -> null
        }
    }.getOrNull()

    fun executeActionJson(context: Context, rawJson: String): DeviceActionOutcome = runCatching {
        val obj = JSONObject(rawJson.trim())
        when (obj.optString("type").lowercase().trim()) {
            "play_music" -> playMusic(
                context = context,
                query = obj.optString("query", obj.optString("song", "")),
                artist = obj.optString("artist", "").ifBlank { null },
                appHint = obj.optString("app", "").ifBlank { null }
            )
            "media_control" -> controlMedia(
                context = context,
                command = obj.optString("command", obj.optString("action", "toggle"))
            )
            "open_app" -> openApp(
                context = context,
                appNameOrPackage = obj.optString("app", obj.optString("name", obj.optString("package", "")))
            )
            "open_app_settings", "diagnose_app" -> openAppSettings(
                context = context,
                appNameOrPackage = obj.optString("app", obj.optString("name", obj.optString("package", "")))
            )
            "device_diagnostics" -> {
                val snap = collectDeviceDiagnostics(context)
                DeviceActionOutcome(
                    launched = true,
                    summary = "Diagnostics ready · ${snap.availableRamMb}MB RAM free · ${String.format(Locale.US, "%.1f", snap.freeStorageGb)}GB free",
                    detail = snap.toDisplaySummary()
                )
            }
            "open_play_store" -> openPlayStoreApp(
                context = context,
                queryOrPackage = obj.optString("app", obj.optString("query", ""))
            )
            "open_settings" -> openSystemSettings(
                context = context,
                section = obj.optString("section", "main")
            )
            "search_web" -> searchWeb(context, obj.optString("query", ""))
            "search_youtube" -> searchYouTube(context, obj.optString("query", ""))
            "open_url" -> openUrl(context, obj.optString("url", ""))
            "navigate_maps" -> navigateMaps(context, obj.optString("destination", obj.optString("query", "")))
            "add_calendar_event" -> launchCalendarEvent(
                context = context,
                title = obj.optString("title", "Event"),
                startIso = obj.optString("startIso").takeIf { it.isNotBlank() },
                durationMinutes = obj.optInt("durationMinutes", 60),
                location = obj.optString("location").takeIf { it.isNotBlank() },
                description = obj.optString("description").takeIf { it.isNotBlank() }
            )
            "set_alarm" -> launchSetAlarm(
                context = context,
                hour = obj.optInt("hour", 7),
                minute = obj.optInt("minute", 0),
                message = obj.optString("message").takeIf { it.isNotBlank() }
            )
            "set_timer" -> launchSetTimer(
                context = context,
                seconds = obj.optInt("seconds", 300),
                message = obj.optString("message").takeIf { it.isNotBlank() }
            )
            "send_email" -> sendEmail(
                context = context,
                to = obj.optString("to", ""),
                subject = obj.optString("subject", ""),
                body = obj.optString("body", "")
            )
            "draft_sms" -> draftSms(
                context = context,
                to = obj.optString("to", ""),
                body = obj.optString("body", "")
            )
            "dial" -> dialNumber(context, obj.optString("number", obj.optString("phone", "")))
            "flashlight" -> toggleFlashlight(context, obj.optString("state", "toggle"))
            "volume" -> adjustVolume(context, obj.optString("direction", "up"))
            "copy_text" -> copyToClipboard(context, obj.optString("text", ""))
            "share_text" -> shareText(context, obj.optString("text", ""), obj.optString("title", "Share"))
            else -> DeviceActionOutcome(false, "Unsupported device action.")
        }
    }.getOrElse { err ->
        DeviceActionOutcome(false, err.localizedMessage ?: "Could not execute action.")
    }

    fun playMusic(
        context: Context,
        query: String,
        artist: String? = null,
        appHint: String? = null
    ): DeviceActionOutcome {
        val fullQuery = listOfNotNull(query.trim().ifBlank { null }, artist?.trim()?.ifBlank { null })
            .joinToString(" ")
        if (fullQuery.isBlank()) {
            return controlMedia(context, "play")
        }

        // 1. Honor explicit app hint (e.g. Spotify, YouTube Music, YouTube) if installed
        val hintPkg = appHint?.takeIf { it.isNotBlank() }?.let { resolvePackageName(context, it) }
        if (hintPkg == "com.google.android.youtube") {
            return searchYouTube(context, fullQuery)
        }

        val mediaIntent = Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH).apply {
            putExtra(MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/*")
            putExtra(SearchManager.QUERY, fullQuery)
            if (!artist.isNullOrBlank()) putExtra(MediaStore.EXTRA_MEDIA_ARTIST, artist)
            if (query.isNotBlank()) putExtra(MediaStore.EXTRA_MEDIA_TITLE, query)
            if (hintPkg != null) setPackage(hintPkg)
            if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val mediaLaunch = runCatching {
            context.startActivity(mediaIntent)
            DeviceActionOutcome(true, "Playing \"$fullQuery\"${if (!appHint.isNullOrBlank()) " in $appHint" else ""}")
        }.getOrNull()
        if (mediaLaunch != null) return mediaLaunch

        // 2. Fallback: generic MEDIA_PLAY_FROM_SEARCH without package lock
        if (hintPkg != null) {
            val genericIntent = Intent(mediaIntent).apply { setPackage(null) }
            val genericLaunch = runCatching {
                context.startActivity(genericIntent)
                DeviceActionOutcome(true, "Playing \"$fullQuery\"")
            }.getOrNull()
            if (genericLaunch != null) return genericLaunch
        }

        // 3. Universal fallback: YouTube search so music request always delivers real playback
        return searchYouTube(context, fullQuery, labelPrefix = "Opened YouTube for")
    }

    fun controlMedia(context: Context, command: String): DeviceActionOutcome {
        val keyCode = when (command.lowercase().trim()) {
            "play", "resume" -> KeyEvent.KEYCODE_MEDIA_PLAY
            "pause" -> KeyEvent.KEYCODE_MEDIA_PAUSE
            "next", "skip" -> KeyEvent.KEYCODE_MEDIA_NEXT
            "previous", "prev", "back" -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
            "stop" -> KeyEvent.KEYCODE_MEDIA_STOP
            else -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
        }
        return try {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                ?: return DeviceActionOutcome(false, "Audio service unavailable.")
            val now = SystemClock.uptimeMillis()
            am.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0))
            am.dispatchMediaKeyEvent(KeyEvent(now, now + 20, KeyEvent.ACTION_UP, keyCode, 0))
            val label = when (keyCode) {
                KeyEvent.KEYCODE_MEDIA_PLAY -> "Resumed media playback"
                KeyEvent.KEYCODE_MEDIA_PAUSE -> "Paused media playback"
                KeyEvent.KEYCODE_MEDIA_NEXT -> "Skipped to next track"
                KeyEvent.KEYCODE_MEDIA_PREVIOUS -> "Returned to previous track"
                KeyEvent.KEYCODE_MEDIA_STOP -> "Stopped media playback"
                else -> "Toggled media play/pause"
            }
            DeviceActionOutcome(true, label)
        } catch (e: Exception) {
            DeviceActionOutcome(false, e.localizedMessage ?: "Media control unavailable.")
        }
    }

    fun openApp(context: Context, appNameOrPackage: String): DeviceActionOutcome {
        val raw = appNameOrPackage.trim()
        if (raw.isBlank()) return openSystemSettings(context, "apps")
        val pkg = resolvePackageName(context, raw)
        if (pkg != null) {
            val launch = context.packageManager.getLaunchIntentForPackage(pkg)?.apply {
                if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (launch != null) {
                return startIntentSafely(
                    context = context,
                    intent = launch,
                    successMessage = "Opened $raw",
                    missingAppMessage = "Could not launch $raw."
                )
            }
        }
        return openPlayStoreApp(context, raw)
    }

    fun openAppSettings(context: Context, appNameOrPackage: String): DeviceActionOutcome {
        val raw = appNameOrPackage.trim()
        val pkg = if (raw.isNotBlank()) resolvePackageName(context, raw) else null
        if (pkg != null) {
            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", pkg, null)
                if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            return startIntentSafely(
                context = context,
                intent = intent,
                successMessage = "Opened App Info for $raw (Clear Cache / Force Stop)",
                missingAppMessage = "Could not open App Info."
            )
        }
        return openSystemSettings(context, "apps")
    }

    fun openPlayStoreApp(context: Context, queryOrPackage: String): DeviceActionOutcome {
        val clean = queryOrPackage.trim()
        val isPkg = clean.contains('.') && !clean.contains(' ')
        val encoded = URLEncoder.encode(clean, "UTF-8")
        val marketUri = if (isPkg) {
            Uri.parse("market://details?id=$clean")
        } else {
            Uri.parse("market://search?q=$encoded&c=apps")
        }
        val marketIntent = Intent(Intent.ACTION_VIEW, marketUri).apply {
            if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val ok = runCatching {
            context.startActivity(marketIntent)
            DeviceActionOutcome(true, if (clean.isNotBlank()) "Opened Play Store for \"$clean\"" else "Opened Play Store")
        }.getOrNull()
        if (ok != null) return ok

        val webUrl = if (isPkg) {
            "https://play.google.com/store/apps/details?id=$clean"
        } else {
            "https://play.google.com/store/search?q=$encoded&c=apps"
        }
        return openUrl(context, webUrl)
    }

    fun openSystemSettings(context: Context, section: String): DeviceActionOutcome {
        val action = when (section.lowercase().trim()) {
            "wifi", "wi-fi", "internet" -> Settings.ACTION_WIFI_SETTINGS
            "bluetooth", "bt" -> Settings.ACTION_BLUETOOTH_SETTINGS
            "battery", "power" -> Settings.ACTION_BATTERY_SAVER_SETTINGS
            "storage", "space", "memory" -> Settings.ACTION_INTERNAL_STORAGE_SETTINGS
            "display", "brightness", "screen" -> Settings.ACTION_DISPLAY_SETTINGS
            "sound", "audio", "volume" -> Settings.ACTION_SOUND_SETTINGS
            "notifications", "notification" -> Settings.ACTION_APP_NOTIFICATION_SETTINGS
            "apps", "applications" -> Settings.ACTION_APPLICATION_SETTINGS
            "accessibility" -> Settings.ACTION_ACCESSIBILITY_SETTINGS
            "location", "gps" -> Settings.ACTION_LOCATION_SOURCE_SETTINGS
            "date", "time" -> Settings.ACTION_DATE_SETTINGS
            else -> Settings.ACTION_SETTINGS
        }
        val intent = Intent(action).apply {
            if (action == Settings.ACTION_APP_NOTIFICATION_SETTINGS) {
                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            }
            if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val pretty = section.lowercase().trim().ifBlank { "system" }.replaceFirstChar { it.uppercase() }
        return startIntentSafely(
            context = context,
            intent = intent,
            successMessage = "Opened $pretty Settings",
            missingAppMessage = "Could not open $pretty Settings."
        )
    }

    fun collectDeviceDiagnostics(context: Context): DeviceDiagnosticsSnapshot {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        am?.getMemoryInfo(memInfo)
        val totalRamMb = (memInfo.totalMem / (1024L * 1024L)).coerceAtLeast(0L)
        val availRamMb = (memInfo.availMem / (1024L * 1024L)).coerceAtLeast(0L)

        val stat = runCatching { StatFs(Environment.getDataDirectory().path) }.getOrNull()
        val freeBytes = stat?.availableBytes ?: 0L
        val totalBytes = stat?.totalBytes ?: 0L
        val gb = 1024.0 * 1024.0 * 1024.0

        val batteryIntent = runCatching {
            context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }.getOrNull()
        val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val pct = if (level >= 0 && scale > 0) (level * 100) / scale else -1
        val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
        val tempTenths = batteryIntent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)
        val tempC = if (tempTenths != null && tempTenths > -100 && tempTenths < 1500) tempTenths / 10.0 else null

        val network = runCatching {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            val caps = cm?.getNetworkCapabilities(cm.activeNetwork)
            when {
                caps == null -> "Offline"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Cellular"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
                else -> "Connected"
            }
        }.getOrDefault("Unknown")

        val thermal = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching {
                val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
                when (pm?.currentThermalStatus) {
                    PowerManager.THERMAL_STATUS_NONE -> "Normal"
                    PowerManager.THERMAL_STATUS_LIGHT -> "Slightly warm"
                    PowerManager.THERMAL_STATUS_MODERATE -> "Warm"
                    PowerManager.THERMAL_STATUS_SEVERE -> "Hot (throttling likely)"
                    PowerManager.THERMAL_STATUS_CRITICAL,
                    PowerManager.THERMAL_STATUS_EMERGENCY,
                    PowerManager.THERMAL_STATUS_SHUTDOWN -> "Critical heat"
                    else -> null
                }
            }.getOrNull()
        } else null

        val modelLabel = listOf(Build.MANUFACTURER, Build.MODEL)
            .filter { it.isNotBlank() }
            .distinct()
            .joinToString(" ")
            .replaceFirstChar { it.uppercase() }

        return DeviceDiagnosticsSnapshot(
            deviceModel = modelLabel.ifBlank { "Android Device" },
            androidVersion = Build.VERSION.RELEASE ?: "Android",
            sdkInt = Build.VERSION.SDK_INT,
            totalRamMb = totalRamMb,
            availableRamMb = availRamMb,
            lowMemory = memInfo.lowMemory,
            freeStorageGb = freeBytes / gb,
            totalStorageGb = totalBytes / gb,
            batteryPercent = pct,
            isCharging = charging,
            batteryTempC = tempC,
            networkTransport = network,
            thermalNote = thermal
        )
    }

    fun openUrl(context: Context, rawUrl: String): DeviceActionOutcome {
        val clean = rawUrl.trim()
        val normalized = when {
            clean.startsWith("https://", true) || clean.startsWith("http://", true) -> clean
            clean.isNotBlank() && !clean.contains(' ') -> "https://$clean"
            else -> return DeviceActionOutcome(false, "Invalid URL.")
        }
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(normalized)).apply {
            if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return startIntentSafely(
            context = context,
            intent = intent,
            successMessage = "Opened $normalized",
            missingAppMessage = "No browser app found."
        )
    }

    fun searchWeb(context: Context, query: String): DeviceActionOutcome {
        val clean = query.trim()
        if (clean.isBlank()) return DeviceActionOutcome(false, "Empty search query.")
        val url = "https://www.google.com/search?q=${URLEncoder.encode(clean, "UTF-8")}"
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return startIntentSafely(
            context = context,
            intent = intent,
            successMessage = "Searched web for \"$clean\"",
            missingAppMessage = "No browser app found."
        )
    }

    fun searchYouTube(
        context: Context,
        query: String,
        labelPrefix: String = "Searched YouTube for"
    ): DeviceActionOutcome {
        val clean = query.trim()
        val url = if (clean.isBlank()) {
            "https://www.youtube.com/"
        } else {
            "https://www.youtube.com/results?search_query=${URLEncoder.encode(clean, "UTF-8")}"
        }
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return startIntentSafely(
            context = context,
            intent = intent,
            successMessage = if (clean.isNotBlank()) "$labelPrefix \"$clean\"" else "Opened YouTube",
            missingAppMessage = "No YouTube or browser app found."
        )
    }

    fun navigateMaps(context: Context, destination: String): DeviceActionOutcome {
        val clean = destination.trim()
        val uri = Uri.parse("geo:0,0?q=${URLEncoder.encode(clean, "UTF-8")}")
        val intent = Intent(Intent.ACTION_VIEW, uri).apply {
            if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val launched = runCatching {
            context.startActivity(intent)
            DeviceActionOutcome(true, "Opened Maps for \"$clean\"")
        }.getOrNull()
        return launched ?: openUrl(context, "https://www.google.com/maps/search/?api=1&query=${URLEncoder.encode(clean, "UTF-8")}")
    }

    fun sendEmail(context: Context, to: String, subject: String, body: String): DeviceActionOutcome {
        val intent = Intent(Intent.ACTION_SENDTO).apply {
            data = Uri.parse("mailto:${Uri.encode(to.trim())}")
            if (subject.isNotBlank()) putExtra(Intent.EXTRA_SUBJECT, subject)
            if (body.isNotBlank()) putExtra(Intent.EXTRA_TEXT, body)
            if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return startIntentSafely(
            context = context,
            intent = intent,
            successMessage = "Opened email draft",
            missingAppMessage = "No email app installed."
        )
    }

    fun draftSms(context: Context, to: String, body: String): DeviceActionOutcome {
        val intent = Intent(Intent.ACTION_SENDTO).apply {
            data = Uri.parse("smsto:${Uri.encode(to.trim())}")
            if (body.isNotBlank()) putExtra("sms_body", body)
            if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return startIntentSafely(
            context = context,
            intent = intent,
            successMessage = "Opened Messages draft",
            missingAppMessage = "No SMS app available."
        )
    }

    fun dialNumber(context: Context, phone: String): DeviceActionOutcome {
        val clean = phone.filter { it.isDigit() || it == '+' || it == '*' || it == '#' }
        val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:$clean")).apply {
            if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return startIntentSafely(
            context = context,
            intent = intent,
            successMessage = if (clean.isNotBlank()) "Opened Dialer ($clean)" else "Opened Phone app",
            missingAppMessage = "No Phone dialer available."
        )
    }

    fun toggleFlashlight(context: Context, state: String = "toggle"): DeviceActionOutcome {
        return try {
            val cm = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
                ?: return DeviceActionOutcome(false, "Camera service unavailable.")
            val cameraId = cm.cameraIdList.firstOrNull { id ->
                val chars = cm.getCameraCharacteristics(id)
                val hasFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                val facingBack = chars.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
                hasFlash && facingBack
            } ?: cm.cameraIdList.firstOrNull { id ->
                cm.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            } ?: return DeviceActionOutcome(false, "No flashlight hardware detected.")

            val target = when (state.lowercase().trim()) {
                "on", "true", "enable" -> true
                "off", "false", "disable" -> false
                else -> !torchEnabledState
            }
            cm.setTorchMode(cameraId, target)
            torchEnabledState = target
            DeviceActionOutcome(true, if (target) "Flashlight turned ON" else "Flashlight turned OFF")
        } catch (cae: android.hardware.camera2.CameraAccessException) {
            DeviceActionOutcome(
                launched = false,
                summary = "Flashlight unavailable while camera is in use",
                detail = cae.localizedMessage
            )
        } catch (se: SecurityException) {
            val needsCamera = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.CAMERA
            ) != PackageManager.PERMISSION_GRANTED
            DeviceActionOutcome(
                launched = false,
                summary = if (needsCamera) {
                    "Camera permission needed to toggle the flashlight on this device."
                } else {
                    "Flashlight blocked by system security policy"
                },
                detail = se.localizedMessage,
                requiredPermission = if (needsCamera) Manifest.permission.CAMERA else null
            )
        } catch (e: Exception) {
            DeviceActionOutcome(
                launched = false,
                summary = e.localizedMessage ?: "Flashlight unavailable right now."
            )
        }
    }

    fun adjustVolume(context: Context, direction: String): DeviceActionOutcome {
        return try {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                ?: return DeviceActionOutcome(false, "Audio service unavailable.")
            val flag = AudioManager.FLAG_SHOW_UI
            when (direction.lowercase().trim()) {
                "up", "louder", "increase" -> {
                    am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, flag)
                    DeviceActionOutcome(true, "Turned media volume up")
                }
                "down", "quieter", "lower", "decrease" -> {
                    am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, flag)
                    DeviceActionOutcome(true, "Turned media volume down")
                }
                "mute", "silent" -> {
                    am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_MUTE, flag)
                    DeviceActionOutcome(true, "Muted media volume")
                }
                "unmute" -> {
                    am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_UNMUTE, flag)
                    DeviceActionOutcome(true, "Unmuted media volume")
                }
                else -> {
                    am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_SAME, flag)
                    DeviceActionOutcome(true, "Opened volume slider")
                }
            }
        } catch (e: Exception) {
            DeviceActionOutcome(false, e.localizedMessage ?: "Volume control unavailable.")
        }
    }

    fun copyToClipboard(context: Context, text: String): DeviceActionOutcome {
        if (text.isBlank()) return DeviceActionOutcome(false, "Nothing to copy.")
        return try {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                ?: return DeviceActionOutcome(false, "Clipboard service unavailable.")
            cm.setPrimaryClip(ClipData.newPlainText("AIO", text))
            DeviceActionOutcome(true, "Copied to clipboard")
        } catch (e: Exception) {
            DeviceActionOutcome(false, e.localizedMessage ?: "Clipboard copy failed.")
        }
    }

    fun shareText(context: Context, text: String, title: String = "Share"): DeviceActionOutcome {
        if (text.isBlank()) return DeviceActionOutcome(false, "Nothing to share.")
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        val chooser = Intent.createChooser(send, title).apply {
            if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return startIntentSafely(
            context = context,
            intent = chooser,
            successMessage = "Opened share sheet",
            missingAppMessage = "No share targets found."
        )
    }

    /**
     * Resolves a user-friendly app name or package ID using manifest-declared LAUNCHER intent query
     * (compliant with Android package visibility — never requires QUERY_ALL_PACKAGES).
     */
    fun resolvePackageName(context: Context, nameOrPackage: String): String? {
        val raw = nameOrPackage.trim()
        if (raw.isBlank()) return null
        val pm = context.packageManager
        if (raw.contains('.') && !raw.contains(' ')) {
            val direct = runCatching { pm.getLaunchIntentForPackage(raw) }.getOrNull()
            if (direct != null) return raw
        }
        val key = raw.lowercase()
        COMMON_APP_PACKAGES[key]?.firstOrNull { pkg ->
            runCatching { pm.getLaunchIntentForPackage(pkg) != null }.getOrDefault(false)
        }?.let { return it }

        val mainIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val activities = runCatching { pm.queryIntentActivities(mainIntent, 0) }.getOrDefault(emptyList())
        val exact = activities.firstOrNull { ri ->
            ri.loadLabel(pm).toString().equals(raw, ignoreCase = true)
        }
        if (exact != null) return exact.activityInfo.packageName

        val contains = activities.firstOrNull { ri ->
            val lbl = ri.loadLabel(pm).toString().lowercase()
            lbl.contains(key) || key.contains(lbl) && lbl.length >= 3
        }
        return contains?.activityInfo?.packageName
    }

    fun launchCalendarEvent(
        context: Context,
        title: String,
        beginMillis: Long? = null,
        endMillis: Long? = null,
        startIso: String? = null,
        durationMinutes: Int = 60,
        location: String? = null,
        description: String? = null
    ): DeviceActionOutcome {
        val resolvedStart = beginMillis
            ?: parseFlexibleDateTimeMillis(startIso)
            ?: defaultNextHourMillis()
        val resolvedEnd = endMillis
            ?: (resolvedStart + durationMinutes.coerceAtLeast(15) * 60_000L)

        val intent = Intent(Intent.ACTION_INSERT).apply {
            data = CalendarContract.Events.CONTENT_URI
            putExtra(CalendarContract.Events.TITLE, title.ifBlank { "New Event" })
            putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, resolvedStart)
            putExtra(CalendarContract.EXTRA_EVENT_END_TIME, resolvedEnd)
            if (!location.isNullOrBlank()) {
                putExtra(CalendarContract.Events.EVENT_LOCATION, location)
            }
            if (!description.isNullOrBlank()) {
                putExtra(CalendarContract.Events.DESCRIPTION, description)
            }
            if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return startIntentSafely(
            context = context,
            intent = intent,
            successMessage = "Opened Calendar to save \"${title.ifBlank { "Event" }}\"",
            missingAppMessage = "No Calendar app available on this device."
        )
    }

    fun launchSetAlarm(
        context: Context,
        hour: Int,
        minute: Int,
        message: String? = null
    ): DeviceActionOutcome {
        val safeHour = hour.coerceIn(0, 23)
        val safeMin = minute.coerceIn(0, 59)
        val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
            putExtra(AlarmClock.EXTRA_HOUR, safeHour)
            putExtra(AlarmClock.EXTRA_MINUTES, safeMin)
            if (!message.isNullOrBlank()) {
                putExtra(AlarmClock.EXTRA_MESSAGE, message)
            }
            putExtra(AlarmClock.EXTRA_SKIP_UI, false)
            if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val formatted = String.format(Locale.US, "%02d:%02d", safeHour, safeMin)
        return startIntentSafely(
            context = context,
            intent = intent,
            successMessage = "Opened Clock for $formatted alarm",
            missingAppMessage = "No Clock/Alarm app found on this device."
        )
    }

    fun launchSetTimer(
        context: Context,
        seconds: Int,
        message: String? = null
    ): DeviceActionOutcome {
        val safeSeconds = seconds.coerceAtLeast(1)
        val intent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
            putExtra(AlarmClock.EXTRA_LENGTH, safeSeconds)
            if (!message.isNullOrBlank()) {
                putExtra(AlarmClock.EXTRA_MESSAGE, message)
            }
            putExtra(AlarmClock.EXTRA_SKIP_UI, false)
            if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return startIntentSafely(
            context = context,
            intent = intent,
            successMessage = "Opened Timer (${formatDuration(safeSeconds)})",
            missingAppMessage = "No Timer app found on this device."
        )
    }

    fun formatDuration(totalSeconds: Int): String {
        val h = totalSeconds / 3600
        val m = (totalSeconds % 3600) / 60
        val s = totalSeconds % 60
        return when {
            h > 0 && m > 0 -> "${h}h ${m}m"
            h > 0 -> "${h}h"
            m > 0 && s > 0 -> "${m}m ${s}s"
            m > 0 -> "${m}m"
            else -> "${s}s"
        }
    }

    private fun startIntentSafely(
        context: Context,
        intent: Intent,
        successMessage: String,
        missingAppMessage: String
    ): DeviceActionOutcome {
        return try {
            context.startActivity(intent)
            DeviceActionOutcome(true, successMessage)
        } catch (_: Exception) {
            runCatching { Toast.makeText(context, missingAppMessage, Toast.LENGTH_SHORT).show() }
            DeviceActionOutcome(false, missingAppMessage)
        }
    }

    private fun defaultNextHourMillis(): Long {
        return Calendar.getInstance().apply {
            add(Calendar.HOUR_OF_DAY, 1)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    private fun parseFlexibleDateTimeMillis(raw: String?): Long? {
        if (raw.isNullOrBlank()) return null
        val cleaned = raw.trim()
        val formats = listOf(
            "yyyy-MM-dd'T'HH:mm:ss",
            "yyyy-MM-dd'T'HH:mm",
            "yyyy-MM-dd HH:mm:ss",
            "yyyy-MM-dd HH:mm",
            "yyyy-MM-dd"
        )
        for (pattern in formats) {
            val parsed = runCatching {
                SimpleDateFormat(pattern, Locale.US).apply { isLenient = false }.parse(cleaned)
            }.getOrNull()
            if (parsed != null) return parsed.time
        }
        return null
    }
}
