package io.github.tomichalleng.benchmark.agent.players;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class MovementSpeedsTest {

    /** The stable server's default movement: base 5.5, run x1, sprint x1.273, flying 10.32. */
    private static final MovementSpeeds DEFAULT = MovementSpeeds.of(5.5, 1, 1.273, 10.32);

    @Test
    void sprintIsBaseTimesItsMultiplier() {
        assertEquals(7.0015, DEFAULT.sprint(), 1e-9);
    }

    @Test
    void runIsBaseTimesItsMultiplier() {
        assertEquals(5.5, DEFAULT.run(), 1e-9);
    }

    @Test
    void flyIsTheHorizontalFlySpeed() {
        assertEquals(10.32, DEFAULT.fly(), 1e-9);
    }

    @Test
    void aModeNamesItsSpeed() {
        assertEquals(7.0015, DEFAULT.of("sprint"), 1e-9);
        assertEquals(10.32, DEFAULT.of("fly"), 1e-9);
        assertThrows(IllegalArgumentException.class, () -> DEFAULT.of("swim"));
    }
}
