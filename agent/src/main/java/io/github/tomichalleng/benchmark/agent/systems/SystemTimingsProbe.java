package io.github.tomichalleng.benchmark.agent.systems;

import io.github.tomichalleng.benchmark.agent.TickSamples;
import io.github.tomichalleng.benchmark.agent.probe.WindowProbe;
import io.github.tomichalleng.benchmark.agent.probe.WindowReading;
import io.github.tomichalleng.benchmark.format.Direction;
import io.github.tomichalleng.benchmark.format.Metric;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * The time each subsystem and each system took in the window (plan 2 design, 5.3).
 *
 * <p>{@code Subsystems}: {@code subsystem_<group>_ms} for every group of {@link SubsystemGroups}.
 * {@code Systems}: {@code system_<Name>_ms} for every ticking system, never judged; the report
 * shows the ten most expensive. A system's time is the world thread's time inside it, including
 * any wait for its worker threads.
 *
 * <p>A stop-the-world pause of the garbage collector stops the world thread wherever it is, so it
 * would land in the time of whichever system was running: one pause of about 100 ms can double a
 * small group's time in one run. The part of each pause that falls inside a system's tick is taken
 * out of that system's time; the collector's cost stays measured in the {@code GC} group, and
 * {@code gc_pause_in_systems_ms} says how much was taken out. Until the calibration of
 * {@code chunks-loading} compares their noise, each group is also reported with the pauses
 * ({@code subsystem_<group>_with_gc_ms}).
 */
public final class SystemTimingsProbe implements WindowProbe {

    private final SystemTimings source;
    private final GcPauses pauses;

    public SystemTimingsProbe(SystemTimings source, GcPauses pauses) {
        this.source = source;
        this.pauses = pauses;
    }

    @Override
    public String name() {
        return "system timings";
    }

    /** A server whose API changed fails now, not after the warm-up. */
    @Override
    public void check() {
        source.read();
    }

    @Override
    public WindowReading open() {
        return new WindowReading() {
            private final List<String> notes = new ArrayList<>();

            @Override
            public List<Metric> close(long startNanos, long endNanos) {
                return measure(source.read(), pauses.recent(), startNanos, endNanos, notes);
            }

            @Override
            public List<String> notes() {
                return notes;
            }
        };
    }

    private static List<Metric> measure(Map<String, TickSamples> systems, List<Pause> pauses, long startNanos,
            long endNanos, List<String> notes) {
        Map<String, Double> byGroup = new LinkedHashMap<>();
        Map<String, Double> byGroupWithGc = new LinkedHashMap<>();
        SubsystemGroups.GROUPS.forEach(group -> {
            byGroup.put(group, 0.0);
            byGroupWithGc.put(group, 0.0);
        });
        // TreeMap: the systems in name order, so every run lists them the same way.
        Map<String, Double> bySystem = new TreeMap<>();
        TreeSet<String> unknown = new TreeSet<>();
        long pausedNanos = 0;
        for (Map.Entry<String, TickSamples> system : systems.entrySet()) {
            long nanos = 0;
            long withGcNanos = 0;
            long[] ends = system.getValue().timestampsNanos();
            long[] durations = system.getValue().durationsNanos();
            for (int i = 0; i < ends.length; i++) {
                if (ends[i] < startNanos || ends[i] > endNanos) {
                    continue; // the same ticks as TickWindow.select: those that ended inside the window
                }
                long paused = pausedNanos(pauses, ends[i] - durations[i], ends[i]);
                withGcNanos += durations[i];
                nanos += durations[i] - paused;
                pausedNanos += paused;
            }
            String className = system.getKey();
            String group = SubsystemGroups.groupOf(className);
            byGroup.merge(group, nanos / 1e6, Double::sum);
            byGroupWithGc.merge(group, withGcNanos / 1e6, Double::sum);
            bySystem.put(className, nanos / 1e6);
            if (!SubsystemGroups.isKnown(className)) {
                unknown.add(className);
            }
        }

        List<Metric> metrics = new ArrayList<>();
        byGroup.forEach((group, millis) -> metrics.add(
                new Metric("subsystem_" + group + "_ms", "Subsystems", "ms", Direction.LOWER_IS_BETTER, millis)));
        metrics.add(new Metric("gc_pause_in_systems_ms", "Subsystems", "ms", Direction.LOWER_IS_BETTER,
                pausedNanos / 1e6));
        byGroupWithGc.forEach((group, millis) -> metrics.add(new Metric("subsystem_" + group + "_with_gc_ms",
                "Subsystems", "ms", Direction.LOWER_IS_BETTER, millis)));
        Map<String, String> names = metricNames(bySystem.keySet());
        bySystem.entrySet().stream()
                .sorted(Map.Entry.comparingByKey((x, y) -> names.get(x).compareTo(names.get(y))))
                .forEach(e -> metrics.add(new Metric("system_" + names.get(e.getKey()) + "_ms", "Systems", "ms",
                        Direction.LOWER_IS_BETTER, e.getValue())));
        if (!unknown.isEmpty()) {
            notes.add("unclassified systems: " + String.join(", ", unknown));
        }
        return metrics;
    }

    /** How much of {@code [fromNanos, toNanos]} the pauses cover; at most its length, as pauses never overlap. */
    private static long pausedNanos(List<Pause> pauses, long fromNanos, long toNanos) {
        long paused = 0;
        for (Pause pause : pauses) {
            paused += pause.overlapNanos(fromNanos, toNanos);
        }
        return Math.min(paused, toNanos - fromNanos);
    }

    /**
     * The short name of each system ("Outer.Inner" for a nested class), or its full name when two
     * systems share the short one: metric names must be unique.
     */
    private static Map<String, String> metricNames(Iterable<String> classNames) {
        Map<String, Integer> uses = new HashMap<>();
        for (String className : classNames) {
            uses.merge(shortName(className), 1, Integer::sum);
        }
        Map<String, String> names = new HashMap<>();
        for (String className : classNames) {
            String shortName = shortName(className);
            names.put(className, uses.get(shortName) == 1 ? shortName : className.replace('$', '.'));
        }
        return names;
    }

    private static String shortName(String className) {
        return className.substring(className.lastIndexOf('.') + 1).replace('$', '.');
    }
}
