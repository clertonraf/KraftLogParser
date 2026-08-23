package com.kraftlog.controller

import com.fasterxml.jackson.databind.exc.MismatchedInputException
import com.kraftlog.controller.dto.ConnectionSessionResponse
import com.kraftlog.controller.dto.ConfirmBaseUrlRequest
import com.kraftlog.controller.dto.ConfirmBaseUrlResponse
import com.kraftlog.controller.dto.PartnerGrantCallbackRequest
import com.kraftlog.controller.dto.PartnerGrantSubmissionResponse
import com.kraftlog.controller.dto.PartnerGrantStartRequest
import com.kraftlog.controller.dto.PartnerGrantStartResponse
import com.kraftlog.controller.dto.PatConnectRequest
import com.kraftlog.service.ConnectionService
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.http.converter.HttpMessageNotReadableException
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/api/connection")
class ConnectionController(
    private val connectionService: ConnectionService
) {
    companion object {
        private val missingJsonPropertyPattern = Regex("""JSON property ([^ )]+)""")
        private val missingCreatorParameterPattern = Regex("""creator parameter ([^ )]+)""")
    }

    @PostMapping(
        "/base-url/confirm",
        consumes = [MediaType.APPLICATION_JSON_VALUE],
        produces = [MediaType.APPLICATION_JSON_VALUE]
    )
    fun confirmBaseUrl(@RequestBody request: ConfirmBaseUrlRequest): ResponseEntity<ConfirmBaseUrlResponse> {
        val result = connectionService.confirmBaseUrl(request.baseUrl)
        return ResponseEntity.ok(ConfirmBaseUrlResponse(result.normalizedBaseUrl))
    }

    @PostMapping(
        "/pat",
        consumes = [MediaType.APPLICATION_JSON_VALUE],
        produces = [MediaType.APPLICATION_JSON_VALUE]
    )
    fun connectWithPat(@RequestBody request: PatConnectRequest): ResponseEntity<ConnectionSessionResponse> {
        val result = connectionService.connectWithPat(request.baseUrl, request.pat)
        return ResponseEntity.ok(result.toConnectionSessionResponse())
    }

    @PostMapping(
        "/partner-grant/start",
        consumes = [MediaType.APPLICATION_JSON_VALUE],
        produces = [MediaType.APPLICATION_JSON_VALUE]
    )
    fun startPartnerGrant(@RequestBody request: PartnerGrantStartRequest): ResponseEntity<PartnerGrantStartResponse> {
        val result = connectionService.startPartnerGrant(request.baseUrl, request.clientId, request.grantedScopes)
        return ResponseEntity.ok(
            PartnerGrantStartResponse(
                state = result.state,
                grantSubmission = PartnerGrantSubmissionResponse(
                    url = result.grantSubmission.url,
                    method = result.grantSubmission.method,
                    clientId = result.grantSubmission.clientId,
                    grantedScopes = result.grantSubmission.grantedScopes
                )
            )
        )
    }

    @PostMapping(
        "/partner-grant/callback",
        consumes = [MediaType.APPLICATION_JSON_VALUE],
        produces = [MediaType.APPLICATION_JSON_VALUE]
    )
    fun finishPartnerGrant(
        @RequestBody request: PartnerGrantCallbackRequest
    ): ResponseEntity<ConnectionSessionResponse> =
        ResponseEntity.ok(connectionService.finishPartnerGrant(request.state, request.accessToken).toConnectionSessionResponse())

    @ExceptionHandler(IllegalArgumentException::class)
    fun handleBadRequest(error: IllegalArgumentException): ResponseEntity<String> =
        badRequest(error.message)

    @ExceptionHandler(HttpMessageNotReadableException::class)
    fun handleUnreadableRequestBody(error: HttpMessageNotReadableException): ResponseEntity<String> =
        badRequest(findMissingJsonField(error)?.let { "Missing required JSON field: $it" } ?: "Malformed JSON request body")

    private fun badRequest(message: String?): ResponseEntity<String> =
        ResponseEntity.badRequest()
            .contentType(MediaType.TEXT_PLAIN)
            .body(message)

    private fun findMissingJsonField(error: Throwable): String? =
        generateSequence(error) { it.cause }
            .filterIsInstance<MismatchedInputException>()
            .mapNotNull { exception ->
                exception.path.firstOrNull()?.fieldName
                    ?: missingJsonPropertyPattern.find(exception.message.orEmpty())?.groupValues?.get(1)
                    ?: missingCreatorParameterPattern.find(exception.message.orEmpty())?.groupValues?.get(1)
            }
            .firstOrNull()

    private fun ConnectionService.ConnectResult.toConnectionSessionResponse(): ConnectionSessionResponse =
        ConnectionSessionResponse(
            connectionSession = connectionSession,
            baseUrl = baseUrl,
            credentialMode = credentialMode,
            issuedAt = issuedAt,
            expiresAt = expiresAt
        )
}
