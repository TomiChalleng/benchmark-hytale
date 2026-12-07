package io.github.tomichalleng.benchmark.orchestrator.statistics;

import io.github.tomichalleng.benchmark.format.MachineConditions;
import io.github.tomichalleng.benchmark.format.RunResult;
import java.util.Objects;

/**
 * Everything known about one finished run.
 *
 * @param side       {@code "A"} or {@code "B"}
 * @param index      run number within its side, from 1
 * @param result     what the agent wrote
 * @param conditions the machine state during the run
 */
public record RunRecord(String side, int index, RunResult result, MachineConditions conditions) {

    public RunRecord {
        if (!"A".equals(side) && !"B".equals(side)) {
            throw new IllegalArgumentException("side must be 'A' or 'B' (is '" + side + "')");
        }
        Objects.requireNonNull(result, "result");
        Objects.requireNonNull(conditions, "conditions");
    }

    /** For example {@code "B-2"}. */
    public String name() {
        return side + "-" + index;
    }
}
