package com.kraftlog.controller

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.kraftlog.service.ConnectionService
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.http.MediaType
import org.springframework.mock.web.MockMultipartFile
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.content
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import java.io.File

@SpringBootTest(properties = ["connection.session.secret=12345678901234567890123456789012"])
@AutoConfigureMockMvc
class WorkoutControllerTest {

    @Autowired
    private lateinit var mockMvc: MockMvc

    @Autowired
    private lateinit var connectionService: ConnectionService

    private val objectMapper = jacksonObjectMapper()

    @Test
    fun `POST without connection session returns 400 with plain text`() {
        val xlsxBytes = File("src/test/resources/sample.xlsx").readBytes()
        val file = MockMultipartFile("file", "sample.xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", xlsxBytes)

        mockMvc.perform(multipart("/api/workout/parse").file(file))
            .andExpect(status().isBadRequest)
            .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_PLAIN))
            .andExpect(content().string("Missing connection session"))
    }

    @Test
    fun `POST with invalid connection session returns 400 with plain text`() {
        val xlsxBytes = File("src/test/resources/sample.xlsx").readBytes()
        val file = MockMultipartFile("file", "sample.xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", xlsxBytes)

        mockMvc.perform(
            multipart("/api/workout/parse")
                .file(file)
                .header(ConnectionService.CONNECTION_SESSION_HEADER, "invalid-token")
        )
            .andExpect(status().isBadRequest)
            .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_PLAIN))
            .andExpect(content().string("Invalid connection session"))
    }

    @Test
    fun `OpenAPI marks connection session header as required`() {
        val response = mockMvc.perform(get("/api-docs"))
            .andExpect(status().isOk)
            .andReturn()
            .response
            .contentAsString

        val parameter = objectMapper.readTree(response)
            .path("paths")
            .path("/api/workout/parse")
            .path("post")
            .path("parameters")
            .firstOrNull { it.path("name").asText() == ConnectionService.CONNECTION_SESSION_HEADER }

        kotlin.test.assertEquals(true, parameter?.path("required")?.asBoolean())
    }

    @Test
    fun `POST with valid connection session and valid xlsx returns 200 and JSON workout plan`() {
        val xlsxBytes = File("src/test/resources/sample.xlsx").readBytes()
        val file = MockMultipartFile("file", "sample.xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", xlsxBytes)

        mockMvc.perform(
            multipart("/api/workout/parse")
                .file(file)
                .header(ConnectionService.CONNECTION_SESSION_HEADER, validConnectionSession())
        )
            .andExpect(status().isOk)
            .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
            .andExpect(jsonPath("$.workouts").isArray)
            .andExpect(jsonPath("$.rest_interval").isArray)
    }

    @Test
    fun `POST without file returns 400`() {
        mockMvc.perform(
            multipart("/api/workout/parse")
                .header(ConnectionService.CONNECTION_SESSION_HEADER, validConnectionSession())
        )
            .andExpect(status().isBadRequest)
    }

    @Test
    fun `POST with invalid file content returns 400`() {
        val invalidFile = MockMultipartFile("file", "bad.xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", "not-an-xlsx".toByteArray())

        mockMvc.perform(
            multipart("/api/workout/parse")
                .file(invalidFile)
                .header(ConnectionService.CONNECTION_SESSION_HEADER, validConnectionSession())
        )
            .andExpect(status().isBadRequest)
    }

    private fun validConnectionSession(): String =
        connectionService.connectWithPat("https://satzwerk.example", "pat-123").connectionSession
}
