# Benchmark — Implementation plan 2: fake players, subsystems and the remaining focused scenarios

> Execution: inline, task by task (the way plan 1 ran); in each task the tests are shown to the user and approved before the code; a separate reviewer on the most capable model reviews the whole branch at the end. Steps use checkboxes.

**Goal:** complete the quick mode of v1: every focused scenario of the design (`chunks-loading`, `network`, `ai`, `entities` besides `chunks-generation`), calibrated, with per-subsystem, thread and memory metrics, the smallest detectable effect in the report, a warm-up check, and the fake players they need.

**Architecture:** the three modules stay. The agent gains window probes (one interface for every "read at the start, read at the end" metric), fake players (a `ChannelConnection` that plays the client), and three workloads. The orchestrator gains `judgedMetrics`, the smallest detectable effect, a work-done check between A and B, the warm-up check and a `--jfr` option. As in plan 1, every class that touches the server is a thin `Hytale*` adapter behind an interface, and everything else is tested without the server.

**Tech stack:** as plan 1 (Java 25, Gradle 9.9.3, JUnit Jupiter 6.1.3, Jackson 2.23.0, Shadow 9.6.1), server 0.7.7 as a `compileOnly` dependency.

**Spec:** `docs/design/2026-12-08-plan-2-design.md` (and the design, `docs/design/2026-12-06-benchmark-design.md`).

## Global constraints

- Server 0.7.7 for building and calibrating, to the end of the plan (plan 2 design, §4).
- Everything of plan 1's global constraints still holds: Java 25; never commit Hypixel code or files; every path given to the server is absolute; nearest-rank percentiles; numbers in reports with `Locale.ROOT`; bootstrap 10,000 resamples, 95 %, seed 42; nothing measured silently.
- Fake players: view radius 12; speeds from the game's movement configuration (run 5.5, sprint 7.0, fly 10.32 blocks/s); fixed flying height; an internet address (TEST-NET-3, `203.0.113.0/24`); they answer `Ping`.
- Each focused scenario judges the tick metrics and its own subsystem's metrics only (`judgedMetrics`); per-packet-type metrics are never judged.
- The world thread is left out of the `Threads` group.
- `network` encodes every packet with `PacketIO.writeFramedPacket`; its sensitivity check changes `-Dhytale.protocol.compressionLevel`.
- JFR is never active in a comparison's measured runs.
- Every new scenario: sizing on the laptop, three A/A noise runs with Turbo Boost off (no false `likely`), a sensitivity check, and its own calibration note referenced by `calibration`.

## Review focus

1. **A server update changes the join protocol:** the fake player's join must fail within its time limit with a result `error` naming the step that did not happen (no `JoinWorld`, no teleport). Test: Task 9, `aJoinWithoutJoinWorldFailsNamingTheStep`.
2. **A system of the server matches no subsystem group:** its time goes to `subsystem_other_ms` and the report lists it. Test: Task 5, `anUnknownSystemGoesToOtherAndIsListed`.
3. **No garbage collection happens inside a window:** the memory metric must still exist in every run (the heap in use when the window closes), or the comparison would show `missing in` for random runs. Test: Task 7, `withoutACollectionTheHeapAtCloseIsReported`.
4. **A metric with no noise at all (every run identical):** the smallest detectable effect is the threshold itself, never zero or NaN. Test: Task 3, `noNoiseGivesTheThreshold`.
5. **B does different work in `network` (it sends fewer chunks):** a warning, never a verdict of improvement. Test: Task 14, `fewerBytesBeforeCompressionWarnsOfDifferentWork`.

---

## Phase 1: infrastructure on the existing scenarios

### Task 1: Kernel version in the machine conditions

**Files:** modify `format/.../MachineConditions.java`, `orchestrator/.../machine/{MachineReader,MachineSampler}.java`, `orchestrator/.../report/MarkdownReport.java`, `orchestrator/src/test/resources/expected-report.md`; tests `JsonFormatTest`, `MachineReaderTest`, `MarkdownReportTest`.

**Interfaces:** `MachineConditions` gains `String kernelVersion` (nullable) after `cpuModel`; `MachineReader.kernelVersion(): Optional<String>` reads `proc/sys/kernel/osrelease`.

