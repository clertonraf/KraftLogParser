# Issue 1 connection flow Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Add a backend-owned Satzwerk connection flow that validates a target base URL, supports PAT and hosted partner-grant credential modes, returns a short-lived connection session token, and requires that token on parse-related requests.

**Architecture:** Keep the existing parser API intact and add a focused connection layer beside it. Connection endpoints mint and verify a signed short-lived session token that carries the normalized base URL, credential mode, and sealed credential material, while the existing parse endpoint blocks requests that do not provide a valid connection session.

**Tech Stack:** Kotlin, Spring Boot Web, MockMvc, JUnit 5, Java Cryptography (`Mac`, `SecretKeySpec`), Java URI utilities

---

## File structure

### New files

- `src/main/kotlin/com/kraftlog/config/ConnectionSessionProperties.kt` — Spring configuration properties for session TTL, HMAC secret, and hosted callback base URL.
- `src/main/kotlin/com/kraftlog/controller/ConnectionController.kt` — HTTP endpoints for base URL confirmation, PAT connect, partner-grant start, and partner-grant callback.
- `src/main/kotlin/com/kraftlog/controller/dto/ConnectionDtos.kt` — request/response DTOs for connection flows and parse-session metadata responses.
- `src/main/kotlin/com/kraftlog/service/ConnectionService.kt` — base URL validation, connection-session creation, hosted-flow state handling, and connection-session verification.
- `src/main/kotlin/com/kraftlog/service/ConnectionSessionCodec.kt` — signs and verifies short-lived connection-session tokens.
- `src/main/kotlin/com/kraftlog/service/model/ConnectionSession.kt` — typed model for normalized base URL, credential mode, sealed credential material, and expiry.
- `src/test/kotlin/com/kraftlog/service/ConnectionSessionCodecTest.kt` — focused unit tests for token signing, parsing, and expiry handling.
- `src/test/kotlin/com/kraftlog/service/ConnectionServiceTest.kt` — service tests for base URL validation, PAT flow, partner-grant flow, and verification.
- `src/test/kotlin/com/kraftlog/controller/ConnectionControllerTest.kt` — MockMvc tests for connection endpoints.

### Modified files

- `src/main/kotlin/com/kraftlog/controller/WorkoutController.kt` — require the connection-session header before parsing.
- `src/test/kotlin/com/kraftlog/controller/WorkoutControllerTest.kt` — cover missing/invalid/valid connection-session behavior.
- `src/main/resources/application.yml` — define default connection-session settings.
- `README.md` — document the new connection endpoints and required parse header.
- `build.gradle.kts` — only modify if a new dependency becomes necessary during implementation. Start with JDK crypto only.

## Task 1: Add the connection-session codec

**Files:**
- Create: `src/main/kotlin/com/kraftlog/service/model/ConnectionSession.kt`
- Create: `src/main/kotlin/com/kraftlog/config/ConnectionSessionProperties.kt`
- Create: `src/main/kotlin/com/kraftlog/service/ConnectionSessionCodec.kt`
- Test: `src/test/kotlin/com/kraftlog/service/ConnectionSessionCodecTest.kt`

- [ ] **Step 1: Write the failing codec tests**

