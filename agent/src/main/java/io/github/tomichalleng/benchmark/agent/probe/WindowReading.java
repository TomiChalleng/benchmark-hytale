package io.github.tomichalleng.benchmark.agent.probe;

import io.github.tomichalleng.benchmark.format.Metric;
import java.util.List;

/** A probe opened on a window; closing it gives the metrics of that window. */
@FunctionalInterface
public interface WindowReading {

    /** What the reader should know about the window that is not a metric; read after {@link #close}. */
    default List<String> notes() {
        return List.of();
    }

    /**
     * Called as the measured window closes.
     *
     * @param startNanos when the window opened, on the scheduler's clock
     * @param endNanos   when it closed, on the same clock
     * @throws RuntimeException saying why it cannot measure
     */
    List<Metric> close(long startNanos, long endNanos);
}
