package io.github.tomichalleng.benchmark.agent.threads;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class JmxThreadCpuTest {

    @Test
    void readsTheCurrentThreadsRealCpuTime() {
        var cpu = new JmxThreadCpu();
        long id = Thread.currentThread().threadId();
        long before = cpu.sample().get(id).cpuNanos();
        long spin = 0;
        for (long end = System.nanoTime() + 50_000_000L; System.nanoTime() < end; ) {
            spin++;
        }
        ThreadSample after = cpu.sample().get(id);

        assertEquals(Thread.currentThread().getName(), after.name());
        assertTrue(after.cpuNanos() - before > 10_000_000L, "spun " + spin + " times");
    }
}
