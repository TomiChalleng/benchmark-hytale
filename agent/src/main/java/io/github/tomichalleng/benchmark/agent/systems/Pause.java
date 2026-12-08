package io.github.tomichalleng.benchmark.agent.systems;

/**
 * A stop-the-world pause of the garbage collector, on the {@code System.nanoTime} clock.
 *
 * @param startNanos when every Java thread stopped
 * @param endNanos   when they went on
 */
public record Pause(long startNanos, long endNanos) {

    public Pause {
        if (endNanos < startNanos) {
            throw new IllegalArgumentException("a pause cannot end (" + endNanos + ") before it starts (" + startNanos + ")");
        }
    }

    /** How long this pause and {@code [fromNanos, toNanos]} have in common; 0 if nothing. */
    long overlapNanos(long fromNanos, long toNanos) {
        return Math.max(0, Math.min(endNanos, toNanos) - Math.max(startNanos, fromNanos));
    }
}
