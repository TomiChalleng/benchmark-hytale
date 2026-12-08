package io.github.tomichalleng.benchmark.orchestrator.report;

import static io.github.tomichalleng.benchmark.format.Direction.LOWER_IS_BETTER;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.tomichalleng.benchmark.format.ComparisonSpec;
import io.github.tomichalleng.benchmark.format.ConfigurationSpec;
import io.github.tomichalleng.benchmark.format.MachineConditions;
import io.github.tomichalleng.benchmark.format.RunResult;
import io.github.tomichalleng.benchmark.format.Scenario;
import io.github.tomichalleng.benchmark.orchestrator.statistics.Interval;
import io.github.tomichalleng.benchmark.orchestrator.statistics.MetricComparison;
import io.github.tomichalleng.benchmark.orchestrator.statistics.RunRecord;
import io.github.tomichalleng.benchmark.orchestrator.statistics.Verdict;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * The Markdown report. The main test is a "golden" test: the whole report is
 * compared with a file kept in src/test/resources/expected-report.md.
 */
class MarkdownReportTest {

    private static final Scenario SCENARIO = new Scenario("chunks-generation", "chunks-generation", "quick", "worlds/chunks-generation",
            1L, 15, 120, 3, 0.05, Map.of("radius", 8.0, "inFlight", 8.0, "centerX", 200.5),
            Map.of("IsGameTimePaused", true, "ForcedWeather", "Zone1_Sunny", "IsSpawningNPC", false),
            List.of("tick_max_ms"), "docs/decisions/0007-quick-mode-calibration.md");

    private static final ComparisonSpec CONFIGURATIONS = new ComparisonSpec(
            new ConfigurationSpec("vanilla", "/srv/0.7.7/Server/HytaleServer.jar", "/srv/0.7.7/Assets.zip",
                    List.of(), List.of(), null, List.of("-Xms4G", "-Xmx4G")),
            new ConfigurationSpec("with-my-mod", "/srv/0.7.7/Server/HytaleServer.jar", "/srv/0.7.7/Assets.zip",
                    List.of("/mods/MyMod.jar", "/mods/Lib.jar"), List.of(), null, List.of()));

    private static final StatisticsParameters PARAMETERS = new StatisticsParameters(10_000, 0.95, 42L, 0.05, 3);

    private static final List<MetricComparison> METRICS = List.of(
            new MetricComparison("generation_total_ms", "Chunks", "ms", LOWER_IS_BETTER,
                    1000.0, 900.0, new Interval(-100, -130, -70), Verdict.LIKELY_IMPROVEMENT, Double.POSITIVE_INFINITY),
            new MetricComparison("tick_max_ms", "Tick", "ms", LOWER_IS_BETTER,
                    150.0, 180.0, new Interval(30, -50, 120), Verdict.NOT_JUDGED, null),
            new MetricComparison("tick_p95_ms", "Tick", "ms", LOWER_IS_BETTER,
                    12.5, 12.6, new Interval(0.1, -0.3, 0.4), Verdict.NO_CHANGE, 0.062),
            new MetricComparison("ticks_over_budget", "Tick", "ticks", LOWER_IS_BETTER,
                    0.0, 2.0, new Interval(2, 1, 3), Verdict.LIKELY_REGRESSION, null),
            new MetricComparison("x_ms", "Tick", "ms", LOWER_IS_BETTER,
                    3.0, null, null, Verdict.MISSING_IN_B, null));

    private static final MachineConditions GOOD =
            new MachineConditions("i5-11400H", "6.17.9-2-cachyos", "performance", false, 3900.0, 2700.0, 78.5, true, List.of());
    private static final MachineConditions ON_BATTERY = new MachineConditions("i5-11400H", null, "performance",
            true, 3900.0, 2700.0, null, false, List.of("on battery: the CPU may lower its frequency"));

