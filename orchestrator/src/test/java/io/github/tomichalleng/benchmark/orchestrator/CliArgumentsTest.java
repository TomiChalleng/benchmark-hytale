package io.github.tomichalleng.benchmark.orchestrator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import org.junit.jupiter.api.Test;

/** Turning the words typed after {@code bench} into a {@link Command}. */
class CliArgumentsTest {

    private static Command parse(String... args) {
        return CliArguments.parse(args);
    }

    @Test
    void parsesQuick() {
        Command command = parse("quick", "my/idle.json", "--comparison", "c.json", "--agent", "a.jar");
        assertEquals(new Command.Quick(Path.of("my/idle.json"), Path.of("c.json"), Path.of("a.jar")), command);
    }

    @Test
    void nameIsResolvedInScenarios() {
        var command = (Command.Quick) parse("quick", "idle", "--comparison", "c.json");
        assertEquals(Path.of("scenarios/idle.json"), command.scenario());
    }

    @Test
    void agentDefaultsToTheGradleBuild() {
        var command = (Command.Quick) parse("quick", "idle", "--comparison", "c.json");
        assertEquals(Path.of("agent/build/libs/benchmark-agent.jar"), command.agentJar());
    }

    @Test
    void missingComparisonShowsUsage() {
        var e = assertThrows(IllegalArgumentException.class, () -> parse("quick", "idle"));
        assertTrue(e.getMessage().contains("--comparison"), e.getMessage());
        assertTrue(e.getMessage().contains("usage: bench quick"), e.getMessage());
    }

    @Test
    void unknownOptionShowsUsage() {
        var e = assertThrows(IllegalArgumentException.class,
                () -> parse("quick", "idle", "--comparison", "c.json", "--agnet", "a.jar"));
        assertTrue(e.getMessage().contains("--agnet"), e.getMessage());
        assertTrue(e.getMessage().contains("usage: bench quick"), e.getMessage());
    }

    @Test
    void parsesCompare() {
        assertEquals(new Command.Compare(Path.of("results/x")), parse("compare", "results/x"));
    }

    @Test
    void unknownCommandShowsUsage() {
        var e = assertThrows(IllegalArgumentException.class, () -> parse("frobnicate"));
        assertTrue(e.getMessage().contains("frobnicate"), e.getMessage());
        assertTrue(e.getMessage().contains("usage: bench quick"), e.getMessage());
    }
}
