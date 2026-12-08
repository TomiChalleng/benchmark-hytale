package io.github.tomichalleng.benchmark.orchestrator.machine;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.OptionalLong;
import java.util.stream.Stream;

/**
 * Reads the machine's state from Linux's {@code /sys} and {@code /proc} files.
 *
 * <p>The roots are passed in the constructor so tests can use fake trees. Any
 * value that cannot be read is returned as empty: a missing sensor must never
 * stop a benchmark.
 */
public class MachineReader {

    private final Path sys;
    private final Path proc;

    public MachineReader(Path sysRoot, Path procRoot) {
        this.sys = sysRoot;
        this.proc = procRoot;
    }

    /** The reader for the real machine. */
    public static MachineReader ofThisMachine() {
        return new MachineReader(Path.of("/sys"), Path.of("/proc"));
    }

    /** From the first {@code model name} line of {@code /proc/cpuinfo}. */
    public Optional<String> cpuModel() {
        try (Stream<String> lines = Files.lines(proc.resolve("cpuinfo"))) {
            return lines.filter(line -> line.startsWith("model name"))
                    .map(line -> line.substring(line.indexOf(':') + 1).trim())
                    .findFirst();
        } catch (IOException e) {
            return Optional.empty();
        }
    }

    public Optional<String> governor() {
        return readTrimmed(sys.resolve("devices/system/cpu/cpu0/cpufreq/scaling_governor"));
    }

    /**
     * Whether Turbo Boost is on: from {@code intel_pstate/no_turbo} (1 means off) on Intel CPUs with
     * that driver, otherwise from {@code cpufreq/boost} (1 means on); empty if neither exists, or if
     * the file holds anything but 0 or 1.
     */
    /** The running kernel's release, as {@code uname -r} prints it; empty if it cannot be read. */
    public Optional<String> kernelVersion() {
        return readTrimmed(proc.resolve("sys/kernel/osrelease")).filter(value -> !value.isEmpty());
    }

    public Optional<Boolean> turboBoost() {
        Optional<String> noTurbo = readTrimmed(sys.resolve("devices/system/cpu/intel_pstate/no_turbo"));
        if (noTurbo.isPresent()) {
            return zeroOrOne(noTurbo.get()).map(off -> !off);
        }
        return readTrimmed(sys.resolve("devices/system/cpu/cpufreq/boost")).flatMap(MachineReader::zeroOrOne);
    }

    /** "1" is true and "0" is false; anything else is unknown rather than guessed. */
    private static Optional<Boolean> zeroOrOne(String value) {
        return switch (value) {
            case "1" -> Optional.of(true);
            case "0" -> Optional.of(false);
            default -> Optional.empty();
        };
    }

    /** Mean of the current frequency of every core. */
    public OptionalDouble meanFrequencyMhz() {
        List<Double> values = new ArrayList<>();
        for (Path cpu : list(sys.resolve("devices/system/cpu"))) {
            if (cpu.getFileName().toString().matches("cpu[0-9]+")) {
                readKilo(cpu.resolve("cpufreq/scaling_cur_freq")).ifPresent(values::add);
            }
        }
        return values.stream().mapToDouble(Double::doubleValue).average();
    }

    public OptionalDouble baseFrequencyMhz() {
        return toOptionalDouble(readKilo(sys.resolve("devices/system/cpu/cpu0/cpufreq/base_frequency")));
    }

    /** From the hardware monitor named {@code coretemp} (the Intel CPU sensor). */
    public OptionalDouble temperatureC() {
        for (Path monitor : list(sys.resolve("class/hwmon"))) {
            if (readTrimmed(monitor.resolve("name")).filter("coretemp"::equals).isPresent()) {
                return toOptionalDouble(readKilo(monitor.resolve("temp1_input")));
            }
        }
        return OptionalDouble.empty();
    }

