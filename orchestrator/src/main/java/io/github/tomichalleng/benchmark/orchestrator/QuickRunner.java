package io.github.tomichalleng.benchmark.orchestrator;

import io.github.tomichalleng.benchmark.format.InvalidFormatException;
import io.github.tomichalleng.benchmark.format.JsonFormat;
import io.github.tomichalleng.benchmark.format.MachineConditions;
import io.github.tomichalleng.benchmark.format.RunResult;
import io.github.tomichalleng.benchmark.format.Scenario;
import io.github.tomichalleng.benchmark.orchestrator.execution.Comparison;
import io.github.tomichalleng.benchmark.orchestrator.execution.Configuration;
import io.github.tomichalleng.benchmark.orchestrator.execution.PlannedRun;
import io.github.tomichalleng.benchmark.orchestrator.execution.RunDirectory;
import io.github.tomichalleng.benchmark.orchestrator.execution.RunFailedException;
import io.github.tomichalleng.benchmark.orchestrator.execution.RunPlan;
import io.github.tomichalleng.benchmark.orchestrator.execution.ServerProcess;
import io.github.tomichalleng.benchmark.orchestrator.machine.MachineReader;
import io.github.tomichalleng.benchmark.orchestrator.machine.MachineSampler;
import io.github.tomichalleng.benchmark.orchestrator.report.MarkdownReport;
import io.github.tomichalleng.benchmark.orchestrator.report.StatisticsParameters;
import io.github.tomichalleng.benchmark.orchestrator.statistics.Bootstrap;
import io.github.tomichalleng.benchmark.orchestrator.statistics.Comparer;
import io.github.tomichalleng.benchmark.orchestrator.statistics.MetricComparison;
import io.github.tomichalleng.benchmark.orchestrator.statistics.RunRecord;
import java.io.IOException;
import java.net.DatagramSocket;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

/**
 * Runs a whole comparison: every run of the ABBA plan, one after the other, and
 * then the report.
 *
 * <pre>
 * results/2026-12-07_101500-idle/
 *   A-1/   result.json, conditions.json, server.log, benchmark-agent.json
 *   B-1/   ...
 *   report.md
 * </pre>
 *
 * If any run fails, it stops right there: the remaining runs never start and no
 * report is written, because a report with fewer runs would look valid and not be.
 */
public final class QuickRunner {

    /** Bootstrap settings; the seed is fixed so the same runs always give the same report. */
    static final int RESAMPLES = 10_000;
    static final double LEVEL = 0.95;
    static final long SEED = 42;

    private static final Duration SAMPLE_PERIOD = Duration.ofSeconds(1);
    /** Time for the server to boot and shut down, on top of warm-up and measurement. */
    private static final Duration BOOT_AND_SHUTDOWN = Duration.ofSeconds(120);
    private static final DateTimeFormatter DIRECTORY_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd_HHmmss");
    private static final String CONDITIONS = "conditions.json";
    private static final String REPORT = "report.md";

    private final Path resultsRoot;
    private final CommandFactory commands;
    private final MachineReader machine;

    // stop() is called from another thread (the shutdown hook). Both fields are only
    // read or written while holding "lock", so that thread always sees their latest values.
    private final Object lock = new Object();
    private ServerProcess active;
    private boolean stopped;

    /**
     * @param resultsRoot where each comparison gets its own directory, for example {@code results}
     * @param commands    builds the command that starts each server
     * @param machine     reads the machine conditions during each run
     */
    public QuickRunner(Path resultsRoot, CommandFactory commands, MachineReader machine) {
        // Absolute, because each server runs inside its own run directory: a relative
        // path in its command line would be resolved from there and point elsewhere.
        this.resultsRoot = resultsRoot.toAbsolutePath().normalize();
        this.commands = commands;
        this.machine = machine;
    }

    /**
     * Runs the comparison and writes its report.
     *
     * @return the comparison's directory, which contains {@code report.md}
     * @throws NoSuchFileException   if the reference world or the agent JAR does not exist (before any server starts)
     * @throws RunFailedException    if a run fails; nothing else runs and there is no report
     * @throws IllegalStateException if {@link #stop()} was already called
     */
    public Path run(Scenario scenario, Comparison comparison, Path agentJar) throws RunFailedException, IOException {
        Path world = Path.of(scenario.referenceWorld()).toAbsolutePath().normalize();
        if (!Files.isDirectory(world)) {
            throw new NoSuchFileException(world.toString(), null,
                    "reference world not found; create it with 'bench prepare-world'");
        }
        if (!Files.isRegularFile(agentJar)) {
            throw new NoSuchFileException(agentJar.toString(), null,
                    "agent JAR not found; build it with './gradlew :agent:shadowJar'");
        }
        checkNotStopped();

        Files.createDirectories(resultsRoot);
        Path dir = Files.createDirectory(
                resultsRoot.resolve(LocalDateTime.now().format(DIRECTORY_TIME) + "-" + scenario.name()));
        Duration limit = Duration.ofSeconds(scenario.warmupSeconds() + scenario.measurementSeconds())
                .plus(BOOT_AND_SHUTDOWN);

        List<PlannedRun> plan = RunPlan.abba(scenario.runsPerSide());
        for (int i = 0; i < plan.size(); i++) {
            PlannedRun run = plan.get(i);
            Configuration configuration = comparison.side(run.side());
            System.out.printf("Run %d/%d: %s (%s)%n", i + 1, plan.size(), run.name(), configuration.name());
            Instant start = Instant.now();
            execute(dir, run, configuration, world, agentJar, scenario, limit);
            System.out.printf("  done in %d s%n", Duration.between(start, Instant.now()).toSeconds());
        }

        try {
            compare(dir);
        } catch (InvalidFormatException e) {
            // We wrote every file compare() reads a moment ago: this would be a bug in the orchestrator.
            throw new IllegalStateException("could not read back the files of " + dir, e);
        }
        return dir;
    }

