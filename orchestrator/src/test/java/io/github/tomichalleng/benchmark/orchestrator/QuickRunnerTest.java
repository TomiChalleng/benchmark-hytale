package io.github.tomichalleng.benchmark.orchestrator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.tomichalleng.benchmark.format.Direction;
import io.github.tomichalleng.benchmark.format.InvalidFormatException;
import io.github.tomichalleng.benchmark.format.JsonFormat;
import io.github.tomichalleng.benchmark.format.Metric;
import io.github.tomichalleng.benchmark.format.RunConfig;
import io.github.tomichalleng.benchmark.format.RunResult;
import io.github.tomichalleng.benchmark.format.Scenario;
import io.github.tomichalleng.benchmark.orchestrator.execution.Comparison;
import io.github.tomichalleng.benchmark.orchestrator.execution.Configuration;
import io.github.tomichalleng.benchmark.orchestrator.execution.RunFailedException;
import io.github.tomichalleng.benchmark.orchestrator.machine.MachineReader;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * A whole quick comparison, from the first server to the report. Every "server"
 * is a {@link FakeServer}, so a comparison of 3 + 3 runs takes a few seconds.
 */
class QuickRunnerTest {

    private static final List<String> ABBA_OF_THREE = List.of("A-1", "B-1", "B-2", "A-2", "A-3", "B-3");

    @TempDir
    Path temp;

    private Path resultsRoot;
    /** Where the runs happen; the fake mount table says it is tmpfs (decision 0005). */
    private Path workRoot;
    private Path referenceWorld;
    private Path agentJar;
    private Comparison comparison;
    private MachineReader machine;

    /** The runs whose server was started, in order. The runner may call the factory from another thread. */
    private final List<String> started = new CopyOnWriteArrayList<>();

    @BeforeEach
    void createInputs() throws IOException {
        resultsRoot = temp.resolve("results");
        workRoot = temp.resolve("work");
        referenceWorld = temp.resolve("worlds/idle");
        Files.createDirectories(referenceWorld.resolve("worlds/default"));
        Files.writeString(referenceWorld.resolve("worlds/default/config.json"), "{\"Seed\": 1}"); // the scenario's seed
        agentJar = Files.writeString(temp.resolve("benchmark-agent.jar"), "");
        comparison = new Comparison(configuration("vanilla"), configuration("patched"));
        // A machine where only the CPU model can be read.
        Files.createDirectories(temp.resolve("proc"));
        Files.writeString(temp.resolve("proc/cpuinfo"), "model name\t: Fake CPU\n");
        machine = new MachineReader(temp.resolve("sys"), temp.resolve("proc"));
        mountWorkRootAs("tmpfs");
    }

    /** Writes a fake /proc/self/mountinfo where the work root is a file system of this type. */
    private void mountWorkRootAs(String type) throws IOException {
        Files.createDirectories(temp.resolve("proc/self"));
        Files.writeString(temp.resolve("proc/self/mountinfo"),
                "22 1 259:2 / / rw shared:1 - ext4 /dev/sda1 rw\n"
                + "30 22 0:27 / " + workRoot + " rw shared:5 - " + type + " " + type + " rw\n");
    }

    /** True if the work root holds nothing: no world copies are left in RAM. */
    private boolean workRootIsEmpty() throws IOException {
        if (!Files.exists(workRoot)) {
            return true;
        }
        try (Stream<Path> entries = Files.list(workRoot)) {
            return entries.findAny().isEmpty();
        }
    }

    /** The fake server ignores these paths, so the files do not need to exist. */
    private Configuration configuration(String name) {
        return new Configuration(name, temp.resolve("HytaleServer.jar"), temp.resolve("Assets.zip"),
                List.of(), List.of(), null, List.of());
    }

    private static Scenario scenario(Path world) {
        return scenario(world, List.of());
    }

    private static Scenario scenario(Path world, List<String> metricsWithoutVerdict) {
        return new Scenario("idle", "idle", "quick", world.toString(), 1L, 0, 1, 3, 0.05, Map.of(), Map.of(),
                metricsWithoutVerdict, null);
    }

    /** A result like the agent's: tick_p95_ms is 10 + index in A and 20 + index in B. */
    private static String result(String run, String error) {
        int index = Integer.parseInt(run.substring(2));
        double value = (run.startsWith("A") ? 10 : 20) + index;
        var metric = new Metric("tick_p95_ms", "Tick", "ms", Direction.LOWER_IS_BETTER, value);
        return JsonFormat.write(new RunResult(RunResult.SCHEMA_VERSION, "idle", "0.7.7", "25", 1.0, List.of(metric), error));
    }

