package io.github.tomichalleng.benchmark.spike;

import com.hypixel.hytale.metrics.metric.HistoricMetric;
import com.hypixel.hytale.protocol.Position;
import com.hypixel.hytale.protocol.ProtocolSettings;
import com.hypixel.hytale.server.core.auth.PlayerAuthentication;
import com.hypixel.hytale.server.core.io.ProtocolVersion;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.Universe;
import com.hypixel.hytale.server.core.universe.world.World;
import java.io.IOException;
import java.lang.reflect.Method;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/**
 * The spike's script, run once the server has booted. Each phase records the ticks, the
 * chunks generated, the packets sent to the fake players and what the world looks like;
 * everything goes to spike-report.txt in the server's working directory.
 *
 * <p>System properties: {@code spike.players} (default 10), {@code spike.speed} in blocks
 * per second (default 20), {@code spike.viewRadius} in chunks (default 6), {@code spike.address}
 * ({@code remote}, the default, or {@code local}: the server sends chunks faster to a local client).
 */
final class SpikeRun implements Runnable {

    private static final int FIVE_MINUTES = 2; // index of the 5-minute period of the tick metric (decision 0002, Q1)

    private final int players = Integer.getInteger("spike.players", 10);
    private final double speed = Double.parseDouble(System.getProperty("spike.speed", "20"));
    private final int viewRadius = Integer.getInteger("spike.viewRadius", 6);
    private final String addressKind = System.getProperty("spike.address", "remote");

    private final List<String> report = new ArrayList<>();
    private final PacketCounter packets = new PacketCounter();
    private final List<FakeClient> clients = new ArrayList<>();
    private final List<PlayerRef> refs = new ArrayList<>();
    private final Runnable shutdown;

    SpikeRun(Runnable shutdown) {
        this.shutdown = shutdown;
    }

    @Override
    public void run() {
        try {
            script();
        } catch (Throwable t) {
            line("SPIKE FAILED: " + t);
            for (StackTraceElement e : t.getStackTrace()) {
                line("    at " + e);
            }
            for (Throwable cause = t.getCause(); cause != null; cause = cause.getCause()) {
                line("  caused by: " + cause);
            }
            for (FakeClient client : clients) {
                line("client " + client.name + " events: " + client.events);
            }
            try {
                line("packets sent to the fake players so far: " + packets.drain());
            } catch (RuntimeException e) {
                line("packets: " + e);
            }
        } finally {
            write();
            shutdown.run();
        }
    }

    private void script() throws Exception {
        World world = Universe.get().getWorld(World.DEFAULT);
        line("settings: players=" + players + ", speed=" + speed + " blocks/s, viewRadius=" + viewRadius
                + " chunks, address=" + addressKind + ", protocol crc " + ProtocolSettings.PROTOCOL_CRC);

        phase(world, "0 no players", 20, () -> { });

        long joinStart = System.nanoTime();
        add(world, 0);
        line("join of player 0 took " + (System.nanoTime() - joinStart) / 1_000_000 + " ms");
        waitUntil(() -> clients.get(0).gameplayReady() && clients.get(0).position() != null, 30, "player 0 ready");
        phase(world, "1 one player standing", 20, () -> { });

        phase(world, "2 one player flying", 60, () -> clients.get(0).startMoving(0, speed, 40));

        long joinMany = System.nanoTime();
        for (int i = 1; i < players; i++) {
            add(world, i);
        }
        line("join of players 1-" + (players - 1) + " took " + (System.nanoTime() - joinMany) / 1_000_000 + " ms");
        for (int i = 1; i < players; i++) {
            FakeClient client = clients.get(i);
            waitUntil(() -> client.gameplayReady() && client.position() != null, 30, client.name + " ready");
        }
        phase(world, "3 " + players + " players flying apart", 60, () -> {
            for (int i = 1; i < players; i++) {
                clients.get(i).startMoving(2 * Math.PI * i / players, speed, 40);
            }
        });

        for (int i = 0; i < clients.size(); i++) {
            line("player " + i + ": client position " + describe(clients.get(i).position())
                    + ", server position " + refs.get(i).getTransform().getPosition()
                    + ", max chunk sections per second " + refs.get(i).getChunkTracker().getMaxSectionsPerSecond()
                    + ", events " + clients.get(i).events);
        }

        for (PlayerRef ref : refs) {
            Universe.get().removePlayer(ref);
        }
        waitUntil(() -> onWorld(world, world::getPlayerCount) == 0, 20, "players removed");
        clients.forEach(FakeClient::close);
        phase(world, "4 players removed", 10, () -> { });
    }

