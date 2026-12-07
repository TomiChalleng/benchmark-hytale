package io.github.tomichalleng.benchmark.agent;

/** Where the tick durations come from: the server in production, a fake in the tests. */
@FunctionalInterface
public interface TickSource {

    TickSamples read() throws TickSourceUnavailableException;
}
