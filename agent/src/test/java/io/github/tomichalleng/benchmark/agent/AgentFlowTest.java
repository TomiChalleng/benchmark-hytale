package io.github.tomichalleng.benchmark.agent;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.tomichalleng.benchmark.agent.chunks.ChunkCoord;
import io.github.tomichalleng.benchmark.agent.chunks.ChunkWorld;
import io.github.tomichalleng.benchmark.agent.gc.GcProbe;
import io.github.tomichalleng.benchmark.agent.gc.GcSnapshot;
import io.github.tomichalleng.benchmark.agent.gc.GcSource;
import io.github.tomichalleng.benchmark.agent.memory.MemoryProbe;
import io.github.tomichalleng.benchmark.agent.memory.MemorySource;
import io.github.tomichalleng.benchmark.agent.probe.WindowProbe;
import io.github.tomichalleng.benchmark.format.JsonFormat;
import io.github.tomichalleng.benchmark.format.Metric;
import io.github.tomichalleng.benchmark.format.RunConfig;
import io.github.tomichalleng.benchmark.format.RunResult;
import io.github.tomichalleng.benchmark.format.Scenario;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.OptionalLong;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * What the agent does once the server has booted. Time is fake: {@link FakeScheduler}
 * runs the scheduled tasks at once and moves its clock forward, so the tests take no time.
 */
class AgentFlowTest {

    private static final long MILLISECOND = 1_000_000L;
    private static final long SECOND = 1_000_000_000L;
    /** The fake clock's value when the server boots. */
    private static final long BOOT = 1_000 * SECOND;

    @TempDir
    Path temp;

    private Path resultFile;
    private final FakeScheduler scheduler = new FakeScheduler(BOOT);
    private int shutdowns;
    /** What the JVM's collectors report; nothing happens unless a test says otherwise. */
    private GcSource gc = () -> new GcSnapshot(0, 0, 0);
    /** Probes measured after the GC one; none unless a test says otherwise. */
    private final List<WindowProbe> moreProbes = new ArrayList<>();

    @BeforeEach
    void setUp() {
        resultFile = temp.resolve("result.json");
    }

    /** The scenario's seed; the default world matches it unless a test says otherwise. */
    private static final long SEED = 1234L;

    private AgentFlow flow(String mode, int warmupSeconds, int measurementSeconds, TickSource ticks) {
        return flow(mode, warmupSeconds, measurementSeconds, ticks, () -> OptionalLong.of(SEED));
    }

    private AgentFlow flow(String mode, int warmupSeconds, int measurementSeconds, TickSource ticks, WorldProbe world) {
        return flow("idle", mode, warmupSeconds, measurementSeconds, ticks, world);
    }

    private AgentFlow flow(String workload, String mode, int warmupSeconds, int measurementSeconds, TickSource ticks,
            WorldProbe world) {
        return flow(workload, workload, mode, warmupSeconds, measurementSeconds, ticks, world);
    }

    private AgentFlow flow(String name, String workload, String mode, int warmupSeconds, int measurementSeconds,
            TickSource ticks, WorldProbe world) {
        var scenario = new Scenario(name, workload, "quick", "worlds/idle", SEED, warmupSeconds, measurementSeconds, 3, 0.05, Map.of(), Map.of(), List.of(), null);
        var config = new AgentConfig(new RunConfig(scenario, resultFile.toString(), mode));
        List<WindowProbe> probes = new ArrayList<>(List.of(new GcProbe(gc)));
        probes.addAll(moreProbes);
        return new AgentFlow(config, ticks, probes, world, NO_CHUNKS, new NoPlayerServer(), () -> shutdowns++, scheduler,
                "0.7.7");
    }

    /** The idle scenario never asks for chunks. */
    private static final ChunkWorld NO_CHUNKS = new ChunkWorld() {
        @Override
        public CompletableFuture<?> request(ChunkCoord chunk, boolean generate) {
            throw new AssertionError("idle must not request chunks");
        }

        @Override
        public long generatedChunks() {
            throw new AssertionError("idle must not count chunks");
        }

        @Override
        public long loadedChunks() {
            throw new AssertionError("idle must not count chunks");
        }
    };