    /**
     * Stops the server that is running, if any, and makes sure no other one starts.
     * Called from the shutdown hook when the user presses Ctrl+C.
     */
    public void stop() {
        ServerProcess server;
        synchronized (lock) {
            stopped = true;
            server = active;
        }
        if (server != null) {
            server.close();
        }
    }

    /**
     * Writes {@code report.md} from the runs in a comparison directory ({@code bench compare}).
     * The scenario is read from {@code A-1/benchmark-agent.json}, which every comparison has.
     *
     * @return the path of {@code report.md}
     * @throws RunFailedException if a run of the plan has no valid result: a report is never made with fewer runs
     */
    public static Path compare(Path resultsDir) throws RunFailedException, IOException, InvalidFormatException {
        Path agentConfig = resultsDir.resolve("A-1").resolve(RunDirectory.AGENT_CONFIG_NAME);
        Scenario scenario = JsonFormat.readRunConfig(Files.readString(agentConfig)).scenario();

        List<RunRecord> runs = new ArrayList<>();
        for (PlannedRun run : RunPlan.abba(scenario.runsPerSide())) {
            runs.add(readRun(resultsDir, run));
        }

        boolean quickMode = scenario.mode().equals("quick");
        Comparer comparer = new Comparer(new Bootstrap(RESAMPLES, LEVEL, SEED), scenario.relativeThreshold(), quickMode);
        List<MetricComparison> metrics = comparer.compare(runs);
        var parameters = new StatisticsParameters(RESAMPLES, LEVEL, SEED, scenario.relativeThreshold(),
                scenario.runsPerSide());

        Path report = resultsDir.resolve(REPORT);
        Files.writeString(report, MarkdownReport.generate(scenario.name(), scenario.mode(), metrics, runs, parameters));
        return report;
    }

    // ---------- one run ----------

    private void execute(Path dir, PlannedRun run, Configuration configuration, Path world, Path agentJar,
            Scenario scenario, Duration limit) throws IOException, RunFailedException {
        int port = freeUdpPort();
        Path runDir = RunDirectory.prepare(dir, run, configuration, world, agentJar, scenario, "measure");
        List<String> command = commands.build(configuration, runDir, port);

        MachineConditions conditions;
        // Resources are closed in reverse order: first the server, then the sampler.
        try (MachineSampler sampler = MachineSampler.start(machine, SAMPLE_PERIOD);
                ServerProcess server = launch(command, runDir)) {
            server.awaitResult(limit);
            conditions = sampler.finish();
        } finally {
            synchronized (lock) {
                active = null;
            }
        }
        Files.writeString(runDir.resolve(CONDITIONS), JsonFormat.write(conditions));

        readRun(dir, run); // fails here if the result is unreadable or reports an error
        // The copies of the world and the mods are big and are no longer needed.
        // On failure we never get here, so they are kept for diagnosis.
        deleteTree(runDir.resolve("universe"));
        deleteTree(runDir.resolve("mods"));
    }

    /** Starts the server and records it as the active one, unless stop() came first. */
    private ServerProcess launch(List<String> command, Path runDir) throws IOException {
        synchronized (lock) {
            checkNotStopped();
            active = ServerProcess.launch(command, runDir);
            return active;
        }
    }

    private void checkNotStopped() {
        synchronized (lock) {
            if (stopped) {
                throw new IllegalStateException("the benchmark was stopped; no more servers are started");
            }
        }
    }

    /** Reads and checks what one run left behind. */
    private static RunRecord readRun(Path dir, PlannedRun run) throws RunFailedException, IOException {
        Path runDir = dir.resolve(run.name());
        Path log = runDir.resolve("server.log");
        Path resultFile = runDir.resolve("result.json");
        if (!Files.isRegularFile(resultFile)) {
            throw new RunFailedException(run.name(), log, "there is no result.json (the run did not finish)");
        }
        RunResult result;
        MachineConditions conditions;
        try {
            result = JsonFormat.readResult(Files.readString(resultFile));
        } catch (InvalidFormatException e) {
            throw new RunFailedException(run.name(), log, "result.json is not valid: " + e.getMessage());
        }
        if (result.error() != null) {
            throw new RunFailedException(run.name(), log, "the agent reported an error: " + result.error());
        }
        try {
            conditions = JsonFormat.readConditions(Files.readString(runDir.resolve(CONDITIONS)));
        } catch (InvalidFormatException e) {
            throw new RunFailedException(run.name(), log, CONDITIONS + " is not valid: " + e.getMessage());
        }
        return new RunRecord(run.side(), run.index(), result, conditions);
    }

    /**
     * A UDP port that is free right now (the server listens on UDP). The system picks
     * it; we close the socket at once so the server can take it.
     */
    private static int freeUdpPort() throws IOException {
        try (DatagramSocket socket = new DatagramSocket(0)) {
            return socket.getLocalPort();
        }
    }

    /** Deletes a folder and everything inside it, like {@code rm -r}. */
    private static void deleteTree(Path root) throws IOException {
        try (Stream<Path> paths = Files.walk(root)) {
            // Deepest paths first, so every folder is empty when its turn comes.
            for (Path path : (Iterable<Path>) paths.sorted(Comparator.reverseOrder())::iterator) {
                Files.delete(path);
            }
        }
    }
}