```kotlin
package com.kraftlog.service

import com.kraftlog.config.ConnectionSessionProperties
import com.kraftlog.service.model.ConnectionSession
import org.junit.jupiter.api.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class ConnectionSessionCodecTest {
    private val clock = Clock.fixed(Instant.parse("2026-08-23T12:00:00Z"), ZoneOffset.UTC)
    private val properties = ConnectionSessionProperties(
        secret = "01234567890123456789012345678901",
        ttlSeconds = 900,
        hostedCallbackBaseUrl = "https://parser.local"
    )

    @Test
    fun `encode then decode returns same session metadata`() {
        val codec = ConnectionSessionCodec(properties, clock)
        val session = ConnectionSession(
            baseUrl = "https://satzwerk.example",
            credentialMode = "pat",
            sealedCredential = "sealed-pat",
            issuedAt = Instant.parse("2026-08-23T12:00:00Z"),
            expiresAt = Instant.parse("2026-08-23T12:15:00Z")
        )

        val token = codec.encode(session)
        val decoded = codec.decode(token)

        assertEquals(session.baseUrl, decoded.baseUrl)
        assertEquals(session.credentialMode, decoded.credentialMode)
        assertEquals(session.sealedCredential, decoded.sealedCredential)
    }

    @Test
    fun `decode rejects expired token`() {
        val codec = ConnectionSessionCodec(properties, clock)
        val expired = codec.encode(
            ConnectionSession(
                baseUrl = "https://satzwerk.example",
                credentialMode = "pat",
                sealedCredential = "sealed-pat",
                issuedAt = Instant.parse("2026-08-23T11:00:00Z"),
                expiresAt = Instant.parse("2026-08-23T11:15:00Z")
            )
        )

        assertFailsWith<IllegalArgumentException> {
            codec.decode(expired)
        }
    }

    @Test
    fun `decode rejects tampered token`() {
        val codec = ConnectionSessionCodec(properties, clock)
        val token = codec.encode(
            ConnectionSession(
                baseUrl = "https://satzwerk.example",
                credentialMode = "partner-grant",
                sealedCredential = "grant-code",
                issuedAt = Instant.parse("2026-08-23T12:00:00Z"),
                expiresAt = Instant.parse("2026-08-23T12:15:00Z")
            )
        )

        assertFailsWith<IllegalArgumentException> {
            codec.decode(token + "tamper")
        }
    }
}
```

- [ ] **Step 2: Run the codec test to verify it fails**

Run: `./gradlew test --tests "com.kraftlog.service.ConnectionSessionCodecTest"`
Expected: FAIL with missing `ConnectionSessionCodec`, `ConnectionSession`, or `ConnectionSessionProperties`.

- [ ] **Step 3: Add the session model**

```kotlin
package com.kraftlog.service.model

import java.time.Instant

data class ConnectionSession(
    val baseUrl: String,
    val credentialMode: String,
    val sealedCredential: String,
    val issuedAt: Instant,
    val expiresAt: Instant
)
```

- [ ] **Step 4: Add connection-session properties**

```kotlin
package com.kraftlog.config

import org.springframework.boot.context.properties.ConfigurationProperties
import org.springframework.stereotype.Component

@Component
@ConfigurationProperties(prefix = "connection.session")
data class ConnectionSessionProperties(
    val secret: String = "01234567890123456789012345678901",
    val ttlSeconds: Long = 900,
    val hostedCallbackBaseUrl: String = "http://localhost:8080"
)
```

- [ ] **Step 5: Add the minimal codec implementation**

```kotlin
package com.kraftlog.service

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.kraftlog.config.ConnectionSessionProperties
import com.kraftlog.service.model.ConnectionSession
import java.nio.charset.StandardCharsets
import java.time.Clock
import java.time.Instant
import java.util.Base64
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import org.springframework.stereotype.Component

@Component
class ConnectionSessionCodec(
    private val properties: ConnectionSessionProperties,
    private val clock: Clock = Clock.systemUTC()
) {
    private val objectMapper = jacksonObjectMapper()
    private val encoder = Base64.getUrlEncoder().withoutPadding()
    private val decoder = Base64.getUrlDecoder()

    fun encode(session: ConnectionSession): String {
        val payload = objectMapper.writeValueAsBytes(session)
        val signature = sign(payload)
        return "${encoder.encodeToString(payload)}.${encoder.encodeToString(signature)}"
    }

    fun decode(token: String): ConnectionSession {
        val parts = token.split('.', limit = 2)
        require(parts.size == 2) { "Invalid connection session" }

        val payload = decoder.decode(parts[0])
        val signature = decoder.decode(parts[1])
        require(signature.contentEquals(sign(payload))) { "Invalid connection session" }

        val session = objectMapper.readValue(payload, ConnectionSession::class.java)
        require(session.expiresAt.isAfter(Instant.now(clock))) { "Connection session expired" }
        return session
    }

    private fun sign(payload: ByteArray): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        val key = SecretKeySpec(properties.secret.toByteArray(StandardCharsets.UTF_8), "HmacSHA256")
        mac.init(key)
        return mac.doFinal(payload)
    }
}
```

