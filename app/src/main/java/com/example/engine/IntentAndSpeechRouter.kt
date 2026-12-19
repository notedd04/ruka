package com.example.engine

/**
 * Classifies user prompts across 3 channels (Spec v2 Sections 13, 13.2, 10.5)
 * and provides pure-Kotlin speech cleaning + degenerate/empty response detection.
 */
enum class UserIntent {
    CHAT,
    QUESTION,
    BUILD_REQUEST
}

object IntentAndSpeechRouter {

    private val BUILD_VERBS = listOf(
        "build ", "create ", "make me ", "generate ", "scaffold ", "implement ",
        "write a ", "write an ", "refactor ", "fix the ", "add a ", "add an ",
        "patch ", "compile ", "recreate ", "clone ", "design a ", "code a "
    )

    private val CASUAL_TOKENS = setOf(
        "hi", "hey", "hello", "yo", "sup", "hmm", "hm", "ok", "okay", "cool",
        "nice", "thanks", "thank you", "lol", "lmao", "yes", "no", "yeah", "nope",
        "sure", "fine", "great", "good"
    )

    private val ARTIFACT_INQUIRY_PATTERNS = listOf(
        Regex("""^\s*(the\s+)?artifact\??\s*$""", RegexOption.IGNORE_CASE),
        Regex("""^\s*(where('?s|\s+is)\s+the\s+)?(artifact|preview|creation|thing|app)\??\s*$""", RegexOption.IGNORE_CASE),
        Regex("""\bshow\s+(me\s+)?(the\s+)?(artifact|preview|creation|running\s+app)\b""", RegexOption.IGNORE_CASE),
        Regex("""\bi\s+want\s+the\s+artifact\b""", RegexOption.IGNORE_CASE)
    )

    private val FRUSTRATION_PATTERNS = listOf(
        Regex("""\b(wtf|what\s+the\s+heck|useless|broken|unusable|still\s+not\s+working|stop\s+repeating)\b""", RegexOption.IGNORE_CASE)
    )

    private val PUNCTUATION_ONLY_REGEX = Regex("""^[\s.,!?;:\-_`'\"~^*()\[\]{}<>/\\|+=…]+$""")
    private val FENCED_CODE_REGEX = Regex("""```[\s\S]*?```""")
    private val INLINE_CODE_REGEX = Regex("""`([^`]+)`""")
    private val MARKDOWN_LINK_REGEX = Regex("""\[([^\]]+)\]\(([^)]+)\)""")
    private val URL_REGEX = Regex("""https?://\S+""")
    private val HEADING_PREFIX_REGEX = Regex("""^#{1,6}\s+""", RegexOption.MULTILINE)
    private val BULLET_PREFIX_REGEX = Regex("""^\s*[-*•]\s+""", RegexOption.MULTILINE)
    private val AIO_TAG_REGEX = Regex("""\[\[AIO_ATTACH:[^\]]+\]\]""")
    private val BRACKET_TAG_REGEX = Regex("""^\[[A-Z0-9_]+(?:\s+[^\]\n]+)?]:?\s*""", RegexOption.MULTILINE)

