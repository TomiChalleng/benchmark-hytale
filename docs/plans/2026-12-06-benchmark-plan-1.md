# Benchmark — Implementation plan 1: from skeleton to the noise test

**Goal:** compare two configurations of the Hytale server with the focused scenario `chunks-generation` in quick mode (about 5 minutes when quality allows: quality comes first, user decision 2026-12-07) and get a statistical verdict per metric, validated by the noise test.

**Architecture:** three Gradle modules. `format` is the JSON contract between the agent and the orchestrator. `orchestrator` is the `bench` command-line tool: it prepares clean directories, launches servers alternating A and B, reads the results, runs the bootstrap and writes the report. `agent` is a Hytale plugin: it reads the configuration the orchestrator leaves for it, runs the scenario, measures, writes `result.json` and shuts the server down.

**Tech stack:** Java 25; Gradle 9.9.3 (Kotlin DSL, version catalog); JUnit Jupiter 6.1.3; Jackson 2.23.0; Shadow plugin `com.gradleup.shadow` 9.6.1 (only in `agent`); Hytale server 0.7.x as a local `compileOnly` dependency.

**Spec:** `docs/design/2026-12-06-benchmark-design.md`

**Note:** the project was switched to English after tasks 1 to 3 (decision 0003). Their text below describes what was built.

## Scope: this plan and the next ones

This plan covers steps 2 to 5 of the build order (§10 of the design) and adds a minimal sensitivity check.

**Change to the proposed order (decision 0001):** the first focused scenario is `chunks-generation`, not one with fake players. Generating a fixed set of chunks needs no fake players (risk 1), so we reach the noise test sooner and with fewer unknowns. The feasibility of fake players was studied in Task 2; they are built in plan 2.

- **Plan 2** (written when this one is finished): fake players; the focused scenarios `chunks-loading`, `ai`, `entities` and `network`; memory metrics with JFR; per-subsystem times; combined scenarios and full mode; full sensitivity test (criterion 3).
  Inputs already found in the server code (decision 0002): per-system timings in `Store.getSystemMetrics()` (Q7); fake players through a custom `PacketHandler`, which also gives the bytes per packet type for `network` (Q6); `KeepLoadedRegion` and `PregenerateRegion` world settings for `chunks-loading` (Q12); with fake players the world stops ticking in idle mode (Q10).
- **Plan 3:** world snapshot (§7.7).

## Plan review against the server code (2026-12-07)

After tasks 1 to 7, the remaining tasks were checked against the stable server code (decision 0002, Q10-Q14). Changes:

1. **Task 9:** the machine guide asks to copy each server version to its own folder outside the launcher (Q13), and `comparisons/example.json` points there.
2. **Task 11:** the agent's `manifest.json` declares `"ServerVersion": "*"` (Q11). `Scenario` gains a `worldSettings` field, which `bench prepare-world` writes into the reference world's `config.json` together with the seed, to silence sources of noise such as weather or the day cycle (Q12). [proposal]
3. **Task 11:** plan 1 scenarios have no players, so the world ticks in idle mode (Q10). This does not change how ticks are measured, but it is recorded in the report's parameters so that runs with and without players are never compared.
4. **Task 12:** the chunk centers move from chunk 2000 to about chunk 200 (6,400 blocks), close enough to be ordinary terrain; the first real run confirms what is there.

## Second review, after Task 10 (2026-12-07)

With what was learned in Tasks 10 and 11 and a second look at the stable server code (decision 0002, Q15):

