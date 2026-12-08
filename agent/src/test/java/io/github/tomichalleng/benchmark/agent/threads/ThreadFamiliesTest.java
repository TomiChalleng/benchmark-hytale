package io.github.tomichalleng.benchmark.agent.threads;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Optional;
import org.junit.jupiter.api.Test;

/** Thread names as the stable server (0.7.7) gives them. */
class ThreadFamiliesTest {

    @Test
    void theWorldThreadIsLeftOut() {
        // With players it spin-waits between ticks; its work is measured by the ticks.
        assertEquals(Optional.empty(), ThreadFamilies.familyOf("WorldThread - default"));
    }

    @Test
    void generatorThreadsAreGeneration() {
        assertEquals(Optional.of("generation"), ThreadFamilies.familyOf("ChunkGenerator-1-Worker-3"));
    }

    @Test
    void networkWorkersAreNetwork() {
        assertEquals(Optional.of("network"), ThreadFamilies.familyOf("ServerWorkerGroup - 2"));
    }

    @Test
    void fakePlayerEncodersAreNetwork() {
        // They do the server's encoding for the fake connections (plan 2 design, 5.4 and 5.8).
        assertEquals(Optional.of("network"), ThreadFamilies.familyOf("benchmark-fake-player-bench-player-1-encoder"));
    }

    @Test
    void fakeClientsAreTheirOwnFamily() {
        // The client's side of the protocol is not the server's work.
        assertEquals(Optional.of("fake_clients"), ThreadFamilies.familyOf("benchmark-fake-player-bench-player-1"));
    }

    @Test
    void commonPoolWorkersAreTheCommonPool() {
        assertEquals(Optional.of("common_pool"), ThreadFamilies.familyOf("ForkJoinPool.commonPool-worker-5"));
    }

    @Test
    void garbageCollectorThreadsAreGc() {
        assertEquals(Optional.of("gc"), ThreadFamilies.familyOf("GC Thread#0"));
        assertEquals(Optional.of("gc"), ThreadFamilies.familyOf("G1 Conc#1"));
    }

    @Test
    void anyOtherThreadIsOther() {
        assertEquals(Optional.of("other"), ThreadFamilies.familyOf("main"));
        assertEquals(Optional.of("other"), ThreadFamilies.familyOf("ChunkGeneratorExtra"));
    }
}
