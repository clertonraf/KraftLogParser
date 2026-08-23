package com.kraftlog.service

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.kraftlog.config.ConnectionSessionProperties
import com.kraftlog.service.model.PartnerGrantState
import org.springframework.stereotype.Component
import java.nio.charset.StandardCharsets
import java.security.GeneralSecurityException
import java.security.MessageDigest
import java.security.SecureRandom
import java.time.Clock
import java.time.Instant
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

@Component
class PartnerGrantStateCodec(
    private val properties: ConnectionSessionProperties,
    private val clock: Clock = Clock.systemUTC()
) {
    private val objectMapper = jacksonObjectMapper().findAndRegisterModules()
    private val encoder = Base64.getUrlEncoder().withoutPadding()
    private val decoder = Base64.getUrlDecoder()
    private val secretKey = SecretKeySpec(
        MessageDigest.getInstance("SHA-256").digest(properties.secret.toByteArray(StandardCharsets.UTF_8)),
        "AES"
    )
    private val secureRandom = SecureRandom()

    fun issue(baseUrl: String, clientId: String, grantedScopes: List<String>): IssuedPartnerGrantState {
        val issuedAt = Instant.now(clock)
        val state = PartnerGrantState(
            baseUrl = baseUrl,
            clientId = clientId,
            grantedScopes = grantedScopes,
            issuedAt = issuedAt,
            expiresAt = issuedAt.plusSeconds(properties.ttlSeconds)
        )

        return IssuedPartnerGrantState(
            token = encode(state),
            state = state
        )
    }

    fun encode(state: PartnerGrantState): String {
        validateWindow(state)
        val payload = objectMapper.writeValueAsBytes(state)
        val iv = ByteArray(GCM_IV_BYTES).also(secureRandom::nextBytes)
        val ciphertext = encrypt(payload, iv)
        return "${TOKEN_VERSION}.${encoder.encodeToString(iv)}.${encoder.encodeToString(ciphertext)}"
    }

    fun decode(token: String): PartnerGrantState {
        val parts = token.split('.', limit = 3)
        require(parts.size == 3 && parts[0] == TOKEN_VERSION) { "Invalid partner grant state" }

        val payload = try {
            decrypt(
                decodeSegment(parts[1]),
                decodeSegment(parts[2])
            )
        } catch (_: GeneralSecurityException) {
            throw IllegalArgumentException("Invalid partner grant state")
        }

        val state = try {
            objectMapper.readValue(payload, PartnerGrantState::class.java)
        } catch (_: Exception) {
            throw IllegalArgumentException("Invalid partner grant state")
        }

        validateWindow(state)
        require(state.expiresAt.isAfter(Instant.now(clock))) { "Partner grant state expired" }
        return state
    }

    private fun validateWindow(state: PartnerGrantState) {
        require(state.expiresAt.isAfter(state.issuedAt)) { "Partner grant state expiry must be after issuance" }

        val maxExpiresAt = state.issuedAt.plusSeconds(properties.ttlSeconds)
        require(!state.expiresAt.isAfter(maxExpiresAt)) { "Partner grant state expiry exceeds configured TTL" }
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
            throw IllegalArgumentException("Invalid partner grant state")
        }

    companion object {
        private const val TOKEN_VERSION = "v1"
        private const val GCM_IV_BYTES = 12
        private const val GCM_TAG_BITS = 128
    }

    data class IssuedPartnerGrantState(
        val token: String,
        val state: PartnerGrantState
    )
}
