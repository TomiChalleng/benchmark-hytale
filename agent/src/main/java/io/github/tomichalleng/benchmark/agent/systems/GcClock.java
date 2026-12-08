package io.github.tomichalleng.benchmark.agent.systems;

/**
 * Places the collectors' times on the {@code System.nanoTime} clock. The collectors give each
 * pause's start and end in milliseconds since the JVM finished starting, a moment no public API
 * gives on that clock (the uptime of the runtime bean counts from earlier, tens of milliseconds off).
 * But each notification arrives after its pause ended, so {@code arrival - end} is that moment plus
 * the notification's delay; the smallest over every notification so far is the best estimate,
 * within about 1 ms once a few have arrived (single notifications can come 100 ms late).
 */
final class GcClock {

    private long originNanos = Long.MAX_VALUE;

    /** A notification of a pause that ended {@code endMillis} after the origin arrived at {@code arrivedNanos}. */
    synchronized void observed(long endMillis, long arrivedNanos) {
        originNanos = Math.min(originNanos, arrivedNanos - endMillis * 1_000_000L);
    }

    /** @throws IllegalStateException before the first notification */
    synchronized long toNanos(long millis) {
        if (originNanos == Long.MAX_VALUE) {
            throw new IllegalStateException("no collection has been seen yet");
        }
        return originNanos + millis * 1_000_000L;
    }
}
