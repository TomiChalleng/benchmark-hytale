package io.github.tomichalleng.benchmark.format;

import java.util.List;
import java.util.Objects;

/**
 * State of the machine during a run ({@code conditions.json}).
 * Fields set to {@code null} mean "not available on this machine".
 *
 * @param cpuModel          CPU model
 * @param kernelVersion     the kernel's release, as {@code uname -r} prints it
 * @param governor          CPU frequency governor, for example {@code performance}
 * @param turboBoost        whether Turbo Boost (or AMD's boost) was on
 * @param meanFrequencyMhz  mean CPU frequency during the run
 * @param baseFrequencyMhz  base CPU frequency
 * @param maxTemperatureC   highest CPU temperature during the run
 * @param onAcPower         whether the laptop was plugged in
 * @param warnings          conditions that may add noise (empty list if none)
 */
public record MachineConditions(String cpuModel, String kernelVersion, String governor, Boolean turboBoost, Double meanFrequencyMhz,
        Double baseFrequencyMhz, Double maxTemperatureC, Boolean onAcPower, List<String> warnings) {

    public MachineConditions {
        warnings = List.copyOf(Objects.requireNonNull(warnings, "warnings"));
    }
}
