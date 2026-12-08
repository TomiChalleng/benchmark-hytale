package io.github.tomichalleng.benchmark.agent.probe;

/**
 * Something measured over the measured window, besides the ticks: garbage collection, threads,
 * memory, subsystems. The agent opens every probe as the window opens and closes the readings
 * as it closes; each reading gives that window's metrics.
 */
public interface WindowProbe {

    /** What it measures, in words, for error messages: "could not measure {name}: ...". */
    String name();

    /**
     * Called at boot, before any waiting: a probe that cannot work on this JVM or server fails
     * here, not after the warm-up.
     *
     * @throws RuntimeException saying why it cannot measure
     */
    default void check() {
    }

    /**
     * Called as the measured window opens.
     *
     * @throws RuntimeException saying why it cannot measure
     */
    WindowReading open();
}
