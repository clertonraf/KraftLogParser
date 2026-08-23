package com.kraftlog.service

import com.kraftlog.config.ConnectionSessionProperties
import org.junit.jupiter.api.Test
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.net.URI
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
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
    private val partnerGrantStateCodec = PartnerGrantStateCodec(properties, clock)
    private val service = ConnectionService(codec, partnerGrantStateCodec, properties)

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
    fun `startPartnerGrant returns callback-bound redirect with stateless state token`() {
        val result = service.startPartnerGrant(
            baseUrl = "https://satzwerk.example",
            returnTo = "https://importer.example/connection/complete?source=cli"
        )
        val authorizationUri = URI(result.authorizationUrl)
        val query = parseQuery(authorizationUri.rawQuery)

        assertEquals("https", authorizationUri.scheme)
        assertEquals("satzwerk.example", authorizationUri.host)
        assertEquals("/partner-grant/authorize", authorizationUri.path)
        assertEquals(result.state, query["state"])
        assertEquals(
            "https://parser.local/api/connection/partner-grant/callback",
            query["redirect_uri"]
        )
        assertTrue(result.state.isNotBlank())

        val restartedService = ConnectionService(
            ConnectionSessionCodec(properties, clock),
            PartnerGrantStateCodec(properties, clock),
            properties
        )
        val finish = restartedService.finishPartnerGrant(result.state, "partner-grant-credential-123")
        val session = codec.decode(finish.connectionSession)

        assertEquals("https://importer.example/connection/complete?source=cli", finish.returnTo)
        assertEquals("partner-grant", session.credentialMode)
        assertEquals("https://satzwerk.example", session.baseUrl)
        assertEquals("partner-grant-credential-123", session.sealedCredential)
    }

    @Test
    fun `startPartnerGrant rejects unsafe returnTo`() {
        assertFailsWith<IllegalArgumentException> {
            service.startPartnerGrant(
                baseUrl = "https://satzwerk.example",
                returnTo = "/relative"
            )
        }
    }

    @Test
    fun `finishPartnerGrant returns partner-grant session from reusable credential material`() {
        val start = service.startPartnerGrant(
            baseUrl = "https://satzwerk.example",
            returnTo = "https://importer.example/connection/complete"
        )
        val result = service.finishPartnerGrant(
            state = start.state,
            partnerGrantCredential = "partner-grant-credential-123"
        )
        val session = codec.decode(result.connectionSession)

        assertEquals("https://importer.example/connection/complete", result.returnTo)
        assertEquals("partner-grant", session.credentialMode)
        assertEquals("https://satzwerk.example", session.baseUrl)
        assertEquals("partner-grant-credential-123", session.sealedCredential)
    }

    @Test
    fun `finishPartnerGrant rejects blank state`() {
        assertFailsWith<IllegalArgumentException> {
            service.finishPartnerGrant("   ", "partner-grant-credential-123")
        }
    }

    @Test
    fun `finishPartnerGrant rejects blank partner grant credential`() {
        val start = service.startPartnerGrant(
            baseUrl = "https://satzwerk.example",
            returnTo = "https://importer.example/connection/complete"
        )

        assertFailsWith<IllegalArgumentException> {
            service.finishPartnerGrant(
                state = start.state,
                partnerGrantCredential = "   "
            )
        }
    }

    @Test
    fun `finishPartnerGrant rejects expired stateless state`() {
        val mutableClock = MutableClock(Instant.parse("2026-08-23T12:00:00Z"))
        val expiringProperties = properties.copy(ttlSeconds = 5)
        val expiringCodec = ConnectionSessionCodec(expiringProperties, mutableClock)
        val expiringPartnerGrantStateCodec = PartnerGrantStateCodec(expiringProperties, mutableClock)
        val expiringService = ConnectionService(expiringCodec, expiringPartnerGrantStateCodec, expiringProperties)
        val start = expiringService.startPartnerGrant(
            baseUrl = "https://satzwerk.example",
            returnTo = "https://importer.example/connection/complete"
        )

        mutableClock.advanceBy(Duration.ofSeconds(6))

        assertFailsWith<IllegalArgumentException> {
            expiringService.finishPartnerGrant(start.state, "partner-grant-credential-123")
        }
    }

    @Test
    fun `finishPartnerGrant rejects tampered state token`() {
        val start = service.startPartnerGrant(
            baseUrl = "https://satzwerk.example",
            returnTo = "https://importer.example/connection/complete"
        )

        assertFailsWith<IllegalArgumentException> {
            service.finishPartnerGrant("${start.state}tampered", "partner-grant-credential-123")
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

    private fun parseQuery(rawQuery: String?): Map<String, String> {
        if (rawQuery.isNullOrBlank()) {
            return emptyMap()
        }

        return rawQuery.split("&")
            .associate { parameter ->
                val parts = parameter.split("=", limit = 2)
                val name = URLDecoder.decode(parts[0], StandardCharsets.UTF_8)
                val value = parts.getOrNull(1)?.let { URLDecoder.decode(it, StandardCharsets.UTF_8) }
                name to value.orEmpty()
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
