package io.github.tomichalleng.benchmark.agent.gc;

/**
 * What one of the JVM's garbage collectors reports: running totals since the JVM started.
 *
 * @param name       the collector's name, as the JVM gives it (for example {@code G1 Young Generation})
 * @param count      how many collections (or cycles) it has done; -1 if it does not say
 * @param timeMillis their total time in milliseconds; -1 if it does not say
 */
public record CollectorReading(String name, long count, long timeMillis) {
}
