package io.github.tomichalleng.benchmark.agent;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class TickSourceErrorsTest {

    @Test
    void aStoppingWorldIsNotAnApiChange() {
        // World.execute throws this, wrapped, once the world stops accepting tasks.
        var stopping = new RuntimeException(new IllegalThreadStateException(
                "World thread is not accepting tasks: default, Thread[WorldThread - default]"));
        String message = TickSourceErrors.describe(stopping);
        assertTrue(message.startsWith("the world is shutting down"), message);
        assertFalse(message.contains("API"), message);
    }

    @Test
    void aMissingMethodIsAnApiChange() {
        String message = TickSourceErrors.describe(new NoSuchMethodError("World.getBufferedTickLengthMetricSet"));
        assertTrue(message.startsWith("the server API changed"), message);
        assertTrue(message.contains("getBufferedTickLengthMetricSet"), message);
    }

    @Test
    void anythingElseIsUnexpected() {
        String message = TickSourceErrors.describe(new IllegalArgumentException("bad index"));
        assertTrue(message.startsWith("unexpected error"), message);
        assertTrue(message.contains("bad index"), message);
    }
}
