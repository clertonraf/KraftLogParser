package com.kraftlog.controller

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.context.annotation.Bean
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.content
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import org.springframework.context.annotation.Import
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset

@SpringBootTest(
    properties = [
        "connection.session.secret=12345678901234567890123456789012"
    ]
)
@AutoConfigureMockMvc
@Import(ConnectionControllerTest.TestClockConfiguration::class)
class ConnectionControllerTest {

    @Autowired
    private lateinit var mockMvc: MockMvc

    @Autowired
    private lateinit var clock: MutableClock

    private val objectMapper = jacksonObjectMapper()

    @BeforeEach
    fun resetClock() {
        clock.resetTo(Instant.parse("2026-08-23T12:00:00Z"))
    }

    @Test
    fun `confirm base url returns normalized value`() {
        mockMvc.perform(
            post("/api/connection/base-url/confirm")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"baseUrl":"https://satzwerk.example/"}""")
        )
            .andExpect(status().isOk)
            .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
            .andExpect(jsonPath("$.normalizedBaseUrl").value("https://satzwerk.example"))
    }

    @Test
    fun `confirm base url returns 400 with plain text for invalid base url`() {
        mockMvc.perform(
            post("/api/connection/base-url/confirm")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"baseUrl":"ftp://satzwerk.example"}""")
        )
            .andExpect(status().isBadRequest)
            .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_PLAIN))
            .andExpect(content().string("Base URL must use http or https"))
    }

    @Test
    fun `confirm base url returns 400 with plain text for malformed json`() {
        mockMvc.perform(
            post("/api/connection/base-url/confirm")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"baseUrl":"https://satzwerk.example"""")
        )
            .andExpect(status().isBadRequest)
            .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_PLAIN))
            .andExpect(content().string("Malformed JSON request body"))
    }

    @Test
    fun `confirm base url returns 400 with plain text for missing required json field`() {
        mockMvc.perform(
            post("/api/connection/base-url/confirm")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{}""")
        )
            .andExpect(status().isBadRequest)
            .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_PLAIN))
            .andExpect(content().string("Missing required JSON field: baseUrl"))
    }

    @Test
    fun `pat connect returns connection session`() {
        mockMvc.perform(
            post("/api/connection/pat")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"baseUrl":"https://satzwerk.example","pat":"pat-123"}""")
        )
            .andExpect(status().isOk)
            .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
            .andExpect(jsonPath("$.credentialMode").value("pat"))
            .andExpect(jsonPath("$.connectionSession").isNotEmpty)
    }

    @Test
    fun `pat connect returns 400 with plain text for blank pat`() {
        mockMvc.perform(
            post("/api/connection/pat")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"baseUrl":"https://satzwerk.example","pat":"   "}""")
        )
            .andExpect(status().isBadRequest)
            .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_PLAIN))
            .andExpect(content().string("PAT is required"))
    }

    @Test
    fun `partner grant start returns provider grant submission contract and state`() {
        mockMvc.perform(
            post("/api/connection/partner-grant/start")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {
                      "baseUrl":"https://satzwerk.example",
                      "clientId":"importer-cli",
                      "grantedScopes":["workouts:read","profile:read"]
                    }
                    """.trimIndent()
                )
        )
            .andExpect(status().isOk)
            .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
            .andExpect(jsonPath("$.grantSubmission.url").value("https://satzwerk.example/api/partner-grants"))
            .andExpect(jsonPath("$.grantSubmission.method").value("POST"))
            .andExpect(jsonPath("$.grantSubmission.clientId").value("importer-cli"))
            .andExpect(jsonPath("$.grantSubmission.grantedScopes[0]").value("workouts:read"))
            .andExpect(jsonPath("$.grantSubmission.grantedScopes[1]").value("profile:read"))
            .andExpect(jsonPath("$.state").isNotEmpty)
            .andExpect(jsonPath("$.authorizationUrl").doesNotExist())
    }

    @Test
    fun `partner grant start returns 400 with plain text for blank client id`() {
        mockMvc.perform(
            post("/api/connection/partner-grant/start")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"baseUrl":"https://satzwerk.example","clientId":"   ","grantedScopes":["workouts:read"]}""")
        )
            .andExpect(status().isBadRequest)
            .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_PLAIN))
            .andExpect(content().string("Client ID is required"))
    }

    @Test
    fun `partner grant start returns 400 with plain text for empty granted scopes`() {
        mockMvc.perform(
            post("/api/connection/partner-grant/start")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"baseUrl":"https://satzwerk.example","clientId":"importer-cli","grantedScopes":[]}""")
        )
            .andExpect(status().isBadRequest)
            .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_PLAIN))
            .andExpect(content().string("Granted scopes are required"))
    }

    @Test
    fun `partner grant start returns 400 with plain text for null granted scope entry`() {
        mockMvc.perform(
            post("/api/connection/partner-grant/start")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"baseUrl":"https://satzwerk.example","clientId":"importer-cli","grantedScopes":[null]}""")
        )
            .andExpect(status().isBadRequest)
            .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_PLAIN))
            .andExpect(content().string("Granted scopes must not contain nulls"))
    }

    @Test
    fun `partner grant callback returns connection session json`() {
        val startResponse = mockMvc.perform(
            post("/api/connection/partner-grant/start")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {
                      "baseUrl":"https://satzwerk.example",
                      "clientId":"importer-cli",
                      "grantedScopes":["workouts:read","profile:read"]
                    }
                    """.trimIndent()
                )
        )
            .andExpect(status().isOk)
            .andReturn()
            .response
            .contentAsString

        val state = objectMapper.readTree(startResponse).get("state").asText()

        mockMvc.perform(
            post("/api/connection/partner-grant/callback")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {"state":"$state","accessToken":"access-token-123"}
                    """.trimIndent()
                )
        )
            .andExpect(status().isOk)
            .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
            .andExpect(jsonPath("$.credentialMode").value("partner-grant"))
            .andExpect(jsonPath("$.baseUrl").value("https://satzwerk.example"))
            .andExpect(jsonPath("$.connectionSession").isNotEmpty)
    }

    @Test
    fun `partner grant callback returns 400 for missing state json field`() {
        mockMvc.perform(
            post("/api/connection/partner-grant/callback")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"accessToken":"access-token-123"}""")
        )
            .andExpect(status().isBadRequest)
            .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_PLAIN))
            .andExpect(content().string("Missing required JSON field: state"))
    }

    @Test
    fun `partner grant callback returns 400 for missing access token json field`() {
        val startResponse = mockMvc.perform(
            post("/api/connection/partner-grant/start")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"baseUrl":"https://satzwerk.example","clientId":"importer-cli","grantedScopes":["workouts:read"]}""")
        )
            .andExpect(status().isOk)
            .andReturn()
            .response
            .contentAsString

        val state = objectMapper.readTree(startResponse).get("state").asText()

        mockMvc.perform(
            post("/api/connection/partner-grant/callback")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"state":"$state"}""")
        )
            .andExpect(status().isBadRequest)
            .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_PLAIN))
            .andExpect(content().string("Missing required JSON field: accessToken"))
    }

    @Test
    fun `partner grant callback returns 400 with plain text for invalid state`() {
        mockMvc.perform(
            post("/api/connection/partner-grant/callback")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"state":"missing-state","accessToken":"access-token-123"}""")
        )
            .andExpect(status().isBadRequest)
            .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_PLAIN))
            .andExpect(content().string("Invalid partner grant state"))
    }

    @Test
    fun `partner grant callback returns 400 with plain text for expired state`() {
        val startResponse = mockMvc.perform(
            post("/api/connection/partner-grant/start")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"baseUrl":"https://satzwerk.example","clientId":"importer-cli","grantedScopes":["workouts:read"]}""")
        )
            .andExpect(status().isOk)
            .andReturn()
            .response
            .contentAsString

        val state = objectMapper.readTree(startResponse).get("state").asText()
        clock.advanceBy(Duration.ofSeconds(901))

        mockMvc.perform(
            post("/api/connection/partner-grant/callback")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"state":"$state","accessToken":"access-token-123"}""")
        )
            .andExpect(status().isBadRequest)
            .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_PLAIN))
            .andExpect(content().string("Partner grant state expired"))
    }

    @TestConfiguration
    class TestClockConfiguration {
        @Bean
        fun testClock(): MutableClock = MutableClock(Instant.parse("2026-08-23T12:00:00Z"))
    }

    class MutableClock(initialInstant: Instant) : Clock() {
        private var currentInstant = initialInstant

        override fun getZone(): ZoneId = ZoneOffset.UTC

        override fun withZone(zone: ZoneId?): Clock {
            require(zone == ZoneOffset.UTC) { "MutableClock only supports UTC" }
            return this
        }

        override fun instant(): Instant = currentInstant

        fun advanceBy(duration: Duration) {
            currentInstant = currentInstant.plus(duration)
        }

        fun resetTo(instant: Instant) {
            currentInstant = instant
        }
    }
}
