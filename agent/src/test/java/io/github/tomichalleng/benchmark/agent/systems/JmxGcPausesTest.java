package io.github.tomichalleng.benchmark.agent.systems;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

/** The pauses of the JVM the tests run in, from the collectors' notifications. */
class JmxGcPausesTest {

    private static final long MS = 1_000_000L;

    @Test
    void collectorsThatReportCyclesAreNotPauses() {
        // G1 (the default) reports only pauses, its concurrent collector included ("end of concurrent
        // GC pause"); ZGC and Shenandoah report their concurrent cycles apart from their pauses.
        assertTrue(JmxGcPauses.isStopTheWorld("G1 Young Generation"));
        assertTrue(JmxGcPauses.isStopTheWorld("G1 Old Generation"));
        assertTrue(JmxGcPauses.isStopTheWorld("G1 Concurrent GC"));
        assertTrue(JmxGcPauses.isStopTheWorld("ZGC Pauses"));
        assertFalse(JmxGcPauses.isStopTheWorld("ZGC Cycles"));
        assertFalse(JmxGcPauses.isStopTheWorld("Shenandoah Cycles"));
    }

    @Test
    void aRealCollectionIsSeenAsAPauseOnTheNanoTimeClock() throws Exception {
        var gcPauses = new JmxGcPauses();
        // Some young collections first: their notifications set the clock (GcClock).
        Object[] kept = new Object[4_000];
        for (int i = 0; i < 2_000_000; i++) {
            kept[i % kept.length] = new byte[2_048];
        }
        Thread.sleep(200);
        long before = System.nanoTime();
        System.gc();
        long after = System.nanoTime();

        // Notifications arrive on another thread, shortly after the pause.
        List<Pause> seen = List.of();
        for (int i = 0; i < 50 && seen.isEmpty(); i++) {
            Thread.sleep(100);
            seen = gcPauses.recent();
        }
        assertFalse(seen.isEmpty(), "no pause seen after System.gc()");
        // The collectors give milliseconds since the JVM started: allow 2 ms either way.
        assertTrue(seen.stream().anyMatch(p -> p.startNanos() >= before - 2 * MS && p.endNanos() <= after + 2 * MS
                && p.startNanos() <= p.endNanos()), seen + " not within [" + before + ", " + after + "]");
    }
}