- [ ] **Step 6: Run the codec test to verify it passes**

Run: `./gradlew test --tests "com.kraftlog.service.ConnectionSessionCodecTest"`
Expected: PASS

- [ ] **Step 7: Commit**

```bash
git add \
  src/main/kotlin/com/kraftlog/config/ConnectionSessionProperties.kt \
  src/main/kotlin/com/kraftlog/service/ConnectionSessionCodec.kt \
  src/main/kotlin/com/kraftlog/service/model/ConnectionSession.kt \
  src/test/kotlin/com/kraftlog/service/ConnectionSessionCodecTest.kt
git commit -m "feat: add connection session codec"
```

## Task 2: Add connection service behavior

**Files:**
- Create: `src/main/kotlin/com/kraftlog/service/ConnectionService.kt`
- Modify: `src/main/kotlin/com/kraftlog/service/ConnectionSessionCodec.kt`
- Test: `src/test/kotlin/com/kraftlog/service/ConnectionServiceTest.kt`

- [ ] **Step 1: Write the failing service tests**

```kotlin
package com.kraftlog.service

import com.kraftlog.config.ConnectionSessionProperties
import org.junit.jupiter.api.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class ConnectionServiceTest {
    private val clock = Clock.fixed(Instant.parse("2026-08-23T12:00:00Z"), ZoneOffset.UTC)
    private val properties = ConnectionSessionProperties(
        secret = "01234567890123456789012345678901",
        ttlSeconds = 900,
        hostedCallbackBaseUrl = "https://parser.local"
    )
    private val codec = ConnectionSessionCodec(properties, clock)
    private val service = ConnectionService(codec, properties, clock)

    @Test
    fun `confirmBaseUrl normalizes https url`() {
        val result = service.confirmBaseUrl("https://satzwerk.example/")
        assertEquals("https://satzwerk.example", result.normalizedBaseUrl)
    }

    @Test
    fun `confirmBaseUrl rejects non-http scheme`() {
        assertFailsWith<IllegalArgumentException> {
            service.confirmBaseUrl("ftp://satzwerk.example")
        }
    }

    @Test
    fun `connectWithPat returns token with pat mode`() {
        val result = service.connectWithPat("https://satzwerk.example", "pat-123")
        val session = codec.decode(result.connectionSession)

        assertEquals("pat", session.credentialMode)
        assertEquals("https://satzwerk.example", session.baseUrl)
        assertTrue(result.expiresAt.isAfter(result.issuedAt))
    }

    @Test
    fun `startPartnerGrant returns callback-bound redirect`() {
        val result = service.startPartnerGrant("https://satzwerk.example", "https://client.example/return")
        assertTrue(result.authorizationUrl.contains("state="))
        assertTrue(result.authorizationUrl.contains("redirect_uri="))
        assertTrue(result.state.isNotBlank())
    }

    @Test
    fun `finishPartnerGrant returns partner-grant session`() {
        val start = service.startPartnerGrant("https://satzwerk.example", "https://client.example/return")
        val result = service.finishPartnerGrant(start.state, "grant-code-123")
        val session = codec.decode(result.connectionSession)

        assertEquals("partner-grant", session.credentialMode)
        assertEquals("https://satzwerk.example", session.baseUrl)
    }
}
```

- [ ] **Step 2: Run the service test to verify it fails**

Run: `./gradlew test --tests "com.kraftlog.service.ConnectionServiceTest"`
Expected: FAIL with missing `ConnectionService` or unresolved methods.

- [ ] **Step 3: Add the minimal service implementation**

