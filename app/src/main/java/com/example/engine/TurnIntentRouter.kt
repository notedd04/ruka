package com.example.engine

/**
 * Deterministic TurnIntent router classifying every user prompt BEFORE system prompts,
 * workspace tools, or coding scaffolding are assembled (Ticket T1.9).
 */
enum class TurnIntent {
    CASUAL_CHAT,
    CREATIVE_TEXT,
    MEDIA_GEN,
    PROJECT_BUILD,
    PLAN_MODE,
    DEVICE_ACTION,
    RESEARCH
}

object TurnIntentRouter {

    private val MEDIA_GEN_RE = Regex(
        """\b(generate|create|make|draw|paint|render|compose|synthesize|design)\s+(?:an?\s+|some\s+)?(?:image|picture|artwork|illustration|logo|icon|avatar|wallpaper|photo|portrait|music|song|track|beat|melody|jingle|voiceover|voice\s+clip|audio\s+clip)\b""",
        RegexOption.IGNORE_CASE
    )

    private val CREATIVE_TEXT_RE = Regex(
        """\b(?:write|draft|compose|brainstorm|summarize|rewrite|proofread|translate|explain)\s+(?:an?\s+|the\s+|some\s+)?(?:short\s+)?(?:story|poem|essay|article|blog\s*post|email|letter|resume|cover\s+letter|lyrics|script|dialogue|novel|summary|caption)\b""",
        RegexOption.IGNORE_CASE
    )

    private val ANIMATION_BUILD_RE = Regex(
        """\b(?:animat(?:e|ed|ion|ions)|motion\s*(?:graphics?|design|piece|stage|loop)|muse(?:\s*motion)?|living\s*ink|kinetic\s*(?:type|typography|poster|title|reel)|showreel|title\s*sequence|logo\s*(?:reveal|anim(?:ation)?)|svg\s*(?:morph|anim(?:ation)?)|vector\s*(?:anim(?:ation)?|motion)|loop(?:ing)?\s*(?:animation|poster|intro|visual)|animated\s*(?:poster|card|logo|intro|banner))\b""",
        RegexOption.IGNORE_CASE
    )

    private val BUILD_STRONG_RE = Regex(
        """\b(?:build|create|develop|architect|scaffold|implement|code|program|make|design|refactor|fix\s+(?:the\s+|this\s+)?(?:bug|error|crash|layout|button|code|build)|add\s+(?:a\s+|the\s+)?(?:feature|screen|button|component|endpoint)|debug|patch)\b.*\b(?:app|application|game|website|landing\s+page|dashboard|calculator|simulator|player|tool|ui|screen|api|server|backend|database|script|module|function|class|html|css|js|javascript|typescript|react|kotlin|compose|python|three\.js|webgl|android|apk|project|workspace|file|code|animation|motion\s*graphic|showreel|poster|svg|kinetic)\b""",
        RegexOption.IGNORE_CASE
    )

    private val RESEARCH_RE = Regex(
        """\b(?:search\s+(?:the\s+)?web|look\s+up|latest\s+news|current\s+price|what\s+is\s+the\s+weather|who\s+won|compare\s+|research\s+)\b""",
        RegexOption.IGNORE_CASE
    )

    fun classify(
        prompt: String,
        planModeEnabled: Boolean = false,
        webSearchEnabled: Boolean = false,
        hasActiveProjectTarget: Boolean = false,
        hasAttachments: Boolean = false,
        isDeviceActionMatch: Boolean = false
    ): TurnIntent {
        // Plan Mode is frozen: route straight to execution/build/media/chat instead of blocking.
        if (isDeviceActionMatch) return TurnIntent.DEVICE_ACTION

        val trimmed = prompt.trim()
        if (trimmed.isBlank()) return TurnIntent.CASUAL_CHAT

        // Route animation / Muse Motion prompts directly to PROJECT_BUILD so domain skills & single-shot
        // Muse Motion 3.0 guidance always fire (never falling through to CASUAL_CHAT or MEDIA_GEN).
        val isPureInfoQuestion = Regex(
            """^\s*(?:what\s+(?:is|are)|why\s+(?:is|does|do)|how\s+(?:does|do|is)|explain\s+|tell\s+me\s+about)\b""",
            RegexOption.IGNORE_CASE
        ).containsMatchIn(trimmed)
        if (ANIMATION_BUILD_RE.containsMatchIn(trimmed) && !isPureInfoQuestion) {
            return TurnIntent.PROJECT_BUILD
        }
        if (MEDIA_GEN_RE.containsMatchIn(trimmed) && !BUILD_STRONG_RE.containsMatchIn(trimmed)) {
            return TurnIntent.MEDIA_GEN
        }
        if (CREATIVE_TEXT_RE.containsMatchIn(trimmed) && !BUILD_STRONG_RE.containsMatchIn(trimmed)) {
            return TurnIntent.CREATIVE_TEXT
        }
        if (BUILD_STRONG_RE.containsMatchIn(trimmed)) {
            return TurnIntent.PROJECT_BUILD
        }
        val legacyIntent = IntentClassifier.classify(trimmed)
        if (legacyIntent.intent == UserIntent.BUILD_REQUEST) {
            return TurnIntent.PROJECT_BUILD
        }
        if (hasActiveProjectTarget && (
                trimmed.contains("update", ignoreCase = true) ||
                    trimmed.contains("change", ignoreCase = true) ||
                    trimmed.contains("fix", ignoreCase = true) ||
                    trimmed.contains("patch", ignoreCase = true) ||
                    trimmed.contains("edit", ignoreCase = true) ||
                    trimmed.contains("add", ignoreCase = true) ||
                    hasAttachments
                )
        ) {
            return TurnIntent.PROJECT_BUILD
        }
        if (webSearchEnabled || RESEARCH_RE.containsMatchIn(trimmed)) {
            return TurnIntent.RESEARCH
        }
        if (hasActiveProjectTarget && legacyIntent.intent == UserIntent.QUESTION && !trimmed.contains("why ", true) && !trimmed.contains("what is ", true)) {
            return TurnIntent.PROJECT_BUILD
        }
        return TurnIntent.CASUAL_CHAT
    }

    /**
     * Prefer one runnable HTML/aio artifact.
     * Delegates to [WorkModeResolver.prefersSingleShotCreation] so games, motion, 3D web,
     * and explicit single-file requests share one policy (Phase C).
     */
    fun prefersSingleHtmlOutput(prompt: String): Boolean =
        WorkModeResolver.prefersSingleShotCreation(prompt)
}
