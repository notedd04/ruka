package com.example.engine

import com.example.ai.ChatTurn
import com.example.data.local.DevFileEntity

data class ActiveCreationSource(
    val title: String,
    val language: String,      // "aio" or "html"
    val rawSource: String,
    val contentHash: String,
    val originMessageIndex: Int // -1 when loaded from saved dev_files library
)

enum class PromptIntent {
    STOP,
    CASUAL_CHAT,
    DEVICE_ACTION,
    CREATE_NEW,
    EDIT_CREATION
}

/**
 * Recovers the FULL underlying source code of the active creation in a chat thread (or saved
 * Creations library) ONLY when the user explicitly intends to iterate on or inspect it —
 * never on casual greetings, approvals ("yes this is good"), general questions, or "stop".
 */
object CreationSourceTracker {

    private val STOP_OR_CANCEL_REGEX = Regex(
        """^\s*(?:stop|stop it|stop now|stop please|please stop|cancel|cancel that|abort|halt|hold on|wait|never\s*mind|nevermind|quit|end)\s*[.!?]*\s*$""",
        RegexOption.IGNORE_CASE
    )

    private val CASUAL_GREETING_OR_APPROVAL_REGEX = Regex(
        """^\s*(?:hi|hello|hey|yo|sup|howdy|good\s+(?:morning|afternoon|evening|night)|morning|evening|ok|okay|k|kk|yes|yeah|yep|yup|no|nope|nah|cool|nice|great|awesome|amazing|perfect|sweet|solid|dope|fire|bet|alright|got\s+it|sounds\s+good|looks\s+good|that\s+works|works\s+well|good\s+job|nice\s+job|well\s+done|love\s+it|lgtm|thanks|thank\s+you|thx|ty|yes\s+(?:this|that|it)\s+(?:is\s+)?(?:good|great|nice|fine|awesome|perfect|works)|(?:this|that|it)\s+(?:is\s+)?(?:good|great|nice|awesome|perfect)|how\s+are\s+you|what'?s\s+up|who\s+are\s+you)(?:\s+(?:aio|bro|man|dude|friend|there))?\s*[.!?]*\s*$""",
        RegexOption.IGNORE_CASE
    )

    private val DEVICE_ACTION_HINT_REGEX = Regex(
        """\b(?:flashlight|torch|volume|mute|unmute|alarm|timer|spotify|youtube|wifi|wi-fi|bluetooth|battery|storage|thermal|ram|diagnostics|settings|calendar|remind|email|sms|dial|call|navigate|maps)\b""",
        RegexOption.IGNORE_CASE
    )

    private val EXPLICIT_CREATION_VERB_REGEX = Regex(
        """\b(?:make|build|create|design|generate|code|write|craft|develop|prototype|remake|recreate|rebuild|clone|compose|animate|draw|paint|draft)\b""",
        RegexOption.IGNORE_CASE
    )

    private val ITERATIVE_VERB_REGEX = Regex(
        """\b(?:add|remove|delete|replace|fix|debug|repair|update|change|modify|edit|upgrade|refactor|rework|redesign|revise|resize|optimize|animate|adjust|tweak|polish|expand|finish|continue|nerf|buff|spawn|enable|disable|swap|move|make|turn)\b""",
        RegexOption.IGNORE_CASE
    )

    private val ITERATIVE_TARGET_REGEX = Regex(
        """\b(?:weapon|weapons|gun|sword|enemy|enemies|boss|bosses|level|levels|stage|stages|map|world|shop|skin|skins|inventory|quest|score|hp|health|shield|shields|damage|jump|gravity|physics|speed|control|controls|joystick|d.?pad|button|buttons|hud|menu|pause|leaderboard|multiplayer|shader|shaders|three\.?js|3d|lighting|shadow|shadows|texture|textures|particle|particles|camera|collision|hitbox|sfx|audio|bgm|music|layout|overflow|viewport|responsive|portrait|landscape|dark\s*mode|light\s*mode|background|palette|color|colour|title|the\s+game|this\s+game|that\s+game|the\s+app|this\s+app|the\s+site|this\s+site|the\s+website|the\s+creation|the\s+code|the\s+bug|blank\s+screen)\b""",
        RegexOption.IGNORE_CASE
    )

    private val STANDALONE_ITERATIVE_PHRASE_REGEX = Regex(
        """\b(?:add\s+(?:a|an|more|new)?\s*\w+|fix\s+(?:the|this|that)\b|make\s+(?:it|the\s+\w+)\s+(?:faster|slower|harder|easier|bigger|smaller|darker|brighter|3d|smoother|responsive)|change\s+(?:the\s+)?(?:color|colour|theme|background|speed|controls|music|sound)|update\s+(?:the\s+)?\w+)\b""",
        RegexOption.IGNORE_CASE
    )

