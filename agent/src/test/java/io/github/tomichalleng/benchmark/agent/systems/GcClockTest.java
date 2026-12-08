package io.github.tomichalleng.benchmark.agent.systems;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class GcClockTest {

    private static final long MS = 1_000_000L;
    /** Where the collectors' 0 ms lies on the nanoTime clock, in these tests. */
    private static final long ORIGIN = 5_000 * MS;

    @Test
    void theNotificationThatArrivedSoonestSetsTheClock() {
        var clock = new GcClock();
        clock.observed(100, ORIGIN + 100 * MS + 40 * MS); // arrived 40 ms after its pause ended
        clock.observed(200, ORIGIN + 200 * MS + MS / 4);  // 0.25 ms after
        clock.observed(300, ORIGIN + 300 * MS + 5 * MS);  // 5 ms after

        assertEquals(ORIGIN + 150 * MS + MS / 4, clock.toNanos(150));
    }

    @Test
    void withoutANotificationThereIsNoClock() {
        assertThrows(IllegalStateException.class, () -> new GcClock().toNanos(0));
    }
}
