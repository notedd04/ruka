package com.example.engine

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.widget.Toast
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

data class DeviceActionOutcome(
    val launched: Boolean,
    val summary: String
)

object DeviceActionHelper {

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
            Toast.makeText(context, missingAppMessage, Toast.LENGTH_SHORT).show()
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
