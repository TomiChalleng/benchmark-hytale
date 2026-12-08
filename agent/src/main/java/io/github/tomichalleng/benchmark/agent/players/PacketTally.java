package io.github.tomichalleng.benchmark.agent.players;

import io.github.tomichalleng.benchmark.format.Direction;
import io.github.tomichalleng.benchmark.format.Metric;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.LongAdder;

/**
 * The packets the server sent the fake players, per type, as its encoder framed them (plan 2
 * design, 5.8): {@code bytes_before} is the serialized size, {@code bytes_after} what went into the
 * frame (header and payload, compressed where the protocol compresses that type). The totals are
 * in the {@code Network} group; the types, about 200 of them, in {@code Packets}, which the report
 * trims. Safe to add to from many threads.
 */
public final class PacketTally {

    private static final String TOTALS = "Network";
    private static final String TYPES = "Packets";

    /** What one type had sent so far. */
    public record Counts(long packets, long bytesBefore, long bytesAfter) {

        Counts minus(Counts earlier) {
            return new Counts(packets - earlier.packets, bytesBefore - earlier.bytesBefore,
                    bytesAfter - earlier.bytesAfter);
        }
    }

    /** The counts of every type at one moment, by type name. */
    public record Snapshot(Map<String, Counts> byType) {
    }

    private static final class Adders {
        final LongAdder packets = new LongAdder();
        final LongAdder before = new LongAdder();
        final LongAdder after = new LongAdder();
    }

    private final Map<String, Adders> byType = new ConcurrentHashMap<>();

    /**
     * @param types every type the server can send: each is reported, even without packets, so every
     *              run reports the same metrics (the comparison refuses one missing from some runs)
     */
    public PacketTally(Collection<String> types) {
        types.forEach(type -> byType.put(type, new Adders()));
    }

    public void add(String type, int bytesBefore, int bytesAfter) {
        Adders adders = byType.computeIfAbsent(type, t -> new Adders());
        adders.packets.increment();
        adders.before.add(bytesBefore);
        adders.after.add(bytesAfter);
    }

    public Snapshot snapshot() {
        Map<String, Counts> counts = new TreeMap<>();
        byType.forEach((type, a) -> counts.put(type, new Counts(a.packets.sum(), a.before.sum(), a.after.sum())));
        return new Snapshot(counts);
    }

    /**
     * The metrics between two snapshots: the totals first, then three per type, by type name.
     * A type that appeared after {@code start} counts from zero.
     */
    public static List<Metric> metrics(Snapshot start, Snapshot end) {
        Map<String, Counts> window = new TreeMap<>();
        end.byType().forEach((type, counts) ->
                window.put(type, counts.minus(start.byType().getOrDefault(type, new Counts(0, 0, 0)))));
        long packets = window.values().stream().mapToLong(Counts::packets).sum();
        long before = window.values().stream().mapToLong(Counts::bytesBefore).sum();
        long after = window.values().stream().mapToLong(Counts::bytesAfter).sum();
        List<Metric> metrics = new ArrayList<>(List.of(
                metric("packets_total", TOTALS, "packets", packets),
                metric("bytes_before_total", TOTALS, "bytes", before),
                metric("bytes_wire_total", TOTALS, "bytes", after)));
        window.forEach((type, counts) -> {
            metrics.add(metric("packets_" + type, TYPES, "packets", counts.packets()));
            metrics.add(metric("bytes_before_" + type, TYPES, "bytes", counts.bytesBefore()));
            metrics.add(metric("bytes_after_" + type, TYPES, "bytes", counts.bytesAfter()));
        });
        return metrics;
    }

    private static Metric metric(String name, String group, String unit, long value) {
        return new Metric(name, group, unit, Direction.LOWER_IS_BETTER, value);
    }
}
