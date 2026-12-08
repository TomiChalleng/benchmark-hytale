package io.github.tomichalleng.benchmark.orchestrator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.tomichalleng.benchmark.format.JsonFormat;
import io.github.tomichalleng.benchmark.format.RunResult;
import io.github.tomichalleng.benchmark.format.Scenario;
import io.github.tomichalleng.benchmark.orchestrator.execution.Comparison;
import io.github.tomichalleng.benchmark.orchestrator.execution.Configuration;
import io.github.tomichalleng.benchmark.orchestrator.execution.RunFailedException;
import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * {@code bench prepare-world}: boot configuration A once in prepare mode, on a new
 * world with the scenario's seed and world settings, and keep the world it creates.
 */
class WorldPreparerTest {

    /** What the agent writes in prepare mode: no metrics, no error. */
    private static final String EMPTY_RESULT =
            JsonFormat.write(new RunResult(RunResult.SCHEMA_VERSION, "idle", "0.7.7", "25", 0, List.of(), List.of(), null));
    private static final String DEFAULT_WORLD = "worlds/default";

    @TempDir
    Path temp;

    private Path workRoot;
    private Path agentJar;
    private Path output;
    private Comparison comparison;

    /** The configuration name and the agent's mode, for every server started. */
    private final List<String> started = new CopyOnWriteArrayList<>();

    @BeforeEach
    void createInputs() throws IOException {
        workRoot = temp.resolve("results");
        agentJar = Files.writeString(temp.resolve("benchmark-agent.jar"), "");
        output = temp.resolve("worlds/idle");
        comparison = new Comparison(configuration("vanilla"), configuration("patched"));
    }

    private Configuration configuration(String name) {
        return new Configuration(name, temp.resolve("HytaleServer.jar"), temp.resolve("Assets.zip"),
                List.of(), List.of(), null, List.of());
    }

    private static Scenario scenario() {
        return new Scenario("idle", "idle", "quick", "worlds/idle", 1234L, 0, 60, 3, 0.05, Map.of(),
                Map.of("IsGameTimePaused", true, "ForcedWeather", "Zone1_Sunny"), List.of(), null);
    }

    /**
     * A fake server with the given arguments. Like the real one, it "creates" the
     * world: a chunk file appears in the run's universe before it starts.
     */
    private WorldPreparer preparer(String... fakeServerArgs) {
        return preparer(Duration.ofSeconds(30), universe -> { }, fakeServerArgs);
    }

    /** Something the fake server does to the world, besides creating a chunk. */
    private interface WorldChange {
        void apply(Path universe) throws IOException;
    }

    private WorldPreparer preparer(Duration exitGrace, WorldChange change, String... fakeServerArgs) {
        CommandFactory fakeServer = (configuration, runDir, port) -> {
            try {
                String mode = JsonFormat.readRunConfig(Files.readString(runDir.resolve("benchmark-agent.json"))).mode();
                started.add(configuration.name() + " " + mode);
                Path universe = runDir.resolve("universe");
                Path chunks = Files.createDirectories(universe.resolve(DEFAULT_WORLD).resolve("chunks"));
                Files.writeString(chunks.resolve("0.0.region"), "terrain");
                change.apply(universe);
            } catch (Exception e) {
                throw new AssertionError(e);
            }
            return FakeServer.command(fakeServerArgs);
        };
        return new WorldPreparer(workRoot, fakeServer, exitGrace);
    }

    @Test
    void runsConfigurationAOnceInPrepareMode() throws Exception {
        preparer("write", EMPTY_RESULT).prepare(scenario(), comparison.a(), agentJar, output);

        assertEquals(List.of("vanilla prepare"), started);
    }

    @Test
    void writesSeedAndWorldSettingsIntoTheWorldConfig() throws Exception {
        preparer("write", EMPTY_RESULT).prepare(scenario(), comparison.a(), agentJar, output);

        // Tolerant of spaces: what matters is the field and its value.
        String config = Files.readString(output.resolve(DEFAULT_WORLD).resolve("config.json"));
        assertTrue(config.matches("(?s).*\"Seed\"\\s*:\\s*1234\\b.*"), config);
        assertTrue(config.matches("(?s).*\"IsGameTimePaused\"\\s*:\\s*true\\b.*"), config);
        assertTrue(config.matches("(?s).*\"ForcedWeather\"\\s*:\\s*\"Zone1_Sunny\".*"), config);
    }

