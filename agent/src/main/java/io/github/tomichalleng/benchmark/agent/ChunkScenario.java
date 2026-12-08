package io.github.tomichalleng.benchmark.agent;

import io.github.tomichalleng.benchmark.agent.chunks.ChunkCoord;
import io.github.tomichalleng.benchmark.agent.chunks.ChunkDriver;
import io.github.tomichalleng.benchmark.agent.chunks.ChunkSquares;
import io.github.tomichalleng.benchmark.agent.chunks.ChunkWorld;
import io.github.tomichalleng.benchmark.format.Direction;
import io.github.tomichalleng.benchmark.format.Metric;
import io.github.tomichalleng.benchmark.format.Percentiles;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

/**
 * The chunk part of the {@code chunks-generation} and {@code chunks-loading} scenarios:
 * <pre>
 * boot ── warm-up square ── wait until warmupSeconds ──▶ start ── measured square ──▶ end
 * </pre>
 * Each square must be done within {@code measurementSeconds}. The listener hears exactly once,
 * always from the scheduler's thread: chunks complete on the server's world thread, and the
 * listener reads the ticks, which waits for that same thread.
 */
final class ChunkScenario {

    /** What the scenario asks the server to do with each chunk. */
    enum Work {
        /** Generate chunks that do not exist yet; none may be loaded from disk. */
        GENERATION("generation", true,
                "was not generated: the server gave nothing back (is it shutting down?)"),
        /** Load chunks from the reference world; none may be generated. */
        LOADING("loading", false,
                "is not in the reference world, or the server is shutting down"
                        + " (run bench prepare-world chunks-loading again)");

        private final String noun;
        private final boolean generate;
        private final String whenEmpty;

        Work(String noun, boolean generate, String whenEmpty) {
            this.noun = noun;
            this.generate = generate;
            this.whenEmpty = whenEmpty;
        }
    }

    /** Hears how the scenario ended. */
    interface Listener {

        /** The measured square is about to be requested (the window starts now). */
        void started();

        /** The measured square was done between {@code startNanos} and {@code endNanos}. */
        void measured(long startNanos, long endNanos, long[] latenciesNanos);

        void failed(String error);
    }

    private enum Phase { WARMUP, WAITING, MEASURING, OVER }

    /** The server's two chunk counters at one moment. */
    private record Counts(long generated, long loaded) {
    }

    private static final String GROUP = "Chunks";
    private static final double NANOS_PER_MS = 1_000_000.0;

    private final Work work;
    private final ChunkSquares squares;
    private final ChunkWorld world;
    private final Scheduler scheduler;
    private final int warmupSeconds;
    private final int measurementSeconds;
    private final ChunkDriver driver;
    private Listener listener;
    private Phase phase;

    ChunkScenario(Work work, ChunkSquares squares, ChunkWorld world, Scheduler scheduler, int warmupSeconds,
            int measurementSeconds) {
        this.work = work;
        this.squares = squares;
        this.world = world;
        this.scheduler = scheduler;
        this.warmupSeconds = warmupSeconds;
        this.measurementSeconds = measurementSeconds;
        this.driver = new ChunkDriver(chunk -> world.request(chunk, work.generate), squares.inFlight(),
                scheduler::nowNanos, work.whenEmpty);
    }

    /**
     * For {@code bench prepare-world chunks-loading}: generates the warm-up square, then the measured
     * one, so the reference world holds both when the server saves it while shutting down.
     *
     * @return completes when every chunk is ready, or fails naming the first chunk that failed
     */
    static CompletableFuture<long[]> generateBothSquares(ChunkSquares squares, ChunkWorld world, Scheduler scheduler) {
        List<ChunkCoord> both = new ArrayList<>(squares.warmupChunks());
        both.addAll(squares.measuredChunks());
        return new ChunkDriver(chunk -> world.request(chunk, true), squares.inFlight(), scheduler::nowNanos,
                Work.GENERATION.whenEmpty).requestAll(both);
    }

    /** Starts the warm-up square; {@code bootNanos} is when the server finished booting. */
    synchronized void run(long bootNanos, Listener listener) {
        this.listener = listener;
        phase = Phase.WARMUP;
        timeLimit(Phase.WARMUP, "the warm-up " + work.noun);
        driver.requestAll(squares.warmupChunks()).whenComplete((latencies, error) ->
                scheduler.after(Duration.ZERO, () -> warmupEnded(bootNanos, error)));
    }

