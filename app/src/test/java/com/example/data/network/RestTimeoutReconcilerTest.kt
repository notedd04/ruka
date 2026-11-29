package com.example.data.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RestTimeoutReconcilerTest {

    @Test
    fun `detects timeout exceptions by class name or message`() {
        assertTrue(RestTimeoutReconciler.isTimeoutError("java.net.SocketTimeoutException", "Read timed out"))
        assertTrue(RestTimeoutReconciler.isTimeoutError("InterruptedIOException", "timeout"))
        assertTrue(RestTimeoutReconciler.isTimeoutError("IOException", "Connect timed out"))
        assertFalse(RestTimeoutReconciler.isTimeoutError("UnknownHostException", "Unable to resolve host"))
    }

    @Test
    fun `matches recent bot message with whitespace normalization and clock skew tolerance`() {
        val sentAt = 1_700_000_000_000L
        val messages = listOf(
            ReconcileMessageCandidate(
                id = "msg-old",
                isBot = true,
                content = "Welcome   to the server!",
                timestampMs = sentAt - 60_000L
            ),
            ReconcileMessageCandidate(
                id = "msg-human",
                isBot = false,
                content = "Welcome to the server!",
                timestampMs = sentAt + 1_000L
            ),
            ReconcileMessageCandidate(
                id = "msg-match",
                isBot = true,
                content = "Welcome  to  the server!",
                timestampMs = sentAt - 2_000L // within default 10s skew window
            )
        )

        val matched = RestTimeoutReconciler.matchRecentMessage(
            messages = messages,
            expectedContent = "Welcome to the server!",
            expectedEmbedTitle = "",
            sentAfterMs = sentAt
        )
        assertNotNull(matched)
        assertEquals("msg-match", matched?.id)
    }

    @Test
    fun `matches embed title when plain content is blank`() {
        val sentAt = 1_700_000_000_000L
        val messages = listOf(
            ReconcileMessageCandidate(
                id = "msg-embed",
                isBot = true,
                content = "",
                embedTitles = listOf("Server Rules"),
                timestampMs = sentAt + 500L
            )
        )
        val matched = RestTimeoutReconciler.matchRecentMessage(
            messages = messages,
            expectedContent = "",
            expectedEmbedTitle = "server rules",
            sentAfterMs = sentAt
        )
        assertEquals("msg-embed", matched?.id)
        assertNull(
            RestTimeoutReconciler.matchRecentMessage(
                messages = messages,
                expectedContent = "",
                expectedEmbedTitle = "Different Title",
                sentAfterMs = sentAt
            )
        )
    }

    @Test
    fun `matches created channel role and webhook across Discord formatting`() {
        val channel = RestTimeoutReconciler.matchCreatedChannel(
            channels = listOf(
                ReconcileChannelCandidate(id = "101", name = "bug-reports", type = 0, parentId = "cat-1"),
                ReconcileChannelCandidate(id = "102", name = "bug-reports", type = 2, parentId = "cat-1")
            ),
            expectedName = "Bug Reports",
            expectedType = 0,
            expectedParentId = "cat-1"
        )
        assertEquals("101", channel?.id)

        val role = RestTimeoutReconciler.matchCreatedRole(
            roles = listOf(
                ReconcileRoleCandidate(id = "201", name = "Events Crew", color = 0x5865F2)
            ),
            expectedName = "events crew",
            expectedColor = 0x5865F2
        )
        assertEquals("201", role?.id)

        val webhook = RestTimeoutReconciler.matchCreatedWebhook(
            webhooks = listOf(
                ReconcileWebhookCandidate(id = "301", name = "Ruka Feed", channelId = "101", url = "https://discord.com/api/webhooks/301/tok")
            ),
            expectedName = "Ruka Feed",
            expectedChannelId = "101"
        )
        assertEquals("301", webhook?.id)
    }
}