    /**
     * Every run starts a fake server that writes a normal result, except the runs
     * listed in {@code special}, which get those FakeServer arguments instead.
     */
    private QuickRunner runner(Map<String, List<String>> special) {
        CommandFactory fakeServers = (configuration, runDir, port) -> {
            String run = runDir.getFileName().toString();
            started.add(run);
            List<String> args = special.getOrDefault(run, List.of("write", result(run, null)));
            return FakeServer.command(args.toArray(String[]::new));
        };
        return new QuickRunner(resultsRoot, workRoot, fakeServers, machine);
    }

    /** The only folder inside results/: each test makes a single comparison. */
    private Path theResultsDirectory() throws IOException {
        try (Stream<Path> entries = Files.list(resultsRoot)) {
            List<Path> all = entries.toList();
            assertEquals(1, all.size(), all.toString());
            return all.get(0);
        }
    }

    // ---------- a comparison that goes well ----------

    @Test
    void endToEndProducesAReport() throws Exception {
        Path dir = runner(Map.of()).run(scenario(referenceWorld), comparison, agentJar);

        assertEquals(ABBA_OF_THREE, started);
        assertEquals(resultsRoot, dir.getParent());
        assertTrue(dir.getFileName().toString().matches("\\d{4}-\\d{2}-\\d{2}_\\d{6}-idle"), dir.toString());
        for (String run : ABBA_OF_THREE) {
            Path runDir = dir.resolve(run);
            assertTrue(Files.isRegularFile(runDir.resolve("result.json")), run + ": result.json");
            assertTrue(Files.isRegularFile(runDir.resolve("conditions.json")), run + ": conditions.json");
            // The copies of the world and the mods are big and no longer needed.
            assertFalse(Files.exists(runDir.resolve("universe")), run + ": universe/ was not deleted");
            assertFalse(Files.exists(runDir.resolve("mods")), run + ": mods/ was not deleted");
        }
        var conditions = JsonFormat.readConditions(Files.readString(dir.resolve("A-1/conditions.json")));
        assertEquals("Fake CPU", conditions.cpuModel());
        String report = Files.readString(dir.resolve("report.md"));
        assertTrue(report.contains("## Summary"), report);
        assertTrue(report.contains("tick_p95_ms"), report);
    }

    @Test
    void aMetricWithoutVerdictIsShownAsNotJudged() throws Exception {
        Path dir = runner(Map.of()).run(scenario(referenceWorld, List.of("tick_p95_ms")), comparison, agentJar);

        String report = Files.readString(dir.resolve("report.md"));
        assertTrue(report.contains("- **Not judged:** tick_p95_ms"), report);
        assertTrue(report.contains("- Metrics without a verdict: tick_p95_ms"), report);
    }

    // ---------- runs happen on tmpfs (decision 0005) ----------

    @Test
    void runsHappenInTheWorkRootAndOnlyTheirResultsAreKept() throws Exception {
        List<Path> runDirs = new CopyOnWriteArrayList<>();
        CommandFactory recording = (configuration, runDir, port) -> {
            runDirs.add(runDir);
            return FakeServer.command("write", result(runDir.getFileName().toString(), null));
        };

        Path dir = new QuickRunner(resultsRoot, workRoot, recording, machine)
                .run(scenario(referenceWorld), comparison, agentJar);

        runDirs.forEach(runDir -> assertTrue(runDir.startsWith(workRoot), runDir.toString()));
        for (String run : ABBA_OF_THREE) {
            for (String kept : List.of("result.json", "conditions.json", "benchmark-agent.json", "server.log")) {
                assertTrue(Files.isRegularFile(dir.resolve(run).resolve(kept)), run + ": " + kept);
            }
        }
        assertTrue(workRootIsEmpty());
    }

    @Test
    void aFailedRunLeavesNothingInTheWorkRoot() throws Exception {
        assertThrows(RunFailedException.class,
                () -> runner(Map.of("B-2", List.of("fail"))).run(scenario(referenceWorld), comparison, agentJar));

        assertTrue(Files.isDirectory(theResultsDirectory().resolve("B-2/universe")), "copied whole for diagnosis");
        assertTrue(workRootIsEmpty());
    }

    @Test
    void aWorkRootNotOnTmpfsWarnsInEveryRun() throws Exception {
        mountWorkRootAs("ext4");

        Path dir = runner(Map.of()).run(scenario(referenceWorld), comparison, agentJar);

        var conditions = JsonFormat.readConditions(Files.readString(dir.resolve("A-1/conditions.json")));
        assertTrue(conditions.warnings().contains("run directory is not on tmpfs (ext4): disk timing adds noise"),
                conditions.warnings().toString());
    }

