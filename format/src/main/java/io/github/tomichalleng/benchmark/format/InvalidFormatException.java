package io.github.tomichalleng.benchmark.format;

/** A benchmark JSON file could not be read or is not valid. */
public class InvalidFormatException extends Exception {

    public InvalidFormatException(String message) {
        super(message);
    }

    public InvalidFormatException(String message, Throwable cause) {
        super(message, cause);
    }
}
