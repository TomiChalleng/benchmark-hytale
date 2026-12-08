package io.github.tomichalleng.benchmark.agent;

import com.hypixel.hytale.metrics.metric.HistoricMetric;
import com.hypixel.hytale.server.core.universe.Universe;
import com.hypixel.hytale.server.core.universe.world.World;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Reads the tick durations the server already keeps for the default world
 * (decision 0002, Q1 and Q15): the last 5 minutes, every tick, stamped with
 * {@code System.nanoTime()} when the tick ended.
 */
public final class HytaleTickSource implements TickSource {

    /** Index of the 5-minute period of the tick metric. */
    private static final int FIVE_MINUTES = 2;
    private static final long READ_TIMEOUT_SECONDS = 10;

    @Override
    public TickSamples read() throws TickSourceUnavailableException {
        try {
            World world = Universe.get().getWorld(World.DEFAULT);
            if (world == null) {
                throw new TickSourceUnavailableException("world '" + World.DEFAULT + "' not found");
            }
            // The metric is not thread-safe: it is read on the world's own thread. World is an
            // Executor, so supplyAsync runs the lambda there. The metric object is looked up
            // now, not at boot, because the server replaces it if the TPS changes.
            return CompletableFuture.supplyAsync(() -> {
                HistoricMetric metric = world.getBufferedTickLengthMetricSet();
                return new TickSamples(metric.getTimestamps(FIVE_MINUTES), metric.getValues(FIVE_MINUTES));
            }, world).get(READ_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (TimeoutException e) {
            throw new TickSourceUnavailableException("the world thread did not answer within "
                    + READ_TIMEOUT_SECONDS + " s", e);
        } catch (ExecutionException e) {
            throw new TickSourceUnavailableException("reading the tick metric failed: " + e.getCause(), e.getCause());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new TickSourceUnavailableException("interrupted while reading the tick metric", e);
        } catch (RuntimeException | LinkageError e) {
            // A world that is stopping, or (LinkageError, for example NoSuchMethodError) an update
            // that changed this API.
            throw new TickSourceUnavailableException(TickSourceErrors.describe(e), e);
        }
    }
}
