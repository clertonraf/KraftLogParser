package com.kraftlog.service

import com.workoutparser.JsonWriter
import com.workoutparser.XlsxParser
import org.springframework.stereotype.Service

@Service
class WorkoutParserService(
    private val parser: XlsxParser = XlsxParser(),
    private val writer: JsonWriter = JsonWriter()
) {
    fun parse(bytes: ByteArray): String {
        try {
            val plan = parser.parse(bytes)
            return writer.write(plan)
        } catch (e: Exception) {
            throw IllegalArgumentException("Failed to parse workout file: ${e.message}", e)
        }
    }
}
