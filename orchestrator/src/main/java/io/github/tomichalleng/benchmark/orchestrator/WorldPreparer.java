package io.github.tomichalleng.benchmark.orchestrator;

import io.github.tomichalleng.benchmark.format.InvalidFormatException;
import io.github.tomichalleng.benchmark.format.JsonFormat;
import io.github.tomichalleng.benchmark.format.RunResult;
import io.github.tomichalleng.benchmark.format.Scenario;
import io.github.tomichalleng.benchmark.orchestrator.execution.Configuration;
import io.github.tomichalleng.benchmark.orchestrator.execution.FileTrees;
import io.github.tomichalleng.benchmark.orchestrator.execution.PlannedRun;
import io.github.tomichalleng.benchmark.orchestrator.execution.RunDirectory;
import io.github.tomichalleng.benchmark.orchestrator.execution.RunFailedException;
import io.github.tomichalleng.benchmark.orchestrator.execution.ServerProcess;
import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Creates a scenario's reference world ({@code bench prepare-world}): a new universe
 * with only the world's {@code config.json} (seed and world settings), booted once
 * with configuration A in prepare mode, and copied to the output when the server is done.
 */
public final class WorldPreparer {

    /** The first boot generates the spawn area, which takes longer than a normal boot. */
    private static final Duration LIMIT = Duration.ofMinutes(10);
    /** After result.json, the server saves the new world while it shuts down: give it time. */
    private static final Duration EXIT_GRACE = Duration.ofMinutes(2);

    private final Path workRoot;
    private final CommandFactory commands;
    private final Duration exitGrace;
    private final ActiveServer server = new ActiveServer();

    /**
     * @param workRoot where the server runs, for example {@code results}; its {@code server.log} stays there
     * @param commands builds the command that starts the server
     */
    public WorldPreparer(Path workRoot, CommandFactory commands) {
        this(workRoot, commands, EXIT_GRACE);
    }

    /** With a shorter grace period, for the tests. */
    WorldPreparer(Path workRoot, CommandFactory commands, Duration exitGrace) {
        this.workRoot = workRoot.toAbsolutePath().normalize();
        this.commands = commands;
        this.exitGrace = exitGrace;
    }

    /**
     * @return the absolute path of the new world
     * @throws FileAlreadyExistsException if {@code output} exists (before any server starts)
     * @throws RunFailedException         if the server fails or does not exit cleanly by itself;
     *                                    nothing is written to {@code output}
     * @throws IllegalArgumentException   if the saved world is not the scenario's; nothing is written to {@code output}
     */
    public Path prepare(Scenario scenario, Configuration configuration, Path agentJar, Path output)
            throws RunFailedException, IOException {
        Path target = output.toAbsolutePath().normalize();
        if (Files.exists(target)) {
            throw new FileAlreadyExistsException(target.toString(), null,
                    "the world already exists; delete it first to prepare it again");
        }
        if (!Files.isRegularFile(agentJar)) {
            throw new NoSuchFileException(agentJar.toString(), null,
                    "agent JAR not found; build it with './gradlew :agent:shadowJar'");
        }
        server.checkNotStopped();

        Files.createDirectories(workRoot);
        Path dir = Files.createDirectory(workRoot.resolve(
                LocalDateTime.now().format(QuickRunner.DIRECTORY_TIME) + "-prepare-" + scenario.name()));
        // A universe with only the world's configuration: the server creates the rest.
        Path newUniverse = dir.resolve("new-universe");
        Path config = newUniverse.resolve(ReferenceWorlds.WORLD_CONFIG);
        Files.createDirectories(config.getParent());
        Files.writeString(config, JsonFormat.writeWorldConfig(scenario.seed(), scenario.worldSettings()));

        PlannedRun run = new PlannedRun("A", 1);
        Path runDir = RunDirectory.prepare(dir, run, configuration, newUniverse, agentJar, scenario, "prepare");
        List<String> command = commands.build(configuration, runDir, QuickRunner.freeUdpPort());
        Path log = runDir.resolve("server.log");
        try (ServerProcess process = server.launch(command, runDir)) {
            Path resultFile = process.awaitResult(LIMIT, exitGrace);
            // The world is saved during shutdown: it is only complete if the server ended by itself, cleanly.
            var exitCode = process.exitCode();
            if (exitCode.isEmpty()) {
                throw new RunFailedException(run.name(), log, "the server did not exit by itself within "
                        + exitGrace.toSeconds() + " s after writing result.json, so the world may not be fully saved");
            }
            if (exitCode.getAsInt() != 0) {
                throw new RunFailedException(run.name(), log, "the server exited with code " + exitCode.getAsInt());
            }
            checkResult(run, log, resultFile);
        } finally {
            server.finished();
        }

        // The server rewrites config.json when it saves the world: check what it kept.
        Path universe = runDir.resolve("universe");
        List<String> mismatches = ReferenceWorlds.mismatches(universe, scenario);
        if (!mismatches.isEmpty()) {
            throw new IllegalArgumentException("the server did not keep the scenario's world settings: "
                    + String.join("; ", mismatches) + " (see " + log + ")");
        }

        copyAtomically(universe, target);
        FileTrees.delete(universe);
        FileTrees.delete(runDir.resolve("mods"));
        FileTrees.delete(newUniverse);
        return target;
    }

    /** Stops the server, if one is running, and makes sure no other one starts (Ctrl+C). */
    public void stop() {
        server.stop();
    }

    /**
     * Copies to {@code <target>.partial} and then renames it, so {@code target} appears
     * complete or not at all. On failure the partial copy is deleted.
     */
    private static void copyAtomically(Path source, Path target) throws IOException {
        Path partial = target.resolveSibling(target.getFileName() + ".partial");
        Files.createDirectories(target.getParent());
        if (Files.exists(partial)) {
            FileTrees.delete(partial); // left by an earlier attempt that was interrupted
        }
        try {
            FileTrees.copy(source, partial);
            Files.move(partial, target, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException | RuntimeException e) {
            if (Files.exists(partial)) {
                FileTrees.delete(partial);
            }
            throw e;
        }
    }

    private static void checkResult(PlannedRun run, Path log, Path resultFile) throws RunFailedException, IOException {
        RunResult result;
        try {
            result = JsonFormat.readResult(Files.readString(resultFile));
        } catch (InvalidFormatException e) {
            throw new RunFailedException(run.name(), log, "result.json is not valid: " + e.getMessage());
        }
        if (result.error() != null) {
            throw new RunFailedException(run.name(), log, "the agent reported an error: " + result.error());
        }
    }
}