- [ ] Tests: `kernelVersionComesFromOsrelease` (fake `proc/sys/kernel/osrelease` = `"6.17.9-2-cachyos\n"` → `Optional.of("6.17.9-2-cachyos")`); `missingFilesDoNotFail` adds `kernelVersion()` empty; `kernelVersionIsRequired` (JSON without the field fails naming it); the golden report gains a `Kernel` column after `CPU`. See them fail.
- [ ] Implement; all suites pass; commit `feat(machine): record the kernel version`.

### Task 2: `judgedMetrics` instead of `metricsWithoutVerdict`

**Files:** `format/.../Scenario.java`, `orchestrator/.../statistics/Comparer.java`, `orchestrator/.../QuickRunner.java` (the early check), `orchestrator/.../report/MarkdownReport.java`, the three `scenarios/*.json`, `agent/.../ScenarioFilesTest.java`; tests in the same modules.

**Interfaces:** `Scenario.judgedMetrics: List<String>` (required, may be empty, no blanks or repeats) replaces `metricsWithoutVerdict`; `Comparer(Bootstrap, double threshold, boolean quickMode, Set<String> judgedMetrics)`: a metric not in the set gets `NOT_JUDGED`; the early check (after one run of each side) requires every judged metric to be reported. Report parameters: `- Judged metrics: a, b, ...`.

- [ ] Tests: `onlyJudgedMetricsGetAVerdict`; `judgedMetricsIsRequired`; `judgedMetricsCannotRepeatAName`; early check `aJudgedMetricThatTheFirstRunsDoNotReportAbortsAfterThem` (same message rules as plan 1's); `ScenarioFilesTest.everyJudgedMetricIsReportedByItsOwnWorkload` (the metric names come from the scenario's own workload, which fixes the minor finding); the three scenarios migrated so their verdicts do not change (`chunks-generation`: `generation_total_ms`, `generation_chunk_p50_ms`, `generation_chunk_p95_ms`, `gc_pause_total_ms`, `gc_pauses`, `gc_full_collections`, `tick_p50_ms`, `tick_p95_ms`; `idle`: every metric it reports). See them fail.
- [ ] Implement; all suites pass; commit `feat: scenarios list the metrics they judge`.

### Task 3: Smallest detectable effect in the report

**Files:** create `orchestrator/.../statistics/DetectableEffect.java`; modify `MetricComparison`, `Comparer`, `MarkdownReport`; tests `DetectableEffectTest`, `ComparerTest`, `MarkdownReportTest`.

