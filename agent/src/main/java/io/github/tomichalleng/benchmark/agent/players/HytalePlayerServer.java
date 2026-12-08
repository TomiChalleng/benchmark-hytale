package io.github.tomichalleng.benchmark.agent.players;

import com.hypixel.hytale.protocol.ProtocolSettings;
import com.hypixel.hytale.server.core.auth.PlayerAuthentication;
import com.hypixel.hytale.server.core.io.ProtocolVersion;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.Universe;
import io.github.tomichalleng.benchmark.agent.TickSourceErrors;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Fake players on the real server (decision 0009): each joins with {@code Universe.addPlayer}
 * through a {@link HytaleFakeConnection}, as the spike did, and leaves with
 * {@code Universe.removePlayer}, which finishes on the world thread: the player is gone once
 * {@code Universe.getPlayer(uuid)} no longer finds it.
 */
public final class HytalePlayerServer implements PlayerServer {

    /** The language a client sends; it only changes the server's messages to the player. */
    private static final String LANGUAGE = "en-US";
    private static final long LEAVE_POLL_MILLIS = 100;
    private static final long LEAVE_LIMIT_NANOS = 30_000_000_000L;

    /** Every packet sent to the players, by type; made at the first join, once the protocol is loaded. */
    private PacketTally packets;

    /** Every known type is included, so every run reports the same metrics. */
    @Override
    public synchronized PacketTally packets() {
        if (packets == null) {
            packets = new PacketTally(HytalePacketEncoder.knownTypes());
        }
        return packets;
    }

    @Override
    public MovementSpeeds speeds() {
        return HytaleMovementSpeeds.read();
    }

    @Override
    public FakePlayer join(String name, InetSocketAddress address, Path path, int viewRadius) {
        var connection = new HytaleFakeConnection(name, address, path, packets());
        UUID uuid = UUID.nameUUIDFromBytes(name.getBytes(StandardCharsets.UTF_8));
        var player = new Player(connection, uuid);
        try {
            Universe.get().addPlayer(connection, LANGUAGE, new ProtocolVersion(ProtocolSettings.PROTOCOL_CRC),
                    new PlayerAuthentication(uuid, name), viewRadius).whenComplete((ref, error) -> {
                        if (error != null) {
                            player.joinFailed("the server did not add the player: " + TickSourceErrors.describe(error));
                        } else if (ref == null) {
                            player.joinFailed("the server did not add the player (no player reference)");
                        } else {
                            player.ref = ref;
                            connection.joinCompleted();
                        }
                    });
        } catch (RuntimeException | LinkageError e) {
            connection.close();
            throw new IllegalStateException(TickSourceErrors.describe(e), e);
        }
        return player;
    }

    private static final class Player implements FakePlayer {

        private final HytaleFakeConnection connection;
        private final UUID uuid;
        volatile PlayerRef ref;
        private volatile String joinFailure;

        Player(HytaleFakeConnection connection, UUID uuid) {
            this.connection = connection;
            this.uuid = uuid;
        }

        void joinFailed(String reason) {
            joinFailure = reason;
        }

        @Override
        public boolean inGameplay() {
            return connection.inGameplay();
        }

        @Override
        public Optional<String> failure() {
            return joinFailure != null ? Optional.of(joinFailure) : connection.failure();
        }

        @Override
        public long packetsReceived() {
            return connection.packetsReceived();
        }

        @Override
        public CompletableFuture<Void> leave() {
            PlayerRef added = ref;
            if (added == null) {
                connection.close();
                return CompletableFuture.completedFuture(null);
            }
            var gone = new CompletableFuture<Void>();
            try {
                Universe.get().removePlayer(added);
            } catch (RuntimeException | LinkageError e) {
                connection.close();
                return CompletableFuture.failedFuture(e);
            }
            pollUntilGone(gone, System.nanoTime() + LEAVE_LIMIT_NANOS);
            return gone.whenComplete((ignored, error) -> connection.close());
        }

        private void pollUntilGone(CompletableFuture<Void> gone, long deadlineNanos) {
            CompletableFuture.runAsync(() -> {
                try {
                    if (Universe.get().getPlayer(uuid) == null) {
                        gone.complete(null);
                    } else if (System.nanoTime() > deadlineNanos) {
                        gone.completeExceptionally(new TimeoutException("the server still has the player after 30 s"));
                    } else {
                        pollUntilGone(gone, deadlineNanos);
                    }
                } catch (RuntimeException | LinkageError e) {
                    gone.completeExceptionally(e);
                }
            }, CompletableFuture.delayedExecutor(LEAVE_POLL_MILLIS, TimeUnit.MILLISECONDS));
        }
    }
}