    @Test
    void theComparisonIsSavedWithTheResults() throws Exception {
        // Weeks later, the results must still say what A and B were.
        Path dir = runner(Map.of()).run(scenario(referenceWorld), comparison, agentJar);

        var saved = JsonFormat.readComparison(Files.readString(dir.resolve("comparison.json")));
        assertEquals("vanilla", saved.a().name());
        assertEquals("patched", saved.b().name());
        assertEquals(temp.resolve("HytaleServer.jar").toString(), saved.a().serverJar());
        String report = Files.readString(dir.resolve("report.md"));
        assertTrue(report.contains("| A | vanilla |"), report);
        assertTrue(report.contains("| B | patched |"), report);
    }

    @Test
    void relativeResultsRootStillGivesAbsolutePaths() throws Exception {
        // Main passes "results". The server runs inside its run directory, so a
        // relative path in its command or in benchmark-agent.json would point elsewhere.
        Path relativeRoot = Path.of("").toAbsolutePath().relativize(resultsRoot);
        List<Path> runDirs = new CopyOnWriteArrayList<>();
        CommandFactory recording = (configuration, runDir, port) -> {
            runDirs.add(runDir);
            return FakeServer.command("write", result(runDir.getFileName().toString(), null));
        };

        Path dir = new QuickRunner(relativeRoot, workRoot, recording, machine)
                .run(scenario(referenceWorld), comparison, agentJar);

        assertEquals(6, runDirs.size());
        for (Path runDir : runDirs) {
            assertTrue(runDir.isAbsolute(), runDir.toString());
        }
        // The work copy is gone by now; the agent's configuration is kept with the results.
        RunConfig config = JsonFormat.readRunConfig(Files.readString(dir.resolve("A-1/benchmark-agent.json")));
        assertTrue(Path.of(config.output()).isAbsolute(), config.output());
    }

    // ---------- a run goes wrong: abort, never a report with fewer runs ----------

    @Test
    void aFailedRunAbortsWithoutAReport() throws Exception {
        QuickRunner runner = runner(Map.of("B-2", List.of("fail")));

        var e = assertThrows(RunFailedException.class, () -> runner.run(scenario(referenceWorld), comparison, agentJar));

        assertTrue(e.getMessage().contains("B-2"), e.getMessage());
        assertTrue(e.getMessage().contains("server.log"), e.getMessage());
        assertEquals(List.of("A-1", "B-1", "B-2"), started); // the remaining runs never start
        Path dir = theResultsDirectory();
        assertFalse(Files.exists(dir.resolve("report.md")));
        assertFalse(Files.exists(dir.resolve("A-2")));
        assertTrue(Files.isDirectory(dir.resolve("B-2/universe")), "a failed run keeps its files for diagnosis");
    }

    @Test
    void resultWithAnErrorAborts() throws Exception {
        String error = "tick source unavailable: getBufferedTickLengthMetricSet not found";
        QuickRunner runner = runner(Map.of("B-1", List.of("write", result("B-1", error))));

        var e = assertThrows(RunFailedException.class, () -> runner.run(scenario(referenceWorld), comparison, agentJar));

        assertTrue(e.getMessage().contains("B-1"), e.getMessage());
        assertTrue(e.getMessage().contains(error), e.getMessage());
        assertEquals(List.of("A-1", "B-1"), started);
        assertFalse(Files.exists(theResultsDirectory().resolve("report.md")));
    }

    @Test
    void unreadableResultAbortsNamingTheRun() throws Exception {
        // For example, an agent built from a newer version of the format.
        QuickRunner runner = runner(Map.of("A-1", List.of("write", "{\"schemaVersion\": 2}")));

        var e = assertThrows(RunFailedException.class, () -> runner.run(scenario(referenceWorld), comparison, agentJar));

        assertTrue(e.getMessage().contains("A-1"), e.getMessage());
        assertTrue(e.getMessage().contains("result.json"), e.getMessage());
        assertEquals(List.of("A-1"), started);
    }

