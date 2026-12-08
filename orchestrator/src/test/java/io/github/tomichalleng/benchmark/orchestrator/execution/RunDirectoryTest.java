package io.github.tomichalleng.benchmark.orchestrator.execution;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.tomichalleng.benchmark.format.JsonFormat;
import io.github.tomichalleng.benchmark.format.RunConfig;
import io.github.tomichalleng.benchmark.format.Scenario;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Each run gets a fresh directory: a copy of the reference world, the mods and the agent's config. */
class RunDirectoryTest {

    private static final Scenario SCENARIO = new Scenario("idle", "idle", "quick", "worlds/base", 1L, 15, 30, 3, 0.05, Map.of(), Map.of(), List.of(), null);

    @TempDir
    Path temp;

    private Path referenceWorld;
    private Path agentJar;
    private Path mod;
    private Path results;

    @BeforeEach
    void createInputs() throws IOException {
        referenceWorld = temp.resolve("worlds/base");
        Files.createDirectories(referenceWorld.resolve("worlds/default"));
        Files.writeString(referenceWorld.resolve("worlds/default/config.json"), "{\"Seed\": 1}");
        agentJar = Files.writeString(temp.resolve("agent-0.1.0-all.jar"), "agent");
        mod = Files.writeString(temp.resolve("SomeMod.jar"), "mod");
        results = temp.resolve("results/run1");
    }

    private Configuration configuration(List<Path> mods, List<Path> earlyMods) {
        return new Configuration("vanilla", temp.resolve("HytaleServer.jar"), temp.resolve("Assets.zip"),
                mods, earlyMods, null, List.of());
    }

    @Test
    void prepareCopiesWorldModsAndAgentConfig() throws Exception {
        Path runDir = RunDirectory.prepare(results, new PlannedRun("A", 1), configuration(List.of(mod), List.of()),
                referenceWorld, agentJar, SCENARIO, "measure");

        assertEquals(results.resolve("A-1"), runDir);
        assertEquals("{\"Seed\": 1}", Files.readString(runDir.resolve("universe/worlds/default/config.json")));
        assertEquals("agent", Files.readString(runDir.resolve("mods/benchmark-agent.jar")));
        assertEquals("mod", Files.readString(runDir.resolve("mods/SomeMod.jar")));
        assertFalse(Files.exists(runDir.resolve("earlyplugins")), "no early mods, so no earlyplugins folder");

        RunConfig config = JsonFormat.readRunConfig(Files.readString(runDir.resolve("benchmark-agent.json")));
        assertEquals(new RunConfig(SCENARIO, runDir.resolve("result.json").toString(), "measure"), config);
    }

    @Test
    void earlyModsGoToEarlyPlugins() throws Exception {
        Path runDir = RunDirectory.prepare(results, new PlannedRun("B", 2), configuration(List.of(), List.of(mod)),
                referenceWorld, agentJar, SCENARIO, "measure");
        assertTrue(Files.exists(runDir.resolve("earlyplugins/SomeMod.jar")));
    }

    @Test
    void theReferenceWorldIsNotModified() throws Exception {
        Path runDir = RunDirectory.prepare(results, new PlannedRun("A", 1), configuration(List.of(), List.of()),
                referenceWorld, agentJar, SCENARIO, "measure");
        Files.writeString(runDir.resolve("universe/worlds/default/config.json"), "changed by the server");
        assertEquals("{\"Seed\": 1}", Files.readString(referenceWorld.resolve("worlds/default/config.json")));
    }

    @Test
    void prepareOnAnExistingDirectoryFails() throws Exception {
        Files.createDirectories(results.resolve("A-1"));
        assertThrows(IOException.class, () -> RunDirectory.prepare(results, new PlannedRun("A", 1),
                configuration(List.of(), List.of()), referenceWorld, agentJar, SCENARIO, "measure"));
    }
}
