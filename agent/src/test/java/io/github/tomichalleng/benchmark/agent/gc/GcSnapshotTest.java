package io.github.tomichalleng.benchmark.agent.gc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.tomichalleng.benchmark.format.Direction;
import io.github.tomichalleng.benchmark.format.Metric;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * What the JVM's garbage collectors report, turned into stop-the-world pauses. Each collector
 * gives a running count and total time; some count pauses, others concurrent cycles that run
 * beside the program and must not be counted as pauses.
 */
class GcSnapshotTest {

    private static CollectorReading reading(String name, long count, long timeMillis) {
        return new CollectorReading(name, count, timeMillis);
    }

    @Test
    void g1CountsYoungMixedRemarkCleanupAndFullPauses() {
        // "G1 Concurrent GC" reports the remark and cleanup pauses of the concurrent cycle.
        var snapshot = GcSnapshot.of(List.of(
                reading("G1 Young Generation", 40, 900),
                reading("G1 Concurrent GC", 6, 30),
                reading("G1 Old Generation", 1, 1100)));

        assertEquals(new GcSnapshot(47, 2030, 1), snapshot);
    }

    @Test
    void concurrentCyclesAreNotPauses() {
        var zgc = GcSnapshot.of(List.of(
                reading("ZGC Minor Cycles", 10, 5000),
                reading("ZGC Minor Pauses", 30, 3),
                reading("ZGC Major Cycles", 2, 4000),
                reading("ZGC Major Pauses", 6, 1)));
        var shenandoah = GcSnapshot.of(List.of(
                reading("Shenandoah Cycles", 4, 3000),
                reading("Shenandoah Pauses", 16, 12)));

        assertEquals(new GcSnapshot(36, 4, 0), zgc);
        assertEquals(new GcSnapshot(16, 12, 0), shenandoah);
    }

    @Test
    void parallelAndSerialCountTheirFullCollections() {
        var parallel = GcSnapshot.of(List.of(reading("PS Scavenge", 20, 300), reading("PS MarkSweep", 2, 800)));
        var serial = GcSnapshot.of(List.of(reading("Copy", 20, 300), reading("MarkSweepCompact", 1, 500)));

        assertEquals(new GcSnapshot(22, 1100, 2), parallel);
        assertEquals(new GcSnapshot(21, 800, 1), serial);
    }

    @Test
    void anUnknownCollectorFailsNamingIt() {
        // Its time could be pauses or concurrent work: guessing would measure the wrong thing.
        var e = assertThrows(IllegalStateException.class,
                () -> GcSnapshot.of(List.of(reading("G1 Young Generation", 1, 1), reading("Mystery GC", 1, 1))));

        assertTrue(e.getMessage().contains("Mystery GC"), e.getMessage());
    }

    @Test
    void aCollectorWithoutDataFailsNamingIt() {
        // The JVM reports -1 when a collector does not keep a count or a time.
        var e = assertThrows(IllegalStateException.class,
                () -> GcSnapshot.of(List.of(reading("G1 Young Generation", -1, -1))));

        assertTrue(e.getMessage().contains("G1 Young Generation"), e.getMessage());
    }

    @Test
    void metricsAreWhatHappenedSinceTheStart() {
        var start = new GcSnapshot(10, 200, 0);
        var end = new GcSnapshot(25, 900, 1);

        assertEquals(List.of(
                new Metric("gc_pause_total_ms", "GC", "ms", Direction.LOWER_IS_BETTER, 700),
                new Metric("gc_pauses", "GC", "pauses", Direction.LOWER_IS_BETTER, 15),
                new Metric("gc_full_collections", "GC", "collections", Direction.LOWER_IS_BETTER, 1)),
                end.metricsSince(start));
    }
}
