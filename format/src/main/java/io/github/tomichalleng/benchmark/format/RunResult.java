package io.github.tomichalleng.benchmark.format;

import java.util.List;
import java.util.Objects;

/**
 * What the agent writes to {@code result.json} at the end of a run.
 *
 * @param schemaVersion   version of this format; see {@link #SCHEMA_VERSION}
 * @param scenario        name of the scenario that ran
 * @param hytaleVersion   server version, or {@code "unknown"}
 * @param javaVersion     version of the JVM that ran the server
 * @param measuredSeconds actual length of the measurement window
 * @param metrics         measured values
 * @param error           {@code null} if the run went well; otherwise, what failed
 */
public record RunResult(int schemaVersion, String scenario, String hytaleVersion, String javaVersion,
        double measuredSeconds, List<Metric> metrics, String error) {

    /** Bumped whenever the format changes in an incompatible way. */
    public static final int SCHEMA_VERSION = 1;

    public RunResult {
        Objects.requireNonNull(scenario, "scenario");
        Objects.requireNonNull(hytaleVersion, "hytaleVersion");
        Objects.requireNonNull(javaVersion, "javaVersion");
        metrics = List.copyOf(Objects.requireNonNull(metrics, "metrics"));
    }
}
