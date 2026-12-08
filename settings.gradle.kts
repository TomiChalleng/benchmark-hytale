rootProject.name = "benchmark-hytale"

dependencyResolutionManagement {
    repositories {
        mavenCentral()
    }
}

include("format", "orchestrator")

// The agent compiles against HytaleServer.jar, which is not in this repository:
// Hypixel's license does not allow redistributing it. Each developer points to
// their own copy in ~/.gradle/gradle.properties with the line
//     hytale.serverJar=/path/to/HytaleServer.jar
if (providers.gradleProperty("hytale.serverJar").isPresent) {
    include("agent", "spike")
} else {
    println("WARNING: agent skipped: hytale.serverJar is not set in ~/.gradle/gradle.properties")
}
