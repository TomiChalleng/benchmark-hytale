package io.github.tomichalleng.benchmark.agent;

import io.github.tomichalleng.benchmark.format.Direction;
import io.github.tomichalleng.benchmark.format.Metric;
import io.github.tomichalleng.benchmark.format.Percentiles;
import java.util.Arrays;
import java.util.List;

/** Turns the tick durations of the window into the metrics of the {@code Tick} group. */
public final class TickSummary {

    private static final String GROUP = "Tick";
    private static final double NANOS_PER_MS = 1_000_000.0;

    private TickSummary() {
    }

    /**
     * @param durationsNanos the ticks of the window; at least one
     * @param budgetMs       the time one tick may take (33 ms at 30 TPS)
     */
    public static List<Metric> metrics(long[] durationsNanos, double budgetMs) {
        double[] ms = Arrays.stream(durationsNanos).mapToDouble(d -> d / NANOS_PER_MS).toArray();
        long overBudget = Arrays.stream(ms).filter(d -> d > budgetMs).count();
        return List.of(
                time("tick_mean_ms", Arrays.stream(ms).average().orElseThrow()),
                time("tick_p50_ms", Percentiles.nearestRank(ms, 50)),
                time("tick_p95_ms", Percentiles.nearestRank(ms, 95)),
                time("tick_p99_ms", Percentiles.nearestRank(ms, 99)),
                time("tick_max_ms", Arrays.stream(ms).max().orElseThrow()),
                new Metric("ticks_over_budget", GROUP, "ticks", Direction.LOWER_IS_BETTER, overBudget),
                new Metric("ticks_measured", GROUP, "ticks", Direction.HIGHER_IS_BETTER, ms.length));
    }

    private static Metric time(String name, double value) {
        return new Metric(name, GROUP, "ms", Direction.LOWER_IS_BETTER, value);
    }
}
