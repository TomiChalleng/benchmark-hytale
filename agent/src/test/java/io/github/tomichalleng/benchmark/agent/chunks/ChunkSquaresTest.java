package io.github.tomichalleng.benchmark.agent.chunks;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** The {@code parameters} of {@code scenarios/chunks-generation.json}, read and checked. */
class ChunkSquaresTest {

    /** Valid parameters: measured square around (200, 200), warm-up square around (-200, 200). */
    private static Map<String, Object> valid() {
        Map<String, Object> p = new HashMap<>();
        p.put("centerX", 200.0);
        p.put("centerZ", 200.0);
        p.put("radius", 8.0);
        p.put("inFlight", 8.0);
        p.put("warmupCenterX", -200.0);
        p.put("warmupCenterZ", 200.0);
        p.put("warmupRadius", 3.0);
        return p;
    }

    private static String failure(Map<String, Object> p) {
        return assertThrows(IllegalArgumentException.class, () -> ChunkSquares.from("chunks-generation", p)).getMessage();
    }

    @Test
    void readsTheParameters() {
        var p = ChunkSquares.from("chunks-generation", valid());

        assertEquals(new ChunkSquares(200, 200, 8, 8, -200, 200, 3), p);
        assertEquals(ChunkSet.spiral(200, 200, 8), p.measuredChunks());
        assertEquals(ChunkSet.spiral(-200, 200, 3), p.warmupChunks());
    }

    @Test
    void aMissingParameterFailsNamingIt() {
        var p = valid();
        p.remove("warmupRadius");

        assertTrue(failure(p).contains("warmupRadius"), failure(p));
    }

    @Test
    void anUnknownParameterFailsNamingIt() {
        // For example, a typo next to the right name.
        var p = valid();
        p.put("radious", 8.0);

        assertTrue(failure(p).contains("radious"), failure(p));
    }

    @Test
    void anUnknownParameterNamesTheWorkloadItWasGivenTo() {
        // chunks-generation and chunks-loading take the same squares.
        var p = valid();
        p.put("generate", 1.0);

        var e = assertThrows(IllegalArgumentException.class, () -> ChunkSquares.from("chunks-loading", p));
        assertTrue(e.getMessage().contains("chunks-loading takes"), e.getMessage());
    }

    @Test
    void aFractionalValueFailsNamingIt() {
        var p = valid();
        p.put("radius", 8.5);

        String message = failure(p);
        assertTrue(message.contains("radius") && message.contains("8.5"), message);
    }

    @Test
    void aTextValueFailsNamingIt() {
        // Scenario parameters may be text (fake players' route and mode); these must be numbers.
        var p = valid();
        p.put("radius", "eight");

        String message = failure(p);
        assertTrue(message.contains("radius") && message.contains("eight"), message);
    }

    @Test
    void outOfRangeValuesFailNamingTheParameter() {
        var negativeRadius = valid();
        negativeRadius.put("radius", -1.0);
        var noRequests = valid();
        noRequests.put("inFlight", 0.0);
        var negativeWarmupRadius = valid();
        negativeWarmupRadius.put("warmupRadius", -1.0);

        assertTrue(failure(negativeRadius).contains("radius"), failure(negativeRadius));
        assertTrue(failure(noRequests).contains("inFlight"), failure(noRequests));
        assertTrue(failure(negativeWarmupRadius).contains("warmupRadius"), failure(negativeWarmupRadius));
    }

    @Test
    void aWarmupSquareThatOverlapsTheMeasuredOneFails() {
        // Measured: x from 192 to 208. Warm-up: x from 206 to 212, so x = 206..208 would already
        // be in memory when the measurement asks for them.
        var p = valid();
        p.put("warmupCenterX", 209.0);

        assertTrue(failure(p).contains("overlap"), failure(p));
    }

    @Test
    void squaresThatOnlyTouchDoNotOverlap() {
        // Warm-up: x from 209 to 215, right next to the measured square's last column (208).
        var p = valid();
        p.put("warmupCenterX", 212.0);

        assertEquals(212, ChunkSquares.from("chunks-generation", p).warmupCenterX());
    }
}
