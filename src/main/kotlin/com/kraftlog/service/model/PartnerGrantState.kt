package com.kraftlog.service.model

import java.time.Instant

data class PartnerGrantState(
    val baseUrl: String,
    val clientId: String,
    val grantedScopes: List<String>,
    val issuedAt: Instant,
    val expiresAt: Instant
)
