package io.github.tomichalleng.benchmark.agent.players;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;
import org.junit.jupiter.api.Test;

class RouteTest {

    private static final Point SPAWN = new Point(100, 70, -50);

    private static void assertPoint(Point expected, Point actual) {
        assertEquals(expected.x(), actual.x(), 1e-9, "x");
        assertEquals(expected.y(), actual.y(), 1e-9, "y");
        assertEquals(expected.z(), actual.z(), 1e-9, "z");
    }

    @Test
    void standingNeverMoves() {
        assertPoint(SPAWN, Route.standing().at(SPAWN, 0));
        assertPoint(SPAWN, Route.standing().at(SPAWN, 120));
    }

    @Test
    void aLineMovesAtTheSpeed() {
        Path east = Route.line(0, 10, 0);
        assertPoint(new Point(150, 70, -50), east.at(SPAWN, 5));
        Path south = Route.line(Math.PI / 2, 4, 0);
        assertPoint(new Point(100, 70, -42), south.at(SPAWN, 2));
    }

    @Test
    void aLineKeepsItsHeightAboveTheSpawn() {
        assertPoint(new Point(110, 100, -50), Route.line(0, 10, 30).at(SPAWN, 1));
    }

    @Test
    void waypointsLoop() {
        // A 10 x 10 square from the spawn, walked at 5 blocks per second: 8 s per lap.
        Path square = Route.waypoints(List.of(new Point(0, 0, 0), new Point(10, 0, 0), new Point(10, 0, 10),
                new Point(0, 0, 10)), 5, 0);
        assertPoint(new Point(110, 70, -50), square.at(SPAWN, 2));
        assertPoint(new Point(110, 70, -45), square.at(SPAWN, 3));
        assertPoint(new Point(100, 70, -45), square.at(SPAWN, 7));
        assertPoint(new Point(110, 70, -50), square.at(SPAWN, 10)); // second lap
    }

    @Test
    void waypointsNeedTwoDifferentPoints() {
        assertThrows(IllegalArgumentException.class, () -> Route.waypoints(List.of(new Point(0, 0, 0)), 5, 0));
        assertThrows(IllegalArgumentException.class,
                () -> Route.waypoints(List.of(new Point(1, 0, 1), new Point(1, 0, 1)), 5, 0));
    }
}