    @Test
    void aMetricWithoutVerdictThatTheFirstRunsDoNotReportAbortsAfterThem() throws Exception {
        // A typo in the scenario costs one run of each side, not a whole comparison.
        QuickRunner runner = runner(Map.of());

        // The scenario is wrong, not a run: the error names the scenario, not a server log.
        var e = assertThrows(IllegalArgumentException.class,
                () -> runner.run(scenario(referenceWorld, List.of("tick_max_ms")), comparison, agentJar));

        assertTrue(e.getMessage().contains("scenario 'idle'"), e.getMessage());
        assertTrue(e.getMessage().contains("metricsWithoutVerdict"), e.getMessage());
        assertTrue(e.getMessage().contains("tick_max_ms"), e.getMessage());
        assertTrue(e.getMessage().contains("tick_p95_ms"), "what the runs do report, to spot the typo: " + e.getMessage());
        assertTrue(e.getMessage().contains("aborted"), e.getMessage());
        assertFalse(e.getMessage().contains("server.log"), e.getMessage());
        assertEquals(List.of("A-1", "B-1"), started);
        assertFalse(Files.exists(theResultsDirectory().resolve("report.md")));
    }

    // ---------- inputs are checked before any server starts ----------

    @Test
    void missingReferenceWorldFailsBeforeAnyRun() {
        Path missing = temp.resolve("worlds/chunks-generation");

        var e = assertThrows(NoSuchFileException.class,
                () -> runner(Map.of()).run(scenario(missing), comparison, agentJar));

        assertTrue(e.getMessage().contains(missing.toString()), e.getMessage());
        assertTrue(e.getMessage().contains("bench prepare-world"), e.getMessage());
        assertEquals(List.of(), started);
        assertFalse(Files.exists(resultsRoot));
    }

    @Test
    void aWorldThatDoesNotMatchTheScenarioFailsBeforeAnyRun() throws Exception {
        // The scenario's seed changed after the world was prepared.
        Files.writeString(referenceWorld.resolve("worlds/default/config.json"), "{\"Seed\": 2}");

        var e = assertThrows(IllegalArgumentException.class,
                () -> runner(Map.of()).run(scenario(referenceWorld), comparison, agentJar));

        assertTrue(e.getMessage().contains("Seed"), e.getMessage());
        assertTrue(e.getMessage().contains("bench prepare-world"), e.getMessage());
        assertEquals(List.of(), started);
    }

    @Test
    void aWorldWithoutConfigFailsBeforeAnyRun() throws Exception {
        Files.delete(referenceWorld.resolve("worlds/default/config.json"));

        var e = assertThrows(IllegalArgumentException.class,
                () -> runner(Map.of()).run(scenario(referenceWorld), comparison, agentJar));

        assertTrue(e.getMessage().contains("config.json"), e.getMessage());
        assertEquals(List.of(), started);
    }

    @Test
    void aFullModeScenarioIsRefused() {
        // Quick mode gives only "likely" verdicts; a full-mode scenario would get firm ones from 3 runs.
        var full = new Scenario("idle", "idle", "full", referenceWorld.toString(), 1L, 0, 1, 3, 0.05, Map.of(), Map.of(), List.of(), null);

        var e = assertThrows(IllegalArgumentException.class, () -> runner(Map.of()).run(full, comparison, agentJar));

        assertTrue(e.getMessage().contains("full"), e.getMessage());
        assertEquals(List.of(), started);
    }

    @Test
    void missingAgentJarFailsBeforeAnyRun() {
        Path missing = temp.resolve("agent/build/libs/benchmark-agent.jar");

        var e = assertThrows(NoSuchFileException.class,
                () -> runner(Map.of()).run(scenario(referenceWorld), comparison, missing));

        assertTrue(e.getMessage().contains(missing.toString()), e.getMessage());
        assertEquals(List.of(), started);
        assertFalse(Files.exists(resultsRoot));
    }

    // ---------- bench compare ----------

    @Test
    void compareRegeneratesTheReport() throws Exception {
        Path dir = runner(Map.of()).run(scenario(referenceWorld), comparison, agentJar);
        String original = Files.readString(dir.resolve("report.md"));
        Files.delete(dir.resolve("report.md"));

        Path report = QuickRunner.compare(dir);

        assertEquals(dir.resolve("report.md"), report);
        assertEquals(original, Files.readString(report));
    }

    @Test
    void compareRefusesAnAbortedComparison() throws Exception {
        assertThrows(RunFailedException.class,
                () -> runner(Map.of("B-2", List.of("fail"))).run(scenario(referenceWorld), comparison, agentJar));
        Path dir = theResultsDirectory();

        var e = assertThrows(RunFailedException.class, () -> QuickRunner.compare(dir));

        assertTrue(e.getMessage().contains("B-2"), e.getMessage());
        assertFalse(Files.exists(dir.resolve("report.md")));
    }

