package com.example.engine

/**
 * Classifies user intent per Spec §13 & §13.2:
 * 1. [UserIntent.CHAT]: Casual chat, greetings, banter, musings ("just chatting about games", "hmm", "..")
 *    -> Strictly NO plan card, NO approval card, NO tool runs.
 * 2. [UserIntent.QUESTION]: Explanation, exploration, questions about existing code or structure
 *    -> Read-only analysis, answered without entering full build pipeline.
 * 3. [UserIntent.BUILD_REQUEST]: Explicit building, scaffolding, editing, bugfixing, testing, or feature generation
 *    -> Enters Build mode with honest Definition of Done.
 */
data class ClassifiedIntent(
    val intent: UserIntent,
    val confidence: Float,
    val isPunctuationOnly: Boolean = false,
    val isFrustration: Boolean = false,
    val asksForArtifact: Boolean = false, // "the artifact", "the preview", "the creation", "the thing"
    val asksForExportZip: Boolean = false,
    val asksForRepo: Boolean = false
)

object IntentClassifier {

    private val CASUAL_CHAT_PATTERNS = listOf(
        Regex("""^(hi|hello|hey|yo|sup|howdy|good\s+(morning|afternoon|evening))\b""", RegexOption.IGNORE_CASE),
        Regex("""^(how\s+are\s+you|who\s+are\s+you|what\s+can\s+you\s+do|tell\s+me\s+a\s+joke)\b""", RegexOption.IGNORE_CASE),
        Regex("""^(hmm+|umm+|uh+|ok|okay|cool|nice|great|thanks|thank\s+you|got\s+it|sure)\b""", RegexOption.IGNORE_CASE),
        Regex("""\b(just\s+chatting|just\s+talking|talking\s+about|chatting\s+about)\b""", RegexOption.IGNORE_CASE),
        Regex("""\b(what\s+do\s+you\s+think\s+about|do\s+you\s+like|favorite\s+game)\b""", RegexOption.IGNORE_CASE)
    )

    private val QUESTION_PATTERNS = listOf(
        Regex("""^(what\s+is|where\s+is|why\s+is|how\s+does|can\s+you\s+explain|tell\s+me\s+about)\b""", RegexOption.IGNORE_CASE),
        Regex("""^(does\s+this|is\s+there|show\s+me\s+the\s+difference|explain\s+the)\b""", RegexOption.IGNORE_CASE),
        Regex("""\b(what\s+does\s+.+\s+do\??)$""", RegexOption.IGNORE_CASE)
    )

    private val BUILD_PATTERNS = listOf(
        Regex("""\b(build|create|code|implement|scaffold|make|generate|fix|patch|add|update|refactor|debug|compile|test|check|design|craft|develop|simulate|compose|redesign|upgrade|prototype)\b""", RegexOption.IGNORE_CASE),
        Regex("""\b(new\s+screen|new\s+component|add\s+button|fix\s+bug|write\s+code|html|javascript|css|kotlin)\b""", RegexOption.IGNORE_CASE),
        Regex("""\b(universe|solar\s*system|cosmos|galaxy|game\s*engine|music\s*player|operating\s*system|level\s*editor|shader\s*studio|synth|sequencer|daw)\b""", RegexOption.IGNORE_CASE),
        Regex("""\b(dusk|aio\s+check|roadmap|plan)\b""", RegexOption.IGNORE_CASE)
    )

    private val FRUSTRATION_PATTERNS = listOf(
        Regex("""\b(wtf|wth|are\s+you\s+stupid|broken|stop\s+repeating|did\s+not\s+work|fails\s+again|stuck)\b""", RegexOption.IGNORE_CASE)
    )

    private val ARTIFACT_VOCAB_PATTERNS = listOf(
        Regex("""\b(the\s+artifact|the\s+creation|the\s+preview|the\s+thing)\b""", RegexOption.IGNORE_CASE)
    )

    private val ZIP_PATTERNS = listOf(
        Regex("""\b(the\s+zip|export\s+zip|download\s+zip)\b""", RegexOption.IGNORE_CASE)
    )

    private val REPO_PATTERNS = listOf(
        Regex("""\b(the\s+repo|github\s+repo|git\s+repo)\b""", RegexOption.IGNORE_CASE)
    )

    fun classify(message: String): ClassifiedIntent {
        val trimmed = message.trim()
        if (trimmed.isEmpty()) {
            return ClassifiedIntent(intent = UserIntent.CHAT, confidence = 1.0f)
        }

        // Check if message is punctuation-only (e.g. "..", "...", "?", "!!")
        val isPunctuationOnly = trimmed.all { !it.isLetterOrDigit() && !it.isWhitespace() }
        if (isPunctuationOnly) {
            return ClassifiedIntent(
                intent = UserIntent.CHAT,
                confidence = 1.0f,
                isPunctuationOnly = true
            )
        }

        val isFrustration = FRUSTRATION_PATTERNS.any { it.containsMatchIn(trimmed) }
        val asksForArtifact = ARTIFACT_VOCAB_PATTERNS.any { it.containsMatchIn(trimmed) }
        val asksForZip = ZIP_PATTERNS.any { it.containsMatchIn(trimmed) }
        val asksForRepo = REPO_PATTERNS.any { it.containsMatchIn(trimmed) }

        // If user is explicitly asking for the artifact/preview/zip, it's not starting a brand new build
        if (asksForArtifact && !BUILD_PATTERNS.any { it.containsMatchIn(trimmed) }) {
            return ClassifiedIntent(
                intent = UserIntent.QUESTION,
                confidence = 0.9f,
                asksForArtifact = true,
                asksForExportZip = asksForZip,
                asksForRepo = asksForRepo,
                isFrustration = isFrustration
            )
        }

        // Check explicit casual chat
        if (CASUAL_CHAT_PATTERNS.any { it.containsMatchIn(trimmed) } && !BUILD_PATTERNS.any { it.containsMatchIn(trimmed) }) {
            return ClassifiedIntent(
                intent = UserIntent.CHAT,
                confidence = 0.95f,
                isFrustration = isFrustration,
                asksForArtifact = asksForArtifact,
                asksForExportZip = asksForZip,
                asksForRepo = asksForRepo
            )
        }

        // Check build triggers
        val hasBuildKeyword = BUILD_PATTERNS.any { it.containsMatchIn(trimmed) }
        if (hasBuildKeyword) {
            return ClassifiedIntent(
                intent = UserIntent.BUILD_REQUEST,
                confidence = 0.9f,
                isFrustration = isFrustration,
                asksForArtifact = asksForArtifact,
                asksForExportZip = asksForZip,
                asksForRepo = asksForRepo
            )
        }

        // Check question triggers
        val hasQuestionKeyword = QUESTION_PATTERNS.any { it.containsMatchIn(trimmed) } || trimmed.endsWith("?")
        if (hasQuestionKeyword) {
            return ClassifiedIntent(
                intent = UserIntent.QUESTION,
                confidence = 0.85f,
                isFrustration = isFrustration,
                asksForArtifact = asksForArtifact,
                asksForExportZip = asksForZip,
                asksForRepo = asksForRepo
            )
        }

        // Default to CHAT when unsure (Spec §13: "If unsure, ask in Chat; never default to Build")
        return ClassifiedIntent(
            intent = UserIntent.CHAT,
            confidence = 0.7f,
            isFrustration = isFrustration,
            asksForArtifact = asksForArtifact,
            asksForExportZip = asksForZip,
            asksForRepo = asksForRepo
        )
    }
}
