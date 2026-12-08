package io.github.tomichalleng.benchmark.agent.players;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class PlayerSpecTest {

    private static Map<String, Object> valid() {
        Map<String, Object> p = new HashMap<>();
        p.put("players", 2.0);
        p.put("route", "line");
        p.put("mode", "fly");
        p.put("height", 40.0);
        return p;
    }

    private static String failure(Map<String, Object> p) {
        return assertThrows(IllegalArgumentException.class, () -> PlayerSpec.from(p)).getMessage();
    }

    @Test
    void readsTheParameters() {
        assertEquals(new PlayerSpec(2, "line", "fly", 40), PlayerSpec.from(valid()));
    }

    @ParameterizedTest
    @ValueSource(strings = {"players", "route", "mode", "height"})
    void aMissingParameterFailsNamingIt(String name) {
        var p = valid();
        p.remove(name);

        assertTrue(failure(p).contains(name), failure(p));
    }

    @Test
    void anUnknownParameterFailsNamingIt() {
        var p = valid();
        p.put("heigth", 40.0);

        assertTrue(failure(p).contains("heigth"), failure(p));
    }

    @Test
    void anUnknownRouteFailsListingTheKnownOnes() {
        var p = valid();
        p.put("route", "spiral");

        String message = failure(p);
        assertTrue(message.contains("spiral") && message.contains("standing") && message.contains("line"), message);
    }

    @Test
    void anUnknownModeFailsNamingIt() {
        var p = valid();
        p.put("mode", "swim");

        assertTrue(failure(p).contains("swim"), failure(p));
    }

    @ParameterizedTest
    @ValueSource(doubles = {0, 255, 1.5})
    void playersMustBeAWholeNumberFrom1To254(double players) {
        // Each player connects from its own address in 203.0.113.0/24, so there are 254 at most.
        var p = valid();
        p.put("players", players);

        assertTrue(failure(p).contains("players"), failure(p));
    }

    @Test
    void textWhereANumberIsExpectedFailsNamingIt() {
        var p = valid();
        p.put("height", "high");

        String message = failure(p);
        assertTrue(message.contains("height") && message.contains("high"), message);
    }
}
