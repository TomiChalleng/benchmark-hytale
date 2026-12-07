package io.github.tomichalleng.benchmark.orchestrator.execution;

import java.util.ArrayList;
import java.util.List;

/** The order in which the runs are executed. */
public final class RunPlan {

    private RunPlan() {
    }

    /**
     * A B B A A B B A… : pair {@code k} is "A then B" when {@code k} is odd and
     * "B then A" when it is even, so a slow drift affects both sides equally.
     */
    public static List<PlannedRun> abba(int runsPerSide) {
        if (runsPerSide < 1) {
            throw new IllegalArgumentException("runsPerSide must be at least 1 (is " + runsPerSide + ")");
        }
        List<PlannedRun> runs = new ArrayList<>();
        for (int k = 1; k <= runsPerSide; k++) {
            boolean aFirst = k % 2 == 1;
            runs.add(new PlannedRun(aFirst ? "A" : "B", k));
            runs.add(new PlannedRun(aFirst ? "B" : "A", k));
        }
        return List.copyOf(runs);
    }
}