**Interfaces:** `DetectableEffect(long seed, int draws)` with `double smallest(double[] a, double[] b, double relativeThreshold, double power)`: the smallest relative effect (step 0.5 %, from the threshold up to 100 %) that the verdict rule finds in at least `power` of `draws` Monte Carlo comparisons, drawing normal values with the pooled coefficient of variation of `a` and `b`; `Double.POSITIVE_INFINITY` if not found by 100 %. Defaults in the report: seed 42, 2,000 draws, power 0.8. `MetricComparison` gains `Double detectableEffect` (null for metrics that are not judged or are missing). The report's metric tables gain a column `Detectable from` (`~6.0 %`, or `> 100 %`), and the parameters line `- Detectable effect: 80 % power, Monte Carlo from each comparison's noise (approximate)`.

- [ ] Tests: `matchesTheResearchNoteTable` (CV 1.5 % with 5 runs → 5.5-6.5 %; CV 5 % → 11-13 %, as `statistics-for-benchmark-comparisons.md` §3); `noNoiseGivesTheThreshold`; `theSameSeedGivesTheSameResult`; `notJudgedMetricsHaveNoDetectableEffect`; golden report updated. See them fail.
- [ ] Implement with the real `Bootstrap` and `Judge` (the rule being measured), 2,000 draws; check the report time stays under 30 s for 20 judged metrics.
- [ ] Design §7.4 (statistics proposal 4): state that `no change` is an equivalence test at 95 % and that verdicts rest on runs, never on pooled ticks; commit `feat(statistics): smallest detectable effect per judged metric`.

### Task 4: Window probes in the agent

**Files:** create `agent/.../probe/{WindowProbe,WindowReading}.java`; adapt `agent/.../gc/*` and `AgentFlow`, `ChunksGenerationScenario`, `AgentPlugin`; tests `AgentFlowTest`, `ChunksGenerationFlowTest`.

**Interfaces:**
```java
public interface WindowProbe { WindowReading open(); }                       // called as the measured window opens
public interface WindowReading { List<Metric> close(long startNanos, long endNanos); }
```
`AgentFlow(AgentConfig, TickSource, List<WindowProbe> probes, WorldProbe, ChunkWorld, Runnable shutdown, Scheduler, String hytaleVersion)`; the GC metrics become the first probe (`GcProbe` over `GcSource`). A probe that throws gives a result with an `error` naming the probe.

- [ ] Tests: `everyProbeIsOpenedAndClosedOnTheWindow` (a fake probe records the times it was given; they equal the window's); `aFailingProbeProducesAnErrorNamingIt`; existing GC tests pass through `GcProbe`. See them fail; implement; commit `refactor(agent): window probes`.

### Task 5: Subsystem groups

**Files:** create `agent/.../systems/{SubsystemGroups,SystemTimings,SystemTimingsProbe}.java` and `agent/.../HytaleSystemTimings.java`; tests `SubsystemGroupsTest`, `SystemTimingsProbeTest`; private stubs for `Store.getSystemMetrics()`, `getRegistry().getData().getSystem(int)`, `ChunkStore.getStore()`.

**Interfaces:** `SubsystemGroups.groupOf(String systemClassName): String` → `ai`, `physics`, `chunks`, `network`, `entities` or `other`, by package prefix (the table is in code, built by reading the stable server's systems); `SystemTimings` (interface) `Map<String, TickSamples> read()` (system class name → its per-tick timestamps and durations, from both stores); the probe reports, in group `Subsystems`, `subsystem_<group>_ms` (total time in the window, lower is better) for every group, and `system_<SimpleName>_ms` for the 10 most expensive systems (never judged). `RunResult` gains `List<String> notes` (required, may be empty; `SCHEMA_VERSION = 2`), shown by the report under `## Notes`; a system in `other` that is not in the table's list of known systems adds the note `unclassified systems: ...`.

- [ ] Tests: `npcSystemsAreAi`, `aSystemOfEachGroupIsClassified` (one real class name per group, from the stable server); `anUnknownSystemGoesToOtherAndIsListed`; `onlyTicksInsideTheWindowCount`; `topTenAreTheMostExpensive`. See them fail; implement; type-check `HytaleSystemTimings`; commit `feat(agent): per-subsystem timings`.
- [ ] On the laptop: one `idle` and one `chunks-generation` comparison; check that `other` is small and that every listed system belongs where it is.

### Task 6: Threads group

**Files:** create `agent/.../threads/{ThreadFamilies,ThreadCpuProbe}.java`; tests `ThreadFamiliesTest`, `ThreadCpuProbeTest`.

**Interfaces:** `ThreadFamilies.familyOf(String threadName): Optional<String>` → `generation`, `network`, `gc`, `ecs_workers` (the pool that `EntityTickingSystem.maybeUseParallel` hands work to), `other`, or empty for the world thread (left out); `ThreadCpuProbe(ThreadCpu source)` with `interface ThreadCpu { Map<Long, ThreadSample> sample(); }` (`ThreadSample(String name, long cpuNanos)`, from `ThreadMXBean`, which the plugin can read directly). Metrics, group `Threads`: `threads_<family>_cpu_ms` (CPU time in the window; threads that appear or end inside the window count from their first to their last sample). GC threads are found by name; if the JVM gives none, `threads_gc_cpu_ms` is absent and a note says so.

- [ ] Tests: `theWorldThreadIsLeftOut`; `generatorThreadsAreGeneration` (names as the stable server gives them, read from the source); `aThreadThatStartsInsideTheWindowCounts`; `cpuIsTheDifferenceOverTheWindow`. Implement; commit `feat(agent): CPU time per thread family`.

### Task 7: Memory

**Files:** create `agent/.../memory/{MemoryProbe,MemorySource,JmxMemorySource}.java`; tests `MemoryProbeTest`, `JmxMemorySourceTest`.

**Interfaces:** `MemorySource { long totalAllocatedBytes(); long heapUsedBytes(); void onCollection(LongConsumer heapAfterBytes); }` (`ThreadMXBean.getTotalThreadAllocatedBytes`, `MemoryMXBean`, garbage collector notifications with their `GcInfo`). Metrics, group `Memory`: `alloc_mb` (allocated in the window), `alloc_kb_per_tick`, `heap_after_gc_max_mb`; the workload adds its own per-unit metric (`alloc_kb_per_chunk` in the chunk scenarios).

- [ ] Tests: `allocationIsTheDifferenceOverTheWindow`; `heapAfterGcIsTheLargestInTheWindow`; `withoutACollectionTheHeapAtCloseIsReported`; `JmxMemorySourceTest.readsRealNumbers` (allocates 10 MB in the test and sees at least that). Implement; commit `feat(agent): allocation and heap after collections`.

### Task 8: Minor findings and the first real check of phase 1

- [ ] `HytaleTickSource`: a world that is stopping gives "the world is shutting down", not "the server API changed" (test through a fake `World` in the type-check stubs is not possible: the message is chosen by a pure `TickSourceErrors.describe(Throwable)`; test `aStoppingWorldIsNotAnApiChange`).
- [ ] The world `config.json` `"Version"`: read the stable server's `WorldConfig` migration; write the current version in `writeWorldConfig` if a missing version is treated as an old format, otherwise document in decision 0002 that it is covered by the world check.
- [ ] Laptop: rebuild; one `chunks-generation` comparison (`tanda`): its verdicts are unchanged, the new groups appear as `not judged`, the detectable-effect column is filled. Update `STATUS.md`; commit.

## Phase 2: fake players

### Task 9: The client's side of the protocol

**Files:** create `agent/.../players/{ClientProtocol,ClientEvent,ClientAction}.java` (pure) and `agent/.../players/HytaleFakeConnection.java` (implements `ChannelConnection`); tests `ClientProtocolTest`; stubs as the spike's.

**Interfaces:** `ClientProtocol` is a state machine: `List<ClientAction> on(ClientEvent e)`, with `ClientEvent` = `JoinWorld`, `JoinCompleted`, `Teleport(byte id, double x, double y, double z)`, `Ping(int id, ...)`, `Tick(long nanos)`; `ClientAction` = `SendReadyForChunks`, `SendReadyForGameplay`, `SendTeleportAck(byte id, x, y, z)`, `SendPong(...)`, `SendMove(x, y, z)`. `HytaleFakeConnection` turns `CachedPacket`s (via `getPacketType()` and the generated static readers) into events and actions into packets on its own single thread (never inside the server's `write`). `ClientProtocol.failure(): Optional<String>` names the step that did not happen in time.

- [ ] Tests: `joinWorldIsAnsweredWithReadyForChunks`; `gameplayIsSentAfterTheJoinCompletes`; `eachTeleportIsAcknowledgedAtItsPosition`; `noMoveBeforeTheTeleportIsAcknowledged`; `pingIsAnswered`; `aJoinWithoutJoinWorldFailsNamingTheStep` (30 s limit). Implement; type-check the adapter against stubs updated from the stable source (`Pong` and its fields); commit `feat(agent): the fake client's protocol`.

### Task 10: Routes and speeds

**Files:** create `agent/.../players/{Route,MovementSpeeds}.java` and `HytaleMovementSpeeds.java`; tests `RouteTest`, `MovementSpeedsTest`.

**Interfaces:** `Route.standing(p)`, `Route.line(from, angleRadians)`, `Route.waypoints(List<Point>)` (looping); `Point position(double seconds, double speed)`; `MovementSpeeds { double run(); double sprint(); double fly(); }` read from the default movement configuration (`BaseSpeed` × multipliers, `HorizontalFlySpeed`); the pure part computes them from the four numbers.

- [ ] Tests: `sprintIsBaseTimesItsMultiplier` (5.5 × 1.273 = 7.0015); `aLineMovesAtTheSpeed`; `waypointsLoop`; `standingNeverMoves`. Implement; commit `feat(agent): fake player routes and the game's speeds`.

### Task 11: Fake players in the agent, and the smoke test

**Files:** create `agent/.../players/{FakePlayers,PlayerSpec}.java`, `HytaleFakePlayers.java`; add workload `players-smoke` and `scenarios/players-smoke.json`; tests `FakePlayersTest`.

**Interfaces:** `PlayerSpec(int count, String route, String mode /* run|sprint|fly */, double height, int viewRadius /* 12 */)` read from the scenario's `parameters` (`players`, `route`, `mode`, `height`) — no new scenario field; `FakePlayers.join(List<PlayerSpec>)`, `start()`, `leave()`; each player connects from its own address in `203.0.113.0/24` (TEST-NET-3, so the server applies a remote player's send rate); every player's join must reach gameplay within 30 s or the result has an error; players leave before the window's result is written. `players-smoke`: one player joins, flies 20 s, leaves; metrics `packets_received` (must be > 0) and `join_ms`; not calibrated (`calibration: null`).

- [ ] Tests (with a fake universe behind an interface): `everyPlayerReachesGameplay`; `aPlayerThatNeverJoinsFailsTheRun`; `playersLeaveBeforeTheResultIsWritten`. Implement; type-check; laptop: `./bench quick players-smoke` against 0.7.7 (and once against the current pre-release, for information); commit `feat(agent): fake players and the smoke test`.

### Task 12: Encoding and counting packets

**Files:** create `agent/.../players/{PacketTally,PacketEncoder}.java`, `HytalePacketEncoder.java`; tests `PacketTallyTest`.

**Interfaces:** `PacketTally.add(String type, int bytesBefore, int bytesAfter)`, `List<Metric> metrics()`: group `Network`, `packets_<Type>`, `bytes_before_<Type>`, `bytes_after_<Type>` (never judged), and totals `bytes_before_total`, `bytes_wire_total`, `packets_total`; `HytalePacketEncoder` calls `PacketIO.writeFramedPacket(packet, type, buffer, allocator, recorder)` with a `PacketStatsRecorder` that feeds the tally, on a fixed pool (size: the server's network worker count if found in the source; otherwise 2, documented).

- [ ] Tests: `totalsAddUpEveryType`; `typesAreSortedByName`. Implement; type-check (`PacketIO`, `PacketStatsRecorder.recordSend`); laptop: the smoke test now reports bytes on the wire; commit `feat(agent): encode packets as the server's network layer does`.

