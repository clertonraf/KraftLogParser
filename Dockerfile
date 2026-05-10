# Build stage
FROM gradle:8.10-jdk21-alpine AS build
WORKDIR /app

RUN apk add --no-cache git && \
    git clone --depth 1 https://github.com/clertonraf/workout-parser-lt.git /workout-parser-lt

ENV WORKOUT_PARSER_PATH=/workout-parser-lt

COPY settings.gradle.kts build.gradle.kts ./
COPY src ./src

RUN gradle bootJar --no-daemon -q

# Runtime stage
FROM eclipse-temurin:21-jre-alpine
WORKDIR /app

COPY --from=build /app/build/libs/*.jar app.jar

EXPOSE 8080

ENTRYPOINT ["java", "-jar", "app.jar"]
