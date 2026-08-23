package com.kraftlog.service

import com.kraftlog.config.ConnectionSessionProperties
import org.junit.jupiter.api.Test
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class ConnectionServiceTest {
    private val clock = Clock.fixed(Instant.parse("2026-08-23T12:00:00Z"), ZoneOffset.UTC)
    private val properties = ConnectionSessionProperties(
        secret = "01234567890123456789012345678901",
        ttlSeconds = 900
    )
    private val codec = ConnectionSessionCodec(properties, clock)
    private val partnerGrantStateCodec = PartnerGrantStateCodec(properties, clock)
    private val service = ConnectionService(codec, partnerGrantStateCodec)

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
    fun `connectWithPat rejects blank pat`() {
        assertFailsWith<IllegalArgumentException> {
            service.connectWithPat("https://satzwerk.example", "   ")
        }
    }

    @Test
    fun `startPartnerGrant returns provider grant submission contract with state bound to request context`() {
        val result = service.startPartnerGrant(
            baseUrl = "https://satzwerk.example",
            clientId = " importer-cli ",
            grantedScopes = listOf("workouts:read", " profile:read ")
        )
        val decodedState = partnerGrantStateCodec.decode(result.state)

        assertEquals("https://satzwerk.example/api/partner-grants", result.grantSubmission.url)
        assertEquals("POST", result.grantSubmission.method)
        assertEquals("importer-cli", result.grantSubmission.clientId)
        assertEquals(listOf("workouts:read", "profile:read"), result.grantSubmission.grantedScopes)
        assertTrue(result.state.isNotBlank())
        assertEquals("https://satzwerk.example", decodedState.baseUrl)
        assertEquals("importer-cli", decodedState.clientId)
        assertEquals(listOf("workouts:read", "profile:read"), decodedState.grantedScopes)

        val restartedService = ConnectionService(
            ConnectionSessionCodec(properties, clock),
            PartnerGrantStateCodec(properties, clock)
        )
        val finish = restartedService.finishPartnerGrant(result.state, "access-token-123")
        val session = codec.decode(finish.connectionSession)

        assertEquals("partner-grant", session.credentialMode)
        assertEquals("https://satzwerk.example", session.baseUrl)
        assertEquals("access-token-123", session.sealedCredential)
    }

    @Test
    fun `startPartnerGrant rejects blank client id`() {
        assertFailsWith<IllegalArgumentException> {
            service.startPartnerGrant(
                baseUrl = "https://satzwerk.example",
                clientId = "   ",
                grantedScopes = listOf("workouts:read")
            )
        }
    }

    @Test
    fun `startPartnerGrant rejects empty granted scopes`() {
        assertFailsWith<IllegalArgumentException> {
            service.startPartnerGrant(
                baseUrl = "https://satzwerk.example",
                clientId = "importer-cli",
                grantedScopes = emptyList()
            )
        }
    }

    @Test
    fun `finishPartnerGrant returns partner-grant session from provider access token`() {
        val start = service.startPartnerGrant(
            baseUrl = "https://satzwerk.example",
            clientId = "importer-cli",
            grantedScopes = listOf("workouts:read")
        )
        val result = service.finishPartnerGrant(
            state = start.state,
            accessToken = "access-token-123"
        )
        val session = codec.decode(result.connectionSession)

        assertEquals("partner-grant", session.credentialMode)
        assertEquals("https://satzwerk.example", session.baseUrl)
        assertEquals("access-token-123", session.sealedCredential)
    }

    @Test
    fun `finishPartnerGrant rejects blank state`() {
        assertFailsWith<IllegalArgumentException> {
            service.finishPartnerGrant("   ", "access-token-123")
        }
    }

    @Test
    fun `finishPartnerGrant rejects blank access token`() {
        val start = service.startPartnerGrant(
            baseUrl = "https://satzwerk.example",
            clientId = "importer-cli",
            grantedScopes = listOf("workouts:read")
        )

        assertFailsWith<IllegalArgumentException> {
            service.finishPartnerGrant(
                state = start.state,
                accessToken = "   "
            )
        }
    }

    @Test
    fun `finishPartnerGrant rejects expired stateless state`() {
        val mutableClock = MutableClock(Instant.parse("2026-08-23T12:00:00Z"))
        val expiringProperties = properties.copy(ttlSeconds = 5)
        val expiringCodec = ConnectionSessionCodec(expiringProperties, mutableClock)
        val expiringPartnerGrantStateCodec = PartnerGrantStateCodec(expiringProperties, mutableClock)
        val expiringService = ConnectionService(expiringCodec, expiringPartnerGrantStateCodec)
        val start = expiringService.startPartnerGrant(
            baseUrl = "https://satzwerk.example",
            clientId = "importer-cli",
            grantedScopes = listOf("workouts:read")
        )

        mutableClock.advanceBy(Duration.ofSeconds(6))

        assertFailsWith<IllegalArgumentException> {
            expiringService.finishPartnerGrant(start.state, "access-token-123")
        }
    }

    @Test
    fun `finishPartnerGrant rejects tampered state token`() {
        val start = service.startPartnerGrant(
            baseUrl = "https://satzwerk.example",
            clientId = "importer-cli",
            grantedScopes = listOf("workouts:read")
        )

        assertFailsWith<IllegalArgumentException> {
            service.finishPartnerGrant("${start.state}tampered", "access-token-123")
        }
    }

    @Test
    fun `verifyConnectionSession returns decoded session`() {
        val connection = service.connectWithPat("https://satzwerk.example", "pat-123")

        val session = service.verifyConnectionSession(connection.connectionSession)

        assertEquals("pat", session.credentialMode)
        assertEquals("https://satzwerk.example", session.baseUrl)
    }

    @Test
    fun `requireConnectionSession rejects missing token`() {
        val error = assertFailsWith<IllegalArgumentException> {
            service.requireConnectionSession("   ")
        }

        assertEquals("Missing connection session", error.message)
    }

    @Test
    fun `requireConnectionSession returns decoded session`() {
        val connection = service.connectWithPat("https://satzwerk.example", "pat-123")

        val session = service.requireConnectionSession("  ${connection.connectionSession}  ")

        assertEquals("pat", session.credentialMode)
        assertEquals("https://satzwerk.example", session.baseUrl)
    }

    @Test
    fun `confirmBaseUrl rejects non-origin components`() {
        listOf(
            "https://satzwerk.example/path",
            "https://satzwerk.example?query=1",
            "https://satzwerk.example#fragment",
            "https://user:s3cret@satzwerk.example"
        ).forEach { candidate ->
            assertFailsWith<IllegalArgumentException>(candidate) {
                service.confirmBaseUrl(candidate)
            }
        }
    }

    @Test
    fun `confirmBaseUrl rejects invalid port`() {
        assertFailsWith<IllegalArgumentException> {
            service.confirmBaseUrl("https://satzwerk.example:99999")
        }
    }

    private class MutableClock(initialInstant: Instant) : Clock() {
        private var currentInstant = initialInstant

        override fun getZone(): ZoneId = ZoneOffset.UTC

        override fun withZone(zone: ZoneId?): Clock {
            require(zone == ZoneOffset.UTC) { "MutableClock only supports UTC" }
            return this
        }

        override fun instant(): Instant = currentInstant

        fun advanceBy(duration: Duration) {
            currentInstant = currentInstant.plus(duration)
        }
    }
}
