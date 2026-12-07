package io.github.tomichalleng.benchmark.orchestrator.execution;

/**
 * A run that is planned but has not happened yet.
 *
 * @param side  {@code "A"} or {@code "B"}
 * @param index run number within its side, from 1
 */
public record PlannedRun(String side, int index) {

    /** For example {@code "B-2"}; also the name of the run's directory. */
    public String name() {
        return side + "-" + index;
    }
}