## Phase 3: the focused scenarios

Each scenario task ends with the same steps, done by the user on the laptop with Turbo Boost off: (a) size the load (the server is the limit, the tick rate holds); (b) three A/A noise runs, no false `likely`; (c) the sensitivity check; (d) the calibration note `docs/decisions/00NN-<scenario>-calibration.md` with the CVs, the smallest detectable effect of each judged metric, the sensitivity result and the server version; (e) `calibration` set in the scenario file; `STATUS.md` updated.

### Task 13: `chunks-loading`

- [ ] `ChunkWorld` gains `loadedChunks()` and `request(ChunkCoord c, boolean generate)`; the driver of `chunks-generation` is reused with `NO_GENERATE`. Tests: `loadingFailsIfAnyChunkIsGenerated`; `loadingFailsUnlessExactlyTheSetIsLoaded`; `ScenarioFilesTest.chunksLoadingIsValid`.
- [ ] `bench prepare-world chunks-loading` generates the scenario's spiral in `prepare` mode (the agent's prepare step for this workload), so the reference world holds it; test `prepareModeGeneratesTheSet` (flow test with fakes).
- [ ] Judged: tick metrics, `loading_total_ms`, `loading_chunk_p50_ms`, `loading_chunk_p95_ms`, `subsystem_chunks_ms`. Calibration (a)-(e); sensitivity candidate: `-XX:ActiveProcessorCount=10` if loading runs on worker threads (check in the source first).

