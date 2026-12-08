package io.github.tomichalleng.benchmark.agent.threads;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.tomichalleng.benchmark.agent.Scheduler;
import io.github.tomichalleng.benchmark.agent.probe.WindowReading;
import io.github.tomichalleng.benchmark.format.Direction;
import io.github.tomichalleng.benchmark.format.Metric;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ThreadCpuProbeTest {

    private static final long MS = 1_000_000L;

    /** The threads alive now, by id; the tests change it between samples. */
    private final Map<Long, ThreadSample> threads = new HashMap<>();
    private final List<Runnable> pending = new ArrayList<>();
    private final Scheduler scheduler = new Scheduler() {
        @Override
        public long nowNanos() {
            return 0;
        }

        @Override
        public void after(Duration delay, Runnable task) {
            pending.add(task);
        }
    };
    private final ThreadCpuProbe probe = new ThreadCpuProbe(() -> Map.copyOf(threads), scheduler);

    /** Runs the periodic sample that is due. */
    private void sampleOnce() {
        List<Runnable> due = List.copyOf(pending);
        pending.clear();
        due.forEach(Runnable::run);
    }

    private static double value(List<Metric> metrics, String name) {
        return metrics.stream().filter(m -> m.name().equals(name)).findFirst()
                .orElseThrow(() -> new AssertionError(name + " not in " + metrics)).value();
    }

    @Test
    void cpuIsTheDifferenceOverTheWindow() {
        threads.put(1L, new ThreadSample("ChunkGenerator-1-Worker-1", 500 * MS));
        WindowReading reading = probe.open();
        threads.put(1L, new ThreadSample("ChunkGenerator-1-Worker-1", 800 * MS));

        List<Metric> metrics = reading.close(0, 0);

        assertEquals(300, value(metrics, "threads_generation_cpu_ms"), 1e-9);
        Metric m = metrics.stream().filter(x -> x.name().equals("threads_generation_cpu_ms")).findFirst().orElseThrow();
        assertEquals("Threads", m.group());
        assertEquals(Direction.LOWER_IS_BETTER, m.direction());
    }

    @Test
    void theWorldThreadIsLeftOut() {
        threads.put(1L, new ThreadSample("WorldThread - default", 0));
        WindowReading reading = probe.open();
        threads.put(1L, new ThreadSample("WorldThread - default", 900 * MS));

        List<Metric> metrics = reading.close(0, 0);

        assertEquals(0, value(metrics, "threads_other_cpu_ms"), 1e-9);
        metrics.forEach(x -> assertEquals(0, x.value(), 1e-9, x.name()));
    }

    @Test
    void aThreadThatStartsInsideTheWindowCounts() {
        WindowReading reading = probe.open();
        threads.put(7L, new ThreadSample("ServerWorkerGroup - 1", 40 * MS)); // all of it inside the window

        assertEquals(40, value(reading.close(0, 0), "threads_network_cpu_ms"), 1e-9);
    }

    @Test
    void aThreadThatEndsInsideTheWindowCountsUntilItsLastSample() {
        threads.put(3L, new ThreadSample("ChunkGenerator-1-Worker-2", 100 * MS));
        WindowReading reading = probe.open();
        threads.put(3L, new ThreadSample("ChunkGenerator-1-Worker-2", 250 * MS));
        sampleOnce();
        threads.remove(3L); // the pool let it go

        assertEquals(150, value(reading.close(0, 0), "threads_generation_cpu_ms"), 1e-9);
    }

    @Test
    void samplingStopsWhenTheWindowCloses() {
        WindowReading reading = probe.open();
        sampleOnce();
        reading.close(0, 0);
        sampleOnce();
        assertTrue(pending.isEmpty());
    }

    @Test
    void everyFamilyButGcIsAlwaysReported() {
        WindowReading reading = probe.open();
        List<Metric> metrics = reading.close(0, 0);

        assertEquals(List.of("threads_generation_cpu_ms", "threads_network_cpu_ms", "threads_common_pool_cpu_ms",
                "threads_fake_clients_cpu_ms", "threads_other_cpu_ms"), metrics.stream().map(Metric::name).toList());
    }

    @Test
    void withoutGcThreadsTheMetricIsLeftOutAndNoted() {
        // HotSpot's collector threads are not Java threads: the thread list does not show them.
        WindowReading reading = probe.open();
        List<Metric> metrics = reading.close(0, 0);

        assertFalse(metrics.stream().anyMatch(m -> m.name().equals("threads_gc_cpu_ms")));
        assertEquals(1, reading.notes().size());
        assertTrue(reading.notes().get(0).contains("threads_gc_cpu_ms"), reading.notes().get(0));
    }

    @Test
    void visibleGcThreadsAreReported() {
        threads.put(2L, new ThreadSample("GC Thread#0", 0));
        WindowReading reading = probe.open();
        threads.put(2L, new ThreadSample("GC Thread#0", 20 * MS));

        assertEquals(20, value(reading.close(0, 0), "threads_gc_cpu_ms"), 1e-9);
        assertTrue(reading.notes().isEmpty());
    }
}
