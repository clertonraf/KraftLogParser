package com.kraftlog.service

import com.kraftlog.config.ConnectionSessionProperties
import com.kraftlog.service.model.ConnectionSession
import org.springframework.stereotype.Service
import java.net.URI
import java.net.URISyntaxException
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.time.Clock
import java.time.Instant
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

@Service
class ConnectionService(
    private val codec: ConnectionSessionCodec,
    private val properties: ConnectionSessionProperties,
    private val clock: Clock = Clock.systemUTC()
) {
    private val pendingStates = ConcurrentHashMap<String, PendingGrant>()

    fun confirmBaseUrl(baseUrl: String): ConfirmBaseUrlResult =
        ConfirmBaseUrlResult(normalizedBaseUrl = normalizeBaseUrl(baseUrl))

    fun connectWithPat(baseUrl: String, pat: String): ConnectResult {
        require(pat.isNotBlank()) { "PAT is required" }
        return issueSession(normalizeBaseUrl(baseUrl), "pat", pat.trim())
    }

    fun startPartnerGrant(baseUrl: String, returnTo: String?): PartnerGrantStartResult {
        val normalizedBaseUrl = normalizeBaseUrl(baseUrl)
        val state = UUID.randomUUID().toString()
        pendingStates[state] = PendingGrant(normalizedBaseUrl, returnTo?.trim()?.takeIf { it.isNotEmpty() })

        val callback = "${properties.hostedCallbackBaseUrl.trimEnd('/')}/api/connection/partner-grant/callback"
        val authorizationUrl =
            "${normalizedBaseUrl}/partner-grant/authorize?state=${urlEncode(state)}&redirect_uri=${urlEncode(callback)}"

        return PartnerGrantStartResult(
            authorizationUrl = authorizationUrl,
            state = state
        )
    }

    fun finishPartnerGrant(state: String, code: String): ConnectResult {
        require(state.isNotBlank()) { "Partner grant state is required" }
        require(code.isNotBlank()) { "Grant code is required" }

        val pending = pendingStates.remove(state.trim())
            ?: throw IllegalArgumentException("Invalid partner grant state")

        return issueSession(pending.baseUrl, "partner-grant", code.trim())
    }

    fun verifyConnectionSession(token: String): ConnectionSession = codec.decode(token)

    private fun issueSession(baseUrl: String, credentialMode: String, sealedCredential: String): ConnectResult {
        val issued = codec.issue(
            baseUrl = baseUrl,
            credentialMode = credentialMode,
            sealedCredential = sealedCredential
        )

        return ConnectResult(
            connectionSession = issued.token,
            baseUrl = issued.session.baseUrl,
            credentialMode = issued.session.credentialMode,
            issuedAt = issued.session.issuedAt,
            expiresAt = issued.session.expiresAt
        )
    }

    private fun normalizeBaseUrl(baseUrl: String): String {
        val uri = try {
            URI(baseUrl.trim())
        } catch (_: URISyntaxException) {
            throw IllegalArgumentException("Base URL must be a valid URI")
        }

        val scheme = uri.scheme?.lowercase()
        require(scheme == "http" || scheme == "https") { "Base URL must use http or https" }

        val host = uri.host?.lowercase()
        require(!host.isNullOrBlank()) { "Base URL must include a host" }

        val portSuffix = if (uri.port == -1) "" else ":${uri.port}"
        return "$scheme://$host$portSuffix"
    }

    private fun urlEncode(value: String): String = URLEncoder.encode(value, StandardCharsets.UTF_8)

    data class ConfirmBaseUrlResult(val normalizedBaseUrl: String)

    data class PartnerGrantStartResult(
        val authorizationUrl: String,
        val state: String
    )

    data class ConnectResult(
        val connectionSession: String,
        val baseUrl: String,
        val credentialMode: String,
        val issuedAt: Instant,
        val expiresAt: Instant
    )

    private data class PendingGrant(
        val baseUrl: String,
        val returnTo: String?
    )
}
