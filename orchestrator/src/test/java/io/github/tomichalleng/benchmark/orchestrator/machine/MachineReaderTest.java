package io.github.tomichalleng.benchmark.orchestrator.machine;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.tomichalleng.benchmark.format.MachineConditions;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Reads the machine's state from Linux's /sys and /proc files (here, fake ones). */
class MachineReaderTest {

    @TempDir
    Path temp;

    @Test
    void readsModelAndGovernor() throws Exception {
        MachineReader reader = new FakeSystem(temp).typicalLaptop().reader();
        assertEquals(Optional.of("11th Gen Intel(R) Core(TM) i5-11400H @ 2.70GHz"), reader.cpuModel());
        assertEquals(Optional.of("performance"), reader.governor());
    }

    @Test
    void frequenciesAreConvertedFromKhzToMhz() throws Exception {
        MachineReader reader = new FakeSystem(temp).typicalLaptop().reader();
        assertEquals(OptionalDouble.of(4000.0), reader.meanFrequencyMhz());
        assertEquals(OptionalDouble.of(2700.0), reader.baseFrequencyMhz());
    }

    @Test
    void temperatureComesFromTheCpuSensorOnly() throws Exception {
        // hwmon0 (99 °C) is another sensor; the CPU one is the one called "coretemp".
        MachineReader reader = new FakeSystem(temp).typicalLaptop().reader();
        assertEquals(OptionalDouble.of(55.0), reader.temperatureC());
    }

    @Test
    void acPowerComesFromTheMainsSupply() throws Exception {
        FakeSystem system = new FakeSystem(temp).typicalLaptop();
        assertEquals(Optional.of(true), system.reader().onAcPower());
        system.write(system.sys, "class/power_supply/ACAD/online", "0\n");
        assertEquals(Optional.of(false), system.reader().onAcPower());
    }

    @Test
    void missingFilesDoNotFail() throws Exception {
        // For example, a desktop PC has no power supply entries, and a VM may have no sensors.
        MachineReader reader = new FakeSystem(temp).reader();
        assertEquals(Optional.empty(), reader.cpuModel());
        assertEquals(Optional.empty(), reader.governor());
        assertEquals(OptionalDouble.empty(), reader.meanFrequencyMhz());
        assertEquals(OptionalDouble.empty(), reader.baseFrequencyMhz());
        assertEquals(OptionalDouble.empty(), reader.temperatureC());
        assertEquals(Optional.empty(), reader.onAcPower());
    }

    @Test
    void samplerSummarizesTheRun() throws Exception {
        MachineReader reader = new FakeSystem(temp).typicalLaptop().reader();
        MachineConditions conditions;
        try (MachineSampler sampler = MachineSampler.start(reader, Duration.ofMillis(20))) {
            Thread.sleep(200);
            conditions = sampler.finish();
        }
        assertEquals(new MachineConditions("11th Gen Intel(R) Core(TM) i5-11400H @ 2.70GHz", "performance",
                4000.0, 2700.0, 55.0, true, List.of()), conditions);
    }

    @Test
    void samplerTakesAtLeastOneSample() throws Exception {
        MachineReader reader = new FakeSystem(temp).typicalLaptop().reader();
        try (MachineSampler sampler = MachineSampler.start(reader, Duration.ofSeconds(10))) {
            assertTrue(sampler.finish().meanFrequencyMhz() != null);
        }
    }
}
