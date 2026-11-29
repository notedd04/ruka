package com.example.data.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DiscordAwarenessDiagnosticsPolicyTest {

    @Test
    fun `evaluate classifies observed stale quiet unreadable and out of scope channels`() {
        val now = 10_000_000_000L
        val channels = listOf(
            AwarenessChannelInput(id = "ch-cat", name = "Info", type = 4),
            AwarenessChannelInput(id = "ch-voice", name = "Lounge", type = 2),
            AwarenessChannelInput(id = "ch-obs", name = "general", type = 0),
            AwarenessChannelInput(id = "ch-stale", name = "announcements", type = 0),
            AwarenessChannelInput(id = "ch-quiet", name = "ideas", type = 0),
            AwarenessChannelInput(id = "ch-blocked", name = "mod-logs", type = 0),
            AwarenessChannelInput(id = "ch-other", name = "off-topic", type = 0)
        )
        val events = listOf(
            AwarenessEventInput(
                channelId = "ch-obs",
                channelName = "general",
                eventType = "MESSAGE_CREATE",
                actorIsBot = false,
                content = "hey everyone",
                createdAt = now - 60_000L
            ),
            AwarenessEventInput(
                channelId = "ch-stale",
                channelName = "announcements",
                eventType = "MESSAGE_CREATE",
                actorIsBot = true,
                content = "patch notes",
                createdAt = now - (30L * 3_600_000L)
            )
        )
        val probes = mapOf(
            "ch-obs" to ChannelReadProbe(channelId = "ch-obs", statusCode = 200, success = true, readableMessageCount = 5, humanNonEmptyCount = 2),
            "ch-blocked" to ChannelReadProbe(channelId = "ch-blocked", statusCode = 403, success = false, errorMessage = "Missing Access")
        )

        val report = DiscordAwarenessDiagnosticsPolicy.evaluate(
            channels = channels,
            events = events,
            watchedChannelIds = setOf("ch-obs", "ch-stale", "ch-quiet", "ch-blocked"),
            channelProbes = probes,
            hasBotToken = true,
            isGatewayOnline = true,
            nowMs = now
        )

        val statusByChannel = report.items.associate { it.channelId to it.status }
        assertEquals(5, report.items.size)
        assertEquals(ChannelCoverageStatus.OBSERVED, statusByChannel["ch-obs"])
        assertEquals(ChannelCoverageStatus.STALE, statusByChannel["ch-stale"])
        assertEquals(ChannelCoverageStatus.QUIET, statusByChannel["ch-quiet"])
        assertEquals(ChannelCoverageStatus.UNREADABLE, statusByChannel["ch-blocked"])
        assertEquals(ChannelCoverageStatus.OUT_OF_SCOPE, statusByChannel["ch-other"])
        assertEquals(MessageContentIntentStatus.VERIFIED_CONTENT, report.intentStatus)
        assertEquals(1, report.unreadableChannelCount)
        assertEquals(1, report.staleChannelCount)
        assertEquals(1, report.quietChannelCount)
        assertEquals(50, report.coveragePercent)
        assertTrue(report.blindSpots.any { it.contains("#mod-logs") })
    }

    @Test
    fun `detects likely disabled message content intent from empty human messages or 4014`() {
        val now = 2_000_000L
        val channels = listOf(AwarenessChannelInput(id = "c1", name = "general", type = 0))
        val emptyHumanEvents = listOf(
            AwarenessEventInput(
                channelId = "c1",
                channelName = "general",
                eventType = "MESSAGE_CREATE",
                actorIsBot = false,
                content = "",
                attachmentsCount = 0,
                embedsCount = 0,
                createdAt = now - 1_000L
            )
        )

        val emptyReport = DiscordAwarenessDiagnosticsPolicy.evaluate(
            channels = channels,
            events = emptyHumanEvents,
            isGatewayOnline = true,
            nowMs = now
        )
        assertEquals(MessageContentIntentStatus.LIKELY_DISABLED, emptyReport.intentStatus)
        assertTrue(emptyReport.blindSpots.any { it.contains("Message Content Intent") })

        val close4014Report = DiscordAwarenessDiagnosticsPolicy.evaluate(
            channels = channels,
            events = emptyList(),
            isGatewayOnline = false,
            recentGatewayErrors = listOf("Gateway closed 4014: Disallowed intent(s)"),
            nowMs = now
        )
        assertEquals(MessageContentIntentStatus.LIKELY_DISABLED, close4014Report.intentStatus)
        assertTrue(close4014Report.intentSummary.contains("4014"))
    }

    @Test
    fun `reports gateway offline when token exists and traffic is not empty`() {
        val now = 5_000_000L
        val report = DiscordAwarenessDiagnosticsPolicy.evaluate(
            channels = listOf(AwarenessChannelInput(id = "c1", name = "general", type = 0)),
            events = listOf(
                AwarenessEventInput("c1", "general", "MESSAGE_CREATE", actorIsBot = false, content = "hi", createdAt = now - 5_000L)
            ),
            hasBotToken = true,
            isGatewayOnline = false,
            nowMs = now
        )
        assertEquals(MessageContentIntentStatus.GATEWAY_OFFLINE, report.intentStatus)
        assertTrue(report.blindSpots.any { it.contains("offline", ignoreCase = true) })
        val promptBlock = DiscordAwarenessDiagnosticsPolicy.formatForPrompt(report, now)
        assertTrue(promptBlock.contains("[Awareness Coverage & Blind Spots]"))
        assertTrue(promptBlock.contains("#general"))
    }

    @Test
    fun `extracts integer fields from metadata json and formats relative time`() {
        val json = """{"attachments": 2, "embeds":1}"""
        assertEquals(2, DiscordAwarenessDiagnosticsPolicy.extractIntMetadataField(json, "attachments"))
        assertEquals(1, DiscordAwarenessDiagnosticsPolicy.extractIntMetadataField(json, "embeds"))
        assertEquals(0, DiscordAwarenessDiagnosticsPolicy.extractIntMetadataField(json, "missing"))

        val now = 10_000_000L
        assertEquals("Never", DiscordAwarenessDiagnosticsPolicy.formatRelativeTime(null, now))
        assertEquals("just now", DiscordAwarenessDiagnosticsPolicy.formatRelativeTime(now - 10_000L, now))
        assertEquals("5m ago", DiscordAwarenessDiagnosticsPolicy.formatRelativeTime(now - 300_000L, now))
        assertEquals("2h ago", DiscordAwarenessDiagnosticsPolicy.formatRelativeTime(now - 7_200_000L, now))
    }
}
