package io.github.tomichalleng.benchmark.orchestrator.statistics;

import io.github.tomichalleng.benchmark.format.Direction;

/**
 * The comparison of one metric between A and B.
 *
 * <p>{@code medianA}, {@code medianB} and {@code interval} are boxed so they can be
 * {@code null} when the metric is missing on one side ({@link Verdict#MISSING_IN_A}
 * or {@link Verdict#MISSING_IN_B}).
 */
public record MetricComparison(String name, String group, String unit, Direction direction,
        Double medianA, Double medianB, Interval interval, Verdict verdict) {
}
