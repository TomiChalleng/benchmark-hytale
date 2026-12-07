package io.github.tomichalleng.benchmark.agent.chunks;

/**
 * A chunk's position, in chunks (not blocks): a chunk is 32 × 32 blocks (decision 0002, Q14).
 *
 * @param x the chunk's x
 * @param z the chunk's z
 */
public record ChunkCoord(int x, int z) {

    /** Written as {@code (x, z)}, the way error messages name a chunk. */
    @Override
    public String toString() {
        return "(" + x + ", " + z + ")";
    }
}
