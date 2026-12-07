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
                NoiseWarnings.evaluate(Optional.of(true), Optional.of("performance"), samplesWithADip(0), BASE, NO_COUNTERS));
    }

    @Test
    void onBatteryWarns() {
        assertEquals(List.of("on battery: the CPU may lower its frequency"),
                NoiseWarnings.evaluate(Optional.of(false), Optional.of("performance"), samplesWithADip(0), BASE, NO_COUNTERS));
    }

    @Test
    void anotherGovernorWarns() {
        assertEquals(List.of("governor 'powersave' (use 'performance')"),
                NoiseWarnings.evaluate(Optional.of(true), Optional.of("powersave"), samplesWithADip(0), BASE, NO_COUNTERS));
    }

    @Test
    void sustainedThrottlingWarns() {
        assertEquals(List.of("mean frequency below base for at least 10 s (possible throttling)"),
                NoiseWarnings.evaluate(Optional.of(true), Optional.of("performance"), samplesWithADip(12), BASE, NO_COUNTERS));
    }

    @Test
    void aShortDipDoesNotWarn() {
        // 9 samples below base, one per second: not yet 10 s.
        assertEquals(List.of(),
                NoiseWarnings.evaluate(Optional.of(true), Optional.of("performance"), samplesWithADip(9), BASE, NO_COUNTERS));
    }

    @Test
    void risingThrottleCountersWarn() {
        assertEquals(List.of("the CPU throttled 3 times during the run (thermal throttle counters)"),
                NoiseWarnings.evaluate(Optional.of(true), Optional.of("performance"), samplesWithADip(0), BASE,
                        OptionalLong.of(3)));
    }

    @Test
    void withThrottleCountersALowFrequencyDoesNotWarn() {
        // Seen in the first real run: idle cores sleep at a low clock and pull the mean below
        // base, at 68 °C. The counters say what really happened: no throttling.
        assertEquals(List.of(),
                NoiseWarnings.evaluate(Optional.of(true), Optional.of("performance"), samplesWithADip(12), BASE,
                        OptionalLong.of(0)));
    }

    @Test
    void unknownValuesDoNotWarn() {
        assertEquals(List.of(),
                NoiseWarnings.evaluate(Optional.empty(), Optional.empty(), samplesWithADip(12), OptionalDouble.empty(), NO_COUNTERS));
    }
}
