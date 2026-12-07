package io.github.tomichalleng.benchmark.format;

/** Which direction of change is good for a metric. */
public enum Direction {
    /** For example, tick duration: the lower, the better. */
    LOWER_IS_BETTER,
    /** For example, ticks completed in a fixed time: the higher, the better. */
    HIGHER_IS_BETTER
}
