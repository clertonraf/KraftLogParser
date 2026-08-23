# KraftLogParser

A Kotlin/Spring Boot REST API that parses KraftLog workout spreadsheets (`.xlsx`) and returns a structured JSON representation.

Built on top of [workout-parser-lt](https://github.com/clertonraf/workout-parser-lt).

## Features

- Connection session flow for Satzwerk credentials
- `POST /api/workout/parse` — upload a `.xlsx` workout plan and receive JSON
- Interactive Swagger UI for browser-based testing
- Docker image published to GitHub Container Registry
- CI/CD via GitHub Actions on every push to `main`

## Requirements

- Java 21+
- Gradle 8.10+ (or use the included wrapper)

## Local development setup

`workout-parser-lt` is distributed via GitHub Packages. GitHub Packages requires authentication even for public packages. You have two options:

### Option A — GitHub Personal Access Token (recommended for ongoing development)

1. Create a [Personal Access Token](https://github.com/settings/tokens) with the `read:packages` scope.
2. Add it to `~/.gradle/gradle.properties`:

```properties
gpr.user=<your-github-username>
gpr.key=<your-PAT>
```

### Option B — Publish to local Maven once

If you already have [workout-parser-lt](https://github.com/clertonraf/workout-parser-lt) cloned locally:

```bash
cd workout-parser-lt
./gradlew publishToMavenLocal
```

The local Maven cache (`~/.m2`) is checked first, so no token is needed after that.

---

## Application configuration

Set these environment variables before starting the API:

| Variable | Required | Default | Purpose |
|----------|----------|---------|---------|
| `CONNECTION_SESSION_SECRET` | Yes | None | Signing secret for connection sessions. Must be at least 32 characters. |
| `CONNECTION_SESSION_TTL_SECONDS` | No | `900` | Connection session lifetime in seconds. |
| `CONNECTION_SESSION_HOSTED_CALLBACK_BASE_URL` | No | `http://localhost:8080` | Public origin used to build the hosted partner-grant callback URL. |

`POST /api/connection/partner-grant/start` uses `CONNECTION_SESSION_HOSTED_CALLBACK_BASE_URL` to build the `redirect_uri` that Satzwerk calls back.

## Running locally

```bash
./gradlew bootRun
```

The API starts on port **8080**.

| URL | Description |
|-----|-------------|
| `http://localhost:8080/swagger-ui.html` | Swagger UI |
| `http://localhost:8080/api-docs` | OpenAPI JSON spec |

## API

The connection endpoints return JSON on success, except the hosted partner-grant callback, which returns an HTML handoff page. Invalid input still returns plain-text `400 Bad Request`.

### `POST /api/connection/base-url/confirm`

Validate and normalize the target Satzwerk origin before opening a connection session.

**Request body**

```json
{
  "baseUrl": "https://satzwerk.example/"
}
```

**Response `200 OK`**

```json
{
  "normalizedBaseUrl": "https://satzwerk.example"
}
```

### `POST /api/connection/pat`

Create a short-lived connection session from a Satzwerk Personal Access Token.

**Request body**

```json
{
  "baseUrl": "https://satzwerk.example",
  "pat": "pat-123"
}
```

**Response `200 OK`**

```json
{
  "connectionSession": "<signed-session-token>",
  "baseUrl": "https://satzwerk.example",
  "credentialMode": "pat",
  "issuedAt": "2026-08-23T12:00:00Z",
  "expiresAt": "2026-08-23T12:15:00Z"
}
```

### `POST /api/connection/partner-grant/start`

Start the hosted partner-grant flow.

**Request body**

```json
{
  "baseUrl": "https://satzwerk.example",
  "returnTo": "https://importer.example/connection/complete"
}
```

`returnTo` must be an absolute `http` or `https` client URL. The response includes an authorization URL whose `redirect_uri` points at this service's callback endpoint, built from `CONNECTION_SESSION_HOSTED_CALLBACK_BASE_URL`. The returned `state` is a short-lived encrypted token; the server does not keep pending hosted-flow state in memory.

**Response `200 OK`**

```json
{
  "authorizationUrl": "https://satzwerk.example/partner-grant/authorize?state=<state>&redirect_uri=https%3A%2F%2Flocalhost%3A8080%2Fapi%2Fconnection%2Fpartner-grant%2Fcallback",
  "state": "<state>"
}
```

### `POST /api/connection/partner-grant/callback`

Finish the hosted partner-grant flow by POSTing `state` and `partnerGrantCredential` in the request body. The callback must provide reusable partner-grant credential material, not a one-time authorization code.

**Request body**

```json
{
  "state": "<state>",
  "partnerGrantCredential": "<partner-grant-credential>"
}
```

**Response `200 OK`**

Returns an HTML page with `Cache-Control: no-store` / `Pragma: no-cache` style headers. The page auto-submits a `POST` form back to `returnTo` with a hidden `connectionSession` field, so the external importer receives the bearer token in the request body instead of a URL.

### `POST /api/workout/parse`

Upload a KraftLog `.xlsx` file and receive the parsed workout plan.

**Request**

```
Content-Type: multipart/form-data
Header: X-Connection-Session: <connection-session>
Field: file  (.xlsx)
```

**Example with curl**

```bash
curl \
  -H "X-Connection-Session: <connection-session>" \
  -F "file=@workout.xlsx" \
  http://localhost:8080/api/workout/parse
```

**Response `200 OK`**

```json
{
    "rest_interval": [60, 120],
    "workouts": [
        {
            "name": "Treino A",
            "body_parts": ["Dorsal", "Bíceps"],
            "exercises": [
                {
                    "exercise": "Puxada Vertical Com Triângulo",
                    "advanced_technique": "",
                    "sets": 4,
                    "reps": 10
                }
            ]
        }
    ]
}
```

| Field | Type | Description |
|-------|------|-------------|
| `rest_interval` | `[int, int]` | Rest interval in seconds `[min, max]` |
| `name` | `string` | Workout identifier (e.g. `"Treino A"`) |
| `body_parts` | `string[]` | Muscle groups targeted |
| `exercise` | `string` | Exercise name |
| `advanced_technique` | `string` | Advanced technique or empty string |
| `sets` | `int` | Number of sets |
| `reps` | `int \| string` | Number of reps, or `"F"` for failure |

**Response `400 Bad Request`** — connection session is missing or invalid, or the file is missing, empty, or not a valid `.xlsx`.

## Running with Docker

```bash
export CONNECTION_SESSION_SECRET=change-me-to-a-secret-with-at-least-32-characters
docker compose up
```

This pulls `ghcr.io/clertonraf/kraftlogparser:latest` and exposes the API on port **8080**.

Or pull the image directly:

```bash
docker pull ghcr.io/clertonraf/kraftlogparser:latest
docker run \
  -e CONNECTION_SESSION_SECRET="$CONNECTION_SESSION_SECRET" \
  -p 8080:8080 \
  ghcr.io/clertonraf/kraftlogparser:latest
```

## Building the Docker image locally

Requires a GitHub token with `read:packages` scope:

```bash
docker build \
  --build-arg GITHUB_ACTOR=<your-username> \
  --build-arg GITHUB_TOKEN=<your-PAT> \
  -t kraftlogparser .
```

## Running tests

```bash
./gradlew test
```

Test reports are generated at `build/reports/tests/test/index.html`.

## CI/CD

GitHub Actions workflow (`.github/workflows/main.yml`):

| Event | Jobs |
|-------|------|
| Push / PR to `main` | Run tests |
| Push to `main` | Build & push Docker image to `ghcr.io` |

The Docker image is tagged as both `latest` and the short commit SHA.

## Tech stack

| Layer | Technology |
|-------|-----------|
| Language | Kotlin 1.9 |
| Framework | Spring Boot 3.3 |
| Build | Gradle 8.10 (Kotlin DSL) |
| Parser | [workout-parser-lt](https://github.com/clertonraf/workout-parser-lt) v1.0.1 |
| API docs | springdoc-openapi 2.6 (Swagger UI) |
| Testing | JUnit 5, MockMvc |
| Container | Docker (eclipse-temurin:21-jre-alpine) |
| Registry | GitHub Container Registry (`ghcr.io`) |
