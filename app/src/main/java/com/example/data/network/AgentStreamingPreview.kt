package com.example.data.network

/**
 * Extracts only the user-facing `reply` value from Ruka's streamed response.
 * Supports both JSON-wrapped agent output and direct conversational plain text so
 * in-app streaming works smoothly in every mode without exposing raw JSON syntax.
 */
object AgentStreamingPreview {
    private val replyKey = Regex("\\\"reply\\\"\\s*:\\s*\\\"")
    private val thinkBlockRegex = Regex("<think>(.*?)</think>", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))

    fun extractReply(raw: String): String {
        if (raw.isBlank()) return ""
        val match = replyKey.find(raw)
        if (match != null) {
            val start = match.range.last + 1
            val out = StringBuilder()
            var index = start
            while (index < raw.length) {
                val current = raw[index]
                if (current == '"') break
                if (current != '\\') {
                    out.append(current)
                    index++
                    continue
                }
                index++
                if (index >= raw.length) break
                when (val escaped = raw[index]) {
                    '"' -> out.append('"')
                    '\\' -> out.append('\\')
                    '/' -> out.append('/')
                    'b' -> out.append('\b')
                    'f' -> out.append('\u000C')
                    'n' -> out.append('\n')
                    'r' -> out.append('\r')
                    't' -> out.append('\t')
                    'u' -> {
                        if (index + 4 < raw.length) {
                            val hex = raw.substring(index + 1, index + 5)
                            val code = hex.toIntOrNull(16)
                            if (code != null) {
                                out.append(code.toChar())
                                index += 4
                            }
                        }
                    }
                    else -> out.append(escaped)
                }
                index++
            }
            return out.toString()
        }

        val cleaned = thinkBlockRegex.replace(raw, "")
            .replace("<think>", "")
            .replace("</think>", "")
        val trimmed = cleaned.trimStart()
        if (trimmed.isEmpty() || trimmed.startsWith("{") || trimmed.startsWith("```json", ignoreCase = true) || trimmed.startsWith("```")) {
            return ""
        }
        return trimmed
    }
}
