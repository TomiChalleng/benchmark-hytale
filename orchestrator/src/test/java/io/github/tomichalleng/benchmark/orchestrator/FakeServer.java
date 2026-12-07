package io.github.tomichalleng.benchmark.orchestrator;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;

/**
 * A stand-in for the Hytale server, used by the tests. It runs in its own JVM,
 * like the real server, and only uses JDK classes.
 *
 * <p>Behavior, chosen by the first argument:
 * <ul>
 *   <li>{@code write <json>}: writes {@code result.json} in the working directory and exits with 0;</li>
 *   <li>{@code write-and-hang <json>}: writes {@code result.json} and never exits;</li>
 *   <li>{@code write-and-exit <code> <json>}: writes {@code result.json} and exits with {@code code};</li>
 *   <li>{@code fail}: prints a message and exits with 3 without writing anything;</li>
 *   <li>{@code hang}: never exits;</li>
 *   <li>{@code child-hang}: starts a child process that never exits, and never exits either.</li>
 * </ul>
 */
public final class FakeServer {

    public static void main(String[] args) throws Exception {
        switch (args[0]) {
            case "write" -> writeResult(args[1]);
            case "write-and-exit" -> {
                writeResult(args[2]);
                System.exit(Integer.parseInt(args[1]));
            }
            case "write-and-hang" -> {
                writeResult(args[1]);
                sleepForever();
            }
            case "fail" -> {
                System.out.println("fake server failing on purpose");
                System.exit(3);
            }
            case "hang" -> sleepForever();
            case "child-hang" -> {
                new ProcessBuilder(command("hang")).inheritIO().start();
                sleepForever();
            }
            default -> throw new IllegalArgumentException("unknown mode: " + args[0]);
        }
    }

    /** The command that starts a FakeServer in a new JVM, with the given arguments. */
    public static List<String> command(String... args) {
        try {
            String java = Path.of(System.getProperty("java.home"), "bin", "java").toString();
            // The folder (or JAR) this class was loaded from.
            String classpath = Path.of(FakeServer.class.getProtectionDomain().getCodeSource().getLocation().toURI()).toString();
            var command = new java.util.ArrayList<>(List.of(java, "-cp", classpath, FakeServer.class.getName()));
            command.addAll(List.of(args));
            return command;
        } catch (java.net.URISyntaxException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Writes to a temporary file and then renames it, like the real agent does. */
    private static void writeResult(String json) throws Exception {
        Path temporary = Path.of("result.json.tmp");
        Files.writeString(temporary, json);
        Files.move(temporary, Path.of("result.json"), StandardCopyOption.ATOMIC_MOVE);
    }

    private static void sleepForever() throws InterruptedException {
        Thread.sleep(Long.MAX_VALUE);
    }
}
