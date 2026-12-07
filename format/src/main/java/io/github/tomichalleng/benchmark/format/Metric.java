package io.github.tomichalleng.benchmark.format;

import java.util.Objects;

/**
 * A value measured in one run.
 *
 * @param name      stable identifier, for example {@code tick_p95_ms}
 * @param group     report group, for example {@code Tick} or {@code Chunks}
 * @param unit      unit of {@code value}, for example {@code ms}
 * @param direction whether it is better for it to go up or down
 * @param value     the summary value for the run
 */
public record Metric(String name, String group, String unit, Direction direction, double value) {

    public Metric {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(group, "group");
        Objects.requireNonNull(unit, "unit");
        Objects.requireNonNull(direction, "direction");
    }
}
