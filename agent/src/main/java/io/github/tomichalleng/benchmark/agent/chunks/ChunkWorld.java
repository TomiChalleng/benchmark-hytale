package io.github.tomichalleng.benchmark.agent.chunks;

/** The world whose chunks the scenario generates: the server in production, a fake in the tests. */
public interface ChunkWorld extends ChunkRequester {

    /**
     * How many chunks the world has generated (not loaded from disk) since the server started.
     * A chunk that already existed is loaded instead of generated, so it does not count.
     */
    long generatedChunks();
}
