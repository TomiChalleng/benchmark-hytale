package io.github.tomichalleng.benchmark.agent;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.tomichalleng.benchmark.format.Direction;
import io.github.tomichalleng.benchmark.format.Metric;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

/** Turning the tick durations of the window into the Tick metrics. */
class TickSummaryTest {

    private static final long MILLISECOND = 1_000_000;

    /** 100 ticks lasting 1, 2, ..., 100 ms. */
    private static Map<String, Metric> hundredTicks() {
        long[] durations = new long[100];
        for (int i = 0; i < 100; i++) {
            durations[i] = (i + 1) * MILLISECOND;
        }
        List<Metric> metrics = TickSummary.metrics(durations, 33);
        return metrics.stream().collect(Collectors.toMap(Metric::name, Function.identity()));
    }

    @Test
    void summarizesAHundredTicks() {
        Map<String, Metric> m = hundredTicks();
        assertEquals(50.5, m.get("tick_mean_ms").value(), 1e-9);
        assertEquals(50, m.get("tick_p50_ms").value());
        assertEquals(95, m.get("tick_p95_ms").value());
        assertEquals(99, m.get("tick_p99_ms").value());
        assertEquals(100, m.get("tick_max_ms").value());
        assertEquals(67, m.get("ticks_over_budget").value()); // 34 to 100 ms
        assertEquals(100, m.get("ticks_measured").value());
    }

    @Test
    void producesExactlyTheTickMetrics() {
        assertEquals(List.of("tick_mean_ms", "tick_p50_ms", "tick_p95_ms", "tick_p99_ms", "tick_max_ms",
                "ticks_over_budget", "ticks_measured"),
                TickSummary.metrics(new long[] {MILLISECOND}, 33).stream().map(Metric::name).toList());
    }

    @Test
    void unitsGroupAndDirections() {
        Map<String, Metric> m = hundredTicks();
        m.values().forEach(metric -> assertEquals("Tick", metric.group(), metric.name()));
        assertEquals("ms", m.get("tick_p95_ms").unit());
        assertEquals("ticks", m.get("ticks_over_budget").unit());
        assertEquals("ticks", m.get("ticks_measured").unit());
        assertEquals(Direction.LOWER_IS_BETTER, m.get("tick_p95_ms").direction());
        assertEquals(Direction.LOWER_IS_BETTER, m.get("ticks_over_budget").direction());
        assertEquals(Direction.HIGHER_IS_BETTER, m.get("ticks_measured").direction());
    }
}
