package io.github.tomichalleng.benchmark.orchestrator.machine;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.OptionalLong;

/** Turns machine conditions that add noise into warnings for the report. */
public final class NoiseWarnings {

    /** Samples are taken once per second, so 10 samples are 10 s. */
    private static final int THROTTLING_SAMPLES = 10;

    private NoiseWarnings() {
    }

    /**
     * @param onAcPower      whether the laptop was plugged in (empty if unknown)
     * @param governor       the CPU governor (empty if unknown)
     * @param frequenciesMhz the mean CPU frequency, one sample per second
     * @param baseMhz        the CPU base frequency (empty if unknown)
     * @param throttleEvents how many times the CPU throttled during the run, from its own
     *                       counters (empty if the machine has none)
     */
    public static List<String> evaluate(Optional<Boolean> onAcPower, Optional<String> governor,
            List<Double> frequenciesMhz, OptionalDouble baseMhz, OptionalLong throttleEvents) {
        List<String> warnings = new ArrayList<>();
        if (onAcPower.equals(Optional.of(false))) {
            warnings.add("on battery: the CPU may lower its frequency");
        }
        governor.filter(g -> !g.equals("performance"))
                .ifPresent(g -> warnings.add("governor '" + g + "' (use 'performance')"));
        if (throttleEvents.isPresent()) {
            // The CPU's own counters: the frequency would mislead, since idle cores sleep at a low clock.
            if (throttleEvents.getAsLong() > 0) {
                warnings.add("the CPU throttled " + throttleEvents.getAsLong()
                        + " times during the run (thermal throttle counters)");
            }
        } else if (baseMhz.isPresent() && longestRunBelow(frequenciesMhz, baseMhz.getAsDouble()) >= THROTTLING_SAMPLES) {
            warnings.add("mean frequency below base for at least 10 s (possible throttling)");
        }
        return List.copyOf(warnings);
    }

    /** The longest number of consecutive samples below {@code limit}. */
    private static int longestRunBelow(List<Double> samples, double limit) {
        int longest = 0;
        int current = 0;
        for (double sample : samples) {
            current = sample < limit ? current + 1 : 0;
            longest = Math.max(longest, current);
        }
        return longest;
    }
}