### Task 14: `network`

- [ ] Workload `network`: `players` fake players flying (`fly`) along crossing waypoints inside a prepared area (prepare step generates it, as Task 13); world settings as `chunks-generation` (spawning off); the run fails if any chunk is generated.
- [ ] Orchestrator `WorkCheck`: metrics named in the scenario's new parameter list `workMetrics` (here `bytes_before_total`, `packets_total`) are compared between A and B; if |median B − median A| / median A exceeds `workTolerance` (a relative number in the scenario's `parameters`, set from the A/A noise runs), the report warns `B does different work: <metric> <difference>`; these metrics never get a verdict. Tests: `fewerBytesBeforeCompressionWarnsOfDifferentWork`; `withinTheToleranceThereIsNoWarning`.
- [ ] Judged: tick metrics, `subsystem_network_ms`, `threads_network_cpu_ms`, `bytes_wire_total`. Sensitivity: B = A plus `-Dhytale.protocol.compressionLevel=1` (expected: more bytes on the wire, less network CPU, no work warning). Calibration (a)-(e).

### Task 15: `ai`

- [ ] One throwaway run with a standing player and spawning on, counting creature types around it, fixes the list (types and counts) recorded in the calibration note.
- [ ] Workload `ai`: spawns the fixed list at fixed positions with `NPCPlugin.spawnEntity` inside a `KeepLoadedRegion` (world settings), spawning off, no players; the run fails if the creature count changes. Tests with a fake spawner: `theListIsSpawnedAtItsPositions`; `aChangedCountFailsTheRun`.
- [ ] Judged: tick metrics, `subsystem_ai_ms`, `threads_ecs_workers_cpu_ms`. Calibration (a)-(e); sensitivity chosen with the user when calibrating.

