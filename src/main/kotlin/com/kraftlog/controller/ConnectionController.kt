package com.kraftlog.controller

import com.fasterxml.jackson.databind.exc.MismatchedInputException
import com.kraftlog.controller.dto.ConfirmBaseUrlRequest
import com.kraftlog.controller.dto.ConfirmBaseUrlResponse
import com.kraftlog.controller.dto.PartnerGrantCallbackRequest
import com.kraftlog.controller.dto.PartnerGrantStartRequest
import com.kraftlog.controller.dto.PartnerGrantStartResponse
import com.kraftlog.controller.dto.PatConnectRequest
import com.kraftlog.controller.dto.PatConnectResponse
import com.kraftlog.service.ConnectionService
import org.springframework.http.HttpHeaders
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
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
        val result = connectionService.startPartnerGrant(request.baseUrl, request.returnTo)
        return ResponseEntity.ok(PartnerGrantStartResponse(result.authorizationUrl, result.state))
    }

    @PostMapping(
        "/partner-grant/callback",
        consumes = [MediaType.APPLICATION_JSON_VALUE],
        produces = [MediaType.TEXT_HTML_VALUE]
    )
    fun finishPartnerGrant(
        @RequestBody request: PartnerGrantCallbackRequest
    ): ResponseEntity<String> {
        val result = connectionService.finishPartnerGrant(request.state, request.partnerGrantCredential)
        return ResponseEntity.ok()
            .contentType(MediaType.TEXT_HTML)
            .header(HttpHeaders.CACHE_CONTROL, "no-store, no-cache, max-age=0, must-revalidate, private")
            .header(HttpHeaders.PRAGMA, "no-cache")
            .header(HttpHeaders.EXPIRES, "0")
            .body(buildPartnerGrantHandoffPage(result.returnTo, result.connectionSession))
    }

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

    private fun buildPartnerGrantHandoffPage(returnTo: String, connectionSession: String): String {
        val escapedReturnTo = escapeHtml(returnTo)
        val escapedConnectionSession = escapeHtml(connectionSession)
        return """
            <!DOCTYPE html>
            <html lang="en">
            <head>
                <meta charset="utf-8">
                <meta http-equiv="Cache-Control" content="no-store, no-cache, must-revalidate">
                <meta http-equiv="Pragma" content="no-cache">
                <title>Completing connection…</title>
            </head>
            <body>
                <form method="post" action="$escapedReturnTo">
                    <input type="hidden" name="connectionSession" value="$escapedConnectionSession">
                    <noscript>
                        <button type="submit">Continue</button>
                    </noscript>
                </form>
                <script>
                    document.forms[0].submit()
                </script>
            </body>
            </html>
        """.trimIndent()
    }

    private fun escapeHtml(value: String): String =
        value
            .replace("&", "&amp;")
            .replace("\"", "&quot;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("'", "&#39;")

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
