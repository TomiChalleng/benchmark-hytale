package io.github.tomichalleng.benchmark.agent.systems;

import com.sun.management.GarbageCollectionNotificationInfo;
import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import javax.management.NotificationEmitter;
import javax.management.openmbean.CompositeData;

/**
 * The stop-the-world pauses of the JVM the agent runs in, from the collectors' notifications, on
 * {@code System.nanoTime}, the clock of the server's tick and system timings ({@link GcClock}: about
 * 1 ms either way, against pauses of tens or hundreds of milliseconds). A notification arrives on
 * another thread after its pause, so a pause in the last moment of a window may be read too late.
 */
public final class JmxGcPauses implements GcPauses {

    /** Far more than a 5-minute window holds (a heavy run has about one pause a second). */
    private static final int KEPT = 10_000;

    /** A pause as the collectors give it, in milliseconds on their own clock. */
    private record Reported(long startMillis, long endMillis) {
    }

    private final GcClock clock = new GcClock();
    private final Deque<Reported> pauses = new ArrayDeque<>();

    /** Starts listening to every collector that stops the world. */
    public JmxGcPauses() {
        for (GarbageCollectorMXBean collector : ManagementFactory.getGarbageCollectorMXBeans()) {
            if (!isStopTheWorld(collector.getName()) || !(collector instanceof NotificationEmitter emitter)) {
                continue;
            }
            emitter.addNotificationListener((notification, handback) -> {
                long arrivedNanos = System.nanoTime();
                if (notification.getType().equals(GarbageCollectionNotificationInfo.GARBAGE_COLLECTION_NOTIFICATION)) {
                    var info = GarbageCollectionNotificationInfo.from((CompositeData) notification.getUserData()).getGcInfo();
                    clock.observed(info.getEndTime(), arrivedNanos);
                    add(new Reported(info.getStartTime(), info.getEndTime()));
                }
            }, null, null);
        }
    }

    /**
     * G1, the default, reports only pauses, its concurrent collector included (as "end of concurrent
     * GC pause"); ZGC and Shenandoah report their concurrent cycles in a collector of their own.
     */
    static boolean isStopTheWorld(String collectorName) {
        return !collectorName.endsWith(" Cycles");
    }

    private synchronized void add(Reported pause) {
        if (pauses.size() == KEPT) {
            pauses.removeFirst();
        }
        pauses.addLast(pause);
    }

    /** Placed with the clock as it is now, the best it has been: every notification so far sets it. */
    @Override
    public synchronized List<Pause> recent() {
        return pauses.stream()
                .map(p -> new Pause(clock.toNanos(p.startMillis()), clock.toNanos(p.endMillis())))
                .toList();
    }
}
