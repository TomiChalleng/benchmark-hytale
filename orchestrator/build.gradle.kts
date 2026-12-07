// The `bench` command-line tool: launches the servers, compares the runs and writes the report.
plugins {
    application
}

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(25)
    }
}

dependencies {
    implementation(project(":format"))

    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.launcher)
}

application {
    mainClass = "io.github.tomichalleng.benchmark.orchestrator.Main"
    applicationName = "bench"
}

tasks.test {
    useJUnitPlatform()
}
