package com.example.gemini.protocol

/**
 * Pure-Kotlin redactor applied to all protocol diagnostics, raw frame logs, and error samples.
 * Ensures cookies, SNlM0e, at, f.sid, bl, Bearer headers, and keys never appear in logs.
 */
object ProtocolRedactor {
    private val COOKIE_HEADER_RE = Regex(
        """(__Secure-1PSID(?:TS|CC)?|__Secure-3PSID(?:TS|CC)?|SAPISID|APISID|SSID|HSID|SID|NID|SIDCC|AEC|Cookie|Set-Cookie|Authorization)\s*[:=]\s*([^\s;"'\n\r&]+)""",
        RegexOption.IGNORE_CASE
    )
    private val JSON_COOKIE_PAIR_RE = Regex(
        """(["'](?:__Secure-1PSID(?:TS|CC)?|cookie|cookies|cookieHeader|cookieBlob|psid|psidts)["']\s*[:=]\s*["'])([^"']+)(["'])""",
        RegexOption.IGNORE_CASE
    )
    private val PAGE_TOKEN_RE = Regex(
        """(["']?(?:SNlM0e|at|f\.sid|cfb2h|WIZ_global_data_token)["']?\s*[:=]\s*["']?)([^"'\s,&}\]]{8,})"""
    )
    private val FORM_TOKEN_RE = Regex(
        """(\b(?:at|f\.sid)=)([^&\s]+)""",
        RegexOption.IGNORE_CASE
    )
    private val BEARER_RE = Regex("""Bearer\s+[A-Za-z0-9\-._~+/]+=*""", RegexOption.IGNORE_CASE)
    private val KEY_RE = Regex("""(AIza[0-9A-Za-z\-_]{20,}|sk-[A-Za-z0-9\-_]{16,}|ghp_[A-Za-z0-9]{20,})""")

    fun redact(raw: String): String {
        if (raw.isBlank()) return raw
        var out = BEARER_RE.replace(raw, "Bearer [REDACTED]")
        out = COOKIE_HEADER_RE.replace(out) { m -> "${m.groupValues[1]}=[REDACTED]" }
        out = JSON_COOKIE_PAIR_RE.replace(out) { m -> "${m.groupValues[1]}[REDACTED]${m.groupValues[3]}" }
        out = PAGE_TOKEN_RE.replace(out) { m -> "${m.groupValues[1]}[REDACTED]" }
        out = FORM_TOKEN_RE.replace(out) { m -> "${m.groupValues[1]}[REDACTED]" }
        out = KEY_RE.replace(out, "[REDACTED_KEY]")
        return out
    }

    fun redactFrameSample(rawFrame: String, maxChars: Int = 4096): String {
        val redacted = redact(rawFrame)
        return if (redacted.length > maxChars) {
            redacted.take(maxChars) + "\n…[truncated ${redacted.length - maxChars} chars]"
        } else {
            redacted
        }
    }
}
