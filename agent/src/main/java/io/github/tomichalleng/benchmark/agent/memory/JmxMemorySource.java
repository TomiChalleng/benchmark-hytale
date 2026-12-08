package io.github.tomichalleng.benchmark.agent.memory;

import com.sun.management.GarbageCollectionNotificationInfo;
import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.lang.management.MemoryPoolMXBean;
import java.lang.management.MemoryType;
import java.lang.management.MemoryUsage;
import java.util.Map;
import java.util.Set;
import java.util.function.LongConsumer;
import java.util.stream.Collectors;
import javax.management.NotificationEmitter;
import javax.management.openmbean.CompositeData;

/**
 * Memory numbers from the JVM's MXBeans, as JMH's {@code -prof gc} reads them: allocation from
 * {@code com.sun.management.ThreadMXBean.getTotalThreadAllocatedBytes}, the heap after each
 * collection from the collectors' notifications.
 */
public final class JmxMemorySource implements MemorySource {

    private final com.sun.management.ThreadMXBean threads =
            (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();

    /** Turns on allocation measurement, if it is off; {@link #totalAllocatedBytes} says if it cannot. */
    public JmxMemorySource() {
        if (threads.isThreadAllocatedMemorySupported() && !threads.isThreadAllocatedMemoryEnabled()) {
            threads.setThreadAllocatedMemoryEnabled(true);
        }
    }

    /** @throws IllegalStateException if this JVM cannot measure allocation */
    @Override
    public long totalAllocatedBytes() {
        long bytes = threads.getTotalThreadAllocatedBytes();
        if (bytes < 0) {
            throw new IllegalStateException("this JVM cannot measure the memory its threads allocate");
        }
        return bytes;
    }

    @Override
    public long heapUsedBytes() {
        return ManagementFactory.getMemoryMXBean().getHeapMemoryUsage().getUsed();
    }

    @Override
    public void onCollection(LongConsumer heapAfterBytes) {
        Set<String> heapPools = ManagementFactory.getMemoryPoolMXBeans().stream()
                .filter(pool -> pool.getType() == MemoryType.HEAP)
                .map(MemoryPoolMXBean::getName)
                .collect(Collectors.toSet());
        for (GarbageCollectorMXBean collector : ManagementFactory.getGarbageCollectorMXBeans()) {
            if (!(collector instanceof NotificationEmitter emitter)) {
                continue;
            }
            emitter.addNotificationListener((notification, handback) -> {
                if (!notification.getType().equals(GarbageCollectionNotificationInfo.GARBAGE_COLLECTION_NOTIFICATION)) {
                    return;
                }
                var info = GarbageCollectionNotificationInfo.from((CompositeData) notification.getUserData());
                heapAfterBytes.accept(heapAfter(info.getGcInfo().getMemoryUsageAfterGc(), heapPools));
            }, null, null);
        }
    }

    private static long heapAfter(Map<String, MemoryUsage> afterByPool, Set<String> heapPools) {
        long used = 0;
        for (Map.Entry<String, MemoryUsage> pool : afterByPool.entrySet()) {
            if (heapPools.contains(pool.getKey())) {
                used += pool.getValue().getUsed();
            }
        }
        return used;
    }
}
