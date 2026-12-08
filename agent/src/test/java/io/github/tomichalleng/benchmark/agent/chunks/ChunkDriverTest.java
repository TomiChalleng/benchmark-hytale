package io.github.tomichalleng.benchmark.agent.chunks;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

/**
 * Generating a list of chunks with at most {@code inFlight} requests at once. The requests
 * are completed by hand ({@link ManualRequester}) and time is a fake clock, so the tests
 * decide the order in which chunks finish.
 */
class ChunkDriverTest {

    private static final long MILLISECOND = 1_000_000L;

    private static final ChunkCoord A = new ChunkCoord(0, 0);
    private static final ChunkCoord B = new ChunkCoord(1, 0);
    private static final ChunkCoord C = new ChunkCoord(1, 1);

    private long now;

    /** What an empty answer means, as the scenario explains it. */
    private static final String EMPTY = "is not in the reference world";

    private ChunkDriver driver(ChunkRequester requester, int inFlight) {
        return new ChunkDriver(requester, inFlight, () -> now, EMPTY);
    }

    @Test
    void driverRespectsInFlight() {
        List<ChunkCoord> chunks = ChunkSet.spiral(0, 0, 2); // 25 chunks
        var requester = new ManualRequester();

        CompletableFuture<long[]> done = driver(requester, 3).requestAll(chunks);

        assertEquals(3, requester.requested.size(), "the first 3 are requested at once");
        while (!requester.pending.isEmpty()) {
            requester.completeOldest();
        }
        assertTrue(done.isDone());
        assertEquals(chunks, requester.requested, "every chunk once, in list order");
        assertEquals(3, requester.maxPending, "never more than 3 at once, and 3 when there is work");
    }

    @Test
    void latenciesAreInListOrder() throws Exception {
        var requester = new ManualRequester();
        CompletableFuture<long[]> done = driver(requester, 2).requestAll(List.of(A, B, C)); // A and B at t = 0

        now = 5 * MILLISECOND;
        requester.complete(B); // B took 5 ms; C is requested now
        now = 7 * MILLISECOND;
        requester.complete(A); // A took 7 ms
        now = 20 * MILLISECOND;
        requester.complete(C); // C took 15 ms

        assertArrayEquals(new long[] {7 * MILLISECOND, 5 * MILLISECOND, 15 * MILLISECOND}, done.get());
    }

    @Test
    void driverFailsIfAChunkFails() {
        var failing = new ChunkCoord(3, -4);
        var requester = new ManualRequester();
        CompletableFuture<long[]> done = driver(requester, 2).requestAll(List.of(A, failing, B, C));

        requester.fail(failing, new IllegalStateException("generator crashed"));

        String message = done.exceptionNow().getMessage();
        assertTrue(message.contains("(3, -4)"), message);
        assertTrue(message.contains("generator crashed"), message);
        requester.complete(A);
        assertEquals(List.of(A, failing), requester.requested, "nothing is requested after a failure");
    }

    @Test
    void aChunkThatCompletesWithNothingFailsWithTheCallersExplanation() {
        // The server completes the request with null when it is shutting down, or, when it may not
        // generate, when the chunk is not on disk: only the scenario knows which explanation fits.
        var requester = new ManualRequester();
        CompletableFuture<long[]> done = driver(requester, 2).requestAll(List.of(A, B));

        requester.completeWithNothing(B);

        String message = done.exceptionNow().getMessage();
        assertTrue(message.contains("(1, 0)") && message.contains(EMPTY), message);
    }

    @Test
    void aRequesterThatThrowsFailsTheGeneration() {
        // For example, a Hytale update removed the method the requester calls.
        ChunkRequester broken = c -> {
            throw new NoSuchMethodError("getChunkReferenceAsync");
        };

        CompletableFuture<long[]> done = driver(broken, 2).requestAll(List.of(A, B));

        String message = done.exceptionNow().getMessage();
        assertTrue(message.contains("(0, 0)"), message);
        assertTrue(message.contains("getChunkReferenceAsync"), message);
    }

    @Test
    void inFlightMustBePositive() {
        var e = assertThrows(IllegalArgumentException.class, () -> driver(new ManualRequester(), 0));
        assertTrue(e.getMessage().contains("inFlight"), e.getMessage());
    }

    @Test
    void requestsThatAnswerAtOnceDoNotPileUpOnTheStack() throws Exception {
        // The server answers at once for a chunk that is already loaded. Each answer must not
        // start the next request inside itself, or a long list overflows the stack.
        ChunkRequester loaded = CompletableFuture::completedFuture;
        List<ChunkCoord> chunks = ChunkSet.spiral(0, 0, 150); // 90,601 chunks

        long[] latencies = driver(loaded, 1).requestAll(chunks).get(30, TimeUnit.SECONDS);

        assertEquals(90_601, latencies.length);
    }

    @Test
    void worksWhenChunksCompleteOnOtherThreads() throws Exception {
        // In the server, requests complete on the world thread, not on the thread that started them.
        ExecutorService threads = Executors.newFixedThreadPool(4);
        try {
            var atOnce = new AtomicInteger();
            var maxAtOnce = new AtomicInteger();
            ChunkRequester async = c -> {
                maxAtOnce.accumulateAndGet(atOnce.incrementAndGet(), Math::max);
                return CompletableFuture.supplyAsync(() -> {
                    sleepMicros(ThreadLocalRandom.current().nextInt(200));
                    atOnce.decrementAndGet();
                    return c;
                }, threads);
            };
            List<ChunkCoord> chunks = ChunkSet.spiral(0, 0, 8); // 289 chunks

            long[] latencies = new ChunkDriver(async, 8, System::nanoTime, EMPTY).requestAll(chunks).get(30, TimeUnit.SECONDS);

            assertEquals(289, latencies.length);
            assertTrue(maxAtOnce.get() <= 8, "at most 8 at once, saw " + maxAtOnce.get());
            for (long latency : latencies) {
                assertTrue(latency >= 0, "negative latency " + latency);
            }
        } finally {
            threads.shutdownNow();
        }
    }

    private static void sleepMicros(int micros) {
        try {
            TimeUnit.MICROSECONDS.sleep(micros);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /** Hands out futures that the test completes by hand, and remembers what was asked. */
    private static final class ManualRequester implements ChunkRequester {

        final List<ChunkCoord> requested = new ArrayList<>();
        final Map<ChunkCoord, CompletableFuture<Object>> pending = new LinkedHashMap<>();
        int maxPending;

        @Override
        public CompletableFuture<?> request(ChunkCoord c) {
            assertFalse(pending.containsKey(c), c + " requested twice");
            var future = new CompletableFuture<Object>();
            requested.add(c);
            pending.put(c, future);
            maxPending = Math.max(maxPending, pending.size());
            return future;
        }

        // Each one removes the request before completing it: completing it may start the next request.

        void complete(ChunkCoord c) {
            pending.remove(c).complete("chunk " + c);
        }

        void completeWithNothing(ChunkCoord c) {
            pending.remove(c).complete(null);
        }

        void fail(ChunkCoord c, Throwable cause) {
            pending.remove(c).completeExceptionally(cause);
        }

        void completeOldest() {
            complete(pending.keySet().iterator().next());
        }
    }
}
