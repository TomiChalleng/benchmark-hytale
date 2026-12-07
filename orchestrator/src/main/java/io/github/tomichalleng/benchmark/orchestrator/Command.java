package io.github.tomichalleng.benchmark.orchestrator;

import java.nio.file.Path;
import java.util.Objects;

/**
 * What the user asked {@code bench} to do. The interface is {@code sealed}: these
 * are the only kinds of command, so a {@code switch} over them can check that
 * every kind is handled.
 */
public sealed interface Command permits Command.Quick, Command.Compare, Command.PrepareWorld {

    /**
     * {@code bench quick}: run a quick comparison of A and B.
     *
     * @param scenario   the scenario file
     * @param comparison the comparison file (configurations A and B)
     * @param agentJar   the agent JAR installed in every run
     * @param workDir    where the runs happen; tmpfs, so no disk adds noise (decision 0005)
     */
    record Quick(Path scenario, Path comparison, Path agentJar, Path workDir) implements Command {

        public Quick {
            Objects.requireNonNull(scenario, "scenario");
            Objects.requireNonNull(comparison, "comparison");
            Objects.requireNonNull(agentJar, "agentJar");
            Objects.requireNonNull(workDir, "workDir");
        }
    }

    /**
     * {@code bench compare}: write the report again from the runs already in a results directory.
     *
     * @param resultsDir the directory of one comparison, for example {@code results/2026-12-07_101500-idle}
     */
    record Compare(Path resultsDir) implements Command {

        public Compare {
            Objects.requireNonNull(resultsDir, "resultsDir");
        }
    }

    /**
     * {@code bench prepare-world}: create a scenario's reference world with configuration A.
     *
     * @param scenario   the scenario file (its seed and world settings are used)
     * @param comparison the comparison file; only configuration A is started
     * @param agentJar   the agent JAR
     * @param output     where the new world is copied; it must not exist
     */
    record PrepareWorld(Path scenario, Path comparison, Path agentJar, Path output) implements Command {

        public PrepareWorld {
            Objects.requireNonNull(scenario, "scenario");
            Objects.requireNonNull(comparison, "comparison");
            Objects.requireNonNull(agentJar, "agentJar");
            Objects.requireNonNull(output, "output");
        }
    }
}
