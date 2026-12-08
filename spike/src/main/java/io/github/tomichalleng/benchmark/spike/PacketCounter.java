package io.github.tomichalleng.benchmark.spike;

import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.LongAdder;

/**
 * Packets sent to every fake player, by type: how many, and their serialized size before
 * compression. Most packets arrive already serialized, so the size is a field read.
 */
final class PacketCounter {

    private final Map<String, LongAdder> counts = new ConcurrentHashMap<>();
    private final Map<String, LongAdder> bytes = new ConcurrentHashMap<>();

    void count(String type, int size) {
        counts.computeIfAbsent(type, k -> new LongAdder()).increment();
        bytes.computeIfAbsent(type, k -> new LongAdder()).add(size);
    }

    /** "count packets, bytes bytes" per type, sorted by name; resets the counters. */
    Map<String, String> drain() {
        Map<String, String> out = new TreeMap<>();
        for (String type : counts.keySet()) {
            out.put(type, counts.get(type).sumThenReset() + " packets, " + bytes.get(type).sumThenReset() + " bytes");
        }
        return out;
    }
}
