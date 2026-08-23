package com.kraftlog.service

import com.kraftlog.service.model.ConnectionSession
import org.springframework.stereotype.Service
import java.net.URI
import java.net.URISyntaxException
import java.time.Instant

@Service
class ConnectionService(
    private val codec: ConnectionSessionCodec,
    private val partnerGrantStateCodec: PartnerGrantStateCodec
) {
    companion object {
        const val CONNECTION_SESSION_HEADER = "X-Connection-Session"
    }

    fun confirmBaseUrl(baseUrl: String): ConfirmBaseUrlResult =
        ConfirmBaseUrlResult(normalizedBaseUrl = normalizeBaseUrl(baseUrl))

    fun connectWithPat(baseUrl: String, pat: String): ConnectResult {
        require(pat.isNotBlank()) { "PAT is required" }
        return issueSession(normalizeBaseUrl(baseUrl), "pat", pat.trim())
    }

    fun startPartnerGrant(baseUrl: String, clientId: String, grantedScopes: List<String?>): PartnerGrantStartResult {
        val normalizedBaseUrl = normalizeBaseUrl(baseUrl)
        val normalizedClientId = normalizeClientId(clientId)
        val normalizedGrantedScopes = normalizeGrantedScopes(grantedScopes)
        val state = partnerGrantStateCodec.issue(
            normalizedBaseUrl,
            normalizedClientId,
            normalizedGrantedScopes
        ).token

        return PartnerGrantStartResult(
            state = state,
            grantSubmission = PartnerGrantSubmission(
                url = "$normalizedBaseUrl/api/partner-grants",
                method = "POST",
                clientId = normalizedClientId,
                grantedScopes = normalizedGrantedScopes
            )
        )
    }

    fun finishPartnerGrant(state: String, accessToken: String): ConnectResult {
        require(state.isNotBlank()) { "Partner grant state is required" }
        require(accessToken.isNotBlank()) { "Access token is required" }

        val pending = partnerGrantStateCodec.decode(state.trim())
        return issueSession(
            baseUrl = pending.baseUrl,
            credentialMode = "partner-grant",
            sealedCredential = accessToken.trim()
        )
    }

    fun requireConnectionSession(token: String?): ConnectionSession {
        require(!token.isNullOrBlank()) { "Missing connection session" }
        return verifyConnectionSession(token.trim())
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
        require(baseUrl.isNotBlank()) { "Base URL is required" }
        val uri = try {
            URI(baseUrl.trim())
        } catch (_: URISyntaxException) {
            throw IllegalArgumentException("Base URL must be a valid URI")
        }

        val scheme = uri.scheme?.lowercase()
        require(scheme == "http" || scheme == "https") { "Base URL must use http or https" }
        require(uri.rawUserInfo == null) { "Base URL must not include user info" }
        require(uri.rawQuery == null) { "Base URL must not include a query" }
        require(uri.rawFragment == null) { "Base URL must not include a fragment" }
        require(uri.rawPath.isNullOrEmpty() || uri.rawPath == "/") { "Base URL must be an origin without a path" }

        val host = uri.host?.lowercase()
        require(!host.isNullOrBlank()) { "Base URL must include a host" }
        require(uri.port == -1 || uri.port in 1..65535) { "Base URL port must be between 1 and 65535" }

        val portSuffix = if (uri.port == -1) "" else ":${uri.port}"
        return "$scheme://$host$portSuffix"
    }

    private fun normalizeClientId(clientId: String): String {
        require(clientId.isNotBlank()) { "Client ID is required" }
        return clientId.trim()
    }

    private fun normalizeGrantedScopes(grantedScopes: List<String?>): List<String> {
        require(grantedScopes.isNotEmpty()) { "Granted scopes are required" }
        require(grantedScopes.none { it == null }) { "Granted scopes must not contain nulls" }
        val normalizedScopes = grantedScopes.map { it!!.trim() }
        require(normalizedScopes.none { it.isBlank() }) { "Granted scopes must not contain blanks" }
        return normalizedScopes
    }

    data class ConfirmBaseUrlResult(val normalizedBaseUrl: String)

    data class PartnerGrantStartResult(
        val state: String,
        val grantSubmission: PartnerGrantSubmission
    )

    data class PartnerGrantSubmission(
        val url: String,
        val method: String,
        val clientId: String,
        val grantedScopes: List<String>
    )

    data class ConnectResult(
        val connectionSession: String,
        val baseUrl: String,
        val credentialMode: String,
        val issuedAt: Instant,
        val expiresAt: Instant
    )

}
