package io.github.tomichalleng.benchmark.agent;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.tomichalleng.benchmark.agent.chunks.ChunkSquares;
import io.github.tomichalleng.benchmark.agent.gc.GcSnapshot;
import io.github.tomichalleng.benchmark.agent.players.PacketTally;
import io.github.tomichalleng.benchmark.agent.players.PlayerSpec;
import io.github.tomichalleng.benchmark.format.JsonFormat;
import io.github.tomichalleng.benchmark.format.Metric;
import io.github.tomichalleng.benchmark.format.Scenario;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * The scenario files in the repository's {@code scenarios/} folder are ones the agent can run,
 * so a typo shows up here and not after a server has booted.
 */
class ScenarioFilesTest {

    /** The repository's {@code scenarios/} folder, found from the working directory upwards. */
    private static Path scenarios() {
        for (Path dir = Path.of("").toAbsolutePath(); dir != null; dir = dir.getParent()) {
            if (Files.exists(dir.resolve("settings.gradle.kts")) && Files.isDirectory(dir.resolve("scenarios"))) {
                return dir.resolve("scenarios");
            }
        }
        throw new AssertionError("no scenarios/ folder above " + Path.of("").toAbsolutePath());
    }

    private static Scenario read(Path file) throws Exception {
        return JsonFormat.readScenario(Files.readString(file));
    }

    private static List<Path> scenarioFiles() throws IOException {
        try (Stream<Path> files = Files.list(scenarios())) {
            return files.filter(f -> f.getFileName().toString().endsWith(".json")).sorted().toList();
        }
    }

    @Test
    void everyScenarioFileNamesAWorkloadTheAgentKnows() throws Exception {
        List<Path> files = scenarioFiles();
        assertFalse(files.isEmpty());
        for (Path file : files) {
            Scenario scenario = read(file);
            assertEquals(file.getFileName().toString().replace(".json", ""), scenario.name(), "name inside " + file);
            assertTrue(AgentFlow.KNOWN_WORKLOADS.contains(scenario.workload()), file + ": workload unknown to the agent");
            assertTrue(scenario.measurementSeconds() <= AgentFlow.MAX_MEASUREMENT_SECONDS, file + ": window too long");
        }
    }

    @Test
    void everyCalibrationNamesANoteThatExists() throws Exception {
        Path repository = scenarios().getParent();
        for (Path file : scenarioFiles()) {
            String calibration = read(file).calibration();
            if (calibration != null) {
                assertTrue(Files.isRegularFile(repository.resolve(calibration)), file + ": " + calibration + " does not exist");
            }
        }
    }

    @Test
    void idleIsNotCalibrated() throws Exception {
        // Note 0007: idle keeps 3 runs per side and judges every metric; no noise test set them.
        assertNull(read(scenarios().resolve("idle.json")).calibration());
    }

    @Test
    void chunksGenerationScenarioIsValid() throws Exception {
        Scenario chunks = read(scenarios().resolve("chunks-generation.json"));
        Scenario idle = read(scenarios().resolve("idle.json"));

        ChunkSquares parameters = ChunkSquares.from("chunks-generation", chunks.parameters()); // throws if invalid
        assertEquals("quick", chunks.mode());
        // Enough chunks in flight to saturate the server's generator on the laptop, not more (Task 14):
        // 8 -> 34.8 s, 16 -> 32.1 s, 32 -> 28.1 s, 64 -> 30.3 s for the same 2401 chunks.
        assertEquals(32, parameters.inFlight());
        assertEquals(24, parameters.radius());
        assertEquals("worlds/chunks-generation", chunks.referenceWorld());
        assertEquals(idle.worldSettings(), chunks.worldSettings(), "the same world settings as idle (decision 0004)");
        // Calibrated with the noise test (Task 13, note 0007).
        assertEquals(5, chunks.runsPerSide());
        assertEquals(0.05, chunks.relativeThreshold());
        // Everything it reports except tick_max_ms, tick_mean_ms, tick_p99_ms and ticks_over_budget (note 0007).
        assertEquals(List.of("generation_total_ms", "generation_chunk_p50_ms", "generation_chunk_p95_ms",
                "gc_pause_total_ms", "gc_pauses", "gc_full_collections", "tick_p50_ms", "tick_p95_ms"),
                chunks.judgedMetrics());
        assertEquals("docs/decisions/0007-quick-mode-calibration.md", chunks.calibration());
    }

    @Test
    void chunksLoadingLoadsWhatChunksGenerationGenerates() throws Exception {
        // The same seed, world settings and squares: loading reads back the chunks that generation
        // makes, so the two scenarios can be compared. Only inFlight is sized for loading (Task 13).
        Scenario loading = read(scenarios().resolve("chunks-loading.json"));
        Scenario generation = read(scenarios().resolve("chunks-generation.json"));
        ChunkSquares loadingSquares = ChunkSquares.from("chunks-loading", loading.parameters()); // throws if invalid
        ChunkSquares generationSquares = ChunkSquares.from("chunks-generation", generation.parameters());

        assertEquals("chunks-loading", loading.workload());
        assertEquals("quick", loading.mode());
        assertEquals("worlds/chunks-loading", loading.referenceWorld());
        assertEquals(generation.seed(), loading.seed());
        assertEquals(generation.worldSettings(), loading.worldSettings());
        assertEquals(generation.parameters().keySet(), loading.parameters().keySet());
        assertEquals(generationSquares.measuredChunks(), loadingSquares.measuredChunks());
        assertEquals(generationSquares.warmupChunks(), loadingSquares.warmupChunks());
    }

