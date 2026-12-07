package io.github.tomichalleng.benchmark.orchestrator;

import io.github.tomichalleng.benchmark.format.InvalidFormatException;
import io.github.tomichalleng.benchmark.format.JsonFormat;
import io.github.tomichalleng.benchmark.format.Scenario;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/** Checks that a universe holds the scenario's world: same seed and world settings. */
final class ReferenceWorlds {

    /** Where the server keeps the default world's configuration (decision 0002, Q12). */
    static final String WORLD_CONFIG = "worlds/default/config.json";

    private ReferenceWorlds() {
    }

    /**
     * @param universe the universe folder
     * @return one line per difference; empty if the world is the scenario's
     * @throws IllegalArgumentException if the universe has no valid world config
     */
    static List<String> mismatches(Path universe, Scenario scenario) throws IOException {
        Path config = universe.resolve(WORLD_CONFIG);
        if (!Files.isRegularFile(config)) {
            throw new IllegalArgumentException(universe + " has no " + WORLD_CONFIG);
        }
        try {
            return JsonFormat.worldConfigMismatches(Files.readString(config), scenario.seed(), scenario.worldSettings());
        } catch (InvalidFormatException e) {
            throw new IllegalArgumentException(config + ": " + e.getMessage(), e);
        }
    }
}
