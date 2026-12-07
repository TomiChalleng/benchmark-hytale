package io.github.tomichalleng.benchmark.orchestrator;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Turns the words typed after {@code bench} into a {@link Command}. */
public final class CliArguments {

    public static final String USAGE = """
            usage: bench quick <scenario name or .json file> --comparison <file> [--agent <jar>] [--work-dir <tmpfs folder>]
                   bench compare <results directory>
                   bench prepare-world <scenario name or .json file> --comparison <file> --output <folder> [--agent <jar>]""";

    /** Where Gradle leaves the agent JAR ({@code ./gradlew :agent:shadowJar}). */
    static final Path DEFAULT_AGENT_JAR = Path.of("agent/build/libs/benchmark-agent.jar");

    /** Where the runs happen by default: /dev/shm is tmpfs on any Linux (decision 0005). */
    static final Path DEFAULT_WORK_DIR = Path.of("/dev/shm/benchmark-hytale");

    private static final Path SCENARIOS = Path.of("scenarios");

    private CliArguments() {
    }

    /**
     * @throws IllegalArgumentException if the arguments are not valid; the message
     *                                  says what is wrong and ends with {@link #USAGE}
     */
    public static Command parse(String[] args) {
        if (args.length == 0) {
            throw usage("no command given");
        }
        List<String> rest = List.of(args).subList(1, args.length);
        return switch (args[0]) {
            case "quick" -> parseQuick(rest);
            case "compare" -> parseCompare(rest);
            case "prepare-world" -> parsePrepareWorld(rest);
            default -> throw usage("unknown command '" + args[0] + "'");
        };
    }

    private static Command parseQuick(List<String> args) {
        Map<String, String> options = new HashMap<>();
        List<String> positional = split(args, Set.of("--comparison", "--agent", "--work-dir"), options);
        if (positional.size() != 1) {
            throw usage("bench quick needs exactly one scenario (got " + positional.size() + ")");
        }
        if (!options.containsKey("--comparison")) {
            throw usage("missing --comparison");
        }
        Path workDir = options.containsKey("--work-dir") ? Path.of(options.get("--work-dir")) : DEFAULT_WORK_DIR;
        return new Command.Quick(scenarioPath(positional.get(0)), Path.of(options.get("--comparison")), agentJar(options),
                workDir);
    }

    private static Path agentJar(Map<String, String> options) {
        return options.containsKey("--agent") ? Path.of(options.get("--agent")) : DEFAULT_AGENT_JAR;
    }

    private static Command parsePrepareWorld(List<String> args) {
        Map<String, String> options = new HashMap<>();
        List<String> positional = split(args, Set.of("--comparison", "--agent", "--output"), options);
        if (positional.size() != 1) {
            throw usage("bench prepare-world needs exactly one scenario (got " + positional.size() + ")");
        }
        for (String required : List.of("--comparison", "--output")) {
            if (!options.containsKey(required)) {
                throw usage("missing " + required);
            }
        }
        return new Command.PrepareWorld(scenarioPath(positional.get(0)), Path.of(options.get("--comparison")),
                agentJar(options), Path.of(options.get("--output")));
    }

    private static Command parseCompare(List<String> args) {
        List<String> positional = split(args, Set.of(), new HashMap<>());
        if (positional.size() != 1) {
            throw usage("bench compare needs exactly one results directory (got " + positional.size() + ")");
        }
        return new Command.Compare(Path.of(positional.get(0)));
    }

    /**
     * Separates {@code --option value} pairs (stored in {@code options}) from the
     * other words, which are returned in order.
     */
    private static List<String> split(List<String> args, Set<String> known, Map<String, String> options) {
        List<String> positional = new ArrayList<>();
        for (int i = 0; i < args.size(); i++) {
            String arg = args.get(i);
            if (!arg.startsWith("--")) {
                positional.add(arg);
            } else if (!known.contains(arg)) {
                throw usage("unknown option '" + arg + "'");
            } else if (i + 1 == args.size()) {
                throw usage(arg + " needs a value");
            } else if (options.put(arg, args.get(++i)) != null) {
                throw usage(arg + " given twice");
            }
        }
        return positional;
    }

    /** {@code idle} means {@code scenarios/idle.json}; anything ending in {@code .json} is a path. */
    private static Path scenarioPath(String text) {
        return text.endsWith(".json") ? Path.of(text) : SCENARIOS.resolve(text + ".json");
    }

    private static IllegalArgumentException usage(String problem) {
        return new IllegalArgumentException(problem + "\n" + USAGE);
    }
}
