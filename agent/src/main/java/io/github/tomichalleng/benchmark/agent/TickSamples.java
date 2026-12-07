package io.github.tomichalleng.benchmark.agent;

import java.util.Objects;

/**
 * The ticks the server kept: for tick {@code i}, when it happened and how long it lasted.
 *
 * @param timestampsNanos when each tick was recorded ({@code System.nanoTime})
 * @param durationsNanos  how long each tick took, in nanoseconds
 */
public record TickSamples(long[] timestampsNanos, long[] durationsNanos) {

    public TickSamples {
        Objects.requireNonNull(timestampsNanos, "timestampsNanos");
        Objects.requireNonNull(durationsNanos, "durationsNanos");
        if (timestampsNanos.length != durationsNanos.length) {
            throw new IllegalArgumentException("there are " + timestampsNanos.length + " timestamps but "
                    + durationsNanos.length + " durations");
        }
    }
}
