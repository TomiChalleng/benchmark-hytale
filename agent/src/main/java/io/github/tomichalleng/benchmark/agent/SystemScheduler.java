package io.github.tomichalleng.benchmark.agent;

import java.time.Duration;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * The agent's real scheduler: its own daemon thread, so it never delays the server's
 * own scheduler, and {@code System.nanoTime()} as its clock, the same one the server
 * uses to stamp each tick (decision 0002, Q15).
 */
public final class SystemScheduler implements Scheduler, AutoCloseable {

    private final ScheduledExecutorService executor;
    private final Consumer<Throwable> onError;

    /** @param onError receives any exception a task throws; a plain executor would keep it to itself */
    public SystemScheduler(Consumer<Throwable> onError) {
        this.onError = onError;
        this.executor = Executors.newSingleThreadScheduledExecutor(task -> {
            Thread thread = new Thread(task, "benchmark-agent");
            thread.setDaemon(true); // never keeps the server alive
            return thread;
        });
    }

    @Override
    public long nowNanos() {
        return System.nanoTime();
    }

    @Override
    public void after(Duration delay, Runnable task) {
        executor.schedule(() -> {
            try {
                task.run();
            } catch (Throwable e) {
                onError.accept(e);
            }
        }, delay.toNanos(), TimeUnit.NANOSECONDS);
    }

    /** Cancels the pending tasks and stops the thread. */
    @Override
    public void close() {
        executor.shutdownNow();
    }
}
