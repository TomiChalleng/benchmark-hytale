package io.github.tomichalleng.benchmark.agent.threads;

import io.github.tomichalleng.benchmark.agent.Scheduler;
import io.github.tomichalleng.benchmark.agent.probe.WindowProbe;
import io.github.tomichalleng.benchmark.agent.probe.WindowReading;
import io.github.tomichalleng.benchmark.format.Direction;
import io.github.tomichalleng.benchmark.format.Metric;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The CPU time of each family of threads in the window ({@code Threads} group, plan 2 design, 5.4):
 * {@code threads_<family>_cpu_ms}.
 *
 * <p>The threads are sampled when the window opens, every {@value #PERIOD_MILLIS} ms and when it
 * closes, so a thread that ends inside the window (a pool lets idle workers go) still counts up to
 * its last sample; one that starts inside it counts from zero. What a thread used between its last
 * sample and its end is lost: at most one period.
 */
public final class ThreadCpuProbe implements WindowProbe {

    static final long PERIOD_MILLIS = 500;

    private final ThreadCpu source;
    private final Scheduler scheduler;

    public ThreadCpuProbe(ThreadCpu source, Scheduler scheduler) {
        this.source = source;
        this.scheduler = scheduler;
    }

    @Override
    public String name() {
        return "thread CPU time";
    }

    @Override
    public void check() {
        source.sample();
    }

    @Override
    public WindowReading open() {
        var reading = new Reading(source);
        scheduleNextSample(reading);
        return reading;
    }

    private void scheduleNextSample(Reading reading) {
        scheduler.after(Duration.ofMillis(PERIOD_MILLIS), () -> {
            if (reading.add(source.sample())) {
                scheduleNextSample(reading);
            }
        });
    }

    /** The CPU time of each thread at its first and its last sample inside the window. */
    private static final class Reading implements WindowReading {

        private final ThreadCpu source;
        private final Map<Long, ThreadSample> atStart;
        private final Map<Long, ThreadSample> latest = new HashMap<>();
        private final List<String> notes = new ArrayList<>();
        private boolean closed;

        Reading(ThreadCpu source) {
            this.source = source;
            this.atStart = Map.copyOf(source.sample());
            latest.putAll(atStart);
        }

        /** @return whether the window is still open */
        synchronized boolean add(Map<Long, ThreadSample> sample) {
            if (closed) {
                return false;
            }
            latest.putAll(sample);
            return true;
        }

        @Override
        public List<Metric> close(long startNanos, long endNanos) {
            Map<Long, ThreadSample> last;
            add(source.sample());
            synchronized (this) {
                closed = true;
                last = Map.copyOf(latest);
            }
            Map<String, Double> byFamily = new LinkedHashMap<>();
            ThreadFamilies.FAMILIES.forEach(family -> byFamily.put(family, 0.0));
            boolean gcSeen = false;
            for (Map.Entry<Long, ThreadSample> thread : last.entrySet()) {
                var family = ThreadFamilies.familyOf(thread.getValue().name());
                if (family.isEmpty()) {
                    continue;
                }
                ThreadSample first = atStart.get(thread.getKey());
                long used = thread.getValue().cpuNanos() - (first == null ? 0 : first.cpuNanos());
                byFamily.merge(family.get(), used / 1e6, Double::sum);
                gcSeen |= family.get().equals("gc");
            }
            if (!gcSeen) {
                byFamily.remove("gc");
                notes.add("threads_gc_cpu_ms is not reported: the JVM does not list its garbage collector threads");
            }
            List<Metric> metrics = new ArrayList<>();
            byFamily.forEach((family, millis) -> metrics.add(new Metric("threads_" + family + "_cpu_ms", "Threads", "ms",
                    Direction.LOWER_IS_BETTER, millis)));
            return metrics;
        }

        @Override
        public List<String> notes() {
            return notes;
        }
    }
}