    private synchronized void warmupEnded(long bootNanos, Throwable error) {
        if (phase != Phase.WARMUP) {
            return; // the time limit already ended it
        }
        if (error != null) {
            end("warm-up " + work.noun + ": " + message(error));
            return;
        }
        phase = Phase.WAITING;
        long wait = bootNanos + Duration.ofSeconds(warmupSeconds).toNanos() - scheduler.nowNanos();
        scheduler.after(Duration.ofNanos(Math.max(0, wait)), this::startMeasured);
    }

    private synchronized void startMeasured() {
        if (phase != Phase.WAITING) {
            return;
        }
        phase = Phase.MEASURING;
        Counts before;
        try {
            before = counts();
        } catch (RuntimeException | LinkageError e) {
            end("could not read the server's chunk counts: " + e);
            return;
        }
        timeLimit(Phase.MEASURING, "the measured " + work.noun);
        listener.started();
        long startNanos = scheduler.nowNanos();
        driver.requestAll(squares.measuredChunks()).whenComplete((latencies, error) -> {
            long endNanos = scheduler.nowNanos(); // now, on the thread that completed the last chunk
            scheduler.after(Duration.ZERO, () -> measuredEnded(startNanos, endNanos, before, latencies, error));
        });
    }

    private synchronized void measuredEnded(long startNanos, long endNanos, Counts before, long[] latencies,
            Throwable error) {
        if (phase != Phase.MEASURING) {
            return;
        }
        if (error != null) {
            end(message(error));
            return;
        }
        Counts after;
        try {
            after = counts();
        } catch (RuntimeException | LinkageError e) {
            end("could not read the server's chunk counts: " + e);
            return;
        }
        String problem = work == Work.GENERATION
                ? generationProblem(latencies.length, after.generated() - before.generated())
                : loadingProblem(latencies.length, after.generated() - before.generated(),
                        after.loaded() - before.loaded());
        if (problem != null) {
            end(problem);
            return;
        }
        phase = Phase.OVER;
        listener.measured(startNanos, endNanos, latencies);
    }

    private Counts counts() {
        return new Counts(world.generatedChunks(), world.loadedChunks());
    }

    /** Every measured chunk must have been generated, and nothing else. */
    private static String generationProblem(int expected, long generated) {
        if (generated == expected) {
            return null;
        }
        return "the server generated " + generated + " chunks while the " + expected + " measured chunks were requested"
                + (generated < expected
                        ? ": some already existed in the reference world and were loaded, not generated"
                                + " (move the centers away from the explored area)"
                        : ": something else generated chunks at the same time");
    }

    /** Every measured chunk must have been read from disk, nothing else read, and nothing generated. */
    private static String loadingProblem(int expected, long generated, long loaded) {
        if (generated != 0) {
            return "the server generated " + chunks(generated) + " while the measured chunks were loaded:"
                    + " the measurement must only load (something else generated chunks at the same time)";
        }
        if (loaded == expected) {
            return null;
        }
        return "the server loaded " + loaded + " chunks from disk while the " + expected
                + " measured chunks were requested"
                + (loaded < expected
                        ? ": the others were already in memory (move the centers away from the spawn"
                                + " and from the warm-up square)"
                        : ": something else loaded chunks at the same time");
    }

    private static String chunks(long count) {
        return count + (count == 1 ? " chunk" : " chunks");
    }

    /** Ends {@code phase} with an error if it is still running after {@code measurementSeconds}. */
    private void timeLimit(Phase limited, String what) {
        scheduler.after(Duration.ofSeconds(measurementSeconds), () -> {
            synchronized (this) {
                if (phase == limited) {
                    end(what + " did not finish within measurementSeconds (" + measurementSeconds + " s)");
                }
            }
        });
    }

    private void end(String error) {
        phase = Phase.OVER;
        listener.failed(error);
    }

    static String message(Throwable error) {
        Throwable cause = error instanceof CompletionException && error.getCause() != null ? error.getCause() : error;
        return cause.getMessage() != null ? cause.getMessage() : cause.toString();
    }

    /**
     * The metrics of the {@code Chunks} group: the whole measured square and the latency of each
     * chunk, named after the work ({@code generation_total_ms}, {@code loading_total_ms}, ...).
     */
    static List<Metric> metrics(Work work, long startNanos, long endNanos, long[] latenciesNanos) {
        double[] ms = Arrays.stream(latenciesNanos).mapToDouble(l -> l / NANOS_PER_MS).toArray();
        return List.of(
                time(work.noun + "_total_ms", (endNanos - startNanos) / NANOS_PER_MS),
                time(work.noun + "_chunk_p50_ms", Percentiles.nearestRank(ms, 50)),
                time(work.noun + "_chunk_p95_ms", Percentiles.nearestRank(ms, 95)));
    }

    private static Metric time(String name, double value) {
        return new Metric(name, GROUP, "ms", Direction.LOWER_IS_BETTER, value);
    }
}
