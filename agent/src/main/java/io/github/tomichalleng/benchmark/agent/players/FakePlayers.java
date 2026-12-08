package io.github.tomichalleng.benchmark.agent.players;

import io.github.tomichalleng.benchmark.agent.Scheduler;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.UnknownHostException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

/**
 * A scenario's fake players (decision 0009): they join together, and the run fails if any of
 * them does not reach gameplay within 30 s or fails later.
 */
public final class FakePlayers {

    /** How often the join is checked. */
    static final Duration POLL = Duration.ofMillis(100);
    /** How long the join may take, as the client's own limit ({@link ClientProtocol}). */
    static final long JOIN_LIMIT_NANOS = 30_000_000_000L;

    /** Told once how the join ended. */
    public interface JoinListener {

        /** Every player is in gameplay, {@code afterNanos} after the join started. */
        void joined(long afterNanos);

        void failed(String error);
    }

    private record Named(String name, FakePlayer player) {
    }

    private final PlayerServer server;
    private final Scheduler scheduler;
    private final List<Named> players = new ArrayList<>();

    public FakePlayers(PlayerServer server, Scheduler scheduler) {
        this.server = server;
        this.scheduler = scheduler;
    }

    /**
     * Joins the players of {@code spec}, named {@code bench-player-1} onwards, each from its own
     * address in TEST-NET-3 (RFC 5737): neither local nor on the LAN, so the server applies a
     * remote player's chunk send rate.
     */
    public void join(PlayerSpec spec, JoinListener listener) {
        if (!players.isEmpty()) {
            throw new IllegalStateException("the players have already joined");
        }
        long start = scheduler.nowNanos();
        try {
            MovementSpeeds speeds = server.speeds();
            for (int i = 0; i < spec.count(); i++) {
                String name = "bench-player-" + (i + 1);
                players.add(new Named(name, server.join(name, address(i + 1), spec.path(i, speeds),
                        PlayerSpec.VIEW_RADIUS)));
            }
        } catch (RuntimeException | LinkageError e) {
            listener.failed("could not join the fake players: " + e);
            return;
        }
        check(start, listener);
    }

    private void check(long start, JoinListener listener) {
        Optional<String> failure = failure();
        if (failure.isPresent()) {
            listener.failed(failure.get());
            return;
        }
        long elapsed = scheduler.nowNanos() - start;
        Optional<Named> waiting = players.stream().filter(p -> !p.player().inGameplay()).findFirst();
        if (waiting.isEmpty()) {
            listener.joined(elapsed);
        } else if (elapsed >= JOIN_LIMIT_NANOS) {
            listener.failed(waiting.get().name() + " did not reach gameplay within 30 s");
        } else {
            scheduler.after(POLL, () -> check(start, listener));
        }
    }

    /** The first player that failed, named, with its reason. */
    public Optional<String> failure() {
        for (Named named : players) {
            Optional<String> failure = named.player().failure();
            if (failure.isPresent()) {
                return Optional.of(named.name() + ": " + failure.get());
            }
        }
        return Optional.empty();
    }

    /** Packets the server has sent all the players so far. */
    public long packetsReceived() {
        return players.stream().mapToLong(p -> p.player().packetsReceived()).sum();
    }

    /** Removes every player from the server; completes once all are gone. */
    public CompletableFuture<Void> leave() {
        return CompletableFuture.allOf(players.stream().map(p -> p.player().leave()).toArray(CompletableFuture[]::new));
    }

    /** 203.0.113.{@code n}, with a port of its own. */
    private static InetSocketAddress address(int n) {
        try {
            return new InetSocketAddress(InetAddress.getByAddress(new byte[] {(byte) 203, 0, 113, (byte) n}), 40000 + n);
        } catch (UnknownHostException e) {
            throw new IllegalStateException(e); // only for an address of the wrong length
        }
    }
}