    private void add(World world, int index) throws Exception {
        InetSocketAddress address = addressKind.equals("local")
                ? new InetSocketAddress(InetAddress.getLoopbackAddress(), 40000 + index)
                // TEST-NET-3 (RFC 5737): neither local nor LAN, so the server treats it as a player on the internet.
                : new InetSocketAddress(InetAddress.getByName("203.0.113.10"), 40000 + index);
        FakeClient client = new FakeClient("bench-" + index, address, packets);
        clients.add(client);
        PlayerAuthentication auth = new PlayerAuthentication(UUID.nameUUIDFromBytes(("bench-" + index).getBytes()),
                "bench-" + index);
        PlayerRef ref = Universe.get()
                .addPlayer(client, "en-US", new ProtocolVersion(ProtocolSettings.PROTOCOL_CRC), auth, viewRadius)
                .get(60, TimeUnit.SECONDS);
        if (ref == null) {
            throw new IllegalStateException("addPlayer returned null for bench-" + index + "; events " + client.events);
        }
        refs.add(ref);
        client.readyForGameplay();
    }

    /** Runs {@code start}, waits {@code seconds}, then records what happened during that time. */
    private void phase(World world, String name, int seconds, Runnable start) throws Exception {
        int generatedBefore = world.getChunkStore().getTotalGeneratedChunksCount();
        int loadedBefore = world.getChunkStore().getTotalLoadedChunksCount();
        packets.drain();
        long from = System.nanoTime();
        start.run();
        Thread.sleep(seconds * 1000L);
        long to = System.nanoTime();

        line("");
        line("== phase " + name + " (" + seconds + " s)");
        line("ticks: " + ticks(world, from, to));
        line("chunks generated: " + (world.getChunkStore().getTotalGeneratedChunksCount() - generatedBefore)
                + ", loaded count change: " + (world.getChunkStore().getTotalLoadedChunksCount() - loadedBefore));
        line("players in world: " + onWorld(world, world::getPlayerCount)
                + ", entities in world: " + onWorld(world, () -> world.getEntityStore().getStore().getEntityCount())
                + ", world idle: " + idle(world));
        Map<String, String> sent = packets.drain();
        line("packets sent to the fake players: " + (sent.isEmpty() ? "none" : ""));
        sent.forEach((type, what) -> line("    " + type + ": " + what));
    }

    /** Mean, p50, p95, max and count of the ticks that ended inside [from, to]. */
    private String ticks(World world, long from, long to) throws Exception {
        long[] durations = onWorld(world, () -> {
            HistoricMetric metric = world.getBufferedTickLengthMetricSet();
            long[] times = metric.getTimestamps(FIVE_MINUTES);
            long[] values = metric.getValues(FIVE_MINUTES);
            return java.util.stream.IntStream.range(0, times.length)
                    .filter(i -> times[i] >= from && times[i] <= to)
                    .mapToLong(i -> values[i])
                    .toArray();
        });
        if (durations.length == 0) {
            return "none";
        }
        long[] sorted = durations.clone();
        Arrays.sort(sorted);
        double mean = Arrays.stream(sorted).average().orElse(0) / 1e6;
        return String.format(Locale.ROOT, "%d ticks, mean %.2f ms, p50 %.2f ms, p95 %.2f ms, max %.2f ms",
                sorted.length, mean, rank(sorted, 50), rank(sorted, 95), sorted[sorted.length - 1] / 1e6);
    }

    private static double rank(long[] sorted, double p) {
        int index = (int) Math.ceil(p * sorted.length / 100) - 1;
        return sorted[Math.max(index, 0)] / 1e6;
    }

    /** World.isIdle() is protected; read it by reflection, for the spike only. */
    private static String idle(World world) {
        try {
            Method method = World.class.getDeclaredMethod("isIdle");
            method.setAccessible(true);
            return String.valueOf(onWorld(world, () -> {
                try {
                    return method.invoke(world);
                } catch (ReflectiveOperationException e) {
                    return "unknown (" + e + ")";
                }
            }));
        } catch (Exception e) {
            return "unknown (" + e + ")";
        }
    }

    private interface Check {
        boolean ok() throws Exception;
    }

    private void waitUntil(Check check, int seconds, String what) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(seconds);
        while (System.nanoTime() < deadline) {
            if (check.ok()) {
                line(what + ": yes");
                return;
            }
            Thread.sleep(100);
        }
        throw new IllegalStateException(what + ": not within " + seconds + " s; events "
                + clients.stream().map(c -> c.name + "=" + c.events).toList());
    }

    private interface WorldTask<T> {
        T call() throws Exception;
    }

    /** Runs a read on the world's thread, where the world's data may be read. */
    private static <T> T onWorld(World world, WorldTask<T> task) throws Exception {
        return CompletableFuture.supplyAsync(() -> {
            try {
                return task.call();
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        }, world).get(10, TimeUnit.SECONDS);
    }

    private static String describe(Position p) {
        return p == null ? "none" : String.format(Locale.ROOT, "%.1f, %.1f, %.1f", p.x, p.y, p.z);
    }

    private void line(String text) {
        report.add(text);
        System.out.println("[spike] " + text);
    }

    private void write() {
        try {
            Files.write(Path.of("spike-report.txt"), report);
        } catch (IOException e) {
            System.out.println("[spike] could not write spike-report.txt: " + e);
        }
    }
}
