package io.github.tomichalleng.benchmark.agent.players;

import java.net.InetSocketAddress;

/** What the fake players need from the server: the Hytale adapter in production, a fake in the tests. */
public interface PlayerServer {

    /** The game's own movement speeds, from its default movement configuration. */
    MovementSpeeds speeds();

    /** Every packet sent to the fake players so far, as the server's encoder framed it, by type. */
    PacketTally packets();

    /**
     * Starts the join of one fake player and returns at once; its client plays the protocol from
     * then on, and the player reaches gameplay later, or fails.
     *
     * @param address    where the server believes the player connects from
     * @param path       where the player goes once in gameplay
     * @param viewRadius the view radius the client asks for, in chunks
     */
    FakePlayer join(String name, InetSocketAddress address, Path path, int viewRadius);
}
