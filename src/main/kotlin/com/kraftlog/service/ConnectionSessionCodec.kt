package com.kraftlog.service

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.kraftlog.config.ConnectionSessionProperties
import com.kraftlog.service.model.ConnectionSession
import org.springframework.stereotype.Component
import java.nio.charset.StandardCharsets
import java.time.Clock
import java.time.Instant
import java.util.Base64
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

@Component
class ConnectionSessionCodec(
    private val properties: ConnectionSessionProperties,
    private val clock: Clock = Clock.systemUTC()
) {
    private val objectMapper = jacksonObjectMapper().findAndRegisterModules()
    private val encoder = Base64.getUrlEncoder().withoutPadding()
    private val decoder = Base64.getUrlDecoder()

    fun encode(session: ConnectionSession): String {
        val payload = objectMapper.writeValueAsBytes(session)
        val signature = sign(payload)
        return "${encoder.encodeToString(payload)}.${encoder.encodeToString(signature)}"
    }

    fun decode(token: String): ConnectionSession {
        val parts = token.split('.', limit = 2)
        require(parts.size == 2) { "Invalid connection session" }

        val payload = decoder.decode(parts[0])
        val signature = decoder.decode(parts[1])
        require(signature.contentEquals(sign(payload))) { "Invalid connection session" }

        val session = objectMapper.readValue(payload, ConnectionSession::class.java)
        require(session.expiresAt.isAfter(Instant.now(clock))) { "Connection session expired" }
        return session
    }

    private fun sign(payload: ByteArray): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        val key = SecretKeySpec(properties.secret.toByteArray(StandardCharsets.UTF_8), "HmacSHA256")
        mac.init(key)
        return mac.doFinal(payload)
    }
}
