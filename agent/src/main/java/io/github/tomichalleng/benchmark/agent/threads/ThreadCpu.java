package io.github.tomichalleng.benchmark.agent.threads;

import java.util.Map;

/** Where the threads' CPU times are read from: the JVM in production, a fake in the tests. */
@FunctionalInterface
public interface ThreadCpu {

    /** @return every live thread, by id */
    Map<Long, ThreadSample> sample();
}
