package io.github.tomichalleng.benchmark.orchestrator.statistics;

/**
 * A point estimate with its confidence interval.
 *
 * @param estimate the observed value, for example median(B) − median(A)
 * @param lower    lower end of the interval
 * @param upper    upper end of the interval
 */
public record Interval(double estimate, double lower, double upper) {
}
