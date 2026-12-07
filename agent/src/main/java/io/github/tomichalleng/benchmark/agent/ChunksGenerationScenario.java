package io.github.tomichalleng.benchmark.agent;

import io.github.tomichalleng.benchmark.agent.chunks.ChunkWorld;
import io.github.tomichalleng.benchmark.agent.chunks.ChunksGenerationParameters;
import io.github.tomichalleng.benchmark.agent.chunks.GenerationDriver;
import io.github.tomichalleng.benchmark.format.Direction;
import io.github.tomichalleng.benchmark.format.Metric;
import io.github.tomichalleng.benchmark.format.Percentiles;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CompletionException;

/**
 * The generation part of the {@code chunks-generation} scenario:
 * <pre>
 * boot ── warm-up square ── wait until warmupSeconds ──▶ start ── measured square ──▶ end
 * </pre>
 * Each generation must end within {@code measurementSeconds}. The listener hears exactly once,
 * always from the scheduler's thread: chunks complete on the server's world thread, and the
 * listener reads the ticks, which waits for that same thread.
 */
final class ChunksGenerationScenario {

    /** Hears how the generation ended. */
    interface Listener {

        /** The measured generation is about to start (the window starts now). */
        void started();

        /** The measured square was generated between {@code startNanos} and {@code endNanos}. */
        void measured(long startNanos, long endNanos, long[] latenciesNanos);

        void failed(String error);
    }

    private enum Phase { WARMUP, WAITING, MEASURING, OVER }

    private static final String GROUP = "Chunks";
    private static final double NANOS_PER_MS = 1_000_000.0;

    private final ChunksGenerationParameters parameters;
    private final ChunkWorld world;
    private final Scheduler scheduler;
    private final int warmupSeconds;
    private final int measurementSeconds;
    private final GenerationDriver driver;
    private Listener listener;
    private Phase phase;

    ChunksGenerationScenario(ChunksGenerationParameters parameters, ChunkWorld world, Scheduler scheduler,
            int warmupSeconds, int measurementSeconds) {
        this.parameters = parameters;
        this.world = world;
        this.scheduler = scheduler;
        this.warmupSeconds = warmupSeconds;
        this.measurementSeconds = measurementSeconds;
        this.driver = new GenerationDriver(world, parameters.inFlight(), scheduler::nowNanos);
    }

    /** Starts the warm-up generation; {@code bootNanos} is when the server finished booting. */
    synchronized void run(long bootNanos, Listener listener) {
        this.listener = listener;
        phase = Phase.WARMUP;
        timeLimit(Phase.WARMUP, "the warm-up generation");
        driver.generate(parameters.warmupChunks()).whenComplete((latencies, error) ->
                scheduler.after(Duration.ZERO, () -> warmupEnded(bootNanos, error)));
    }

    private synchronized void warmupEnded(long bootNanos, Throwable error) {
        if (phase != Phase.WARMUP) {
            return; // the time limit already ended it
        }
        if (error != null) {
            end("warm-up generation: " + message(error));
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
        long generatedBefore;
        try {
            generatedBefore = world.generatedChunks();
        } catch (RuntimeException | LinkageError e) {
            end("could not read the server's count of generated chunks: " + e);
            return;
        }
        timeLimit(Phase.MEASURING, "the measured generation");
        listener.started();
        long startNanos = scheduler.nowNanos();
        driver.generate(parameters.measuredChunks()).whenComplete((latencies, error) -> {
            long endNanos = scheduler.nowNanos(); // now, on the thread that completed the last chunk
            scheduler.after(Duration.ZERO, () -> measuredEnded(startNanos, endNanos, generatedBefore, latencies, error));
        });
    }

    private synchronized void measuredEnded(long startNanos, long endNanos, long generatedBefore, long[] latencies,
            Throwable error) {
        if (phase != Phase.MEASURING) {
            return;
        }
        if (error != null) {
            end(message(error));
            return;
        }
        int expected = latencies.length;
        long generated;
        try {
            generated = world.generatedChunks() - generatedBefore;
        } catch (RuntimeException | LinkageError e) {
            end("could not read the server's count of generated chunks: " + e);
            return;
        }
        if (generated != expected) {
            end("the server generated " + generated + " chunks while the " + expected + " measured chunks were requested"
                    + (generated < expected
                            ? ": some already existed in the reference world and were loaded, not generated"
                                    + " (move the centers away from the explored area)"
                            : ": something else generated chunks at the same time"));
            return;
        }
        phase = Phase.OVER;
        listener.measured(startNanos, endNanos, latencies);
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

    private static String message(Throwable error) {
        Throwable cause = error instanceof CompletionException && error.getCause() != null ? error.getCause() : error;
        return cause.getMessage() != null ? cause.getMessage() : cause.toString();
    }

    /** The metrics of the {@code Chunks} group: the whole generation and the latency of each chunk. */
    static List<Metric> metrics(long startNanos, long endNanos, long[] latenciesNanos) {
        double[] ms = Arrays.stream(latenciesNanos).mapToDouble(l -> l / NANOS_PER_MS).toArray();
        return List.of(
                time("generation_total_ms", (endNanos - startNanos) / NANOS_PER_MS),
                time("generation_chunk_p50_ms", Percentiles.nearestRank(ms, 50)),
                time("generation_chunk_p95_ms", Percentiles.nearestRank(ms, 95)));
    }

    private static Metric time(String name, double value) {
        return new Metric(name, GROUP, "ms", Direction.LOWER_IS_BETTER, value);
    }
}
