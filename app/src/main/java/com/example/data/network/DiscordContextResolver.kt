package com.example.data.network

import java.util.Calendar

/** Minimal channel data accepted by the pure Discord context resolver. */
data class DiscordChannelCandidate(val id: String, val name: String)

data class DiscordActivityReference(val channelId: String, val actorName: String)

/** A local-time window requested by a natural-language server activity question. */
data class DiscordActivityTimeWindow(
    val fromMs: Long,
    val untilMs: Long,
    val label: String
)

/** Resolves natural channel references and prioritizes relevant observed activity. */
object DiscordContextResolver {
    private val serverWidePhrases = listOf(
        "on the server", "in the server", "across the server", "server chat", "server activity",
        "what happened", "what's happening", "whats happening", "anyone said", "who said",
        "what are people", "any updates", "any drama", "anything new", "latest server",
        "recent server", "what did"
    )

    fun normalizeWords(value: String): String = value.lowercase()
        .replace("&", " and ")
        .replace(Regex("[^\\p{L}\\p{N}]+"), " ")
        .trim()
        .replace(Regex("\\s+"), " ")

    fun explicitChannelIds(prompt: String): List<String> =
        Regex("<#(\\d{5,})>").findAll(prompt).map { it.groupValues[1] }.distinct().toList()

    fun namedChannelIds(prompt: String, channels: List<DiscordChannelCandidate>): List<String> {
        val promptWords = " ${normalizeWords(prompt)} "
        if (promptWords.isBlank()) return emptyList()
        val matches = mutableListOf<Pair<Int, String>>()
        channels.asSequence()
            .filter { it.id.isNotBlank() }
            .map { it.id to normalizeWords(it.name) }
            .filter { (_, name) -> name.isNotBlank() && name.length >= 2 }
            .distinct()
            .sortedByDescending { (_, name) -> name.length }
            .forEach { (id, normalizedName) ->
                if (" $normalizedName " in promptWords) {
                    matches.add(normalizedName.length to id)
                }
            }
        return matches.sortedByDescending { it.first }.map { it.second }.distinct()
    }

    fun isServerWideQuestion(prompt: String, activity: List<DiscordActivityReference>): Boolean {
        val normalizedPrompt = normalizeWords(prompt)
        if (serverWidePhrases.any { normalizeWords(it) in normalizedPrompt }) return true
        val isQuestionAboutSpeech = listOf("what did", "what has", "what was", "who said", "did .* say")
            .any { phrase ->
                if (phrase.contains(".*")) Regex(phrase, RegexOption.IGNORE_CASE).containsMatchIn(prompt)
                else normalizeWords(phrase) in normalizedPrompt
            }
        if (!isQuestionAboutSpeech) return false
        return activity.any { reference ->
            val actor = normalizeWords(reference.actorName)
            actor.length >= 3 && " $actor " in " $normalizedPrompt "
        }
    }

    fun prioritizedActivityChannelIds(
        prompt: String,
        activity: List<DiscordActivityReference>,
        watchedChannelIds: List<String>,
        limit: Int = 3
    ): List<String> {
        val normalizedPrompt = " ${normalizeWords(prompt)} "
        val actorSpecific = activity.filter { reference ->
            val actor = normalizeWords(reference.actorName)
            actor.length >= 3 && " $actor " in normalizedPrompt
        }
        val orderedEvents = if (actorSpecific.isNotEmpty()) actorSpecific + activity.filterNot(actorSpecific::contains) else activity
        return (orderedEvents.map { it.channelId } + watchedChannelIds)
            .filter { it.isNotBlank() }
            .distinct()
            .take(limit.coerceIn(1, 10))
    }

    private val historySearchPhrases = listOf(
        "what did", "who said", "what was said", "did anyone say", "did anyone mention",
        "what did anyone say", "mentioned", "mention", "talk about", "talked about",
        "discuss", "find message", "search messages", "look for", "when did",
        "what happened", "recap", "summarize", "summary"
    )

    private val searchStopWords = setOf(
        "what", "when", "where", "which", "who", "said", "say", "about", "that", "this",
        "there", "they", "them", "with", "from", "have", "has", "did", "does", "anyone",
        "someone", "people", "server", "discord", "message", "messages", "chat", "talk",
        "tell", "show", "find", "search", "look", "for", "the", "and", "but", "not",
        "was", "were", "are", "you", "your", "ruka", "please", "can", "could", "would",
        "yesterday", "today", "last", "night", "week", "hour", "hours", "days", "day",
        "happened", "happening", "recap", "summarize", "summary", "any", "something"
    )

    fun shouldSearchHistory(prompt: String): Boolean {
        val normalized = normalizeWords(prompt)
        return historySearchPhrases.any { normalizeWords(it) in normalized }
    }

    fun historySearchTerms(prompt: String, limit: Int = 5): List<String> {
        return normalizeWords(prompt)
            .split(' ')
            .asSequence()
            .filter { it.length >= 3 && it !in searchStopWords && it.any(Char::isLetter) }
            .distinct()
            .take(limit.coerceIn(1, 8))
            .toList()
    }

    /**
     * Resolves explicit activity windows using the device's local calendar so
     * "today", "yesterday" and "last night" follow the user's locale/timezone.
     */
    fun requestedActivityTimeWindow(prompt: String, nowMs: Long = System.currentTimeMillis()): DiscordActivityTimeWindow? {
        val normalized = normalizeWords(prompt)
        if ("last 24 hours" in normalized || "past 24 hours" in normalized || "last day" in normalized) {
            return DiscordActivityTimeWindow(nowMs - 24L * 60L * 60L * 1000L, nowMs, "the last 24 hours")
        }
        if ("last hour" in normalized || "past hour" in normalized || "last 60 minutes" in normalized) {
            return DiscordActivityTimeWindow(nowMs - 60L * 60L * 1000L, nowMs, "the last hour")
        }
        if ("last 7 days" in normalized || "past 7 days" in normalized || "last week" in normalized || "this week" in normalized) {
            return DiscordActivityTimeWindow(nowMs - 7L * 24L * 60L * 60L * 1000L, nowMs, "the last 7 days")
        }

        val calendar = Calendar.getInstance().apply { timeInMillis = nowMs }
        if ("yesterday" in normalized) {
            val end = (calendar.clone() as Calendar).apply {
                set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            }
            val start = (end.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -1) }
            return DiscordActivityTimeWindow(start.timeInMillis, end.timeInMillis, "yesterday")
        }
        if ("last night" in normalized) {
            val end = (calendar.clone() as Calendar).apply {
                set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            }
            val start = (end.clone() as Calendar).apply {
                add(Calendar.DAY_OF_YEAR, -1); set(Calendar.HOUR_OF_DAY, 18)
            }
            val boundedEnd = if (nowMs < end.timeInMillis) nowMs else end.timeInMillis
            return DiscordActivityTimeWindow(start.timeInMillis, boundedEnd, "last night")
        }
        if ("today" in normalized) {
            val start = (calendar.clone() as Calendar).apply {
                set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            }
            return DiscordActivityTimeWindow(start.timeInMillis, nowMs, "today")
        }
        return null
    }
}
