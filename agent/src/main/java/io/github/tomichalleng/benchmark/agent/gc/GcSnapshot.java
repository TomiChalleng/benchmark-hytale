package io.github.tomichalleng.benchmark.agent.gc;

import io.github.tomichalleng.benchmark.format.Direction;
import io.github.tomichalleng.benchmark.format.Metric;
import java.util.List;
import java.util.Map;

/**
 * The stop-the-world garbage-collection pauses since the JVM started. A pause stops every
 * thread, so it shows even when it falls between two ticks, where no tick's duration sees it.
 *
 * @param pauses          how many pauses
 * @param pauseMillis     their total time, in milliseconds
 * @param fullCollections how many of them were full collections (the whole heap, the longest kind)
 */
public record GcSnapshot(long pauses, long pauseMillis, long fullCollections) {

    private static final String GROUP = "GC";

    /** What a collector's numbers mean. */
    private enum Kind {
        /** Its collections are pauses. */
        PAUSES,
        /** Its collections are pauses, and full collections. */
        FULL_PAUSES,
        /** Its collections are concurrent cycles that run beside the program: not pauses. */
        CONCURRENT
    }

    /** The collectors of HotSpot (JDK 25), by the names their MXBeans give. */
    private static final Map<String, Kind> COLLECTORS = Map.ofEntries(
            // G1, the default. "G1 Concurrent GC" reports the remark and cleanup pauses of its cycle.
            Map.entry("G1 Young Generation", Kind.PAUSES),
            Map.entry("G1 Concurrent GC", Kind.PAUSES),
            Map.entry("G1 Old Generation", Kind.FULL_PAUSES),
            // Parallel
            Map.entry("PS Scavenge", Kind.PAUSES),
            Map.entry("PS MarkSweep", Kind.FULL_PAUSES),
            // Serial
            Map.entry("Copy", Kind.PAUSES),
            Map.entry("MarkSweepCompact", Kind.FULL_PAUSES),
            // ZGC
            Map.entry("ZGC Minor Pauses", Kind.PAUSES),
            Map.entry("ZGC Major Pauses", Kind.PAUSES),
            Map.entry("ZGC Minor Cycles", Kind.CONCURRENT),
            Map.entry("ZGC Major Cycles", Kind.CONCURRENT),
            // Shenandoah
            Map.entry("Shenandoah Pauses", Kind.PAUSES),
            Map.entry("Shenandoah Cycles", Kind.CONCURRENT));

    /**
     * Adds up the pauses of every collector.
     *
     * @throws IllegalStateException naming a collector that is unknown or reports no data
     */
    public static GcSnapshot of(List<CollectorReading> readings) {
        long pauses = 0;
        long pauseMillis = 0;
        long fullCollections = 0;
        for (CollectorReading reading : readings) {
            Kind kind = COLLECTORS.get(reading.name());
            if (kind == null) {
                throw new IllegalStateException("unknown garbage collector '" + reading.name()
                        + "': the agent cannot tell its pauses from its concurrent work");
            }
            if (reading.count() < 0 || reading.timeMillis() < 0) {
                throw new IllegalStateException("the garbage collector '" + reading.name()
                        + "' does not report its count or time");
            }
            if (kind == Kind.CONCURRENT) {
                continue;
            }
            pauses += reading.count();
            pauseMillis += reading.timeMillis();
            if (kind == Kind.FULL_PAUSES) {
                fullCollections += reading.count();
            }
        }
        return new GcSnapshot(pauses, pauseMillis, fullCollections);
    }

    /** The metrics of the {@code GC} group: what happened between {@code start} and this snapshot. */
    public List<Metric> metricsSince(GcSnapshot start) {
        return List.of(
                metric("gc_pause_total_ms", "ms", pauseMillis - start.pauseMillis),
                metric("gc_pauses", "pauses", pauses - start.pauses),
                metric("gc_full_collections", "collections", fullCollections - start.fullCollections));
    }

    private static Metric metric(String name, String unit, long value) {
        return new Metric(name, GROUP, unit, Direction.LOWER_IS_BETTER, value);
    }
}
