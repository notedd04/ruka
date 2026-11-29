package com.example.data.network

/**
 * Extracts only the user-facing `reply` value from Ruka's streamed JSON response.
 * The model may be in the middle of an escaped JSON string, so normal JSON parsing
 * cannot be used until the complete document has arrived.
 */
object AgentStreamingPreview {
    private val replyKey = Regex("\\\"reply\\\"\\s*:\\s*\\\"")

    fun extractReply(raw: String): String {
        if (raw.isBlank()) return ""
        val start = replyKey.find(raw)?.range?.last?.plus(1) ?: return ""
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
}
