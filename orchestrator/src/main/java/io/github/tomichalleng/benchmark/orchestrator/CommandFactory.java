package io.github.tomichalleng.benchmark.orchestrator;

import io.github.tomichalleng.benchmark.orchestrator.execution.Configuration;
import java.nio.file.Path;
import java.util.List;

/**
 * Builds the command line that starts the server of one run. In production it is
 * {@code ServerCommand::build}; the tests pass one that starts a fake server.
 */
@FunctionalInterface
public interface CommandFactory {

    List<String> build(Configuration configuration, Path runDir, int port);
}
