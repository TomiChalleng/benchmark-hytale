package io.github.tomichalleng.benchmark.agent;

import io.github.tomichalleng.benchmark.agent.chunks.ChunkWorld;
import io.github.tomichalleng.benchmark.agent.chunks.ChunkSquares;
import io.github.tomichalleng.benchmark.agent.memory.MemoryProbe;
import io.github.tomichalleng.benchmark.agent.players.FakePlayers;
import io.github.tomichalleng.benchmark.agent.players.PacketTally;
import io.github.tomichalleng.benchmark.agent.players.PlayerServer;
import io.github.tomichalleng.benchmark.agent.players.PlayerSpec;
import io.github.tomichalleng.benchmark.agent.probe.WindowProbe;
import io.github.tomichalleng.benchmark.agent.probe.WindowReading;
import io.github.tomichalleng.benchmark.format.Metric;
import io.github.tomichalleng.benchmark.format.RunResult;
import io.github.tomichalleng.benchmark.format.Scenario;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * What the agent does once the server has booted, for the scenario the orchestrator names.
 * {@code idle}:
 * <pre>
 * boot ── warm-up ──▶ window start ── measurement ──▶ window end: read ticks, write result.json, shut down
 * </pre>
 * {@code chunks-generation} and {@code chunks-loading}: see {@link ChunkScenario}; the window is the
 * measured square.
 * {@code players-smoke}: the fake players join, then as {@code idle}; they leave once the window is read.
 * Before anything else, it checks that the server loaded the scenario's world. In prepare mode it
 * only creates the reference world: {@code chunks-loading} generates its squares into it.
 * Whatever happens, the server is shut down at the end. If something goes wrong,
 * {@code result.json} carries the error, so the orchestrator can show it.
 */
public final class AgentFlow {

    /** The server keeps 5 minutes of ticks (decision 0002, Q1); a margin is left. */
    static final int MAX_MEASUREMENT_SECONDS = 290;
    /** One tick every 33 ms at 30 TPS. */
    static final double TICK_BUDGET_MS = 33;

    /** The workloads this agent can run (a scenario's {@code workload} field). */
    static final List<String> KNOWN_WORKLOADS = List.of("idle", "chunks-generation", "chunks-loading", "players-smoke");
    /** How long the fake players may take to leave once the window is read. */
    static final Duration LEAVE_LIMIT = Duration.ofSeconds(20);

    private final AgentConfig config;
    private final TickSource ticks;
    private final List<WindowProbe> probes;
    private final WorldProbe world;
    private final ChunkWorld chunks;
    private final PlayerServer players;
    private final Runnable shutdown;
    private final Scheduler scheduler;
    private final String hytaleVersion;
    private final AtomicBoolean finished = new AtomicBoolean();

    /**
     * @param config        what the orchestrator asked for
     * @param ticks         where the tick durations are read from
     * @param probes        what is measured over the window besides the ticks, in report order
     * @param world         what the server loaded
     * @param chunks        the world's chunks, for {@code chunks-generation} and {@code chunks-loading}
     * @param players       where fake players join, for the workloads that have them
     * @param shutdown      shuts the server down
     * @param scheduler     the clock and the timer
     * @param hytaleVersion the server version, written into the result
     */
    public AgentFlow(AgentConfig config, TickSource ticks, List<WindowProbe> probes, WorldProbe world, ChunkWorld chunks,
            PlayerServer players, Runnable shutdown, Scheduler scheduler, String hytaleVersion) {
        this.config = config;
        this.ticks = ticks;
        this.probes = List.copyOf(probes);
        this.world = world;
        this.chunks = chunks;
        this.players = players;
        this.shutdown = shutdown;
        this.scheduler = scheduler;
        this.hytaleVersion = hytaleVersion;
    }

