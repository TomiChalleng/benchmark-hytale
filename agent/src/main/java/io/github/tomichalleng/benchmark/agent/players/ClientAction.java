package io.github.tomichalleng.benchmark.agent.players;

/** What a fake client sends the server. */
public sealed interface ClientAction {

    /** {@code ClientReady(readyForChunks = true)}. */
    record SendReadyForChunks() implements ClientAction {
    }

    /** {@code ClientReady(readyForGameplay = true)}. */
    record SendReadyForGameplay() implements ClientAction {
    }

    /** {@code ClientMovement} with the teleport's id and position. */
    record SendTeleportAck(byte id, double x, double y, double z) implements ClientAction {
    }

    /** {@code Pong} for the ping {@code id}, echoing its time stamp. */
    record SendPong(int id, long seconds, int nanos, PongType type) implements ClientAction {
    }

    /** {@code ClientMovement} with an absolute position. */
    record SendMove(double x, double y, double z) implements ClientAction {
    }

    /** The three moments a client answers a ping, as the protocol's {@code PongType}. */
    enum PongType {
        RAW, DIRECT, TICK
    }
}
