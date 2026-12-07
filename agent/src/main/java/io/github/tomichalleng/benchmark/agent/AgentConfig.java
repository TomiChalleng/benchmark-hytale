package io.github.tomichalleng.benchmark.agent;

import io.github.tomichalleng.benchmark.format.InvalidFormatException;
import io.github.tomichalleng.benchmark.format.JsonFormat;
import io.github.tomichalleng.benchmark.format.RunConfig;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;
import java.util.Optional;

/**
 * What the orchestrator asked for, read from the file named by {@code -Dbenchmark.config}.
 *
 * @param run the scenario, where to write the result, and the mode
 */
public record AgentConfig(RunConfig run) {

    /** The system property the orchestrator sets on the server's command line. */
    public static final String PROPERTY = "benchmark.config";

    public AgentConfig {
        Objects.requireNonNull(run, "run");
    }

    /**
     * @return empty if the property is not set: the server was not started by the
     *         orchestrator, and the plugin must do nothing
     * @throws IOException if the property names a file that cannot be read or is not valid
     */
    public static Optional<AgentConfig> fromSystemProperty() throws IOException {
        String path = System.getProperty(PROPERTY);
        if (path == null) {
            return Optional.empty();
        }
        Path file = Path.of(path);
        try {
            return Optional.of(new AgentConfig(JsonFormat.readRunConfig(Files.readString(file))));
        } catch (IOException | InvalidFormatException e) {
            throw new IOException("cannot read the benchmark configuration " + file + ": " + e.getMessage(), e);
        }
    }
}
