package com.example.data.network

/**
 * Provider finish reasons differ slightly, but these values all mean the model stopped
 * because its configured output budget was exhausted rather than finishing naturally.
 */
object AgentGenerationPolicy {
    fun hitOutputLimit(finishReason: String): Boolean = when (finishReason.trim().lowercase()) {
        "length", "max_tokens", "max_output_tokens", "max_tokens_exceeded" -> true
        else -> false
    }

    fun looksLikeIncompleteAgentDocument(raw: String): Boolean {
        val value = raw.trimStart()
        return value.startsWith("{") || value.startsWith("```json", ignoreCase = true)
    }
}
