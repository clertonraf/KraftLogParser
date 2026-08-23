package com.kraftlog.service

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.kraftlog.config.ConnectionSessionProperties
import com.kraftlog.service.model.ConnectionSession
import org.springframework.stereotype.Component
import java.nio.charset.StandardCharsets
import java.time.Clock
import java.time.Instant
import java.util.Base64
import java.security.GeneralSecurityException
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

@Component
class ConnectionSessionCodec(
    private val properties: ConnectionSessionProperties,
    private val clock: Clock = Clock.systemUTC()
) {
    private val objectMapper = jacksonObjectMapper().findAndRegisterModules()
    private val encoder = Base64.getUrlEncoder().withoutPadding()
    private val decoder = Base64.getUrlDecoder()
    private val secretKey = SecretKeySpec(MessageDigest.getInstance("SHA-256").digest(properties.secret.toByteArray(StandardCharsets.UTF_8)), "AES")
    private val secureRandom = SecureRandom()

    fun issue(baseUrl: String, credentialMode: String, sealedCredential: String): IssuedConnectionSession {
        val issuedAt = Instant.now(clock)
        val session = ConnectionSession(
            baseUrl = baseUrl,
            credentialMode = credentialMode,
            sealedCredential = sealedCredential,
            issuedAt = issuedAt,
            expiresAt = issuedAt.plusSeconds(properties.ttlSeconds)
        )

        return IssuedConnectionSession(
            token = encode(session),
            session = session
        )
    }

    fun encode(session: ConnectionSession): String {
        validateSessionWindow(session)
        val payload = objectMapper.writeValueAsBytes(session)
        val iv = ByteArray(GCM_IV_BYTES).also(secureRandom::nextBytes)
        val ciphertext = encrypt(payload, iv)
        return "${TOKEN_VERSION}.${encoder.encodeToString(iv)}.${encoder.encodeToString(ciphertext)}"
    }

    fun decode(token: String): ConnectionSession {
        val parts = token.split('.', limit = 3)
        require(parts.size == 3 && parts[0] == TOKEN_VERSION) { "Invalid connection session" }

        val payload = try {
            decrypt(
                decodeSegment(parts[1]),
                decodeSegment(parts[2])
            )
        } catch (_: GeneralSecurityException) {
            throw IllegalArgumentException("Invalid connection session")
        }

        val session = try {
            objectMapper.readValue(payload, ConnectionSession::class.java)
        } catch (_: Exception) {
            throw IllegalArgumentException("Invalid connection session")
        }

        validateSessionWindow(session)
        require(session.expiresAt.isAfter(Instant.now(clock))) { "Connection session expired" }
        return session
    }

    private fun validateSessionWindow(session: ConnectionSession) {
        require(session.expiresAt.isAfter(session.issuedAt)) { "Connection session expiry must be after issuance" }

        val maxExpiresAt = session.issuedAt.plusSeconds(properties.ttlSeconds)
        require(!session.expiresAt.isAfter(maxExpiresAt)) { "Connection session expiry exceeds configured TTL" }
    }

    private fun encrypt(payload: ByteArray, iv: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_BITS, iv))
        return cipher.doFinal(payload)
    }

    private fun decrypt(iv: ByteArray, ciphertext: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_BITS, iv))
        return cipher.doFinal(ciphertext)
    }

    private fun decodeSegment(segment: String): ByteArray =
        try {
            decoder.decode(segment)
        } catch (_: IllegalArgumentException) {
            throw IllegalArgumentException("Invalid connection session")
        }

    companion object {
        private const val TOKEN_VERSION = "v1"
        private const val GCM_IV_BYTES = 12
        private const val GCM_TAG_BITS = 128
    }

    data class IssuedConnectionSession(
        val token: String,
        val session: ConnectionSession
    )
}
