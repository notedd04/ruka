package com.example.data.network

/** Pure conversation-intent classification, kept independent of Android and JSON for regression tests. */
object RukaTurnIntentClassifier {
    private val acknowledgementPhrases = setOf(
        "mhm", "mmhmm", "mhmm", "yep", "yup", "yeah", "yea", "yrp", "ok", "okay",
        "alright", "right", "sure", "nice", "goated", "lol", "lmao", "thanks", "thank you",
        "got it", "cool", "true", "exactly"
    )

    fun normalize(raw: String): String = raw.trim().lowercase()
        .replace(Regex("^[\\s.!?,]+|[\\s.!?,]+$"), "")
        .replace(Regex("\\s+"), " ")

    fun isAcknowledgementOnly(raw: String): Boolean = normalize(raw) in acknowledgementPhrases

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
