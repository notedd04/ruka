package com.example.data.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GatewaySessionPolicyTest {

    @Test
    fun `terminal close codes stop automatic retries`() {
        val terminalCodes = listOf(4004, 4010, 4011, 4012, 4013, 4014)

        terminalCodes.forEach { code ->
            assertTrue("Expected close code $code to stop retries", GatewaySessionPolicy.mustStopForCloseCode(code))
        }
        assertFalse(GatewaySessionPolicy.mustStopForCloseCode(4008))
        assertFalse(GatewaySessionPolicy.mustStopForCloseCode(4009))
    }

    @Test
    fun `invalid sequence and expired session require a fresh identify`() {
        assertTrue(GatewaySessionPolicy.mustDiscardSession(4007))
        assertTrue(GatewaySessionPolicy.mustDiscardSession(4009))
        assertFalse(GatewaySessionPolicy.mustDiscardSession(4008))
    }

    @Test
    fun `resume requires Discord approval and complete session state`() {
        assertTrue(GatewaySessionPolicy.canResume(true, "session-id", 12))
        assertFalse(GatewaySessionPolicy.canResume(false, "session-id", 12))
        assertFalse(GatewaySessionPolicy.canResume(true, null, 12))
        assertFalse(GatewaySessionPolicy.canResume(true, "session-id", null))
    }

    @Test
    fun `reconnect delay grows then caps at one minute`() {
        assertEquals(2_750L, GatewaySessionPolicy.reconnectDelayMs(1, 250L, null))
        assertEquals(3_500L, GatewaySessionPolicy.reconnectDelayMs(1, 1_000L, null))
        assertEquals(60_000L, GatewaySessionPolicy.reconnectDelayMs(10, 1_000L, null))
        assertEquals(60_000L, GatewaySessionPolicy.reconnectDelayMs(1, 250L, 4008))
    }
}
