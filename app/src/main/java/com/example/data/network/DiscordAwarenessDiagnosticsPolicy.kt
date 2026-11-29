package com.example.data.network

enum class ChannelCoverageStatus(val label: String) {
    OBSERVED("Observed"),
    STALE("Stale"),
    QUIET("No Events Yet"),
    UNREADABLE("Blocked / No Access"),
    OUT_OF_SCOPE("Not in Scope")
}

enum class MessageContentIntentStatus(val label: String) {
    VERIFIED_CONTENT("Message Content Active"),
    LIKELY_DISABLED("Message Content Likely Off"),
    GATEWAY_OFFLINE("Gateway Offline"),
    UNKNOWN("Awaiting Human Traffic")
}

data class AwarenessChannelInput(
    val id: String,
    val name: String,
    val type: Int,
    val parentId: String? = null
)

data class AwarenessEventInput(
    val channelId: String,
    val channelName: String,
    val eventType: String,
    val actorIsBot: Boolean,
    val content: String,
    val attachmentsCount: Int = 0,
    val embedsCount: Int = 0,
    val createdAt: Long
)

data class ChannelReadProbe(
    val channelId: String,
    val statusCode: Int,
    val success: Boolean,
    val readableMessageCount: Int = 0,
    val humanNonEmptyCount: Int = 0,
    val humanEmptyCount: Int = 0,
    val checkedAtMs: Long = 0L,
    val errorMessage: String = ""
)

data class ChannelCoverageItem(
    val channelId: String,
    val channelName: String,
    val channelType: Int,
    val status: ChannelCoverageStatus,
    val lastObservedAtMs: Long?,
    val eventCount: Int,
    val statusDetail: String
)

data class AwarenessCoverageReport(
    val items: List<ChannelCoverageItem>,
    val intentStatus: MessageContentIntentStatus,
    val intentSummary: String,
    val blindSpots: List<String>,
    val observedChannelCount: Int,
    val readableChannelCount: Int,
    val unreadableChannelCount: Int,
    val staleChannelCount: Int,
    val quietChannelCount: Int,
    val coveragePercent: Int
)

/**
 * Evaluates per-channel Gateway/REST awareness coverage, stale channels, access denials,
 * and Message Content Intent heuristics without relying on Android framework APIs.
 */
object DiscordAwarenessDiagnosticsPolicy {
    const val DEFAULT_STALE_THRESHOLD_MS: Long = 24L * 60L * 60L * 1000L

    fun extractIntMetadataField(metadataJson: String, field: String): Int {
        if (metadataJson.isBlank() || field.isBlank()) return 0
        val regex = Regex(""""${Regex.escape(field)}"\s*:\s*(-?\d+)""")
        return regex.find(metadataJson)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
    }

