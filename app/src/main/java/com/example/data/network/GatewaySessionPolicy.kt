package com.example.data.network

/** Pure Gateway decisions kept separate so the protocol edge cases can be unit-tested. */
internal object GatewaySessionPolicy {

    fun mustStopForCloseCode(closeCode: Int?): Boolean = when (closeCode) {
        4004, // Authentication failed
        4010, // Invalid shard
        4011, // Sharding required
        4012, // Invalid API version
        4013, // Invalid intents
        4014  // Disallowed intents
        -> true
        else -> false
    }

    fun mustDiscardSession(closeCode: Int?): Boolean = closeCode == 4007 || closeCode == 4009

    fun canResume(
        resumable: Boolean,
        sessionId: String?,
        sequenceNumber: Int?
    ): Boolean = resumable && !sessionId.isNullOrBlank() && sequenceNumber != null

    fun reconnectDelayMs(attempt: Int, jitterMs: Long, closeCode: Int?): Long {
        val safeAttempt = attempt.coerceIn(1, 10)
        val exponent = safeAttempt - 1
        val exponentialDelay = (2_500L * (1L shl exponent)).coerceAtMost(60_000L)
        val jitteredDelay = (exponentialDelay + jitterMs.coerceIn(250L, 1_000L))
            .coerceAtMost(60_000L)

        // Gateway 4008 indicates the per-connection send rate was exceeded. Wait out
        // one documented 60-second Gateway rate-limit window before retrying.
        return if (closeCode == 4008) maxOf(jitteredDelay, 60_000L) else jitteredDelay
    }
}
