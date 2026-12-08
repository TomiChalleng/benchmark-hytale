package io.github.tomichalleng.benchmark.agent.chunks;

import java.util.concurrent.CompletableFuture;

/** The world whose chunks a scenario generates or loads: the server in production, a fake in the tests. */
public interface ChunkWorld {

    /**
     * Starts loading a chunk from disk or, if it is not there and {@code generate} allows it,
     * generating it. A chunk already in memory comes back at once, with nothing loaded or generated.
     *
     * @return completes with the chunk when it is ready, with {@code null} if the server gave nothing
     *         back (it is shutting down, or the chunk is not on disk and may not be generated), or
     *         with an exception if it failed. It may complete on any thread.
     */
    CompletableFuture<?> request(ChunkCoord chunk, boolean generate);

    /**
     * How many chunks the world has generated (not loaded from disk) since the server started.
     * A chunk that already existed is loaded instead of generated, so it does not count.
     */
    long generatedChunks();

    /**
     * How many chunks the world has read from disk since the server started. A chunk that was
     * already in memory, or that was generated, does not count.
     */
    long loadedChunks();
}
