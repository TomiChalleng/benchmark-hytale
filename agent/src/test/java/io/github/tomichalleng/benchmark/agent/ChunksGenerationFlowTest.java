package io.github.tomichalleng.benchmark.agent;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.tomichalleng.benchmark.agent.chunks.ChunkCoord;
import io.github.tomichalleng.benchmark.agent.chunks.ChunkSet;
import io.github.tomichalleng.benchmark.agent.chunks.ChunkWorld;
import io.github.tomichalleng.benchmark.agent.gc.GcProbe;
import io.github.tomichalleng.benchmark.agent.gc.GcSnapshot;
import io.github.tomichalleng.benchmark.agent.gc.GcSource;
import io.github.tomichalleng.benchmark.agent.memory.MemoryProbe;
import io.github.tomichalleng.benchmark.agent.memory.MemorySource;
import io.github.tomichalleng.benchmark.agent.probe.WindowProbe;
import io.github.tomichalleng.benchmark.format.Direction;
import io.github.tomichalleng.benchmark.format.JsonFormat;
import io.github.tomichalleng.benchmark.format.Metric;
import io.github.tomichalleng.benchmark.format.RunConfig;
import io.github.tomichalleng.benchmark.format.RunResult;
import io.github.tomichalleng.benchmark.format.Scenario;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.OptionalLong;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The {@code chunks-generation} scenario, from boot to {@code result.json}, with fake time
 * ({@link FakeScheduler}) and a fake world ({@link FakeChunkWorld}) whose chunks take a
 * known time to generate.
 *
 * <p>Unless a test says otherwise: warm-up square of radius 1 around (-200, 200), 9 chunks of
 * 1 s each, all requested at once, so the warm-up generation ends at boot + 1 s. Then the agent
 * waits until boot + 15 s ({@code warmupSeconds}). The measured square has radius 2 around
 * (200, 200): 25 chunks, all requested at once, and the i-th takes (i + 1) × 100 ms, so
 * the generation ends at boot + 17.5 s.
 */
class ChunksGenerationFlowTest {

    private static final long MILLISECOND = 1_000_000L;
    private static final long SECOND = 1_000_000_000L;
    private static final long BOOT = 1_000 * SECOND;
    private static final long SEED = 1234L;

    private static final List<ChunkCoord> WARMUP = ChunkSet.spiral(-200, 200, 1);
    private static final List<ChunkCoord> MEASURED = ChunkSet.spiral(200, 200, 2);

    @TempDir
    Path temp;

    private Path resultFile;
    private final FakeScheduler scheduler = new FakeScheduler(BOOT);
    private final FakeChunkWorld world = new FakeChunkWorld();
    private final Map<String, Object> parameters = new HashMap<>();
    private int shutdowns;
    private int warmupSeconds = 15;
    private int measurementSeconds = 120;
    private TickSource ticks = ChunksGenerationFlowTest::ticks;
    /** What the JVM's collectors report; nothing happens unless a test says otherwise. */
    private GcSource gc = () -> new GcSnapshot(0, 0, 0);
    /** Probes measured after the GC one; none unless a test says otherwise. */
    private final List<WindowProbe> moreProbes = new ArrayList<>();

    @BeforeEach
    void setUp() {
        resultFile = temp.resolve("result.json");
        parameters.put("centerX", 200.0);
        parameters.put("centerZ", 200.0);
        parameters.put("radius", 2.0);
        parameters.put("inFlight", 25.0);
        parameters.put("warmupCenterX", -200.0);
        parameters.put("warmupCenterZ", 200.0);
        parameters.put("warmupRadius", 1.0);
        world.chunkTime = c -> MEASURED.contains(c) ? (MEASURED.indexOf(c) + 1) * 100 * MILLISECOND : SECOND;
    }

