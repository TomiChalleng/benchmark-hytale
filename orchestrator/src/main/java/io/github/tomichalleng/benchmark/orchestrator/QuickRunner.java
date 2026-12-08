package io.github.tomichalleng.benchmark.orchestrator;

import io.github.tomichalleng.benchmark.format.ComparisonSpec;
import io.github.tomichalleng.benchmark.format.ConfigurationSpec;
import io.github.tomichalleng.benchmark.format.InvalidFormatException;
import io.github.tomichalleng.benchmark.format.JsonFormat;
import io.github.tomichalleng.benchmark.format.MachineConditions;
import io.github.tomichalleng.benchmark.format.RunResult;
import io.github.tomichalleng.benchmark.format.Scenario;
import io.github.tomichalleng.benchmark.orchestrator.execution.Comparison;
import io.github.tomichalleng.benchmark.orchestrator.execution.Configuration;
import io.github.tomichalleng.benchmark.orchestrator.execution.FileTrees;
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
import io.github.tomichalleng.benchmark.orchestrator.statistics.DetectableEffect;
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
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/**
 * Runs a whole comparison: every run of the ABBA plan, one after the other, and
 * then the report.
 *
 * <pre>
 * results/2026-12-07_101500-idle/
 *   A-1/   result.json, conditions.json, server.log, benchmark-agent.json
 *          (the run itself happens in the work folder, on tmpfs, and is deleted afterwards)
 *   B-1/   ...
 *   comparison.json   what A and B were
 *   report.md
 * </pre>
 *
 * If any run fails, it stops right there: the remaining runs never start and no
 * report is written, because a report with fewer runs would look valid and not be.
 */
public final class QuickRunner {

    /** Bootstrap settings; the seed is fixed so the same runs always give the same report. */
    static final int RESAMPLES = 10_000;
    /** Monte Carlo comparisons behind each smallest detectable effect. */
    static final int DETECTION_DRAWS = 2_000;
    static final double LEVEL = 0.95;
    static final long SEED = 42;

    private static final Duration SAMPLE_PERIOD = Duration.ofSeconds(1);
    /** Time for the server to boot and shut down, on top of warm-up and measurement. */
    private static final Duration BOOT_AND_SHUTDOWN = Duration.ofSeconds(120);
    static final DateTimeFormatter DIRECTORY_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd_HHmmss");
    private static final String CONDITIONS = "conditions.json";
    private static final String REPORT = "report.md";
    private static final String COMPARISON = "comparison.json";

    /** What is kept of a run that went well; the world and mods copies are dropped. */
    private static final List<String> KEPT_FILES =
            List.of("result.json", CONDITIONS, RunDirectory.AGENT_CONFIG_NAME, "server.log");

    private final Path resultsRoot;
    private final Path workRoot;
    private final CommandFactory commands;
    private final MachineReader machine;

    private final ActiveServer server = new ActiveServer();
    /** The work folder of the comparison in progress; stop() deletes it. Read by another thread. */
    private volatile Path workDir;

    /**
     * @param resultsRoot where each comparison gets its own directory, for example {@code results}
     * @param workRoot    where the runs happen, on tmpfs (decision 0005); only the results are kept
     * @param commands    builds the command that starts each server
     * @param machine     reads the machine conditions during each run
     */
    public QuickRunner(Path resultsRoot, Path workRoot, CommandFactory commands, MachineReader machine) {
        // Absolute, because each server runs inside its own run directory: a relative
        // path in its command line would be resolved from there and point elsewhere.
        this.resultsRoot = resultsRoot.toAbsolutePath().normalize();
        this.workRoot = workRoot.toAbsolutePath().normalize();
        this.commands = commands;
        this.machine = machine;
    }

