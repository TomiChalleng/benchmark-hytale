package io.github.tomichalleng.benchmark.orchestrator.execution;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The exact command line used to start a server for one run. */
class ServerCommandTest {

    private static final Path RUN_DIR = Path.of("/results/A-1");
    private static final String JAVA = Path.of(System.getProperty("java.home"), "bin", "java").toString();

    @Test
    void commandWithoutHyinit() {
        var configuration = new Configuration("vanilla", Path.of("/hytale/HytaleServer.jar"), Path.of("/hytale/Assets.zip"),
                List.of(), List.of(), null, List.of("-Xms4G", "-Xmx4G"));
        assertEquals(List.of(
                JAVA, "-Xms4G", "-Xmx4G",
                "-Dbenchmark.config=/results/A-1/benchmark-agent.json",
                "-jar", "/hytale/HytaleServer.jar",
                "--assets", "/hytale/Assets.zip",
                "--auth-mode", "offline",
                "--bind", "127.0.0.1:5521",
                "--universe", "/results/A-1/universe",
                "--disable-file-watcher"),
                ServerCommand.build(configuration, RUN_DIR, 5521));
    }

    @Test
    void commandWithHyinitAndEarlyMods() {
        var configuration = new Configuration("patched", Path.of("/hytale/HytaleServer.jar"), Path.of("/hytale/Assets.zip"),
                List.of(), List.of(Path.of("/mods/Refixes.jar")), Path.of("/hytale/Hyinit-0.2.1.jar"), List.of());
        assertEquals(List.of(
                JAVA,
                "-Dbenchmark.config=/results/A-1/benchmark-agent.json",
                "-jar", "/hytale/Hyinit-0.2.1.jar",
                "--assets", "/hytale/Assets.zip",
                "--auth-mode", "offline",
                "--bind", "127.0.0.1:5521",
                "--universe", "/results/A-1/universe",
                "--disable-file-watcher",
                "--accept-early-plugins"),
                ServerCommand.build(configuration, RUN_DIR, 5521));
    }
}
