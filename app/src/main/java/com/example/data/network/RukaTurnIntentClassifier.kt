package com.example.data.network

/** Pure conversation-intent classification, kept independent of Android and JSON for regression tests. */
object RukaTurnIntentClassifier {
    private val acknowledgementPhrases = setOf(
        "mhm", "mmhmm", "mhmm", "yep", "yup", "yeah", "yea", "yrp", "ok", "okay",
        "alright", "right", "sure", "nice", "goated", "lol", "lmao", "thanks", "thank you",
        "got it", "cool", "true", "exactly"
    )

    private val serverActionOrToolTokens = listOf(
        "channel", "category", "categories", "role", "roles", "webhook", "server",
        "thread", "event", "events", "poll", "embed", "invite", "automod", "audit",
        "lock", "unlock", "ban", "unban", "kick", "timeout", "mute", "nickname", "nick ",
        "purge", "delete", "remove", "wipe", "nuke", "create", "make ", "build", "setup",
        "set up", "rename", "edit", "move ", "clone", "pin ", "send_dm", "dm ",
        "react", "announce", "announcement", "broadcast", "permission", "perms",
        "summar", "recap", "what happened", "who said", "what did", "history",
        "earlier", "yesterday", "last night", "last hour", "last week", "today",
        "remember", "memory", "memorize", "save rule", "secret rule", "directive",
        "generate", "banner", "thumbnail", "meme",
        "continue", "resume", "execute", "run that", "run planned", "do it", "undo",
        "clean slate", "start fresh", "status", "check #", "<#", "<@&"
    )

    private val wordBoundaryToolPattern = Regex(
        """\b(image|images|picture|pic|pics|photo|photos|draw|logo|art|dm|pin|edit|move)\b""",
        RegexOption.IGNORE_CASE
    )

    fun normalize(raw: String): String = raw.trim().lowercase()
        .replace(Regex("^[\\s.!?,]+|[\\s.!?,]+$"), "")
        .replace(Regex("\\s+"), " ")

    fun isAcknowledgementOnly(raw: String): Boolean = normalize(raw) in acknowledgementPhrases

    /**
     * Returns true when a message is pure texting / casual chat (greetings, banter, short questions)
     * with no request to inspect server history/awareness, run Discord actions, generate images,
     * or store server memories. Allows Discord and in-app chat to reply fast without tool-JSON lag.
     */
    fun isPureCasualChat(raw: String): Boolean {
        val trimmed = raw.trim()
        if (trimmed.isBlank() || trimmed.length > 260) return false
        if (trimmed.startsWith("Continue the interrupted response", ignoreCase = true)) return false
        if (trimmed.contains('#')) return false
        val text = trimmed.lowercase()
        if (wordBoundaryToolPattern.containsMatchIn(text)) return false
        return serverActionOrToolTokens.none(text::contains)
    }

    fun isStructuralCleanupRequest(raw: String): Boolean {
        val text = raw.lowercase()
        val messageTargetOnly = text.contains("message") && !text.contains("categor")
        if (messageTargetOnly) return false
        val deleteIntent = listOf("delete", "remove", "wipe", "nuke", "clear", "annihilat", "sweep")
            .any(text::contains)
        val structureTarget = listOf("channel", "category", "categories", "server layout", "server structure")
            .any(text::contains)
        val broadScope = listOf("all", "every", "everything", "remaining", "old", "duplicate", "clean slate", "start fresh", "whole server")
            .any(text::contains)
        val explicitPluralStructure = text.contains("channels") || text.contains("categories")
        val explicitlyBothStructureTypes = text.contains("channel") &&
            (text.contains("categor") || text.contains("server structure") || text.contains("server layout"))
        return deleteIntent && structureTarget && (broadScope || explicitPluralStructure || explicitlyBothStructureTypes)
    }

    fun isKeepOneRequest(raw: String): Boolean {
        val text = raw.lowercase()
        return (text.contains("leave") || text.contains("keep")) &&
            (text.contains("one") || text.contains("1 channel")) &&
            (text.contains("channel") || text.contains("everything"))
    }
}
