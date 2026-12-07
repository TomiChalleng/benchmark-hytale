package io.github.tomichalleng.benchmark.format;

import java.util.Objects;

/**
 * A comparison file ({@code comparisons/<name>.json}): the two server configurations to compare.
 *
 * @param a the baseline, for example the server without the mod
 * @param b the candidate, for example the server with the mod
 */
public record ComparisonSpec(ConfigurationSpec a, ConfigurationSpec b) {

    public ComparisonSpec {
        Objects.requireNonNull(a, "a");
        Objects.requireNonNull(b, "b");
    }
}
