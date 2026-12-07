package io.github.tomichalleng.benchmark.agent;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

/** Choosing the ticks of the measurement window from what the server kept. */
class TickWindowTest {

    /** Ticks at t = 10, 20, 30, 40, 50 with durations 1, 2, 3, 4, 5. */
    private static final TickSamples SAMPLES =
            new TickSamples(new long[] {10, 20, 30, 40, 50}, new long[] {1, 2, 3, 4, 5});

    @Test
    void onlySamplesInsideTheWindowAreSelected() {
        assertArrayEquals(new long[] {3}, TickWindow.select(SAMPLES, 25, 35));
    }

    @Test
    void windowEdgesAreInclusive() {
        assertArrayEquals(new long[] {2, 3, 4}, TickWindow.select(SAMPLES, 20, 40));
    }

    @Test
    void aWindowWithNoTicksGivesAnEmptyArray() {
        assertArrayEquals(new long[] {}, TickWindow.select(SAMPLES, 51, 60));
    }

    @Test
    void samplesOfDifferentLengthsFail() {
        assertThrows(IllegalArgumentException.class, () -> new TickSamples(new long[] {1, 2}, new long[] {1}));
    }
}
