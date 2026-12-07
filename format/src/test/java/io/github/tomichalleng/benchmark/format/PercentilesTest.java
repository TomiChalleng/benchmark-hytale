package io.github.tomichalleng.benchmark.format;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

/**
 * Percentiles by the nearest-rank method: percentile p of n sorted values is
 * the value at position ceil(p/100 · n) − 1 (counting from 0). The agent and
 * the orchestrator both use this definition, which is why it lives in the
 * shared format module.
 */
class PercentilesTest {

    /** Returns {1, 2, ..., 100}. */
    private static double[] oneToHundred() {
        double[] values = new double[100];
        for (int i = 0; i < 100; i++) {
            values[i] = i + 1;
        }
        return values;
    }

    @Test
    void nearestRankOfOneToHundred() {
        double[] v = oneToHundred();
        assertEquals(50, Percentiles.nearestRank(v, 50));
        assertEquals(95, Percentiles.nearestRank(v, 95));
        assertEquals(99, Percentiles.nearestRank(v, 99));
        assertEquals(100, Percentiles.nearestRank(v, 100));
    }

    @Test
    void nearestRankIsNotFooledByFloatingPoint() {
        // The bootstrap asks for 100 * (1 - 0.95) / 2, which is 2.500000000000002 in floating
        // point: of 10,000 values it must still take the 250th, not the 251st.
        double[] v = new double[10_000];
        for (int i = 0; i < v.length; i++) {
            v[i] = i + 1;
        }
        assertEquals(250, Percentiles.nearestRank(v, 100 * (1 - 0.95) / 2));
    }

    @Test
    void nearestRankWithASingleValue() {
        double[] v = {7};
        assertEquals(7, Percentiles.nearestRank(v, 1));
        assertEquals(7, Percentiles.nearestRank(v, 50));
        assertEquals(7, Percentiles.nearestRank(v, 100));
    }

    @Test
    void nearestRankDoesNotNeedSortedInput() {
        assertEquals(3, Percentiles.nearestRank(new double[] {5, 1, 4, 2, 3}, 50));
    }

    @Test
    void medianOfAnOddCount() {
        assertEquals(2, Percentiles.median(new double[] {3, 1, 2}));
    }

    @Test
    void medianOfAnEvenCountIsTheMeanOfTheTwoMiddleValues() {
        assertEquals(2.5, Percentiles.median(new double[] {4, 1, 3, 2}));
    }

    @Test
    void emptyInputFails() {
        assertThrows(IllegalArgumentException.class, () -> Percentiles.median(new double[0]));
        assertThrows(IllegalArgumentException.class, () -> Percentiles.nearestRank(new double[0], 50));
    }

    @Test
    void percentileOutOfRangeFails() {
        double[] v = {1, 2, 3};
        assertThrows(IllegalArgumentException.class, () -> Percentiles.nearestRank(v, 0));
        assertThrows(IllegalArgumentException.class, () -> Percentiles.nearestRank(v, 101));
    }

    @Test
    void doesNotModifyTheInputArray() {
        double[] v = {3, 1, 2};
        Percentiles.median(v);
        Percentiles.nearestRank(v, 50);
        assertArrayEquals(new double[] {3, 1, 2}, v);
    }
}
