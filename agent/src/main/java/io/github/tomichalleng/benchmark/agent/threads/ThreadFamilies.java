package io.github.tomichalleng.benchmark.agent.threads;

import java.util.List;
import java.util.Optional;

/**
 * Which family each thread belongs to, by its name as the stable server (0.7.7) gives it
 * (plan 2 design, 5.4). The world threads are left out: with players they spin-wait between
 * ticks, so their CPU time includes waiting, and their work is measured by the ticks.
 */
public final class ThreadFamilies {

    /** The families, in report order. */
    public static final List<String> FAMILIES = List.of("generation", "network", "gc", "common_pool", "other");

    private ThreadFamilies() {
    }

    /** The family of a thread, or empty for a world thread. */
    public static Optional<String> familyOf(String threadName) {
        if (threadName.startsWith("WorldThread - ")) {
            return Optional.empty();
        }
        if (threadName.matches("ChunkGenerator-\\d+-Worker-\\d+")) {
            return Optional.of("generation"); // ChunkGenerator's ChunkWorkerThreadFactory
        }
        if (threadName.startsWith("ServerWorkerGroup - ")) {
            return Optional.of("network"); // the transport's event loops (NettyUtil.getEventLoopGroup)
        }
        if (threadName.startsWith("ForkJoinPool.commonPool-worker-")) {
            // Parallel ECS systems run here, and so does any asynchronous task without its own executor.
            return Optional.of("common_pool");
        }
        if (isGarbageCollector(threadName)) {
            return Optional.of("gc");
        }
        return Optional.of("other");
    }

    /** HotSpot's collector threads, in case a JVM lists them (HotSpot itself does not). */
    private static boolean isGarbageCollector(String name) {
        return name.startsWith("GC Thread#") || name.startsWith("G1 ") || name.startsWith("ZWorker")
                || name.startsWith("Shenandoah");
    }
}
