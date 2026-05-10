# AGENTS.md

This file gives AI coding agents the context needed to work effectively on KraftLogParser.

## Project overview

KraftLogParser is a Kotlin/Spring Boot REST API that accepts a `.xlsx` workout spreadsheet and returns a structured JSON workout plan. It wraps the [workout-parser-lt](https://github.com/clertonraf/workout-parser-lt) library.

**One endpoint:**
```
POST /api/workout/parse   multipart/form-data, field: file (.xlsx)
→ 200 application/json
→ 400 Bad Request
```

## Repository layout

```
src/
  main/kotlin/com/kraftlog/
    KraftLogApplication.kt          # Spring Boot entry point
    controller/WorkoutController.kt # REST endpoint
    service/WorkoutParserService.kt # Wraps XlsxParser + JsonWriter
  main/resources/
    application.yml                 # Port 8080, springdoc paths
  test/kotlin/com/kraftlog/
    controller/WorkoutControllerTest.kt   # MockMvc integration tests
    service/WorkoutParserServiceTest.kt   # Spring context service tests
  test/resources/
    sample.xlsx                     # Real xlsx fixture used in tests
.github/workflows/main.yml          # CI: test on PR, build+push image on main
Dockerfile                          # Multi-stage: gradle build → JRE runtime
docker-compose.yml                  # Pulls ghcr.io/clertonraf/kraftlogparser:latest
```

## Build & test commands

```bash
# Run all tests
./gradlew test

# Build the fat jar
./gradlew bootJar

# Run the application locally
./gradlew bootRun

# Full check (compile + test)
./gradlew build
```

Test reports: `build/reports/tests/test/index.html`

## Local dependency setup

`workout-parser-lt` is on GitHub Packages, which requires authentication even for public packages. Pick one:

**Option A — Personal Access Token**
Add to `~/.gradle/gradle.properties`:
```properties
gpr.user=<github-username>
gpr.key=<PAT with read:packages scope>
```

**Option B — Local Maven cache (one-time)**
```bash
cd ../workout-parser-lt   # or wherever you have it cloned
./gradlew publishToMavenLocal
```
`mavenLocal()` is listed first in `build.gradle.kts`, so it takes priority.

## Key dependencies

| Dependency | Version | Purpose |
|------------|---------|---------|
| Spring Boot | 3.3.4 | Web framework |
| workout-parser-lt | 1.0.1 | xlsx → `WorkoutPlan` parsing |
| springdoc-openapi | 2.6.0 | Swagger UI at `/swagger-ui.html` |
| kotlin-reflect | 1.9.25 | Required by Spring Boot Kotlin |

**Important:** `slf4j-nop` is excluded from `workout-parser-lt` — it is bundled for CLI use in that library but conflicts with Spring Boot's Logback. Do not remove the `exclude` block in `build.gradle.kts`.

## Coding conventions

- **TDD**: write tests before implementation. Tests live in the mirror package under `src/test/`.
- **SOLID / YAGNI**: keep `WorkoutParserService` focused on parsing only; keep `WorkoutController` focused on HTTP only.
- **No authentication** is implemented — do not add Spring Security unless explicitly requested.
- Use `ResponseEntity<String>` for the controller return type; the JSON is serialised by `JsonWriter` (not by Jackson's `@ResponseBody` auto-serialisation).
- Error responses are plain-text strings with HTTP 400.

## Adding a new feature — checklist

1. Write a failing test in the appropriate `*Test.kt` file.
2. Implement the minimum code to make it pass.
3. Run `./gradlew test` — all tests must be green before committing.
4. Commit with a descriptive message and the Co-authored-by trailer:
   ```
   Co-authored-by: Copilot <223556219+Copilot@users.noreply.github.com>
   ```

## CI/CD

| Trigger | Jobs |
|---------|------|
| Push / PR → `main` | `test` — resolves deps from GitHub Packages via `GITHUB_TOKEN` |
| Push → `main` (after test) | `build-and-push` — builds Docker image, pushes to `ghcr.io/clertonraf/kraftlogparser` tagged `latest` + short SHA |

The Docker image is built with `GITHUB_TOKEN` passed as a build-arg so Gradle inside the container can resolve GitHub Packages.

## Swagger UI

When the app is running: `http://localhost:8080/swagger-ui.html`
OpenAPI spec JSON: `http://localhost:8080/api-docs`
