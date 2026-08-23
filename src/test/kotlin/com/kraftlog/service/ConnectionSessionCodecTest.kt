package com.kraftlog.service

import com.kraftlog.config.ConnectionSessionProperties
import com.kraftlog.service.model.ConnectionSession
import org.junit.jupiter.api.Test
import java.nio.charset.StandardCharsets
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.Base64
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse

class ConnectionSessionCodecTest {
    private val clock = Clock.fixed(Instant.parse("2026-08-23T12:00:00Z"), ZoneOffset.UTC)
    private val properties = ConnectionSessionProperties(
        secret = "01234567890123456789012345678901",
        ttlSeconds = 900,
        hostedCallbackBaseUrl = "https://parser.local"
    )

    @Test
    fun `encode then decode returns same session payload`() {
        val codec = ConnectionSessionCodec(properties, clock)
        val session = ConnectionSession(
            baseUrl = "https://satzwerk.example",
            credentialMode = "pat",
            sealedCredential = "sealed-pat",
            issuedAt = Instant.parse("2026-08-23T12:00:00Z"),
            expiresAt = Instant.parse("2026-08-23T12:15:00Z")
        )

        val token = codec.encode(session)
        val decoded = codec.decode(token)

        assertEquals(session, decoded)
    }

    @Test
    fun `encode keeps credential payload opaque`() {
        val codec = ConnectionSessionCodec(properties, clock)
        val session = ConnectionSession(
            baseUrl = "https://satzwerk.example",
            credentialMode = "pat",
            sealedCredential = "pat-123-secret",
            issuedAt = Instant.parse("2026-08-23T12:00:00Z"),
            expiresAt = Instant.parse("2026-08-23T12:15:00Z")
        )

        val exposedContent = codec.encode(session)
            .split('.')
            .mapNotNull { segment ->
                runCatching {
                    String(Base64.getUrlDecoder().decode(segment), StandardCharsets.UTF_8)
                }.getOrNull()
            }
            .joinToString("\n")

        assertFalse(exposedContent.contains(session.sealedCredential))
        assertFalse(exposedContent.contains(session.baseUrl))
    }

    @Test
    fun `encode rejects session expiry beyond configured ttl`() {
        val codec = ConnectionSessionCodec(properties, clock)

        assertFailsWith<IllegalArgumentException> {
            codec.encode(
                ConnectionSession(
                    baseUrl = "https://satzwerk.example",
                    credentialMode = "pat",
                    sealedCredential = "sealed-pat",
                    issuedAt = Instant.parse("2026-08-23T12:00:00Z"),
                    expiresAt = Instant.parse("2026-08-23T12:15:01Z")
                )
            )
        }
    }

    @Test
    fun `encode rejects session lifetime longer than configured ttl from issued at`() {
        val codec = ConnectionSessionCodec(properties, clock)

        assertFailsWith<IllegalArgumentException> {
            codec.encode(
                ConnectionSession(
                    baseUrl = "https://satzwerk.example",
                    credentialMode = "pat",
                    sealedCredential = "sealed-pat",
                    issuedAt = Instant.parse("2026-08-23T11:50:00Z"),
                    expiresAt = Instant.parse("2026-08-23T12:05:01Z")
                )
            )
        }
    }

    @Test
    fun `decode rejects expired token`() {
        val codec = ConnectionSessionCodec(properties, clock)
        val expired = codec.encode(
            ConnectionSession(
                baseUrl = "https://satzwerk.example",
                credentialMode = "pat",
                sealedCredential = "sealed-pat",
                issuedAt = Instant.parse("2026-08-23T11:00:00Z"),
                expiresAt = Instant.parse("2026-08-23T11:15:00Z")
            )
        )

        assertFailsWith<IllegalArgumentException> {
            codec.decode(expired)
        }
    }

    @Test
    fun `decode rejects tampered token`() {
        val codec = ConnectionSessionCodec(properties, clock)
        val token = codec.encode(
            ConnectionSession(
                baseUrl = "https://satzwerk.example",
                credentialMode = "partner-grant",
                sealedCredential = "partner-grant-credential",
                issuedAt = Instant.parse("2026-08-23T12:00:00Z"),
                expiresAt = Instant.parse("2026-08-23T12:15:00Z")
            )
        )

        assertFailsWith<IllegalArgumentException> {
            codec.decode(token + "tamper")
        }
    }
}