    private val BRAND_NEW_TOPIC_REGEX = Regex(
        """^\s*(?:create|build|make|generate)\s+(?:a\s+)?(?:completely\s+)?(?:new|different|brand\s+new)\b""",
        RegexOption.IGNORE_CASE
    )

    fun isStopOrCancelPrompt(text: String): Boolean {
        val trimmed = text.trim()
        if (trimmed.isBlank() || trimmed.length > 40) return false
        return STOP_OR_CANCEL_REGEX.matches(trimmed)
    }

    fun isCasualChatOrApproval(text: String): Boolean {
        val trimmed = text.trim()
        if (trimmed.isBlank()) return true
        if (isStopOrCancelPrompt(trimmed)) return false
        if (CASUAL_GREETING_OR_APPROVAL_REGEX.matches(trimmed)) return true
        return false
    }

    fun isLikelyDeviceActionPrompt(text: String): Boolean =
        DEVICE_ACTION_HINT_REGEX.containsMatchIn(text) ||
            DeviceActionHelper.needsDiagnosticsContext(text)

    private val EXPLICIT_REVIEW_OR_AUDIT_REGEX = Regex(
        """\b(?:review|audit|inspect|critique|evaluate|qa|playtest|diagnose|troubleshoot)\s+(?:the\s+|this\s+|my\s+)?(?:app|game|site|website|page|creation|ui|layout|render|rendering|screen|visuals|screenshot|code|build)\b|\b(?:check|verify|test)\s+(?:the\s+|this\s+|my\s+)?(?:layout|ui|render|rendering|visuals|screenshot|overflow|overlap|blank\s+screen|white\s+screen)\b|\b(?:fix|debug|repair)\s+(?:the\s+|this\s+)?(?:layout|ui|visual|render|rendering|overlap|overflow|clipping|blank\s+screen|white\s+screen|screenshot)\b""",
        RegexOption.IGNORE_CASE
    )

    /**
     * Returns true ONLY when the user explicitly asks AIO to review, audit, playtest, inspect
     * visuals/layout, or debug a rendering bug. Ordinary build/edit requests skip automatic
     * post-generation LLM review passes so generation finishes immediately without hanging at 99%.
     */
    fun isExplicitReviewOrAuditRequest(prompt: String): Boolean {
        val trimmed = prompt.trim()
        if (trimmed.isBlank()) return false
        return EXPLICIT_REVIEW_OR_AUDIT_REGEX.containsMatchIn(trimmed)
    }

    fun classifyPromptIntent(
        prompt: String,
        hasInThreadCreation: Boolean,
        hasExplicitSourceAttachment: Boolean = false
    ): PromptIntent {
        val trimmed = prompt.trim()
        if (isStopOrCancelPrompt(trimmed)) return PromptIntent.STOP
        if (isCasualChatOrApproval(trimmed)) return PromptIntent.CASUAL_CHAT
        if (hasExplicitSourceAttachment) return PromptIntent.EDIT_CREATION
        val detectedCat = AioStagedCreationEngine.detectIntendedCategory(trimmed)
        if (BRAND_NEW_TOPIC_REGEX.containsMatchIn(trimmed) || detectedCat != null && !hasInThreadCreation) {
            return PromptIntent.CREATE_NEW
        }
        val wantsEdit = hasInThreadCreation && isCreationEditPrompt(trimmed)
        if (wantsEdit) return PromptIntent.EDIT_CREATION
        if (detectedCat != null) return PromptIntent.CREATE_NEW
        if (isLikelyDeviceActionPrompt(trimmed)) return PromptIntent.DEVICE_ACTION
        return PromptIntent.CASUAL_CHAT
    }

    fun isCreationEditPrompt(trimmed: String): Boolean {
        if (trimmed.isBlank()) return false
        if (isStopOrCancelPrompt(trimmed) || isCasualChatOrApproval(trimmed)) return false
        if (BRAND_NEW_TOPIC_REGEX.containsMatchIn(trimmed)) return false
        val hasTargetAndVerb = ITERATIVE_VERB_REGEX.containsMatchIn(trimmed) &&
            ITERATIVE_TARGET_REGEX.containsMatchIn(trimmed)
        val hasStandalonePhrase = STANDALONE_ITERATIVE_PHRASE_REGEX.containsMatchIn(trimmed) &&
            !Regex("""^\s*(?:hello|hi|hey|yes|no|thanks|ok)\b""", RegexOption.IGNORE_CASE).containsMatchIn(trimmed)
        return hasTargetAndVerb || hasStandalonePhrase
    }

