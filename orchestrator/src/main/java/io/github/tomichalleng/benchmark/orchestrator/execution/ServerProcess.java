package io.github.tomichalleng.benchmark.orchestrator.execution;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.OptionalInt;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * A server process for one run: started in the run's directory, with all its
 * output in {@code server.log}, and always stopped completely, children included.
 */
public final class ServerProcess implements AutoCloseable {

    /** How often we look for {@code result.json}. */
    private static final Duration POLL_INTERVAL = Duration.ofMillis(500);
    /** After the result appears, how long the server gets to shut down by itself. */
    private static final Duration DEFAULT_EXIT_GRACE = Duration.ofSeconds(30);
    /** After asking a process to stop, how long before it is killed. */
    private static final Duration STOP_TIMEOUT = Duration.ofSeconds(10);

    private final Process process;
    private final Path runDir;
    private final Path log;
    /** Set when close() had to stop a process that was still running. Read by another thread. */
    private volatile boolean stoppedByUs;

    private ServerProcess(Process process, Path runDir, Path log) {
        this.process = process;
        this.runDir = runDir;
        this.log = log;
    }

    /** Starts {@code command} with {@code runDir} as its working directory. */
    public static ServerProcess launch(List<String> command, Path runDir) throws IOException {
        Path log = runDir.resolve("server.log");
        Process process = new ProcessBuilder(command)
                .directory(runDir.toFile())
                .redirectErrorStream(true) // stderr goes to the same place as stdout
                .redirectOutput(log.toFile())
                .start();
        return new ServerProcess(process, runDir, log);
    }

    /** Read-only information about the process (whether it is alive, its children…). */
    public ProcessHandle handle() {
        return process.toHandle();
    }

    /**
     * The exit code, if the server ended by itself. Empty while it runs and when we had
     * to stop it: then it may have been cut off in the middle of saving the world.
     */
    public OptionalInt exitCode() {
        if (process.isAlive() || stoppedByUs) {
            return OptionalInt.empty();
        }
        return OptionalInt.of(process.exitValue());
    }

    /** Like {@link #awaitResult(Duration, Duration)} with a 30 s grace period. */
    public Path awaitResult(Duration limit) throws RunFailedException {
        return awaitResult(limit, DEFAULT_EXIT_GRACE);
    }

    /**
     * Waits until the server writes {@code result.json}, then gives it {@code exitGrace}
     * to shut down by itself, and stops it in any case.
     *
     * @return the path of {@code result.json}
     * @throws RunFailedException if the server exits without a result or {@code limit} passes
     */
    public Path awaitResult(Duration limit, Duration exitGrace) throws RunFailedException {
        String run = runDir.getFileName().toString();
        Path result = runDir.resolve("result.json");
        // System.nanoTime, not the wall clock: a clock adjustment (NTP) must not move the deadline.
        long deadline = System.nanoTime() + limit.toNanos();
        while (true) {
            // The agent writes result.json atomically: if it exists, it is complete.
            if (Files.exists(result)) {
                waitForExit(exitGrace);
                close();
                return result;
            }
            if (!process.isAlive()) {
                // It may have written the result just before exiting.
                if (Files.exists(result)) {
                    close();
                    return result;
                }
                throw new RunFailedException(run, log,
                        "the server exited (code " + process.exitValue() + ") without writing result.json");
            }
            if (System.nanoTime() - deadline > 0) {
                close();
                throw new RunFailedException(run, log,
                        "timed out after " + limit.toSeconds() + " s without writing result.json");
            }
            try {
                Thread.sleep(POLL_INTERVAL);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt(); // keep the "interrupted" flag for whoever called us
                close();
                throw new RunFailedException(run, log, "interrupted while waiting for the result");
            }
        }
    }

    /**
     * Stops the server and every process it started: first politely (so Hytale can
     * save and shut down), then by force after 10 s. Safe to call more than once.
     */
    @Override
    public void close() {
        // The children must be collected before the parent dies, or they can no longer be found.
        if (process.isAlive()) {
            stoppedByUs = true;
        }
        List<ProcessHandle> all = new ArrayList<>(process.descendants().toList());
        all.add(process.toHandle());
        all.forEach(ProcessHandle::destroy);
        for (ProcessHandle handle : all) {
            if (!waitForExit(handle, STOP_TIMEOUT)) {
                handle.destroyForcibly();
                waitForExit(handle, STOP_TIMEOUT);
            }
        }
    }

    private void waitForExit(Duration timeout) {
        waitForExit(process.toHandle(), timeout);
    }

    /** @return {@code true} if the process ended within {@code timeout} */
    private static boolean waitForExit(ProcessHandle handle, Duration timeout) {
        try {
            handle.onExit().get(timeout.toMillis(), TimeUnit.MILLISECONDS);
            return true;
        } catch (TimeoutException e) {
            return false;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return !handle.isAlive();
        } catch (ExecutionException e) {
            return !handle.isAlive();
        }
    }
}
