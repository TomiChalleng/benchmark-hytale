package io.github.tomichalleng.benchmark.agent.players;

import io.github.tomichalleng.benchmark.agent.players.ClientAction.PongType;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * A fake client's side of the protocol, as the spike found it (decision 0009): {@code JoinWorld}
 * is answered with ready-for-chunks; once the server has added the player, ready-for-gameplay;
 * every teleport is acknowledged at its position; every ping gets its three pongs; and on each
 * tick, once in gameplay and placed, the player moves along its path. Pure: the connection turns
 * packets into events and actions into packets.
 */
public final class ClientProtocol {

    /** How long the join may take, from the connection to gameplay. */
    static final long JOIN_LIMIT_NANOS = 30_000_000_000L;

    private final Path path;
    private final long startNanos;
    private boolean joinWorldSeen;
    private boolean joinCompleted;
    private Point placedAt;
    private long firstMoveNanos = -1;
    private final List<ClientAction> pendingTickPongs = new ArrayList<>();
    private String failure;

    /**
     * @param path       where the player goes once in gameplay
     * @param startNanos when the connection was made ({@code System.nanoTime})
     */
    public ClientProtocol(Path path, long startNanos) {
        this.path = path;
        this.startNanos = startNanos;
    }

    /** @return what to send, in order */
    public List<ClientAction> on(ClientEvent event) {
        return switch (event) {
            case ClientEvent.JoinWorld e -> {
                joinWorldSeen = true;
                yield List.of(new ClientAction.SendReadyForChunks());
            }
            case ClientEvent.JoinCompleted e -> {
                joinCompleted = true;
                yield List.of(new ClientAction.SendReadyForGameplay());
            }
            case ClientEvent.Teleport t -> {
                if (placedAt == null) {
                    placedAt = new Point(t.x(), t.y(), t.z());
                }
                yield List.of(new ClientAction.SendTeleportAck(t.id(), t.x(), t.y(), t.z()));
            }
            case ClientEvent.Ping p -> {
                pendingTickPongs.add(new ClientAction.SendPong(p.id(), p.seconds(), p.nanos(), PongType.TICK));
                yield List.of(new ClientAction.SendPong(p.id(), p.seconds(), p.nanos(), PongType.RAW),
                        new ClientAction.SendPong(p.id(), p.seconds(), p.nanos(), PongType.DIRECT));
            }
            case ClientEvent.Tick t -> tick(t.nanos());
        };
    }

    private List<ClientAction> tick(long nanos) {
        List<ClientAction> actions = new ArrayList<>(pendingTickPongs);
        pendingTickPongs.clear();
        if (inGameplay()) {
            if (firstMoveNanos < 0) {
                firstMoveNanos = nanos;
            }
            Point p = path.at(placedAt, (nanos - firstMoveNanos) / 1e9);
            actions.add(new ClientAction.SendMove(p.x(), p.y(), p.z()));
        } else if (failure == null && nanos - startNanos > JOIN_LIMIT_NANOS) {
            failure = "the player did not reach gameplay within 30 s: " + missingStep();
        }
        return actions;
    }

    private String missingStep() {
        if (!joinWorldSeen) {
            return "the server never sent JoinWorld";
        }
        if (!joinCompleted) {
            return "the server never completed the join";
        }
        return "the server never placed the player (no teleport)";
    }

    /** Whether the player is in the world, placed, and moving. */
    public boolean inGameplay() {
        return joinCompleted && placedAt != null;
    }

    /** The step that did not happen in time, if any. */
    public Optional<String> failure() {
        return Optional.ofNullable(failure);
    }
}
