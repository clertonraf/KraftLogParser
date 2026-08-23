package com.kraftlog.config

import org.springframework.boot.context.properties.ConfigurationProperties

@ConfigurationProperties(prefix = "connection.session")
data class ConnectionSessionProperties(
    val secret: String,
    val ttlSeconds: Long = 900,
    val hostedCallbackBaseUrl: String = "http://localhost:8080"
) {
    init {
        require(secret.length >= 32) { "connection.session.secret must be at least 32 characters" }
        require(ttlSeconds > 0) { "connection.session.ttl-seconds must be positive" }
    }
}
