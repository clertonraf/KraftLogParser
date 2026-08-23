package com.kraftlog.controller

import com.fasterxml.jackson.databind.exc.MismatchedInputException
import com.kraftlog.controller.dto.ConfirmBaseUrlRequest
import com.kraftlog.controller.dto.ConfirmBaseUrlResponse
import com.kraftlog.controller.dto.PartnerGrantCallbackResponse
import com.kraftlog.controller.dto.PartnerGrantStartRequest
import com.kraftlog.controller.dto.PartnerGrantStartResponse
import com.kraftlog.controller.dto.PatConnectRequest
import com.kraftlog.controller.dto.PatConnectResponse
import com.kraftlog.service.ConnectionService
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.MissingServletRequestParameterException
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import org.springframework.http.converter.HttpMessageNotReadableException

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
    fun connectWithPat(@RequestBody request: PatConnectRequest): ResponseEntity<PatConnectResponse> {
        val result = connectionService.connectWithPat(request.baseUrl, request.pat)
        return ResponseEntity.ok(
            PatConnectResponse(
                connectionSession = result.connectionSession,
                baseUrl = result.baseUrl,
                credentialMode = result.credentialMode,
                issuedAt = result.issuedAt,
                expiresAt = result.expiresAt
            )
        )
    }

    @PostMapping(
        "/partner-grant/start",
        consumes = [MediaType.APPLICATION_JSON_VALUE],
        produces = [MediaType.APPLICATION_JSON_VALUE]
    )
    fun startPartnerGrant(@RequestBody request: PartnerGrantStartRequest): ResponseEntity<PartnerGrantStartResponse> {
        val result = connectionService.startPartnerGrant(request.baseUrl)
        return ResponseEntity.ok(PartnerGrantStartResponse(result.authorizationUrl, result.state))
    }

    @GetMapping("/partner-grant/callback", produces = [MediaType.APPLICATION_JSON_VALUE])
    fun finishPartnerGrant(
        @RequestParam state: String,
        @RequestParam("partnerGrantCredential") partnerGrantCredential: String
    ): ResponseEntity<PartnerGrantCallbackResponse> {
        val result = connectionService.finishPartnerGrant(state, partnerGrantCredential)
        return ResponseEntity.ok(
            PartnerGrantCallbackResponse(
                connectionSession = result.connectionSession,
                baseUrl = result.baseUrl,
                credentialMode = result.credentialMode,
                issuedAt = result.issuedAt,
                expiresAt = result.expiresAt
            )
        )
    }

    @ExceptionHandler(IllegalArgumentException::class)
    fun handleBadRequest(error: IllegalArgumentException): ResponseEntity<String> =
        badRequest(error.message)

    @ExceptionHandler(MissingServletRequestParameterException::class)
    fun handleMissingRequestParameter(error: MissingServletRequestParameterException): ResponseEntity<String> =
        badRequest("Missing required query parameter: ${error.parameterName}")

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
}
