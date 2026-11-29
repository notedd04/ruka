package com.example.data.network

/** Provider-independent rules for keeping speech-only models out of text chat. */
object ChatModelCompatibilityPolicy {
    private val audioOnlyMarkers = listOf(
        "whisper-", "distil-whisper", "canopylabs/orpheus", "orpheus-v",
        "tts-", "text-to-speech", "speech-to-text", "transcribe-", "audio-preview",
        "gpt-audio", "gpt-4o-audio", "gpt-4o-realtime", "realtime-preview",
        "native-audio", "gemini-live", "flash-live"
    )

    fun isTextChatModel(modelId: String): Boolean {
        val model = modelId.trim().lowercase()
        return model.isNotBlank() && audioOnlyMarkers.none(model::contains)
    }

    fun explainFailure(errorMessage: String?, providerLabel: String): String {
        val detail = errorMessage.orEmpty().lowercase()
        val provider = providerLabel.ifBlank { "my AI provider" }
        return when {
            "free-models-per-day" in detail || "rate limit" in detail || "429" in detail ->
                "Oop, $provider hit a request limit, so I couldn't finish that reply. Try another configured provider/model or give the quota a little time to reset. I haven't run any action for this turn. 🖤"
            "does not support chat completions" in detail || "requires terms acceptance" in detail || "whisper-" in detail || "orpheus" in detail ->
                "Tiny model mismatch, my bad — that selection is for audio/voice or needs its provider terms enabled, not normal chat. Choose a text-chat model in Browse Models and I'll be back. 🖤"
            "timeout" in detail || "timed out" in detail || "connection" in detail ->
                "The connection to $provider dropped mid-thought. I haven't run any action for that message. Try me again in a moment. 🖤"
            else ->
                "I couldn't get a usable answer from $provider this turn, so I haven't run anything. Check its key/model or try another configured provider route. The technical detail is in Activity Logs. 🖤"
        }
    }
}