    @Test
    void compareOfAFolderWrittenBeforeWorkloadNamesTheFileAndWhy() throws Exception {
        Path dir = runner(Map.of()).run(scenario(referenceWorld), comparison, agentJar);
        Files.delete(dir.resolve("report.md"));
        Path agentConfig = dir.resolve("A-1/benchmark-agent.json");
        removeField(agentConfig, "workload"); // as bench wrote it before Task 13

        var e = assertThrows(InvalidFormatException.class, () -> QuickRunner.compare(dir));

        assertTrue(e.getMessage().contains(agentConfig.toString()), e.getMessage());
        assertTrue(e.getMessage().contains("workload"), e.getMessage());
        assertTrue(e.getMessage().contains("older version of bench"), e.getMessage());
        assertFalse(Files.exists(dir.resolve("report.md")));
    }

    @Test
    void compareOfAFolderWithOldMachineConditionsNamesTheFileAndWhy() throws Exception {
        Path dir = runner(Map.of()).run(scenario(referenceWorld), comparison, agentJar);
        Files.delete(dir.resolve("report.md"));
        Path conditions = dir.resolve("B-2/conditions.json");
        removeField(conditions, "turboBoost"); // as bench wrote it before Task 13

        var e = assertThrows(InvalidFormatException.class, () -> QuickRunner.compare(dir));

        assertTrue(e.getMessage().contains(conditions.toString()), e.getMessage());
        assertTrue(e.getMessage().contains("turboBoost"), e.getMessage());
        assertTrue(e.getMessage().contains("older version of bench"), e.getMessage());
        assertFalse(e.getMessage().contains("server.log"), "the server's log has nothing to do with it: " + e.getMessage());
        assertFalse(Files.exists(dir.resolve("report.md")));
    }

    /** Removes {@code "field": value,} from a JSON file written by {@link JsonFormat} (one field per line). */
    private static void removeField(Path json, String field) throws IOException {
        String before = Files.readString(json);
        String after = before.replaceFirst("\\s*\"" + field + "\"\\s*:\\s*[^,\\n]*,", "");
        assertFalse(after.equals(before), field + " not found in " + json);
        Files.writeString(json, after);
    }

    // ---------- Ctrl+C: Main's shutdown hook calls stop() ----------

    @Test
    void stopKillsTheActiveServer() throws Exception {
        QuickRunner runner = runner(Map.of("A-1", List.of("hang")));
        ExecutorService background = Executors.newSingleThreadExecutor();
        try {
            Future<Path> running = background.submit(() -> runner.run(scenario(referenceWorld), comparison, agentJar));
            List<ProcessHandle> servers = waitForFakeServers();

            runner.stop();

            for (ProcessHandle server : servers) {
                assertFalse(server.isAlive(), "fake server " + server.pid() + " is still alive");
            }
            var e = assertThrows(ExecutionException.class, () -> running.get(30, TimeUnit.SECONDS));
            assertInstanceOf(RunFailedException.class, e.getCause());
            assertEquals(List.of("A-1"), started);
        } finally {
            background.shutdownNow();
        }
    }

    @Test
    void stopLeavesNothingInTheWorkRoot() throws Exception {
        QuickRunner runner = runner(Map.of("A-1", List.of("hang")));
        ExecutorService background = Executors.newSingleThreadExecutor();
        try {
            Future<Path> running = background.submit(() -> runner.run(scenario(referenceWorld), comparison, agentJar));
            waitForFakeServers();

            runner.stop();

            assertThrows(ExecutionException.class, () -> running.get(30, TimeUnit.SECONDS));
            assertTrue(workRootIsEmpty());
        } finally {
            background.shutdownNow();
        }
    }

    @Test
    void nothingStartsAfterStop() {
        QuickRunner runner = runner(Map.of());
        runner.stop();

        assertThrows(IllegalStateException.class, () -> runner.run(scenario(referenceWorld), comparison, agentJar));

        assertEquals(List.of(), started);
    }

    /** The fake servers started by this test JVM, once at least one is running. */
    private static List<ProcessHandle> waitForFakeServers() throws InterruptedException {
        for (int i = 0; i < 100; i++) {
            List<ProcessHandle> servers = ProcessHandle.current().descendants()
                    .filter(p -> p.info().commandLine().orElse("").contains(FakeServer.class.getName()))
                    .toList();
            if (!servers.isEmpty()) {
                return servers;
            }
            Thread.sleep(100);
        }
        throw new AssertionError("no fake server started");
    }
}
