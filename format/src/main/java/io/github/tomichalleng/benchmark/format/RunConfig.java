package io.github.tomichalleng.benchmark.format;

import java.util.Objects;

/**
 * What the orchestrator tells the agent in {@code benchmark-agent.json}.
 *
 * @param scenario scenario to run
 * @param output   path where the agent writes {@code result.json}
 * @param mode     {@code measure} (normal run) or {@code prepare} (create the reference world and shut down)
 */
public record RunConfig(Scenario scenario, String output, String mode) {

    public RunConfig {
        Objects.requireNonNull(scenario, "scenario");
        Objects.requireNonNull(output, "output");
        if (!"measure".equals(mode) && !"prepare".equals(mode)) {
            throw new IllegalArgumentException("mode must be 'measure' or 'prepare' (is '" + mode + "')");
        }
    }
}