    private void boot(String mode) {
        var scenario = new Scenario("chunks-generation", "chunks-generation", "quick", "worlds/chunks-generation", SEED, warmupSeconds,
                measurementSeconds, 3, 0.05, parameters, Map.of(), List.of(), null);
        var config = new AgentConfig(new RunConfig(scenario, resultFile.toString(), mode));
        List<WindowProbe> probes = new ArrayList<>(List.of(new GcProbe(gc)));
        probes.addAll(moreProbes);
        new AgentFlow(config, ticks, probes, () -> OptionalLong.of(SEED), world, new NoPlayerServer(), () -> shutdowns++,
                scheduler, "0.7.7")
                .onServerBooted();
        scheduler.runAll();
    }

    /**
     * One tick every 100 ms for 200 s after boot. Ticks inside the measured generation
     * [boot + 15 s, boot + 17.5 s] last 5 ms; the others, 50 ms.
     */
    private static TickSamples ticks() {
        int n = 2_001;
        long[] timestamps = new long[n];
        long[] durations = new long[n];
        for (int i = 0; i < n; i++) {
            timestamps[i] = BOOT + i * 100 * MILLISECOND;
            boolean inside = timestamps[i] >= BOOT + 15 * SECOND && timestamps[i] <= BOOT + 17_500 * MILLISECOND;
            durations[i] = (inside ? 5 : 50) * MILLISECOND;
        }
        return new TickSamples(timestamps, durations);
    }

    private RunResult result() throws Exception {
        return JsonFormat.readResult(Files.readString(resultFile));
    }

    private static Metric metric(RunResult result, String name) {
        return result.metrics().stream().filter(m -> m.name().equals(name)).findFirst()
                .orElseThrow(() -> new AssertionError("no metric " + name + " in " + result.metrics()));
    }

    // ---------- the normal flow ----------

    @Test
    void generatesTheWarmupSquareThenTheMeasuredOne() throws Exception {
        boot("measure");

        assertEquals(WARMUP, world.requested.subList(0, 9));
        assertEquals(MEASURED, world.requested.subList(9, 34));
        assertEquals(34, world.requested.size());
        assertEquals(BOOT + 15 * SECOND, world.requestedAt.get(MEASURED.get(0)), "measured after warmupSeconds");
    }

    @Test
    void everyRequestMayGenerate() throws Exception {
        boot("measure");

        assertEquals(34, world.generateFlags.size());
        assertFalse(world.generateFlags.contains(false));
    }

    @Test
    void reportsTheChunkAndTickMetrics() throws Exception {
        boot("measure");

        RunResult result = result();
        assertNull(result.error());
        assertEquals("chunks-generation", result.scenario());
        assertEquals(2.5, result.measuredSeconds(), 1e-9);
        // Latencies 100, 200, ..., 2500 ms. Nearest rank: p50 is the 13th, p95 the 24th.
        assertEquals(new Metric("generation_total_ms", "Chunks", "ms", Direction.LOWER_IS_BETTER, 2500),
                metric(result, "generation_total_ms"));
        assertEquals(1300, metric(result, "generation_chunk_p50_ms").value(), 1e-9);
        assertEquals(2400, metric(result, "generation_chunk_p95_ms").value(), 1e-9);
        assertEquals(5, metric(result, "tick_max_ms").value(), 1e-9, "only ticks of the measured generation");
        Set<String> names = result.metrics().stream().map(Metric::name).collect(Collectors.toSet());
        assertEquals(Set.of("generation_total_ms", "generation_chunk_p50_ms", "generation_chunk_p95_ms",
                "tick_mean_ms", "tick_p50_ms", "tick_p95_ms", "tick_p99_ms", "tick_max_ms", "ticks_over_budget",
                "gc_pause_total_ms", "gc_pauses", "gc_full_collections"), names,
                "no ticks_measured: its window depends on how long the generation took");
        assertEquals(1, shutdowns);
    }

