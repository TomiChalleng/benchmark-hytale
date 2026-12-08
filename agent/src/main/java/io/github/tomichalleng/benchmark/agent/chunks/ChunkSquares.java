package io.github.tomichalleng.benchmark.agent.chunks;

import java.util.List;
import java.util.Map;
import java.util.TreeSet;

/**
 * The {@code parameters} of the chunk scenarios ({@code chunks-generation} and {@code chunks-loading}):
 * a warm-up square and a measured one. All positions are in chunks.
 * The constructor validates the values, so invalid parameters cannot exist.
 *
 * @param centerX       center of the measured square
 * @param centerZ       center of the measured square
 * @param radius        rings around the measured center: {@code (2·radius + 1)²} chunks
 * @param inFlight      how many chunks are requested at once
 * @param warmupCenterX center of the warm-up square, requested before the measurement
 * @param warmupCenterZ center of the warm-up square
 * @param warmupRadius  rings around the warm-up center
 */
public record ChunkSquares(int centerX, int centerZ, int radius, int inFlight, int warmupCenterX,
        int warmupCenterZ, int warmupRadius) {

    private static final List<String> NAMES =
            List.of("centerX", "centerZ", "radius", "inFlight", "warmupCenterX", "warmupCenterZ", "warmupRadius");

    public ChunkSquares {
        if (radius < 0) {
            throw new IllegalArgumentException("radius cannot be negative (is " + radius + ")");
        }
        if (inFlight < 1) {
            throw new IllegalArgumentException("inFlight must be at least 1 (is " + inFlight + ")");
        }
        if (warmupRadius < 0) {
            throw new IllegalArgumentException("warmupRadius cannot be negative (is " + warmupRadius + ")");
        }
        int reach = radius + warmupRadius;
        if (Math.abs(centerX - warmupCenterX) <= reach && Math.abs(centerZ - warmupCenterZ) <= reach) {
            throw new IllegalArgumentException("the warm-up square around (" + warmupCenterX + ", " + warmupCenterZ
                    + ") overlaps the measured square around (" + centerX + ", " + centerZ
                    + "): those chunks would already be in memory when the measurement asks for them");
        }
    }

    /**
     * @param workload   the scenario's workload, named in the message about an unknown parameter
     * @param parameters the scenario's {@code parameters}; every one is required, and each must be a whole number
     * @throws IllegalArgumentException naming the parameter that is missing, unknown or invalid
     */
    public static ChunkSquares from(String workload, Map<String, Object> parameters) {
        for (String name : new TreeSet<>(parameters.keySet())) {
            if (!NAMES.contains(name)) {
                throw new IllegalArgumentException("unknown parameter '" + name + "' (" + workload + " takes "
                        + String.join(", ", NAMES) + ")");
            }
        }
        return new ChunkSquares(whole(parameters, "centerX"), whole(parameters, "centerZ"),
                whole(parameters, "radius"), whole(parameters, "inFlight"), whole(parameters, "warmupCenterX"),
                whole(parameters, "warmupCenterZ"), whole(parameters, "warmupRadius"));
    }

    private static int whole(Map<String, Object> parameters, String name) {
        Object value = parameters.get(name);
        if (value == null) {
            throw new IllegalArgumentException("missing parameter '" + name + "'");
        }
        if (!(value instanceof Number number)) {
            throw new IllegalArgumentException("parameter '" + name + "' must be a whole number (is '" + value + "')");
        }
        double d = number.doubleValue();
        if (d != Math.rint(d) || d < Integer.MIN_VALUE || d > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("parameter '" + name + "' must be a whole number (is " + value + ")");
        }
        return (int) d;
    }

    /** The chunks whose generation or loading is measured, in spiral order. */
    public List<ChunkCoord> measuredChunks() {
        return ChunkSet.spiral(centerX, centerZ, radius);
    }

    /** The chunks requested before the measurement, to warm up the server. */
    public List<ChunkCoord> warmupChunks() {
        return ChunkSet.spiral(warmupCenterX, warmupCenterZ, warmupRadius);
    }
}
