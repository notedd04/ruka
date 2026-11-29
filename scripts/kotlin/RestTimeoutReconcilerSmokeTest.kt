package com.example.data.network

fun main() {
    check(RestTimeoutReconciler.isTimeoutError("java.net.SocketTimeoutException", "Read timed out"))
    check(!RestTimeoutReconciler.isTimeoutError("UnknownHostException", "host not found"))

    val sentAt = 1_700_000_000_000L
    val matchedMessage = RestTimeoutReconciler.matchRecentMessage(
        messages = listOf(
            ReconcileMessageCandidate("m-human", isBot = false, content = "Hello server", timestampMs = sentAt + 1_000L),
            ReconcileMessageCandidate("m-old", isBot = true, content = "Hello server", timestampMs = sentAt - 30_000L),
            ReconcileMessageCandidate("m-bot", isBot = true, content = "Hello   server", timestampMs = sentAt - 1_000L)
        ),
        expectedContent = "Hello server",
        expectedEmbedTitle = "",
        sentAfterMs = sentAt
    )
    check(matchedMessage?.id == "m-bot")

    val matchedChannel = RestTimeoutReconciler.matchCreatedChannel(
        channels = listOf(
            ReconcileChannelCandidate("c-voice", "dev-ops", type = 2, parentId = "cat-1"),
            ReconcileChannelCandidate("c-text", "dev-ops", type = 0, parentId = "cat-1")
        ),
        expectedName = "Dev Ops",
        expectedType = 0,
        expectedParentId = "cat-1"
    )
    check(matchedChannel?.id == "c-text")

    val matchedRole = RestTimeoutReconciler.matchCreatedRole(
        roles = listOf(ReconcileRoleCandidate("r-1", "VIP", 0xFFD700)),
        expectedName = "vip",
        expectedColor = 0xFFD700
    )
    check(matchedRole?.id == "r-1")

    val matchedHook = RestTimeoutReconciler.matchCreatedWebhook(
        webhooks = listOf(ReconcileWebhookCandidate("w-1", "Ruka Hook", "c-text", "https://discord.com/api/webhooks/w-1/t")),
        expectedName = "Ruka Hook",
        expectedChannelId = "c-text"
    )
    check(matchedHook?.id == "w-1")

    println("REST timeout reconciler runtime assertions passed")
}
