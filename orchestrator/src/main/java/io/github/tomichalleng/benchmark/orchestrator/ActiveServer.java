package io.github.tomichalleng.benchmark.orchestrator;

import io.github.tomichalleng.benchmark.orchestrator.execution.ServerProcess;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

/**
 * The server that is running right now, if any, so that Ctrl+C can stop it.
 *
 * <p>{@link #stop()} is called from another thread (the shutdown hook). Both fields
 * are only read or written while holding {@code lock}, so each thread always sees
 * the other's latest values.
 */
final class ActiveServer {

    private final Object lock = new Object();
    private ServerProcess active;
    private boolean stopped;

    /** @throws IllegalStateException if {@link #stop()} was already called */
    void checkNotStopped() {
        synchronized (lock) {
            if (stopped) {
                throw new IllegalStateException("the benchmark was stopped; no more servers are started");
            }
        }
    }

    /** Starts the server and records it as the active one, unless stop() came first. */
    ServerProcess launch(List<String> command, Path runDir) throws IOException {
        synchronized (lock) {
            checkNotStopped();
            active = ServerProcess.launch(command, runDir);
            return active;
        }
    }

    /** The active server has ended. */
    void finished() {
        synchronized (lock) {
            active = null;
        }
    }

    /** Stops the active server, if any, and makes sure no other one starts. */
    void stop() {
        ServerProcess server;
        synchronized (lock) {
            stopped = true;
            server = active;
        }
        if (server != null) {
            server.close();
        }
    }
}
