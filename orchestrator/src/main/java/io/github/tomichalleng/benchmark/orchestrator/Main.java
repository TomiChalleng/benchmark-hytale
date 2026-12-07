package io.github.tomichalleng.benchmark.orchestrator;

import io.github.tomichalleng.benchmark.format.InvalidFormatException;
import io.github.tomichalleng.benchmark.format.JsonFormat;
import io.github.tomichalleng.benchmark.format.Scenario;
import io.github.tomichalleng.benchmark.orchestrator.execution.Comparison;
import io.github.tomichalleng.benchmark.orchestrator.execution.RunFailedException;
import io.github.tomichalleng.benchmark.orchestrator.execution.ServerCommand;
import io.github.tomichalleng.benchmark.orchestrator.machine.MachineReader;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;

/** Entry point of the {@code bench} command. */
public final class Main {

    /** Exit codes, as in other command-line tools: 0 all went well, 1 the work failed, 2 wrong arguments. */
    private static final int OK = 0;
    private static final int FAILED = 1;
    private static final int USAGE = 2;

    private Main() {
    }

    public static void main(String[] args) {
        System.exit(run(args));
    }

    static int run(String[] args) {
        Command command;
        try {
            command = CliArguments.parse(args);
        } catch (IllegalArgumentException e) {
            System.err.println(e.getMessage());
            return USAGE;
        }
        try {
            // Command is sealed: the compiler checks that every kind of command has its case.
            switch (command) {
                case Command.Quick quick -> quick(quick);
                case Command.Compare compare -> System.out.println("Report: " + QuickRunner.compare(compare.resultsDir()));
                case Command.PrepareWorld prepare -> prepareWorld(prepare);
            }
            return OK;
        } catch (RunFailedException e) {
            System.err.println("ERROR: " + e.getMessage());
            System.err.println("The comparison was aborted and no report was written.");
            return FAILED;
        } catch (NoSuchFileException e) {
            System.err.println("ERROR: not found: " + e.getMessage());
            return FAILED;
        } catch (IOException | InvalidFormatException | IllegalArgumentException | IllegalStateException e) {
            System.err.println("ERROR: " + e.getMessage());
            return FAILED;
        }
    }

    private static void quick(Command.Quick command) throws IOException, InvalidFormatException, RunFailedException {
        Scenario scenario = JsonFormat.readScenario(Files.readString(command.scenario()));
        Comparison comparison = Comparison.read(command.comparison());
        QuickRunner runner = new QuickRunner(Path.of("results"), command.workDir(), ServerCommand::build,
                MachineReader.ofThisMachine());
        // Ctrl+C makes the JVM run its shutdown hooks before exiting: this one stops the
        // server of the current run, so no orphan server adds noise to the next test.
        Runtime.getRuntime().addShutdownHook(new Thread(runner::stop, "stop-server"));
        Path dir = runner.run(scenario, comparison, command.agentJar());
        System.out.println("Report: " + dir.resolve("report.md"));
    }

    private static void prepareWorld(Command.PrepareWorld command)
            throws IOException, InvalidFormatException, RunFailedException {
        Scenario scenario = JsonFormat.readScenario(Files.readString(command.scenario()));
        Comparison comparison = Comparison.read(command.comparison());
        WorldPreparer preparer = new WorldPreparer(Path.of("results"), ServerCommand::build);
        Runtime.getRuntime().addShutdownHook(new Thread(preparer::stop, "stop-server"));
        System.out.println("Preparing the world of " + scenario.name() + " with configuration " + comparison.a().name());
        Path world = preparer.prepare(scenario, comparison.a(), command.agentJar(), command.output());
        System.out.println("World ready: " + world);
        Path expected = Path.of(scenario.referenceWorld()).toAbsolutePath().normalize();
        if (!expected.equals(world)) {
            System.out.println("Note: the scenario expects its world at " + expected);
        }
    }
}
