rootProject.name = "kraft-log-parser"

// Use a composite build to avoid the slf4j-nop conflict embedded in the shadow jar.
// Locally: defaults to the sibling path. In CI/Docker: set WORKOUT_PARSER_PATH env var.
val workoutParserPath = System.getenv("WORKOUT_PARSER_PATH") ?: "../WorkoutParser/workout-parser"

includeBuild(workoutParserPath) {
    dependencySubstitution {
        substitute(module("com.workoutparser:workout-parser")).using(project(":"))
    }
}