1. Tasks 4 to 10 are marked done; Tasks 10 and 11 now describe what was built, with the decisions taken while building it (for example `QuickRunner.stop()`, `bench compare` reading `A-1/benchmark-agent.json`, `AgentFlow` receiving the Hytale version, `prepare` mode writing an empty result).
2. Task 11 is split into three pieces; the plugin piece gains `SystemScheduler` (it was missing) and the details of reading the tick metric found in Q15.
3. The manual checks of Task 9 (machine readings) and Task 10 (Ctrl+C) move to Task 11's first real run, since there is nothing real to run before.
4. The first real run no longer expects zero `likely` verdicts: with 3 runs per side some are expected from noise alone (Task 13).
5. The test laptop has a small system disk: server copies, worlds, results and the Gradle cache live on the large disk (see `STATUS.md`). The machine guide gains this and the Java requirement (a JDK 25, not only a JRE).
6. Review focus: new tests from Task 10 added, and a sixth item for relative paths.
7. Decision 0005 (the user's, after looking at other benchmarks): in quick mode, run directories live on tmpfs. It becomes the first piece of Task 12. The notes Tasks 13 and 14 write become 0006 and 0007 (later 0007 and 0008, after decision 0006 closed Task 12).
8. Whole-branch review by a separate reviewer (after Task 11c): fixed the three important findings (reference worlds checked against the scenario in the agent, before quick runs and after `prepare-world`; `prepare-world` requires a clean exit and copies atomically; results save `comparison.json` and the report lists A and B) and five small ones (nearest-rank floating point, tick buffer coverage, `nanoTime` deadlines, `bench quick` refuses full-mode scenarios, guide formatting). Deferred to their tasks: see Tasks 12 and 13.

## Global constraints

- Java 25 in every module (Gradle toolchain `JavaLanguageVersion.of(25)`).
- Target version: Hytale Update 7 (0.7.x) stable. When there is a pre-release, the real-run step of Task 12 is repeated against it before it becomes stable.
- MIT license. Never committed: `HytaleServer.jar`, `Assets.zip`, generated worlds or fragments of the Shared Source code. Decision notes cite only class names, method names and file paths. `.gitignore` excludes `*.jar` (except `gradle/wrapper/gradle-wrapper.jar`), `*.zip`, `worlds/`, `results/` and `comparisons/*.local.json`.
- The path to `HytaleServer.jar` lives in `~/.gradle/gradle.properties` as `hytale.serverJar=<path>`, outside the repository.
- Tick budget: 33 ms (30 TPS).
- Verdicts, with this exact text in the report: `improvement`, `regression`, `no change`, `inconclusive`; in quick mode, `likely improvement` and `likely regression`; for metrics present on only one side, `missing in A` and `missing in B`; for metrics a scenario lists in `metricsWithoutVerdict` (too noisy to judge), `not judged`, still with their medians and interval.
- Statistics: difference of medians B − A; percentile bootstrap confidence interval at 95 %; 10,000 resamples; fixed seed (42), recorded in the report.
- Every path given to the server (command line and `benchmark-agent.json`) is absolute, because the server's working directory is its run directory.
- Percentiles: nearest-rank method (`sorted[ceil(p·n/100) − 1]`), the same in the agent and in the orchestrator.
- Root package `io.github.tomichalleng.benchmark`. Command `bench`. Everything in the repository in English (decision 0003).
- Numbers in the report use `Locale.ROOT`, so they do not depend on the system language.
- Way of working (§9): in each task, the tests are shown to the user before writing the code, and the user's approval is awaited. No explanations unless the user asks (user decision, 2026-12-07). Each task can be reviewed in 10-15 minutes. `STATUS.md` is updated at the end of the session.
- Nothing is measured silently. If a run fails, the comparison aborts with a message naming the run and the path of its `server.log`.

## Review focus

1. **A run without `result.json`** (the server does not start, the agent fails or time runs out): the comparison aborts and the message names the run and its log; it never computes with fewer runs. Tests: Task 8, `missingResultAbortsWithTheLogPath`; Task 10, `aFailedRunAbortsWithoutAReport`, `unreadableResultAbortsNamingTheRun` and `compareRefusesAnAbortedComparison`.
2. **A Hytale update breaks the tick source or the chunk API:** the agent writes `result.json` with a non-null `error` and the orchestrator aborts showing that text. Tests: Task 3, `resultWithAnErrorIsReadAndExposed`; Task 10, `resultWithAnErrorAborts`; Task 11, `unavailableTickSourceProducesAResultWithAnError` and `anUnexpectedExceptionProducesAResultWithAnError`.
3. **The user interrupts with Ctrl+C:** no orphan server is left behind to add noise to the next test. Tests: Task 8, `closeKillsTheProcessAndItsChildren`; Task 10, `stopKillsTheActiveServer` and `nothingStartsAfterStop` (also for `prepare-world`); manual check in Task 11's first real run.
4. **A metric whose median in A is zero** (for example, ticks over budget): the verdict does not divide by zero. Test: Task 5, `zeroMedianInAUsesTheAbsoluteDifference`.
5. **A and B report different metrics** (a mod adds a metric, or the agent is a different version): the metric shows as `missing in A` or `missing in B` and is not compared. Test: Task 5, `metricOnOnlyOneSideIsNotCompared`.
6. **Relative paths:** `bench` is run from the repository with relative paths (`results`, `worlds/idle`), but each server runs inside its run directory, so a relative path would point elsewhere. Test: Task 10, `relativeResultsRootStillGivesAbsolutePaths`.

---

### Task 1: Repository skeleton and documentation (done)

**Files:** `settings.gradle.kts`, `build.gradle.kts`, `gradle/libs.versions.toml`, Gradle wrapper, `format/build.gradle.kts`, `orchestrator/build.gradle.kts`, `agent/build.gradle.kts`, `.gitignore`, `LICENSE` (MIT), `README.md`, `STATUS.md`, `docs/review/checklist.md`, `docs/decisions/0001-plan-1-starts-with-chunks-generation.md`, `bench` (script at the root); the design in `docs/design/` and this plan in `docs/plans/`.

**Interfaces:**
- Produces: modules `:format`, `:orchestrator` (depends on `:format`; `application` plugin with `applicationName = "bench"`, main class `io.github.tomichalleng.benchmark.orchestrator.Main`) and `:agent` (depends on `:format`; `compileOnly(files(hytale.serverJar))`; Shadow relocates Jackson to `io.github.tomichalleng.benchmark.agent.libs.jackson`; the final JAR is `benchmark-agent.jar`).
- `settings.gradle.kts` includes `:agent` only if the `hytale.serverJar` property exists. Otherwise it prints `WARNING: agent skipped: hytale.serverJar is not set in ~/.gradle/gradle.properties`.
- The `./bench` script runs `orchestrator/build/install/bench/bin/bench "$@"`.

- [x] **Step 1:** wrapper and version catalog.
- [x] **Step 2:** `STATUS.md`, checklist and note 0001.
- [x] **Step 3:** the user runs `./gradlew build` on their machine (done 2026-12-07). Expected: `BUILD SUCCESSFUL` (with the agent warning if `hytale.serverJar` is not set). The JAR is usually at `~/.var/app/com.hypixel.HytaleLauncher/data/Hytale/install/release/package/game/latest/Server/HytaleServer.jar` with the Flatpak launcher; confirm with `find ~ -name HytaleServer.jar`.
- [x] **Step 4:** commit and push to `TomiChalleng/benchmark-hytale`.

### Task 2: Reading the server code (decision 0002) (done)

**Files:** `docs/decisions/0002-server-api.md`

**Interfaces:**
- Produces: for each question, the exact class and method (with file path) that Tasks 11 and 12 rely on; option **A** for the tick source (the server already exposes tick durations; no Mixin).

- [x] **Step 1:** answer Q1-Q9 in the note, with names and paths and no copied code.
- [x] **Step 2:** confirm on the stable branch.
- [x] **Step 3:** the user approves the note.

### Task 3: `format` module, the JSON contract (done)

**Files:**
- Create: `format/src/main/java/io/github/tomichalleng/benchmark/format/{Direction,Metric,RunResult,Scenario,MachineConditions,RunConfig,Percentiles,JsonFormat,InvalidFormatException}.java`
- Test: `format/src/test/java/io/github/tomichalleng/benchmark/format/{JsonFormatTest,PercentilesTest}.java`

**Interfaces (produces):**
```java
public enum Direction { LOWER_IS_BETTER, HIGHER_IS_BETTER }
public record Metric(String name, String group, String unit, Direction direction, double value) {}
public record RunResult(int schemaVersion, String scenario, String hytaleVersion, String javaVersion,
        double measuredSeconds, List<Metric> metrics, String error) {   // error == null when all went well
    public static final int SCHEMA_VERSION = 1; }
public record Scenario(String name, String mode /* "quick" | "full" */, String referenceWorld, long seed,
        int warmupSeconds, int measurementSeconds, int runsPerSide, double relativeThreshold, Map<String, Double> parameters) {}
public record MachineConditions(String cpuModel, String governor, Double meanFrequencyMhz, Double baseFrequencyMhz,
        Double maxTemperatureC, Boolean onAcPower, List<String> warnings) {}   // null = not available
public record RunConfig(Scenario scenario, String output, String mode /* "measure" | "prepare" */) {}
public final class Percentiles { static double nearestRank(double[] v, double p); static double median(double[] v); }
public final class JsonFormat {
    static String write(RunResult r);         static RunResult readResult(String json) throws InvalidFormatException;
    static String write(MachineConditions c); static MachineConditions readConditions(String json) throws InvalidFormatException;
    static String write(RunConfig c);         static RunConfig readRunConfig(String json) throws InvalidFormatException;
    static Scenario readScenario(String json) throws InvalidFormatException; }
```
Rules: unknown fields are ignored; every known field must be present (optional ones as `null`); `schemaVersion != 1` fails; validation lives in the records' compact constructors, so an invalid object cannot exist (`runsPerSide ≥ 3`, `measurementSeconds > 0`, `warmupSeconds ≥ 0`, `0 < relativeThreshold < 1`, `mode` in its allowed set). Error messages name the field.

- [x] Tests (24) written, seen failing, implemented, passing; committed.

### Task 4: Bootstrap of the difference of medians (done)

**Files:**
- Create: `orchestrator/src/main/java/io/github/tomichalleng/benchmark/orchestrator/statistics/{Interval,Bootstrap}.java`
- Test: `orchestrator/src/test/java/io/github/tomichalleng/benchmark/orchestrator/statistics/BootstrapTest.java`

**Interfaces:**
- Consumes: `Percentiles.median`, `Percentiles.nearestRank`.
- Produces: `record Interval(double estimate, double lower, double upper)` and `final class Bootstrap { Bootstrap(int resamples, double level, long seed); Interval differenceOfMedians(double[] a, double[] b); }`.

Algorithm: `estimate = median(b) − median(a)`. Each resample draws, with replacement, `a.length` values from `a` and `b.length` from `b` (with a `SplittableRandom(seed)`), and records the difference of medians. `lower` and `upper` are the nearest-rank percentiles `100·(1−level)/2` and `100·(1+level)/2` of those differences.

- [x] **Step 1: failing tests** (10,000 resamples, level 0.95, seed 42): `separatedSamplesGiveAnIntervalThatExcludesZero` (a = {10,11,12}, b = {20,21,22} → `(10, 8, 12)`); `overlappingSamplesGiveAnIntervalThatIncludesZero`; `identicalSamplesGiveZero`; `theSameSeedGivesTheSameResult`; `sidesOfDifferentSizesWork`.
- [x] **Step 2:** run `./gradlew :orchestrator:test --tests '*BootstrapTest'`. Expected: FAIL.
- [x] **Step 3:** implement.
- [x] **Step 4:** run again. Expected: PASS.
- [x] **Step 5:** commit `feat(statistics): bootstrap interval for the difference of medians`.

### Task 5: Verdict and comparer (done)

**Files:**
- Create: `orchestrator/.../statistics/{Verdict,Judge,MetricComparison,RunRecord,Comparer}.java`
- Test: `.../statistics/{JudgeTest,ComparerTest}.java`

**Interfaces (produces):**
```java
public enum Verdict { IMPROVEMENT("improvement"), REGRESSION("regression"), NO_CHANGE("no change"), INCONCLUSIVE("inconclusive"),
    LIKELY_IMPROVEMENT("likely improvement"), LIKELY_REGRESSION("likely regression"),
    MISSING_IN_A("missing in A"), MISSING_IN_B("missing in B");  public String text(); }
public final class Judge { static Verdict decide(Interval ci, double medianA, Direction d, double relativeThreshold, boolean quickMode); }
public record RunRecord(String side /* "A" | "B" */, int index, RunResult result, MachineConditions conditions) {}
public record MetricComparison(String name, String group, String unit, Direction direction,
        Double medianA, Double medianB, Interval interval, Verdict verdict) {}   // null for MISSING_IN_*
public final class Comparer { Comparer(Bootstrap b, double relativeThreshold, boolean quickMode);
    List<MetricComparison> compare(List<RunRecord> runs); }   // sorted by group, then name
```

`Judge` rules, with `u = relativeThreshold` and `s = +1` for `HIGHER_IS_BETTER`, `−1` for `LOWER_IS_BETTER`:
- If `medianA ≠ 0`, the relative gain is `g = s·estimate/|medianA|`, and `[gLow, gHigh]` is the interval on the same scale (endpoints sorted after multiplying by `s`).
  1. `gLow > 0` and `g ≥ u` → `IMPROVEMENT` (`LIKELY_IMPROVEMENT` in quick mode).
  2. `gHigh < 0` and `g ≤ −u` → `REGRESSION` (`LIKELY_REGRESSION`).
  3. `−u ≤ gLow` and `gHigh ≤ u` → `NO_CHANGE`.
  4. Otherwise → `INCONCLUSIVE`.
- If `medianA == 0`: the interval `(0,0,0)` gives `NO_CHANGE`; an interval excluding zero gives improvement or regression by sign and direction (likely in quick mode); otherwise `INCONCLUSIVE`.

`Comparer` throws `IllegalArgumentException` if scenarios are mixed, if a run has an `error`, or if a metric changes direction between sides.

- [x] **Step 1: failing tests.**
  - `JudgeTest` (u = 0.05, `LOWER_IS_BETTER`, medianA = 100): `(−10,−12,−8)` → `IMPROVEMENT` (quick: `LIKELY_IMPROVEMENT`); `(10,8,12)` → `REGRESSION`; `(10,8,12)` with `HIGHER_IS_BETTER` → `IMPROVEMENT`; `(−1,−3,2)` → `NO_CHANGE`; `(−3,−4,−2)` → `NO_CHANGE`; `(−6,−7,−1)` → `IMPROVEMENT`; `(−8,−20,4)` → `INCONCLUSIVE`; `zeroMedianInAUsesTheAbsoluteDifference`: `(0,0,0)` → `NO_CHANGE`, `(2,1,3)` → `REGRESSION`, `(1,−1,3)` → `INCONCLUSIVE`.
  - `ComparerTest`: `computesMediansPerSide` (3 A + 3 B with `tick_p95_ms`); `metricOnOnlyOneSideIsNotCompared` (`x` only in B → `MISSING_IN_A`, `interval == null`); `mixedScenariosFail`; `runWithAnErrorFails`; `differentDirectionFails`; `outputSortedByGroupAndName`.
- [x] **Step 2:** `./gradlew :orchestrator:test`. Expected: FAIL.
- [x] **Step 3:** implement.
- [x] **Step 4:** run again. Expected: PASS.
- [x] **Step 5:** commit `feat(statistics): per-metric verdict and A/B comparer`.

### Task 6: Markdown report (done)

**Files:**
- Create: `orchestrator/.../report/{StatisticsParameters,MarkdownReport}.java`
- Test: `.../report/MarkdownReportTest.java` and `orchestrator/src/test/resources/expected-report.md`

**Interfaces:**
- Consumes: `MetricComparison`, `RunRecord`.
- Produces: `record StatisticsParameters(int resamples, double level, long seed, double relativeThreshold, int runsPerSide)` and `MarkdownReport.generate(String scenario, String mode, List<MetricComparison> m, List<RunRecord> r, StatisticsParameters p) → String`.

Fixed structure:
1. `# Report: <scenario> (<mode>)`
2. `## Warnings`, only if some run has warnings; each warning names its run.
3. `## Summary`, one bullet per verdict present, for example `- **Improvement:** tick_p95_ms, generation_total_ms`.
4. One `## <group>` per group, with the table `| Metric | Unit | Median A | Median B | Difference | 95 % CI | Verdict |`. The difference is written as `−4.20 (−3.1 %)` and the interval as `[−5.10, −3.00]`, with 2 decimals.
5. `## Machine conditions`: `| Run | Hytale | Java | CPU | Governor | Mean freq. (MHz) | Base freq. (MHz) | Max temp. (°C) | AC power |`; unavailable values are written `—`.
6. `## Parameters`.

- [x] **Step 1: failing tests:** `reportMatchesTheExpectedOne` (a fixed case with 3 metrics and 6 runs, compared with `expected-report.md`); `summaryListsEachVerdict`; `warningsAppearAtTheTop`; `unavailableValueIsShownAsADash`.
- [x] **Step 2:** `./gradlew :orchestrator:test --tests '*MarkdownReportTest'`. Expected: FAIL.
- [x] **Step 3:** implement.
- [x] **Step 4:** run again. Expected: PASS.
- [x] **Step 5:** commit `feat(report): Markdown report readable on GitHub`.

### Task 7: Run plan, configurations and server command (done)

**Files:**
- Create: `orchestrator/.../execution/{PlannedRun,RunPlan,Configuration,Comparison,RunDirectory,ServerCommand}.java` and `comparisons/example.json`
- Test: `.../execution/{RunPlanTest,ComparisonTest,RunDirectoryTest,ServerCommandTest}.java`

**Interfaces (produces):**
```java
public record PlannedRun(String side, int index) { String name(); }   // "A-1"
public final class RunPlan { static List<PlannedRun> abba(int runsPerSide); }
public record Configuration(String name, Path serverJar, Path assets, List<Path> mods, List<Path> earlyMods,
        Path hyinitJar /* null if unused */, List<String> jvmArgs) {}
public record Comparison(Configuration a, Configuration b) {
    static Comparison read(Path json) throws InvalidFormatException;   // checks that every file exists
    Configuration side(String side); }
public final class RunDirectory { static Path prepare(Path resultsRoot, PlannedRun r, Configuration c,
        Path referenceWorld, Path agentJar, RunConfig agentConfig) throws IOException; }
public final class ServerCommand { static List<String> build(Configuration c, Path runDir, int port); }
```

**ABBA order [proposal]:** A B B A A B B A… The design asks for interleaving A and B. With ABBA, a linear thermal drift also hits both sides equally; with ABAB, B is always one step behind.

**Run contents:** `<root>/<A-1>/` contains `universe/` (copy of the reference world), `mods/` (`benchmark-agent.jar` plus the configuration's mods), `earlyplugins/` (if there are early mods) and `benchmark-agent.json` (`JsonFormat.write(RunConfig)`). If the directory already exists, it fails: it is never reused.

**Command:** `[<java of the current JVM>, ...jvmArgs, -Dbenchmark.config=<dir>/benchmark-agent.json, -jar, <hyinitJar or serverJar>, --assets, <assets>, --auth-mode, offline, --bind, 127.0.0.1:<port>, --universe, <dir>/universe, --disable-file-watcher]`, plus `--accept-early-plugins` if there are early mods. The working directory is `dir` (decision 0002, Q9). Hyinit requires `HytaleServer.jar` in the same folder; `Comparison.read` checks it.

- [x] **Step 1: failing tests:** `abbaOfThree` → A-1, B-1, B-2, A-2, A-3, B-3; `abbaOfFour` → A-1, B-1, B-2, A-2, A-3, B-3, B-4, A-4; `commandWithoutHyinit` (exact list equality); `commandWithHyinitAndEarlyMods`; `prepareCopiesWorldAndModsWithoutTouchingTheOriginal`; `prepareOnAnExistingDirectoryFails`; `missingJarFailsNamingThePath`; `hyinitWithoutServerNextToItFails`.
- [x] **Step 2:** `./gradlew :orchestrator:test`. Expected: FAIL.
- [x] **Step 3:** implement.
- [x] **Step 4:** run again. Expected: PASS.
- [x] **Step 5:** commit `feat(execution): ABBA plan, clean directories and server command`.

### Task 8: Server process (tested with a fake server) (done)

**Files:**
- Create: `orchestrator/.../execution/{ServerProcess,RunFailedException}.java`
- Test: `orchestrator/src/test/java/io/github/tomichalleng/benchmark/orchestrator/FakeServer.java` and `.../execution/ServerProcessTest.java`

**Interfaces (produces):**
```java
public final class ServerProcess implements AutoCloseable {
    static ServerProcess launch(List<String> command, Path runDir) throws IOException;   // stdout+stderr → runDir/server.log
    Path awaitResult(Duration limit) throws RunFailedException;   // returns runDir/result.json
    void close(); }   // ends the descendants and the process; forcibly after 10 s
public class RunFailedException extends Exception { RunFailedException(String run, Path log, String reason); }
```
Behavior: polls every 500 ms.
- If the process exits without leaving `result.json`, it fails with `"<run>: the server exited (code N) without writing result.json; see <log>"`.
- If `limit` is exceeded, it calls `close()` and fails with `"timed out"`.
- When `result.json` appears, it waits up to 30 s for the process to exit, then calls `close()`.

`FakeServer.main` behaves according to `args[0]`: `write <json>` (atomic write in the working directory, exit 0), `fail` (exit 3), `hang`, and `child-hang` (starts a sleeping child and hangs too).

- [x] **Step 1: failing tests:** `normalResult`; `missingResultAbortsWithTheLogPath` (the message contains `server.log` and `code 3`); `timeoutKillsTheProcess` (with a 2 s limit, the process is no longer alive); `closeKillsTheProcessAndItsChildren` (with `child-hang`, no descendant is alive).
- [x] **Step 2:** `./gradlew :orchestrator:test --tests '*ServerProcessTest'`. Expected: FAIL.
- [x] **Step 3:** implement.
- [x] **Step 4:** run again. Expected: PASS.
- [x] **Step 5:** commit `feat(execution): launch, await and stop the server without leaving orphans`.

### Task 9: Machine conditions and noise warnings (done)

**Files:**
- Create: `orchestrator/.../machine/{MachineReader,MachineSampler,NoiseWarnings}.java` and `docs/machine-guide.md`
- Test: `.../machine/{MachineReaderTest,NoiseWarningsTest}.java`

**Interfaces (produces):**
```java
public final class MachineReader { MachineReader(Path sysRoot, Path procRoot);   // /sys and /proc in production
    String cpuModel(); Optional<String> governor(); OptionalDouble meanFrequencyMhz(); OptionalDouble baseFrequencyMhz();
    OptionalDouble temperatureC(); Optional<Boolean> onAcPower(); }
public final class MachineSampler implements AutoCloseable {
    static MachineSampler start(MachineReader r, Duration period);   // 1 s
    MachineConditions finish(); }   // mean frequency, max temperature and warnings
public final class NoiseWarnings { static List<String> evaluate(Optional<Boolean> onAcPower, Optional<String> governor,
        List<Double> frequenciesMhz, OptionalDouble baseMhz); }
```
Sources:
- CPU model: `proc/cpuinfo`, line `model name`;
- governor: `sys/devices/system/cpu/cpu0/cpufreq/scaling_governor`;
- current frequency: `cpu*/cpufreq/scaling_cur_freq`, in kHz, mean over all cores;
- base frequency: `cpu0/cpufreq/base_frequency`, in kHz;
- AC power: `sys/class/power_supply/*/type == Mains` and `online == 1`;
- temperature: the `hwmon*` whose `name` is `coretemp`, file `temp1_input`, in millidegrees.

If a file is missing, the value is empty and nothing fails.

Warnings [proposal, with this exact text]:
- `"on battery: the CPU may lower its frequency"`;
- `"governor '<g>' (use 'performance')"`;
- `"mean frequency below base for at least 10 s (possible throttling)"`, raised when 10 consecutive samples average below the base.

`docs/machine-guide.md` explains: plug in the charger; run `sudo cpupower frequency-set -g performance` (package `cpupower` on CachyOS); close heavy programs; do not use the PC during the test; and copy each server version (`Server/` and `Assets.zip`) to its own folder, for example `~/hytale-servers/0.7.7/`, so the launcher cannot update it in the middle of a comparison (decision 0002, Q13). The task also updates `comparisons/example.json` to use that folder.

- [x] **Step 1: failing tests** (fake `/sys` and `/proc` trees in `@TempDir`): `readsModelAndGovernor`; `meanFrequencyInMhz` (2,000,000 and 3,000,000 kHz → 2500.0); `missingFilesDoNotFail`; `onBatteryWarns`; `powersaveGovernorWarns`; `sustainedThrottlingWarns` (12 samples below base → warning; 9 → none).
- [x] **Step 2:** `./gradlew :orchestrator:test --tests '*machine*'`. Expected: FAIL.
- [x] **Step 3:** implement.
- [x] **Step 4:** run again. Expected: PASS. Also (moved to Task 11, piece (c), step 3), the user runs a temporary `main` on the laptop with the real `/sys` and `/proc` and checks that the values make sense.
- [x] **Step 5:** commit `feat(machine): machine conditions and noise warnings`.

### Task 10: `bench` command end to end (with the fake server) (done)

**Files:** `orchestrator/.../{Main,CliArguments,Command,QuickRunner,CommandFactory}.java`; tests `.../{CliArgumentsTest,QuickRunnerTest}.java`.

**Interfaces (as built):**
```java
public sealed interface Command permits Command.Quick, Command.Compare, Command.PrepareWorld {   // PrepareWorld added in Task 11
    record Quick(Path scenario, Path comparison, Path agentJar) implements Command {}
    record Compare(Path resultsDir) implements Command {} }
public final class CliArguments { static Command parse(String[] args) throws IllegalArgumentException; }
@FunctionalInterface public interface CommandFactory { List<String> build(Configuration c, Path runDir, int port); }
public final class QuickRunner { QuickRunner(Path resultsRoot, CommandFactory f, MachineReader machine);
    Path run(Scenario s, Comparison c, Path agentJar) throws RunFailedException, IOException;   // returns the comparison's directory
    void stop();                                                                              // Ctrl+C: kills the active server, starts no more
    static Path compare(Path resultsDir) throws RunFailedException, IOException, InvalidFormatException; }   // bench compare
```
Usage: `bench quick <name|path> --comparison <file> [--agent <jar>]` and `bench compare <dir>`. An argument ending in `.json` is a path; anything else is a name under `scenarios/`. `--agent` defaults to `agent/build/libs/benchmark-agent.jar`.

Each run of the ABBA plan: free UDP port, prepare the directory, start the sampler, launch, await and close, save `conditions.json`, check `result.json`, delete `universe/` and `mods/` (kept on failure). The reference world and the agent JAR are checked before any server starts. The results root is made absolute, because each server runs inside its run directory. At the end, `compare` writes `report.md`; it reads the scenario from `A-1/benchmark-agent.json` and refuses a directory with a missing run. If a run fails, nothing else runs and there is no report. Each run's limit is `warmupSeconds + measurementSeconds + 120 s`. Bootstrap: 10,000 resamples, 95 %, seed 42.

- [x] Tests (17 + `relativeResultsRootStillGivesAbsolutePaths`, found during the manual check), implemented, passing; committed.
- [x] Ctrl+C simulated with a fake server JAR (no server left). The check with the real server is part of Task 11, Step 5.

### Task 11: Agent, tick measurement and minimal plugin (`idle` scenario)

Split into three pieces, each reviewed on its own.

**Piece (a), done: the agent's pure classes.** `agent/.../{TickSamples,TickWindow,TickSummary,TickSource,TickSourceUnavailableException,ResultWriter,AgentConfig,Scheduler,AgentFlow}.java`, with `{TickWindowTest,TickSummaryTest,ResultWriterTest,AgentConfigTest,AgentFlowTest}`.
```java
public record TickSamples(long[] timestampsNanos, long[] durationsNanos) {}   // same length
public final class TickWindow { static long[] select(TickSamples s, long startNanos, long endNanos); }   // timestamps in [start, end]
public final class TickSummary { static List<Metric> metrics(long[] durationsNanos, double budgetMs); }
public interface TickSource { TickSamples read() throws TickSourceUnavailableException; }
public final class ResultWriter { static void writeAtomically(Path target, RunResult r) throws IOException; }
public record AgentConfig(RunConfig run) { static Optional<AgentConfig> fromSystemProperty() throws IOException; }
public interface Scheduler { long nowNanos(); void after(Duration delay, Runnable task); }
public final class AgentFlow { AgentFlow(AgentConfig c, TickSource t, Runnable shutdown, Scheduler s, String hytaleVersion);
    void onServerBooted(); }
```
`TickSummary`, group `Tick`: `tick_mean_ms`, `tick_p50_ms`, `tick_p95_ms`, `tick_p99_ms`, `tick_max_ms` (ms, lower is better); `ticks_over_budget` (strictly over the budget) and `ticks_measured` (higher is better). `AgentFlow`: more than 290 s of measurement is an error at once; otherwise warm-up, window, read, write, shut down. Any exception or an empty window gives a result with an `error`, and the server is always shut down. In `prepare` mode it writes a result with no metrics and no error and shuts down (the orchestrator waits for `result.json`).

**Piece (b), done: world settings and `bench prepare-world`.**
- `Scenario` gains `Map<String, Object> worldSettings` (decision 0004); `Seed` is not allowed in it. `JsonFormat.writeWorldConfig(long seed, Map<String, Object> settings)` writes the world's `config.json` (Jackson stays inside `:format`).
- `Command.PrepareWorld(Path scenario, Path comparison, Path agentJar, Path output)`: `bench prepare-world <name|path> --comparison <file> --output <folder> [--agent <jar>]`.
- `WorldPreparer(Path workRoot, CommandFactory f)`, `Path prepare(Scenario s, Configuration a, Path agentJar, Path output)`, `void stop()`: a new universe with only `worlds/default/config.json` (seed + settings), configuration A booted once in `prepare` mode in `results/<time>-prepare-<scenario>/A-1/` (limit 10 minutes), then `universe/` copied to the output. An existing output is never overwritten.
- `MarkdownReport.generate(Scenario s, List<MetricComparison> m, List<RunRecord> r, StatisticsParameters p)`; the parameters gain `- Players: none (worlds tick in idle mode)` (decision 0002, Q10) and `- World settings: k=v, ...` in name order, or `none`.
- Ctrl+C handling (`ActiveServer`) and folder copy/delete (`FileTrees`) are shared by `quick` and `prepare-world`.

**Piece (c): the plugin, on the user's machine.**

Files: `agent/.../{HytaleTickSource,SystemScheduler,AgentPlugin}.java`, `agent/src/main/resources/manifest.json`, `scenarios/idle.json`, `comparisons/noise.example.json`; `docs/machine-guide.md` gains the Java and disk notes below; test `SystemSchedulerTest`.
- `HytaleTickSource` (decision 0002, Q1 and Q15): gets the world with `Universe.get().getWorld(World.DEFAULT)` and reads `getBufferedTickLengthMetricSet()` at the end of the window (the server replaces that object if the TPS changes), period index 2, on the world thread: `World` is an `Executor`, so `CompletableFuture.supplyAsync(..., world).get(10 s)`. No world, a timeout or any exception → `TickSourceUnavailableException` naming the cause.
- `SystemScheduler implements Scheduler, AutoCloseable`: its own daemon `ScheduledExecutorService` (so the server's `HytaleServer.SCHEDULED_EXECUTOR` is never delayed by us) and `nowNanos() = System.nanoTime()`, the same clock as the tick timestamps (Q15). Test: `afterRunsTheTaskLater` with a short delay.
- `AgentPlugin extends JavaPlugin`: in `setup()`, reads `AgentConfig`; empty → does nothing; unreadable → logs the error and shuts the server down at boot (the orchestrator then fails fast and points to `server.log`). Otherwise registers on `BootEvent` and calls `AgentFlow.onServerBooted()` with `HytaleServer.get()::shutdownServer` and `ManifestUtil.getVersion()` (`"unknown"` if null).
- `manifest.json`: `Group`, `Name`, `Version`, `Main` and `"ServerVersion": "*"` (Q11).
- `scenarios/idle.json` [proposal]: `mode: quick`, `referenceWorld: worlds/idle`, a fixed seed, `warmupSeconds: 30`, `measurementSeconds: 60`, `runsPerSide: 3`, `relativeThreshold: 0.05`, `worldSettings: {"IsGameTimePaused": true, "ForcedWeather": "Zone1_Sunny", "IsSpawningNPC": false}` (`Zone1_Sunny` exists in the stable assets; if the server rejects a partial `config.json`, the fallback is to let it create the world first, then edit `config.json` and boot again).
- On the laptop the agent module (and its tests) only builds once `hytale.serverJar` is set in `~/.gradle/gradle.properties`.

- [x] Piece (a): tests, code, passing; committed.
- [x] Piece (b): tests, code, passing; committed.
- [x] Piece (c), step 1: `SystemSchedulerTest` written, seen failing, approved; implement `SystemScheduler`, `HytaleTickSource`, `AgentPlugin`, `manifest.json`, the scenario and the example comparison.
- [x] Piece (c), step 2 (the user, done 2026-12-07 with server 0.7.7): copy the server to its own folder (`Server/` and `Assets.zip`, for example `~/hytale-servers/0.7.7/`; on the test laptop `~/hytale-servers` is a symlink to the large disk), set `hytale.serverJar` to that copy, then `./gradlew build`. Expected: `BUILD SUCCESSFUL` with the agent included and its tests passing.
- [x] Piece (c), step 3: first real run (the user, on the laptop, 2026-12-07): `prepare-world` 12 s; 6 runs of 102 s each, 10 min in total; all `Tick` metrics `no change` or `inconclusive`; Ctrl+C leaves no server. Finding: the throttling warning fires falsely when most cores idle (A-2, A-3 at 68-69 °C).
  1. `./gradlew :agent:shadowJar :orchestrator:installDist`.
  2. Copy `comparisons/noise.example.json` to `comparisons/noise.local.json` with A = B = the server without mods.
  3. `./bench prepare-world idle --comparison comparisons/noise.local.json --output worlds/idle`. Check in `server.log` that the server accepted the seed and the world settings (Q12).
  4. `./bench quick idle --comparison comparisons/noise.local.json`.
  5. During one run, press Ctrl+C and check that `pgrep -f HytaleServer` returns nothing (Task 10).
  6. Check that the report's machine conditions (CPU, governor, frequencies, temperature, AC power) make sense (Task 9, Step 4).

  Expected: 6 complete runs. The `Tick` metrics should mostly give `no change` or `inconclusive`; with 3 runs per side an occasional `likely` verdict is expected noise (Task 13 measures how often). Record the boot time and the duration of each run in `STATUS.md`.
- [x] Piece (c), step 4: commit `feat(agent): minimal plugin and idle scenario`.

### Task 12: Focused scenario `chunks-generation`

**From the whole-branch review (done, except the `MachineSampler` item, deferred as minor):** the report's parameters must list the scenario's details (warm-up, measurement, seed, reference world and `parameters`), since the centers and radius matter. A metric name repeated inside one result must fail instead of being de-duplicated, and an exception in `MachineSampler` must not silently stop the sampling. When a run is aborted or stopped with Ctrl+C, the work copy on tmpfs is deleted, so no world copies stay in RAM.

**First piece (done): run directories on tmpfs (decision 0005).** `QuickRunner` gains a work root (default `/dev/shm/benchmark-hytale`, tmpfs on any Linux; option `--work-dir`). Each run is prepared and executed there; afterwards `result.json`, `conditions.json`, `benchmark-agent.json` and `server.log` are copied to `results/<comparison>/<run>/` and the work copy is deleted (on failure, the whole run directory is copied for diagnosis). The orchestrator reads `/proc/self/mountinfo` to check that the work root is on tmpfs; if not, every run gets the warning `"run directory is not on tmpfs: disk timing adds noise"`. The report's parameters gain `- Run directories: tmpfs` (or the file system type). Tests: `runsHappenInTheWorkRootAndResultsAreCopied`, `aFailedRunIsCopiedWhole`, `workRootNotOnTmpfsWarns` (with a fake mountinfo file).


**Files:**
- Create: `agent/src/main/java/io/github/tomichalleng/benchmark/agent/chunks/{ChunkCoord,ChunkSet,ChunkRequester,GenerationDriver,HytaleChunkRequester,ChunksGenerationScenario}.java` and `scenarios/chunks-generation.json`
- Modify: `AgentFlow.java` (chooses the scenario by `scenario.name()`; its current timer flow becomes the `idle` scenario)
- Test: `agent/src/test/java/io/github/tomichalleng/benchmark/agent/chunks/{ChunkSetTest,GenerationDriverTest}.java`

**Interfaces:**
- Consumes: decision 0002 (Q2); `TickSource`; `TickSummary`.
- Produces:
```java
public record ChunkCoord(int x, int z) {}
public final class ChunkSet { static List<ChunkCoord> spiral(int cx, int cz, int radius); }   // (2r+1)², starts at the center, deterministic
public interface ChunkRequester { CompletableFuture<?> request(ChunkCoord c); }
public final class GenerationDriver { GenerationDriver(ChunkRequester r, int inFlight);
    CompletableFuture<long[]> generate(List<ChunkCoord> chunks); }   // latencies in ns, in list order
```
`HytaleChunkRequester` calls `world.getChunkStore().getChunkReferenceAsync(ChunkUtil.indexChunk(x, z))`.

Metrics, in group `Chunks` (ms, `LOWER_IS_BETTER`): `generation_total_ms`, `generation_chunk_p50_ms` and `generation_chunk_p95_ms`. Plus the `Tick` metrics measured during generation.

If the number of chunks generated is not exactly `(2r+1)²`, the result has an `error`.

Warm-up: the warm-up set (another center) is generated, then the agent waits until at least `warmupSeconds` have passed since the start. `measurementSeconds` is a time limit: if exceeded, the result has an `error`.

Parameters in `chunks-generation.json`: `centerX`, `centerZ`, `radius`, `inFlight`, `warmupCenterX`, `warmupCenterZ` and `warmupRadius`. The centers are away from spawn (about chunk 200, that is 6,400 blocks, since a chunk is 32 blocks) so those chunks do not exist in the reference world, yet close enough to be ordinary terrain. The first real run checks what is there (decision 0002, Q12-Q14). Initial values: `mode: quick`, `warmupSeconds: 15`, `measurementSeconds: 120`, `runsPerSide: 3`, `relativeThreshold: 0.05`, `radius: 8`, `inFlight: 8`.

**As built (pieces b, c, d, with the user's decisions of 2026-12-07):**
- (b) `GenerationDriver(ChunkRequester, int inFlight, LongSupplier clock)`; a request that fails, throws or completes with `null` fails the whole generation naming the chunk; requests that complete at once are started in a loop, not nested.
- (c) `ChunkWorld extends ChunkRequester` adds `generatedChunks()`, the server's own count: it must grow by exactly `(2r+1)²` during the measured generation, so chunks that already existed (loaded, not generated) give an error. `ChunksGenerationParameters` checks the parameters (all required, whole numbers, warm-up square not overlapping the measured one). The warm-up generation also ends within `measurementSeconds`. `ChunksGenerationScenario` (agent package) continues on the scheduler's thread, never on the world thread. `chunks-generation` reports the `Tick` metrics without `ticks_measured` (its window lasts as long as the generation). An unknown scenario name gives an error.
- (d) `HytaleChunkWorld` (decision 0002, Q16); `scenarios/chunks-generation.json` with `warmupRadius: 4` (8 since step 5) around (-200, 200); `ScenarioFilesTest` checks every scenario file.
- (e, f) After the real runs (step 5): `agent.gc` reads the stop-the-world pauses of the JVM's collectors (`GcSnapshot`, `JmxGcSource`; unknown collectors are an error), and both scenarios report the `GC` group (`gc_pause_total_ms`, `gc_pauses`, `gc_full_collections`) over their window. At radius 32 the 4 GB heap filled and a full collection of about 1.1 s fell inside the window, sometimes between two ticks where no tick metric saw it.

- [x] **Step 1: failing tests:** `ChunkSetTest`, `GenerationDriverTest`, `ChunksGenerationParametersTest`, `ChunksGenerationFlowTest`, `ScenarioFilesTest`, and `AgentFlowTest.anUnknownScenarioProducesAnError`.
- [x] **Step 2:** `./gradlew :agent:test`. Expected: FAIL.
- [x] **Step 3:** implement.
- [x] **Step 4:** `./gradlew :agent:test`. Expected: PASS.
- [x] **Step 5: real run (the user).** `./bench quick chunks-generation --comparison comparisons/noise.local.json`, and record the total duration of the quick mode in `STATUS.md`.
  - First run (2026-12-07, `radius: 8`, `warmupRadius: 4`): 6 runs of 31-32 s, no error; generation 4.7 s (about 16 ms per chunk). Coefficient of variation over the 6 runs: `generation_chunk_p50_ms` 0.3 %, `generation_total_ms` 2.1 %, `generation_chunk_p95_ms` 20.4 %, `Tick` metrics 8-18 %.
  - **User decision (2026-12-07): quality comes first.** The radius is not chosen to make the generation last 30-45 s, but by the measured noise: compare the coefficient of variation of each metric at `radius` 8, 24 and, if it still drops clearly, 32 (with `measurementSeconds` raised to 180 for margin), and keep the radius beyond which it stops dropping. `warmupRadius` goes to 8, which still fits in the 15 s of warm-up.
  - Outcome: radius 24 has the lowest noise in the `Tick` metrics; radius 32 is better for the `Chunks` metrics but fills the 4 GB heap (a full collection of about 1.1 s inside the window), so the scenario is at radius 24. With a 4 GB heap the margin there was small (91-96 % of the heap in use before a GC, above the 85 % where the server starts its "desperate unloading"). User decision: keep radius 24 and give the comparisons a larger heap, accepted only with no full collection and below 85 % in all 6 runs. 6 GB reached 90 % (during boot); 8 GB stayed at 66-74 % with the same noise, so comparisons with `chunks-generation` use `-Xms8G -Xmx8G` (decision 0006). Quick mode: 6 runs of 51-53 s, 5 min 14 s in total. See `STATUS.md` for every run.
- [x] **Step 6:** commit `feat(agent): chunks-generation focused scenario` (ab9ab94; the `GC` metrics in 5f3513c; the heap decision in its own commit).

### Task 13: Noise test and quick-mode calibration

**Files:**
- Create: `orchestrator/src/test/java/io/github/tomichalleng/benchmark/orchestrator/statistics/FalsePositiveRateTest.java` and `docs/decisions/0007-quick-mode-calibration.md`
- Modify: `scenarios/chunks-generation.json` (calibrated values)

**Context the user needs before deciding:** with 3 runs per side, the bootstrap interval only excludes zero if all 3 runs of B are above (or all below) the 3 of A. With pure noise, that happens in 2 of the 20 possible orderings: 10 % per metric. With about 10 metrics, some false "likely" verdict will almost always show up, unless the threshold absorbs it. (Corrected by step 1: with 4 or 5 runs the interval also excludes zero when one run is out of place, so the rate is 7.4 % with 4 and 3.1 % with 5, not 2.9 % and 0.8 %; from 5 runs on it stays at 3-4 %, about what a 95 % interval should give.)

- [x] **Step 1: simulation test.** For n ∈ {3, 4, 5}, coefficients of variation (CV) ∈ {1 %, 3 %, 5 %} and threshold 0.05, simulate 2,000 A/A comparisons with synthetic normal values (fixed seed). Print the table of the `IMPROVEMENT`/`REGRESSION` rate. Assertion: with n = 3 and threshold 0, the rate is 0.10 ± 0.03.
- [x] **Step 2:** `./gradlew :orchestrator:test --tests '*FalsePositiveRateTest' -i`. Expected: PASS, with the table in the output.
**As built so far (user decisions of 2026-12-07: quality comes first, option C):**
- Step 1 corrected the plan's context (see above). With the per-metric noise measured on the laptop, the share of A/A comparisons with at least one false `likely` (metrics simulated as independent, so an upper-side estimate) is 45 % with 3 runs per side and 18 % with 5; from 5 runs on, more runs add sensitivity but not fewer false positives.
- Scenarios gain a required list `metricsWithoutVerdict`: those metrics are still compared and shown, with the verdict `not judged`. A listed metric that no run reports stops the comparison after the first run of each side. `ScenarioFilesTest` checks that every listed name is a metric the agent reports.
- Scenarios gain a required field `workload` (what the agent runs), so the scenario's name is free: `scenarios/chunks-generation-all-on.json` (step 3b) is `chunks-generation` with its own reference world and no world settings, and `ScenarioFilesTest` checks that nothing else differs.
- `chunks-generation`: 5 runs per side, threshold 5 %, `metricsWithoutVerdict`: `tick_max_ms`, `tick_mean_ms`, `ticks_over_budget` (driven by a few GC pauses: CV 12-80 %). `idle` is not calibrated in plan 1 (3 runs, no list).
- Turbo Boost off (user decision after `docs/research/how-established-benchmarks-work.md`): with it on, 10 runs in a row reached 93-94 °C and one throttled; off, 55-63 °C and less noise. The machine conditions record its state (column `Turbo`) and warn when it is on; with it off and no throttle counters, the frequency rule is skipped, since idle cores keep the mean below base.
- [x] **Step 3, first round (the user, 3 runs per side, 8 GB):** three noise runs of 5 min 16-19 s, no false positive. Repeated below with the calibrated scenario.
- [x] **Step 3 (the user):** run `./bench quick chunks-generation --comparison comparisons/noise.local.json` three times. Record in note 0007 the duration, the verdicts and the observed CV of each metric. Done with the calibrated scenario, Turbo Boost off and `noise-gc.local.json` (the same plus `-Xlog:gc`): three runs of about 11 minutes, no false `likely` (note 0007).
- [x] **Step 3b (the user): measure what the world settings remove (decision 0004).** Create `scenarios/chunks-generation-all-on.json`, identical to `chunks-generation.json` but with `worldSettings: {}` and its own reference world (`worlds/chunks-generation-all-on`, made with `bench prepare-world`). Create its world with `./bench prepare-world chunks-generation-all-on --comparison comparisons/noise.local.json --output worlds/chunks-generation-all-on` and run the noise test once with it. Record in note 0007 the CV of each metric with and without the settings. Done: the noise was within the range of the runs with the settings; ticks about 7 % heavier (note 0007).
- [x] **From the whole-branch review, for note 0007:** count metrics near zero (`ticks_over_budget`) get a `likely` verdict from one GC pause per run, because the zero-median rule has no threshold and a 0→1 change is −100 %; consider an absolute floor. Also check in the first real runs whether the mean frequency of mostly idle cores triggers false throttling warnings. Done: `ticks_over_budget` is not judged; no floor needed for `gc_full_collections`; the laptop uses throttle counters, and with Turbo Boost off the frequency rule is skipped (note 0007).
- [x] **Step 4 (the user's decision):** with the table and the real CVs, choose `runsPerSide` and `relativeThreshold` for the quick mode. Criteria, in this order (user decision, 2026-12-07: quality comes first): 1, the three repetitions give only `no change` or `inconclusive`; 2, as short as criterion 1 allows, ideally about 5 minutes. If 1 needs much longer runs, record it and consider the Arch PC (risk 6). Decided: 5 runs per side, threshold 5 %, three metrics not judged, Turbo Boost off; criterion 1 met, about 11 minutes per comparison (note 0007).
- [x] **Step 5:** commit `test(statistics): quick-mode calibration with the noise test` (the simulation is in 51bf5b9; the note in its own commit).

### Task 14: Minimal sensitivity check and closing the plan

**Files:**
- Create: `docs/decisions/0008-minimal-sensitivity.md`
- Modify: `README.md` (how to use `bench`), `STATUS.md`, `docs/review/checklist.md`

**As built so far (2026-12-07):**
- User decision: instead of `ActiveProcessorCount=3` (2 generator threads instead of 9, which could exceed the 120 s limit and only shows a huge effect), B = A plus `ActiveProcessorCount` 10 and 11 (7 and 8 generator threads). Both gave `no change`: with `inFlight: 8`, the scenario, not the server, limited generation.
- Four A/A runs with other `inFlight` values (8 → 34.8 s, 16 → 32.1 s, 32 → 28.1 s, 64 → 30.3 s) showed that 32 saturates the server on the laptop and 64 overloads it. User decision: `inFlight: 32` (also in `chunks-generation-all-on`); `ScenarioFilesTest` requires it. The quick mode is recalibrated with three noise runs (addendum to note 0007), then the sensitivity check is repeated with 10 processors.
- `inFlight` is a fixed number in the scenario, never derived from the processors: the agent runs inside the server's JVM, so B with fewer processors would otherwise get less load than A.

- [x] **Step 1 (the user):** create `comparisons/sensitivity.local.json`, with B equal to A plus `-XX:ActiveProcessorCount=3` in `jvmArgs`. Run `./bench quick chunks-generation --comparison comparisons/sensitivity.local.json`. Expected: `generation_total_ms` gives `likely regression` (decision 0002, Q2: generation threads depend on `availableProcessors`). Done with `ActiveProcessorCount=10` and `inFlight: 32`: `generation_total_ms` +6.6 %, `likely regression` (note 0008).
- [x] **Step 2:** record the result in note 0008. Update the README with usage, `STATUS.md` (plan 1 finished, next: write plan 2) and the checklist with what was learned.
- [x] **Step 3:** commit `docs: close plan 1`.
