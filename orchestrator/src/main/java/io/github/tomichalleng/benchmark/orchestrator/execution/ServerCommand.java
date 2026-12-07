package io.github.tomichalleng.benchmark.orchestrator.execution;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Builds the command line that starts a Hytale server for one run. */
public final class ServerCommand {

    /** The {@code java} of the JVM running the orchestrator (Java 25, like the server needs). */
    static final Path JAVA = Path.of(System.getProperty("java.home"), "bin", "java");

    private ServerCommand() {
    }

    public static List<String> build(Configuration configuration, Path runDir, int port) {
        List<String> command = new ArrayList<>();
        command.add(JAVA.toString());
        command.addAll(configuration.jvmArgs());
        command.add("-Dbenchmark.config=" + runDir.resolve(RunDirectory.AGENT_CONFIG_NAME));
        command.add("-jar");
        Path jar = configuration.hyinitJar() != null ? configuration.hyinitJar() : configuration.serverJar();
        command.add(jar.toString());
        command.add("--assets");
        command.add(configuration.assets().toString());
        command.add("--auth-mode");
        command.add("offline");
        command.add("--bind");
        command.add("127.0.0.1:" + port);
        command.add("--universe");
        command.add(runDir.resolve("universe").toString());
        // File watching is not needed during a benchmark and could add noise.
        command.add("--disable-file-watcher");
        if (!configuration.earlyMods().isEmpty()) {
            command.add("--accept-early-plugins");
        }
        return List.copyOf(command);
    }
}
