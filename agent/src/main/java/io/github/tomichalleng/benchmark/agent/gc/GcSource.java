package io.github.tomichalleng.benchmark.agent.gc;

/** Where the garbage-collection pauses are read from: the JVM in production, a fake in the tests. */
@FunctionalInterface
public interface GcSource {

    /**
     * @return the pauses since the JVM started
     * @throws IllegalStateException if a collector is unknown or reports no data
     */
    GcSnapshot read();
}