    /** Finds the newest complete interactive creation fence inside [history]. */
    fun findLatestInHistory(history: List<ChatTurn>): ActiveCreationSource? {
        for (idx in history.indices.reversed()) {
            val turn = history[idx]
            if (turn.role != "assistant") continue
            val extracted = CreationLibraryHelper.extractCreationsFromMarkdown(turn.content).lastOrNull()
            if (extracted != null && extracted.rawSource.length >= 48) {
                return ActiveCreationSource(
                    title = extracted.project.title.ifBlank { "Current Creation" },
                    language = extracted.storageLanguage,
                    rawSource = extracted.rawSource,
                    contentHash = extracted.contentHash,
                    originMessageIndex = idx
                )
            }
        }
        return null
    }

    /**
     * Resolves whether the user's [latestUserPrompt] is explicitly iterating on an existing creation,
     * checking the current conversation first and then matching saved library creations by title.
     * Casual greetings, approvals ("yes this is good"), and "stop" always return null.
     */
    fun resolveForFollowUp(
        latestUserPrompt: String,
        history: List<ChatTurn>,
        savedDevFiles: List<DevFileEntity> = emptyList()
    ): ActiveCreationSource? {
        val trimmed = latestUserPrompt.trim()
        if (trimmed.isBlank()) return null
        if (isStopOrCancelPrompt(trimmed) || isCasualChatOrApproval(trimmed)) return null
        // Skip if the user prompt already explicitly embeds the full source code
        if (trimmed.contains("CURRENT COMPLETE SOURCE CODE FOR", ignoreCase = true) ||
            trimmed.contains("```aio") ||
            trimmed.contains("```html") ||
            trimmed.contains("<!doctype html", ignoreCase = true)
        ) {
            return null
        }
        if (BRAND_NEW_TOPIC_REGEX.containsMatchIn(trimmed)) return null

        val inThread = findLatestInHistory(history)
        if (inThread != null && isCreationEditPrompt(trimmed)) {
            return inThread
        }

        // Cross-chat lookup: if user explicitly names a saved creation with an edit verb (e.g. "Update starblaster to add shields")
        val lowerPrompt = trimmed.lowercase()
        val hasActionVerb = EXPLICIT_CREATION_VERB_REGEX.containsMatchIn(lowerPrompt) ||
            ITERATIVE_VERB_REGEX.containsMatchIn(lowerPrompt)
        if (hasActionVerb) {
            val matchedFile = savedDevFiles
                .filter { it.path.startsWith("creations/") && it.content.length >= 48 }
                .sortedByDescending { it.isStarred }
                .firstOrNull { file ->
                    val slugTitle = file.path.substringAfterLast('/')
                        .substringBeforeLast('.')
                        .replace(Regex("_[0-9a-f]{6}$"), "")
                        .replace('_', ' ')
                        .trim()
                        .lowercase()
                    slugTitle.length >= 4 && lowerPrompt.contains(slugTitle)
                }

            if (matchedFile != null) {
                val lang = if (matchedFile.language.equals("aio", true) || AioFormat.isAioSource(matchedFile.content)) "aio" else "html"
                val title = matchedFile.path.substringAfterLast('/')
                    .substringBeforeLast('.')
                    .replace(Regex("_[0-9a-f]{6}$"), "")
                    .replace('_', ' ')
                    .trim()
                    .replaceFirstChar { it.uppercase() }
                return ActiveCreationSource(
                    title = title.ifBlank { "Saved Creation" },
                    language = lang,
                    rawSource = matchedFile.content,
                    contentHash = matchedFile.id.removePrefix("creation_"),
                    originMessageIndex = -1
                )
            }
        }

        return null
    }

    /** Formats an explicit full-source context instruction for single-pass high-context models. */
    fun buildFullSourceEditInstruction(source: ActiveCreationSource): String = buildString {
        val fence = if (source.language == "aio") "aio" else "html"
        append("[ACTIVE CREATION SOURCE — \"${source.title}\" (${source.rawSource.length} chars)]\n")
        append("Below is the EXACT, COMPLETE current source code of the user's existing creation. ")
        append("Modify and extend THIS codebase directly — preserve every working feature, palette, layout, controls, audio, and art direction unless the user explicitly asks to change them. ")
        append("NEVER rewrite a simpler/worse version from memory. Return the COMPLETE updated file inside one ```$fence fence.\n")
        append("```$fence\n")
        append(source.rawSource.trim())
        append("\n```")
    }
}
