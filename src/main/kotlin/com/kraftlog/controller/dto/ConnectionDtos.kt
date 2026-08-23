package com.kraftlog.controller.dto

import java.time.Instant

data class ConfirmBaseUrlRequest(val baseUrl: String)

data class ConfirmBaseUrlResponse(val normalizedBaseUrl: String)

data class PatConnectRequest(
    val baseUrl: String,
    val pat: String
)

data class PatConnectResponse(
    val connectionSession: String,
    val baseUrl: String,
    val credentialMode: String,
    val issuedAt: Instant,
    val expiresAt: Instant
)

data class PartnerGrantStartRequest(
    val baseUrl: String,
    val returnTo: String? = null
)

data class PartnerGrantStartResponse(
    val authorizationUrl: String,
    val state: String
)

data class PartnerGrantCallbackRequest(
    val state: String,
    val code: String
)

data class PartnerGrantCallbackResponse(
    val connectionSession: String,
    val baseUrl: String,
    val credentialMode: String,
    val issuedAt: Instant,
    val expiresAt: Instant
)
