package io.github.tomichalleng.benchmark.orchestrator.execution;

import io.github.tomichalleng.benchmark.format.ConfigurationSpec;
import io.github.tomichalleng.benchmark.format.InvalidFormatException;
import io.github.tomichalleng.benchmark.format.JsonFormat;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * The two configurations to compare, read from a comparison file and checked
 * before any server starts.
 */
public record Comparison(Configuration a, Configuration b) {

    public Comparison {
        Objects.requireNonNull(a, "a");
        Objects.requireNonNull(b, "b");
    }

    /** The configuration of side {@code "A"} or {@code "B"}. */
    public Configuration side(String side) {
        return switch (side) {
            case "A" -> a;
            case "B" -> b;
            default -> throw new IllegalArgumentException("side must be 'A' or 'B' (is '" + side + "')");
        };
    }

    /**
     * Reads a comparison file, expands {@code ~} and checks that every file exists.
     *
     * @throws InvalidFormatException if the file is not valid or names a file that does not exist
     */
    public static Comparison read(Path file) throws IOException, InvalidFormatException {
        var spec = JsonFormat.readComparison(Files.readString(file));
        return new Comparison(resolve(spec.a()), resolve(spec.b()));
    }

    private static Configuration resolve(ConfigurationSpec spec) throws InvalidFormatException {
        String where = "configuration '" + spec.name() + "'";
        Path serverJar = existingFile(spec.serverJar(), where + ", serverJar");
        Path assets = existing(spec.assets(), where + ", assets");
        List<Path> mods = existingFiles(spec.mods(), where + ", mods");
        List<Path> earlyMods = existingFiles(spec.earlyMods(), where + ", earlyMods");
        Path hyinitJar = null;
        if (spec.hyinitJar() != null) {
            hyinitJar = existingFile(spec.hyinitJar(), where + ", hyinitJar");
            // Hyinit looks for HytaleServer.jar in its own folder.
            Path next = hyinitJar.resolveSibling("HytaleServer.jar");
            if (!Files.isRegularFile(next)) {
                throw new InvalidFormatException(where + ": Hyinit needs HytaleServer.jar in the same folder, but "
                        + next + " does not exist");
            }
        }
        return new Configuration(spec.name(), serverJar, assets, mods, earlyMods, hyinitJar, spec.jvmArgs());
    }

    /** Turns text into an absolute path; {@code ~} at the start means the home folder, as in a terminal. */
    static Path toPath(String text) {
        Path path;
        if (text.equals("~")) {
            path = Path.of(System.getProperty("user.home"));
        } else if (text.startsWith("~/")) {
            path = Path.of(System.getProperty("user.home")).resolve(text.substring(2));
        } else {
            path = Path.of(text);
        }
        return path.toAbsolutePath().normalize();
    }

    private static Path existing(String text, String what) throws InvalidFormatException {
        Path path = toPath(text);
        if (!Files.exists(path)) {
            throw new InvalidFormatException(what + ": not found: " + path);
        }
        return path;
    }

    private static Path existingFile(String text, String what) throws InvalidFormatException {
        Path path = existing(text, what);
        if (!Files.isRegularFile(path)) {
            throw new InvalidFormatException(what + ": not a file: " + path);
        }
        return path;
    }

    private static List<Path> existingFiles(List<String> texts, String what) throws InvalidFormatException {
        List<Path> paths = new ArrayList<>();
        for (String text : texts) {
            paths.add(existingFile(text, what));
        }
        return List.copyOf(paths);
    }
}
