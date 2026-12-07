package io.github.tomichalleng.benchmark.agent;

import io.github.tomichalleng.benchmark.format.Metric;
import io.github.tomichalleng.benchmark.format.RunResult;
import io.github.tomichalleng.benchmark.format.Scenario;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * What the agent does once the server has booted:
 * <pre>
 * boot ── warm-up ──▶ window start ── measurement ──▶ window end: read ticks, write result.json, shut down
 * </pre>
 * Before anything else, it checks that the server loaded the scenario's world.
 * Whatever happens, the server is shut down at the end. If something goes wrong,
 * {@code result.json} carries the error, so the orchestrator can show it.
 */
public final class AgentFlow {

    /** The server keeps 5 minutes of ticks (decision 0002, Q1); a margin is left. */
    static final int MAX_MEASUREMENT_SECONDS = 290;
    /** One tick every 33 ms at 30 TPS. */
    static final double TICK_BUDGET_MS = 33;

    private final AgentConfig config;
    private final TickSource ticks;
    private final WorldProbe world;
    private final Runnable shutdown;
    private final Scheduler scheduler;
    private final String hytaleVersion;

    /**
     * @param config        what the orchestrator asked for
     * @param ticks         where the tick durations are read from
     * @param world         what the server loaded
     * @param shutdown      shuts the server down
     * @param scheduler     the clock and the timer
     * @param hytaleVersion the server version, written into the result
     */
    public AgentFlow(AgentConfig config, TickSource ticks, WorldProbe world, Runnable shutdown, Scheduler scheduler,
            String hytaleVersion) {
        this.config = config;
        this.ticks = ticks;
        this.world = world;
        this.shutdown = shutdown;
        this.scheduler = scheduler;
        this.hytaleVersion = hytaleVersion;
    }

    /** Called once, when the server has finished booting. */
    public void onServerBooted() {
        Scenario scenario = config.run().scenario();
        String worldProblem = checkWorld(scenario);
        if (worldProblem != null) {
            finish(List.of(), 0, worldProblem);
            return;
        }
        if (config.run().mode().equals("prepare")) {
            // The reference world now exists: nothing to measure.
            finish(List.of(), 0, null);
            return;
        }
        if (scenario.measurementSeconds() > MAX_MEASUREMENT_SECONDS) {
            finish(List.of(), 0, "measurementSeconds is " + scenario.measurementSeconds()
                    + ", but the server keeps only 5 minutes of ticks (at most " + MAX_MEASUREMENT_SECONDS + " s)");
            return;
        }
        // Two timers, one inside the other: the second one is set when the first one fires.
        scheduler.after(Duration.ofSeconds(scenario.warmupSeconds()), () -> {
            long start = scheduler.nowNanos();
            scheduler.after(Duration.ofSeconds(scenario.measurementSeconds()), () -> measure(start));
        });
    }

    /**
     * @return what is wrong with the loaded world, or {@code null} if it is the scenario's.
     *         The server does not stop when it cannot load a world or read its config.json:
     *         it boots without the world, or with a random seed.
     */
    private String checkWorld(Scenario scenario) {
        try {
            var seed = world.defaultWorldSeed();
            if (seed.isEmpty()) {
                return "the server has no default world (did it reject the world's config.json? see the log)";
            }
            if (seed.getAsLong() != scenario.seed()) {
                return "the default world has seed " + seed.getAsLong() + ", but the scenario expects "
                        + scenario.seed() + " (did the server fail to read the world's config.json? see the log)";
            }
            return null;
        } catch (RuntimeException | LinkageError e) {
            return "could not check the world: " + e;
        }
    }

    private void measure(long startNanos) {
        long endNanos = scheduler.nowNanos();
        double seconds = (endNanos - startNanos) / 1e9;
        try {
            TickSamples samples = ticks.read();
            long[] durations = TickWindow.select(samples, startNanos, endNanos);
            long oldest = Arrays.stream(samples.timestampsNanos()).min().orElse(Long.MIN_VALUE);
            if (oldest > startNanos) {
                // The server's buffer is full and has dropped the first ticks of the window.
                finish(List.of(), seconds, String.format(Locale.ROOT, "the server's tick buffer does not cover the"
                        + " whole window: its oldest tick is %.1f s after the window start", (oldest - startNanos) / 1e9));
            } else if (durations.length == 0) {
                finish(List.of(), seconds, "no ticks in the measurement window");
            } else {
                finish(TickSummary.metrics(durations, TICK_BUDGET_MS), seconds, null);
            }
        } catch (TickSourceUnavailableException e) {
            finish(List.of(), seconds, "tick source unavailable: " + e.getMessage());
        } catch (RuntimeException e) {
            finish(List.of(), seconds, "unexpected error: " + e);
        }
    }

    /** Writes the result and always shuts the server down, even if writing fails. */
    private void finish(List<Metric> metrics, double measuredSeconds, String error) {
        Path output = Path.of(config.run().output());
        try {
            var result = new RunResult(RunResult.SCHEMA_VERSION, config.run().scenario().name(), hytaleVersion,
                    Runtime.version().toString(), measuredSeconds, metrics, error);
            ResultWriter.writeAtomically(output, result);
        } catch (IOException | RuntimeException e) {
            // Without result.json, the orchestrator reports the run as failed and points to server.log.
            System.err.println("[benchmark-agent] could not write " + output + ": " + e);
        } finally {
            shutdown.run();
        }
    }
}
