package io.github.tomichalleng.benchmark.agent;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;

/** The real scheduler of the agent: its own thread, and the same clock as the server's tick timestamps. */
class SystemSchedulerTest {

    private static final Duration DELAY = Duration.ofMillis(200);

    @Test
    void afterRunsTheTaskLater() throws Exception {
        try (SystemScheduler scheduler = new SystemScheduler(error -> { })) {
            long scheduledAt = System.nanoTime();
            CompletableFuture<Long> ranAt = new CompletableFuture<>();

            scheduler.after(DELAY, () -> ranAt.complete(System.nanoTime()));

            long elapsed = ranAt.get(5, TimeUnit.SECONDS) - scheduledAt;
            assertTrue(elapsed >= DELAY.toNanos(), "ran after " + elapsed + " ns");
        }
    }

    @Test
    void nowIsSystemNanoTime() {
        // The server stamps each tick with System.nanoTime() (decision 0002, Q15).
        try (SystemScheduler scheduler = new SystemScheduler(error -> { })) {
            long before = System.nanoTime();
            long now = scheduler.nowNanos();
            long after = System.nanoTime();
            assertTrue(before <= now && now <= after);
        }
    }

    @Test
    void itsThreadNeverKeepsTheServerAlive() throws Exception {
        try (SystemScheduler scheduler = new SystemScheduler(error -> { })) {
            CompletableFuture<Boolean> daemon = new CompletableFuture<>();
            scheduler.after(Duration.ZERO, () -> daemon.complete(Thread.currentThread().isDaemon()));
            assertTrue(daemon.get(5, TimeUnit.SECONDS));
        }
    }

    @Test
    void aFailingTaskIsReportedNotSwallowed() throws Exception {
        // A plain ScheduledExecutorService would keep the exception to itself.
        CompletableFuture<Throwable> reported = new CompletableFuture<>();
        try (SystemScheduler scheduler = new SystemScheduler(reported::complete)) {
            scheduler.after(Duration.ZERO, () -> {
                throw new IllegalStateException("boom");
            });
            assertEquals("boom", reported.get(5, TimeUnit.SECONDS).getMessage());
        }
    }

    @Test
    void closeCancelsPendingTasks() throws Exception {
        AtomicBoolean ran = new AtomicBoolean();
        SystemScheduler scheduler = new SystemScheduler(error -> { });
        scheduler.after(DELAY, () -> ran.set(true));

        scheduler.close();

        new CountDownLatch(1).await(2 * DELAY.toMillis(), TimeUnit.MILLISECONDS); // wait past the delay
        assertFalse(ran.get());
    }
}
