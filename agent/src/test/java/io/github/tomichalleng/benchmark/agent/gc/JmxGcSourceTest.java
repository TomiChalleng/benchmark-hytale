package io.github.tomichalleng.benchmark.agent.gc;

import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** The real collectors of the JVM running the tests. */
class JmxGcSourceTest {

    @Test
    void readsThePausesOfTheRunningJvm() {
        var source = new JmxGcSource();

        GcSnapshot before = source.read(); // fails if this JVM's collector is not a known one
        System.gc(); // a stop-the-world collection with every known collector
        GcSnapshot after = source.read();

        assertTrue(before.pauses() >= 0 && before.pauseMillis() >= 0 && before.fullCollections() >= 0, before.toString());
        assertTrue(after.pauses() > before.pauses(), before + " then " + after);
    }
}
