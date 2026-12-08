package io.github.tomichalleng.benchmark.orchestrator.statistics;

import io.github.tomichalleng.benchmark.format.Direction;

/**
 * The comparison of one metric between A and B.
 *
 * <p>{@code medianA}, {@code medianB} and {@code interval} are boxed so they can be
 * {@code null} when the metric is missing on one side ({@link Verdict#MISSING_IN_A}
 * or {@link Verdict#MISSING_IN_B}).
 *
 * <p>{@code detectableEffect} is the smallest relative effect the verdict would find with 80 %
 * probability, given this comparison's noise ({@link DetectableEffect}); {@code null} for metrics
 * that are not judged, are missing on one side or have no relative scale.
 */
public record MetricComparison(String name, String group, String unit, Direction direction,
        Double medianA, Double medianB, Interval interval, Verdict verdict, Double detectableEffect) {
}
