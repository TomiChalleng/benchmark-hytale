package io.github.tomichalleng.benchmark.agent;

import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.metrics.metric.HistoricMetric;
import com.hypixel.hytale.server.core.universe.Universe;
import com.hypixel.hytale.server.core.universe.world.World;
import io.github.tomichalleng.benchmark.agent.systems.SystemTimings;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Reads the time per tick the server already keeps for every ticking system of the default
 * world's two stores, entities and chunks ({@code Store.getSystemMetrics()}, matched by index with
 * {@code getRegistry().getData().getSystem(i)}): the last 5 minutes, stamped with
 * {@code System.nanoTime()} when the system's tick ended, as for the ticks.
 */
public final class HytaleSystemTimings implements SystemTimings {

    /** Index of the 5-minute period of each system's metric. */
    private static final int FIVE_MINUTES = 2;
    private static final long READ_TIMEOUT_SECONDS = 10;

    @Override
    public Map<String, TickSamples> read() {
        World world;
        try {
            world = Universe.get().getWorld(World.DEFAULT);
        } catch (RuntimeException | LinkageError e) {
            throw new IllegalStateException(TickSourceErrors.describe(e), e);
        }
        if (world == null) {
            throw new IllegalStateException("world '" + World.DEFAULT + "' not found");
        }
        try {
            // The metrics are not thread-safe: they are read on the world's own thread.
            return CompletableFuture.supplyAsync(() -> {
                Map<String, TickSamples> systems = new HashMap<>();
                add(systems, world.getEntityStore().getStore());
                add(systems, world.getChunkStore().getStore());
                return systems;
            }, world).get(READ_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (TimeoutException e) {
            throw new IllegalStateException("the world thread did not answer within " + READ_TIMEOUT_SECONDS + " s", e);
        } catch (ExecutionException e) {
            throw new IllegalStateException("reading the system metrics failed: " + e.getCause(), e.getCause());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("interrupted while reading the system metrics", e);
        } catch (RuntimeException | LinkageError e) {
            // A world that is stopping, or (LinkageError, for example NoSuchMethodError) an update
            // that changed this API.
            throw new IllegalStateException(TickSourceErrors.describe(e), e);
        }
    }

    /** Adds the ticking systems of one store; a system class in both stores gets both sets of samples. */
    private static void add(Map<String, TickSamples> systems, Store<?> store) {
        HistoricMetric[] metrics = store.getSystemMetrics();
        var data = store.getRegistry().getData();
        int count = Math.min(metrics.length, data.getSystemSize());
        for (int i = 0; i < count; i++) {
            if (metrics[i] == null) {
                continue; // not a ticking system
            }
            String name = data.getSystem(i).getClass().getName();
            var samples = new TickSamples(metrics[i].getTimestamps(FIVE_MINUTES), metrics[i].getValues(FIVE_MINUTES));
            systems.merge(name, samples, HytaleSystemTimings::concatenate);
        }
    }

    private static TickSamples concatenate(TickSamples a, TickSamples b) {
        return new TickSamples(concatenate(a.timestampsNanos(), b.timestampsNanos()),
                concatenate(a.durationsNanos(), b.durationsNanos()));
    }

    private static long[] concatenate(long[] a, long[] b) {
        long[] both = java.util.Arrays.copyOf(a, a.length + b.length);
        System.arraycopy(b, 0, both, a.length, b.length);
        return both;
    }
}
