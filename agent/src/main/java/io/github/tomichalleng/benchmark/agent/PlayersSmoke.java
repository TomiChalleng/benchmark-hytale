package io.github.tomichalleng.benchmark.agent;

import io.github.tomichalleng.benchmark.format.Direction;
import io.github.tomichalleng.benchmark.format.Metric;
import java.util.List;

/**
 * The metrics of the {@code players-smoke} workload (plan 2 design, 5.12): a check that the fake
 * players still work with a server version, so they are never judged.
 */
final class PlayersSmoke {

    private static final String GROUP = "Players";

    private PlayersSmoke() {
    }

    /**
     * @param joinNanos how long the players took to reach gameplay
     * @param packets   packets the server sent them in the window
     */
    static List<Metric> metrics(long joinNanos, long packets) {
        return List.of(new Metric("join_ms", GROUP, "ms", Direction.LOWER_IS_BETTER, joinNanos / 1e6),
                new Metric("packets_received", GROUP, "packets", Direction.LOWER_IS_BETTER, packets));
    }
}
