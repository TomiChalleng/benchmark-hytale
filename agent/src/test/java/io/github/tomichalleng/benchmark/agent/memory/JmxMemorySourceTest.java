package io.github.tomichalleng.benchmark.agent.memory;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;

class JmxMemorySourceTest {

    /** Kept in a field so the allocation cannot be optimized away. */
    static byte[][] sink;

    @Test
    void readsRealNumbers() throws Exception {
        var source = new JmxMemorySource();
        var collected = new CountDownLatch(1);
        var heapAfter = new AtomicLong(-1);
        source.onCollection(bytes -> {
            heapAfter.set(bytes);
            collected.countDown();
        });

        long before = source.totalAllocatedBytes();
        sink = new byte[10][1024 * 1024];
        long after = source.totalAllocatedBytes();
        System.gc();

        assertTrue(after - before >= 10L * 1024 * 1024, "allocated " + (after - before));
        assertTrue(source.heapUsedBytes() > 0);
        assertTrue(collected.await(10, TimeUnit.SECONDS), "no collection was notified");
        assertTrue(heapAfter.get() > 0, "heap after " + heapAfter.get());
    }
}
