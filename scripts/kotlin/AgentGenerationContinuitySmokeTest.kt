package com.example.data.network

fun main() {
    check(AgentGenerationPolicy.hitOutputLimit("length"))
    check(AgentGenerationPolicy.hitOutputLimit("MAX_TOKENS"))
    check(AgentGenerationPolicy.hitOutputLimit("max_output_tokens"))
    check(!AgentGenerationPolicy.hitOutputLimit("stop"))
    check(!AgentGenerationPolicy.hitOutputLimit("end_turn"))
    check(AgentGenerationPolicy.looksLikeIncompleteAgentDocument("{\"reply\":\"half"))
    check(AgentGenerationPolicy.looksLikeIncompleteAgentDocument("```json\n{\"reply\":\"half"))
    check(!AgentGenerationPolicy.looksLikeIncompleteAgentDocument("A normal plain-language response"))

    val partial = """{"reply":"hello\nworld\"!"""
    check(AgentStreamingPreview.extractReply(partial) == "hello\nworld\"!")
    check(AgentStreamingPreview.extractReply("{\"actions\":[]}").isEmpty())
    println("Agent generation continuity runtime assertions passed")
}
