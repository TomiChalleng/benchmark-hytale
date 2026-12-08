package io.github.tomichalleng.benchmark.agent.systems;

import io.github.tomichalleng.benchmark.agent.TickSamples;
import java.util.Map;

/** Where each system's time per tick is read from: the server in production, a fake in the tests. */
@FunctionalInterface
public interface SystemTimings {

    /**
     * @return for each ticking system, by class name, when each of its ticks ended and how long it
     *         took ({@code System.nanoTime}), for the last minutes the server keeps
     * @throws RuntimeException saying why the timings cannot be read
     */
    Map<String, TickSamples> read();
}