    @Test
    void chunksLoadingIsNotCalibratedYet() throws Exception {
        // Until its calibration note: the report warns, and it judges what chunks-generation judges
        // of its kind (note 0007); subsystem_chunks_ms joins once the GC pauses are taken out of it.
        Scenario loading = read(scenarios().resolve("chunks-loading.json"));

        assertNull(loading.calibration());
        assertEquals(5, loading.runsPerSide());
        assertEquals(0.05, loading.relativeThreshold());
        assertEquals(List.of("loading_total_ms", "loading_chunk_p50_ms", "loading_chunk_p95_ms", "tick_p50_ms",
                "tick_p95_ms"), loading.judgedMetrics());
    }

    @Test
    void playersSmokeScenarioIsValid() throws Exception {
        // A check that the fake player still works with a server version, not a comparison (plan 2 design, 5.12).
        Scenario smoke = read(scenarios().resolve("players-smoke.json"));
        Scenario idle = read(scenarios().resolve("idle.json"));

        assertEquals(new PlayerSpec(1, "line", "fly", 40), PlayerSpec.from(smoke.parameters()));
        assertEquals("players-smoke", smoke.workload());
        assertEquals("quick", smoke.mode());
        assertEquals("worlds/players-smoke", smoke.referenceWorld());
        assertEquals(20, smoke.measurementSeconds());
        assertEquals(idle.worldSettings(), smoke.worldSettings(), "the same world settings as idle (decision 0004)");
        assertEquals(List.of(), smoke.judgedMetrics());
        assertNull(smoke.calibration());
    }

    @Test
    void chunksGenerationAllOnDiffersOnlyInItsWorldAndSettings() throws Exception {
        // Decision 0004: measures what the world settings remove. Everything else must stay the same.
        Scenario chunks = read(scenarios().resolve("chunks-generation.json"));
        Scenario allOn = read(scenarios().resolve("chunks-generation-all-on.json"));
        Scenario expected = new Scenario("chunks-generation-all-on", chunks.workload(), chunks.mode(),
                "worlds/chunks-generation-all-on", chunks.seed(), chunks.warmupSeconds(), chunks.measurementSeconds(),
                chunks.runsPerSide(), chunks.relativeThreshold(), chunks.parameters(), Map.of(),
                chunks.judgedMetrics(), chunks.calibration()); // note 0007 covers both
        assertEquals(expected, allOn);
    }

    @Test
    void everyJudgedMetricIsReportedByItsOwnWorkload() throws Exception {
        // Checked per workload: a metric of another workload would only be caught at run time.
        for (Path file : scenarioFiles()) {
            Scenario scenario = read(file);
            Set<String> reported = reportedBy(scenario.workload());
            for (String metric : scenario.judgedMetrics()) {
                assertTrue(reported.contains(metric),
                        file + ": " + metric + " is not a metric of the " + scenario.workload() + " workload");
            }
        }
    }

    @Test
    void idleJudgesEverythingItReports() throws Exception {
        // As before judgedMetrics existed: idle had no metric without a verdict.
        assertEquals(reportedBy("idle"), Set.copyOf(read(scenarios().resolve("idle.json")).judgedMetrics()));
    }

    /** The names of the metrics a workload reports, from the same code the agent uses. */
    private static Set<String> reportedBy(String workload) {
        Set<String> reported = new HashSet<>();
        TickSummary.metrics(new long[] {1_000_000L}, 33.0).forEach(m -> reported.add(m.name()));
        new GcSnapshot(0, 0, 0).metricsSince(new GcSnapshot(0, 0, 0)).forEach(m -> reported.add(m.name()));
        switch (workload) {
            case "idle" -> { }
            case "chunks-generation", "chunks-loading" -> {
                reported.remove("ticks_measured"); // its window lasts as long as the measured square (AgentFlow)
                var work = workload.equals("chunks-generation") ? ChunkScenario.Work.GENERATION
                        : ChunkScenario.Work.LOADING;
                ChunkScenario.metrics(work, 0, 1_000_000L, new long[] {1_000_000L}).stream()
                        .map(Metric::name).forEach(reported::add);
            }
            case "players-smoke" -> {
                PlayersSmoke.metrics(1_000_000L, 1).stream().map(Metric::name).forEach(reported::add);
                var none = new PacketTally(List.of()).snapshot(); // the totals; the types depend on the server
                PacketTally.metrics(none, none).stream().map(Metric::name).forEach(reported::add);
            }
            default -> throw new AssertionError("no metric list for workload " + workload);
        }
        return reported;
    }
}
