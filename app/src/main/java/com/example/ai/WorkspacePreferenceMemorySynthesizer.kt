package com.example.ai

import com.example.data.local.UserPreferenceEntity

/**
 * Synthesizes durable user preferences and relevant prior workspace/conversation prompts into a
 * compact `<user_memory>` block so AIO honors previously stated intent, aesthetics, and
 * communication preferences without spamming verbose planning or boilerplate.
 */
object WorkspacePreferenceMemorySynthesizer {

    private data class PreferencePattern(
        val key: String,
        val category: String,
        val regex: Regex,
        val ruleText: String
    )

    private val PREFERENCE_PATTERNS = listOf(
        PreferencePattern(
            key = "concise_responses",
            category = "planning",
            regex = Regex("""\b(keep|make|be|stay)\b.{0,24}\b(concise|brief|short)\b""", RegexOption.IGNORE_CASE),
            ruleText = "Keep responses concise and skip unnecessary boilerplate unless requested."
        ),
        PreferencePattern(
            key = "save_in_memory",
            category = "style",
            regex = Regex("""\b(save|remember|keep)\b.{0,24}\b(in memory|that preference|as a rule)\b""", RegexOption.IGNORE_CASE),
            ruleText = "" // handled dynamically with cleaned prompt snippet
        )
    )

    fun extractPreferencesFromPrompt(
        prompt: String,
        nowMillis: Long = System.currentTimeMillis()
    ): List<UserPreferenceEntity> {
        val trimmed = prompt.trim()
        if (trimmed.length < 6) return emptyList()
        val found = mutableListOf<UserPreferenceEntity>()
        for (pattern in PREFERENCE_PATTERNS) {
            if (pattern.regex.containsMatchIn(trimmed)) {
                val value = if (pattern.ruleText.isNotBlank()) {
                    pattern.ruleText
                } else {
                    trimmed.replace(Regex("""\s+"""), " ").take(180)
                }
                found += UserPreferenceEntity(
                    key = pattern.key,
                    category = pattern.category,
                    value = value,
                    sourcePrompt = trimmed.take(220),
                    updatedAtMillis = nowMillis
                )
            }
        }
        return found
    }

    fun synthesizeMemoryBlock(
        preferences: List<UserPreferenceEntity>,
        @Suppress("UNUSED_PARAMETER") priorUserPrompts: List<String> = emptyList(),
        @Suppress("UNUSED_PARAMETER") maxPromptCount: Int = 0,
        maxChars: Int = 1_200
    ): String {
        val cleanPrefs = preferences
            .filter { it.value.isNotBlank() }
            .sortedByDescending { it.updatedAtMillis }
            .take(10)

        if (cleanPrefs.isEmpty()) return ""

        val body = buildString {
            append("<user_memory>\n")
            append("Saved Preferences:\n")
            cleanPrefs.forEach { pref ->
                append("- [").append(pref.category).append("] ").append(pref.value).append('\n')
            }
            append("</user_memory>")
        }
        return if (body.length <= maxChars) body else body.take(maxChars - 16) + "\n</user_memory>"
    }
}
