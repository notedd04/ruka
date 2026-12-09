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

/**
 * Recovers the FULL underlying source code of the active creation in a chat thread (or saved
 * Creations library) whenever the user sends a follow-up request such as "add weapons",
 * "fix the jump", "change colors", or "add dark mode" — ensuring AIO edits the real existing
 * codebase rather than rebuilding from a lossy summary.
 */
object CreationSourceTracker {

    private val ITERATIVE_EDIT_REGEX = Regex(
        """\b(add|more|weapon|weapons|enemy|enemies|level|levels|boss|power.?up|skin|skins|shop|upgrade|upgrades|fix|bug|broken|glitch|error|crash|blank|change|update|modify|edit|improve|polish|better|faster|slower|bigger|smaller|harder|easier|darker|brighter|theme|color|colour|sound|audio|music|sfx|volume|mute|haptic|button|control|controls|joystick|d.?pad|pause|menu|settings|save|leaderboard|score|multiplayer|animation|shader|particle|effect|effects|remove|delete|replace|keep|continue|finish|expand|rework|refactor|redesign|revise|resize|fit|screen|mobile|landscape|portrait|responsive|it|that|this|the game|the app|the site|the website|the animation)\b""",
        RegexOption.IGNORE_CASE
    )

    private val BRAND_NEW_TOPIC_REGEX = Regex(
        """^\s*(create|build|make|generate)\s+(a\s+)?(completely\s+)?(new|different|brand\s+new)\b""",
        RegexOption.IGNORE_CASE
    )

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
     * Resolves whether the user's [latestUserPrompt] is iterating on an existing creation,
     * checking the current conversation first and then matching saved library creations by title.
     */
    fun resolveForFollowUp(
        latestUserPrompt: String,
        history: List<ChatTurn>,
        savedDevFiles: List<DevFileEntity> = emptyList()
    ): ActiveCreationSource? {
        val trimmed = latestUserPrompt.trim()
        if (trimmed.isBlank()) return null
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
        if (inThread != null) {
            val turnsSinceCreation = (history.lastIndex - inThread.originMessageIndex).coerceAtLeast(0)
            // Always keep active source when within 6 messages OR user asks for any edit/feature
            if (turnsSinceCreation <= 6 || ITERATIVE_EDIT_REGEX.containsMatchIn(trimmed)) {
                return inThread
            }
        }

        // Cross-chat lookup: if user names a saved creation (e.g. "add weapons to Star Drift")
        val lowerPrompt = trimmed.lowercase()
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