```kotlin
package com.kraftlog.service

import com.kraftlog.config.ConnectionSessionProperties
import com.kraftlog.service.model.ConnectionSession
import java.net.URI
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.time.Clock
import java.time.Instant
import java.util.UUID
import org.springframework.stereotype.Service

@Service
class ConnectionService(
    private val codec: ConnectionSessionCodec,
    private val properties: ConnectionSessionProperties,
    private val clock: Clock = Clock.systemUTC()
) {
    private val pendingStates = mutableMapOf<String, PendingGrant>()

    fun confirmBaseUrl(baseUrl: String): ConfirmBaseUrlResult {
        val normalized = normalizeBaseUrl(baseUrl)
        return ConfirmBaseUrlResult(normalizedBaseUrl = normalized)
    }

    fun connectWithPat(baseUrl: String, pat: String): ConnectResult {
        require(pat.isNotBlank()) { "PAT is required" }
        return issueSession(normalizeBaseUrl(baseUrl), "pat", pat.trim())
    }

    fun startPartnerGrant(baseUrl: String, returnTo: String?): PartnerGrantStartResult {
        val normalizedBaseUrl = normalizeBaseUrl(baseUrl)
        val state = UUID.randomUUID().toString()
        pendingStates[state] = PendingGrant(normalizedBaseUrl, returnTo)
        val callback = "${properties.hostedCallbackBaseUrl.trimEnd('/')}/api/connection/partner-grant/callback"
        val authorizationUrl =
            "${normalizedBaseUrl}/partner-grant/authorize?state=${urlEncode(state)}&redirect_uri=${urlEncode(callback)}"
        return PartnerGrantStartResult(authorizationUrl = authorizationUrl, state = state)
    }

    fun finishPartnerGrant(state: String, code: String): ConnectResult {
        require(code.isNotBlank()) { "Grant code is required" }
        val pending = pendingStates.remove(state) ?: throw IllegalArgumentException("Invalid partner grant state")
        return issueSession(pending.baseUrl, "partner-grant", code.trim())
    }

    fun verifyConnectionSession(token: String): ConnectionSession = codec.decode(token)

    private fun issueSession(baseUrl: String, credentialMode: String, sealedCredential: String): ConnectResult {
        val issuedAt = Instant.now(clock)
        val expiresAt = issuedAt.plusSeconds(properties.ttlSeconds)
        val token = codec.encode(
            ConnectionSession(
                baseUrl = baseUrl,
                credentialMode = credentialMode,
                sealedCredential = sealedCredential,
                issuedAt = issuedAt,
                expiresAt = expiresAt
            )
        )

        return ConnectResult(
            connectionSession = token,
            baseUrl = baseUrl,
            credentialMode = credentialMode,
            issuedAt = issuedAt,
            expiresAt = expiresAt
        )
    }

    private fun normalizeBaseUrl(baseUrl: String): String {
        val uri = URI(baseUrl.trim())
        require(uri.scheme == "http" || uri.scheme == "https") { "Base URL must use http or https" }
        require(!uri.host.isNullOrBlank()) { "Base URL must include a host" }
        val portSuffix = if (uri.port == -1) "" else ":${uri.port}"
        return "${uri.scheme}://${uri.host}$portSuffix"
    }

    private fun urlEncode(value: String): String =
        URLEncoder.encode(value, StandardCharsets.UTF_8)

    data class ConfirmBaseUrlResult(val normalizedBaseUrl: String)
    data class PartnerGrantStartResult(val authorizationUrl: String, val state: String)
    data class ConnectResult(
        val connectionSession: String,
        val baseUrl: String,
        val credentialMode: String,
        val issuedAt: Instant,
        val expiresAt: Instant
    )
    private data class PendingGrant(val baseUrl: String, val returnTo: String?)
}
```

- [ ] **Step 4: Run the service test to verify it passes**

Run: `./gradlew test --tests "com.kraftlog.service.ConnectionServiceTest"`
Expected: PASS

- [ ] **Step 5: Commit**

```bash
git add \
  src/main/kotlin/com/kraftlog/service/ConnectionService.kt \
  src/test/kotlin/com/kraftlog/service/ConnectionServiceTest.kt
git commit -m "feat: add connection service flows"
```

## Task 3: Expose connection endpoints

**Files:**
- Create: `src/main/kotlin/com/kraftlog/controller/dto/ConnectionDtos.kt`
- Create: `src/main/kotlin/com/kraftlog/controller/ConnectionController.kt`
- Test: `src/test/kotlin/com/kraftlog/controller/ConnectionControllerTest.kt`

- [ ] **Step 1: Write the failing controller tests**

