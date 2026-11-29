package com.example.data.network

fun main() {
    check(!ChatModelCompatibilityPolicy.isTextChatModel("whisper-large-v3-turbo"))
    check(!ChatModelCompatibilityPolicy.isTextChatModel("canopylabs/orpheus-v1-english"))
    check(!ChatModelCompatibilityPolicy.isTextChatModel("tts-1"))
    check(!ChatModelCompatibilityPolicy.isTextChatModel("gemini-2.5-audio-preview"))
    check(!ChatModelCompatibilityPolicy.isTextChatModel("gpt-4o-realtime-preview"))
    check(!ChatModelCompatibilityPolicy.isTextChatModel("gemini-2.5-flash-native-audio-preview"))
    check(ChatModelCompatibilityPolicy.isTextChatModel("gpt-4.1-mini"))
    check(ChatModelCompatibilityPolicy.isTextChatModel("llama-3.3-70b-versatile"))
    check(ChatModelCompatibilityPolicy.isTextChatModel("gemini-2.5-flash"))
    check(ChatModelCompatibilityPolicy.isTextChatModel("qwen3-32b"))

    val rateLimit = ChatModelCompatibilityPolicy.explainFailure(
        "OpenRouter rate limit exceeded: free-models-per-day",
        "OpenRouter"
    )
    check("request limit" in rateLimit && "haven't run any action" in rateLimit)

    val audioModel = ChatModelCompatibilityPolicy.explainFailure(
        "The model whisper-large-v3-turbo does not support chat completions",
        "Groq"
    )
    check("text-chat model" in audioModel)

    val timeout = ChatModelCompatibilityPolicy.explainFailure("Read timed out", "Gemini")
    check("haven't run any action" in timeout)
    println("Chat model compatibility runtime assertions passed")
}
