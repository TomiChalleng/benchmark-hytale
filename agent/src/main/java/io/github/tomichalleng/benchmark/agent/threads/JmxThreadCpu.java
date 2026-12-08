package io.github.tomichalleng.benchmark.agent.threads;

import java.lang.management.ManagementFactory;
import java.lang.management.ThreadInfo;
import java.lang.management.ThreadMXBean;
import java.util.HashMap;
import java.util.Map;

/** The threads' CPU times from the JVM's {@link ThreadMXBean}. */
public final class JmxThreadCpu implements ThreadCpu {

    private final ThreadMXBean threads = ManagementFactory.getThreadMXBean();

    /** Turns on CPU time measurement, if the JVM supports it; {@link #sample} says if it does not. */
    public JmxThreadCpu() {
        if (threads.isThreadCpuTimeSupported() && !threads.isThreadCpuTimeEnabled()) {
            threads.setThreadCpuTimeEnabled(true);
        }
    }

    /** @throws IllegalStateException if this JVM cannot measure its threads' CPU time */
    @Override
    public Map<Long, ThreadSample> sample() {
        if (!threads.isThreadCpuTimeSupported() || !threads.isThreadCpuTimeEnabled()) {
            throw new IllegalStateException("this JVM cannot measure the CPU time of its threads");
        }
        long[] ids = threads.getAllThreadIds();
        ThreadInfo[] infos = threads.getThreadInfo(ids);
        Map<Long, ThreadSample> samples = new HashMap<>();
        for (int i = 0; i < ids.length; i++) {
            long cpu = threads.getThreadCpuTime(ids[i]);
            if (infos[i] == null || cpu < 0) {
                continue; // it ended between the two calls
            }
            samples.put(ids[i], new ThreadSample(infos[i].getThreadName(), cpu));
        }
        return samples;
    }
}
