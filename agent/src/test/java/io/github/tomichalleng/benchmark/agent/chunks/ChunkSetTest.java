package io.github.tomichalleng.benchmark.agent.chunks;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** The chunks a scenario generates: a square around a center, visited in a spiral. */
class ChunkSetTest {

    /** Distance of a chunk to the center, counted in rings (0 = the center). */
    private static int ring(ChunkCoord c, int cx, int cz) {
        return Math.max(Math.abs(c.x() - cx), Math.abs(c.z() - cz));
    }

    @Test
    void spiralOfRadiusOne() {
        List<ChunkCoord> spiral = ChunkSet.spiral(200, -50, 1);

        assertEquals(9, spiral.size());
        assertEquals(new ChunkCoord(200, -50), spiral.get(0));
        Set<ChunkCoord> square = new HashSet<>();
        for (int x = 199; x <= 201; x++) {
            for (int z = -51; z <= -49; z++) {
                square.add(new ChunkCoord(x, z));
            }
        }
        assertEquals(square, new HashSet<>(spiral));
    }

    @Test
    void spiralOfRadiusEightCoversTheSquareOnce() {
        List<ChunkCoord> spiral = ChunkSet.spiral(200, 200, 8);

        assertEquals(289, spiral.size()); // (2·8 + 1)²
        assertEquals(289, new HashSet<>(spiral).size(), "no chunk twice");
        assertTrue(spiral.stream().allMatch(c -> ring(c, 200, 200) <= 8), "no chunk outside the square");
    }

    @Test
    void spiralIsDeterministic() {
        assertEquals(ChunkSet.spiral(200, 200, 8), ChunkSet.spiral(200, 200, 8));
    }

    @Test
    void spiralGoesOutRingByRing() {
        List<ChunkCoord> spiral = ChunkSet.spiral(10, 20, 5);

        for (int i = 1; i < spiral.size(); i++) {
            assertTrue(ring(spiral.get(i), 10, 20) >= ring(spiral.get(i - 1), 10, 20),
                    "chunk " + i + " " + spiral.get(i) + " is closer to the center than the one before it");
        }
    }

    @Test
    void consecutiveChunksAreNeighbours() {
        List<ChunkCoord> spiral = ChunkSet.spiral(10, 20, 5);

        for (int i = 1; i < spiral.size(); i++) {
            ChunkCoord a = spiral.get(i - 1);
            ChunkCoord b = spiral.get(i);
            assertEquals(1, Math.abs(a.x() - b.x()) + Math.abs(a.z() - b.z()), a + " and " + b + " are not neighbours");
        }
    }

    @Test
    void radiusZeroIsTheCenterOnly() {
        assertEquals(List.of(new ChunkCoord(7, 8)), ChunkSet.spiral(7, 8, 0));
    }

    @Test
    void negativeRadiusFails() {
        var e = assertThrows(IllegalArgumentException.class, () -> ChunkSet.spiral(0, 0, -1));
        assertTrue(e.getMessage().contains("-1"), e.getMessage());
    }
}
