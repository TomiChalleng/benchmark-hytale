package io.github.tomichalleng.benchmark.format;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Definition of a scenario ({@code scenarios/<name>.json}).
 *
 * <p>The constructor validates the values, so an invalid scenario cannot exist.
 *
 * @param name               scenario name, for example {@code chunks-generation}; the file is {@code <name>.json}
 * @param workload           what the agent runs, for example {@code chunks-generation}; several scenarios can
 *                           share one, for example with different world settings
 * @param mode               {@code quick} or {@code full}
 * @param referenceWorld     folder of the reference world that is copied for every run
 * @param seed               seed the reference world was generated with
 * @param warmupSeconds      warm-up seconds, which are discarded
 * @param measurementSeconds measurement seconds (or time limit, depending on the scenario)
 * @param runsPerSide        runs of A and of B
 * @param relativeThreshold  smallest effect that counts as a change, for example 0.05 = 5 %
 * @param parameters         scenario-specific parameters, each a number (always read as a double) or text,
 *                           for example a fake player's route
 * @param worldSettings      written as-is into the reference world's {@code config.json}
 *                           (for example {@code IsGameTimePaused}); empty for none (decision 0004)
 * @param judgedMetrics      the metrics that get a verdict in this scenario (its own subsystem's, plan 2
 *                           design 5.5); every other metric is shown with its medians and interval, as
 *                           "not judged"; empty for none
 * @param calibration        the repository path of the note whose noise test set this scenario's runs per side,
 *                           threshold and judged metrics; {@code null} if it has not been calibrated,
 *                           and the report then says so
 */
public record Scenario(String name, String workload, String mode, String referenceWorld, long seed, int warmupSeconds,
        int measurementSeconds, int runsPerSide, double relativeThreshold, Map<String, Object> parameters,
        Map<String, Object> worldSettings, List<String> judgedMetrics, String calibration) {

    public Scenario {
        Objects.requireNonNull(name, "name");
        if (workload == null || workload.isBlank()) {
            throw new IllegalArgumentException("workload must name what the agent runs (is '" + workload + "')");
        }
        Objects.requireNonNull(referenceWorld, "referenceWorld");
        if (!"quick".equals(mode) && !"full".equals(mode)) {
            throw new IllegalArgumentException("mode must be 'quick' or 'full' (is '" + mode + "')");
        }
        if (warmupSeconds < 0) {
            throw new IllegalArgumentException("warmupSeconds cannot be negative (is " + warmupSeconds + ")");
        }
        if (measurementSeconds <= 0) {
            throw new IllegalArgumentException("measurementSeconds must be greater than 0 (is " + measurementSeconds + ")");
        }
        if (runsPerSide < 3) {
            throw new IllegalArgumentException("runsPerSide must be at least 3 (is " + runsPerSide + ")");
        }
        if (!(relativeThreshold > 0 && relativeThreshold < 1)) {
            throw new IllegalArgumentException("relativeThreshold must be between 0 and 1, exclusive (is " + relativeThreshold + ")");
        }
        parameters = numbersOrText(Objects.requireNonNull(parameters, "parameters"));
        worldSettings = Map.copyOf(Objects.requireNonNull(worldSettings, "worldSettings"));
        if (worldSettings.containsKey("Seed")) {
            throw new IllegalArgumentException("worldSettings cannot contain 'Seed': use the 'seed' field");
        }
        Objects.requireNonNull(judgedMetrics, "judgedMetrics");
        var seen = new HashSet<String>();
        for (String metric : judgedMetrics) {
            if (metric == null || metric.isBlank()) {
                throw new IllegalArgumentException("judgedMetrics contains an empty name");
            }
            if (!seen.add(metric)) {
                throw new IllegalArgumentException("judgedMetrics names " + metric + " twice");
            }
        }
        judgedMetrics = List.copyOf(judgedMetrics);
        if (calibration != null && calibration.isBlank()) {
            throw new IllegalArgumentException("calibration must be the path of a note, or null if not calibrated");
        }
    }

    /** The parameters with every number as a {@code Double}; anything but numbers and text is refused. */
    private static Map<String, Object> numbersOrText(Map<String, Object> parameters) {
        Map<String, Object> checked = new HashMap<>();
        parameters.forEach((name, value) -> {
            switch (value) {
                case Number number -> checked.put(name, number.doubleValue());
                case String text -> checked.put(name, text);
                case null -> throw new IllegalArgumentException("parameter '" + name + "' must be a number or text (is null)");
                default -> throw new IllegalArgumentException("parameter '" + name + "' must be a number or text (is "
                        + value + ")");
            }
        });
        return Map.copyOf(checked);
    }
}