    /** Called once, when the server has finished booting. */
    public void onServerBooted() {
        long bootNanos = scheduler.nowNanos();
        Scenario scenario = config.run().scenario();
        String worldProblem = checkWorld(scenario);
        if (worldProblem != null) {
            finish(List.of(), 0, worldProblem);
            return;
        }
        if (config.run().mode().equals("prepare")) {
            if (scenario.workload().equals("chunks-loading")) {
                prepareChunksLoading(scenario);
            } else {
                // The reference world now exists: nothing to measure.
                finish(List.of(), 0, null);
            }
            return;
        }
        if (scenario.measurementSeconds() > MAX_MEASUREMENT_SECONDS) {
            finish(List.of(), 0, "measurementSeconds is " + scenario.measurementSeconds()
                    + ", but the server keeps only 5 minutes of ticks (at most " + MAX_MEASUREMENT_SECONDS + " s)");
            return;
        }
        for (WindowProbe probe : probes) {
            try {
                probe.check(); // fails now, not after the warm-up
            } catch (RuntimeException e) {
                finish(List.of(), 0, probeError(probe, e));
                return;
            }
        }
        switch (scenario.workload()) {
            case "idle" -> startIdle(scenario);
            case "chunks-generation" -> startChunks(scenario, bootNanos, ChunkScenario.Work.GENERATION);
            case "chunks-loading" -> startChunks(scenario, bootNanos, ChunkScenario.Work.LOADING);
            case "players-smoke" -> startPlayersSmoke(scenario);
            default -> finish(List.of(), 0, "unknown workload '" + scenario.workload() + "' in scenario '"
                    + scenario.name() + "': the agent knows " + String.join(", ", KNOWN_WORKLOADS));
        }
    }

    /** {@code idle}: wait for the warm-up, then measure the ticks of a fixed window. */
    private void startIdle(Scenario scenario) {
        // Two timers, one inside the other: the second one is set when the first one fires.
        scheduler.after(Duration.ofSeconds(scenario.warmupSeconds()), () -> {
            long start = scheduler.nowNanos();
            List<WindowReading> readings = openProbes();
            if (readings == null) {
                return;
            }
            scheduler.after(Duration.ofSeconds(scenario.measurementSeconds()),
                    () -> finishWindow(start, scheduler.nowNanos(), readings, List.of(), true, Map.of()));
        });
    }

    /**
     * {@code bench prepare-world} for {@code chunks-loading}: the reference world must hold both
     * squares, so they are generated now; the server saves them while it shuts down.
     */
    private void prepareChunksLoading(Scenario scenario) {
        ChunkSquares squares;
        try {
            squares = ChunkSquares.from(scenario.workload(), scenario.parameters());
        } catch (IllegalArgumentException e) {
            finish(List.of(), 0, "invalid " + scenario.workload() + " parameters: " + e.getMessage());
            return;
        }
        ChunkScenario.generateBothSquares(squares, chunks, scheduler).whenComplete((latencies, error) ->
                scheduler.after(Duration.ZERO, () -> finish(List.of(), 0,
                        error == null ? null : "preparing the reference world: " + ChunkScenario.message(error))));
    }

    /**
     * {@code chunks-generation} and {@code chunks-loading}: generate (or load) a warm-up square, then
     * a measured one, and measure that work and the ticks while it lasted.
     */
    private void startChunks(Scenario scenario, long bootNanos, ChunkScenario.Work work) {
        ChunkSquares squares;
        try {
            squares = ChunkSquares.from(scenario.workload(), scenario.parameters());
        } catch (IllegalArgumentException e) {
            finish(List.of(), 0, "invalid " + scenario.workload() + " parameters: " + e.getMessage());
            return;
        }
        var chunkScenario = new ChunkScenario(work, squares, chunks, scheduler, scenario.warmupSeconds(),
                scenario.measurementSeconds());
        chunkScenario.run(bootNanos, new ChunkScenario.Listener() {
            private volatile List<WindowReading> readings;

            @Override
            public void started() {
                readings = openProbes();
            }

            @Override
            public void measured(long startNanos, long endNanos, long[] latenciesNanos) {
                // ticks_measured is left out: this window lasts as long as the measured square, so
                // faster work has fewer ticks, which would read as a regression.
                if (readings == null) {
                    return; // a probe failed to open, and the result already says so
                }
                finishWindow(startNanos, endNanos, readings,
                        ChunkScenario.metrics(work, startNanos, endNanos, latenciesNanos), false,
                        Map.of("chunk", (long) latenciesNanos.length));
            }

            @Override
            public void failed(String error) {
                finish(List.of(), 0, error);
            }
        });
    }

