package io.github.tomichalleng.benchmark.agent.players;

/** What happens to a fake client: what the server sends it, and its own clock. */
public sealed interface ClientEvent {

    /** The server says which world the player joins; chunks follow once the client is ready. */
    record JoinWorld() implements ClientEvent {
    }

    /** The server has added the player to the world (the join's future completed). */
    record JoinCompleted() implements ClientEvent {
    }

    /** The server puts the player somewhere; the client must acknowledge it there. */
    record Teleport(byte id, double x, double y, double z) implements ClientEvent {
    }

    /** The server measures the connection; {@code seconds} and {@code nanos} are its time stamp. */
    record Ping(int id, long seconds, int nanos) implements ClientEvent {
    }

    /** The client's own tick, every 33 ms, at {@code nanos} ({@code System.nanoTime}). */
    record Tick(long nanos) implements ClientEvent {
    }
}
