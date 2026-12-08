package io.github.tomichalleng.benchmark.agent;

/** Words for what went wrong while reading the server's metrics, kept apart so they can be tested. */
public final class TickSourceErrors {

    private TickSourceErrors() {
    }

    /**
     * @return "the world is shutting down" when the world no longer accepts tasks
     *         ({@code World.execute} throws an {@link IllegalThreadStateException}, wrapped);
     *         "the server API changed" for a {@link LinkageError}, such as a missing method after an
     *         update; "unexpected error" otherwise. Each with the original message.
     */
    public static String describe(Throwable error) {
        for (Throwable t = error; t != null; t = t.getCause()) {
            if (t instanceof IllegalThreadStateException) {
                return "the world is shutting down: " + t.getMessage();
            }
            if (t.getCause() == t) {
                break;
            }
        }
        if (error instanceof LinkageError) {
            return "the server API changed: " + error;
        }
        return "unexpected error: " + error;
    }
}
