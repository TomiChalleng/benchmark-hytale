package io.github.tomichalleng.benchmark.agent;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.tomichalleng.benchmark.agent.chunks.ChunkCoord;
import io.github.tomichalleng.benchmark.agent.chunks.ChunkWorld;
import io.github.tomichalleng.benchmark.agent.players.FakePlayer;
import io.github.tomichalleng.benchmark.agent.players.MovementSpeeds;
import io.github.tomichalleng.benchmark.agent.players.PacketTally;
import io.github.tomichalleng.benchmark.agent.players.Path;
import io.github.tomichalleng.benchmark.agent.players.PlayerServer;
import io.github.tomichalleng.benchmark.agent.probe.WindowProbe;
import io.github.tomichalleng.benchmark.agent.probe.WindowReading;
import io.github.tomichalleng.benchmark.format.Direction;
import io.github.tomichalleng.benchmark.format.JsonFormat;
import io.github.tomichalleng.benchmark.format.Metric;
import io.github.tomichalleng.benchmark.format.RunConfig;
import io.github.tomichalleng.benchmark.format.RunResult;
import io.github.tomichalleng.benchmark.format.Scenario;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The {@code players-smoke} workload: one fake player joins, moves, and leaves (plan 2, Task 11). */
class PlayersSmokeFlowTest {

    private static final long MILLISECOND = 1_000_000L;
    private static final long SECOND = 1_000_000_000L;
    private static final long BOOT = 1_000 * SECOND;
    private static final long SEED = 1234L;
    private static final int WARMUP_SECONDS = 1;
    private static final int MEASUREMENT_SECONDS = 3;

    @TempDir
    java.nio.file.Path temp;

    private java.nio.file.Path resultFile;
    private final FakeScheduler scheduler = new FakeScheduler(BOOT);
    /** What happened at the end of the run, in order. */
    private final List<String> events = new ArrayList<>();
    private final Map<String, Object> parameters = new HashMap<>(
            Map.of("players", 1.0, "route", "line", "mode", "fly", "height", 40.0));

    /** How long the player takes to reach gameplay; never if null. */
    private Long joinTime = 2 * SECOND;
    /** Packets per second the player receives once in gameplay. */
    private long packetsPerSecond = 100;
    /** When the player fails, after boot; never if null. */
    private Long failureAt;
    /** Whether the player's leave completes. */
    private boolean leaves = true;
    /** The packets the server sent, as its encoder counted them; the tests add to it at given times. */
    private final PacketTally packets = new PacketTally(List.of("SetChunk", "Ping"));

    @BeforeEach
    void setUp() {
        resultFile = temp.resolve("result.json");
    }

    private final PlayerServer server = new PlayerServer() {
        @Override
        public MovementSpeeds speeds() {
            return new MovementSpeeds(5.5, 7.0, 10.32);
        }

        @Override
        public PacketTally packets() {
            return packets;
        }

        @Override
        public FakePlayer join(String name, InetSocketAddress address, Path path, int viewRadius) {
            long joinedAt = scheduler.nowNanos();
            return new FakePlayer() {
                @Override
                public boolean inGameplay() {
                    return joinTime != null && scheduler.nowNanos() >= joinedAt + joinTime;
                }

                @Override
                public Optional<String> failure() {
                    return failureAt != null && scheduler.nowNanos() >= BOOT + failureAt
                            ? Optional.of("the server closed the connection: kicked") : Optional.empty();
                }

                @Override
                public long packetsReceived() {
                    return inGameplay() ? (scheduler.nowNanos() - joinedAt - joinTime) * packetsPerSecond / SECOND : 0;
                }

                @Override
                public CompletableFuture<Void> leave() {
                    events.add(Files.exists(resultFile) ? "players left after the result" : "players left");
                    return leaves ? CompletableFuture.completedFuture(null) : new CompletableFuture<>();
                }
            };
        }
    };

    /** A probe that only says when its window closes. */
    private final WindowProbe probe = new WindowProbe() {
        @Override
        public String name() {
            return "recording";
        }

        @Override
        public WindowReading open() {
            return (startNanos, endNanos) -> {
                events.add("probes closed");
                return List.of(new Metric("recording_value", "Probe", "units", Direction.LOWER_IS_BETTER, 7));
            };
        }
    };

    /** players-smoke never asks for chunks. */
    private static final ChunkWorld NO_CHUNKS = new ChunkWorld() {
        @Override
        public CompletableFuture<?> request(ChunkCoord chunk, boolean generate) {
            throw new AssertionError("players-smoke must not request chunks");
        }

        @Override
        public long generatedChunks() {
            throw new AssertionError("players-smoke must not count chunks");
        }

        @Override
        public long loadedChunks() {
            throw new AssertionError("players-smoke must not count chunks");
        }
    };