    @Test
    void aWarmupGenerationLongerThanWarmupSecondsIsNotFollowedByAWait() throws Exception {
        warmupSeconds = 0;

        boot("measure");

        assertEquals(BOOT + SECOND, world.requestedAt.get(MEASURED.get(0)), "right after the warm-up generation");
    }

    @Test
    void ticksAreNotReadOnTheThreadThatCompletedAChunk() throws Exception {
        // In the server, chunks complete on the world thread, and reading the ticks waits for
        // the world thread: reading them there would wait for itself.
        ticks = () -> {
            assertFalse(world.completing, "ticks read while completing a chunk");
            return ticks();
        };

        boot("measure");

        assertNull(result().error());
    }

    @Test
    void gcMetricsCoverTheMeasuredGenerationOnly() throws Exception {
        // One 10 ms pause every 100 ms since boot; a full collection during the warm-up
        // generation (boot + 0.5 s) and another during the measured one (boot + 16 s).
        gc = () -> {
            long elapsed = scheduler.nowNanos() - BOOT;
            long pauses = elapsed / (100 * MILLISECOND);
            long full = (elapsed >= 500 * MILLISECOND ? 1 : 0) + (elapsed >= 16 * SECOND ? 1 : 0);
            return new GcSnapshot(pauses, pauses * 10, full);
        };

        boot("measure");

        RunResult result = result();
        assertNull(result.error());
        assertEquals(250, metric(result, "gc_pause_total_ms").value(), 1e-9); // [boot + 15 s, boot + 17.5 s]
        assertEquals(25, metric(result, "gc_pauses").value(), 1e-9);
        assertEquals(1, metric(result, "gc_full_collections").value(), 1e-9);
    }

    @Test
    void probesCoverTheMeasuredGenerationOnly() throws Exception {
        var probe = new RecordingProbe("probe", scheduler);
        moreProbes.add(probe);

        boot("measure");

        assertNull(result().error());
        assertEquals(1, probe.opens);
        assertEquals(BOOT + 15 * SECOND, probe.openedAtNanos);
        assertEquals(BOOT + 15 * SECOND, probe.closedStartNanos);
        assertEquals(BOOT + 17_500 * MILLISECOND, probe.closedEndNanos);
    }

    @Test
    void allocationIsAlsoReportedPerMeasuredChunk() throws Exception {
        // 1 MB allocated every 100 ms since boot: 25 MB in the 2.5 s measured generation.
        moreProbes.add(new MemoryProbe(new MemorySource() {
            @Override
            public long totalAllocatedBytes() {
                return (scheduler.nowNanos() - BOOT) / (100 * MILLISECOND) * 1024 * 1024;
            }

            @Override
            public long heapUsedBytes() {
                return 1;
            }

            @Override
            public void onCollection(java.util.function.LongConsumer heapAfterBytes) {
            }
        }));

        boot("measure");

        RunResult result = result();
        assertNull(result.error());
        assertEquals(25, metric(result, "alloc_mb").value(), 1e-9);
        assertEquals(25 * 1024.0 / MEASURED.size(), metric(result, "alloc_kb_per_chunk").value(), 1e-9);
    }

    // ---------- what makes the result carry an error ----------

    @Test
    void chunksThatAlreadyExistedProduceAnError() throws Exception {
        // The server loads such a chunk instead of generating it: loading would be measured.
        world.existing.add(MEASURED.get(0));

        boot("measure");

        String error = result().error();
        assertTrue(error.contains("24") && error.contains("25"), error);
        assertTrue(result().metrics().isEmpty());
        assertEquals(1, shutdowns);
    }

    @Test
    void aFailingChunkProducesAnErrorNamingIt() throws Exception {
        world.failing.add(new ChunkCoord(201, 200));

        boot("measure");

        assertTrue(result().error().contains("(201, 200)"), result().error());
        assertEquals(1, shutdowns);
    }

