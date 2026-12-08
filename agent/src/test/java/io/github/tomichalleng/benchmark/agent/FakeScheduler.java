package io.github.tomichalleng.benchmark.agent;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * A scheduler with a fake clock: {@link #runAll()} jumps the clock to each task's time and
 * runs it, so the tests take no time. Tasks due at the same time run in the order they were set.
 */
public final class FakeScheduler implements Scheduler {

    private record Pending(long atNanos, Runnable task) {
    }

    private final List<Pending> pending = new ArrayList<>();
    private long now;

    public FakeScheduler(long startNanos) {
        now = startNanos;
    }

    @Override
    public long nowNanos() {
        return now;
    }

    @Override
    public void after(Duration delay, Runnable task) {
        pending.add(new Pending(now + delay.toNanos(), task));
    }

    public boolean isEmpty() {
        return pending.isEmpty();
    }

    /** Runs every task in time order, including the ones scheduled by other tasks. */
    public void runAll() {
        while (!pending.isEmpty()) {
            pending.sort(Comparator.comparingLong(Pending::atNanos)); // stable: equal times keep their order
            Pending next = pending.remove(0);
            now = next.atNanos();
            next.task().run();
        }
    }
}
