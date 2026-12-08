package io.github.tomichalleng.benchmark.agent;

import com.hypixel.hytale.math.util.ChunkUtil;
import com.hypixel.hytale.server.core.universe.Universe;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.storage.ChunkStore;
import com.hypixel.hytale.server.core.universe.world.storage.GetChunkFlags;
import io.github.tomichalleng.benchmark.agent.chunks.ChunkCoord;
import io.github.tomichalleng.benchmark.agent.chunks.ChunkWorld;
import java.util.concurrent.CompletableFuture;

/**
 * The default world's chunks (decision 0002, Q2 and Q16). A request loads the chunk if it is
 * on disk and, unless {@code generate} is false ({@code GetChunkFlags.NO_GENERATE}), generates it
 * otherwise: the same path a player's request takes. A chunk already in memory comes back at once.
 * It may be called from any thread; its future completes on the world thread, with {@code null} if
 * the server is shutting down or the chunk is missing and may not be generated.
 */
public final class HytaleChunkWorld implements ChunkWorld {

    @Override
    public CompletableFuture<?> request(ChunkCoord chunk, boolean generate) {
        int flags = generate ? GetChunkFlags.NONE : GetChunkFlags.NO_GENERATE;
        return store().getChunkReferenceAsync(ChunkUtil.indexChunk(chunk.x(), chunk.z()), flags);
    }

    @Override
    public long generatedChunks() {
        return store().getTotalGeneratedChunksCount();
    }

    /** The server counts a chunk when its data has been read from disk, before it is added to the world. */
    @Override
    public long loadedChunks() {
        return store().getTotalLoadedChunksCount();
    }

    private static ChunkStore store() {
        World world = Universe.get().getWorld(World.DEFAULT);
        if (world == null) {
            throw new IllegalStateException("world '" + World.DEFAULT + "' not found");
        }
        return world.getChunkStore();
    }
}
