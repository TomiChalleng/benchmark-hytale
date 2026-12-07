package io.github.tomichalleng.benchmark.agent.chunks;

import java.util.concurrent.CompletableFuture;

/** Asks for one chunk: the server in production, a fake in the tests. */
@FunctionalInterface
public interface ChunkRequester {

    /**
     * Starts generating (or loading) a chunk.
     *
     * @return completes with the chunk when it is ready, with {@code null} if the server
     *         gave nothing back, or with an exception if it failed. It may complete on any thread.
     */
    CompletableFuture<?> request(ChunkCoord chunk);
}
