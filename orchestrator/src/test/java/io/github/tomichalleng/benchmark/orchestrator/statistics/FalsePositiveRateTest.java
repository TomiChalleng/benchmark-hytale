package io.github.tomichalleng.benchmark.orchestrator.statistics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.tomichalleng.benchmark.format.Direction;
import io.github.tomichalleng.benchmark.format.Percentiles;
import java.util.Locale;
import java.util.SplittableRandom;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * How often the quick mode gives a "likely" verdict when A and B are the same (an A/A comparison).
 *
 * <p>Both sides draw their runs from the same normal distribution, so every "likely improvement"
 * or "likely regression" is a false positive. Each comparison goes through the real bootstrap
 * (10,000 resamples, 95 %, seed 42) and the real {@link Judge}, as the quick mode does. The table
 * this prints is an input for the quick-mode calibration (Task 13, note 0007).
 *
 * <p>Without a threshold, with 3 runs per side, the interval only excludes zero when every run of
 * one side is above every run of the other: 2 of the 20 equally likely orderings (10 %). With 4 or 5
 * runs it also excludes zero when one run is out of place, because fewer than 2.5 % of the resamples
 * put that run at the median: an independent simulation (numpy, other seeds, 3,000 comparisons)
 * gave 7.7 % with 4 runs and 3.1 % with 5, not the 2 of 70 (2.9 %) and 2 of 252 (0.8 %) that
 * full separation alone would give.
 */
class FalsePositiveRateTest {

    private static final int COMPARISONS = 2_000;
    private static final int[] RUNS_PER_SIDE = {3, 4, 5};
    private static final double[] COEFFICIENTS_OF_VARIATION = {0.01, 0.03, 0.05};
    /** The relative threshold of the quick mode today (scenarios/chunks-generation.json). */
    private static final double THRESHOLD = 0.05;
    private static final double MEAN = 100;

    private static final Bootstrap BOOTSTRAP = new Bootstrap(10_000, 0.95, 42L);

    /** False positives per cell [runs per side][coefficient of variation], without and with the threshold. */
    private static final int[][] withoutThreshold = new int[RUNS_PER_SIDE.length][COEFFICIENTS_OF_VARIATION.length];
    private static final int[][] withThreshold = new int[RUNS_PER_SIDE.length][COEFFICIENTS_OF_VARIATION.length];

    @BeforeAll
    static void simulate() {
        for (int r = 0; r < RUNS_PER_SIDE.length; r++) {
            for (int c = 0; c < COEFFICIENTS_OF_VARIATION.length; c++) {
                // The same seed in every cell: each cell judges the same standard normal draws, scaled.
                SplittableRandom random = new SplittableRandom(42L);
                double sd = COEFFICIENTS_OF_VARIATION[c] * MEAN;
                for (int i = 0; i < COMPARISONS; i++) {
                    double[] a = draw(random, RUNS_PER_SIDE[r], sd);
                    double[] b = draw(random, RUNS_PER_SIDE[r], sd);
                    Interval ci = BOOTSTRAP.differenceOfMedians(a, b);
                    double medianA = Percentiles.median(a);
                    if (isLikely(Judge.decide(ci, medianA, Direction.LOWER_IS_BETTER, 0, true))) {
                        withoutThreshold[r][c]++;
                    }
                    if (isLikely(Judge.decide(ci, medianA, Direction.LOWER_IS_BETTER, THRESHOLD, true))) {
                        withThreshold[r][c]++;
                    }
                }
            }
        }
        printTable();
    }

    @Test
    void withoutAThresholdThreeRunsPerSideGiveAboutTenPercent() {
        assertEquals(0.10, rate(withoutThreshold, 0, 1), 0.03);
    }

    @Test
    void withoutAThresholdFourAndFiveRunsPerSideAgreeWithTheIndependentSimulation() {
        assertEquals(0.077, rate(withoutThreshold, 1, 1), 0.02);
        assertEquals(0.031, rate(withoutThreshold, 2, 1), 0.01);
    }

    @Test
    void moreRunsPerSideGiveFewerFalsePositives() {
        for (int c = 0; c < COEFFICIENTS_OF_VARIATION.length; c++) {
            assertTrue(withoutThreshold[1][c] < withoutThreshold[0][c], "4 vs 3 runs, no threshold");
            assertTrue(withoutThreshold[2][c] < withoutThreshold[1][c], "5 vs 4 runs, no threshold");
        }
        for (int c = 1; c < COEFFICIENTS_OF_VARIATION.length; c++) {
            assertTrue(withThreshold[1][c] < withThreshold[0][c], "4 vs 3 runs, CV " + COEFFICIENTS_OF_VARIATION[c]);
            assertTrue(withThreshold[2][c] < withThreshold[1][c], "5 vs 4 runs, CV " + COEFFICIENTS_OF_VARIATION[c]);
        }
    }

    @Test
    void withoutAThresholdTheNoiseLevelDoesNotMatter() {
        // Without a threshold only the signs of the differences matter, and scaling the same draws keeps them.
        for (int r = 0; r < RUNS_PER_SIDE.length; r++) {
            assertEquals(withoutThreshold[r][0], withoutThreshold[r][1], "runs per side " + RUNS_PER_SIDE[r]);
            assertEquals(withoutThreshold[r][0], withoutThreshold[r][2], "runs per side " + RUNS_PER_SIDE[r]);
        }
    }

    @Test
    void theThresholdNeverAddsFalsePositives() {
        for (int r = 0; r < RUNS_PER_SIDE.length; r++) {
            for (int c = 0; c < COEFFICIENTS_OF_VARIATION.length; c++) {
                assertTrue(withThreshold[r][c] <= withoutThreshold[r][c],
                        "runs per side " + RUNS_PER_SIDE[r] + ", CV " + COEFFICIENTS_OF_VARIATION[c]);
            }
        }
    }

    private static double[] draw(SplittableRandom random, int runs, double sd) {
        double[] values = new double[runs];
        for (int i = 0; i < runs; i++) {
            values[i] = MEAN + sd * random.nextGaussian();
        }
        return values;
    }

    private static boolean isLikely(Verdict verdict) {
        return verdict == Verdict.LIKELY_IMPROVEMENT || verdict == Verdict.LIKELY_REGRESSION;
    }

    private static double rate(int[][] counts, int r, int c) {
        return counts[r][c] / (double) COMPARISONS;
    }

    private static void printTable() {
        StringBuilder table = new StringBuilder();
        table.append(String.format(Locale.ROOT,
                "False positives per metric in A/A comparisons (%d per cell), threshold %.0f %% (0 %% in brackets)%n",
                COMPARISONS, 100 * THRESHOLD));
        table.append("| Runs per side |");
        for (double cv : COEFFICIENTS_OF_VARIATION) {
            table.append(String.format(Locale.ROOT, " CV %.0f %% |", 100 * cv));
        }
        table.append(System.lineSeparator());
        for (int r = 0; r < RUNS_PER_SIDE.length; r++) {
            table.append(String.format(Locale.ROOT, "| %d |", RUNS_PER_SIDE[r]));
            for (int c = 0; c < COEFFICIENTS_OF_VARIATION.length; c++) {
                table.append(String.format(Locale.ROOT, " %.2f %% (%.2f %%) |",
                        100 * rate(withThreshold, r, c), 100 * rate(withoutThreshold, r, c)));
            }
            table.append(System.lineSeparator());
        }
        System.out.print(table);
    }
}
