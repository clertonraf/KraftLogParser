package com.kraftlog.controller

import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.http.MediaType
import org.springframework.mock.web.MockMultipartFile
import org.springframework.test.web.servlet.MockMvc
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

    @Test
    fun `POST with valid xlsx returns 200 and JSON workout plan`() {
        val xlsxBytes = File("src/test/resources/sample.xlsx").readBytes()
        val file = MockMultipartFile("file", "sample.xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", xlsxBytes)

        mockMvc.perform(multipart("/api/workout/parse").file(file))
            .andExpect(status().isOk)
            .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
            .andExpect(jsonPath("$.workouts").isArray)
            .andExpect(jsonPath("$.rest_interval").isArray)
    }

    @Test
    fun `POST without file returns 400`() {
        mockMvc.perform(multipart("/api/workout/parse"))
            .andExpect(status().isBadRequest)
    }

    @Test
    fun `POST with invalid file content returns 400`() {
        val invalidFile = MockMultipartFile("file", "bad.xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", "not-an-xlsx".toByteArray())

        mockMvc.perform(multipart("/api/workout/parse").file(invalidFile))
            .andExpect(status().isBadRequest)
    }
}
