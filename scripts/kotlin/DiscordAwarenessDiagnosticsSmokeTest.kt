package com.example.data.network

fun main() {
    val now = 10_000_000_000L
    val channels = listOf(
        AwarenessChannelInput(id = "cat", name = "Info", type = 4),
        AwarenessChannelInput(id = "obs", name = "general", type = 0),
        AwarenessChannelInput(id = "stale", name = "news", type = 0),
        AwarenessChannelInput(id = "blocked", name = "mod-only", type = 0),
        AwarenessChannelInput(id = "quiet", name = "ideas", type = 0)
    )
    val events = listOf(
        AwarenessEventInput("obs", "general", "MESSAGE_CREATE", actorIsBot = false, content = "hi", createdAt = now - 30_000L),
        AwarenessEventInput("stale", "news", "MESSAGE_CREATE", actorIsBot = true, content = "old", createdAt = now - (48L * 3_600_000L))
    )
    val probes = mapOf(
        "blocked" to ChannelReadProbe(channelId = "blocked", statusCode = 403, success = false, errorMessage = "Forbidden")
    )
    val report = DiscordAwarenessDiagnosticsPolicy.evaluate(
        channels = channels,
        events = events,
        channelProbes = probes,
        hasBotToken = true,
        isGatewayOnline = true,
        nowMs = now
    )
    check(report.intentStatus == MessageContentIntentStatus.VERIFIED_CONTENT)
    check(report.unreadableChannelCount == 1)
    check(report.staleChannelCount == 1)
    check(report.quietChannelCount == 1)
    check(report.observedChannelCount == 2)
    check(DiscordAwarenessDiagnosticsPolicy.extractIntMetadataField("""{"attachments": 3}""", "attachments") == 3)

    val emptyHumanReport = DiscordAwarenessDiagnosticsPolicy.evaluate(
        channels = listOf(AwarenessChannelInput("obs", "general", 0)),
        events = listOf(AwarenessEventInput("obs", "general", "MESSAGE_CREATE", actorIsBot = false, content = "", createdAt = now - 5_000L)),
        isGatewayOnline = true,
        nowMs = now
    )
    check(emptyHumanReport.intentStatus == MessageContentIntentStatus.LIKELY_DISABLED)

    val close4014 = DiscordAwarenessDiagnosticsPolicy.evaluate(
        channels = listOf(AwarenessChannelInput("obs", "general", 0)),
        events = emptyList(),
        isGatewayOnline = false,
        recentGatewayErrors = listOf("Gateway 4014 Disallowed intents"),
        nowMs = now
    )
    check(close4014.intentStatus == MessageContentIntentStatus.LIKELY_DISABLED)
    check(DiscordAwarenessDiagnosticsPolicy.formatForPrompt(report, now).contains("[Awareness Coverage & Blind Spots]"))

    println("Discord awareness diagnostics runtime assertions passed")
}
