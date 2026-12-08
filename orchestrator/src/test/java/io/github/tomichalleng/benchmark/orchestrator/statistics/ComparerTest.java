package io.github.tomichalleng.benchmark.orchestrator.statistics;

import static io.github.tomichalleng.benchmark.format.Direction.HIGHER_IS_BETTER;
import static io.github.tomichalleng.benchmark.format.Direction.LOWER_IS_BETTER;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.tomichalleng.benchmark.format.MachineConditions;
import io.github.tomichalleng.benchmark.format.Metric;
import io.github.tomichalleng.benchmark.format.RunResult;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Groups the runs by metric and side, and produces one comparison per metric. */
class ComparerTest {

    private static final MachineConditions CONDITIONS =
            new MachineConditions("cpu", "6.17.9-2-cachyos", "performance", false, null, null, null, true, List.of());
    private static final Comparer COMPARER = comparer(Set.of("tick_p95_ms"));

    /** A comparer with the report's statistics; fewer Monte Carlo draws keep the tests fast. */
    private static Comparer comparer(Set<String> judgedMetrics) {
        var bootstrap = new Bootstrap(10_000, 0.95, 42L);
        return new Comparer(bootstrap, 0.05, false, judgedMetrics, new DetectableEffect(bootstrap, 42L, 200));
    }

    private static RunRecord run(String side, int index, String scenario, String error, Metric... metrics) {
        var result = new RunResult(2, scenario, "0.7.7", "25.0.1", 40, List.of(metrics), List.of(), error);
        return new RunRecord(side, index, result, CONDITIONS);
    }

    private static RunRecord run(String side, int index, Metric... metrics) {
        return run(side, index, "chunks-generation", null, metrics);
    }

    private static Metric p95(double value) {
        return new Metric("tick_p95_ms", "Tick", "ms", LOWER_IS_BETTER, value);
    }

    /** Three runs per side with tick_p95_ms: A = {10, 11, 12}, B = {20, 21, 22}. */
    private static List<RunRecord> threeAndThree() {
        return new ArrayList<>(List.of(
                run("A", 1, p95(10)), run("B", 1, p95(20)), run("B", 2, p95(21)),
                run("A", 2, p95(11)), run("A", 3, p95(12)), run("B", 3, p95(22))));
    }

    @Test
    void computesMediansPerSide() {
        List<MetricComparison> result = COMPARER.compare(threeAndThree());
        assertEquals(1, result.size());
        MetricComparison c = result.get(0);
        assertEquals("tick_p95_ms", c.name());
        assertEquals(11.0, c.medianA());
        assertEquals(21.0, c.medianB());
        assertEquals(new Interval(10, 8, 12), c.interval());
        assertEquals(Verdict.REGRESSION, c.verdict());
    }

    @Test
    void metricOnOnlyOneSideIsNotCompared() {
        Metric extra = new Metric("x", "Tick", "ms", LOWER_IS_BETTER, 1);
        List<RunRecord> runs = List.of(
                run("A", 1, p95(10)), run("B", 1, p95(20), extra), run("B", 2, p95(21), extra),
                run("A", 2, p95(11)), run("A", 3, p95(12)), run("B", 3, p95(22), extra));
        MetricComparison x = COMPARER.compare(runs).stream().filter(c -> c.name().equals("x")).findFirst().orElseThrow();
        assertEquals(Verdict.MISSING_IN_A, x.verdict());
        assertNull(x.interval());
        assertNull(x.medianA());
    }

    @Test
    void aMetricNotJudgedKeepsItsMediansAndInterval() {
        var comparer = comparer(Set.of());
        MetricComparison c = comparer.compare(threeAndThree()).get(0);
        assertEquals(11.0, c.medianA());
        assertEquals(21.0, c.medianB());
        assertEquals(new Interval(10, 8, 12), c.interval());
        assertEquals(Verdict.NOT_JUDGED, c.verdict());
    }

    @Test
    void aMetricNotJudgedOnOnlyOneSideIsStillMissing() {
        // "Missing" says more than "not judged": a side does not measure it at all.
        var comparer = comparer(Set.of());
        Metric extra = new Metric("x", "Tick", "ms", LOWER_IS_BETTER, 1);
        List<RunRecord> runs = List.of(
                run("A", 1, p95(10)), run("B", 1, p95(20), extra), run("B", 2, p95(21), extra),
                run("A", 2, p95(11)), run("A", 3, p95(12)), run("B", 3, p95(22), extra));
        MetricComparison x = comparer.compare(runs).stream().filter(c -> c.name().equals("x")).findFirst().orElseThrow();
        assertEquals(Verdict.MISSING_IN_A, x.verdict());
    }

    @Test
    void aJudgedMetricThatNoRunReportsFails() {
        // A typo in the scenario would otherwise leave the metric without a verdict, silently.
        var comparer = comparer(Set.of("tick_p95_ms", "tick_max_ms"));
        var e = assertThrows(IllegalArgumentException.class, () -> comparer.compare(threeAndThree()));
        assertTrue(e.getMessage().contains("judgedMetrics") && e.getMessage().contains("tick_max_ms"),
                e.getMessage());
    }

