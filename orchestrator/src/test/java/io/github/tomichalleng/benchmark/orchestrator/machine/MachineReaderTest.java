package io.github.tomichalleng.benchmark.orchestrator.machine;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.tomichalleng.benchmark.format.MachineConditions;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.OptionalLong;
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
    void turboBoostComesFromIntelPstate() throws Exception {
        FakeSystem system = new FakeSystem(temp).typicalLaptop();
        assertEquals(Optional.of(false), system.reader().turboBoost()); // no_turbo = 1
        system.write(system.sys, "devices/system/cpu/intel_pstate/no_turbo", "0\n");
        assertEquals(Optional.of(true), system.reader().turboBoost());
    }

    @Test
    void turboBoostComesFromTheGenericBoostFileWithoutIntelPstate() throws Exception {
        // For example AMD CPUs with acpi-cpufreq; here 1 means boost on.
        FakeSystem system = new FakeSystem(temp).write(temp.resolve("sys"), "devices/system/cpu/cpufreq/boost", "1\n");
        assertEquals(Optional.of(true), system.reader().turboBoost());
        system.write(system.sys, "devices/system/cpu/cpufreq/boost", "0\n");
        assertEquals(Optional.of(false), system.reader().turboBoost());
    }

    @Test
    void anUnexpectedTurboBoostValueIsUnknown() throws Exception {
        // The kernel writes 0 or 1; anything else is not guessed as on or off.
        FakeSystem system = new FakeSystem(temp).typicalLaptop();
        system.write(system.sys, "devices/system/cpu/intel_pstate/no_turbo", "2\n");
        assertEquals(Optional.empty(), system.reader().turboBoost());

        FakeSystem withoutPstate = new FakeSystem(temp.resolve("other"));
        withoutPstate.write(withoutPstate.sys, "devices/system/cpu/cpufreq/boost", "2\n");
        assertEquals(Optional.empty(), withoutPstate.reader().turboBoost());
    }

    @Test
    void acPowerComesFromTheMainsSupply() throws Exception {
        FakeSystem system = new FakeSystem(temp).typicalLaptop();
        assertEquals(Optional.of(true), system.reader().onAcPower());
        system.write(system.sys, "class/power_supply/ACAD/online", "0\n");
        assertEquals(Optional.of(false), system.reader().onAcPower());
    }

    @Test
    void throttleEventsAddEveryCoreAndThePackageOnce() throws Exception {
        FakeSystem system = new FakeSystem(temp).typicalLaptop()
                .write(cpuFolder(), "cpu0/thermal_throttle/core_throttle_count", "2\n")
                .write(cpuFolder(), "cpu1/thermal_throttle/core_throttle_count", "3\n")
                // Every CPU of a package shows the same package counter: it counts once.
                .write(cpuFolder(), "cpu0/thermal_throttle/package_throttle_count", "5\n")
                .write(cpuFolder(), "cpu1/thermal_throttle/package_throttle_count", "5\n");
        assertEquals(OptionalLong.of(10), system.reader().throttleEvents());
    }

    @Test
    void noThrottleCountersGiveEmpty() throws Exception {
        assertEquals(OptionalLong.empty(), new FakeSystem(temp).typicalLaptop().reader().throttleEvents());
    }

    @Test
    void samplerWarnsWhenTheThrottleCountersRise() throws Exception {
        FakeSystem system = new FakeSystem(temp).typicalLaptop()
                .write(cpuFolder(), "cpu0/thermal_throttle/core_throttle_count", "0\n");
        MachineConditions conditions;
        try (MachineSampler sampler = MachineSampler.start(system.reader(), Duration.ofMillis(20))) {
            system.write(cpuFolder(), "cpu0/thermal_throttle/core_throttle_count", "4\n"); // during the run
            conditions = sampler.finish();
        }
        assertEquals(List.of("the CPU throttled 4 times during the run (thermal throttle counters)"), conditions.warnings());
    }

    /** The folder of the CPUs inside the fake /sys, relative to the FakeSystem root. */
    private Path cpuFolder() {
        return temp.resolve("sys/devices/system/cpu");
    }

    @Test
    void fileSystemTypeComesFromTheMountTable() throws Exception {
        // Format of /proc/self/mountinfo: the mount point is the 5th field, the type follows " - ".
        FakeSystem system = new FakeSystem(temp).write(temp.resolve("proc"), "self/mountinfo", """
                22 1 259:2 / / rw,relatime shared:1 - btrfs /dev/nvme1n1p2 rw
                30 22 0:27 / /dev/shm rw,nosuid,nodev shared:5 - tmpfs tmpfs rw
                41 22 259:5 / /mnt/ubuntu rw,noatime shared:30 - ext4 /dev/nvme0n1p2 rw
                """);
        MachineReader reader = system.reader();
        assertEquals(Optional.of("tmpfs"), reader.fileSystemType(Path.of("/dev/shm/benchmark-hytale/A-1")));
        assertEquals(Optional.of("ext4"), reader.fileSystemType(Path.of("/mnt/ubuntu/dev/benchmark-hytale")));
        assertEquals(Optional.of("btrfs"), reader.fileSystemType(Path.of("/home/tomi")));
    }

    @Test
    void unknownMountTableGivesNoFileSystemType() throws Exception {
        assertEquals(Optional.empty(), new FakeSystem(temp).reader().fileSystemType(Path.of("/dev/shm")));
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
        assertEquals(Optional.empty(), reader.turboBoost());
        assertEquals(Optional.empty(), reader.kernelVersion());
    }

    @Test
    void kernelVersionComesFromOsrelease() throws Exception {
        assertEquals(Optional.of("6.17.9-2-cachyos"), new FakeSystem(temp).typicalLaptop().reader().kernelVersion());
    }

    @Test
    void samplerSummarizesTheRun() throws Exception {
        // With throttle counters that do not move, as on the test laptop: no warning at all.
        MachineReader reader = new FakeSystem(temp).typicalLaptop()
                .write(cpuFolder(), "cpu0/thermal_throttle/core_throttle_count", "0\n").reader();
        MachineConditions conditions;
        try (MachineSampler sampler = MachineSampler.start(reader, Duration.ofMillis(20))) {
            Thread.sleep(200);
            conditions = sampler.finish();
        }
        assertEquals(new MachineConditions("11th Gen Intel(R) Core(TM) i5-11400H @ 2.70GHz", "6.17.9-2-cachyos",
                "performance", false, 4000.0, 2700.0, 55.0, true, List.of()), conditions);
    }

    @Test
    void aSampleThatThrowsIsWarnedAboutAndSamplingGoesOn() throws Exception {
        // Read and parse errors are already caught inside the reader; this is anything else.
        FailingOnceReader reader = new FailingOnceReader(new FakeSystem(temp).typicalLaptop());
        MachineConditions conditions;
        try (MachineSampler sampler = MachineSampler.start(reader, Duration.ofMillis(20))) {
            Thread.sleep(200);
            conditions = sampler.finish();
        }
        assertTrue(conditions.warnings().stream().anyMatch(w -> w.startsWith("machine sampling failed in 1 of ")
                && w.contains("IllegalStateException: unexpected")), conditions.warnings().toString());
        assertTrue(reader.callsAfterTheFailure.get() > 0, "sampling stopped after the failure");
    }

    /** A real reader whose second frequency reading throws an unexpected exception. */
    private static final class FailingOnceReader extends MachineReader {
        private final AtomicInteger calls = new AtomicInteger();
        final AtomicInteger callsAfterTheFailure = new AtomicInteger();

        FailingOnceReader(FakeSystem system) {
            super(system.sys, system.proc);
        }

        @Override
        public OptionalDouble meanFrequencyMhz() {
            int call = calls.incrementAndGet();
            if (call == 2) {
                throw new IllegalStateException("unexpected");
            }
            if (call > 2) {
                callsAfterTheFailure.incrementAndGet();
            }
            return super.meanFrequencyMhz();
        }
    }

    @Test
    void samplerTakesAtLeastOneSample() throws Exception {
        MachineReader reader = new FakeSystem(temp).typicalLaptop().reader();
        try (MachineSampler sampler = MachineSampler.start(reader, Duration.ofSeconds(10))) {
            assertTrue(sampler.finish().meanFrequencyMhz() != null);
        }
    }
}
