package com.example.gemini.protocol

/**
 * Computes monotonic deltas from cumulative frames returned by Gemini StreamGenerate.
 * Never regresses or replays duplicated prefixes when a frame repeats or trims trailing spaces.
 */
class DeltaDiffer {
    private var lastFullText: String = ""
    private var lastFullThought: String = ""

    fun pushText(cumulativeText: String): String {
        if (cumulativeText.isEmpty()) return ""
        val delta = computeSuffixDelta(lastFullText, cumulativeText)
        if (cumulativeText.length >= lastFullText.length) {
            lastFullText = cumulativeText
        }
        return delta
    }

    fun pushThought(cumulativeThought: String): String {
        if (cumulativeThought.isEmpty()) return ""
        val delta = computeSuffixDelta(lastFullThought, cumulativeThought)
        if (cumulativeThought.length >= lastFullThought.length) {
            lastFullThought = cumulativeThought
        }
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
        // Compute longest common prefix in case Gemini normalized a trailing markdown token
        val minLen = minOf(previous.length, current.length)
        var common = 0
        while (common < minLen && previous[common] == current[common]) {
            common++
        }
        return if (common == previous.length) {
            current.substring(common)
        } else if (current.length > previous.length && common >= previous.length - 4) {
            current.substring(common)
        } else if (current.length > previous.length) {
            current.substring(previous.length)
        } else {
            ""
        }
    }
}
