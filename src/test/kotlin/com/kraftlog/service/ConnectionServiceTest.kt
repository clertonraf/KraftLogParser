package com.kraftlog.service

import com.kraftlog.config.ConnectionSessionProperties
import org.junit.jupiter.api.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class ConnectionServiceTest {
    private val clock = Clock.fixed(Instant.parse("2026-08-23T12:00:00Z"), ZoneOffset.UTC)
    private val properties = ConnectionSessionProperties(
        secret = "01234567890123456789012345678901",
        ttlSeconds = 900,
        hostedCallbackBaseUrl = "https://parser.local"
    )
    private val codec = ConnectionSessionCodec(properties, clock)
    private val service = ConnectionService(codec, properties, clock)

    @Test
    fun `confirmBaseUrl normalizes https url`() {
        val result = service.confirmBaseUrl("https://satzwerk.example/")

        assertEquals("https://satzwerk.example", result.normalizedBaseUrl)
    }

    @Test
    fun `confirmBaseUrl rejects non-http scheme`() {
        assertFailsWith<IllegalArgumentException> {
            service.confirmBaseUrl("ftp://satzwerk.example")
        }
    }

    @Test
    fun `connectWithPat returns token with pat mode`() {
        val result = service.connectWithPat("https://satzwerk.example", "pat-123")
        val session = codec.decode(result.connectionSession)

        assertEquals("pat", session.credentialMode)
        assertEquals("https://satzwerk.example", session.baseUrl)
        assertTrue(result.expiresAt.isAfter(result.issuedAt))
    }

    @Test
    fun `startPartnerGrant returns callback-bound redirect`() {
        val result = service.startPartnerGrant("https://satzwerk.example", "https://client.example/return")

        assertTrue(result.authorizationUrl.contains("state="))
        assertTrue(result.authorizationUrl.contains("redirect_uri="))
        assertTrue(result.state.isNotBlank())
    }

    @Test
    fun `finishPartnerGrant returns partner-grant session`() {
        val start = service.startPartnerGrant("https://satzwerk.example", "https://client.example/return")
        val result = service.finishPartnerGrant(start.state, "grant-code-123")
        val session = codec.decode(result.connectionSession)

        assertEquals("partner-grant", session.credentialMode)
        assertEquals("https://satzwerk.example", session.baseUrl)
    }

    @Test
    fun `verifyConnectionSession returns decoded session`() {
        val connection = service.connectWithPat("https://satzwerk.example", "pat-123")

        val session = service.verifyConnectionSession(connection.connectionSession)

        assertEquals("pat", session.credentialMode)
        assertEquals("https://satzwerk.example", session.baseUrl)
    }
}
