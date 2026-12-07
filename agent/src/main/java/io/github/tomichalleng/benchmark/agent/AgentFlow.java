package io.github.tomichalleng.benchmark.agent;

import io.github.tomichalleng.benchmark.format.Metric;
import io.github.tomichalleng.benchmark.format.RunResult;
import io.github.tomichalleng.benchmark.format.Scenario;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;

/**
 * What the agent does once the server has booted:
 * <pre>
 * boot ── warm-up ──▶ window start ── measurement ──▶ window end: read ticks, write result.json, shut down
 * </pre>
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
    private final Runnable shutdown;
    private final Scheduler scheduler;
    private final String hytaleVersion;

    /**
     * @param config        what the orchestrator asked for
     * @param ticks         where the tick durations are read from
     * @param shutdown      shuts the server down
     * @param scheduler     the clock and the timer
     * @param hytaleVersion the server version, written into the result
     */
    public AgentFlow(AgentConfig config, TickSource ticks, Runnable shutdown, Scheduler scheduler, String hytaleVersion) {
        this.config = config;
        this.ticks = ticks;
        this.shutdown = shutdown;
        this.scheduler = scheduler;
        this.hytaleVersion = hytaleVersion;
    }

    /** Called once, when the server has finished booting. */
    public void onServerBooted() {
        Scenario scenario = config.run().scenario();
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

    private void measure(long startNanos) {
        long endNanos = scheduler.nowNanos();
        double seconds = (endNanos - startNanos) / 1e9;
        try {
            long[] durations = TickWindow.select(ticks.read(), startNanos, endNanos);
            if (durations.length == 0) {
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
