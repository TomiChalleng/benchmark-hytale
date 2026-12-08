package io.github.tomichalleng.benchmark.orchestrator.report;

import io.github.tomichalleng.benchmark.format.ComparisonSpec;
import io.github.tomichalleng.benchmark.format.ConfigurationSpec;
import io.github.tomichalleng.benchmark.format.MachineConditions;
import io.github.tomichalleng.benchmark.format.Scenario;
import io.github.tomichalleng.benchmark.orchestrator.statistics.Interval;
import io.github.tomichalleng.benchmark.orchestrator.statistics.MetricComparison;
import io.github.tomichalleng.benchmark.orchestrator.statistics.RunRecord;
import io.github.tomichalleng.benchmark.orchestrator.statistics.Verdict;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * Writes the comparison report in Markdown, readable on GitHub.
 *
 * <p>Every number goes through {@link String#format(Locale, String, Object...)} with
 * {@link Locale#ROOT}, so the report is the same on every machine, whatever its language.
 */
public final class MarkdownReport {

    /** The group of per-system timings: dozens of metrics, so only the most expensive are shown. */
    static final String SYSTEMS_GROUP = "Systems";
    /** The fake players' packets per type: about 200 types, most of them sending nothing. */
    static final String PACKETS_GROUP = "Packets";
    static final int SHOWN_SYSTEMS = 10;

    /** Written wherever a value is not available. */
    private static final String DASH = "—";

    /** Order of the lines in the summary: good news first, then bad news, then the rest. */
    private static final List<Verdict> SUMMARY_ORDER = List.of(
            Verdict.IMPROVEMENT, Verdict.LIKELY_IMPROVEMENT,
            Verdict.REGRESSION, Verdict.LIKELY_REGRESSION,
            Verdict.NO_CHANGE, Verdict.INCONCLUSIVE, Verdict.NOT_JUDGED,
            Verdict.MISSING_IN_A, Verdict.MISSING_IN_B);

    private MarkdownReport() {
    }

    /**
     * @param scenario   the scenario (its name, mode, workload, calibration and world settings are printed)
     * @param comparison what A and B were
     * @param metrics    one comparison per metric, already in the order they should appear
     * @param runs       the runs, in the order they were executed
     * @param parameters the statistical settings
     */
    public static String generate(Scenario scenario, ComparisonSpec comparison, List<MetricComparison> metrics,
            List<RunRecord> runs, StatisticsParameters parameters) {
        StringBuilder out = new StringBuilder();
        out.append("# Report: ").append(scenario.name()).append(" (").append(scenario.mode()).append(")\n");
        appendWarnings(out, scenario, runs);
        appendSummary(out, metrics);
        appendMetricGroups(out, metrics);
        appendNotes(out, runs);
        appendMachineConditions(out, runs);
        appendConfigurations(out, comparison);
        appendParameters(out, parameters, scenario);
        return out.toString();
    }

    private static void appendWarnings(StringBuilder out, Scenario scenario, List<RunRecord> runs) {
        List<String> lines = new ArrayList<>();
        if (scenario.calibration() == null) {
            lines.add("- Scenario not calibrated: its runs per side, threshold and metrics without a verdict"
                    + " were not set by a noise test, so its verdicts may include false positives.");
        }
        for (RunRecord run : runs) {
            for (String warning : run.conditions().warnings()) {
                lines.add("- " + run.name() + ": " + warning);
            }
        }
        if (lines.isEmpty()) {
            return;
        }
        startSection(out, "Warnings");
        lines.forEach(line -> out.append(line).append('\n'));
    }

    private static void appendSummary(StringBuilder out, List<MetricComparison> metrics) {
        startSection(out, "Summary");
        for (Verdict verdict : SUMMARY_ORDER) {
            List<MetricComparison> withVerdict = metrics.stream().filter(m -> m.verdict() == verdict).toList();
            if (withVerdict.isEmpty()) {
                continue;
            }
            // Systems and packet types that are not judged are counted, not named: there are dozens.
            List<String> names = withVerdict.stream()
                    .filter(m -> verdict != Verdict.NOT_JUDGED || !isCounted(m))
                    .map(MetricComparison::name).toList();
            List<String> counts = new ArrayList<>();
            long systems = countIn(withVerdict, verdict, SYSTEMS_GROUP);
            long packets = countIn(withVerdict, verdict, PACKETS_GROUP);
            if (systems > 0) {
                counts.add(systems + " systems");
            }
            if (packets > 0) {
                counts.add(packets + " packet metrics");
            }
            out.append("- **").append(capitalize(verdict.text())).append(":** ").append(String.join(", ", names));
            if (!counts.isEmpty()) {
                out.append(names.isEmpty() ? "" : " and ").append(String.join(" and ", counts));
            }
            out.append('\n');
        }
    }

    private static void appendMetricGroups(StringBuilder out, List<MetricComparison> metrics) {
        // LinkedHashMap keeps the groups in the order they first appear.
        Map<String, List<MetricComparison>> byGroup = new LinkedHashMap<>();
        for (MetricComparison metric : metrics) {
            byGroup.computeIfAbsent(metric.group(), group -> new ArrayList<>()).add(metric);
        }
        for (Map.Entry<String, List<MetricComparison>> group : byGroup.entrySet()) {
            startSection(out, group.getKey());
            out.append("| Metric | Unit | Median A | Median B | Difference | 95 % CI | Verdict | Detectable from |\n");
            out.append("|---|---|---|---|---|---|---|---|\n");
            List<MetricComparison> rows = switch (group.getKey()) {
                case SYSTEMS_GROUP -> mostExpensive(group.getValue());
                case PACKETS_GROUP -> group.getValue().stream().filter(m -> !zeroOnBothSides(m)).toList();
                default -> group.getValue();
            };
            for (MetricComparison m : rows) {
                row(out, m.name(), m.unit(), number(m.medianA()), number(m.medianB()),
                        difference(m), interval(m.interval()), m.verdict().text(), detectable(m.detectableEffect()));
            }
            int leftOut = group.getValue().size() - rows.size();
            if (leftOut > 0) {
                String what = group.getKey().equals(SYSTEMS_GROUP) ? " cheaper systems"
                        : " rows of packet types that sent nothing";
                out.append('\n').append(leftOut).append(what)
                        .append(" are left out here; every run's result.json has them all.\n");
            }
        }
    }

    private static boolean isCounted(MetricComparison m) {
        return m.group().equals(SYSTEMS_GROUP) || m.group().equals(PACKETS_GROUP);
    }

    private static long countIn(List<MetricComparison> metrics, Verdict verdict, String group) {
        return verdict != Verdict.NOT_JUDGED ? 0 : metrics.stream().filter(m -> m.group().equals(group)).count();
    }

    private static boolean zeroOnBothSides(MetricComparison m) {
        return m.medianA() != null && m.medianA() == 0 && m.medianB() != null && m.medianB() == 0;
    }

    /** The {@value #SHOWN_SYSTEMS} systems with the largest median on either side, most expensive first. */
    private static List<MetricComparison> mostExpensive(List<MetricComparison> systems) {
        return systems.stream()
                .sorted(Comparator.comparingDouble(MarkdownReport::largerMedian).reversed()
                        .thenComparing(MetricComparison::name))
                .limit(SHOWN_SYSTEMS)
                .toList();
    }

    private static double largerMedian(MetricComparison m) {
        double a = m.medianA() == null ? Double.NEGATIVE_INFINITY : m.medianA();
        double b = m.medianB() == null ? Double.NEGATIVE_INFINITY : m.medianB();
        return Math.max(a, b);
    }

    /** Each distinct note once, with the runs that have it, or "(all runs)"; nothing if there are none. */
    private static void appendNotes(StringBuilder out, List<RunRecord> runs) {
        // LinkedHashMap keeps the notes in the order they first appear.
        Map<String, List<String>> runsByNote = new LinkedHashMap<>();
        for (RunRecord run : runs) {
            for (String note : run.result().notes()) {
                List<String> names = runsByNote.computeIfAbsent(note, n -> new ArrayList<>());
                if (!names.contains(run.name())) {
                    names.add(run.name());
                }
            }
        }
        if (runsByNote.isEmpty()) {
            return;
        }
        startSection(out, "Notes");
        runsByNote.forEach((note, names) -> out.append("- ").append(note)
                .append(names.size() == runs.size() ? " (all runs)" : " (" + String.join(", ", names) + ")")
                .append('\n'));
    }

    private static void appendMachineConditions(StringBuilder out, List<RunRecord> runs) {
        startSection(out, "Machine conditions");
        out.append("| Run | Hytale | Java | CPU | Kernel | Governor | Turbo | Mean freq. (MHz) | Base freq. (MHz) | Max temp. (°C) | AC power |\n");
        out.append("|---|---|---|---|---|---|---|---|---|---|---|\n");
        for (RunRecord run : runs) {
            MachineConditions c = run.conditions();
            row(out, run.name(), run.result().hytaleVersion(), run.result().javaVersion(),
                    text(c.cpuModel()), text(c.kernelVersion()), text(c.governor()), yesNo(c.turboBoost()),
                    format("%.0f", c.meanFrequencyMhz()), format("%.0f", c.baseFrequencyMhz()),
                    format("%.1f", c.maxTemperatureC()), yesNo(c.onAcPower()));
        }
    }

    private static void appendConfigurations(StringBuilder out, ComparisonSpec comparison) {
        startSection(out, "Configurations");
        out.append("| Side | Name | Server | Assets | Mods | Early mods | Hyinit | JVM arguments |\n");
        out.append("|---|---|---|---|---|---|---|---|\n");
        configurationRow(out, "A", comparison.a());
        configurationRow(out, "B", comparison.b());
    }

    private static void configurationRow(StringBuilder out, String side, ConfigurationSpec c) {
        row(out, side, c.name(), c.serverJar(), c.assets(), list(c.mods(), ", "), list(c.earlyMods(), ", "),
                text(c.hyinitJar()), list(c.jvmArgs(), " "));
    }

    /** The items joined, or "none". */
    private static String list(List<String> items, String separator) {
        return items.isEmpty() ? "none" : String.join(separator, items);
    }

    private static void appendParameters(StringBuilder out, StatisticsParameters p, Scenario scenario) {
        startSection(out, "Parameters");
        out.append("- Workload: ").append(scenario.workload()).append('\n');
        out.append("- Calibration: ").append(scenario.calibration() == null ? "none" : scenario.calibration()).append('\n');
        out.append("- Runs per side: ").append(p.runsPerSide()).append('\n');
        out.append(String.format(Locale.ROOT, "- Relative threshold: %.1f %%\n", 100 * p.relativeThreshold()));
        out.append("- Judged metrics: ").append(list(scenario.judgedMetrics(), ", ")).append('\n');
        out.append(String.format(Locale.ROOT, "- Bootstrap: %d resamples, %.0f %% confidence, seed %d\n",
                p.resamples(), 100 * p.level(), p.seed()));
        out.append("- Detectable effect: 80 % power, Monte Carlo from each comparison's noise (approximate)\n");
        out.append("- Scenario: warm-up ").append(scenario.warmupSeconds()).append(" s, measurement ")
                .append(scenario.measurementSeconds()).append(" s, seed ").append(scenario.seed())
                .append(", reference world ").append(scenario.referenceWorld()).append('\n');
        out.append("- Scenario parameters: ").append(scenarioParameters(scenario)).append('\n');
        out.append("- Players: ").append(players(scenario)).append('\n');
        out.append("- World settings: ").append(worldSettings(scenario)).append('\n');
    }

    /** "inFlight=8, mode=fly", in name order; whole numbers without decimals; "none" if there are none. */
    private static String scenarioParameters(Scenario scenario) {
        if (scenario.parameters().isEmpty()) {
            return "none";
        }
        List<String> pairs = new ArrayList<>();
        new TreeMap<>(scenario.parameters()).forEach((key, value) -> pairs.add(key + "=" + switch (value) {
            case Double number when number == Math.rint(number) -> String.valueOf(number.longValue());
            default -> String.valueOf(value);
        }));
        return String.join(", ", pairs);
    }

    /**
     * The fake players, from the scenario's {@code players} parameter. Without players the world
     * sleeps between ticks; with them it spin-waits (decision 0002, Q10), so the two never compare.
     */
    private static String players(Scenario scenario) {
        if (!(scenario.parameters().get("players") instanceof Double count)) {
            return "none (worlds tick in idle mode)";
        }
        long n = count.longValue();
        return n + (n == 1 ? " fake player" : " fake players") + " (worlds tick in active mode)";
    }

    /** "ForcedWeather=Zone1_Sunny, IsGameTimePaused=true", in name order; "none" if there are none. */
    private static String worldSettings(Scenario scenario) {
        if (scenario.worldSettings().isEmpty()) {
            return "none";
        }
        List<String> pairs = new ArrayList<>();
        new TreeMap<>(scenario.worldSettings()).forEach((key, value) -> pairs.add(key + "=" + value));
        return String.join(", ", pairs);
    }

    // ---------- small helpers ----------

    /** A blank line, the heading, and another blank line. */
    private static void startSection(StringBuilder out, String title) {
        out.append("\n## ").append(title).append("\n\n");
    }

    private static void row(StringBuilder out, String... cells) {
        out.append("| ").append(String.join(" | ", cells)).append(" |\n");
    }

    /** "-100.00 (-10.0 %)"; without the percentage when A's median is 0 or missing. */
    private static String difference(MetricComparison m) {
        if (m.interval() == null) {
            return DASH;
        }
        double estimate = m.interval().estimate();
        String absolute = signed(estimate);
        if (m.medianA() == null || m.medianA() == 0) {
            return absolute;
        }
        double percent = 100 * estimate / Math.abs(m.medianA());
        return absolute + String.format(Locale.ROOT, " (%+.1f %%)", noNegativeZero(percent));
    }

    /** "~6.0 %", "> 100 %" when even 100 % is not found reliably, or a dash. */
    private static String detectable(Double effect) {
        if (effect == null) {
            return DASH;
        }
        if (effect.isInfinite()) {
            return "> 100 %";
        }
        return String.format(Locale.ROOT, "~%.1f %%", 100 * effect);
    }

    private static String interval(Interval ci) {
        if (ci == null) {
            return DASH;
        }
        return "[" + signed(ci.lower()) + ", " + signed(ci.upper()) + "]";
    }

    private static String number(Double value) {
        return format("%.2f", value);
    }

    private static String signed(double value) {
        return String.format(Locale.ROOT, "%+.2f", noNegativeZero(value));
    }

    /** Formats a value that may be missing. */
    private static String format(String pattern, Double value) {
        return value == null ? DASH : String.format(Locale.ROOT, pattern, value);
    }

    private static String text(String value) {
        return value == null ? DASH : value;
    }

    private static String yesNo(Boolean value) {
        if (value == null) {
            return DASH;
        }
        return value ? "yes" : "no";
    }

    private static String capitalize(String s) {
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    /** In floating point, -0.0 exists and would print as "-0.00"; adding 0.0 turns it into +0.0. */
    private static double noNegativeZero(double value) {
        return value + 0.0;
    }
}
