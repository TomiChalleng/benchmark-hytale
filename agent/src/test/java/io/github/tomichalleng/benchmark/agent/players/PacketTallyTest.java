package io.github.tomichalleng.benchmark.agent.players;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.tomichalleng.benchmark.format.Direction;
import io.github.tomichalleng.benchmark.format.Metric;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

class PacketTallyTest {

    private static Map<String, Double> values(List<Metric> metrics) {
        return metrics.stream().collect(Collectors.toMap(Metric::name, Metric::value));
    }

    @Test
    void totalsAddUpEveryType() {
        var tally = new PacketTally(List.of("SetChunk", "EntityUpdates"));
        var start = tally.snapshot();
        tally.add("SetChunk", 1000, 300);
        tally.add("SetChunk", 2000, 500);
        tally.add("EntityUpdates", 40, 48);

        Map<String, Double> v = values(PacketTally.metrics(start, tally.snapshot()));

        assertEquals(3, v.get("packets_total"));
        assertEquals(3040, v.get("bytes_before_total"));
        assertEquals(848, v.get("bytes_wire_total"));
        assertEquals(2, v.get("packets_SetChunk"));
        assertEquals(3000, v.get("bytes_before_SetChunk"));
        assertEquals(800, v.get("bytes_after_SetChunk"));
    }

    @Test
    void onlyTheWindowCounts() {
        var tally = new PacketTally(List.of("SetChunk"));
        tally.add("SetChunk", 1000, 300); // during the join and the warm-up
        var start = tally.snapshot();
        tally.add("SetChunk", 2000, 500);
        var end = tally.snapshot();
        tally.add("SetChunk", 4000, 900); // while leaving

        Map<String, Double> v = values(PacketTally.metrics(start, end));

        assertEquals(1, v.get("packets_SetChunk"));
        assertEquals(2000, v.get("bytes_before_SetChunk"));
        assertEquals(500, v.get("bytes_wire_total"));
    }

    @Test
    void everyKnownTypeIsReportedEvenWithoutPackets() {
        // Every run must report the same metrics, or the comparison refuses them; a rare packet
        // type would otherwise appear in some runs only.
        var tally = new PacketTally(List.of("SetChunk", "ServerMessage"));
        var start = tally.snapshot();
        tally.add("SetChunk", 1000, 300);

        Map<String, Double> v = values(PacketTally.metrics(start, tally.snapshot()));

        assertEquals(0, v.get("packets_ServerMessage"));
        assertEquals(0, v.get("bytes_before_ServerMessage"));
        assertEquals(0, v.get("bytes_after_ServerMessage"));
    }

    @Test
    void totalsComeFirstThenTypesSortedByName() {
        var tally = new PacketTally(List.of("SetChunk", "EntityUpdates"));

        List<String> names = PacketTally.metrics(tally.snapshot(), tally.snapshot()).stream().map(Metric::name).toList();

        assertEquals(List.of("packets_total", "bytes_before_total", "bytes_wire_total",
                "packets_EntityUpdates", "bytes_before_EntityUpdates", "bytes_after_EntityUpdates",
                "packets_SetChunk", "bytes_before_SetChunk", "bytes_after_SetChunk"), names);
    }

    @Test
    void totalsAreInTheNetworkGroupTypesInPacketsAndLowerIsBetter() {
        // Sending fewer bytes for the same work is better; whether the work is the same is the
        // orchestrator's check (plan 2 design, 5.8). The types have a group of their own, which
        // the report trims as it trims the systems: there are about 200 of them.
        var tally = new PacketTally(List.of("SetChunk"));

        Map<String, Metric> byName = PacketTally.metrics(tally.snapshot(), tally.snapshot()).stream()
                .collect(Collectors.toMap(Metric::name, Function.identity()));

        List.of("packets_total", "bytes_before_total", "bytes_wire_total")
                .forEach(name -> assertEquals("Network", byName.get(name).group(), name));
        List.of("packets_SetChunk", "bytes_before_SetChunk", "bytes_after_SetChunk")
                .forEach(name -> assertEquals("Packets", byName.get(name).group(), name));
        byName.values().forEach(m -> assertEquals(Direction.LOWER_IS_BETTER, m.direction(), m.name()));
        assertEquals("packets", byName.get("packets_total").unit());
        assertEquals("bytes", byName.get("bytes_wire_total").unit());
    }
}
