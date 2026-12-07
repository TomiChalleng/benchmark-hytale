package io.github.tomichalleng.benchmark.agent;

import com.hypixel.hytale.math.util.ChunkUtil;
import com.hypixel.hytale.server.core.universe.Universe;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.storage.ChunkStore;
import io.github.tomichalleng.benchmark.agent.chunks.ChunkCoord;
import io.github.tomichalleng.benchmark.agent.chunks.ChunkWorld;
import java.util.concurrent.CompletableFuture;

/**
 * The default world's chunks (decision 0002, Q2 and Q16). A request loads the chunk if it is
 * on disk and generates it otherwise, the same path a player's request takes. It may be called
 * from any thread; its future completes on the world thread, with {@code null} if the server
 * is shutting down.
 */
public final class HytaleChunkWorld implements ChunkWorld {

    @Override
    public CompletableFuture<?> request(ChunkCoord chunk) {
        return store().getChunkReferenceAsync(ChunkUtil.indexChunk(chunk.x(), chunk.z()));
    }

    @Override
    public long generatedChunks() {
        return store().getTotalGeneratedChunksCount();
    }

    private static ChunkStore store() {
        World world = Universe.get().getWorld(World.DEFAULT);
        if (world == null) {
            throw new IllegalStateException("world '" + World.DEFAULT + "' not found");
        }
        return world.getChunkStore();
    }
}
