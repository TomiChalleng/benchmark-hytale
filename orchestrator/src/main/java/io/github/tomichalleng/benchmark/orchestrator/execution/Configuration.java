package io.github.tomichalleng.benchmark.orchestrator.execution;

import java.nio.file.Path;
import java.util.List;
import java.util.Objects;

/**
 * One side (A or B) of a comparison, with its paths resolved and checked.
 *
 * @param name      short name shown in messages
 * @param serverJar {@code HytaleServer.jar}
 * @param assets    {@code Assets.zip} (or an assets folder)
 * @param mods      JARs copied to {@code mods/}
 * @param earlyMods JARs copied to {@code earlyplugins/}
 * @param hyinitJar the Hyinit JAR, or {@code null} to start the server directly
 * @param jvmArgs   extra JVM arguments
 */
public record Configuration(String name, Path serverJar, Path assets, List<Path> mods, List<Path> earlyMods,
        Path hyinitJar, List<String> jvmArgs) {

    public Configuration {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(serverJar, "serverJar");
        Objects.requireNonNull(assets, "assets");
        mods = List.copyOf(Objects.requireNonNull(mods, "mods"));
        earlyMods = List.copyOf(Objects.requireNonNull(earlyMods, "earlyMods"));
        jvmArgs = List.copyOf(Objects.requireNonNull(jvmArgs, "jvmArgs"));
    }
}
