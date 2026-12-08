package io.github.tomichalleng.benchmark.agent.gc;

import io.github.tomichalleng.benchmark.agent.probe.WindowProbe;
import io.github.tomichalleng.benchmark.agent.probe.WindowReading;

/** The {@code GC} metrics of the window: the pauses between its start and its end. */
public final class GcProbe implements WindowProbe {

    private final GcSource source;

    public GcProbe(GcSource source) {
        this.source = source;
    }

    @Override
    public String name() {
        return "garbage collection";
    }

    /** An unknown collector fails now, not after the warm-up. */
    @Override
    public void check() {
        source.read();
    }

    @Override
    public WindowReading open() {
        GcSnapshot atStart = source.read();
        return (startNanos, endNanos) -> source.read().metricsSince(atStart);
    }
}
