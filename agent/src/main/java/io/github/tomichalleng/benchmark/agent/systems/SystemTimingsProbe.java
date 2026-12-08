package io.github.tomichalleng.benchmark.agent.systems;

import io.github.tomichalleng.benchmark.agent.TickSamples;
import io.github.tomichalleng.benchmark.agent.TickWindow;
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
 */
public final class SystemTimingsProbe implements WindowProbe {

    private final SystemTimings source;

    public SystemTimingsProbe(SystemTimings source) {
        this.source = source;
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
                return measure(source.read(), startNanos, endNanos, notes);
            }

            @Override
            public List<String> notes() {
                return notes;
            }
        };
    }

    private static List<Metric> measure(Map<String, TickSamples> systems, long startNanos, long endNanos,
            List<String> notes) {
        Map<String, Double> byGroup = new LinkedHashMap<>();
        SubsystemGroups.GROUPS.forEach(group -> byGroup.put(group, 0.0));
        // TreeMap: the systems in name order, so every run lists them the same way.
        Map<String, Double> bySystem = new TreeMap<>();
        TreeSet<String> unknown = new TreeSet<>();
        for (Map.Entry<String, TickSamples> system : systems.entrySet()) {
            double millis = 0;
            for (long duration : TickWindow.select(system.getValue(), startNanos, endNanos)) {
                millis += duration / 1e6;
            }
            String className = system.getKey();
            byGroup.merge(SubsystemGroups.groupOf(className), millis, Double::sum);
            bySystem.put(className, millis);
            if (!SubsystemGroups.isKnown(className)) {
                unknown.add(className);
            }
        }

        List<Metric> metrics = new ArrayList<>();
        byGroup.forEach((group, millis) -> metrics.add(
                new Metric("subsystem_" + group + "_ms", "Subsystems", "ms", Direction.LOWER_IS_BETTER, millis)));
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
