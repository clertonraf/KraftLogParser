package com.kraftlog.controller.dto

import java.time.Instant

data class ConfirmBaseUrlRequest(val baseUrl: String)

data class ConfirmBaseUrlResponse(val normalizedBaseUrl: String)

data class PatConnectRequest(
    val baseUrl: String,
    val pat: String
)

data class ConnectionSessionResponse(
    val connectionSession: String,
    val baseUrl: String,
    val credentialMode: String,
    val issuedAt: Instant,
    val expiresAt: Instant
)

data class PartnerGrantStartRequest(
    val baseUrl: String,
    val clientId: String,
    val grantedScopes: List<String?>
)

data class PartnerGrantStartResponse(
    val state: String,
    val grantSubmission: PartnerGrantSubmissionResponse
)

data class PartnerGrantSubmissionResponse(
    val url: String,
    val method: String,
    val clientId: String,
    val grantedScopes: List<String>
)

data class PartnerGrantCallbackRequest(
    val state: String,
    val accessToken: String
)
