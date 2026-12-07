package io.github.tomichalleng.benchmark.orchestrator.report;

/**
 * The statistical settings of a comparison, printed at the end of the report
 * so that anyone can reproduce it.
 *
 * @param resamples         bootstrap resamples
 * @param level             confidence level, for example 0.95
 * @param seed              bootstrap seed
 * @param relativeThreshold smallest effect that counts as a change, for example 0.05 = 5 %
 * @param runsPerSide       runs of A and of B
 */
public record StatisticsParameters(int resamples, double level, long seed, double relativeThreshold, int runsPerSide) {
}
