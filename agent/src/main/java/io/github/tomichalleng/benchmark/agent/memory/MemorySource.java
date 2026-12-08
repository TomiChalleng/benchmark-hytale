package io.github.tomichalleng.benchmark.agent.memory;

import java.util.function.LongConsumer;

/** Where the memory numbers are read from: the JVM in production, a fake in the tests. */
public interface MemorySource {

    /** Bytes allocated by every thread since the JVM started. */
    long totalAllocatedBytes();

    /** Bytes of heap in use now, garbage included. */
    long heapUsedBytes();

    /** Calls {@code heapAfterBytes} with the heap in use after each garbage collection, from then on. */
    void onCollection(LongConsumer heapAfterBytes);
}
