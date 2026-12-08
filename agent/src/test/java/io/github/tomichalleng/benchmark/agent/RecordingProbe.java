package io.github.tomichalleng.benchmark.agent;

import io.github.tomichalleng.benchmark.agent.probe.WindowProbe;
import io.github.tomichalleng.benchmark.agent.probe.WindowReading;
import io.github.tomichalleng.benchmark.format.Direction;
import io.github.tomichalleng.benchmark.format.Metric;
import java.util.List;

/** A window probe for the tests: it records when it was opened and the window it was closed on. */
final class RecordingProbe implements WindowProbe {

    private final String name;
    private final FakeScheduler scheduler;
    /** Thrown when the window closes, if set. */
    RuntimeException failOnClose;
    long openedAtNanos = -1;
    long closedStartNanos = -1;
    long closedEndNanos = -1;
    int opens;

    RecordingProbe(String name, FakeScheduler scheduler) {
        this.name = name;
        this.scheduler = scheduler;
    }

    @Override
    public String name() {
        return name;
    }

    @Override
    public WindowReading open() {
        opens++;
        openedAtNanos = scheduler.nowNanos();
        return (startNanos, endNanos) -> {
            if (failOnClose != null) {
                throw failOnClose;
            }
            closedStartNanos = startNanos;
            closedEndNanos = endNanos;
            return List.of(new Metric(name + "_value", "Probe", "units", Direction.LOWER_IS_BETTER, 7));
        };
    }
}
