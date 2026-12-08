package io.github.tomichalleng.benchmark.agent.memory;

import io.github.tomichalleng.benchmark.agent.probe.WindowProbe;
import io.github.tomichalleng.benchmark.agent.probe.WindowReading;
import io.github.tomichalleng.benchmark.format.Direction;
import io.github.tomichalleng.benchmark.format.Metric;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * The {@code Memory} metrics of the window (plan 2 design, 5.11): {@code alloc_mb}, the memory
 * every thread allocated, and {@code heap_after_gc_max_mb}, the largest heap in use right after a
 * collection, which is what the live data needs. Without a collection inside the window, that is
 * the heap after the last collection before it: the heap in use at its end would be mostly garbage.
 * The flow adds the allocation per unit of work with {@link #perUnit}.
 */
public final class MemoryProbe implements WindowProbe {

    private static final String GROUP = "Memory";
    private static final double MB = 1024 * 1024;

    private final MemorySource source;
    /** The window being measured, if any; collections outside a window are ignored. */
    private volatile Reading current;
    /** The heap in use after the latest collection seen, or -1 before the first one. */
    private volatile long lastHeapAfter = -1;
    private boolean listening;

    public MemoryProbe(MemorySource source) {
        this.source = source;
    }

    @Override
    public String name() {
        return "memory";
    }

    /** Fails now if allocation cannot be measured, and starts listening to collections. */
    @Override
    public void check() {
        source.totalAllocatedBytes();
        listen();
    }

    @Override
    public WindowReading open() {
        listen();
        var reading = new Reading(source.totalAllocatedBytes(), lastHeapAfter);
        current = reading;
        return reading;
    }

    private synchronized void listen() {
        if (!listening) {
            source.onCollection(heapAfter -> {
                lastHeapAfter = heapAfter;
                Reading reading = current;
                if (reading != null) {
                    reading.collected(heapAfter);
                }
            });
            listening = true;
        }
    }

    /**
     * {@code alloc_kb_per_<unit>}: the window's allocation divided by the units of work done in it.
     *
     * @return empty if there is no {@code alloc_mb} among {@code metrics} or no unit was done
     */
    public static Optional<Metric> perUnit(List<Metric> metrics, String unit, long count) {
        if (count <= 0) {
            return Optional.empty();
        }
        return metrics.stream().filter(m -> m.name().equals("alloc_mb")).findFirst()
                .map(alloc -> new Metric("alloc_kb_per_" + unit, GROUP, "KB", Direction.LOWER_IS_BETTER,
                        alloc.value() * 1024 / count));
    }

    private final class Reading implements WindowReading {

        private final long allocatedAtStart;
        /** The heap after the last collection before the window, or -1 if there was none. */
        private final long heapAfterBefore;
        private final List<String> notes = new ArrayList<>();
        private long heapAfterMax = -1;
        private boolean closed;

        Reading(long allocatedAtStart, long heapAfterBefore) {
            this.allocatedAtStart = allocatedAtStart;
            this.heapAfterBefore = heapAfterBefore;
        }

        synchronized void collected(long heapAfter) {
            if (!closed) {
                heapAfterMax = Math.max(heapAfterMax, heapAfter);
            }
        }

        @Override
        public List<Metric> close(long startNanos, long endNanos) {
            long allocated = source.totalAllocatedBytes() - allocatedAtStart;
            long heap;
            synchronized (this) {
                closed = true;
                heap = heapAfterMax;
            }
            if (current == this) {
                current = null;
            }
            if (heap < 0 && heapAfterBefore >= 0) {
                heap = heapAfterBefore;
                notes.add("no garbage collection in the window: heap_after_gc_max_mb is the heap after the last"
                        + " collection before it");
            } else if (heap < 0) {
                heap = source.heapUsedBytes();
                notes.add("no garbage collection since the agent started: heap_after_gc_max_mb is the heap in use at"
                        + " the window's end, garbage included");
            }
            return List.of(
                    new Metric("alloc_mb", GROUP, "MB", Direction.LOWER_IS_BETTER, allocated / MB),
                    new Metric("heap_after_gc_max_mb", GROUP, "MB", Direction.LOWER_IS_BETTER, heap / MB));
        }

        @Override
        public List<String> notes() {
            return notes;
        }
    }
}
