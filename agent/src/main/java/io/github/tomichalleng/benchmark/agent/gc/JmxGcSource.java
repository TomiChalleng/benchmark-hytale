package io.github.tomichalleng.benchmark.agent.gc;

import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.util.List;

/** Reads the collectors of the JVM the agent runs in, through Java's standard management API. */
public final class JmxGcSource implements GcSource {

    @Override
    public GcSnapshot read() {
        List<CollectorReading> readings = ManagementFactory.getGarbageCollectorMXBeans().stream()
                .map(JmxGcSource::reading)
                .toList();
        return GcSnapshot.of(readings);
    }

    private static CollectorReading reading(GarbageCollectorMXBean bean) {
        return new CollectorReading(bean.getName(), bean.getCollectionCount(), bean.getCollectionTime());
    }
}
