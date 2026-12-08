package io.github.tomichalleng.benchmark.agent;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.tomichalleng.benchmark.agent.chunks.ChunksGenerationParameters;
import io.github.tomichalleng.benchmark.agent.gc.GcSnapshot;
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

        ChunksGenerationParameters parameters = ChunksGenerationParameters.from(chunks.parameters()); // throws if invalid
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
        assertEquals(List.of("tick_max_ms", "tick_mean_ms", "tick_p99_ms", "ticks_over_budget"), chunks.metricsWithoutVerdict());
        assertEquals("docs/decisions/0007-quick-mode-calibration.md", chunks.calibration());
    }

    @Test
    void chunksGenerationAllOnDiffersOnlyInItsWorldAndSettings() throws Exception {
        // Decision 0004: measures what the world settings remove. Everything else must stay the same.
        Scenario chunks = read(scenarios().resolve("chunks-generation.json"));
        Scenario allOn = read(scenarios().resolve("chunks-generation-all-on.json"));
        Scenario expected = new Scenario("chunks-generation-all-on", chunks.workload(), chunks.mode(),
                "worlds/chunks-generation-all-on", chunks.seed(), chunks.warmupSeconds(), chunks.measurementSeconds(),
                chunks.runsPerSide(), chunks.relativeThreshold(), chunks.parameters(), Map.of(),
                chunks.metricsWithoutVerdict(), chunks.calibration()); // note 0007 covers both
        assertEquals(expected, allOn);
    }

    @Test
    void everyMetricWithoutVerdictIsAMetricTheAgentReports() throws Exception {
        Set<String> reported = new HashSet<>();
        TickSummary.metrics(new long[] {1_000_000L}, 33.0).forEach(m -> reported.add(m.name()));
        new GcSnapshot(0, 0, 0).metricsSince(new GcSnapshot(0, 0, 0)).forEach(m -> reported.add(m.name()));
        ChunksGenerationScenario.metrics(0, 1_000_000L, new long[] {1_000_000L}).stream()
                .map(Metric::name).forEach(reported::add);
        for (Path file : scenarioFiles()) {
            for (String metric : read(file).metricsWithoutVerdict()) {
                assertTrue(reported.contains(metric), file + ": " + metric + " is not a metric the agent reports");
            }
        }
    }
}