    @Test
    void aFailingWarmupChunkProducesAnError() throws Exception {
        world.failing.add(new ChunkCoord(-200, 200));

        boot("measure");

        String error = result().error();
        assertTrue(error.contains("warm-up") && error.contains("(-200, 200)"), error);
        assertFalse(world.requested.contains(MEASURED.get(0)), "the measured square is not started");
        assertEquals(1, shutdowns);
    }

    @Test
    void aMeasuredGenerationLongerThanMeasurementSecondsProducesAnError() throws Exception {
        measurementSeconds = 2; // the generation takes 2.5 s

        boot("measure");

        String error = result().error();
        assertTrue(error.contains("measurementSeconds") && error.contains("2 s"), error);
        assertEquals(1, shutdowns, "the late end of the generation changes nothing");
    }

    @Test
    void aWarmupGenerationThatNeverEndsProducesAnError() throws Exception {
        world.answers = false;

        boot("measure");

        assertTrue(result().error().contains("warm-up"), result().error());
        assertEquals(1, shutdowns);
    }

    @Test
    void ticksThatDoNotCoverTheGenerationProduceAnError() throws Exception {
        // The server's buffer only kept ticks from boot + 16 s on.
        ticks = () -> new TickSamples(new long[] {BOOT + 16 * SECOND, BOOT + 17 * SECOND},
                new long[] {5 * MILLISECOND, 5 * MILLISECOND});

        boot("measure");

        assertTrue(result().error().contains("does not cover"), result().error());
        assertEquals(1, shutdowns);
    }

    @Test
    void invalidParametersProduceAnErrorBeforeGenerating() throws Exception {
        parameters.remove("radius");

        boot("measure");

        assertTrue(result().error().contains("radius"), result().error());
        assertTrue(world.requested.isEmpty());
        assertEquals(1, shutdowns);
    }

    @Test
    void prepareModeGeneratesNothing() throws Exception {
        boot("prepare");

        assertNull(result().error());
        assertTrue(result().metrics().isEmpty());
        assertTrue(world.requested.isEmpty());
        assertEquals(1, shutdowns);
    }

    /**
     * A world whose chunks complete through the fake scheduler, after {@link #chunkTime}.
     * It counts the chunks it generates, like the server's own counter.
     */
    private final class FakeChunkWorld implements ChunkWorld {

        final List<ChunkCoord> requested = new ArrayList<>();
        final Map<ChunkCoord, Long> requestedAt = new HashMap<>();
        /** The {@code generate} argument of each request, in request order. */
        final List<Boolean> generateFlags = new ArrayList<>();
        /** Chunks already in the reference world: they are loaded, not generated. */
        final Set<ChunkCoord> existing = new HashSet<>();
        final Set<ChunkCoord> failing = new HashSet<>();
        Function<ChunkCoord, Long> chunkTime;
        /** When false, no request ever completes. */
        boolean answers = true;
        /** True while a chunk's future is being completed (the world thread, in the server). */
        boolean completing;
        private long generated;
        private long loaded;

        @Override
        public CompletableFuture<?> request(ChunkCoord chunk, boolean generate) {
            requested.add(chunk);
            generateFlags.add(generate);
            requestedAt.put(chunk, scheduler.nowNanos());
            var future = new CompletableFuture<Object>();
            if (answers) {
                scheduler.after(Duration.ofNanos(chunkTime.apply(chunk)), () -> {
                    completing = true;
                    try {
                        if (failing.contains(chunk)) {
                            future.completeExceptionally(new IllegalStateException("generator crashed"));
                        } else {
                            if (existing.contains(chunk)) {
                                loaded++;
                            } else {
                                generated++;
                            }
                            future.complete("chunk " + chunk);
                        }
                    } finally {
                        completing = false;
                    }
                });
            }
            return future;
        }

        @Override
        public long generatedChunks() {
            return generated;
        }

        @Override
        public long loadedChunks() {
            return loaded;
        }
    }
}
