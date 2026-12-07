// Hytale plugin that is loaded inside the server, runs the scenario and measures.
plugins {
    java
    alias(libs.plugins.shadow)
}

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(25)
    }
}

val serverJar = providers.gradleProperty("hytale.serverJar").get()

dependencies {
    implementation(project(":format"))
    // compileOnly: we compile against the server, but it does not go into our JAR.
    compileOnly(files(serverJar))

    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.launcher)
}

tasks.shadowJar {
    archiveFileName = "benchmark-agent.jar"
    // Jackson goes inside our JAR under another package name, so it cannot clash
    // with another copy of Jackson in the server or in another mod.
    relocate("com.fasterxml.jackson", "io.github.tomichalleng.benchmark.agent.libs.jackson")
}

tasks.build {
    dependsOn(tasks.shadowJar)
}

tasks.test {
    useJUnitPlatform()
}
