package com.example.gemini.protocol

sealed interface BootstrapParseResult {
    data class Success(
        val tokens: BootstrapTokens,
        val discoveredModels: List<ModelInfo> = emptyList()
    ) : BootstrapParseResult

    data class Failure(
        val code: GeminiErrorCode,
        val message: String,
        val redactedSample: String = ""
    ) : BootstrapParseResult
}

/**
 * Parses GET https://gemini.google.com/app HTML to extract SNlM0e, bl (cfb2h), and f.sid (FdrFJe),
 * and classifies login redirects or consent/region interstitials cleanly.
 */
object BootstrapParser {
    private val SNLM0E_RE = Regex("""["']SNlM0e["']\s*:\s*["']([^"']+)["']""")
    private val BL_RE = Regex("""["']cfb2h["']\s*:\s*["']([^"']+)["']""")
    private val FSID_RE = Regex("""["']FdrFJe["']\s*:\s*["']([^"']+)["']""")
    private val MODEL_HEADER_HINT_RE = Regex(
        """(boq_assistant-bard-web-server_[a-zA-Z0-9._-]+)""",
        RegexOption.IGNORE_CASE
    )

    fun parse(
        html: String,
        finalUrl: String = GeminiProtocolConstants.ENDPOINT_APP,
        nowMillis: Long = System.currentTimeMillis()
    ): BootstrapParseResult {
        val trimmed = html.trim()
        val urlLower = finalUrl.lowercase()

        if (urlLower.contains("accounts.google.com") &&
            (urlLower.contains("servicelogin") || urlLower.contains("signin") || urlLower.contains("v3/signin"))
        ) {
            return BootstrapParseResult.Failure(
                code = GeminiErrorCode.AUTH_EXPIRED,
                message = "Session redirected to Google sign-in.",
                redactedSample = ProtocolRedactor.redactFrameSample(trimmed, 800)
            )
        }

        if (urlLower.contains("consent.google.com") ||
            trimmed.contains("Before you continue to Google", ignoreCase = true) ||
            trimmed.contains("Gemini isn't currently supported", ignoreCase = true) ||
            trimmed.contains("region is not supported", ignoreCase = true)
        ) {
            val cause = if (urlLower.contains("consent.google.com") || trimmed.contains("Before you continue", ignoreCase = true)) {
                "Google consent confirmation is required on this account."
            } else {
                "Gemini is unavailable for this account or region."
            }
            return BootstrapParseResult.Failure(
                code = GeminiErrorCode.CONSENT_OR_REGION,
                message = cause,
                redactedSample = ProtocolRedactor.redactFrameSample(trimmed, 800)
            )
        }

        val snlm0e = SNLM0E_RE.find(trimmed)?.groupValues?.getOrNull(1)?.trim().orEmpty()
        if (snlm0e.isBlank()) {
            val looksSignedOut = trimmed.contains("Sign in", ignoreCase = true) &&
                !trimmed.contains("WIZ_global_data", ignoreCase = true)
            return BootstrapParseResult.Failure(
                code = if (looksSignedOut || trimmed.contains("ServiceLogin")) GeminiErrorCode.AUTH_EXPIRED else GeminiErrorCode.PROTOCOL_CHANGED,
                message = if (looksSignedOut) {
                    "Session not signed in (SNlM0e token absent)."
                } else {
                    "Gemini bootstrap page did not contain SNlM0e token."
                },
                redactedSample = ProtocolRedactor.redactFrameSample(trimmed, 1000)
            )
        }

        val bl = BL_RE.find(trimmed)?.groupValues?.getOrNull(1)?.trim()
            ?: MODEL_HEADER_HINT_RE.find(trimmed)?.groupValues?.getOrNull(1)?.trim()
            ?: "boq_assistant-bard-web-server_20250410.04_p0"
        val fsid = FSID_RE.find(trimmed)?.groupValues?.getOrNull(1)?.trim().orEmpty()

        val tokens = BootstrapTokens(
            snlm0e = snlm0e,
            buildLabel = bl,
            sessionId = fsid,
            fetchedAtMillis = nowMillis
        )

        val discovered = discoverModelsInHtml(trimmed, nowMillis)
        return BootstrapParseResult.Success(tokens = tokens, discoveredModels = discovered)
    }

    private val DYNAMIC_MODEL_SLUG_RE = Regex(
        """\bgemini-(?:[2-9](?:\.[0-9]+)?-[a-z0-9-]+|deep-research)\b""",
        RegexOption.IGNORE_CASE
    )

    fun discoverModelsInHtml(html: String, nowMillis: Long): List<ModelInfo> {
        val discovered = LinkedHashMap<String, ModelInfo>()
        // Look for known Gemini UI labels inside WIZ payloads so newly unlocked models appear automatically
        val knownHints = listOf(
            "Gemini 4 Helium" to "gemini-4-helium",
            "Helium" to "gemini-4-helium",
            "Gemini 4 Hydrogen" to "gemini-4-hydrogen",
            "Gemini 4" to "gemini-4-hydrogen",
            "Gemini 3.0 Pro" to "gemini-3.0-pro",
            "Gemini 2.5 Pro" to "gemini-2.5-pro",
            "Gemini 2.5 Flash" to "gemini-2.5-flash",
            "Deep Research" to "gemini-deep-research"
        )
        knownHints.forEach { (label, id) ->
            if (html.contains(label, ignoreCase = true) && !discovered.containsKey(id)) {
                val display = when (id) {
                    "gemini-4-helium" -> "Gemini 4 Helium"
                    "gemini-4-hydrogen" -> "Gemini 4 Hydrogen"
                    else -> label
                }
                val isAlways = id == "gemini-4-helium" || id == "gemini-4-hydrogen" || id == "gemini-2.5-flash"
                discovered[id] = ModelInfo(
                    id = id,
                    displayName = display,
                    shortName = display.removePrefix("Gemini 4 ").removePrefix("Gemini ").ifBlank { display },
                    isAlwaysAvailable = isAlways,
                    isLimitedTier = !isAlways,
                    discoveredAtMillis = nowMillis
                )
            }
        }
        DYNAMIC_MODEL_SLUG_RE.findAll(html).forEach { match ->
            val slug = match.value.lowercase()
            if (!discovered.containsKey(slug)) {
                val pretty = slug.split('-').joinToString(" ") { part ->
                    part.replaceFirstChar { it.uppercaseChar() }
                }
                val isAlways = slug.contains("helium") || slug.contains("hydrogen") || slug.contains("flash")
                discovered[slug] = ModelInfo(
                    id = slug,
                    displayName = pretty,
                    shortName = pretty.removePrefix("Gemini 4 ").removePrefix("Gemini ").ifBlank { pretty },
                    isAlwaysAvailable = isAlways,
                    isLimitedTier = !isAlways,
                    discoveredAtMillis = nowMillis
                )
            }
        }
        return discovered.values.toList()
    }
}
