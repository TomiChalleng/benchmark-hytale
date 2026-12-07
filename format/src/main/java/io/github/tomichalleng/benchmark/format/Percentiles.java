package io.github.tomichalleng.benchmark.format;

import java.util.Arrays;

/**
 * Median and percentiles. The agent and the orchestrator use this same definition,
 * so that "p95" means the same thing on both sides.
 */
public final class Percentiles {

    private Percentiles() {
        // Static methods only: no objects of this class are created.
    }

    /**
     * Percentile by the nearest-rank method: the value at position
     * {@code ceil(p · n / 100) − 1} of the sorted values.
     *
     * @param values values in any order; they are not modified
     * @param p      percentile, greater than 0 and at most 100
     */
    public static double nearestRank(double[] values, double p) {
        if (!(p > 0 && p <= 100)) {
            throw new IllegalArgumentException("percentile must be in (0, 100] (is " + p + ")");
        }
        double[] sorted = sortedCopy(values);
        double rank = p * sorted.length / 100.0;
        // In floating point p·n/100 can land a hair above a whole number (for example
        // 2.500000000000002 · 10000 / 100): treat that as the whole number, or ceil would skip one rank.
        double whole = Math.rint(rank);
        if (Math.abs(rank - whole) < 1e-9) {
            rank = whole;
        }
        int position = (int) Math.ceil(rank) - 1;
        return sorted[position];
    }

    /** Median; with an even number of values, the mean of the two middle ones. */
    public static double median(double[] values) {
        double[] sorted = sortedCopy(values);
        int n = sorted.length;
        if (n % 2 == 1) {
            return sorted[n / 2];
        }
        return (sorted[n / 2 - 1] + sorted[n / 2]) / 2.0;
    }

    private static double[] sortedCopy(double[] values) {
        if (values.length == 0) {
            throw new IllegalArgumentException("no values");
        }
        double[] copy = Arrays.copyOf(values, values.length);
        Arrays.sort(copy);
        return copy;
    }
}
