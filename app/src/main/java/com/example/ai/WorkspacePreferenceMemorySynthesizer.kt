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
            key = "concise_no_verbose_planning",
            category = "planning",
            regex = Regex("""\b(stop|no|quit|avoid|don't|dont)\b.{0,28}\b(verbose|planning|plan mode|yapping|yap|boilerplate|open question)""", RegexOption.IGNORE_CASE),
            ruleText = "Keep responses concise; never force verbose planning blueprints or 'Open Question' boilerplate unless explicitly asked."
        ),
        PreferencePattern(
            key = "no_one_shot_html",
            category = "build",
            regex = Regex("""\b(stop|no|avoid|don't|dont|not)\b.{0,28}\b(one[- ]?shot|weak)\s*(html|webview)""", RegexOption.IGNORE_CASE),
            ruleText = "Do not dump trivial one-shot HTML or weak WebView prototypes; build structured, verified, native/real runnable artifacts."
        ),
        PreferencePattern(
            key = "save_in_memory",
            category = "style",
            regex = Regex("""\b(save|remember|keep)\b.{0,24}\b(in memory|that preference|always)\b""", RegexOption.IGNORE_CASE),
            ruleText = "" // handled dynamically with full prompt snippet
        ),
        PreferencePattern(
            key = "no_premade_apps",
            category = "aesthetic",
            regex = Regex("""\b(no|don't|dont|shouldn't|sudnt)\b.{0,24}\b(premade|template|boilerplate)\s*apps?""", RegexOption.IGNORE_CASE),
            ruleText = "Never substitute premade template apps; generate bespoke, ambitious solutions tailored to the user's request."
        ),
        PreferencePattern(
            key = "no_ark_engine",
            category = "build",
            regex = Regex("""\b(remove|no|stop|without)\b.{0,24}\bark\s*engine""", RegexOption.IGNORE_CASE),
            ruleText = "Do not reference or target Ark Engine; use native Compose/OpenGL or clean modular architectures."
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
        priorUserPrompts: List<String>,
        maxPromptCount: Int = 6,
        maxChars: Int = 1_200
    ): String {
        val cleanPrefs = preferences
            .filter { it.value.isNotBlank() }
            .sortedByDescending { it.updatedAtMillis }
            .take(10)
        val cleanPrompts = priorUserPrompts
            .map { it.replace(Regex("""\s+"""), " ").trim() }
            .filter { it.length >= 12 }
            .distinct()
            .takeLast(maxPromptCount)
            .map { if (it.length > 160) it.take(157) + "..." else it }

        if (cleanPrefs.isEmpty() && cleanPrompts.isEmpty()) return ""

        val body = buildString {
            append("<user_memory>\n")
            if (cleanPrefs.isNotEmpty()) {
                append("Saved Preferences:\n")
                cleanPrefs.forEach { pref ->
                    append("- [").append(pref.category).append("] ").append(pref.value).append('\n')
                }
            }
            if (cleanPrompts.isNotEmpty()) {
                append("Prior Workspace Intent:\n")
                cleanPrompts.forEach { p ->
                    append("- ").append(p).append('\n')
                }
            }
            append("</user_memory>")
        }
        return if (body.length <= maxChars) body else body.take(maxChars - 16) + "\n</user_memory>"
    }
}
