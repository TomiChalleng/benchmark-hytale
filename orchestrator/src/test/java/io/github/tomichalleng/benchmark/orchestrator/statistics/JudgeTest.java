package io.github.tomichalleng.benchmark.orchestrator.statistics;

import static io.github.tomichalleng.benchmark.format.Direction.HIGHER_IS_BETTER;
import static io.github.tomichalleng.benchmark.format.Direction.LOWER_IS_BETTER;
import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.tomichalleng.benchmark.format.Direction;
import org.junit.jupiter.api.Test;

/**
 * Turns an interval of B − A into a verdict. All cases use a 5 % threshold and,
 * unless stated otherwise, a median of 100 in A, so a difference of 5 is 5 %.
 */
class JudgeTest {

    private static final double THRESHOLD = 0.05;

    private static Verdict full(double estimate, double lower, double upper, Direction direction) {
        return Judge.decide(new Interval(estimate, lower, upper), 100, direction, THRESHOLD, false);
    }

    private static Verdict quick(double estimate, double lower, double upper, Direction direction) {
        return Judge.decide(new Interval(estimate, lower, upper), 100, direction, THRESHOLD, true);
    }

    @Test
    void clearDropOfALowerIsBetterMetricIsAnImprovement() {
        assertEquals(Verdict.IMPROVEMENT, full(-10, -12, -8, LOWER_IS_BETTER));
    }

    @Test
    void inQuickModeTheSameCasesAreOnlyLikely() {
        assertEquals(Verdict.LIKELY_IMPROVEMENT, quick(-10, -12, -8, LOWER_IS_BETTER));
        assertEquals(Verdict.LIKELY_REGRESSION, quick(10, 8, 12, LOWER_IS_BETTER));
    }

    @Test
    void clearRiseOfALowerIsBetterMetricIsARegression() {
        assertEquals(Verdict.REGRESSION, full(10, 8, 12, LOWER_IS_BETTER));
    }

    @Test
    void clearRiseOfAHigherIsBetterMetricIsAnImprovement() {
        assertEquals(Verdict.IMPROVEMENT, full(10, 8, 12, HIGHER_IS_BETTER));
    }

    @Test
    void intervalInsideTheThresholdIsNoChange() {
        assertEquals(Verdict.NO_CHANGE, full(-1, -3, 2, LOWER_IS_BETTER));
    }

    @Test
    void realButTinyChangeIsNoChange() {
        // The interval excludes zero, but the whole change is smaller than the threshold.
        assertEquals(Verdict.NO_CHANGE, full(-3, -4, -2, LOWER_IS_BETTER));
    }

    @Test
    void improvementWhoseIntervalReachesIntoTheThresholdStillCounts() {
        assertEquals(Verdict.IMPROVEMENT, full(-6, -7, -1, LOWER_IS_BETTER));
    }

    @Test
    void wideIntervalIsInconclusive() {
        assertEquals(Verdict.INCONCLUSIVE, full(-8, -20, 4, LOWER_IS_BETTER));
    }

    @Test
    void zeroMedianInAUsesTheAbsoluteDifference() {
        // For example, ticks over budget: 0 in A. A relative change cannot be computed.
        assertEquals(Verdict.NO_CHANGE,
                Judge.decide(new Interval(0, 0, 0), 0, LOWER_IS_BETTER, THRESHOLD, false));
        assertEquals(Verdict.REGRESSION,
                Judge.decide(new Interval(2, 1, 3), 0, LOWER_IS_BETTER, THRESHOLD, false));
        assertEquals(Verdict.INCONCLUSIVE,
                Judge.decide(new Interval(1, -1, 3), 0, LOWER_IS_BETTER, THRESHOLD, false));
    }

    @Test
    void verdictsHaveTheirReportText() {
        assertEquals("likely regression", Verdict.LIKELY_REGRESSION.text());
        assertEquals("missing in A", Verdict.MISSING_IN_A.text());
    }
}
