package com.kraftlog.service.model

import java.time.Instant

data class PartnerGrantState(
    val baseUrl: String,
    val returnTo: String,
    val issuedAt: Instant,
    val expiresAt: Instant
)
