package io.github.tomichalleng.benchmark.agent.threads;

/**
 * A thread's name and its CPU time so far.
 *
 * @param name     the thread's name
 * @param cpuNanos the CPU time it has used since it started
 */
public record ThreadSample(String name, long cpuNanos) {
}
