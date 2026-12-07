package io.github.tomichalleng.benchmark.agent.chunks;

import java.util.ArrayList;
import java.util.List;

/** The chunks a scenario generates. */
public final class ChunkSet {

    private ChunkSet() {
    }

    /**
     * The square of chunks around a center, in a square spiral: the center first, then one
     * ring after another, each chunk next to the one before it (like a player exploring).
     *
     * @param cx     the center's x, in chunks
     * @param cz     the center's z, in chunks
     * @param radius how many rings around the center; 0 is the center only
     * @return {@code (2·radius + 1)²} chunks, always in the same order
     */
    public static List<ChunkCoord> spiral(int cx, int cz, int radius) {
        if (radius < 0) {
            throw new IllegalArgumentException("radius cannot be negative (is " + radius + ")");
        }
        int side = Math.addExact(Math.multiplyExact(2, radius), 1);
        int count = Math.multiplyExact(side, side);
        List<ChunkCoord> chunks = new ArrayList<>(count);
        // Walk +x, +z, -x, -z, with legs of 1, 1, 2, 2, 3, 3, ... chunks. Each pair of legs
        // finishes one more ring, so stopping at `count` chunks leaves exactly the square.
        int[][] directions = {{1, 0}, {0, 1}, {-1, 0}, {0, -1}};
        int x = cx;
        int z = cz;
        chunks.add(new ChunkCoord(x, z));
        for (int leg = 0; chunks.size() < count; leg++) {
            int[] direction = directions[leg % 4];
            int length = leg / 2 + 1;
            for (int step = 0; step < length && chunks.size() < count; step++) {
                x += direction[0];
                z += direction[1];
                chunks.add(new ChunkCoord(x, z));
            }
        }
        return List.copyOf(chunks);
    }
}
