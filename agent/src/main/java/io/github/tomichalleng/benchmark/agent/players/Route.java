package io.github.tomichalleng.benchmark.agent.players;

import java.util.List;

/**
 * The paths a fake player can follow, relative to where the server put it. The height stays
 * fixed above that point: the agent cannot know the terrain, so a player that is not flying
 * high enough may be corrected by the server.
 */
public final class Route {

    private Route() {
    }

    /** Stays where the server put it. */
    public static Path standing() {
        return (start, seconds) -> start;
    }

    /**
     * A straight line from where the server put it.
     *
     * @param angleRadians direction in the x-z plane: 0 is +x, pi/2 is +z
     * @param speed        blocks per second
     * @param height       blocks above the start
     */
    public static Path line(double angleRadians, double speed, double height) {
        double dx = Math.cos(angleRadians);
        double dz = Math.sin(angleRadians);
        return (start, seconds) -> new Point(start.x() + dx * speed * seconds, start.y() + height,
                start.z() + dz * speed * seconds);
    }

    /**
     * A closed loop through {@code offsets} (relative to the start), back to the first, again and again.
     *
     * @throws IllegalArgumentException if the loop has no length
     */
    public static Path waypoints(List<Point> offsets, double speed, double height) {
        List<Point> points = List.copyOf(offsets);
        double[] lengths = new double[points.size()];
        double lap = 0;
        for (int i = 0; i < points.size(); i++) {
            lengths[i] = distance(points.get(i), points.get((i + 1) % points.size()));
            lap += lengths[i];
        }
        if (points.size() < 2 || lap == 0) {
            throw new IllegalArgumentException("waypoints need at least two different points");
        }
        double lapLength = lap;
        return (start, seconds) -> {
            double along = (speed * seconds) % lapLength;
            int i = 0;
            while (along > lengths[i]) {
                along -= lengths[i];
                i = (i + 1) % points.size();
            }
            Point from = points.get(i);
            Point to = points.get((i + 1) % points.size());
            double f = lengths[i] == 0 ? 0 : along / lengths[i];
            return new Point(start.x() + from.x() + (to.x() - from.x()) * f,
                    start.y() + height + from.y() + (to.y() - from.y()) * f,
                    start.z() + from.z() + (to.z() - from.z()) * f);
        };
    }

    private static double distance(Point a, Point b) {
        double dx = b.x() - a.x();
        double dy = b.y() - a.y();
        double dz = b.z() - a.z();
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }
}
