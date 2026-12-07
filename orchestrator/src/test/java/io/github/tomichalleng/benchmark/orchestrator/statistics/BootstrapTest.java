package io.github.tomichalleng.benchmark.orchestrator.statistics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * Confidence interval of the difference of medians (B − A) by bootstrap.
 *
 * <p>Each resample draws, with replacement, as many values from A as A has and
 * as many from B as B has, and computes median(B) − median(A). The interval
 * goes from the 2.5th to the 97.5th percentile of those differences.
 */
class BootstrapTest {

    private static final Bootstrap BOOTSTRAP = new Bootstrap(10_000, 0.95, 42L);

    @Test
    void separatedSamplesGiveAnIntervalThatExcludesZero() {
        // With 3 values per side, the median of a resample can only be one of those 3,
        // so the difference ranges from 20 − 12 = 8 to 22 − 10 = 12.
        Interval ci = BOOTSTRAP.differenceOfMedians(new double[] {10, 11, 12}, new double[] {20, 21, 22});
        assertEquals(10, ci.estimate());
        assertEquals(8, ci.lower());
        assertEquals(12, ci.upper());
    }

    @Test
    void overlappingSamplesGiveAnIntervalThatIncludesZero() {
        Interval ci = BOOTSTRAP.differenceOfMedians(new double[] {10, 12, 14}, new double[] {11, 13, 15});
        assertTrue(ci.lower() < 0, "lower = " + ci.lower());
        assertTrue(ci.upper() > 0, "upper = " + ci.upper());
    }

    @Test
    void identicalSamplesGiveZero() {
        Interval ci = BOOTSTRAP.differenceOfMedians(new double[] {5, 5, 5}, new double[] {5, 5, 5});
        assertEquals(new Interval(0, 0, 0), ci);
    }

    @Test
    void theSameSeedGivesTheSameResult() {
        double[] a = {10.1, 12.7, 11.3, 9.8};
        double[] b = {10.9, 11.4, 12.2, 10.0};
        Interval first = new Bootstrap(10_000, 0.95, 7L).differenceOfMedians(a, b);
        Interval second = new Bootstrap(10_000, 0.95, 7L).differenceOfMedians(a, b);
        assertEquals(first, second);
    }

    @Test
    void sidesOfDifferentSizesWork() {
        Interval ci = BOOTSTRAP.differenceOfMedians(new double[] {1, 2, 3}, new double[] {11, 12, 13, 14});
        assertEquals(10.5, ci.estimate());
        assertTrue(ci.lower() > 0);
    }
}
