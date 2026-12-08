package io.github.tomichalleng.benchmark.agent.players;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.tomichalleng.benchmark.agent.players.ClientAction.PongType;
import io.github.tomichalleng.benchmark.agent.players.ClientAction.SendMove;
import io.github.tomichalleng.benchmark.agent.players.ClientAction.SendPong;
import io.github.tomichalleng.benchmark.agent.players.ClientAction.SendReadyForChunks;
import io.github.tomichalleng.benchmark.agent.players.ClientAction.SendReadyForGameplay;
import io.github.tomichalleng.benchmark.agent.players.ClientAction.SendTeleportAck;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class ClientProtocolTest {

    private static final long SECOND = 1_000_000_000L;
    private static final long START = 50 * SECOND;

    /** Flies along x at 10 blocks per second from wherever the server put the player. */
    private static final Path ALONG_X = (start, seconds) -> new Point(start.x() + 10 * seconds, start.y(), start.z());

    private final ClientProtocol protocol = new ClientProtocol(ALONG_X, START);

    /** Joins and reaches gameplay at (100, 80, 200), with the time at START. */
    private void reachGameplay() {
        protocol.on(new ClientEvent.JoinWorld());
        protocol.on(new ClientEvent.JoinCompleted());
        protocol.on(new ClientEvent.Teleport((byte) 1, 100, 80, 200));
    }

    @Test
    void joinWorldIsAnsweredWithReadyForChunks() {
        assertEquals(List.of(new SendReadyForChunks()), protocol.on(new ClientEvent.JoinWorld()));
    }

    @Test
    void gameplayIsSentAfterTheJoinCompletes() {
        protocol.on(new ClientEvent.JoinWorld());
        assertEquals(List.of(), protocol.on(new ClientEvent.Tick(START + SECOND)));
        assertEquals(List.of(new SendReadyForGameplay()), protocol.on(new ClientEvent.JoinCompleted()));
    }

    @Test
    void eachTeleportIsAcknowledgedAtItsPosition() {
        protocol.on(new ClientEvent.JoinWorld());
        assertEquals(List.of(new SendTeleportAck((byte) 4, 1.5, 70, -3)),
                protocol.on(new ClientEvent.Teleport((byte) 4, 1.5, 70, -3)));
        assertEquals(List.of(new SendTeleportAck((byte) 5, 9, 71, -3)),
                protocol.on(new ClientEvent.Teleport((byte) 5, 9, 71, -3)));
    }

    @Test
    void noMoveBeforeTheTeleportIsAcknowledged() {
        protocol.on(new ClientEvent.JoinWorld());
        protocol.on(new ClientEvent.JoinCompleted());
        assertEquals(List.of(), protocol.on(new ClientEvent.Tick(START + SECOND)));
    }

    @Test
    void movesFollowThePathFromTheFirstMove() {
        reachGameplay();
        assertEquals(List.of(new SendMove(100, 80, 200)), protocol.on(new ClientEvent.Tick(START + SECOND)));
        assertEquals(List.of(new SendMove(105, 80, 200)), protocol.on(new ClientEvent.Tick(START + 3 * SECOND / 2)));
    }

    @Test
    void pingIsAnswered() {
        reachGameplay();
        // A real client answers as it reads the packet (raw), as it handles it (direct) and on its next tick.
        assertEquals(List.of(new SendPong(77, 12, 34, PongType.RAW), new SendPong(77, 12, 34, PongType.DIRECT)),
                protocol.on(new ClientEvent.Ping(77, 12, 34)));
        List<ClientAction> tick = protocol.on(new ClientEvent.Tick(START + SECOND));
        assertEquals(new SendPong(77, 12, 34, PongType.TICK), tick.get(0));
        assertTrue(tick.get(1) instanceof SendMove);
    }

    @Test
    void aJoinWithoutJoinWorldFailsNamingTheStep() {
        protocol.on(new ClientEvent.Tick(START + 29 * SECOND));
        assertEquals(Optional.empty(), protocol.failure());
        protocol.on(new ClientEvent.Tick(START + 31 * SECOND));
        assertTrue(protocol.failure().orElseThrow().contains("JoinWorld"), protocol.failure().toString());
    }

    @Test
    void aJoinThatNeverCompletesFailsNamingTheStep() {
        protocol.on(new ClientEvent.JoinWorld());
        protocol.on(new ClientEvent.Tick(START + 31 * SECOND));
        assertTrue(protocol.failure().orElseThrow().contains("join"), protocol.failure().toString());
    }

    @Test
    void aPlayerInGameplayDoesNotFail() {
        reachGameplay();
        protocol.on(new ClientEvent.Tick(START + 300 * SECOND));
        assertEquals(Optional.empty(), protocol.failure());
        assertTrue(protocol.inGameplay());
    }
}
