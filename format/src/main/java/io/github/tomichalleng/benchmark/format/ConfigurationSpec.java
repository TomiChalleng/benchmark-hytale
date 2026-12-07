package io.github.tomichalleng.benchmark.format;

import java.util.List;
import java.util.Objects;

/**
 * One side (A or B) of a comparison file, exactly as the user wrote it: paths are
 * plain text and may start with {@code ~}. The orchestrator resolves and checks them.
 *
 * @param name      short name shown in messages, for example {@code vanilla}
 * @param serverJar path to {@code HytaleServer.jar}
 * @param assets    path to {@code Assets.zip} (or an assets folder)
 * @param mods      JARs copied to {@code mods/}
 * @param earlyMods JARs copied to {@code earlyplugins/}
 * @param hyinitJar path to the Hyinit JAR, or {@code null} to start the server directly
 * @param jvmArgs   extra JVM arguments, for example {@code -Xmx4G}
 */
public record ConfigurationSpec(String name, String serverJar, String assets, List<String> mods,
        List<String> earlyMods, String hyinitJar, List<String> jvmArgs) {

    public ConfigurationSpec {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(serverJar, "serverJar");
        Objects.requireNonNull(assets, "assets");
        mods = List.copyOf(Objects.requireNonNull(mods, "mods"));
        earlyMods = List.copyOf(Objects.requireNonNull(earlyMods, "earlyMods"));
        jvmArgs = List.copyOf(Objects.requireNonNull(jvmArgs, "jvmArgs"));
    }
}