    /**
     * How many times the CPU has throttled itself for temperature since boot: the core
     * counter of every CPU plus the package counter, which every CPU of the package
     * shows and is therefore read once, from cpu0. Empty if the machine has no such
     * counters (they come from Intel's thermal driver).
     */
    public OptionalLong throttleEvents() {
        long total = 0;
        boolean found = false;
        for (Path cpu : list(sys.resolve("devices/system/cpu"))) {
            if (cpu.getFileName().toString().matches("cpu[0-9]+")) {
                OptionalLong core = readLong(cpu.resolve("thermal_throttle/core_throttle_count"));
                if (core.isPresent()) {
                    total += core.getAsLong();
                    found = true;
                }
            }
        }
        OptionalLong pkg = readLong(sys.resolve("devices/system/cpu/cpu0/thermal_throttle/package_throttle_count"));
        if (pkg.isPresent()) {
            total += pkg.getAsLong();
            found = true;
        }
        return found ? OptionalLong.of(total) : OptionalLong.empty();
    }

    /**
     * The type of the file system that holds {@code path} (for example {@code tmpfs}), from
     * {@code /proc/self/mountinfo}: the mount point that contains it and is the longest wins.
     */
    public Optional<String> fileSystemType(Path path) {
        Path target = path.toAbsolutePath().normalize();
        Path bestMount = null;
        String bestType = null;
        try (Stream<String> lines = Files.lines(proc.resolve("self/mountinfo"))) {
            for (String line : (Iterable<String>) lines::iterator) {
                int separator = line.indexOf(" - ");
                String[] fields = line.substring(0, Math.max(separator, 0)).split(" ");
                if (separator < 0 || fields.length < 5) {
                    continue;
                }
                // Spaces and other characters in mount points are written as octal escapes, like \040.
                Path mount = Path.of(fields[4].replace("\\040", " ").replace("\\011", "\t").replace("\\134", "\\"));
                String type = line.substring(separator + 3).split(" ")[0];
                if (target.startsWith(mount) && (bestMount == null || mount.getNameCount() >= bestMount.getNameCount())) {
                    bestMount = mount;
                    bestType = type;
                }
            }
        } catch (IOException | UncheckedIOException e) {
            return Optional.empty();
        }
        return Optional.ofNullable(bestType);
    }

    /** Whether a mains supply is online; empty if the machine has no mains entry (for example, a desktop). */
    public Optional<Boolean> onAcPower() {
        boolean foundMains = false;
        for (Path supply : list(sys.resolve("class/power_supply"))) {
            if (readTrimmed(supply.resolve("type")).filter("Mains"::equals).isPresent()) {
                foundMains = true;
                if (readTrimmed(supply.resolve("online")).filter("1"::equals).isPresent()) {
                    return Optional.of(true);
                }
            }
        }
        return foundMains ? Optional.of(false) : Optional.empty();
    }

    // ---------- helpers ----------

    private static Optional<String> readTrimmed(Path file) {
        try {
            return Optional.of(Files.readString(file).trim());
        } catch (IOException e) {
            return Optional.empty();
        }
    }

    private static OptionalLong readLong(Path file) {
        try {
            return readTrimmed(file).map(text -> OptionalLong.of(Long.parseLong(text))).orElse(OptionalLong.empty());
        } catch (NumberFormatException e) {
            return OptionalLong.empty();
        }
    }

    /** Reads a number in thousandths (kHz, millidegrees) and divides it by 1000. */
    private static Optional<Double> readKilo(Path file) {
        try {
            return readTrimmed(file).map(text -> Long.parseLong(text) / 1000.0);
        } catch (NumberFormatException e) {
            return Optional.empty();
        }
    }

    private static OptionalDouble toOptionalDouble(Optional<Double> value) {
        return value.map(OptionalDouble::of).orElse(OptionalDouble.empty());
    }

    /** The entries of a folder, sorted; empty if the folder does not exist. */
    private static List<Path> list(Path folder) {
        try (Stream<Path> entries = Files.list(folder)) {
            return entries.sorted().toList();
        } catch (IOException e) {
            return List.of();
        }
    }
}
