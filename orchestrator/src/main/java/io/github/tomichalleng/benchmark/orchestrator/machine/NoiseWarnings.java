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
     * @param turboBoost     whether Turbo Boost was on (empty if unknown)
     * @param frequenciesMhz the mean CPU frequency, one sample per second
     * @param baseMhz        the CPU base frequency (empty if unknown)
     * @param throttleEvents how many times the CPU throttled during the run, from its own
     *                       counters (empty if the machine has none)
     */
    public static List<String> evaluate(Optional<Boolean> onAcPower, Optional<String> governor,
            Optional<Boolean> turboBoost, List<Double> frequenciesMhz, OptionalDouble baseMhz, OptionalLong throttleEvents) {
        List<String> warnings = new ArrayList<>();
        if (onAcPower.equals(Optional.of(false))) {
            warnings.add("on battery: the CPU may lower its frequency");
        }
        governor.filter(g -> !g.equals("performance"))
                .ifPresent(g -> warnings.add("governor '" + g + "' (use 'performance')"));
        if (turboBoost.equals(Optional.of(true))) {
            warnings.add("Turbo Boost is on: the CPU speed changes with temperature (turn it off, see docs/machine-guide.md)");
        }
        if (throttleEvents.isPresent()) {
            // The CPU's own counters: the frequency would mislead, since idle cores sleep at a low clock.
            if (throttleEvents.getAsLong() > 0) {
                warnings.add("the CPU throttled " + throttleEvents.getAsLong()
                        + " times during the run (thermal throttle counters)");
            }
        } else if (turboBoost.equals(Optional.of(false))) {
            // The frequency rule does not apply: idle cores then keep the mean below base all the
            // time. Nothing else can see throttling, so say so instead of staying silent.
            warnings.add("throttling not checked: this machine has no CPU throttle counters, "
                    + "and with Turbo Boost off the frequency cannot show it");
        } else if (baseMhz.isPresent() && !frequenciesMhz.isEmpty()) {
            if (longestRunBelow(frequenciesMhz, baseMhz.getAsDouble()) >= THROTTLING_SAMPLES) {
                warnings.add("mean frequency below base for at least 10 s (possible throttling)");
            }
        } else {
            // No counters and no frequency to compare: say so instead of staying silent.
            warnings.add("throttling not checked: this machine has no CPU throttle counters, "
                    + "and its CPU frequency or base frequency cannot be read");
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