    /**
     * Runs the comparison and writes its report.
     *
     * @return the comparison's directory, which contains {@code report.md}
     * @throws NoSuchFileException      if the reference world or the agent JAR does not exist (before any server starts)
     * @throws IllegalArgumentException if the scenario is not in quick mode or the reference world is not the
     *                                  scenario's (before any server starts), or if the first run of each side
     *                                  does not report a metric the scenario lists in {@code judgedMetrics}
     * @throws RunFailedException    if a run fails; nothing else runs and there is no report
     * @throws IllegalStateException if {@link #stop()} was already called
     */
    public Path run(Scenario scenario, Comparison comparison, Path agentJar) throws RunFailedException, IOException {
        if (!scenario.mode().equals("quick")) {
            // Quick mode gives "likely" verdicts from few runs; full mode's firm verdicts need more.
            throw new IllegalArgumentException("bench quick runs only quick-mode scenarios, but '" + scenario.name()
                    + "' is in mode '" + scenario.mode() + "'");
        }
        Path world = Path.of(scenario.referenceWorld()).toAbsolutePath().normalize();
        if (!Files.isDirectory(world)) {
            throw new NoSuchFileException(world.toString(), null,
                    "reference world not found; create it with 'bench prepare-world'");
        }
        List<String> mismatches = ReferenceWorlds.mismatches(world, scenario);
        if (!mismatches.isEmpty()) {
            throw new IllegalArgumentException("the reference world " + world + " does not match the scenario '"
                    + scenario.name() + "': " + String.join("; ", mismatches)
                    + ". Prepare it again with 'bench prepare-world'");
        }
        if (!Files.isRegularFile(agentJar)) {
            throw new NoSuchFileException(agentJar.toString(), null,
                    "agent JAR not found; build it with './gradlew :agent:shadowJar'");
        }
        server.checkNotStopped();

        Files.createDirectories(resultsRoot);
        Path dir = Files.createDirectory(
                resultsRoot.resolve(LocalDateTime.now().format(DIRECTORY_TIME) + "-" + scenario.name()));
        Files.writeString(dir.resolve(COMPARISON), JsonFormat.write(spec(comparison)));
        Duration limit = Duration.ofSeconds(scenario.warmupSeconds() + scenario.measurementSeconds())
                .plus(BOOT_AND_SHUTDOWN);
        String fileSystem = machine.fileSystemType(workRoot).orElse("unknown");
        String noTmpfsWarning = fileSystem.equals("tmpfs") ? null
                : "run directory is not on tmpfs (" + fileSystem + "): disk timing adds noise";

        workDir = workRoot.resolve(dir.getFileName().toString());
        try {
            List<PlannedRun> plan = RunPlan.abba(scenario.runsPerSide());
            List<PlannedRun> done = new ArrayList<>();
            boolean checked = false;
            for (int i = 0; i < plan.size(); i++) {
                PlannedRun run = plan.get(i);
                Configuration configuration = comparison.side(run.side());
                System.out.printf("Run %d/%d: %s (%s)%n", i + 1, plan.size(), run.name(), configuration.name());
                Instant start = Instant.now();
                execute(dir, run, configuration, world, agentJar, scenario, limit, noTmpfsWarning);
                System.out.printf("  done in %d s%n", Duration.between(start, Instant.now()).toSeconds());
                done.add(run);
                if (!checked && done.stream().map(PlannedRun::side).distinct().count() == 2) {
                    checkJudgedMetrics(dir, scenario, done);
                    checked = true;
                }
            }
        } finally {
            deleteIfPresent(workDir); // nothing stays in RAM, whatever happened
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
        server.stop();
        Path work = workDir;
        if (work != null) {
            try {
                deleteIfPresent(work);
            } catch (IOException | RuntimeException e) {
                System.err.println("could not delete the work copy " + work + ": " + e);
            }
        }
    }

    /**
     * Writes {@code report.md} from the runs in a comparison directory ({@code bench compare}).
     * The scenario is read from {@code A-1/benchmark-agent.json}, which every comparison has.
     *
     * @return the path of {@code report.md}
     * @throws RunFailedException if a run of the plan has no valid result: a report is never made with fewer runs
     * @throws InvalidFormatException if a saved file does not match this version's format, naming the file
     */
    public static Path compare(Path resultsDir) throws RunFailedException, IOException, InvalidFormatException {
        Path agentConfig = resultsDir.resolve("A-1").resolve(RunDirectory.AGENT_CONFIG_NAME);
        Scenario scenario = readSaved(agentConfig, JsonFormat::readRunConfig).scenario();
        ComparisonSpec comparison = JsonFormat.readComparison(Files.readString(resultsDir.resolve(COMPARISON)));

        List<PlannedRun> plan = RunPlan.abba(scenario.runsPerSide());
        // Machine conditions gained fields over time; a missing file is an aborted run, which readRun reports.
        for (PlannedRun run : plan) {
            Path conditions = resultsDir.resolve(run.name()).resolve(CONDITIONS);
            if (Files.isRegularFile(conditions)) {
                readSaved(conditions, JsonFormat::readConditions);
            }
        }
        List<RunRecord> runs = new ArrayList<>();
        for (PlannedRun run : plan) {
            runs.add(readRun(resultsDir, run));
        }

        boolean quickMode = scenario.mode().equals("quick");
        var bootstrap = new Bootstrap(RESAMPLES, LEVEL, SEED);
        Comparer comparer = new Comparer(bootstrap, scenario.relativeThreshold(), quickMode,
                Set.copyOf(scenario.judgedMetrics()), new DetectableEffect(bootstrap, SEED, DETECTION_DRAWS));
        List<MetricComparison> metrics = comparer.compare(runs);
        var parameters = new StatisticsParameters(RESAMPLES, LEVEL, SEED, scenario.relativeThreshold(),
                scenario.runsPerSide());

        Path report = resultsDir.resolve(REPORT);
        Files.writeString(report, MarkdownReport.generate(scenario, comparison, metrics, runs, parameters));
        return report;
    }

    /** Reads one of the JSON formats from its text. */
    @FunctionalInterface
    private interface FormatReader<T> {
        T read(String json) throws InvalidFormatException;
    }

    /**
     * Reads a file saved in a results folder. If it does not match the current format, the
     * error names the file and says why that usually happens: the format changed since it was written.
     */
    private static <T> T readSaved(Path file, FormatReader<T> reader) throws IOException, InvalidFormatException {
        try {
            return reader.read(Files.readString(file));
        } catch (InvalidFormatException e) {
            throw new InvalidFormatException(file + ": " + e.getMessage()
                    + ". It does not match this version of bench: a results folder written by an older version"
                    + " of bench cannot be compared again; run the comparison again.", e);
        }
    }

    /** The comparison as it is saved: every path absolute, as it was checked. */
    private static ComparisonSpec spec(Comparison comparison) {
        return new ComparisonSpec(spec(comparison.a()), spec(comparison.b()));
    }

    private static ConfigurationSpec spec(Configuration c) {
        return new ConfigurationSpec(c.name(), c.serverJar().toString(), c.assets().toString(), strings(c.mods()),
                strings(c.earlyMods()), c.hyinitJar() == null ? null : c.hyinitJar().toString(), c.jvmArgs());
    }

    private static List<String> strings(List<Path> paths) {
        return paths.stream().map(Path::toString).toList();
    }

    // ---------- one run ----------

    /**
     * One run, in the work folder. Afterwards only its results are kept in {@code dir}; if
     * it fails, the whole run directory is copied there for diagnosis. Either way the work
     * copy is deleted.
     */
    private void execute(Path dir, PlannedRun run, Configuration configuration, Path world, Path agentJar,
            Scenario scenario, Duration limit, String extraWarning) throws IOException, RunFailedException {
        Path runDir = RunDirectory.prepare(workDir, run, configuration, world, agentJar, scenario, "measure");
        Path kept = dir.resolve(run.name());
        try {
            List<String> command = commands.build(configuration, runDir, freeUdpPort());
            MachineConditions conditions;
            // Resources are closed in reverse order: first the server, then the sampler.
            try (MachineSampler sampler = MachineSampler.start(machine, SAMPLE_PERIOD);
                    ServerProcess process = server.launch(command, runDir)) {
                process.awaitResult(limit);
                conditions = withWarning(sampler.finish(), extraWarning);
            } finally {
                server.finished();
            }
            Files.writeString(runDir.resolve(CONDITIONS), JsonFormat.write(conditions));

            Files.createDirectory(kept);
            for (String file : KEPT_FILES) {
                Files.copy(runDir.resolve(file), kept.resolve(file));
            }
            readRun(dir, run); // fails here if the result is unreadable or reports an error
        } catch (IOException | RunFailedException | RuntimeException e) {
            keepWholeForDiagnosis(runDir, kept, e);
            throw e;
        } finally {
            deleteIfPresent(runDir);
        }
    }

    /** Replaces whatever was kept of a failed run with its whole directory. Never hides the original failure. */
    private static void keepWholeForDiagnosis(Path runDir, Path kept, Exception failure) {
        try {
            deleteIfPresent(kept);
            if (Files.exists(runDir)) {
                FileTrees.copy(runDir, kept);
            }
        } catch (IOException | RuntimeException e) {
            failure.addSuppressed(e); // for example, Ctrl+C deleted the work copy meanwhile
        }
    }

    private static MachineConditions withWarning(MachineConditions c, String warning) {
        if (warning == null) {
            return c;
        }
        List<String> warnings = new ArrayList<>(c.warnings());
        warnings.add(warning);
        return new MachineConditions(c.cpuModel(), c.kernelVersion(), c.governor(), c.turboBoost(), c.meanFrequencyMhz(), c.baseFrequencyMhz(),
                c.maxTemperatureC(), c.onAcPower(), warnings);
    }

    private static void deleteIfPresent(Path path) throws IOException {
        if (Files.exists(path)) {
            FileTrees.delete(path);
        }
    }

    /**
     * Once each side has run once: every metric the scenario lists in {@code judgedMetrics}
     * must be reported by one of those runs, so a typo stops the comparison early. The mistake is in
     * the scenario, not in a run, so the error names the scenario and no server log.
     */
    private static void checkJudgedMetrics(Path dir, Scenario scenario, List<PlannedRun> done)
            throws RunFailedException, IOException {
        Set<String> reported = new TreeSet<>();
        for (PlannedRun run : done) {
            readRun(dir, run).result().metrics().forEach(metric -> reported.add(metric.name()));
        }
        for (String name : scenario.judgedMetrics()) {
            if (!reported.contains(name)) {
                String runs = String.join(" and ", done.stream().map(PlannedRun::name).toList());
                throw new IllegalArgumentException("the scenario '" + scenario.name() + "' lists " + name
                        + " in judgedMetrics, but " + runs + " do not report it (a typo?); they report: "
                        + String.join(", ", reported) + ". The comparison was aborted and no report was written.");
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
    static int freeUdpPort() throws IOException {
        try (DatagramSocket socket = new DatagramSocket(0)) {
            return socket.getLocalPort();
        }
    }
}
