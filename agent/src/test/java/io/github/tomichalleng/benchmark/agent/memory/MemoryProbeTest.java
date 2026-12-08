package io.github.tomichalleng.benchmark.agent.memory;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.tomichalleng.benchmark.agent.probe.WindowReading;
import io.github.tomichalleng.benchmark.format.Direction;
import io.github.tomichalleng.benchmark.format.Metric;
import java.util.ArrayList;
import java.util.List;
import java.util.function.LongConsumer;
import org.junit.jupiter.api.Test;

class MemoryProbeTest {

    private static final long MB = 1024 * 1024;

    /** A fake JVM: the tests set what it reports and fire its collections. */
    private static final class FakeMemory implements MemorySource {
        long allocated;
        long heapUsed;
        final List<LongConsumer> listeners = new ArrayList<>();

        @Override
        public long totalAllocatedBytes() {
            return allocated;
        }

        @Override
        public long heapUsedBytes() {
            return heapUsed;
        }

        @Override
        public void onCollection(LongConsumer heapAfterBytes) {
            listeners.add(heapAfterBytes);
        }

        void collect(long heapAfter) {
            listeners.forEach(l -> l.accept(heapAfter));
        }
    }

    private final FakeMemory memory = new FakeMemory();
    private final MemoryProbe probe = new MemoryProbe(memory);

    private static double value(List<Metric> metrics, String name) {
        return metrics.stream().filter(m -> m.name().equals(name)).findFirst()
                .orElseThrow(() -> new AssertionError(name + " not in " + metrics)).value();
    }

    @Test
    void allocationIsTheDifferenceOverTheWindow() {
        memory.allocated = 100 * MB;
        probe.check();
        WindowReading reading = probe.open();
        memory.allocated = 612 * MB;

        List<Metric> metrics = reading.close(0, 0);

        assertEquals(512, value(metrics, "alloc_mb"), 1e-9);
        Metric m = metrics.get(0);
        assertEquals("Memory", m.group());
        assertEquals(Direction.LOWER_IS_BETTER, m.direction());
    }

    @Test
    void heapAfterGcIsTheLargestInTheWindow() {
        probe.check();
        memory.collect(900 * MB); // before the window
        WindowReading reading = probe.open();
        memory.collect(300 * MB);
        memory.collect(450 * MB);
        memory.collect(200 * MB);

        List<Metric> metrics = reading.close(0, 0);
        memory.collect(800 * MB); // after it

        assertEquals(450, value(metrics, "heap_after_gc_max_mb"), 1e-9);
        assertTrue(reading.notes().isEmpty());
    }

    @Test
    void withoutACollectionTheHeapAtCloseIsReported() {
        probe.check();
        WindowReading reading = probe.open();
        memory.heapUsed = 700 * MB;

        List<Metric> metrics = reading.close(0, 0);

        assertEquals(700, value(metrics, "heap_after_gc_max_mb"), 1e-9);
        assertEquals(1, reading.notes().size());
        assertTrue(reading.notes().get(0).contains("no garbage collection"), reading.notes().get(0));
    }

    @Test
    void withoutACollectionInTheWindowTheLastOneBeforeItIsReported() {
        // An idle world rarely collects: the heap in use at the window's end is mostly garbage, which
        // gave 490 MB on one side and 2283 MB on the other in an A/A comparison of idle.
        probe.check();
        memory.collect(900 * MB);
        memory.collect(300 * MB);
        WindowReading reading = probe.open();
        memory.heapUsed = 2000 * MB;

        List<Metric> metrics = reading.close(0, 0);

        assertEquals(300, value(metrics, "heap_after_gc_max_mb"), 1e-9);
        assertEquals(1, reading.notes().size());
        assertTrue(reading.notes().get(0).contains("last collection before"), reading.notes().get(0));
    }

    @Test
    void perUnitDividesTheAllocation() {
        List<Metric> metrics = List.of(new Metric("alloc_mb", "Memory", "MB", Direction.LOWER_IS_BETTER, 10));

        Metric perChunk = MemoryProbe.perUnit(metrics, "chunk", 40).orElseThrow();

        assertEquals("alloc_kb_per_chunk", perChunk.name());
        assertEquals("KB", perChunk.unit());
        assertEquals(256, perChunk.value(), 1e-9);
    }

    @Test
    void perUnitNeedsTheAllocationAndSomeUnits() {
        List<Metric> metrics = List.of(new Metric("alloc_mb", "Memory", "MB", Direction.LOWER_IS_BETTER, 10));
        assertTrue(MemoryProbe.perUnit(metrics, "chunk", 0).isEmpty());
        assertTrue(MemoryProbe.perUnit(List.of(), "chunk", 40).isEmpty());
    }

    @Test
    void theListenerIsRegisteredOnce() {
        probe.check();
        probe.open().close(0, 0);
        probe.open().close(0, 0);
        assertEquals(1, memory.listeners.size());
    }
}
