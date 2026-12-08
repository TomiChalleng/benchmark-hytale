package io.github.tomichalleng.benchmark.agent.players;

import java.util.List;
import java.util.Map;
import java.util.TreeSet;

/**
 * The fake players of a scenario, read from its {@code parameters} (plan 2 design, 5.2). The
 * constructor validates the values, so an invalid spec cannot exist.
 *
 * @param count  how many players join, 1 to 254: each connects from its own address in 203.0.113.0/24
 * @param route  {@code standing}, or {@code line}: each player flies straight away from where it
 *               appeared, the players spread evenly around the circle
 * @param mode   {@code run}, {@code sprint} or {@code fly}: the game's own speed for it
 * @param height blocks above where the player appeared, kept while it moves
 */
public record PlayerSpec(int count, String route, String mode, double height) {

    /** The view radius hosting companies set for production (plan 2 design, 5.2), in chunks. */
    public static final int VIEW_RADIUS = 12;
    static final int MAX_PLAYERS = 254;
    static final List<String> ROUTES = List.of("standing", "line");
    static final List<String> MODES = List.of("run", "sprint", "fly");
    private static final List<String> NAMES = List.of("players", "route", "mode", "height");

    public PlayerSpec {
        if (count < 1 || count > MAX_PLAYERS) {
            throw new IllegalArgumentException("players must be from 1 to " + MAX_PLAYERS + " (is " + count + ")");
        }
        if (!ROUTES.contains(route)) {
            throw new IllegalArgumentException("unknown route '" + route + "' (known: " + String.join(", ", ROUTES) + ")");
        }
        if (!MODES.contains(mode)) {
            throw new IllegalArgumentException("unknown mode '" + mode + "' (known: " + String.join(", ", MODES) + ")");
        }
        if (!(height >= 0) || Double.isInfinite(height)) {
            throw new IllegalArgumentException("height must be a number of blocks, 0 or more (is " + height + ")");
        }
    }

    /**
     * @param parameters the scenario's {@code parameters}; every one is required
     * @throws IllegalArgumentException naming the parameter that is missing, unknown or invalid
     */
    public static PlayerSpec from(Map<String, Object> parameters) {
        for (String name : new TreeSet<>(parameters.keySet())) {
            if (!NAMES.contains(name)) {
                throw new IllegalArgumentException("unknown parameter '" + name + "' (fake players take "
                        + String.join(", ", NAMES) + ")");
            }
        }
        double players = number(parameters, "players");
        if (players != Math.rint(players)) {
            throw new IllegalArgumentException("players must be a whole number (is " + players + ")");
        }
        if (players < 1 || players > MAX_PLAYERS) {
            throw new IllegalArgumentException("players must be from 1 to " + MAX_PLAYERS + " (is " + players + ")");
        }
        return new PlayerSpec((int) players, text(parameters, "route"), text(parameters, "mode"),
                number(parameters, "height"));
    }

    /**
     * Where player {@code index} (from 0) goes, at the game's speed for this spec's mode.
     */
    public Path path(int index, MovementSpeeds speeds) {
        return switch (route) {
            case "standing" -> Route.standing();
            case "line" -> Route.line(2 * Math.PI * index / count, speeds.of(mode), height);
            default -> throw new IllegalStateException("route " + route);
        };
    }

    private static Object required(Map<String, Object> parameters, String name) {
        Object value = parameters.get(name);
        if (value == null) {
            throw new IllegalArgumentException("missing parameter '" + name + "'");
        }
        return value;
    }

    private static double number(Map<String, Object> parameters, String name) {
        if (!(required(parameters, name) instanceof Number number)) {
            throw new IllegalArgumentException("parameter '" + name + "' must be a number (is '"
                    + parameters.get(name) + "')");
        }
        return number.doubleValue();
    }

    private static String text(Map<String, Object> parameters, String name) {
        if (!(required(parameters, name) instanceof String text)) {
            throw new IllegalArgumentException("parameter '" + name + "' must be text (is " + parameters.get(name) + ")");
        }
        return text;
    }
}
