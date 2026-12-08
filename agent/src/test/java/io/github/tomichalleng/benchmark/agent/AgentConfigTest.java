package io.github.tomichalleng.benchmark.agent;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.tomichalleng.benchmark.format.JsonFormat;
import io.github.tomichalleng.benchmark.format.RunConfig;
import io.github.tomichalleng.benchmark.format.Scenario;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Reading what the orchestrator asks for. Without {@code -Dbenchmark.config} the
 * plugin does nothing, so installing it in a normal server is harmless.
 */
class AgentConfigTest {

    @TempDir
    Path temp;

    @AfterEach
    void clearProperty() {
        System.clearProperty(AgentConfig.PROPERTY);
    }

    @Test
    void withoutThePropertyThereIsNoConfig() throws Exception {
        System.clearProperty(AgentConfig.PROPERTY);
        assertEquals(Optional.empty(), AgentConfig.fromSystemProperty());
    }

    @Test
    void readsTheFileNamedByTheProperty() throws Exception {
        var scenario = new Scenario("idle", "idle", "quick", "worlds/idle", 1L, 10, 60, 3, 0.05, Map.of(), Map.of(), List.of(), null);
        var run = new RunConfig(scenario, "/runs/A-1/result.json", "measure");
        Path file = Files.writeString(temp.resolve("benchmark-agent.json"), JsonFormat.write(run));
        System.setProperty(AgentConfig.PROPERTY, file.toString());

        assertEquals(Optional.of(new AgentConfig(run)), AgentConfig.fromSystemProperty());
    }

    @Test
    void anUnreadableFileFailsNamingIt() {
        Path missing = temp.resolve("nope.json");
        System.setProperty(AgentConfig.PROPERTY, missing.toString());

        var e = assertThrows(Exception.class, AgentConfig::fromSystemProperty);

        assertTrue(e.getMessage().contains(missing.toString()), e.getMessage());
    }
}
