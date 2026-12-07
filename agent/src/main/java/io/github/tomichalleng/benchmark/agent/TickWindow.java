package io.github.tomichalleng.benchmark.agent;

import java.util.Arrays;

/** Picks the ticks of the measurement window out of everything the server kept. */
public final class TickWindow {

    private TickWindow() {
    }

    /** The durations of the ticks whose timestamp is in {@code [startNanos, endNanos]}, both included. */
    public static long[] select(TickSamples samples, long startNanos, long endNanos) {
        long[] timestamps = samples.timestampsNanos();
        long[] durations = samples.durationsNanos();
        long[] selected = new long[durations.length];
        int count = 0;
        for (int i = 0; i < timestamps.length; i++) {
            if (timestamps[i] >= startNanos && timestamps[i] <= endNanos) {
                selected[count++] = durations[i];
            }
        }
        return Arrays.copyOf(selected, count);
    }
}