### Task 16: `entities`

- [ ] Workload `entities`: a calibrated number of dropped items on a grid wider than their merge radius, their lifetime longer than the window; the run fails if the entity count changes. Tests: `itemsAreFartherApartThanTheMergeRadius`; `aChangedCountFailsTheRun`.
- [ ] Judged: tick metrics, `subsystem_entities_ms`, `subsystem_physics_ms`. Calibration (a)-(e).

## Phase 4: warm-up, JFR, the low-`inFlight` variant, closing

### Task 17: Warm-up check

- [ ] `RunResult` gains `Map<String, double[]> series` (per-second tick mean, and throughput where the workload has one) with `SCHEMA_VERSION = 3`; old results keep failing clearly (plan 1's `bench compare` rule).
- [ ] `orchestrator/.../statistics/Pelt.java`: `List<Integer> changepoints(double[] x, double penalty)` (normal mean change, cost by sum of squares, PELT pruning). Tests: `aStepIsFoundWhereItIs`; `noiseAloneGivesNone` (1,000 seeded series, at most 1 % with a changepoint at the chosen penalty); `twoStepsAreBothFound`.
- [ ] A changepoint inside the window warns `<run>: <series> changed at <second> s (warm-up may not have ended)`. Penalty: MBIC, checked on the noise runs of Phase 3 so they raise no warning. Commit.

### Task 18: `--jfr`

- [ ] `bench quick <scenario> --comparison <file> --jfr` runs, after the comparison, one extra run of A and one of B with `-XX:StartFlightRecording=settings=profile,filename=<run>/recording.jfr`; they are kept in `results/<comparison>/jfr-A/` and `jfr-B/` and never enter the statistics. Tests: `jfrRunsDoNotEnterTheReport`; `cliAcceptsJfr`. Commit.

### Task 19: Low-`inFlight` variant

- [ ] `scenarios/chunks-generation-cost.json`: `chunks-generation` with a low `inFlight` (sized so the time per chunk is not dominated by the queue, note 0008), judging `generation_chunk_p50_ms` and `generation_chunk_p95_ms`; `ScenarioFilesTest` checks it differs from `chunks-generation` only there. Calibration (a)-(e).

### Task 20: Closing plan 2

- [ ] README (scenarios, `--jfr`, the detectable-effect column), `docs/machine-guide.md` (sizing), the review checklist (what was learned), `STATUS.md`.
- [ ] Whole-branch review by a separate reviewer; fix the important findings; list the minor ones for the user.
- [ ] Merge into `main` with the user's agreement; the user deletes `plan-2` and `spike-fake-players` on GitHub.
