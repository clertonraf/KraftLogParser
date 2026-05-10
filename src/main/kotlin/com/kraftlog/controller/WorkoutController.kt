package com.kraftlog.controller

import com.kraftlog.service.WorkoutParserService
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.media.Content
import io.swagger.v3.oas.annotations.media.Schema
import io.swagger.v3.oas.annotations.responses.ApiResponse
import io.swagger.v3.oas.annotations.responses.ApiResponses
import io.swagger.v3.oas.annotations.tags.Tag
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.multipart.MultipartFile

@RestController
@RequestMapping("/api/workout")
@Tag(name = "Workout Parser", description = "Parse .xlsx workout plans into JSON")
class WorkoutController(private val service: WorkoutParserService) {

    @PostMapping("/parse", consumes = [MediaType.MULTIPART_FORM_DATA_VALUE], produces = [MediaType.APPLICATION_JSON_VALUE])
    @Operation(summary = "Parse a workout .xlsx file", description = "Upload a KraftLog .xlsx file and receive the parsed workout plan as JSON")
    @ApiResponses(
        ApiResponse(responseCode = "200", description = "Successfully parsed", content = [Content(mediaType = "application/json", schema = Schema(type = "string", format = "json"))]),
        ApiResponse(responseCode = "400", description = "Invalid or missing file", content = [Content(mediaType = "text/plain")])
    )
    fun parse(@RequestParam("file") file: MultipartFile?): ResponseEntity<String> {
        if (file == null || file.isEmpty) {
            return ResponseEntity.badRequest().body("Missing or empty file")
        }
        return try {
            val json = service.parse(file.bytes)
            ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_JSON)
                .body(json)
        } catch (e: IllegalArgumentException) {
            ResponseEntity.badRequest().body(e.message)
        }
    }
}
