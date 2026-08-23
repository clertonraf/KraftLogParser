package com.kraftlog.service

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import java.io.File
import kotlin.test.assertTrue

@SpringBootTest(properties = ["connection.session.secret=12345678901234567890123456789012"])
class WorkoutParserServiceTest {

    @Autowired
    private lateinit var service: WorkoutParserService

    @Test
    fun `parse valid xlsx returns JSON with workouts`() {
        val xlsxFile = File("src/test/resources/sample.xlsx")
        val bytes = xlsxFile.readBytes()

        val result = service.parse(bytes)

        assertTrue(result.contains("workouts"), "Response should contain workouts field")
        assertTrue(result.contains("rest_interval"), "Response should contain rest_interval field")
        assertTrue(result.contains("exercises"), "Response should contain exercises field")
    }

    @Test
    fun `parse invalid bytes throws IllegalArgumentException`() {
        val invalidBytes = "not an xlsx file".toByteArray()

        assertThrows<IllegalArgumentException> {
            service.parse(invalidBytes)
        }
    }
}
