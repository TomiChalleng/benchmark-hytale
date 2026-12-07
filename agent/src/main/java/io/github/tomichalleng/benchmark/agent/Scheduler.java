package io.github.tomichalleng.benchmark.agent;

import java.time.Duration;

/** A clock and a way to run something later. The tests use a fake one, so they do not wait. */
public interface Scheduler {

    /** The current time, on the same clock as the tick timestamps ({@code System.nanoTime}). */
    long nowNanos();

    /** Runs {@code task} once, after {@code delay}. */
    void after(Duration delay, Runnable task);
}
