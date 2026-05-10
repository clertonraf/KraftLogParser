# KraftLogParser

A Kotlin/Spring Boot REST API that parses KraftLog workout spreadsheets (`.xlsx`) and returns a structured JSON representation.

Built on top of [workout-parser-lt](https://github.com/clertonraf/workout-parser-lt).

## Features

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

### `POST /api/workout/parse`

Upload a KraftLog `.xlsx` file and receive the parsed workout plan.

**Request**

```
Content-Type: multipart/form-data
Field: file  (.xlsx)
```

**Example with curl**

```bash
curl -F "file=@workout.xlsx" http://localhost:8080/api/workout/parse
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

**Response `400 Bad Request`** — file is missing, empty, or not a valid `.xlsx`.

## Running with Docker

```bash
docker compose up
```

This pulls `ghcr.io/clertonraf/kraftlogparser:latest` and exposes the API on port **8080**.

Or pull the image directly:

```bash
docker pull ghcr.io/clertonraf/kraftlogparser:latest
docker run -p 8080:8080 ghcr.io/clertonraf/kraftlogparser:latest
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
