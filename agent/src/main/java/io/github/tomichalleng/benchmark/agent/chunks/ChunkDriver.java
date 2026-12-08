package io.github.tomichalleng.benchmark.agent.chunks;

import java.util.List;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.function.LongSupplier;

/**
 * Requests a list of chunks (to be generated or loaded) with at most {@code inFlight} requests at
 * once, and measures how long each chunk took, from its request until it was ready.
 */
public final class ChunkDriver {

    private final ChunkRequester requester;
    private final int inFlight;
    private final LongSupplier clock;
    private final String whenEmpty;

    /**
     * @param requester asks the server for each chunk
     * @param inFlight  how many chunks may be requested at once; at least 1
     * @param clock     the current time in nanoseconds ({@code System.nanoTime} in the server)
     * @param whenEmpty what a chunk that comes back empty means, ending the sentence
     *                  "chunk (x, z) ...": only the scenario knows whether it may be missing from disk
     */
    public ChunkDriver(ChunkRequester requester, int inFlight, LongSupplier clock, String whenEmpty) {
        if (inFlight < 1) {
            throw new IllegalArgumentException("inFlight must be at least 1 (is " + inFlight + ")");
        }
        this.requester = Objects.requireNonNull(requester, "requester");
        this.inFlight = inFlight;
        this.clock = Objects.requireNonNull(clock, "clock");
        this.whenEmpty = Objects.requireNonNull(whenEmpty, "whenEmpty");
    }

    /**
     * Requests every chunk once, in list order, keeping {@code inFlight} requests going.
     *
     * @return completes with each chunk's latency in nanoseconds, in list order; or fails at
     *         the first chunk that fails, naming it. No request starts after a failure.
     */
    public CompletableFuture<long[]> requestAll(List<ChunkCoord> chunks) {
        return new Requests(List.copyOf(chunks)).start();
    }

    /** One call to {@link #requestAll}. Requests complete on other threads, so its state is guarded by {@code this}. */
    private final class Requests {

        private final List<ChunkCoord> chunks;
        private final long[] latencies;
        private final CompletableFuture<long[]> done = new CompletableFuture<>();
        private int next;
        private int finished;
        /** Requests owed: one per free slot that no request has taken yet. */
        private int owed;
        /** Whether some thread is already inside {@link #requestNext()}'s loop. */
        private boolean requesting;

        Requests(List<ChunkCoord> chunks) {
            this.chunks = chunks;
            this.latencies = new long[chunks.size()];
        }

        CompletableFuture<long[]> start() {
            if (chunks.isEmpty()) {
                done.complete(latencies);
            }
            for (int i = 0; i < inFlight; i++) {
                requestNext();
            }
            return done;
        }

        /**
         * Starts one more request. A request may complete at once (a chunk already loaded) and
         * call this again from inside {@link #request(int)}; that call only adds to {@code owed},
         * and the loop below starts it. Otherwise each request would start the next one inside
         * itself, and a long list would overflow the stack.
         */
        private void requestNext() {
            synchronized (this) {
                owed++;
                if (requesting) {
                    return;
                }
                requesting = true;
            }
            while (true) {
                int index;
                synchronized (this) {
                    if (owed == 0 || done.isDone() || next == chunks.size()) {
                        requesting = false;
                        return;
                    }
                    owed--;
                    index = next++;
                }
                request(index);
            }
        }

        private void request(int index) {
            ChunkCoord chunk = chunks.get(index);
            long startNanos = clock.getAsLong();
            CompletableFuture<?> request;
            try {
                request = requester.request(chunk);
            } catch (RuntimeException | LinkageError e) {
                // LinkageError (for example NoSuchMethodError): a Hytale update changed the chunk API.
                fail(chunk, "could not be requested: " + e, e);
                return;
            }
            request.whenComplete((value, error) -> finished(index, startNanos, value, error));
        }

        private void finished(int index, long startNanos, Object value, Throwable error) {
            long endNanos = clock.getAsLong();
            ChunkCoord chunk = chunks.get(index);
            if (error != null) {
                Throwable cause = error instanceof CompletionException && error.getCause() != null ? error.getCause() : error;
                fail(chunk, "failed: " + cause, cause);
                return;
            }
            if (value == null) {
                fail(chunk, whenEmpty, null);
                return;
            }
            boolean all;
            synchronized (this) {
                latencies[index] = endNanos - startNanos;
                finished++;
                all = finished == chunks.size();
            }
            if (all) {
                done.complete(latencies);
            } else {
                requestNext();
            }
        }

        private void fail(ChunkCoord chunk, String what, Throwable cause) {
            done.completeExceptionally(new IllegalStateException("chunk " + chunk + " " + what, cause));
        }
    }
}
