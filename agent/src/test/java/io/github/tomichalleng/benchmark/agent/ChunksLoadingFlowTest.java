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
import java.util.function.LongConsumer;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The {@code chunks-loading} scenario (plan 2 design, 5.7), from boot to {@code result.json}, with
 * fake time ({@link FakeScheduler}) and a fake world ({@link FakeChunkWorld}) whose chunks are on
 * disk and take a known time to load.
 *
 * <p>The same timeline as {@link ChunksGenerationFlowTest}: a warm-up square of radius 1 around
 * (-200, 200), 9 chunks of 1 s each, ends at boot + 1 s; the agent waits until boot + 15 s
 * ({@code warmupSeconds}); the measured square has radius 2 around (200, 200), 25 chunks, the i-th
 * taking (i + 1) × 100 ms, so the measured loading ends at boot + 17.5 s. Both squares are in the
 * reference world unless a test says otherwise.
 */
class ChunksLoadingFlowTest {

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
        world.onDisk.addAll(WARMUP);
        world.onDisk.addAll(MEASURED);
        world.chunkTime = c -> MEASURED.contains(c) ? (MEASURED.indexOf(c) + 1) * 100 * MILLISECOND : SECOND;
    }

    private void boot(String mode) {
        var scenario = new Scenario("chunks-loading", "chunks-loading", "quick", "worlds/chunks-loading", SEED, 15, 120,
                3, 0.05, parameters, Map.of(), List.of(), null);
        var config = new AgentConfig(new RunConfig(scenario, resultFile.toString(), mode));
        List<WindowProbe> probes = new ArrayList<>(List.of(new GcProbe(() -> new GcSnapshot(0, 0, 0))));
        probes.addAll(moreProbes);
        new AgentFlow(config, ChunksLoadingFlowTest::ticks, probes, () -> OptionalLong.of(SEED), world,
                new NoPlayerServer(), () -> shutdowns++, scheduler, "0.7.7")
                .onServerBooted();
        scheduler.runAll();
    }

    /**
     * One tick every 100 ms for 200 s after boot. Ticks inside the measured loading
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

    /** The run failed, wrote no metric and shut the server down once; returns its error. */
    private String failedRun() throws Exception {
        RunResult result = result();
        assertTrue(result.metrics().isEmpty(), result.metrics().toString());
        assertEquals(1, shutdowns);
        return result.error();
    }

    // ---------- the normal flow ----------

    @Test
    void loadsTheWarmupSquareThenTheMeasuredOneWithoutEverGenerating() throws Exception {
        boot("measure");

        assertEquals(WARMUP, world.requested.subList(0, 9));
        assertEquals(MEASURED, world.requested.subList(9, 34));
        assertEquals(34, world.requested.size());
        assertFalse(world.generateFlags.contains(true), "every request forbids generating");
        assertEquals(BOOT + 15 * SECOND, world.requestedAt.get(MEASURED.get(0)), "measured after warmupSeconds");
    }

    @Test
    void reportsTheLoadingAndTickMetrics() throws Exception {
        boot("measure");

        RunResult result = result();
        assertNull(result.error());
        assertEquals("chunks-loading", result.scenario());
        assertEquals(2.5, result.measuredSeconds(), 1e-9);
        // Latencies 100, 200, ..., 2500 ms. Nearest rank: p50 is the 13th, p95 the 24th.
        assertEquals(new Metric("loading_total_ms", "Chunks", "ms", Direction.LOWER_IS_BETTER, 2500),
                metric(result, "loading_total_ms"));
        assertEquals(1300, metric(result, "loading_chunk_p50_ms").value(), 1e-9);
        assertEquals(2400, metric(result, "loading_chunk_p95_ms").value(), 1e-9);
        assertEquals(5, metric(result, "tick_max_ms").value(), 1e-9, "only ticks of the measured loading");
        Set<String> names = result.metrics().stream().map(Metric::name).collect(Collectors.toSet());
        assertEquals(Set.of("loading_total_ms", "loading_chunk_p50_ms", "loading_chunk_p95_ms",
                "tick_mean_ms", "tick_p50_ms", "tick_p95_ms", "tick_p99_ms", "tick_max_ms", "ticks_over_budget",
                "gc_pause_total_ms", "gc_pauses", "gc_full_collections"), names,
                "no ticks_measured: its window depends on how long the loading took");
        assertEquals(1, shutdowns);
    }

    @Test
    void allocationIsAlsoReportedPerLoadedChunk() throws Exception {
        // 1 MB allocated every 100 ms since boot: 25 MB in the 2.5 s measured loading.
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
            public void onCollection(LongConsumer heapAfterBytes) {
            }
        }));

        boot("measure");

        RunResult result = result();
        assertNull(result.error());
        assertEquals(25 * 1024.0 / MEASURED.size(), metric(result, "alloc_kb_per_chunk").value(), 1e-9);
    }

    // ---------- what makes the result carry an error ----------

    @Test
    void aChunkMissingFromTheReferenceWorldFailsNamingItAndTheFix() throws Exception {
        // The server answers a request that may not generate with nothing when the chunk is not on disk.
        world.onDisk.remove(new ChunkCoord(201, 200));

        boot("measure");

        String error = failedRun();
        assertTrue(error.contains("(201, 200)") && error.contains("bench prepare-world chunks-loading"), error);
    }

    @Test
    void aWarmupChunkMissingFromTheReferenceWorldFailsBeforeTheMeasurement() throws Exception {
        world.onDisk.remove(new ChunkCoord(-200, 200));

        boot("measure");

        String error = failedRun();
        assertTrue(error.contains("warm-up") && error.contains("(-200, 200)"), error);
        assertFalse(world.requested.contains(MEASURED.get(0)), "the measured square is not started");
    }

    @Test
    void loadingFailsUnlessExactlyTheSetIsLoaded() throws Exception {
        // A chunk still in memory (near the spawn, say) comes back at once without being read from
        // disk: the window would measure less loading than its metrics claim.
        world.inMemory.add(MEASURED.get(3));

        boot("measure");

        String error = failedRun();
        assertTrue(error.contains("24") && error.contains("25") && error.contains("already in memory"), error);
    }

    @Test
    void moreChunksLoadedThanRequestedFailTheRun() throws Exception {
        // Something else read chunks from disk inside the window, competing with the measured ones.
        world.othersLoad = 1;

        boot("measure");

        String error = failedRun();
        assertTrue(error.contains("26") && error.contains("25") && error.contains("something else"), error);
    }

    @Test
    void loadingFailsIfAnyChunkIsGenerated() throws Exception {
        // The requests themselves may not generate, but something else may, inside the window.
        world.othersGenerate = 1;

        boot("measure");

        String error = failedRun();
        assertTrue(error.contains("generated 1 chunk") && error.contains("only load"), error);
    }

    @Test
    void invalidParametersProduceAnErrorBeforeLoading() throws Exception {
        parameters.remove("radius");

        boot("measure");

        String error = failedRun();
        assertTrue(error.contains("chunks-loading") && error.contains("radius"), error);
        assertTrue(world.requested.isEmpty());
    }

    // ---------- prepare mode: the reference world gets both squares ----------

    @Test
    void prepareModeGeneratesBothSquares() throws Exception {
        // bench prepare-world starts from a new world: nothing is on disk yet.
        world.onDisk.clear();

        boot("prepare");

        RunResult result = result();
        assertNull(result.error());
        assertTrue(result.metrics().isEmpty());
        List<ChunkCoord> both = new ArrayList<>(WARMUP);
        both.addAll(MEASURED);
        assertEquals(both, world.requested);
        assertFalse(world.generateFlags.contains(false), "every request may generate");
        assertEquals(both.size(), world.generatedChunks());
        assertEquals(1, shutdowns, "the server saves the world while it shuts down");
    }

    @Test
    void prepareModeFailsNamingAChunkThatCameBackEmpty() throws Exception {
        world.onDisk.clear();
        world.empty.add(new ChunkCoord(201, 200));

        boot("prepare");

        String error = failedRun();
        assertTrue(error.contains("(201, 200)"), error);
    }

    @Test
    void prepareModeWithInvalidParametersFailsBeforeGenerating() throws Exception {
        parameters.remove("radius");

        boot("prepare");

        String error = failedRun();
        assertTrue(error.contains("chunks-loading") && error.contains("radius"), error);
        assertTrue(world.requested.isEmpty());
    }

    /**
     * A world whose chunks complete through the fake scheduler, after {@link #chunkTime}. Like the
     * server, it loads a chunk that is on disk, generates one that is not only when the request
     * allows it, and answers with nothing otherwise; it counts what it loads and generates.
     */
    private final class FakeChunkWorld implements ChunkWorld {

        final List<ChunkCoord> requested = new ArrayList<>();
        final Map<ChunkCoord, Long> requestedAt = new HashMap<>();
        /** The {@code generate} argument of each request, in request order. */
        final List<Boolean> generateFlags = new ArrayList<>();
        /** Chunks saved in the reference world. */
        final Set<ChunkCoord> onDisk = new HashSet<>();
        /** Chunks already in memory: they come back at once, and nothing is loaded. */
        final Set<ChunkCoord> inMemory = new HashSet<>();
        /** Chunks the server answers with nothing, as when it is shutting down. */
        final Set<ChunkCoord> empty = new HashSet<>();
        Function<ChunkCoord, Long> chunkTime;
        /** Chunks that something else loads, and generates, when the first measured chunk completes. */
        int othersLoad;
        int othersGenerate;
        private long generated;
        private long loaded;

        @Override
        public CompletableFuture<?> request(ChunkCoord chunk, boolean generate) {
            requested.add(chunk);
            requestedAt.put(chunk, scheduler.nowNanos());
            generateFlags.add(generate);
            if (inMemory.contains(chunk)) {
                return CompletableFuture.completedFuture("chunk " + chunk);
            }
            var future = new CompletableFuture<Object>();
            scheduler.after(Duration.ofNanos(chunkTime.apply(chunk)), () -> {
                if (chunk.equals(MEASURED.get(0))) {
                    loaded += othersLoad;
                    generated += othersGenerate;
                }
                if (empty.contains(chunk)) {
                    future.complete(null);
                } else if (onDisk.contains(chunk)) {
                    loaded++;
                    future.complete("chunk " + chunk);
                } else if (generate) {
                    generated++;
                    future.complete("chunk " + chunk);
                } else {
                    future.complete(null);
                }
            });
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
