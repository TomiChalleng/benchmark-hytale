package io.github.tomichalleng.benchmark.agent;

/** The tick durations could not be read, for example because a Hytale update changed the API. */
public class TickSourceUnavailableException extends Exception {

    public TickSourceUnavailableException(String message) {
        super(message);
    }

    public TickSourceUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
