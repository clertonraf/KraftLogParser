package com.kraftlog.config

import org.springframework.boot.context.properties.ConfigurationProperties
import org.springframework.stereotype.Component

@Component
@ConfigurationProperties(prefix = "connection.session")
data class ConnectionSessionProperties(
    val secret: String = "01234567890123456789012345678901",
    val ttlSeconds: Long = 900,
    val hostedCallbackBaseUrl: String = "http://localhost:8080"
)
