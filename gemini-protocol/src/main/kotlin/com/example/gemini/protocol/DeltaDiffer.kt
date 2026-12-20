package com.example.gemini.protocol

/**
 * Computes monotonic deltas from cumulative frames returned by Gemini StreamGenerate.
 * Never splices mismatched offsets when Gemini revises or strips placeholder tokens mid-stream;
 * callers can rely on [currentText] / [currentThought] as the authoritative clean snapshot.
 */
class DeltaDiffer {
    private var lastFullText: String = ""
    private var lastFullThought: String = ""

    fun pushText(cumulativeText: String): String {
        if (cumulativeText.isEmpty()) return ""
        val previous = lastFullText
        val delta = computeSuffixDelta(previous, cumulativeText)
        lastFullText = cumulativeText
        return delta
    }

    fun pushThought(cumulativeThought: String): String {
        if (cumulativeThought.isEmpty()) return ""
        val previous = lastFullThought
        val delta = computeSuffixDelta(previous, cumulativeThought)
        lastFullThought = cumulativeThought
        return delta
    }

    fun currentText(): String = lastFullText
    fun currentThought(): String = lastFullThought

    private fun computeSuffixDelta(previous: String, current: String): String {
        if (previous.isEmpty()) return current
        if (current == previous) return ""
        if (current.startsWith(previous)) {
            return current.substring(previous.length)
        }
        // When Gemini edits/removes an earlier token (such as a placeholder URL), never splice
        // from an arbitrary index — return empty delta and let callers read the updated fullText.
        return ""
    }
}
