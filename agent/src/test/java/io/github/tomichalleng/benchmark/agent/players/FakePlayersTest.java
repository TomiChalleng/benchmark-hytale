package io.github.tomichalleng.benchmark.agent.players;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.tomichalleng.benchmark.agent.FakeScheduler;
import java.net.InetSocketAddress;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.Test;

class FakePlayersTest {

    private static final long SECOND = 1_000_000_000L;
    private static final long START = 1_000 * SECOND;
    private static final MovementSpeeds SPEEDS = new MovementSpeeds(5.5, 7.0, 10.32);

    private final FakeScheduler scheduler = new FakeScheduler(START);

    /** A fake player: the test says when it reaches gameplay and whether it fails. */
    private final class Player implements FakePlayer {
        final String name;
        final InetSocketAddress address;
        final Path path;
        final int viewRadius;
        long gameplayAtNanos = Long.MAX_VALUE;
        String failure;
        long packets;
        boolean left;

        Player(String name, InetSocketAddress address, Path path, int viewRadius) {
            this.name = name;
            this.address = address;
            this.path = path;
            this.viewRadius = viewRadius;
        }

        @Override
        public boolean inGameplay() {
            return scheduler.nowNanos() >= gameplayAtNanos;
        }

        @Override
        public Optional<String> failure() {
            return Optional.ofNullable(failure);
        }

        @Override
        public long packetsReceived() {
            return packets;
        }

        @Override
        public CompletableFuture<Void> leave() {
            left = true;
            return CompletableFuture.completedFuture(null);
        }
    }

    private final List<Player> joined = new ArrayList<>();
    /** How long each player takes to reach gameplay, in join order; null for never. */
    private final List<Long> joinTimes = new ArrayList<>();
    /** The failure each player has from the start, in join order; none unless a test says so. */
    private final List<String> failuresAtJoin = new ArrayList<>();

    private final PlayerServer server = new PlayerServer() {
        @Override
        public MovementSpeeds speeds() {
            return SPEEDS;
        }

        @Override
        public PacketTally packets() {
            return new PacketTally(List.of());
        }

        @Override
        public FakePlayer join(String name, InetSocketAddress address, Path path, int viewRadius) {
            var player = new Player(name, address, path, viewRadius);
            int index = joined.size();
            Long time = joinTimes.get(index);
            if (time != null) {
                player.gameplayAtNanos = scheduler.nowNanos() + time;
            }
            if (index < failuresAtJoin.size()) {
                player.failure = failuresAtJoin.get(index);
            }
            joined.add(player);
            return player;
        }
    };

    /** What the join reported, and when. */
    private Long joinedAfterNanos;
    private String joinError;
    private long joinErrorAtNanos;

    private FakePlayers join(PlayerSpec spec) {
        var players = new FakePlayers(server, scheduler);
        players.join(spec, new FakePlayers.JoinListener() {
            @Override
            public void joined(long afterNanos) {
                joinedAfterNanos = afterNanos;
            }

            @Override
            public void failed(String error) {
                joinError = error;
                joinErrorAtNanos = scheduler.nowNanos();
            }
        });
        scheduler.runAll();
        return players;
    }

    private void joinTimes(Long... times) {
        joinTimes.addAll(Arrays.asList(times));
    }

    @Test
    void everyPlayerReachesGameplay() {
        joinTimes(1 * SECOND, 3 * SECOND, 2 * SECOND);

        join(new PlayerSpec(3, "standing", "fly", 40));

        assertNull(joinError);
        assertEquals(3 * SECOND, joinedAfterNanos);
        assertEquals(List.of("bench-player-1", "bench-player-2", "bench-player-3"),
                joined.stream().map(p -> p.name).toList());
        joined.forEach(p -> assertEquals(12, p.viewRadius, p.name));
    }

    @Test
    void eachPlayerHasItsOwnInternetAddress() {
        // TEST-NET-3 (RFC 5737): the server treats them as remote players and applies a remote send rate.
        joinTimes(SECOND, SECOND);

        join(new PlayerSpec(2, "standing", "fly", 40));

        assertEquals(List.of("203.0.113.1", "203.0.113.2"),
                joined.stream().map(p -> p.address.getAddress().getHostAddress()).toList());
    }

    @Test
    void aPlayerThatNeverJoinsFailsTheRun() {
        joinTimes(SECOND, null);

        join(new PlayerSpec(2, "standing", "fly", 40));

        assertNull(joinedAfterNanos);
        assertTrue(joinError.contains("bench-player-2") && joinError.contains("30 s"), joinError);
        assertEquals(START + 30 * SECOND, joinErrorAtNanos);
    }

    @Test
    void aClientsOwnReasonFailsTheJoinAtOnce() {
        // The client knows which step is missing; there is no point in waiting for the limit.
        joinTimes((Long) null);
        failuresAtJoin.add("the server closed the connection: invalid protocol");

        join(new PlayerSpec(1, "standing", "fly", 40));

        assertEquals("bench-player-1: the server closed the connection: invalid protocol", joinError);
        assertTrue(joinErrorAtNanos < START + SECOND, "failed after " + (joinErrorAtNanos - START) + " ns");
    }

    @Test
    void aFailureAfterTheJoinIsReported() {
        // During the window: the run must fail, not measure a server with fewer players.
        joinTimes(SECOND, SECOND);
        FakePlayers players = join(new PlayerSpec(2, "standing", "fly", 40));
        assertEquals(Optional.empty(), players.failure());

        joined.get(1).failure = "the server closed the connection: kicked";

        assertEquals(Optional.of("bench-player-2: the server closed the connection: kicked"), players.failure());
    }

    @Test
    void packetsAreAddedUpOverThePlayers() {
        joinTimes(SECOND, SECOND);
        FakePlayers players = join(new PlayerSpec(2, "standing", "fly", 40));

        joined.get(0).packets = 10;
        joined.get(1).packets = 32;

        assertEquals(42, players.packetsReceived());
    }

    @Test
    void linesSpreadAroundTheCircleAtTheModesSpeed() {
        // Four fliers go +x, +z, -x and -z, at the game's fly speed, 40 blocks above where they appeared.
        joinTimes(SECOND, SECOND, SECOND, SECOND);

        join(new PlayerSpec(4, "line", "fly", 40));

        Point start = new Point(100, 70, 100);
        assertNear(new Point(110.32, 110, 100), joined.get(0).path.at(start, 1));
        assertNear(new Point(100, 110, 110.32), joined.get(1).path.at(start, 1));
        assertNear(new Point(89.68, 110, 100), joined.get(2).path.at(start, 1));
        assertNear(new Point(100, 110, 89.68), joined.get(3).path.at(start, 1));
    }

    @Test
    void everyPlayerLeaves() {
        joinTimes(SECOND, SECOND);
        FakePlayers players = join(new PlayerSpec(2, "standing", "fly", 40));

        players.leave().join();

        joined.forEach(p -> assertTrue(p.left, p.name));
    }

    private static void assertNear(Point expected, Point actual) {
        String message = "expected " + expected + ", got " + actual;
        assertEquals(expected.x(), actual.x(), 1e-9, message);
        assertEquals(expected.y(), actual.y(), 1e-9, message);
        assertEquals(expected.z(), actual.z(), 1e-9, message);
    }
}
