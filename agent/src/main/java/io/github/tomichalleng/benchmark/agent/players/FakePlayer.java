package io.github.tomichalleng.benchmark.agent.players;

import java.util.Optional;
import java.util.concurrent.CompletableFuture;

/** One fake player on the server. Its methods may be called from any thread. */
public interface FakePlayer {

    /** Whether it is in the world, placed, and moving. */
    boolean inGameplay();

    /** Why it failed, if it did: a join step that did not happen in time, or the server closing it. */
    Optional<String> failure();

    /** Packets the server has sent it so far. */
    long packetsReceived();

    /** Removes it from the server; completes once it is gone. */
    CompletableFuture<Void> leave();
}