    /** A tick source for tests that must never reach the measurement. */
    private static TickSamples neverRead() {
        throw new AssertionError("the measurement must not start");
    }

    /**
     * One tick every 100 ms during the first 6 s after boot. Ticks inside
     * [boot + 2 s, boot + 5 s] last 10 ms; the others, 50 ms.
     */
    private static TickSamples ticks() {
        long[] timestamps = new long[61];
        long[] durations = new long[61];
        for (int i = 0; i < 61; i++) {
            timestamps[i] = BOOT + i * 100 * MILLISECOND;
            boolean inside = timestamps[i] >= BOOT + 2 * SECOND && timestamps[i] <= BOOT + 5 * SECOND;
            durations[i] = (inside ? 10 : 50) * MILLISECOND;
        }
        return new TickSamples(timestamps, durations);
    }

    /**
     * A collector that pauses steadily: one 10 ms pause every 100 ms since boot, plus a full
     * collection at boot + 1 s (before the window) and another at boot + 4 s (inside it).
     */
    private GcSnapshot gcByTime() {
        long elapsed = scheduler.nowNanos() - BOOT;
        long pauses = elapsed / (100 * MILLISECOND);
        long full = (elapsed >= SECOND ? 1 : 0) + (elapsed >= 4 * SECOND ? 1 : 0);
        return new GcSnapshot(pauses, pauses * 10, full);
    }

    private RunResult result() throws Exception {
        return JsonFormat.readResult(Files.readString(resultFile));
    }

    private static double metric(RunResult result, String name) {
        return result.metrics().stream().filter(m -> m.name().equals(name)).findFirst().map(Metric::value).orElseThrow();
    }

    @Test
    void normalFlowWritesAndShutsDown() throws Exception {
        flow("measure", 2, 3, AgentFlowTest::ticks).onServerBooted();
        assertFalse(Files.exists(resultFile), "nothing is written before the window ends");
        assertEquals(0, shutdowns);

        scheduler.runAll();

        RunResult result = result();
        assertNull(result.error());
        assertEquals("idle", result.scenario());
        assertEquals("0.7.7", result.hytaleVersion());
        assertEquals(3.0, result.measuredSeconds(), 1e-9);
        assertEquals(31, metric(result, "ticks_measured")); // boot + 2.0 s, 2.1 s, ..., 5.0 s
        assertEquals(10, metric(result, "tick_max_ms"));    // no tick from outside the window
        assertEquals(1, shutdowns);
    }

    @Test
    void unavailableTickSourceProducesAResultWithAnError() throws Exception {
        flow("measure", 2, 3, () -> {
            throw new TickSourceUnavailableException("getBufferedTickLengthMetricSet not found");
        }).onServerBooted();
        scheduler.runAll();

        RunResult result = result();
        assertTrue(result.error().contains("getBufferedTickLengthMetricSet not found"), result.error());
        assertEquals(List.of(), result.metrics());
        assertEquals(1, shutdowns);
    }

    @Test
    void anUnexpectedExceptionProducesAResultWithAnError() throws Exception {
        flow("measure", 2, 3, () -> {
            throw new IllegalStateException("world thread is gone");
        }).onServerBooted();
        scheduler.runAll();

        assertTrue(result().error().contains("world thread is gone"), result().error());
        assertEquals(1, shutdowns);
    }

    @Test
    void anEmptyWindowProducesAnError() throws Exception {
        // The server kept only ticks from before the window.
        TickSamples old = new TickSamples(new long[] {BOOT}, new long[] {10 * MILLISECOND});
        flow("measure", 2, 3, () -> old).onServerBooted();
        scheduler.runAll();

        assertTrue(result().error().contains("no ticks"), result().error());
        assertEquals(1, shutdowns);
    }

