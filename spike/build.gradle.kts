// Throwaway spike: can a plugin add fake players that load chunks and receive packets?
// Not part of the benchmark; this branch is deleted once its findings are written down.
plugins {
    java
}

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(25)
    }
}

val serverJar = providers.gradleProperty("hytale.serverJar").get()

dependencies {
    compileOnly(files(serverJar))
}

tasks.jar {
    archiveFileName = "spike-fake-players.jar"
}