    /** One 10 ms tick every 100 ms during the first 60 s after boot. */
    private static TickSamples ticks() {
        long[] timestamps = new long[601];
        long[] durations = new long[601];
        for (int i = 0; i < timestamps.length; i++) {
            timestamps[i] = BOOT + i * 100 * MILLISECOND;
            durations[i] = 10 * MILLISECOND;
        }
        return new TickSamples(timestamps, durations);
    }

    private RunResult run() throws Exception {
        var scenario = new Scenario("players-smoke", "players-smoke", "quick", "worlds/players-smoke", SEED,
                WARMUP_SECONDS, MEASUREMENT_SECONDS, 3, 0.05, parameters, Map.of(), List.of(), null);
        var config = new AgentConfig(new RunConfig(scenario, resultFile.toString(), "measure"));
        var flow = new AgentFlow(config, PlayersSmokeFlowTest::ticks, List.of(probe), () -> OptionalLong.of(SEED),
                NO_CHUNKS, server, () -> events.add("shutdown"), scheduler, "0.7.7");
        flow.onServerBooted();
        scheduler.runAll();
        return JsonFormat.readResult(Files.readString(resultFile));
    }

    private static double value(RunResult result, String name) {
        return result.metrics().stream().filter(m -> m.name().equals(name)).findFirst()
                .orElseThrow(() -> new AssertionError(name + " not in " + result.metrics())).value();
    }

    @Test
    void reportsTheJoinTimeAndThePacketsOfTheWindow() throws Exception {
        // Joined 2 s after boot; warm-up 1 s; window [boot + 3 s, boot + 6 s] at 100 packets per second.
        RunResult result = run();

        assertNull(result.error());
        assertEquals(2000, value(result, "join_ms"), 1e-9);
        assertEquals(300, value(result, "packets_received"), 1e-9);
        assertEquals(31, value(result, "ticks_measured"), 1e-9); // a fixed window, as idle's
        assertEquals(3.0, result.measuredSeconds(), 1e-9);
    }

    @Test
    void reportsThePacketsOfTheWindowByType() throws Exception {
        // One packet during the join, before the window, and one inside it.
        scheduler.after(Duration.ofSeconds(1), () -> packets.add("SetChunk", 1000, 200));
        scheduler.after(Duration.ofSeconds(4), () -> packets.add("SetChunk", 3000, 300));

        RunResult result = run();

        assertEquals(1, value(result, "packets_total"), 1e-9);
        assertEquals(3000, value(result, "bytes_before_total"), 1e-9);
        assertEquals(300, value(result, "bytes_wire_total"), 1e-9);
        assertEquals(1, value(result, "packets_SetChunk"), 1e-9);
        assertEquals(0, value(result, "packets_Ping"), 1e-9);
    }

    @Test
    void noPacketsInTheWindowFailsTheRun() throws Exception {
        // The player is in the world but the server sends it nothing: the protocol may have changed.
        packetsPerSecond = 0;

        RunResult result = run();

        assertTrue(result.error().contains("no packets"), result.error());
        assertEquals(List.of(), result.metrics());
    }

    @Test
    void aPlayerThatNeverJoinsFailsTheRun() throws Exception {
        joinTime = null;

        RunResult result = run();

        assertTrue(result.error().contains("bench-player-1") && result.error().contains("30 s"), result.error());
        assertEquals(List.of(), result.metrics());
        assertTrue(events.contains("shutdown"), events.toString());
    }

    @Test
    void aPlayerThatFailsDuringTheWindowFailsTheRun() throws Exception {
        failureAt = 4 * SECOND;

        RunResult result = run();

        assertTrue(result.error().contains("bench-player-1: the server closed the connection: kicked"), result.error());
        assertEquals(List.of(), result.metrics());
    }

    @Test
    void playersLeaveAfterTheWindowIsReadAndBeforeTheResultIsWritten() throws Exception {
        // Leaving is not measured, and the server is shut down only after the result exists.
        run();

        assertEquals(List.of("probes closed", "players left", "shutdown"), events);
    }

    @Test
    void playersThatDoNotLeaveInTimeAddANote() throws Exception {
        // The window was measured whole; the server is shut down anyway.
        leaves = false;

        RunResult result = run();

        assertNull(result.error());
        assertTrue(result.notes().contains("the fake players did not all leave within 20 s"), result.notes().toString());
    }

    @Test
    void invalidPlayerParametersFailNamingThem() throws Exception {
        parameters.put("mode", "swim");

        RunResult result = run();

        assertTrue(result.error().contains("players-smoke") && result.error().contains("swim"), result.error());
    }
}
