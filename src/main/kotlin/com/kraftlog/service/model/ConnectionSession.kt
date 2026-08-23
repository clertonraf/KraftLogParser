package com.kraftlog.service.model

import java.time.Instant

data class ConnectionSession(
    val baseUrl: String,
    val credentialMode: String,
    val sealedCredential: String,
    val issuedAt: Instant,
    val expiresAt: Instant
)