    /**
     * {@code players-smoke} (plan 2 design, 5.12): the fake players join, then a warm-up and a fixed
     * window. The run fails if a player fails or no packet reaches them in the window: the server's
     * protocol may have changed.
     */
    private void startPlayersSmoke(Scenario scenario) {
        PlayerSpec spec;
        try {
            spec = PlayerSpec.from(scenario.parameters());
        } catch (IllegalArgumentException e) {
            finish(List.of(), 0, "invalid players-smoke parameters: " + e.getMessage());
            return;
        }
        var fakePlayers = new FakePlayers(players, scheduler);
        fakePlayers.join(spec, new FakePlayers.JoinListener() {
            @Override
            public void joined(long joinNanos) {
                scheduler.after(Duration.ofSeconds(scenario.warmupSeconds()),
                        () -> measurePlayersSmoke(scenario, fakePlayers, joinNanos));
            }

            @Override
            public void failed(String error) {
                finish(List.of(), 0, error);
            }
        });
    }

    private void measurePlayersSmoke(Scenario scenario, FakePlayers fakePlayers, long joinNanos) {
        long start = scheduler.nowNanos();
        List<WindowReading> readings = openProbes();
        if (readings == null) {
            return;
        }
        long packetsAtStart = fakePlayers.packetsReceived();
        PacketTally.Snapshot encodedAtStart = players.packets().snapshot();
        scheduler.after(Duration.ofSeconds(scenario.measurementSeconds()), () -> {
            long end = scheduler.nowNanos();
            double seconds = (end - start) / 1e9;
            Optional<String> failure = fakePlayers.failure();
            if (failure.isPresent()) {
                finish(List.of(), seconds, failure.get());
                return;
            }
            long packets = fakePlayers.packetsReceived() - packetsAtStart;
            if (packets <= 0) {
                finish(List.of(), seconds, "the fake players received no packets in the window:"
                        + " the server's protocol may have changed");
                return;
            }
            List<Metric> smokeMetrics = new ArrayList<>(PlayersSmoke.metrics(joinNanos, packets));
            smokeMetrics.addAll(PacketTally.metrics(encodedAtStart, players.packets().snapshot()));
            WindowResult window = readWindow(start, end, readings, smokeMetrics, true, Map.of());
            if (window.error() != null) {
                finish(List.of(), seconds, window.error());
                return;
            }
            leaveThenFinish(fakePlayers, window, seconds);
        });
    }

    /** The players leave, so leaving is not measured; then the result is written and the server shut down. */
    private void leaveThenFinish(FakePlayers fakePlayers, WindowResult window, double seconds) {
        var done = new AtomicBoolean();
        scheduler.after(LEAVE_LIMIT, () -> {
            if (done.compareAndSet(false, true)) {
                finish(window.metrics(), withNote(window.notes(), "the fake players did not all leave within "
                        + LEAVE_LIMIT.toSeconds() + " s"), seconds, null);
            }
        });
        fakePlayers.leave().whenComplete((ignored, error) -> {
            if (done.compareAndSet(false, true)) {
                List<String> notes = error == null ? window.notes()
                        : withNote(window.notes(), "the fake players could not leave: " + error);
                finish(window.metrics(), notes, seconds, null);
            }
        });
    }

