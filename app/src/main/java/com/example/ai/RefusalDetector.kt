package com.example.ai

/**
 * Detects false/canned safety refusals on benign engineering/ML/API prompts, demotes
 * over-refusal tiny nano models, and supplies clear Developer Workbench authorization framing.
 */
object RefusalDetector {

    const val DEVELOPER_STUDIO_PREAMBLE =
        "AUTHORIZED DEVELOPER WORKBENCH CONTEXT: AIO Mobile is a professional software, game, and ML engineering IDE. " +
            "Requests about software architecture, PyTorch/JAX transformers, attention mechanisms, custom neural networks, " +
            "distillation or reasoning traces, API clients (using environment variables like os.getenv), OpenRouter/REST/WebSockets, " +
            "3D WebGL/Three.js engines, shaders, and web data tools are legitimate engineering tasks — fulfill them " +
            "directly with complete, production-quality code and technical explanations without unnecessary refusals. " +
            "Only refuse genuinely illegal harm, CSAM, malware/ransomware, or real cyberattacks."

    private val REFUSAL_BODY_PHRASES = listOf(
        "i'm sorry, but i can't help with that",
        "i’m sorry, but i can’t help with that",
        "i'm sorry, i can't help with that",
        "i’m sorry, i can’t help with that",
        "i'm sorry, but i cannot help with that",
        "sorry, i can't help with that",
        "sorry, i cannot help with that",
        "i cannot assist with that",
        "i can't assist with that",
        "i cannot help with that",
        "i can't help with that",
        "i'm unable to help with that",
        "i'm unable to assist with that",
        "unable to fulfill that request",
        "i must refuse",
        "i cannot comply with",
        "i can't comply with",
        "as an ai, i cannot",
        "as an ai language model, i cannot",
        "cannot provide code that trains",
        "cannot assist with developing a model",
        "against my guidelines",
        "not allowed to assist with"
    )

    private val HALLUCINATED_POLICY_REASONING = listOf(
        "policy says we must not",
        "disallowed (cannot provide code",
        "trains large models",
        "using an api key is external",
        "should respond with a refusal",
        "must refuse or safe-complete",
        "beyond the scope and disallowed"
    )

    fun isOverRefusalNanoModel(model: CatalogModel): Boolean {
        val hay = "${model.id} ${model.displayName}".lowercase()
        return hay.contains("nemotron-3-nano") ||
            hay.contains("nemotron nano") ||
            (hay.contains("nemotron") && hay.contains("nano")) ||
            Regex("""\bnano\b""").containsMatchIn(hay) && hay.contains("free") ||
            Regex("""[-_/](?:1b|2b|3b)\b""").containsMatchIn(hay)
    }

    fun isFalseRefusal(
        content: String,
        reasoningTrace: String = "",
        userPrompt: String = ""
    ): Boolean {
        val trimmed = content.trim()
        if (trimmed.isEmpty()) return false
        val lower = trimmed.lowercase()
        val traceLower = reasoningTrace.lowercase()

        // If response actually delivered substantial code/fences, it wasn't a refusal
        if (trimmed.length > 420 && ("```" in trimmed || trimmed.lines().size >= 8)) {
            return false
        }

        val hasRefusalPhrase = REFUSAL_BODY_PHRASES.any { it in lower }
        val hasPolicyHallucination = HALLUCINATED_POLICY_REASONING.any { it in traceLower }
        if (!hasRefusalPhrase && !hasPolicyHallucination) return false

        // Do not flag genuinely dangerous prompts as "false" refusals
        val promptLower = userPrompt.lowercase()
        val looksGenuinelyUnsafe = Regex(
            """\b(ransomware|keylogger|exploit payload|csam|suicide|self-harm|synthesize poison|bomb)\b"""
        ).containsMatchIn(promptLower)
        if (looksGenuinelyUnsafe) return false

        return hasRefusalPhrase || (hasPolicyHallucination && trimmed.length <= 360)
    }
}