    fun evaluate(
        channels: List<AwarenessChannelInput>,
        events: List<AwarenessEventInput>,
        watchedChannelIds: Set<String> = emptySet(),
        channelProbes: Map<String, ChannelReadProbe> = emptyMap(),
        hasBotToken: Boolean = true,
        isGatewayOnline: Boolean = true,
        recentGatewayErrors: List<String> = emptyList(),
        nowMs: Long = System.currentTimeMillis(),
        staleThresholdMs: Long = DEFAULT_STALE_THRESHOLD_MS
    ): AwarenessCoverageReport {
        val observableChannels = channels
            .filter { it.type != 4 && it.type != 2 && it.type != 13 }
            .distinctBy { it.id }

        val eventsByChannel = events
            .filter { it.channelId.isNotBlank() }
            .groupBy { it.channelId }

        val items = mutableListOf<ChannelCoverageItem>()
        observableChannels.forEach { ch ->
            val chEvents = eventsByChannel[ch.id].orEmpty()
            val lastObserved = chEvents.maxOfOrNull { it.createdAt }
            val probe = channelProbes[ch.id]
            val outOfScope = watchedChannelIds.isNotEmpty() && !watchedChannelIds.contains(ch.id)

            val (status, detail) = when {
                probe != null && !probe.success && (probe.statusCode == 403 || probe.statusCode == 401) -> {
                    ChannelCoverageStatus.UNREADABLE to
                        "REST probe returned HTTP ${probe.statusCode} (Missing View Channel or Read Message History)."
                }
                probe != null && !probe.success && probe.statusCode != 0 -> {
                    ChannelCoverageStatus.UNREADABLE to
                        (probe.errorMessage.ifBlank { "Channel read failed (HTTP ${probe.statusCode})." })
                }
                outOfScope && lastObserved == null -> {
                    ChannelCoverageStatus.OUT_OF_SCOPE to
                        "Excluded by watched channel scope; bot auto-replies won't trigger here."
                }
                lastObserved != null && (nowMs - lastObserved) > staleThresholdMs -> {
                    val staleHours = ((nowMs - lastObserved) / 3_600_000L).coerceAtLeast(1L)
                    val scopeNote = if (outOfScope) " (outside watched scope)" else ""
                    ChannelCoverageStatus.STALE to
                        "Last event was ${staleHours}h ago$scopeNote; newer messages may not be cached."
                }
                lastObserved != null -> {
                    val probeNote = if (probe != null && probe.success) " Verified readable." else ""
                    val scopeNote = if (outOfScope) " Captured via passive Gateway (outside watched scope)." else ""
                    ChannelCoverageStatus.OBSERVED to
                        "${chEvents.size} event(s) captured.$probeNote$scopeNote"
                }
                probe != null && probe.success -> {
                    ChannelCoverageStatus.QUIET to
                        "Readable (${probe.readableMessageCount} recent msg via REST), 0 Gateway events stored yet."
                }
                else -> {
                    ChannelCoverageStatus.QUIET to
                        "No Gateway activity captured in this session yet."
                }
            }

            items.add(
                ChannelCoverageItem(
                    channelId = ch.id,
                    channelName = ch.name,
                    channelType = ch.type,
                    status = status,
                    lastObservedAtMs = lastObserved,
                    eventCount = chEvents.size,
                    statusDetail = detail
                )
            )
        }

        // Include any observed event channel IDs not returned by guild channels (e.g., deleted/hidden/threads)
        val knownIds = observableChannels.map { it.id }.toSet()
        eventsByChannel.forEach { (chId, chEvents) ->
            if (!knownIds.contains(chId)) {
                val lastObserved = chEvents.maxOfOrNull { it.createdAt }
                val chName = chEvents.firstNotNullOfOrNull { it.channelName.takeIf(String::isNotBlank) } ?: chId
                val isStale = lastObserved != null && (nowMs - lastObserved) > staleThresholdMs
                items.add(
                    ChannelCoverageItem(
                        channelId = chId,
                        channelName = chName,
                        channelType = 0,
                        status = if (isStale) ChannelCoverageStatus.STALE else ChannelCoverageStatus.OBSERVED,
                        lastObservedAtMs = lastObserved,
                        eventCount = chEvents.size,
                        statusDetail = "Observed from saved events (not in current channel list — may be archived thread or private)."
                    )
                )
            }
        }

        val sortedItems = items.sortedWith(
            compareBy<ChannelCoverageItem> {
                when (it.status) {
                    ChannelCoverageStatus.UNREADABLE -> 0
                    ChannelCoverageStatus.OBSERVED -> 1
                    ChannelCoverageStatus.STALE -> 2
                    ChannelCoverageStatus.QUIET -> 3
                    ChannelCoverageStatus.OUT_OF_SCOPE -> 4
                }
            }.thenByDescending { it.lastObservedAtMs ?: 0L }.thenBy { it.channelName.lowercase() }
        )

        val humanGatewayMessages = events.filter {
            !it.actorIsBot && (it.eventType == "MESSAGE_CREATE" || it.eventType == "MESSAGE_UPDATE")
        }
        val emptyHumanGatewayCount = humanGatewayMessages.count {
            it.content.isBlank() && it.attachmentsCount == 0 && it.embedsCount == 0
        }
        val nonEmptyHumanGatewayCount = humanGatewayMessages.count { it.content.isNotBlank() }

        val probeHumanEmpty = channelProbes.values.sumOf { it.humanEmptyCount }
        val probeHumanNonEmpty = channelProbes.values.sumOf { it.humanNonEmptyCount }

        val disallowedIntentError = recentGatewayErrors.any { err ->
            val lower = err.lowercase()
            "4014" in lower || "disallowed intent" in lower
        }

        val intentStatus: MessageContentIntentStatus
        val intentSummary: String
        when {
            disallowedIntentError -> {
                intentStatus = MessageContentIntentStatus.LIKELY_DISABLED
                intentSummary = "Gateway closed with 4014 (Disallowed Intents). Enable Message Content & Server Members Intents in Discord Developer Portal."
            }
            (emptyHumanGatewayCount > 0 && nonEmptyHumanGatewayCount == 0) ||
                (probeHumanEmpty > 0 && probeHumanNonEmpty == 0) -> {
                intentStatus = MessageContentIntentStatus.LIKELY_DISABLED
                val sampleCount = maxOf(emptyHumanGatewayCount, probeHumanEmpty)
                intentSummary = "Observed $sampleCount human message(s) with empty text content. Enable Message Content Intent in Discord Developer Portal (Bot tab) and reconnect."
            }
            !isGatewayOnline && hasBotToken -> {
                intentStatus = MessageContentIntentStatus.GATEWAY_OFFLINE
                intentSummary = if (nonEmptyHumanGatewayCount > 0 || probeHumanNonEmpty > 0) {
                    "Message text was previously readable, but the live Gateway WebSocket is offline — new events are not streaming."
                } else {
                    "Live Gateway WebSocket is offline. Start the bot in Bot Fleet to stream real-time events across channels."
                }
            }
            nonEmptyHumanGatewayCount > 0 || probeHumanNonEmpty > 0 -> {
                intentStatus = MessageContentIntentStatus.VERIFIED_CONTENT
                intentSummary = "Human message text is actively readable ($nonEmptyHumanGatewayCount Gateway / $probeHumanNonEmpty REST samples verified)."
            }
            else -> {
                intentStatus = MessageContentIntentStatus.UNKNOWN
                intentSummary = if (!hasBotToken) {
                    "No verified bot token assigned; Ruka cannot inspect live Discord channels yet."
                } else {
                    "No human message text observed yet. Send a test message or tap Run Live Check to verify Message Content Intent."
                }
            }
        }

        val unreadable = sortedItems.filter { it.status == ChannelCoverageStatus.UNREADABLE }
        val stale = sortedItems.filter { it.status == ChannelCoverageStatus.STALE }
        val quiet = sortedItems.filter { it.status == ChannelCoverageStatus.QUIET }
        val observed = sortedItems.filter { it.status == ChannelCoverageStatus.OBSERVED }
        val inScopeTotal = sortedItems.count { it.status != ChannelCoverageStatus.OUT_OF_SCOPE }.coerceAtLeast(1)
        val coveredCount = observed.size + stale.size
        val coveragePct = if (sortedItems.isEmpty()) 0 else ((coveredCount * 100) / inScopeTotal).coerceIn(0, 100)

        val blindSpots = buildList {
            if (!hasBotToken) {
                add("No bot token bound — live REST reads and Gateway events are unavailable.")
            } else if (!isGatewayOnline) {
                add("Bot Gateway is offline — events occurring right now are not recorded until reconnected or queried via REST.")
            }
            if (intentStatus == MessageContentIntentStatus.LIKELY_DISABLED) {
                add("Message Content Intent appears disabled: human message bodies are arriving empty.")
            }
            if (unreadable.isNotEmpty()) {
                add("Blocked in ${unreadable.size} channel(s): ${unreadable.take(4).joinToString { "#${it.channelName}" }} (bot lacks View Channel / Read History).")
            }
            if (stale.isNotEmpty()) {
                add("${stale.size} channel(s) have stale activity (>24h since last observed event): ${stale.take(4).joinToString { "#${it.channelName}" }}.")
            }
            if (quiet.isNotEmpty()) {
                add("${quiet.size} readable channel(s) have zero captured Gateway events yet (e.g. ${quiet.take(3).joinToString { "#${it.channelName}" }}).")
            }
            if (watchedChannelIds.isNotEmpty()) {
                val outCount = sortedItems.count { it.status == ChannelCoverageStatus.OUT_OF_SCOPE }
                if (outCount > 0) {
                    add("$outCount channel(s) are outside the bot's watchedChannelIds filter.")
                }
            }
        }

        return AwarenessCoverageReport(
            items = sortedItems,
            intentStatus = intentStatus,
            intentSummary = intentSummary,
            blindSpots = blindSpots,
            observedChannelCount = coveredCount,
            readableChannelCount = sortedItems.size - unreadable.size,
            unreadableChannelCount = unreadable.size,
            staleChannelCount = stale.size,
            quietChannelCount = quiet.size,
            coveragePercent = coveragePct
        )
    }

    fun formatRelativeTime(timestampMs: Long?, nowMs: Long = System.currentTimeMillis()): String {
        if (timestampMs == null || timestampMs <= 0L) return "Never"
        val diff = (nowMs - timestampMs).coerceAtLeast(0L)
        return when {
            diff < 60_000L -> "just now"
            diff < 3_600_000L -> "${diff / 60_000L}m ago"
            diff < 86_400_000L -> "${diff / 3_600_000L}h ago"
            else -> "${diff / 86_400_000L}d ago"
        }
    }

    fun formatForPrompt(report: AwarenessCoverageReport, nowMs: Long = System.currentTimeMillis()): String {
        return buildString {
            append("[Awareness Coverage & Blind Spots]:\n")
            append("  • Coverage: ${report.observedChannelCount} channel(s) observed out of ${report.items.size} (${report.coveragePercent}%), ${report.unreadableChannelCount} blocked/unreadable, ${report.staleChannelCount} stale.\n")
            append("  • Intent/Gateway Health (${report.intentStatus.label}): ${report.intentSummary}\n")
            val activeLines = report.items
                .filter { it.lastObservedAtMs != null || it.status == ChannelCoverageStatus.UNREADABLE }
                .take(10)
            if (activeLines.isNotEmpty()) {
                append("  • Per-channel status:\n")
                activeLines.forEach { item ->
                    val ago = formatRelativeTime(item.lastObservedAtMs, nowMs)
                    append("    - #${item.channelName}: ${item.status.label} (last=$ago, events=${item.eventCount})")
                    if (item.status == ChannelCoverageStatus.UNREADABLE) append(" -> ${item.statusDetail}")
                    append("\n")
                }
            }
            if (report.blindSpots.isNotEmpty()) {
                append("  • Blind spots to be honest about:\n")
                report.blindSpots.take(5).forEach { spot ->
                    append("    - $spot\n")
                }
            }
        }
    }
}
