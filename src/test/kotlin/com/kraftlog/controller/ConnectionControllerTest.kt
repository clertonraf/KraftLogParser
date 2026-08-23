package com.kraftlog.controller

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.content
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status

@SpringBootTest(
    properties = [
        "connection.session.secret=12345678901234567890123456789012",
        "connection.session.hosted-callback-base-url=https://parser.local"
    ]
)
@AutoConfigureMockMvc
class ConnectionControllerTest {

    @Autowired
    private lateinit var mockMvc: MockMvc

    private val objectMapper = jacksonObjectMapper()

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
    fun `partner grant start returns authorization url and state`() {
        mockMvc.perform(
            post("/api/connection/partner-grant/start")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"baseUrl":"https://satzwerk.example","returnTo":"https://client.example/done"}""")
        )
            .andExpect(status().isOk)
            .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
            .andExpect(jsonPath("$.authorizationUrl").value(org.hamcrest.Matchers.containsString("redirect_uri=")))
            .andExpect(jsonPath("$.state").isNotEmpty)
    }

    @Test
    fun `partner grant callback returns connection session`() {
        val startResponse = mockMvc.perform(
            post("/api/connection/partner-grant/start")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{"baseUrl":"https://satzwerk.example"}""")
        )
            .andExpect(status().isOk)
            .andReturn()
            .response
            .contentAsString

        val state = objectMapper.readTree(startResponse).get("state").asText()

        mockMvc.perform(
            get("/api/connection/partner-grant/callback")
                .param("state", state)
                .param("code", "grant-code-123")
        )
            .andExpect(status().isOk)
            .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
            .andExpect(jsonPath("$.credentialMode").value("partner-grant"))
            .andExpect(jsonPath("$.connectionSession").isNotEmpty)
    }
}