    @Test
    void ticksThatDoNotReachBackToTheWindowStartProduceAnError() throws Exception {
        // The server's buffer only kept ticks from boot + 3 s on: the start of the window is lost.
        long[] timestamps = {BOOT + 3 * SECOND, BOOT + 4 * SECOND, BOOT + 5 * SECOND};
        long[] durations = {10 * MILLISECOND, 10 * MILLISECOND, 10 * MILLISECOND};
        flow("measure", 2, 3, () -> new TickSamples(timestamps, durations)).onServerBooted();
        scheduler.runAll();

        assertTrue(result().error().contains("does not cover"), result().error());
        assertEquals(1, shutdowns);
    }

    @Test
    void measurementLongerThan290SecondsProducesAnError() throws Exception {
        flow("measure", 10, 300, AgentFlowTest::ticks).onServerBooted();

        // No waiting: the error is written and the server shut down right away.
        assertTrue(result().error().contains("290"), result().error());
        assertEquals(1, shutdowns);
        assertTrue(scheduler.isEmpty());
    }

    @Test
    void prepareModeWritesAnEmptyResultAndShutsDown() throws Exception {
        flow("prepare", 10, 60, () -> {
            throw new AssertionError("prepare mode must not measure");
        }).onServerBooted();

        RunResult result = result();
        assertNull(result.error());
        assertEquals(List.of(), result.metrics());
        assertEquals(1, shutdowns);
        assertTrue(scheduler.isEmpty());
    }

    // ---------- the world the server loaded must be the scenario's ----------

    @Test
    void prepareModeFailsWithoutTheDefaultWorld() throws Exception {
        // For example, the server rejected a world setting and did not load the world.
        flow("prepare", 10, 60, AgentFlowTest::neverRead, OptionalLong::empty).onServerBooted();

        assertTrue(result().error().contains("default"), result().error());
        assertEquals(1, shutdowns);
    }

    @Test
    void prepareModeFailsWhenTheSeedDiffers() throws Exception {
        // For example, the server could not read config.json and picked a random seed.
        flow("prepare", 10, 60, AgentFlowTest::neverRead, () -> OptionalLong.of(99L)).onServerBooted();

        assertTrue(result().error().contains("99"), result().error());
        assertTrue(result().error().contains(String.valueOf(SEED)), result().error());
        assertEquals(1, shutdowns);
    }

    @Test
    void measureModeChecksTheWorldBeforeWaiting() throws Exception {
        flow("measure", 2, 3, AgentFlowTest::neverRead, () -> OptionalLong.of(99L)).onServerBooted();

        assertTrue(result().error().contains("99"), result().error());
        assertEquals(1, shutdowns);
        assertTrue(scheduler.isEmpty());
    }

    @Test
    void aFailingWorldProbeProducesAnError() throws Exception {
        flow("measure", 2, 3, AgentFlowTest::neverRead, () -> {
            throw new IllegalStateException("universe not ready");
        }).onServerBooted();

        assertTrue(result().error().contains("universe not ready"), result().error());
        assertEquals(1, shutdowns);
    }

    // ---------- garbage collection ----------

    @Test
    void idleReportsTheGcPausesOfTheWindow() throws Exception {
        gc = this::gcByTime;
        flow("measure", 2, 3, AgentFlowTest::ticks).onServerBooted();
        scheduler.runAll();

        RunResult result = result();
        assertNull(result.error());
        assertEquals(300, metric(result, "gc_pause_total_ms")); // 30 pauses of 10 ms in [boot + 2 s, boot + 5 s]
        assertEquals(30, metric(result, "gc_pauses"));
        assertEquals(1, metric(result, "gc_full_collections")); // the one at boot + 1 s was before the window
    }

    @Test
    void anUnknownCollectorProducesAnErrorBeforeWaiting() throws Exception {
        gc = () -> {
            throw new IllegalStateException("unknown garbage collector 'Mystery GC': the agent cannot tell its pauses");
        };

        flow("measure", 2, 3, AgentFlowTest::neverRead).onServerBooted();

        assertTrue(result().error().contains("Mystery GC"), result().error());
        assertEquals(1, shutdowns);
        assertTrue(scheduler.isEmpty(), "nothing is scheduled");
    }

    @Test
    void prepareModeDoesNotReadTheGc() throws Exception {
        gc = () -> {
            throw new AssertionError("prepare mode measures nothing");
        };

        flow("prepare", 10, 60, AgentFlowTest::neverRead).onServerBooted();

        assertNull(result().error());
        assertEquals(1, shutdowns);
    }

