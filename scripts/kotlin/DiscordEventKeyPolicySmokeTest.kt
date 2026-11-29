package com.example.data.network

fun main() {
    val messageCreateA = DiscordEventKeyPolicy.create(
        botId = 9L, eventType = "MESSAGE_CREATE", messageId = "m-1", sequenceNumber = 10, observedAt = 100L
    )
    val messageCreateReplay = DiscordEventKeyPolicy.create(
        botId = 9L, eventType = "MESSAGE_CREATE", messageId = "m-1", sequenceNumber = 200, observedAt = 500L
    )
    check(messageCreateA == messageCreateReplay)

    val editA = DiscordEventKeyPolicy.create(
        botId = 9L, eventType = "MESSAGE_UPDATE", messageId = "m-1", content = "first edit",
        editedTimestamp = "2026-11-29T10:00:00Z", observedAt = 100L
    )
    val editReplay = DiscordEventKeyPolicy.create(
        botId = 9L, eventType = "MESSAGE_UPDATE", messageId = "m-1", content = "first edit",
        editedTimestamp = "2026-11-29T10:00:00Z", sequenceNumber = 44, observedAt = 900L
    )
    val editB = DiscordEventKeyPolicy.create(
        botId = 9L, eventType = "MESSAGE_UPDATE", messageId = "m-1", content = "second edit",
        editedTimestamp = "2026-11-29T10:02:00Z", observedAt = 200L
    )
    check(editA == editReplay)
    check(editA != editB)

    val reactionByA = DiscordEventKeyPolicy.create(
        botId = 9L, eventType = "MESSAGE_REACTION_ADD", messageId = "m-1", actorId = "user-a",
        emojiKey = "e1:🖤", observedAt = 100L
    )
    val reactionReplay = DiscordEventKeyPolicy.create(
        botId = 9L, eventType = "MESSAGE_REACTION_ADD", messageId = "m-1", actorId = "user-a",
        emojiKey = "e1:🖤", sequenceNumber = 90, observedAt = 700L
    )
    val reactionByB = DiscordEventKeyPolicy.create(
        botId = 9L, eventType = "MESSAGE_REACTION_ADD", messageId = "m-1", actorId = "user-b",
        emojiKey = "e1:🖤", observedAt = 100L
    )
    check(reactionByA == reactionReplay)
    check(reactionByA != reactionByB)

    val threadUpdateA = DiscordEventKeyPolicy.create(
        botId = 9L, eventType = "THREAD_UPDATE", targetId = "thread-1", metadata = "archived=false", observedAt = 100L
    )
    val threadUpdateB = DiscordEventKeyPolicy.create(
        botId = 9L, eventType = "THREAD_UPDATE", targetId = "thread-1", metadata = "archived=true", observedAt = 200L
    )
    check(threadUpdateA != threadUpdateB)

    println("Discord event key policy runtime assertions passed")
}
