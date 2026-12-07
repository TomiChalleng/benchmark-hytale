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
    private static final String WORLD_CONFIG = "worlds/default/config.json";

    private final Path workRoot;
    private final CommandFactory commands;
    private final ActiveServer server = new ActiveServer();

    /**
     * @param workRoot where the server runs, for example {@code results}; its {@code server.log} stays there
     * @param commands builds the command that starts the server
     */
    public WorldPreparer(Path workRoot, CommandFactory commands) {
        this.workRoot = workRoot.toAbsolutePath().normalize();
        this.commands = commands;
    }

    /**
     * @return the absolute path of the new world
     * @throws FileAlreadyExistsException if {@code output} exists (before any server starts)
     * @throws RunFailedException         if the server fails; nothing is written to {@code output}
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
        Path config = newUniverse.resolve(WORLD_CONFIG);
        Files.createDirectories(config.getParent());
        Files.writeString(config, JsonFormat.writeWorldConfig(scenario.seed(), scenario.worldSettings()));

        PlannedRun run = new PlannedRun("A", 1);
        Path runDir = RunDirectory.prepare(dir, run, configuration, newUniverse, agentJar, scenario, "prepare");
        List<String> command = commands.build(configuration, runDir, QuickRunner.freeUdpPort());
        try (ServerProcess process = server.launch(command, runDir)) {
            checkResult(run, runDir, process.awaitResult(LIMIT));
        } finally {
            server.finished();
        }

        Files.createDirectories(target.getParent());
        FileTrees.copy(runDir.resolve("universe"), target);
        FileTrees.delete(runDir.resolve("universe"));
        FileTrees.delete(runDir.resolve("mods"));
        FileTrees.delete(newUniverse);
        return target;
    }

    /** Stops the server, if one is running, and makes sure no other one starts (Ctrl+C). */
    public void stop() {
        server.stop();
    }

    private static void checkResult(PlannedRun run, Path runDir, Path resultFile) throws RunFailedException, IOException {
        Path log = runDir.resolve("server.log");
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
