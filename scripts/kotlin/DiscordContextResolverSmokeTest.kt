package com.example.data.network

import java.util.Calendar

fun main() {
    val channels = listOf(
        DiscordChannelCandidate("100001", "ruka-prototyping"),
        DiscordChannelCandidate("100002", "📌 • INFO & WELCOME"),
        DiscordChannelCandidate("100003", "general-chat"),
        DiscordChannelCandidate("100004", "general"),
        DiscordChannelCandidate("100005", "ruka-prototyping")
    )
    check(DiscordContextResolver.namedChannelIds("what happened in ruka prototyping?", channels) == listOf("100001", "100005"))
    check(DiscordContextResolver.namedChannelIds("show me info and welcome", channels) == listOf("100002"))
    check(DiscordContextResolver.namedChannelIds("what happened in general?", channels) == listOf("100004"))
    check(DiscordContextResolver.explicitChannelIds("check <#100009> please") == listOf("100009"))

    val activity = listOf(
        DiscordActivityReference("chan-general", "AnotherUser"),
        DiscordActivityReference("chan-ruka", "Gregg"),
        DiscordActivityReference("chan-help", "Echo")
    )
    check(DiscordContextResolver.isServerWideQuestion("what happened on the server", activity))
    check(DiscordContextResolver.isServerWideQuestion("what did Gregg say?", activity))
    check(!DiscordContextResolver.isServerWideQuestion("hey Ruka", activity))
    check(
        DiscordContextResolver.prioritizedActivityChannelIds("what did Gregg say?", activity, listOf("chan-watched")) ==
            listOf("chan-ruka", "chan-general", "chan-help")
    )

    check(DiscordContextResolver.shouldSearchHistory("what did Gregg say about anime?"))
    check(DiscordContextResolver.historySearchTerms("what did Gregg say about anime?") == listOf("gregg", "anime"))
    check(!DiscordContextResolver.shouldSearchHistory("hey Ruka, good morning"))
    check(DiscordContextResolver.shouldSearchHistory("what happened in the last 24 hours?"))

    val now = 1_800_000_000_000L
    val last24 = DiscordContextResolver.requestedActivityTimeWindow("recap the last 24 hours", now)
    check(last24 != null && last24.fromMs == now - 86_400_000L && last24.untilMs == now)
    val lastHour = DiscordContextResolver.requestedActivityTimeWindow("what happened in the past hour", now)
    check(lastHour != null && lastHour.fromMs == now - 3_600_000L && lastHour.untilMs == now)
    val lastWeek = DiscordContextResolver.requestedActivityTimeWindow("summarize last week", now)
    check(lastWeek != null && lastWeek.fromMs == now - 604_800_000L && lastWeek.untilMs == now)

    val yesterday = DiscordContextResolver.requestedActivityTimeWindow("what happened yesterday", now)
    val localCalendar = Calendar.getInstance().apply { timeInMillis = now }
    val expectedMidnight = (localCalendar.clone() as Calendar).apply {
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis
    check(yesterday != null && yesterday.untilMs == expectedMidnight && yesterday.fromMs < yesterday.untilMs)

    val today = DiscordContextResolver.requestedActivityTimeWindow("recap today", now)
    check(today != null && today.untilMs == now && today.fromMs == expectedMidnight)

    val lastNight = DiscordContextResolver.requestedActivityTimeWindow("what happened last night", now)
    check(lastNight != null && lastNight.untilMs <= now && lastNight.fromMs < lastNight.untilMs)
    println("Discord context resolver runtime assertions passed")
}
