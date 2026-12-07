package io.github.tomichalleng.benchmark.orchestrator.execution;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Order of the runs: A B B A A B B A… A slow drift (the laptop warming up)
 * then hits both sides equally; with A B A B, B would always run a bit later.
 */
class RunPlanTest {

    private static List<String> names(List<PlannedRun> runs) {
        return runs.stream().map(PlannedRun::name).toList();
    }

    @Test
    void abbaOfThree() {
        assertEquals(List.of("A-1", "B-1", "B-2", "A-2", "A-3", "B-3"), names(RunPlan.abba(3)));
    }

    @Test
    void abbaOfFour() {
        assertEquals(List.of("A-1", "B-1", "B-2", "A-2", "A-3", "B-3", "B-4", "A-4"), names(RunPlan.abba(4)));
    }

    @Test
    void zeroRunsFails() {
        assertThrows(IllegalArgumentException.class, () -> RunPlan.abba(0));
    }
}