    @Test
    void copiesTheWorldTheServerCreated() throws Exception {
        Path result = preparer("write", EMPTY_RESULT).prepare(scenario(), comparison.a(), agentJar, output);

        assertEquals(output.toAbsolutePath(), result);
        assertEquals("terrain", Files.readString(output.resolve(DEFAULT_WORLD).resolve("chunks/0.0.region")));
    }

    @Test
    void aFailingServerLeavesNoOutput() {
        var e = assertThrows(RunFailedException.class,
                () -> preparer("fail").prepare(scenario(), comparison.a(), agentJar, output));

        assertTrue(e.getMessage().contains("server.log"), e.getMessage());
        assertFalse(Files.exists(output));
    }

    @Test
    void aServerThatDoesNotExitByItselfLeavesNoOutput() {
        // Stopping it ourselves could cut it off while it saves the world.
        var e = assertThrows(RunFailedException.class, () -> preparer(Duration.ofSeconds(1), universe -> { },
                "write-and-hang", EMPTY_RESULT).prepare(scenario(), comparison.a(), agentJar, output));

        assertTrue(e.getMessage().contains("did not exit"), e.getMessage());
        assertFalse(Files.exists(output));
    }

    @Test
    void aServerThatExitsWithAnErrorLeavesNoOutput() {
        var e = assertThrows(RunFailedException.class, () -> preparer(Duration.ofSeconds(30), universe -> { },
                "write-and-exit", "1", EMPTY_RESULT).prepare(scenario(), comparison.a(), agentJar, output));

        assertTrue(e.getMessage().contains("code 1"), e.getMessage());
        assertFalse(Files.exists(output));
    }

    @Test
    void aWorldSavedWithOtherSettingsLeavesNoOutput() {
        // The server saves the world's config.json on shutdown: it must still be the scenario's.
        WorldChange otherWeather = universe -> Files.writeString(universe.resolve(DEFAULT_WORLD).resolve("config.json"),
                "{\"Seed\": 1234, \"IsGameTimePaused\": true, \"ForcedWeather\": \"Zone1_Rain\"}");

        var e = assertThrows(IllegalArgumentException.class, () -> preparer(Duration.ofSeconds(30), otherWeather,
                "write", EMPTY_RESULT).prepare(scenario(), comparison.a(), agentJar, output));

        assertTrue(e.getMessage().contains("ForcedWeather"), e.getMessage());
        assertFalse(Files.exists(output));
    }

    @Test
    void aFailedCopyLeavesNothingBehind() {
        // A link to nowhere cannot be copied, so the copy fails halfway.
        WorldChange brokenLink = universe -> Files.createSymbolicLink(
                universe.resolve(DEFAULT_WORLD).resolve("broken"), universe.resolve("nowhere"));

        assertThrows(IOException.class, () -> preparer(Duration.ofSeconds(30), brokenLink,
                "write", EMPTY_RESULT).prepare(scenario(), comparison.a(), agentJar, output));

        assertFalse(Files.exists(output));
        assertFalse(Files.exists(output.resolveSibling(output.getFileName() + ".partial")));
    }

    @Test
    void anExistingWorldIsNeverOverwritten() throws Exception {
        Files.createDirectories(output);
        Files.writeString(output.resolve("keep.txt"), "mine");

        assertThrows(FileAlreadyExistsException.class,
                () -> preparer("write", EMPTY_RESULT).prepare(scenario(), comparison.a(), agentJar, output));

        assertEquals(List.of(), started);
        assertEquals("mine", Files.readString(output.resolve("keep.txt")));
    }

    @Test
    void nothingStartsAfterStop() {
        WorldPreparer preparer = preparer("write", EMPTY_RESULT);
        preparer.stop();

        assertThrows(IllegalStateException.class, () -> preparer.prepare(scenario(), comparison.a(), agentJar, output));

        assertEquals(List.of(), started);
    }
}
