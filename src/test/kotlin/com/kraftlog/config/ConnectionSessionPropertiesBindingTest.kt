package com.kraftlog.config

import com.kraftlog.KraftLogApplication
import org.junit.jupiter.api.Test
import org.springframework.boot.test.context.runner.ApplicationContextRunner
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

class ConnectionSessionPropertiesBindingTest {
    private val contextRunner = ApplicationContextRunner()
        .withUserConfiguration(KraftLogApplication::class.java)

    @Test
    fun `external properties bind into connection session properties`() {
        contextRunner
            .withPropertyValues(
                "connection.session.secret=12345678901234567890123456789012",
                "connection.session.ttl-seconds=120",
                "connection.session.hosted-callback-base-url=https://parser.example"
            )
            .run { context ->
                val properties = context.getBean(ConnectionSessionProperties::class.java)

                assertEquals("12345678901234567890123456789012", properties.secret)
                assertEquals(120, properties.ttlSeconds)
                assertEquals("https://parser.example", properties.hostedCallbackBaseUrl)
            }
    }

    @Test
    fun `context fails when connection session secret is missing`() {
        contextRunner
            .withPropertyValues(
                "connection.session.ttl-seconds=120",
                "connection.session.hosted-callback-base-url=https://parser.example"
            )
            .run { context ->
                assertNotNull(context.startupFailure)
            }
    }

    @Test
    fun `context fails when connection session secret is too short`() {
        contextRunner
            .withPropertyValues(
                "connection.session.secret=too-short",
                "connection.session.ttl-seconds=120",
                "connection.session.hosted-callback-base-url=https://parser.example"
            )
            .run { context ->
                assertNotNull(context.startupFailure)
            }
    }
}
