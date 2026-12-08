package io.github.tomichalleng.benchmark.spike;

import com.hypixel.hytale.protocol.ToClientPacket;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.LongAdder;

/**
 * Packets sent to every fake player, by type: how many, and their size before compression
 * ({@code computeSize}). The size is computed on a thread of its own, so the server's
 * threads only pay for a map update.
 */
final class PacketCounter {

    private final Map<String, LongAdder> counts = new ConcurrentHashMap<>();
    private final Map<String, LongAdder> bytes = new ConcurrentHashMap<>();
    private final ExecutorService sizer = Executors.newSingleThreadExecutor(task -> {
        Thread t = new Thread(task, "spike-packet-sizer");
        t.setDaemon(true);
        return t;
    });

    void count(ToClientPacket packet) {
        String type = packet.getClass().getSimpleName();
        counts.computeIfAbsent(type, k -> new LongAdder()).increment();
        sizer.execute(() -> {
            try {
                bytes.computeIfAbsent(type, k -> new LongAdder()).add(packet.computeSize());
            } catch (RuntimeException e) {
                bytes.computeIfAbsent(type + " (size failed: " + e + ")", k -> new LongAdder()).increment();
            }
        });
    }

    /** "type: count packets, bytes bytes" per type, sorted by name; resets the counters. */
    Map<String, String> drain() throws Exception {
        // Let the sizes of packets already counted catch up.
        sizer.submit(() -> { }).get(10, TimeUnit.SECONDS);
        Map<String, String> out = new TreeMap<>();
        for (String type : counts.keySet()) {
            long n = counts.get(type).sumThenReset();
            LongAdder size = bytes.get(type);
            long b = size == null ? 0 : size.sumThenReset();
            out.put(type, n + " packets, " + b + " bytes");
        }
        bytes.keySet().stream().filter(k -> k.contains("size failed")).forEach(k -> out.put(k, "!"));
        return out;
    }
}