    private static RunRecord run(String side, int index, MachineConditions conditions, String... notes) {
        var result = new RunResult(2, "chunks-generation", "0.7.7", "25.0.1", 40, List.of(), List.of(notes), null);
        return new RunRecord(side, index, result, conditions);
    }

    private static final String MOD_NOTE = "unclassified systems: com.example.mod.FooSystem";

    /** Runs in ABBA order; B-2 ran on battery; B has a mod whose system is not in the subsystem table. */
    private static final List<RunRecord> RUNS = List.of(
            run("A", 1, GOOD), run("B", 1, GOOD, MOD_NOTE), run("B", 2, ON_BATTERY, MOD_NOTE),
            run("A", 2, GOOD), run("A", 3, GOOD), run("B", 3, GOOD, MOD_NOTE));

    private static String expectedReport() throws IOException {
        try (InputStream in = MarkdownReportTest.class.getResourceAsStream("/expected-report.md")) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    @Test
    void reportMatchesTheExpectedOne() throws IOException {
        assertEquals(expectedReport(), MarkdownReport.generate(SCENARIO, CONFIGURATIONS, METRICS, RUNS, PARAMETERS));
    }

    @Test
    void reportDoesNotDependOnTheSystemLanguage() throws IOException {
        Locale original = Locale.getDefault();
        try {
            // In German (as in Spanish) the decimal separator is a comma.
            Locale.setDefault(Locale.GERMANY);
            assertEquals(expectedReport(), MarkdownReport.generate(SCENARIO, CONFIGURATIONS, METRICS, RUNS, PARAMETERS));
        } finally {
            Locale.setDefault(original);
        }
    }

    @Test
    void summaryListsOnlyTheVerdictsPresent() {
        String report = MarkdownReport.generate(SCENARIO, CONFIGURATIONS,
                METRICS.stream().filter(m -> m.name().equals("tick_p95_ms")).toList(), RUNS, PARAMETERS);
        assertTrue(report.contains("- **No change:** tick_p95_ms"), report);
        assertFalse(report.contains("improvement:"), report);
    }

    @Test
    void warningsAppearAtTheTopOnlyWhenThereAreSome() {
        String withWarnings = MarkdownReport.generate(SCENARIO, CONFIGURATIONS, METRICS, RUNS, PARAMETERS);
        assertTrue(withWarnings.indexOf("## Warnings") < withWarnings.indexOf("## Summary"));

        List<RunRecord> cleanRuns = List.of(run("A", 1, GOOD), run("B", 1, GOOD));
        String withoutWarnings = MarkdownReport.generate(SCENARIO, CONFIGURATIONS, METRICS, cleanRuns, PARAMETERS);
        assertFalse(withoutWarnings.contains("## Warnings"));
    }

    /** Twelve systems, not judged; system_S1_ms costs 1 ms in A, ..., system_S12_ms 12 ms. */
    private static List<MetricComparison> withTwelveSystems() {
        List<MetricComparison> all = new ArrayList<>(METRICS);
        for (int i = 1; i <= 12; i++) {
            all.add(new MetricComparison("system_S" + i + "_ms", "Systems", "ms", LOWER_IS_BETTER,
                    (double) i, i + 0.5, new Interval(0.5, 0.1, 0.9), Verdict.NOT_JUDGED, null));
        }
        return all;
    }

    @Test
    void onlyTheTenMostExpensiveSystemsAreShown() {
        String report = MarkdownReport.generate(SCENARIO, CONFIGURATIONS, withTwelveSystems(), RUNS, PARAMETERS);
        String systems = report.substring(report.indexOf("## Systems"));
        assertTrue(systems.indexOf("| system_S12_ms |") < systems.indexOf("| system_S11_ms |"), systems);
        assertTrue(systems.contains("| system_S3_ms |"), systems);
        assertFalse(systems.contains("| system_S2_ms |"), systems);
        assertFalse(systems.contains("| system_S1_ms |"), systems);
        assertTrue(systems.contains("2 cheaper systems are left out here; every run's result.json has them all."),
                systems);
    }

    /** The packet metrics of two types: SetChunk sent some, ServerMessage nothing on either side. */
    private static List<MetricComparison> withPacketTypes() {
        List<MetricComparison> all = new ArrayList<>(METRICS);
        all.add(new MetricComparison("packets_SetChunk", "Packets", "packets", LOWER_IS_BETTER,
                100.0, 110.0, new Interval(10, 0, 20), Verdict.NOT_JUDGED, null));
        all.add(new MetricComparison("packets_ServerMessage", "Packets", "packets", LOWER_IS_BETTER,
                0.0, 0.0, new Interval(0, 0, 0), Verdict.NOT_JUDGED, null));
        all.add(new MetricComparison("bytes_before_ServerMessage", "Packets", "bytes", LOWER_IS_BETTER,
                0.0, 0.0, new Interval(0, 0, 0), Verdict.NOT_JUDGED, null));
        return all;
    }

    @Test
    void packetTypesThatSentNothingAreLeftOut() {
        // About 200 types are reported in every run; most send nothing in a scenario.
        String report = MarkdownReport.generate(SCENARIO, CONFIGURATIONS, withPacketTypes(), RUNS, PARAMETERS);
        String packets = report.substring(report.indexOf("## Packets"));
        assertTrue(packets.contains("| packets_SetChunk |"), packets);
        assertFalse(packets.contains("ServerMessage"), packets);
        assertTrue(packets.contains("2 rows of packet types that sent nothing are left out here; every run's"
                + " result.json has them all."), packets);
    }

    @Test
    void theSummaryCountsThePacketMetricsInsteadOfNamingThem() {
        String report = MarkdownReport.generate(SCENARIO, CONFIGURATIONS, withPacketTypes(), RUNS, PARAMETERS);
        assertTrue(report.contains("- **Not judged:** tick_max_ms and 3 packet metrics\n"), report);
    }

    @Test
    void theSummaryCountsTheSystemsInsteadOfNamingThem() {
        String report = MarkdownReport.generate(SCENARIO, CONFIGURATIONS, withTwelveSystems(), RUNS, PARAMETERS);
        assertTrue(report.contains("- **Not judged:** tick_max_ms and 12 systems\n"), report);
    }

    @Test
    void notesAppearOnlyWhenThereAreSome() {
        List<RunRecord> quietRuns = List.of(run("A", 1, GOOD), run("B", 1, GOOD));
        String report = MarkdownReport.generate(SCENARIO, CONFIGURATIONS, METRICS, quietRuns, PARAMETERS);
        assertFalse(report.contains("## Notes"), report);
    }

    @Test
    void aNoteOfEveryRunSaysSo() {
        List<RunRecord> runs = List.of(run("A", 1, GOOD, "same"), run("B", 1, GOOD, "same", "only B"));
        String report = MarkdownReport.generate(SCENARIO, CONFIGURATIONS, METRICS, runs, PARAMETERS);
        assertTrue(report.contains("## Notes\n\n- same (all runs)\n- only B (B-1)\n"), report);
    }

    @Test
    void noScenarioParametersSaysNone() {
        var idle = new Scenario("idle", "idle", "quick", "worlds/idle", 1L, 30, 60, 3, 0.05, Map.of(), Map.of(), List.of(), null);
        String report = MarkdownReport.generate(idle, CONFIGURATIONS, METRICS, RUNS, PARAMETERS);
        assertTrue(report.contains("- Scenario parameters: none\n"), report);
    }

    @Test
    void textParametersAreShownAsTheyAre() {
        var smoke = new Scenario("players-smoke", "players-smoke", "quick", "worlds/players-smoke", 1L, 5, 20, 3, 0.05,
                Map.of("players", 1.0, "mode", "fly", "height", 120.5), Map.of(), List.of(), null);
        String report = MarkdownReport.generate(smoke, CONFIGURATIONS, METRICS, RUNS, PARAMETERS);
        assertTrue(report.contains("- Scenario parameters: height=120.5, mode=fly, players=1\n"), report);
    }

    @Test
    void fakePlayersAreShownInsteadOfNone() {
        // With players the world spin-waits between ticks instead of sleeping (decision 0002, Q10).
        var one = new Scenario("players-smoke", "players-smoke", "quick", "worlds/players-smoke", 1L, 5, 20, 3, 0.05,
                Map.of("players", 1.0, "mode", "fly"), Map.of(), List.of(), null);
        var many = new Scenario("network", "network", "quick", "worlds/network", 1L, 5, 20, 3, 0.05,
                Map.of("players", 8.0, "mode", "fly"), Map.of(), List.of(), null);

        String oneReport = MarkdownReport.generate(one, CONFIGURATIONS, METRICS, RUNS, PARAMETERS);
        String manyReport = MarkdownReport.generate(many, CONFIGURATIONS, METRICS, RUNS, PARAMETERS);

        assertTrue(oneReport.contains("- Players: 1 fake player (worlds tick in active mode)\n"), oneReport);
        assertTrue(manyReport.contains("- Players: 8 fake players (worlds tick in active mode)\n"), manyReport);
    }

    @Test
    void noJudgedMetricsSaysNone() {
        var idle = new Scenario("idle", "idle", "quick", "worlds/idle", 1L, 30, 60, 3, 0.05, Map.of(), Map.of(), List.of(), null);
        String report = MarkdownReport.generate(idle, CONFIGURATIONS, METRICS, RUNS, PARAMETERS);
        assertTrue(report.contains("- Judged metrics: none\n"), report);
    }

    @Test
    void noWorldSettingsSaysNone() {
        var allOn = new Scenario("chunks-generation-all-on", "chunks-generation", "quick", "worlds/chunks-generation-all-on",
                1L, 15, 120, 3, 0.05, Map.of(), Map.of(), List.of(), null);
        String report = MarkdownReport.generate(allOn, CONFIGURATIONS, METRICS, RUNS, PARAMETERS);
        assertTrue(report.contains("- World settings: none\n"), report);
    }

    @Test
    void parametersShowTheWorkloadEvenWhenTheNameDiffers() {
        var allOn = new Scenario("chunks-generation-all-on", "chunks-generation", "quick", "worlds/chunks-generation-all-on",
                1L, 15, 120, 3, 0.05, Map.of(), Map.of(), List.of(), null);
        String report = MarkdownReport.generate(allOn, CONFIGURATIONS, METRICS, RUNS, PARAMETERS);
        assertTrue(report.contains("- Workload: chunks-generation\n"), report);
    }

    @Test
    void anUncalibratedScenarioIsWarnedAboutAtTheTop() {
        // Even with clean runs: its verdicts were never checked by a noise test (SPEC labels such results).
        var idle = new Scenario("idle", "idle", "quick", "worlds/idle", 1L, 30, 60, 3, 0.05, Map.of(), Map.of(), List.of(), null);
        List<RunRecord> cleanRuns = List.of(run("A", 1, GOOD), run("B", 1, GOOD));

        String report = MarkdownReport.generate(idle, CONFIGURATIONS, METRICS, cleanRuns, PARAMETERS);

        int section = report.indexOf("## Warnings");
        int warning = report.indexOf("- Scenario not calibrated:");
        assertTrue(section >= 0 && section < warning && warning < report.indexOf("## Summary"), report);
        assertTrue(report.contains("- Calibration: none\n"), report);
    }

    @Test
    void unavailableValuesAreShownAsADash() {
        var unknown = new MachineConditions(null, null, null, null, null, null, null, null, List.of());
        String report = MarkdownReport.generate(SCENARIO, CONFIGURATIONS, METRICS,
                List.of(run("A", 1, unknown)), PARAMETERS);
        assertTrue(report.contains("| A-1 | 0.7.7 | 25.0.1 | — | — | — | — | — | — | — | — |"), report);
    }
}
