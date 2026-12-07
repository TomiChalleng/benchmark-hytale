package io.github.tomichalleng.benchmark.orchestrator.execution;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.tomichalleng.benchmark.format.InvalidFormatException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Reading a comparison file (A and B) and checking it before any server starts:
 * a typo in a path must fail now, not ten minutes into the test.
 */
class ComparisonTest {

    @TempDir
    Path temp;

    private Path serverJar;
    private Path assets;

    @BeforeEach
    void createFiles() throws IOException {
        Files.createDirectories(temp.resolve("hytale"));
        serverJar = Files.writeString(temp.resolve("hytale/HytaleServer.jar"), "");
        assets = Files.writeString(temp.resolve("hytale/Assets.zip"), "");
    }

    private Path comparisonFile(String hyinitJarJson, String serverJarPath) throws IOException {
        String side = """
                {"name": "%s", "serverJar": "%s", "assets": "%s", "mods": [], "earlyMods": [],
                 "hyinitJar": %s, "jvmArgs": ["-Xmx4G"]}""";
        String json = "{\"a\": " + side.formatted("vanilla", serverJarPath, assets, "null")
                + ", \"b\": " + side.formatted("patched", serverJarPath, assets, hyinitJarJson) + "}";
        return Files.writeString(temp.resolve("comparison.json"), json);
    }

    @Test
    void readsAValidComparison() throws Exception {
        Comparison comparison = Comparison.read(comparisonFile("null", serverJar.toString()));
        assertEquals("vanilla", comparison.side("A").name());
        assertEquals("patched", comparison.side("B").name());
        assertEquals(serverJar, comparison.side("A").serverJar());
        assertEquals(List.of("-Xmx4G"), comparison.side("B").jvmArgs());
    }

    @Test
    void missingFileFailsNamingThePath() throws Exception {
        String wrong = temp.resolve("hytale/HytaleSrever.jar").toString();
        var e = assertThrows(InvalidFormatException.class, () -> Comparison.read(comparisonFile("null", wrong)));
        assertTrue(e.getMessage().contains(wrong), e.getMessage());
    }

    @Test
    void hyinitWithoutTheServerNextToItFails() throws Exception {
        Files.createDirectories(temp.resolve("elsewhere"));
        Path hyinit = Files.writeString(temp.resolve("elsewhere/Hyinit-0.2.1.jar"), "");
        var e = assertThrows(InvalidFormatException.class,
                () -> Comparison.read(comparisonFile("\"" + hyinit + "\"", serverJar.toString())));
        assertTrue(e.getMessage().contains("HytaleServer.jar"), e.getMessage());
    }

    @Test
    void tildeMeansTheHomeDirectory() throws Exception {
        String originalHome = System.getProperty("user.home");
        try {
            System.setProperty("user.home", temp.toString());
            Comparison comparison = Comparison.read(comparisonFile("null", "~/hytale/HytaleServer.jar"));
            assertEquals(serverJar, comparison.side("A").serverJar());
        } finally {
            System.setProperty("user.home", originalHome);
        }
    }
}