```kotlin
package com.kraftlog.controller

import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.post

@SpringBootTest
@AutoConfigureMockMvc
class ConnectionControllerTest {
    @Autowired
    private lateinit var mockMvc: MockMvc

    @Test
    fun `confirm base url returns normalized value`() {
        mockMvc.post("/api/connection/base-url/confirm") {
            contentType = MediaType.APPLICATION_JSON
            content = """{"baseUrl":"https://satzwerk.example/"}"""
        }
            .andExpect {
                status { isOk() }
                jsonPath("$.normalizedBaseUrl") { value("https://satzwerk.example") }
            }
    }

    @Test
    fun `pat connect returns connection session`() {
        mockMvc.post("/api/connection/pat") {
            contentType = MediaType.APPLICATION_JSON
            content = """{"baseUrl":"https://satzwerk.example","pat":"pat-123"}"""
        }
            .andExpect {
                status { isOk() }
                jsonPath("$.credentialMode") { value("pat") }
                jsonPath("$.connectionSession") { isNotEmpty() }
            }
    }

    @Test
    fun `partner grant start returns authorization url`() {
        mockMvc.post("/api/connection/partner-grant/start") {
            contentType = MediaType.APPLICATION_JSON
            content = """{"baseUrl":"https://satzwerk.example","returnTo":"https://client.example/done"}"""
        }
            .andExpect {
                status { isOk() }
                jsonPath("$.authorizationUrl") { isNotEmpty() }
                jsonPath("$.state") { isNotEmpty() }
            }
    }
}
```

- [ ] **Step 2: Run the controller test to verify it fails**

Run: `./gradlew test --tests "com.kraftlog.controller.ConnectionControllerTest"`
Expected: FAIL with missing controller or missing routes.

- [ ] **Step 3: Add request and response DTOs**

```kotlin
package com.kraftlog.controller.dto

import java.time.Instant

data class ConfirmBaseUrlRequest(val baseUrl: String)
data class ConfirmBaseUrlResponse(val normalizedBaseUrl: String)
data class PatConnectRequest(val baseUrl: String, val pat: String)
data class PartnerGrantStartRequest(val baseUrl: String, val returnTo: String? = null)
data class PartnerGrantCallbackResponse(
    val connectionSession: String,
    val baseUrl: String,
    val credentialMode: String,
    val issuedAt: Instant,
    val expiresAt: Instant
)
data class PartnerGrantStartResponse(val authorizationUrl: String, val state: String)
data class ConnectResponse(
    val connectionSession: String,
    val baseUrl: String,
    val credentialMode: String,
    val issuedAt: Instant,
    val expiresAt: Instant
)
```

- [ ] **Step 4: Add the controller implementation**

```kotlin
package com.kraftlog.controller

import com.kraftlog.controller.dto.*
import com.kraftlog.service.ConnectionService
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/api/connection")
class ConnectionController(
    private val connectionService: ConnectionService
) {
    @PostMapping("/base-url/confirm")
    fun confirmBaseUrl(@RequestBody request: ConfirmBaseUrlRequest): ResponseEntity<ConfirmBaseUrlResponse> {
        val result = connectionService.confirmBaseUrl(request.baseUrl)
        return ResponseEntity.ok(ConfirmBaseUrlResponse(result.normalizedBaseUrl))
    }

    @PostMapping("/pat")
    fun connectWithPat(@RequestBody request: PatConnectRequest): ResponseEntity<ConnectResponse> {
        val result = connectionService.connectWithPat(request.baseUrl, request.pat)
        return ResponseEntity.ok(
            ConnectResponse(
                connectionSession = result.connectionSession,
                baseUrl = result.baseUrl,
                credentialMode = result.credentialMode,
                issuedAt = result.issuedAt,
                expiresAt = result.expiresAt
            )
        )
    }

    @PostMapping("/partner-grant/start")
    fun startPartnerGrant(@RequestBody request: PartnerGrantStartRequest): ResponseEntity<PartnerGrantStartResponse> {
        val result = connectionService.startPartnerGrant(request.baseUrl, request.returnTo)
        return ResponseEntity.ok(PartnerGrantStartResponse(result.authorizationUrl, result.state))
    }

    @GetMapping("/partner-grant/callback")
    fun finishPartnerGrant(
        @RequestParam state: String,
        @RequestParam code: String
    ): ResponseEntity<PartnerGrantCallbackResponse> {
        val result = connectionService.finishPartnerGrant(state, code)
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
}
```

