package io.github.tomichalleng.benchmark.orchestrator.execution;

import java.nio.file.Path;

/** A run did not produce a result. The message always names the run and its log. */
public class RunFailedException extends Exception {

    private final String run;
    private final Path log;

    /**
     * @param run    the run's name, for example {@code "B-2"}
     * @param log    the server log of that run
     * @param reason what went wrong
     */
    public RunFailedException(String run, Path log, String reason) {
        super(run + ": " + reason + "; see " + log);
        this.run = run;
        this.log = log;
    }

    public String run() {
        return run;
    }

    public Path log() {
        return log;
    }
}