    fun classifyIntent(rawPrompt: String, hasActiveProject: Boolean = false): UserIntent {
        val text = rawPrompt.trim()
        if (text.isEmpty()) return UserIntent.CHAT
        val lower = text.lowercase()

        // Pure punctuation ("..", "???") or short greetings NEVER trigger Build mode or re-run tools.
        if (isPunctuationOnly(text) || lower in CASUAL_TOKENS) return UserIntent.CHAT

        // Explicit artifact follow-ups ask for the preview/project link, not a new build plan.
        if (isArtifactInquiry(text)) return UserIntent.QUESTION

        // Casual chatting about games/music stays in Chat mode.
        if (lower.startsWith("just chatting") || lower.startsWith("let's chat") ||
            lower.startsWith("talking about") || lower.startsWith("chatting about")
        ) {
            return UserIntent.CHAT
        }

        // Questions about the project or concepts route to QUESTION.
        if (text.endsWith("?") && BUILD_VERBS.none { lower.startsWith(it) }) {
            return UserIntent.QUESTION
        }
        if (hasActiveProject && (lower.startsWith("what ") || lower.startsWith("why ") ||
                lower.startsWith("how ") || lower.startsWith("where ") || lower.startsWith("which "))
        ) {
            return UserIntent.QUESTION
        }

        // Clear build verbs paired with actionable target phrases enter BUILD_REQUEST.
        val hasBuildIntent = BUILD_VERBS.any { it in lower } && (
            "app" in lower || "page" in lower || "site" in lower || "player" in lower ||
                "game" in lower || "component" in lower || "screen" in lower || "file" in lower ||
                "project" in lower || "ui" in lower || "feature" in lower || "code" in lower ||
                "html" in lower || "css" in lower || "js" in lower || "kotlin" in lower ||
                "spotify" in lower || "dashboard" in lower || "repo" in lower || "patch" in lower ||
                "bug" in lower || "error" in lower
            )
        if (hasBuildIntent) return UserIntent.BUILD_REQUEST

        // Default to Chat when unsure (never default to Build).
        return UserIntent.CHAT
    }

    fun isPunctuationOnly(text: String): Boolean =
        text.isNotBlank() && PUNCTUATION_ONLY_REGEX.matches(text)

    fun isArtifactInquiry(text: String): Boolean =
        ARTIFACT_INQUIRY_PATTERNS.any { it.containsMatchIn(text.trim()) }

    fun isFrustrationSignal(text: String, previousUserMessage: String? = null): Boolean {
        val clean = text.trim()
        if (clean.isEmpty()) return false
        if (FRUSTRATION_PATTERNS.any { it.containsMatchIn(clean) }) return true
        if (!previousUserMessage.isNullOrBlank() && clean.length >= 6 &&
            clean.equals(previousUserMessage.trim(), ignoreCase = true)
        ) return true
        return false
    }

    /**
     * Rejects blank responses, bare backticks (`` `` ``), or punctuation-only output (Spec v2 Section 13 & 13.2).
     */
    fun isEffectivelyEmptyResponse(rawText: String): Boolean {
        val stripped = rawText
            .replace(AIO_TAG_REGEX, "")
            .replace(BRACKET_TAG_REGEX, "")
            .trim()
        if (stripped.isEmpty()) return true
        if (PUNCTUATION_ONLY_REGEX.matches(stripped)) return true
        val alnumCount = stripped.count { it.isLetterOrDigit() }
        return alnumCount == 0
    }

    /**
     * Strips leading machine tags like `[GITHUB_REPO_TREE notedd04/ruka@main]:` cleanly.
     */
    fun stripMachineTags(text: String): String =
        text.replace(BRACKET_TAG_REGEX, "").trim()

    /**
     * Cleans assistant Markdown for natural speech output (Spec v2 Section 10.5):
     * No markdown, no raw code, no links, no emoji; code fences become "I put the code in the chat."
     */
    fun cleanTextForSpeech(markdown: String): String {
        if (markdown.isBlank()) return ""
        var out = markdown
        out = out.replace(AIO_TAG_REGEX, "")
        out = out.replace(BRACKET_TAG_REGEX, "")
        out = out.replace(FENCED_CODE_REGEX, " I put the code in the chat. ")
        out = out.replace(MARKDOWN_LINK_REGEX) { it.groupValues[1] }
        out = out.replace(URL_REGEX, "")
        out = out.replace(INLINE_CODE_REGEX) { it.groupValues[1] }
        out = out.replace(HEADING_PREFIX_REGEX, "")
        out = out.replace(BULLET_PREFIX_REGEX, "")
        out = out.replace(Regex("""[*_~#>|]+"""), " ")
        out = out.replace(Regex("""---{1,}"""), " ")
        // Remove surrogate-pair emoji & common symbol ranges
        out = buildString(out.length) {
            for (ch in out) {
                val type = Character.getType(ch)
                if (type != Character.SURROGATE.toInt() && type != Character.OTHER_SYMBOL.toInt()) {
                    append(ch)
                }
            }
        }
        return out.replace(Regex("""\s+"""), " ").trim()
    }
}