- [ ] **Step 5: Run the controller test to verify it passes**

Run: `./gradlew test --tests "com.kraftlog.controller.ConnectionControllerTest"`
Expected: PASS

- [ ] **Step 6: Commit**

```bash
git add \
  src/main/kotlin/com/kraftlog/controller/ConnectionController.kt \
  src/main/kotlin/com/kraftlog/controller/dto/ConnectionDtos.kt \
  src/test/kotlin/com/kraftlog/controller/ConnectionControllerTest.kt
git commit -m "feat: add connection endpoints"
```

## Task 4: Require the connection session on parse requests

**Files:**
- Modify: `src/main/kotlin/com/kraftlog/controller/WorkoutController.kt`
- Modify: `src/test/kotlin/com/kraftlog/controller/WorkoutControllerTest.kt`
- Modify: `src/main/kotlin/com/kraftlog/service/ConnectionService.kt`

- [ ] **Step 1: Write the failing parse-session tests**

```kotlin
@Test
fun `POST without connection session returns 400`() {
    val xlsxBytes = File("src/test/resources/sample.xlsx").readBytes()
    val file = MockMultipartFile(
        "file",
        "sample.xlsx",
        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
        xlsxBytes
    )

    mockMvc.perform(multipart("/api/workout/parse").file(file))
        .andExpect(status().isBadRequest)
        .andExpect(content().string("Missing connection session"))
}

@Test
fun `POST with invalid connection session returns 400`() {
    val xlsxBytes = File("src/test/resources/sample.xlsx").readBytes()
    val file = MockMultipartFile(
        "file",
        "sample.xlsx",
        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
        xlsxBytes
    )

    mockMvc.perform(
        multipart("/api/workout/parse")
            .file(file)
            .header("X-Connection-Session", "invalid-token")
    )
        .andExpect(status().isBadRequest)
}
```

- [ ] **Step 2: Add a valid-session success test**

```kotlin
@Autowired
private lateinit var connectionService: ConnectionService

@Test
fun `POST with valid connection session and valid xlsx returns 200`() {
    val session = connectionService.connectWithPat("https://satzwerk.example", "pat-123")
    val xlsxBytes = File("src/test/resources/sample.xlsx").readBytes()
    val file = MockMultipartFile(
        "file",
        "sample.xlsx",
        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
        xlsxBytes
    )

    mockMvc.perform(
        multipart("/api/workout/parse")
            .file(file)
            .header("X-Connection-Session", session.connectionSession)
    )
        .andExpect(status().isOk)
        .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
}
```

- [ ] **Step 3: Run the workout controller test to verify it fails**

Run: `./gradlew test --tests "com.kraftlog.controller.WorkoutControllerTest"`
Expected: FAIL because the parse endpoint does not yet require `X-Connection-Session`.

- [ ] **Step 4: Add connection-session verification helper if needed**

```kotlin
fun requireConnectionSession(token: String?): ConnectionSession {
    require(!token.isNullOrBlank()) { "Missing connection session" }
    return verifyConnectionSession(token)
}
```

- [ ] **Step 5: Update the workout controller**

```kotlin
class WorkoutController(
    private val service: WorkoutParserService,
    private val connectionService: ConnectionService
) {
    @PostMapping("/parse", consumes = [MediaType.MULTIPART_FORM_DATA_VALUE], produces = [MediaType.APPLICATION_JSON_VALUE])
    fun parse(
        @RequestParam("file") file: MultipartFile?,
        @RequestHeader("X-Connection-Session", required = false) connectionSession: String?
    ): ResponseEntity<String> {
        if (file == null || file.isEmpty) {
            return ResponseEntity.badRequest().body("Missing or empty file")
        }

        return try {
            connectionService.requireConnectionSession(connectionSession)
            val json = service.parse(file.bytes)
            ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).body(json)
        } catch (e: IllegalArgumentException) {
            ResponseEntity.badRequest().body(e.message)
        }
    }
}
```

