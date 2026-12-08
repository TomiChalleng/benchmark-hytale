package io.github.tomichalleng.benchmark.orchestrator.machine;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** Builds fake {@code /sys} and {@code /proc} trees with only the files the tests need. */
final class FakeSystem {

    final Path sys;
    final Path proc;

    FakeSystem(Path root) throws IOException {
        sys = Files.createDirectories(root.resolve("sys"));
        proc = Files.createDirectories(root.resolve("proc"));
    }

    FakeSystem write(Path base, String relative, String content) throws IOException {
        Path file = base.resolve(relative);
        Files.createDirectories(file.getParent());
        Files.writeString(file, content);
        return this;
    }

    /**
     * A laptop like the test machine under load: 2 cores at 3.0 and 5.0 GHz, base 2.7 GHz, 55 °C, plugged in,
     * Turbo Boost off (intel_pstate).
     */
    FakeSystem typicalLaptop() throws IOException {
        write(proc, "cpuinfo", """
                processor\t: 0
                model name\t: 11th Gen Intel(R) Core(TM) i5-11400H @ 2.70GHz

                processor\t: 1
                model name\t: 11th Gen Intel(R) Core(TM) i5-11400H @ 2.70GHz
                """);
        write(proc, "sys/kernel/osrelease", "6.17.9-2-cachyos\n");
        write(sys, "devices/system/cpu/cpu0/cpufreq/scaling_governor", "performance\n");
        write(sys, "devices/system/cpu/cpu0/cpufreq/scaling_cur_freq", "3000000\n");
        write(sys, "devices/system/cpu/cpu1/cpufreq/scaling_cur_freq", "5000000\n");
        write(sys, "devices/system/cpu/cpu0/cpufreq/base_frequency", "2700000\n");
        write(sys, "devices/system/cpu/intel_pstate/no_turbo", "1\n");
        write(sys, "class/hwmon/hwmon0/name", "acpitz\n");
        write(sys, "class/hwmon/hwmon0/temp1_input", "99000\n");
        write(sys, "class/hwmon/hwmon3/name", "coretemp\n");
        write(sys, "class/hwmon/hwmon3/temp1_input", "55000\n");
        write(sys, "class/power_supply/BAT0/type", "Battery\n");
        write(sys, "class/power_supply/ACAD/type", "Mains\n");
        write(sys, "class/power_supply/ACAD/online", "1\n");
        return this;
    }

    MachineReader reader() {
        return new MachineReader(sys, proc);
    }
}