    @Test
    void onlyJudgedMetricsGetAVerdict() {
        var comparer = comparer(Set.of("tick_p95_ms"));
        Metric extra = new Metric("x", "Tick", "ms", LOWER_IS_BETTER, 1);
        List<RunRecord> runs = List.of(
                run("A", 1, p95(10), extra), run("B", 1, p95(20), extra), run("B", 2, p95(21), extra),
                run("A", 2, p95(11), extra), run("A", 3, p95(12), extra), run("B", 3, p95(22), extra));
        List<MetricComparison> all = comparer.compare(runs);
        assertEquals(Verdict.REGRESSION, all.stream().filter(c -> c.name().equals("tick_p95_ms")).findFirst().orElseThrow().verdict());
        assertEquals(Verdict.NOT_JUDGED, all.stream().filter(c -> c.name().equals("x")).findFirst().orElseThrow().verdict());
    }

    @Test
    void notJudgedMetricsHaveNoDetectableEffect() {
        Metric extra = new Metric("x", "Tick", "ms", LOWER_IS_BETTER, 1);
        Metric onlyB = new Metric("y", "Tick", "ms", LOWER_IS_BETTER, 1);
        List<RunRecord> runs = List.of(
                run("A", 1, p95(10), extra), run("B", 1, p95(20), extra, onlyB), run("B", 2, p95(21), extra, onlyB),
                run("A", 2, p95(11), extra), run("A", 3, p95(12), extra), run("B", 3, p95(22), extra, onlyB));
        List<MetricComparison> all = comparer(Set.of("tick_p95_ms", "y")).compare(runs);
        assertTrue(byName(all, "tick_p95_ms").detectableEffect() >= 0.05);
        assertNull(byName(all, "x").detectableEffect());
        assertNull(byName(all, "y").detectableEffect());
    }

    private static MetricComparison byName(List<MetricComparison> all, String name) {
        return all.stream().filter(c -> c.name().equals(name)).findFirst().orElseThrow();
    }

    @Test
    void metricMissingFromSomeRunsOfASideFails() {
        // Comparing with fewer values than runs would hide a problem: it must fail.
        List<RunRecord> runs = threeAndThree();
        runs.set(3, run("A", 2));
        var e = assertThrows(IllegalArgumentException.class, () -> COMPARER.compare(runs));
        assertTrue(e.getMessage().contains("tick_p95_ms") && e.getMessage().contains("A-2"), e.getMessage());
    }

    @Test
    void unequalRunCountsFail() {
        List<RunRecord> runs = threeAndThree();
        runs.remove(5);
        assertThrows(IllegalArgumentException.class, () -> COMPARER.compare(runs));
    }

    @Test
    void mixedScenariosFail() {
        List<RunRecord> runs = threeAndThree();
        runs.set(0, run("A", 1, "idle", null, p95(10)));
        assertThrows(IllegalArgumentException.class, () -> COMPARER.compare(runs));
    }

    @Test
    void runWithAnErrorFails() {
        List<RunRecord> runs = threeAndThree();
        runs.set(2, run("B", 2, "chunks-generation", "tick source unavailable", p95(21)));
        var e = assertThrows(IllegalArgumentException.class, () -> COMPARER.compare(runs));
        assertTrue(e.getMessage().contains("B-2") && e.getMessage().contains("tick source unavailable"), e.getMessage());
    }

    @Test
    void aMetricRepeatedInOneRunFails() {
        List<RunRecord> runs = threeAndThree();
        runs.set(0, run("A", 1, p95(10), p95(10.5)));
        var e = assertThrows(IllegalArgumentException.class, () -> COMPARER.compare(runs));
        assertTrue(e.getMessage().contains("tick_p95_ms"), e.getMessage());
        assertTrue(e.getMessage().contains("A-1"), e.getMessage());
    }

    @Test
    void differentDirectionFails() {
        List<RunRecord> runs = threeAndThree();
        runs.set(1, run("B", 1, new Metric("tick_p95_ms", "Tick", "ms", HIGHER_IS_BETTER, 20)));
        assertThrows(IllegalArgumentException.class, () -> COMPARER.compare(runs));
    }

    @Test
    void outputSortedByGroupAndName() {
        Metric mean = new Metric("tick_mean_ms", "Tick", "ms", LOWER_IS_BETTER, 5);
        Metric total = new Metric("generation_total_ms", "Chunks", "ms", LOWER_IS_BETTER, 900);
        List<RunRecord> runs = new ArrayList<>();
        for (String side : List.of("A", "B")) {
            for (int i = 1; i <= 3; i++) {
                runs.add(run(side, i, p95(10), mean, total));
            }
        }
        List<String> names = COMPARER.compare(runs).stream().map(MetricComparison::name).toList();
        assertEquals(List.of("generation_total_ms", "tick_mean_ms", "tick_p95_ms"), names);
    }
}
