package io.github.tomichalleng.benchmark.orchestrator.machine;

import io.github.tomichalleng.benchmark.format.MachineConditions;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.OptionalDouble;
import java.util.OptionalLong;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Samples the machine at a fixed period while a run is going on, in a background
 * thread, and summarizes the samples when the run ends.
 */
public final class MachineSampler implements AutoCloseable {

    private final MachineReader reader;
    /** The throttle counters when the run started. */
    private final OptionalLong throttleAtStart;
    private final ScheduledExecutorService executor;
    // Written by the background thread and read by the caller: every access is synchronized on "this".
    private final List<Double> frequencies = new ArrayList<>();
    private final List<Double> temperatures = new ArrayList<>();
    private int samples;
    private int failedSamples;
    private RuntimeException firstFailure;

    private MachineSampler(MachineReader reader) {
        this.reader = reader;
        this.throttleAtStart = reader.throttleEvents();
        this.executor = Executors.newSingleThreadScheduledExecutor(task -> {
            Thread thread = new Thread(task, "machine-sampler");
            thread.setDaemon(true); // never keeps the program alive on its own
            return thread;
        });
    }

    /** Takes a first sample right away, and then one every {@code period}. */
    public static MachineSampler start(MachineReader reader, Duration period) {
        MachineSampler sampler = new MachineSampler(reader);
        sampler.sample();
        sampler.executor.scheduleAtFixedRate(sampler::sample, period.toMillis(), period.toMillis(), TimeUnit.MILLISECONDS);
        return sampler;
    }

    /**
     * One sample. The reader already turns read and parse errors into empty values; anything else
     * is caught and counted, because an exception would silently cancel every later sample.
     */
    private void sample() {
        OptionalDouble frequency;
        OptionalDouble temperature;
        try {
            frequency = reader.meanFrequencyMhz();
            temperature = reader.temperatureC();
        } catch (RuntimeException e) {
            synchronized (this) {
                samples++;
                failedSamples++;
                if (firstFailure == null) {
                    firstFailure = e;
                }
            }
            return;
        }
        synchronized (this) {
            samples++;
            frequency.ifPresent(frequencies::add);
            temperature.ifPresent(temperatures::add);
        }
    }

    /** Stops sampling and summarizes: mean frequency, highest temperature and warnings. */
    public MachineConditions finish() {
        close();
        List<Double> frequencySamples;
        List<Double> temperatureSamples;
        String samplingFailure = null;
        synchronized (this) {
            frequencySamples = List.copyOf(frequencies);
            temperatureSamples = List.copyOf(temperatures);
            if (failedSamples > 0) {
                samplingFailure = "machine sampling failed in " + failedSamples + " of " + samples
                        + " samples (first error: " + firstFailure + "); the mean frequency, the highest"
                        + " temperature and the throttling check may be incomplete";
            }
        }
        OptionalDouble meanFrequency = frequencySamples.stream().mapToDouble(Double::doubleValue).average();
        OptionalDouble maxTemperature = temperatureSamples.stream().mapToDouble(Double::doubleValue).max();
        OptionalDouble base = reader.baseFrequencyMhz();
        var onAcPower = reader.onAcPower();
        var governor = reader.governor();
        var turboBoost = reader.turboBoost();
        OptionalLong throttleAtEnd = reader.throttleEvents();
        OptionalLong throttled = throttleAtStart.isPresent() && throttleAtEnd.isPresent()
                ? OptionalLong.of(throttleAtEnd.getAsLong() - throttleAtStart.getAsLong())
                : OptionalLong.empty();
        List<String> warnings = new ArrayList<>(
                NoiseWarnings.evaluate(onAcPower, governor, turboBoost, frequencySamples, base, throttled));
        if (samplingFailure != null) {
            warnings.add(samplingFailure);
        }
        return new MachineConditions(
                reader.cpuModel().orElse(null),
                reader.kernelVersion().orElse(null),
                governor.orElse(null),
                turboBoost.orElse(null),
                boxed(meanFrequency),
                boxed(base),
                boxed(maxTemperature),
                onAcPower.orElse(null),
                warnings);
    }

    /** Stops the background thread; waits briefly for a sample in progress. Safe to call more than once. */
    @Override
    public void close() {
        executor.shutdown();
        try {
            executor.awaitTermination(5, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static Double boxed(OptionalDouble value) {
        return value.isPresent() ? value.getAsDouble() : null;
    }
}
