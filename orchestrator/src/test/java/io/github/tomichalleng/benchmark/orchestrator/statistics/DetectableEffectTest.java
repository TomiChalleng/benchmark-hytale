package io.github.tomichalleng.benchmark.orchestrator.statistics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class DetectableEffectTest {

    private static final Bootstrap BOOTSTRAP = new Bootstrap(10_000, 0.95, 42L);
    private static final DetectableEffect DETECTABLE = new DetectableEffect(BOOTSTRAP, 42L, 2_000);

    /** Five values around 100 whose coefficient of variation is exactly {@code cv}. */
    private static double[] withCv(double cv) {
        double[] steps = {-2, -1, 0, 1, 2};
        double sd = Math.sqrt(2.5); // sample standard deviation of the steps
        double[] values = new double[steps.length];
        for (int i = 0; i < steps.length; i++) {
            values[i] = 100 * (1 + cv * steps[i] / sd);
        }
        return values;
    }

    @Test
    void matchesTheResearchNoteTable() {
        // docs/research/statistics-for-benchmark-comparisons.md, section 3: 5 runs per side, 80 % power.
        double low = DETECTABLE.smallest(withCv(0.015), withCv(0.015), 0.05, 0.8);
        double mid = DETECTABLE.smallest(withCv(0.05), withCv(0.05), 0.05, 0.8);
        // The note gives about 6 %; the real rule lands at 6.5 %, so the upper end has half a step of room.
        assertTrue(low >= 0.055 && low <= 0.07, "CV 1.5 %: " + low);
        assertTrue(mid >= 0.11 && mid <= 0.13, "CV 5 %: " + mid);
    }

    @Test
    void noNoiseGivesTheThreshold() {
        double[] flat = {100, 100, 100, 100, 100};
        assertEquals(0.05, DETECTABLE.smallest(flat, flat, 0.05, 0.8), 1e-12);
    }

    @Test
    void theSameSeedGivesTheSameResult() {
        var other = new DetectableEffect(BOOTSTRAP, 42L, 2_000);
        assertEquals(DETECTABLE.smallest(withCv(0.03), withCv(0.04), 0.05, 0.8),
                other.smallest(withCv(0.03), withCv(0.04), 0.05, 0.8));
    }

    @Test
    void tooMuchNoiseIsBeyondOneHundredPercent() {
        assertEquals(Double.POSITIVE_INFINITY, DETECTABLE.smallest(withCv(1.0), withCv(1.0), 0.05, 0.8));
    }

    @Test
    void aZeroMeanHasNoRelativeEffect() {
        double[] zeros = {0, 0, 0, 0, 0};
        assertTrue(Double.isNaN(DETECTABLE.smallest(zeros, zeros, 0.05, 0.8)));
    }
}
