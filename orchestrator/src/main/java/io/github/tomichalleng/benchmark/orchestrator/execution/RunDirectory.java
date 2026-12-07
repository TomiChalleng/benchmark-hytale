package io.github.tomichalleng.benchmark.orchestrator.execution;

import io.github.tomichalleng.benchmark.format.JsonFormat;
import io.github.tomichalleng.benchmark.format.RunConfig;
import io.github.tomichalleng.benchmark.format.Scenario;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Prepares a fresh directory for one run:
 * <pre>
 * &lt;results&gt;/A-1/
 *   universe/              copy of the reference world
 *   mods/                  benchmark-agent.jar + the configuration's mods
 *   earlyplugins/          the configuration's early mods (only if there are any)
 *   benchmark-agent.json   what the agent must do
 * </pre>
 * The server runs with this directory as its working directory, because it looks
 * for {@code mods/} and {@code earlyplugins/} relative to it (decision 0002, Q9).
 */
public final class RunDirectory {

    /** Name the agent JAR always gets inside {@code mods/}. */
    public static final String AGENT_JAR_NAME = "benchmark-agent.jar";
    /** Name of the file with the agent's instructions. */
    public static final String AGENT_CONFIG_NAME = "benchmark-agent.json";

    private RunDirectory() {
    }

    /**
     * @param resultsRoot    the directory of this comparison's results
     * @param run            the run to prepare
     * @param configuration  side A or B
     * @param referenceWorld the universe folder that is copied
     * @param agentJar       the agent JAR to install
     * @param scenario       the scenario the agent must run
     * @param mode           {@code measure} or {@code prepare}
     * @return the run's directory
     * @throws IOException also if the directory already exists: a run never reuses a directory
     */
    public static Path prepare(Path resultsRoot, PlannedRun run, Configuration configuration, Path referenceWorld,
            Path agentJar, Scenario scenario, String mode) throws IOException {
        Files.createDirectories(resultsRoot);
        Path runDir = resultsRoot.resolve(run.name());
        Files.createDirectory(runDir); // fails with FileAlreadyExistsException if it exists

        FileTrees.copy(referenceWorld, runDir.resolve("universe"));

        Path mods = Files.createDirectory(runDir.resolve("mods"));
        Files.copy(agentJar, mods.resolve(AGENT_JAR_NAME));
        copyInto(configuration.mods(), mods);

        if (!configuration.earlyMods().isEmpty()) {
            copyInto(configuration.earlyMods(), Files.createDirectory(runDir.resolve("earlyplugins")));
        }

        var config = new RunConfig(scenario, runDir.resolve("result.json").toString(), mode);
        Files.writeString(runDir.resolve(AGENT_CONFIG_NAME), JsonFormat.write(config));
        return runDir;
    }

    private static void copyInto(List<Path> files, Path folder) throws IOException {
        for (Path file : files) {
            Files.copy(file, folder.resolve(file.getFileName()));
        }
    }
}