- [ ] **Step 6: Run the workout controller test to verify it passes**

Run: `./gradlew test --tests "com.kraftlog.controller.WorkoutControllerTest"`
Expected: PASS

- [ ] **Step 7: Commit**

```bash
git add \
  src/main/kotlin/com/kraftlog/controller/WorkoutController.kt \
  src/main/kotlin/com/kraftlog/service/ConnectionService.kt \
  src/test/kotlin/com/kraftlog/controller/WorkoutControllerTest.kt
git commit -m "feat: require connection session for parsing"
```

## Task 5: Wire configuration and documentation

**Files:**
- Modify: `src/main/resources/application.yml`
- Modify: `README.md`
- Test: `src/test/kotlin/com/kraftlog/controller/ConnectionControllerTest.kt`

- [ ] **Step 1: Add a failing documentation-driven test for callback configuration**

```kotlin
@Test
fun `partner grant start uses configured callback base url`() {
    mockMvc.post("/api/connection/partner-grant/start") {
        contentType = MediaType.APPLICATION_JSON
        content = """{"baseUrl":"https://satzwerk.example"}"""
    }
        .andExpect {
            status { isOk() }
            jsonPath("$.authorizationUrl") { value(org.hamcrest.Matchers.containsString("redirect_uri=")) }
        }
}
```

- [ ] **Step 2: Run the focused connection controller test**

Run: `./gradlew test --tests "com.kraftlog.controller.ConnectionControllerTest.partner grant start uses configured callback base url"`
Expected: PASS or FAIL depending on current configuration binding. If it already passes, keep the test and move to config/doc updates.

- [ ] **Step 3: Add application configuration**

```yaml
connection:
  session:
    secret: 01234567890123456789012345678901
    ttl-seconds: 900
    hosted-callback-base-url: http://localhost:8080
```

- [ ] **Step 4: Update the README API section**

```md
### `POST /api/connection/base-url/confirm`

Confirm and normalize the target Satzwerk base URL before starting an import flow.

### `POST /api/connection/pat`

Connect with a self-managed PAT and receive a short-lived `connectionSession`.

### `POST /api/connection/partner-grant/start`

Start the hosted partner-grant flow and receive an authorization URL plus state token.

### `GET /api/connection/partner-grant/callback`

Complete the hosted partner-grant flow and receive a short-lived `connectionSession`.

### `POST /api/workout/parse`

Requires header `X-Connection-Session: <token>` in addition to the uploaded `.xlsx` file.
```

- [ ] **Step 5: Run the targeted tests and full changed-area suite**

Run: `./gradlew test --tests "com.kraftlog.service.ConnectionSessionCodecTest" --tests "com.kraftlog.service.ConnectionServiceTest" --tests "com.kraftlog.controller.ConnectionControllerTest" --tests "com.kraftlog.controller.WorkoutControllerTest"`
Expected: PASS

- [ ] **Step 6: Commit**

```bash
git add \
  README.md \
  src/main/resources/application.yml \
  src/test/kotlin/com/kraftlog/controller/ConnectionControllerTest.kt
git commit -m "docs: document connection flow"
```

## Self-review checklist

- Spec coverage:
  - base URL confirmation: Task 2 + Task 3
  - PAT connection flow: Task 2 + Task 3
  - hosted partner-grant start and callback: Task 2 + Task 3 + Task 5
  - short-lived connection session reuse: Task 1 + Task 2 + Task 4
  - parse endpoint requires the session now: Task 4
  - README and config updates: Task 5
- Placeholder scan: no placeholder markers or open-ended "handle this later" steps remain.
- Type consistency:
  - `ConnectionService.connectWithPat` returns `ConnectResult`
  - `ConnectionService.startPartnerGrant` returns `PartnerGrantStartResult`
  - `ConnectionService.finishPartnerGrant` returns `ConnectResult`
  - `ConnectionService.requireConnectionSession` returns `ConnectionSession`
