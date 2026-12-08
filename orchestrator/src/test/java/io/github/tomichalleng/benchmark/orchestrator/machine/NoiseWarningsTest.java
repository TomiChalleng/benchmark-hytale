package io.github.tomichalleng.benchmark.orchestrator.machine;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.OptionalLong;
import org.junit.jupiter.api.Test;

/** Conditions that can add noise to a run, turned into warnings for the report. */
class NoiseWarningsTest {

    private static final OptionalDouble BASE = OptionalDouble.of(2700);
    /** A machine without throttle counters: the frequency rule applies. */
    private static final OptionalLong NO_COUNTERS = OptionalLong.empty();
    /** Turbo Boost off, as the machine guide asks. */
    private static final Optional<Boolean> TURBO_OFF = Optional.of(false);
    /** A machine where the Turbo Boost state cannot be read. */
    private static final Optional<Boolean> TURBO_UNKNOWN = Optional.empty();

    /** {@code below} samples at 2000 MHz in a row, surrounded by samples at 3900 MHz. */
    private static List<Double> samplesWithADip(int below) {
        List<Double> samples = new ArrayList<>(Collections.nCopies(5, 3900.0));
        samples.addAll(Collections.nCopies(below, 2000.0));
        samples.addAll(Collections.nCopies(5, 3900.0));
        return samples;
    }

    @Test
    void goodConditionsGiveNoWarnings() {
        assertEquals(List.of(),
                NoiseWarnings.evaluate(Optional.of(true), Optional.of("performance"), TURBO_OFF, samplesWithADip(0), BASE,
                        OptionalLong.of(0)));
    }

    @Test
    void onBatteryWarns() {
        assertEquals(List.of("on battery: the CPU may lower its frequency"),
                NoiseWarnings.evaluate(Optional.of(false), Optional.of("performance"), TURBO_OFF, samplesWithADip(0), BASE,
                        OptionalLong.of(0)));
    }

    @Test
    void anotherGovernorWarns() {
        assertEquals(List.of("governor 'powersave' (use 'performance')"),
                NoiseWarnings.evaluate(Optional.of(true), Optional.of("powersave"), TURBO_OFF, samplesWithADip(0), BASE,
                        OptionalLong.of(0)));
    }

    @Test
    void sustainedThrottlingWarns() {
        assertEquals(List.of("mean frequency below base for at least 10 s (possible throttling)"),
                NoiseWarnings.evaluate(Optional.of(true), Optional.of("performance"), TURBO_UNKNOWN, samplesWithADip(12), BASE, NO_COUNTERS));
    }

    @Test
    void aShortDipDoesNotWarn() {
        // 9 samples below base, one per second: not yet 10 s.
        assertEquals(List.of(),
                NoiseWarnings.evaluate(Optional.of(true), Optional.of("performance"), TURBO_UNKNOWN, samplesWithADip(9), BASE, NO_COUNTERS));
    }

    @Test
    void risingThrottleCountersWarn() {
        assertEquals(List.of("the CPU throttled 3 times during the run (thermal throttle counters)"),
                NoiseWarnings.evaluate(Optional.of(true), Optional.of("performance"), TURBO_OFF, samplesWithADip(0), BASE,
                        OptionalLong.of(3)));
    }

    @Test
    void withThrottleCountersALowFrequencyDoesNotWarn() {
        // Seen in the first real run: idle cores sleep at a low clock and pull the mean below
        // base, at 68 °C. The counters say what really happened: no throttling.
        assertEquals(List.of(),
                NoiseWarnings.evaluate(Optional.of(true), Optional.of("performance"), TURBO_OFF, samplesWithADip(12), BASE,
                        OptionalLong.of(0)));
    }

    @Test
    void turboBoostOnWarns() {
        assertEquals(List.of("Turbo Boost is on: the CPU speed changes with temperature (turn it off, see docs/machine-guide.md)"),
                NoiseWarnings.evaluate(Optional.of(true), Optional.of("performance"), Optional.of(true), samplesWithADip(0),
                        BASE, OptionalLong.of(0)));
    }

    @Test
    void withTurboBoostOffAndNoCountersThrottlingIsNotChecked() {
        // Seen on the laptop with Turbo Boost off: the mean of all cores stays a little below base
        // (2480-2540 MHz against 2700) because idle cores slow down, so the frequency rule cannot
        // tell that from throttling and does not apply. Without throttle counters nothing can see
        // throttling then: the report says so instead of staying silent.
        assertEquals(List.of("throttling not checked: this machine has no CPU throttle counters, "
                        + "and with Turbo Boost off the frequency cannot show it"),
                NoiseWarnings.evaluate(Optional.of(true), Optional.of("performance"), TURBO_OFF, samplesWithADip(12), BASE,
                        NO_COUNTERS));
    }

    @Test
    void withNoCountersAndNoBaseFrequencyThrottlingIsNotChecked() {
        // Unknown power supply and governor are not warned about, but a throttling check that cannot
        // run is: the report says so instead of staying silent (final review).
        assertEquals(List.of(NOT_CHECKED_NO_FREQUENCY),
                NoiseWarnings.evaluate(Optional.empty(), Optional.empty(), TURBO_UNKNOWN, samplesWithADip(12),
                        OptionalDouble.empty(), NO_COUNTERS));
    }

    @Test
    void withNoCountersAndNoFrequencySamplesThrottlingIsNotChecked() {
        assertEquals(List.of(NOT_CHECKED_NO_FREQUENCY),
                NoiseWarnings.evaluate(Optional.of(true), Optional.of("performance"), TURBO_UNKNOWN, List.of(), BASE,
                        NO_COUNTERS));
    }

    @Test
    void withThrottleCountersAnUnknownFrequencyDoesNotMatter() {
        assertEquals(List.of(),
                NoiseWarnings.evaluate(Optional.of(true), Optional.of("performance"), TURBO_UNKNOWN, List.of(),
                        OptionalDouble.empty(), OptionalLong.of(0)));
    }

    private static final String NOT_CHECKED_NO_FREQUENCY = "throttling not checked: this machine has no CPU throttle "
            + "counters, and its CPU frequency or base frequency cannot be read";
}