    private static List<String> withNote(List<String> notes, String note) {
        List<String> all = new ArrayList<>(notes);
        all.add(note);
        return all;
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

    /** What a window measured, or why it could not be measured. */
    private record WindowResult(List<Metric> metrics, List<String> notes, String error) {

        static WindowResult failed(String error) {
            return new WindowResult(List.of(), List.of(), error);
        }
    }

    /** Ends a measured window ({@link #readWindow}) and writes the result. */
    private void finishWindow(long startNanos, long endNanos, List<WindowReading> readings,
            List<Metric> scenarioMetrics, boolean keepTicksMeasured, Map<String, Long> workUnits) {
        WindowResult window = readWindow(startNanos, endNanos, readings, scenarioMetrics, keepTicksMeasured, workUnits);
        double seconds = (endNanos - startNanos) / 1e9;
        if (window.error() != null) {
            finish(List.of(), seconds, window.error());
        } else {
            finish(window.metrics(), window.notes(), seconds, null);
        }
    }

    /**
     * Reads a measured window: the scenario's own metrics, then the {@code Tick} metrics of
     * [start, end], then every probe's.
     *
     * @param keepTicksMeasured whether {@code ticks_measured} is reported (only for fixed windows)
     * @param workUnits         the units of work the scenario did in the window, besides ticks, for
     *                          the allocation per unit ({@code alloc_kb_per_chunk})
     */
    private WindowResult readWindow(long startNanos, long endNanos, List<WindowReading> readings,
            List<Metric> scenarioMetrics, boolean keepTicksMeasured, Map<String, Long> workUnits) {
        TickReading reading = readTicks(startNanos, endNanos);
        if (reading.error() != null) {
            return WindowResult.failed(reading.error());
        }
        List<Metric> metrics = new ArrayList<>(scenarioMetrics);
        reading.metrics().stream()
                .filter(m -> keepTicksMeasured || !m.name().equals("ticks_measured"))
                .forEach(metrics::add);
        List<String> notes = new ArrayList<>();
        for (int i = 0; i < probes.size(); i++) {
            try {
                metrics.addAll(readings.get(i).close(startNanos, endNanos));
                notes.addAll(readings.get(i).notes());
            } catch (RuntimeException e) {
                return WindowResult.failed(probeError(probes.get(i), e));
            }
        }
        long ticks = reading.metrics().stream().filter(m -> m.name().equals("ticks_measured"))
                .mapToLong(m -> (long) m.value()).findFirst().orElse(0);
        MemoryProbe.perUnit(metrics, "tick", ticks).ifPresent(metrics::add);
        workUnits.forEach((unit, count) -> MemoryProbe.perUnit(metrics, unit, count).ifPresent(metrics::add));
        return new WindowResult(metrics, notes, null);
    }

    /** Opens every probe, in order; {@code null} if one failed, after writing the error. */
    private List<WindowReading> openProbes() {
        List<WindowReading> readings = new ArrayList<>();
        for (WindowProbe probe : probes) {
            try {
                readings.add(probe.open());
            } catch (RuntimeException e) {
                finish(List.of(), 0, probeError(probe, e));
                return null;
            }
        }
        return readings;
    }

    private static String probeError(WindowProbe probe, RuntimeException e) {
        return "could not measure " + probe.name() + ": " + e.getMessage();
    }

    /** The {@code Tick} metrics of a window, or why there are none. */
    private record TickReading(List<Metric> metrics, String error) {

        static TickReading failed(String error) {
            return new TickReading(List.of(), error);
        }
    }

    /** Reads the ticks whose end falls inside [start, end]; the window must be covered whole. */
    private TickReading readTicks(long startNanos, long endNanos) {
        try {
            TickSamples samples = ticks.read();
            long[] durations = TickWindow.select(samples, startNanos, endNanos);
            long oldest = Arrays.stream(samples.timestampsNanos()).min().orElse(Long.MIN_VALUE);
            if (oldest > startNanos) {
                // The server's buffer is full and has dropped the first ticks of the window.
                return TickReading.failed(String.format(Locale.ROOT, "the server's tick buffer does not cover the"
                        + " whole window: its oldest tick is %.1f s after the window start", (oldest - startNanos) / 1e9));
            }
            if (durations.length == 0) {
                return TickReading.failed("no ticks in the measurement window");
            }
            return new TickReading(TickSummary.metrics(durations, TICK_BUDGET_MS), null);
        } catch (TickSourceUnavailableException e) {
            return TickReading.failed("tick source unavailable: " + e.getMessage());
        } catch (RuntimeException e) {
            return TickReading.failed("unexpected error: " + e);
        }
    }

    /** Writes the result and always shuts the server down, even if writing fails. Only the first call counts. */
    private void finish(List<Metric> metrics, double measuredSeconds, String error) {
        finish(metrics, List.of(), measuredSeconds, error);
    }

    private void finish(List<Metric> metrics, List<String> notes, double measuredSeconds, String error) {
        if (!finished.compareAndSet(false, true)) {
            return;
        }
        Path output = Path.of(config.run().output());
        try {
            var result = new RunResult(RunResult.SCHEMA_VERSION, config.run().scenario().name(), hytaleVersion,
                    Runtime.version().toString(), measuredSeconds, metrics, notes, error);
            ResultWriter.writeAtomically(output, result);
        } catch (IOException | RuntimeException e) {
            // Without result.json, the orchestrator reports the run as failed and points to server.log.
            System.err.println("[benchmark-agent] could not write " + output + ": " + e);
        } finally {
            shutdown.run();
        }
    }
}
