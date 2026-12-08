package io.github.tomichalleng.benchmark.orchestrator.statistics;

import io.github.tomichalleng.benchmark.format.Metric;
import io.github.tomichalleng.benchmark.format.Percentiles;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Compares the runs of A with the runs of B, metric by metric.
 *
 * <p>It refuses (with {@link IllegalArgumentException}) anything that would make
 * the comparison quietly weaker or wrong: mixed scenarios, a failed run, a
 * different number of runs per side, or a metric missing from only some runs.
 */
public final class Comparer {

    /** The power at which the report gives the smallest detectable effect. */
    public static final double DETECTION_POWER = 0.8;

    private final Bootstrap bootstrap;
    private final double relativeThreshold;
    private final boolean quickMode;
    private final Set<String> judgedMetrics;
    private final DetectableEffect detectableEffect;

    /**
     * @param judgedMetrics the metrics that get a verdict; every other one is compared but not judged
     *                      ({@link Verdict#NOT_JUDGED}). Every judged metric must be reported by some run.
     * @param detectableEffect estimates, for each judged metric, the smallest effect it can detect
     */
    public Comparer(Bootstrap bootstrap, double relativeThreshold, boolean quickMode, Set<String> judgedMetrics,
            DetectableEffect detectableEffect) {
        this.bootstrap = bootstrap;
        this.relativeThreshold = relativeThreshold;
        this.quickMode = quickMode;
        this.judgedMetrics = Set.copyOf(judgedMetrics);
        this.detectableEffect = detectableEffect;
    }

    /** One comparison per metric, sorted by group and then by name. */
    public List<MetricComparison> compare(List<RunRecord> runs) {
        checkRuns(runs);
        List<RunRecord> runsA = runs.stream().filter(r -> r.side().equals("A")).toList();
        List<RunRecord> runsB = runs.stream().filter(r -> r.side().equals("B")).toList();

        Map<String, Metric> metrics = firstOccurrenceOfEachMetric(runs);
        for (String name : judgedMetrics) {
            if (!metrics.containsKey(name)) {
                throw new IllegalArgumentException("judgedMetrics names " + name + ", which no run reports");
            }
        }

        List<MetricComparison> comparisons = new ArrayList<>();
        for (Metric first : metrics.values()) {
            double[] a = valuesOf(first.name(), runsA);
            double[] b = valuesOf(first.name(), runsB);
            comparisons.add(compareOne(first, a, b));
        }
        comparisons.sort(Comparator.comparing(MetricComparison::group).thenComparing(MetricComparison::name));
        return comparisons;
    }

    private MetricComparison compareOne(Metric metric, double[] a, double[] b) {
        if (a == null) {
            return new MetricComparison(metric.name(), metric.group(), metric.unit(), metric.direction(),
                    null, Percentiles.median(b), null, Verdict.MISSING_IN_A, null);
        }
        if (b == null) {
            return new MetricComparison(metric.name(), metric.group(), metric.unit(), metric.direction(),
                    Percentiles.median(a), null, null, Verdict.MISSING_IN_B, null);
        }
        Interval interval = bootstrap.differenceOfMedians(a, b);
        double medianA = Percentiles.median(a);
        if (!judgedMetrics.contains(metric.name())) {
            return new MetricComparison(metric.name(), metric.group(), metric.unit(), metric.direction(),
                    medianA, Percentiles.median(b), interval, Verdict.NOT_JUDGED, null);
        }
        Verdict verdict = Judge.decide(interval, medianA, metric.direction(), relativeThreshold, quickMode);
        double detectable = detectableEffect.smallest(a, b, relativeThreshold, DETECTION_POWER);
        return new MetricComparison(metric.name(), metric.group(), metric.unit(), metric.direction(),
                medianA, Percentiles.median(b), interval, verdict, Double.isNaN(detectable) ? null : detectable);
    }

    private static void checkRuns(List<RunRecord> runs) {
        if (runs.isEmpty()) {
            throw new IllegalArgumentException("there are no runs to compare");
        }
        String scenario = runs.get(0).result().scenario();
        long countA = 0;
        long countB = 0;
        for (RunRecord run : runs) {
            if (!run.result().scenario().equals(scenario)) {
                throw new IllegalArgumentException("runs of different scenarios: '" + scenario
                        + "' and '" + run.result().scenario() + "' (" + run.name() + ")");
            }
            if (run.result().error() != null) {
                throw new IllegalArgumentException("run " + run.name() + " failed: " + run.result().error());
            }
            if (run.side().equals("A")) {
                countA++;
            } else {
                countB++;
            }
        }
        if (countA != countB) {
            throw new IllegalArgumentException("A has " + countA + " runs and B has " + countB);
        }
    }

    /** The first time each metric name appears, in order; checks that its direction never changes. */
    private static Map<String, Metric> firstOccurrenceOfEachMetric(List<RunRecord> runs) {
        Map<String, Metric> first = new LinkedHashMap<>();
        for (RunRecord run : runs) {
            Set<String> inThisRun = new HashSet<>();
            for (Metric metric : run.result().metrics()) {
                if (!inThisRun.add(metric.name())) {
                    throw new IllegalArgumentException("metric " + metric.name() + " appears more than once in run "
                            + run.name());
                }
                Metric seen = first.putIfAbsent(metric.name(), metric);
                if (seen != null && seen.direction() != metric.direction()) {
                    throw new IllegalArgumentException("metric " + metric.name()
                            + " has a different direction in run " + run.name());
                }
            }
        }
        return first;
    }

    /**
     * The values of a metric in the runs of one side: all of them, or {@code null}
     * if no run of that side has it. If only some runs have it, that is an error.
     */
    private static double[] valuesOf(String name, List<RunRecord> sideRuns) {
        List<Double> values = new ArrayList<>();
        String missingIn = null;
        for (RunRecord run : sideRuns) {
            Metric found = run.result().metrics().stream().filter(m -> m.name().equals(name)).findFirst().orElse(null);
            if (found == null) {
                missingIn = run.name();
            } else {
                values.add(found.value());
            }
        }
        if (values.isEmpty()) {
            return null;
        }
        if (missingIn != null) {
            throw new IllegalArgumentException("metric " + name + " is missing in run " + missingIn);
        }
        return values.stream().mapToDouble(Double::doubleValue).toArray();
    }
}