    // ---------- window probes ----------

    @Test
    void everyProbeIsOpenedAndClosedOnTheWindow() throws Exception {
        var first = new RecordingProbe("first", scheduler);
        var second = new RecordingProbe("second", scheduler);
        moreProbes.addAll(List.of(first, second));

        flow("measure", 2, 3, AgentFlowTest::ticks).onServerBooted();
        scheduler.runAll();

        RunResult result = result();
        assertNull(result.error());
        for (RecordingProbe probe : List.of(first, second)) {
            assertEquals(1, probe.opens);
            assertEquals(BOOT + 2 * SECOND, probe.openedAtNanos);
            assertEquals(BOOT + 2 * SECOND, probe.closedStartNanos);
            assertEquals(BOOT + 5 * SECOND, probe.closedEndNanos);
        }
        assertEquals(7, metric(result, "first_value"));
        assertEquals(7, metric(result, "second_value"));
    }

    @Test
    void probeNotesReachTheResult() throws Exception {
        var first = new RecordingProbe("first", scheduler);
        var second = new RecordingProbe("second", scheduler);
        first.notes.add("unclassified systems: com.example.mod.FooSystem");
        second.notes.add("another note");
        moreProbes.addAll(List.of(first, second));

        flow("measure", 2, 3, AgentFlowTest::ticks).onServerBooted();
        scheduler.runAll();

        assertEquals(List.of("unclassified systems: com.example.mod.FooSystem", "another note"), result().notes());
    }

    @Test
    void aFailingProbeProducesAnErrorNamingIt() throws Exception {
        var threads = new RecordingProbe("threads", scheduler);
        threads.failOnClose = new IllegalStateException("thread CPU time is not supported");
        moreProbes.add(threads);

        flow("measure", 2, 3, AgentFlowTest::ticks).onServerBooted();
        scheduler.runAll();

        RunResult result = result();
        assertTrue(result.error().contains("could not measure threads")
                && result.error().contains("thread CPU time is not supported"), result.error());
        assertTrue(result.metrics().isEmpty());
        assertEquals(1, shutdowns);
    }

    @Test
    void idleReportsTheAllocationPerTick() throws Exception {
        // 1 MB allocated every second since boot: 3 MB in the 3 s window, which has 31 ticks.
        moreProbes.add(new MemoryProbe(new MemorySource() {
            @Override
            public long totalAllocatedBytes() {
                return (scheduler.nowNanos() - BOOT) / SECOND * 1024 * 1024;
            }

            @Override
            public long heapUsedBytes() {
                return 1;
            }

            @Override
            public void onCollection(java.util.function.LongConsumer heapAfterBytes) {
            }
        }));

        flow("measure", 2, 3, AgentFlowTest::ticks).onServerBooted();
        scheduler.runAll();

        RunResult result = result();
        assertNull(result.error());
        assertEquals(3, metric(result, "alloc_mb"), 1e-9);
        assertEquals(3 * 1024.0 / 31, metric(result, "alloc_kb_per_tick"), 1e-9);
    }

    // ---------- the agent runs the workload the scenario names ----------

    @Test
    void theWorkloadNotTheNameChoosesWhatRuns() throws Exception {
        flow("idle-variant", "idle", "measure", 2, 3, AgentFlowTest::ticks, () -> OptionalLong.of(SEED))
                .onServerBooted();
        scheduler.runAll();

        assertNull(result().error());
        assertEquals("idle-variant", result().scenario(), "the result carries the scenario's name");
    }

    @Test
    void anUnknownWorkloadProducesAnError() throws Exception {
        flow("dancing", "measure", 2, 3, AgentFlowTest::neverRead, () -> OptionalLong.of(SEED)).onServerBooted();

        String error = result().error();
        assertTrue(error.contains("workload") && error.contains("dancing"), error);
        assertTrue(error.contains("idle") && error.contains("chunks-generation"), "it lists the known ones: " + error);
        assertEquals(1, shutdowns);
        assertTrue(scheduler.isEmpty());
    }
}
