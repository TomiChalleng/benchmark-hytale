package io.github.tomichalleng.benchmark.agent.systems;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.tomichalleng.benchmark.agent.TickSamples;
import io.github.tomichalleng.benchmark.agent.probe.WindowReading;
import io.github.tomichalleng.benchmark.format.Direction;
import io.github.tomichalleng.benchmark.format.Metric;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class SystemTimingsProbeTest {

    private static final long MS = 1_000_000L;
    private static final String NPC = "com.hypixel.hytale.server.npc.systems.SteeringSystem";
    private static final String ITEMS = "com.hypixel.hytale.server.core.modules.entity.item.ItemMergeSystem";
    private static final String TRACKER = "com.hypixel.hytale.server.core.modules.entity.tracker.EntityTrackerSystems$SendPackets";

    private final Map<String, TickSamples> systems = new LinkedHashMap<>();
    /** The garbage collector's stop-the-world pauses; none unless a test says otherwise. */
    private final List<Pause> pauses = new ArrayList<>();

    /** One sample every 100 ms from 0 to 1 s; each lasts {@code ms} milliseconds. */
    private static TickSamples steady(long ms) {
        long[] times = new long[11];
        long[] durations = new long[11];
        for (int i = 0; i <= 10; i++) {
            times[i] = i * 100 * MS;
            durations[i] = ms * MS;
        }
        return new TickSamples(times, durations);
    }

    private WindowReading closed(long startNanos, long endNanos, List<Metric> out) {
        WindowReading reading = new SystemTimingsProbe(() -> systems, () -> pauses).open();
        out.addAll(reading.close(startNanos, endNanos));
        return reading;
    }

    private static double value(List<Metric> metrics, String name) {
        return metrics.stream().filter(m -> m.name().equals(name)).findFirst()
                .orElseThrow(() -> new AssertionError(name + " not in " + metrics)).value();
    }

    @Test
    void onlyTicksInsideTheWindowCount() {
        systems.put(NPC, steady(2));
        var metrics = new java.util.ArrayList<Metric>();
        closed(200 * MS, 500 * MS, metrics); // samples at 200, 300, 400 and 500 ms

        assertEquals(8, value(metrics, "subsystem_ai_ms"), 1e-9);
        assertEquals(8, value(metrics, "system_SteeringSystem_ms"), 1e-9);
    }

    @Test
    void everyGroupIsReportedInTheSubsystemsGroup() {
        systems.put(ITEMS, steady(1));
        var metrics = new java.util.ArrayList<Metric>();
        closed(0, 1_000 * MS, metrics);

        for (String group : SubsystemGroups.GROUPS) {
            Metric m = metrics.stream().filter(x -> x.name().equals("subsystem_" + group + "_ms")).findFirst().orElseThrow();
            assertEquals("Subsystems", m.group());
            assertEquals("ms", m.unit());
            assertEquals(Direction.LOWER_IS_BETTER, m.direction());
        }
        assertEquals(11, value(metrics, "subsystem_entities_ms"), 1e-9);
        assertEquals(0, value(metrics, "subsystem_ai_ms"), 1e-9);
    }

    @Test
    void everySystemIsReportedInTheSystemsGroup() {
        // Every one, not only the most expensive: which ones those are changes from run to run,
        // and a metric must be in every run of a side. The report shows the ten most expensive.
        systems.put(NPC, steady(1));
        systems.put(ITEMS, steady(0));
        systems.put(TRACKER, steady(3));
        var metrics = new java.util.ArrayList<Metric>();
        closed(0, 1_000 * MS, metrics);

        List<Metric> perSystem = metrics.stream().filter(m -> m.group().equals("Systems")).toList();
        assertEquals(List.of("system_EntityTrackerSystems.SendPackets_ms", "system_ItemMergeSystem_ms",
                "system_SteeringSystem_ms"), perSystem.stream().map(Metric::name).toList());
        assertEquals(33, value(metrics, "system_EntityTrackerSystems.SendPackets_ms"), 1e-9);
    }

    @Test
    void twoSystemsWithTheSameSimpleNameUseTheirFullNames() {
        systems.put("com.example.a.Tick", steady(1));
        systems.put("com.example.b.Tick", steady(1));
        var metrics = new java.util.ArrayList<Metric>();
        closed(0, 1_000 * MS, metrics);

        assertEquals(11, value(metrics, "system_com.example.a.Tick_ms"), 1e-9);
        assertEquals(11, value(metrics, "system_com.example.b.Tick_ms"), 1e-9);
    }

    @Test
    void anUnknownSystemGoesToOtherAndIsListed() {
        systems.put("com.example.mod.ZedSystem", steady(1));
        systems.put("com.example.mod.FooSystem", steady(2));
        systems.put(NPC, steady(1));
        var metrics = new java.util.ArrayList<Metric>();
        WindowReading reading = closed(0, 1_000 * MS, metrics);

        assertEquals(33, value(metrics, "subsystem_other_ms"), 1e-9);
        assertEquals(List.of("unclassified systems: com.example.mod.FooSystem, com.example.mod.ZedSystem"),
                reading.notes());
    }

    @Test
    void knownSystemsAddNoNote() {
        systems.put(NPC, steady(1));
        var metrics = new java.util.ArrayList<Metric>();
        assertTrue(closed(0, 1_000 * MS, metrics).notes().isEmpty());
    }

    // ---------- stop-the-world pauses are taken out of the systems they fell into ----------

    /** One sample per {@code {end ms, duration ms}}: the system ran from end - duration to end. */
    private static TickSamples samples(long[]... endAndDuration) {
        long[] times = new long[endAndDuration.length];
        long[] durations = new long[endAndDuration.length];
        for (int i = 0; i < endAndDuration.length; i++) {
            times[i] = endAndDuration[i][0] * MS;
            durations[i] = endAndDuration[i][1] * MS;
        }
        return new TickSamples(times, durations);
    }

    private static Pause pause(long startMs, long endMs) {
        return new Pause(startMs * MS, endMs * MS);
    }

    @Test
    void aPauseInsideASystemIsTakenOutOfItsTime() {
        // A collection stopped every thread while SteeringSystem ran: its 50 ms include 30 ms of pause.
        systems.put(NPC, samples(new long[] {300, 50}, new long[] {400, 50}));
        pauses.add(pause(260, 290));
        var metrics = new ArrayList<Metric>();
        closed(0, 1_000 * MS, metrics);

        assertEquals(70, value(metrics, "subsystem_ai_ms"), 1e-9);
        assertEquals(70, value(metrics, "system_SteeringSystem_ms"), 1e-9);
        assertEquals(30, value(metrics, "gc_pause_in_systems_ms"), 1e-9);
    }

    @Test
    void onlyThePartOfAPauseInsideASystemIsTakenOut() {
        systems.put(NPC, samples(new long[] {300, 50})); // ran from 250 to 300 ms
        pauses.add(pause(240, 260));
        var metrics = new ArrayList<Metric>();
        closed(0, 1_000 * MS, metrics);

        assertEquals(40, value(metrics, "subsystem_ai_ms"), 1e-9);
        assertEquals(10, value(metrics, "gc_pause_in_systems_ms"), 1e-9);
    }

    @Test
    void aPauseOverTwoSystemsIsSplitBetweenThem() {
        systems.put(NPC, samples(new long[] {270, 20}));   // 250 to 270 ms
        systems.put(ITEMS, samples(new long[] {300, 30})); // 270 to 300 ms
        pauses.add(pause(260, 280));
        var metrics = new ArrayList<Metric>();
        closed(0, 1_000 * MS, metrics);

        assertEquals(10, value(metrics, "subsystem_ai_ms"), 1e-9);
        assertEquals(20, value(metrics, "subsystem_entities_ms"), 1e-9);
        assertEquals(20, value(metrics, "gc_pause_in_systems_ms"), 1e-9);
    }

    @Test
    void aPauseOutsideEverySystemTakesNothing() {
        // Between ticks, or inside a task the world thread runs outside the systems.
        systems.put(NPC, samples(new long[] {300, 50}));
        pauses.add(pause(200, 240));
        var metrics = new ArrayList<Metric>();
        closed(0, 1_000 * MS, metrics);

        assertEquals(50, value(metrics, "subsystem_ai_ms"), 1e-9);
        assertEquals(0, value(metrics, "gc_pause_in_systems_ms"), 1e-9);
    }

    @Test
    void aPauseOfASampleOutsideTheWindowIsNotCounted() {
        // The sample that ends at 100 ms is outside [200, 1000] ms, and so is its pause.
        systems.put(NPC, samples(new long[] {100, 50}, new long[] {300, 50}));
        pauses.add(pause(60, 90));
        var metrics = new ArrayList<Metric>();
        closed(200 * MS, 1_000 * MS, metrics);

        assertEquals(50, value(metrics, "subsystem_ai_ms"), 1e-9);
        assertEquals(0, value(metrics, "gc_pause_in_systems_ms"), 1e-9);
    }

    @Test
    void theGroupTimesWithThePausesAreAlsoReportedUntilTheCalibrationComparesThem() {
        // Temporary: chunks-loading's sizing runs compare the noise of both, for its calibration note.
        systems.put(NPC, samples(new long[] {300, 50}));
        pauses.add(pause(260, 290));
        var metrics = new ArrayList<Metric>();
        closed(0, 1_000 * MS, metrics);

        assertEquals(50, value(metrics, "subsystem_ai_with_gc_ms"), 1e-9);
        for (String group : SubsystemGroups.GROUPS) {
            assertEquals("Subsystems", metrics.stream().filter(m -> m.name().equals("subsystem_" + group + "_with_gc_ms"))
                    .findFirst().orElseThrow().group());
        }
    }
}
