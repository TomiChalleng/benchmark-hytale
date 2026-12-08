# Plan 2 design: fake players, subsystems and the remaining focused scenarios

- **Date:** 2026-12-08
- **Status:** for the user's approval, after a review by a separate reader acting as the builder, whose three questions the user answered (5.8 and §4). Every decision marked "user" was taken by the user on 2026-12-08 from options with their pros and cons; "proposal" marks calls made while writing it, which the user can change.
- **Builds on:** the design (`docs/design/2026-12-06-benchmark-design.md`), plan 1 and notes 0001-0009, and three research notes: `how-established-benchmarks-work.md`, `statistics-for-benchmark-comparisons.md` and `hytale-performance-tools.md` (all in `docs/research/`).

## 1. Intent

Plan 1 built one focused scenario (`chunks-generation`) and proved the method: interleaved runs, an A/A noise test and a sensitivity check. Plan 2 completes the quick mode of v1 (design §7.2.1) so that a mod developer can learn **which subsystem** a change affects (design §2, question 3) and **how large a change the benchmark can see at all**. It also builds the fake players that the network scenario and plan 3's combined scenarios need.

Nothing public for Hytale compares two server configurations with repeated runs, measured noise and a verdict (`hytale-performance-tools.md`); plan 2 keeps that standard for every new scenario.

## 2. Scope

**In plan 2 (user, option A of two):**

1. Fake players (decision 0009).
2. Per-subsystem timings, a `Threads` group and memory metrics, for every scenario.
3. The focused scenarios `chunks-loading`, `network`, `ai` and `entities`, each calibrated with its own noise test and sensitivity check.
4. Statistics: the smallest detectable effect in the report, and a warm-up check.
5. What plan 1 left: the kernel version, a low-`inFlight` variant of `chunks-generation`, and three minor findings (`STATUS.md`).

**Later:** plan 3, combined scenarios, full mode, publishing rules and whether full mode judges `tick_p99_ms` again; plan 4, the world snapshot (design §7.7). Option B (a shorter plan 2 with fake players, subsystems and only `network`) was rejected: more plans, each with its own calibration, and full mode would be designed before the scenarios it combines exist.

**Separate, optional, not in the plan:** comparing server 0.7.7 against the 0.8 pre-release with `chunks-generation`, which needs no new code (`hytale-performance-tools.md`, "Interest for Hypixel Studios").

## 3. Goals, non-goals, anti-goals

- **Goals:** each new scenario stresses one subsystem, passes its A/A noise test (no false `likely` in three repetitions) and detects a change with a known effect, attributed to the right subsystem (design §4, criteria 1 and 3); every judged metric reports the smallest effect it can see.
- **Non-goals:** full mode and combined scenarios (plan 3); a real network client over QUIC (design, approach C); projectiles (a later candidate); measuring the client.
- **Anti-goals (design §3):** a false verdict; a metric that measures waiting instead of work (`hytale-performance-tools.md`, lesson 1); counting a speed-up that removes work as an optimization (lesson 2); measuring something different after a Hytale update without failing.

## 4. Constraints

- **Server version (user, option A of three, after the design review):** plan 2 is built and calibrated on server 0.7.7 to the end; each calibration note records the version. The fake player's smoke test (5.12) is run against pre-releases for information only. When 0.8 becomes stable, the user decides then, probably one noise run per scenario to confirm rather than a full recalibration. Rejected: following each new stable at once (recalibrations in the middle of the plan) and supporting 0.7 and 0.8 at once now (more code; the subsystem table and the generation threads, which move to `WorkPool` in the pre-release, differ). The netty transport is removed in 0.9.0; the fake player uses only the transport-neutral `ChannelConnection` and `PacketIO`, which the migration guide keeps (`hytale-performance-tools.md`).
- The test machine is the laptop (i5-11400H, 12 logical CPUs, 36 GB), Turbo Boost off, governor `performance`, `-Xms8G -Xmx8G` (notes 0006, 0007).
- No Hypixel code in the repository; notes cite class and method names only.
- Nothing is measured silently: every check that cannot run, and every change of the work done, aborts the run or warns in the report.

## 5. Decisions

### 5.1 Fake players (user: spike first, then build; decision 0009)

A `ChannelConnection` of our own that plays the client's side of the protocol, joined with `Universe.addPlayer`: ready for chunks on `JoinWorld`, ready for gameplay once the join completes, an acknowledgement for each `ClientTeleport`, then `ClientMovement` packets with absolute positions. Packets arrive as `CachedPacket` and are recognised by `getPacketType()`. If the join or the protocol fails, the run fails with a clear error. The spike's code is on the branch `spike-fake-players` as a reference.

### 5.2 How a fake player behaves (user)

- **View radius 12** (user, option A of three): the value hosting companies set and recommend for production; the server's own `MaxViewRadius` (32 by default) stays untouched, so a configuration B can lower it. Rejected: 32 (the load every host advises against; it saturates the laptop) and a free value per scenario (scenarios would stop being comparable).
- **Speed from the game's own movement configuration** (proposal, accepted): run 5.5, sprint 7.0 or fly 10.32 blocks per second, read from the movement settings rather than chosen by hand.
- **Flying at a fixed height** (proposal, accepted): following the ground would need the terrain height at every step.
- **Routes** (proposal, accepted): standing, a straight line or waypoints (design §7.2), always inside an area generated when the reference world is prepared, unless the scenario measures generation.
- **An internet address** (proposal, accepted): the server then applies a remote player's chunk send rate (360 sections per second).
- **Answer `Ping`** like a client (proposal, accepted).

### 5.3 Subsystems (user, option A of three)

A fixed table maps the server's systems (by class name, from `Store.getSystemMetrics()` of the entity store and the chunk store, matched with `getRegistry().getData().getSystem(i)`) to a few groups: AI, physics, chunks, network, entities, other. Each group's time over the window is a metric. The most expensive individual systems are shown as `not judged`, for reading. Systems that match no entry fall into "other", and the report lists them so the table can be kept up to date. Rejected: every system judged (dozens of metrics would multiply false verdicts, as Mozilla found) and groups only (the developer loses the system that moved).

Some NPC systems split their work across worker threads (`EntityTickingSystem.maybeUseParallel`), so a system's time is the world thread's time inside it, including the wait for its workers; the `Threads` group (5.4) shows the workers. The part of each stop-the-world pause of the garbage collector that falls inside a system's tick is taken out of its time (decision 0010).

### 5.4 Threads group (proposal, accepted; corrected after `hytale-performance-tools.md`)

CPU time over the window of each family of threads **other than the world's**: world generation, network encoding (including the fake players' encoding, 5.8), garbage collection, other pools. The world thread is left out: with players it spin-waits between ticks, so its CPU time includes waiting; its work is already measured by the ticks.

### 5.5 What each scenario judges (user, option A of three)

Each focused scenario judges the tick metrics and its own subsystem's metrics; everything else is shown as `not judged`. Rejected: everything judged with a 99 % interval (it costs the sensitivity that note 0008 showed to be already tight) and everything judged at 95 % (more false verdicts, against the anti-goal).

**Proposal:** scenarios name the metrics they judge (`judgedMetrics`, an allow list) instead of the ones they do not (`metricsWithoutVerdict`), since with groups, threads and memory most metrics are not judged; the existing scenarios are migrated with the same effect. The per-packet-type metrics of `network` are never in the list (5.8).

### 5.6 Statistics (user: all five proposals of `statistics-for-benchmark-comparisons.md`, §5)

1. The bootstrap rule stays: with 5 runs per side it gives the same verdicts as an exact Mann-Whitney test (the default of Go's `benchstat`).
2. **The smallest detectable effect in the report** (user, option A of two): next to each judged metric, the effect found 80 % of the time, computed by Monte Carlo from that comparison's own noise and marked as approximate. Each scenario's calibration note gives it from the calibrated noise too.
3. **Warm-up check with changepoint analysis** (PELT, as Barrett et al.): on each run's per-second series of tick means (and of throughput where the scenario has one), a changepoint inside the measured window gives a warning.
4. The design states that `no change` is an equivalence test at 95 % and that verdicts rest on runs, never on pooled ticks.
5. For later: multiple-comparison corrections in full mode (plan 3); chi-square with Monte Carlo p-values for behaviour verification (phase 2); E-divisive across server versions.

### 5.7 `chunks-loading` (user, option A of three)

Like `chunks-generation`, but over chunks that already exist in its reference world: the agent requests a fixed spiral with `getChunkReferenceAsync` and the `NO_GENERATE` flag, with a fixed number in flight (calibrated). The run fails unless the server's loaded-chunk count grows by exactly the number requested and its generated-chunk count does not grow. No players. In quick mode the world is on tmpfs, so this measures reading, decompressing and deserializing, not the disk (decision 0005); full mode uses the disk. Rejected: players flying through generated terrain (mixes loading, sending and creatures; overlaps `network`) and both (an extra calibration for an almost repeated scenario).

### 5.8 `network` (user, option A of three; completed after the design review)

Fake players fly along waypoints inside a generated area; the run fails if any chunk is generated. **Traffic** (user, option A of three): chunk streaming plus the players seeing each other, with natural creature spawning off (as in decision 0004): the waypoints cross, so the server sends each player the others' entity updates. Creature traffic comes with plan 3's combined scenarios. Rejected: chunks only (leaves out `EntityUpdates`, about 11 MB a minute for one player in the spike) and adding `ai`'s fixed creatures (mixes AI cost into network). Each packet the fake connection receives is encoded with the server's own encoder, `PacketIO.writeFramedPacket`, on the fake players' threads, which frames it and compresses the packet types the protocol marks as compressed (zstd, level 3 by default); a `PacketStatsRecorder` of ours records each packet's size before and after compression. **Work and cost are kept apart** (user, option A of three):

- **Work:** packets and bytes before compression, per packet type: what the server decides to send. They are shown per type, not judged, and compared between A and B as a work-done check: if the totals differ by more than their A/A noise, the report warns that B does different work (the anti-goal of §3: sending less is a behaviour change, not an optimization). The tolerance is set from the noise runs.
- **Cost, judged:** the tick metrics, the network group, the network threads' CPU time and the total bytes on the wire (after compression; lower is better), since compressing the same content better is a real optimization.

The number of players is calibrated so the server keeps its tick rate. Rejected: judging bytes per type (dozens of metrics, and sending less would count as an improvement) and showing them without any check (a change of work would pass in silence). Rejected: uncompressed sizes only (a mod that sends smaller or more compressible packets would not be seen) and encoding a sample (CPU no longer realistic).

The encoding threads are ours, not the server's network threads; their number follows the server's own setting if one is found, and is documented otherwise.

### 5.9 `ai` (user, option A of three)

The agent spawns a fixed list of creature types and counts at fixed positions (`NPCPlugin.spawnEntity`), inside an area kept loaded with the world setting `KeepLoadedRegion`, with natural spawning off and no players. The run fails if the number of creatures changes. The mix is justified by counting what spawns naturally (one throwaway run with players). Judged: ticks and the AI group. AI does not stop far from players: it stops only with the `Frozen` component or the world setting `IsAllNPCFrozen` (`SteppableTickingSystem`). Rejected: natural spawning around a standing player (a different population every run, decision 0004; a mod that changes spawning would give A and B different work) and the fixed set plus a player (mixes AI and network).

### 5.10 `entities` (user, option A of three)

Many dropped items (a calibrated number, thousands), spread farther apart than their merge radius so none merges: every tick pays their physics, their neighbour search (`ItemMergeSystem`) and their lifetime. Their lifetime is set so none despawns inside the window; the run fails if the number of entities changes. Judged: ticks and the entities group. Merging itself is a candidate for its own scenario later (user); projectiles too. Rejected: a pile that merges (order-dependent work, a short burst) and both phases in one scenario (two loads in one metric).

### 5.11 Memory (user, option C of three)

Metrics from MXBeans, as JMH's `-prof gc`: bytes allocated by all threads over the window (`ThreadMXBean.getTotalThreadAllocatedBytes`), also per unit of work (per chunk, per tick), and heap in use after each collection (garbage collector notifications). JFR is a diagnostic option only, never active in a comparison: `bench quick ... --jfr` adds one run of A and one of B with a JFR recording, for reading. Rejected: MXBeans only (no "where") and JFR in every run (overhead in every measurement; sampled allocations).

### 5.12 Fake player against new server versions (proposal, accepted)

Before measuring with a new server version (a pre-release or a new stable), a short smoke test joins one fake player, moves it and checks packets arrive; it fails with a clear message if the protocol changed.

### 5.13 Left over from plan 1 (accepted with the plan 2 list)

- The kernel version in the machine conditions (`uname -r`), shown in the report.
- A low-`inFlight` variant of `chunks-generation` to measure the cost per chunk without the queue (note 0008), as its own scenario file with its own calibration.
- The three minor findings in `STATUS.md`: `ScenarioFilesTest` checks metric names per workload; `HytaleTickSource` gives a clear message when the world is stopping; the world's `config.json` gets its `"Version"` (or the omission is documented as covered by the world check).

## 6. Calibration and sensitivity of each new scenario

As for `chunks-generation` (notes 0007 and 0008):

1. Size the load on the laptop first (the number in flight, of players, of creatures, of items), checking the server is the limit, not the scenario, and the tick rate holds (note 0008's lesson).
2. Three A/A noise runs with Turbo Boost off; no false `likely` allowed; the coefficient of variation of each metric and the smallest detectable effect of each judged metric go into the scenario's calibration note.
3. One sensitivity check: B differs from A in one server setting with a known effect on that scenario's subsystem; the verdict must find it and attribute it to that subsystem's group. For `network` it is the zstd compression level (`-Dhytale.protocol.compressionLevel`, read once by `PacketIO` at start): more bytes on the wire and less compression CPU, with the same work; `MaxViewRadius` is not suitable, since it changes the work. For the other scenarios the setting is chosen when calibrating each one; a candidate is `-XX:ActiveProcessorCount` where the work runs on worker threads.
4. The scenario's `calibration` field points to its note (`STATUS.md`, 2026-12-08).

## 7. Order of work (proposal for the plan)

1. Infrastructure on the existing scenarios: kernel version; `judgedMetrics`; subsystem groups, `Threads` and memory (not judged in `chunks-generation`, so its calibration stands); the smallest detectable effect in the report; the minor findings.
2. The fake player, with tests, and its smoke test.
3. `chunks-loading`, then `network`, `ai` and `entities`, each built, sized, calibrated and checked for sensitivity before the next.
4. The warm-up check (it needs the per-second series, which the new scenarios produce).
5. The JFR option; the low-`inFlight` variant.

## 8. Left to the builder

- The exact table of subsystem groups, kept in code with a test that fails when a system of the stable server falls into "other" without being listed as known.
- The penalty of the changepoint analysis and the size of change that triggers a warning, checked on the noise runs so that they raise no false warning.
- How the per-second series travel from the agent to the orchestrator (a new field of `result.json`, schema version raised if needed).
- The fixed lists of creatures and their positions, the item types and spacing, the waypoints, and the size of each generated area, within the decisions above.
- How the Monte Carlo of the smallest detectable effect is seeded and how many draws it uses, so the report stays reproducible (as the bootstrap's seed 42).

## 9. Risks

- **Protocol changes:** a server update can break the fake player; it must fail clearly (5.1, 5.12).
- **Laptop capacity:** players, creatures and encoding all run on the same 12 logical CPUs; loads are sized to keep the tick rate, which limits how heavy each scenario can be (design risk 6: the desktop PC).
- **Calibration time:** four scenarios, each with sizing runs, three noise runs and a sensitivity check, are hours of laptop time; the order in §7 lets each scenario be finished and usable before the next starts.
- **Fidelity:** the fake client skips what a real client does on its side and the QUIC encryption (decision 0009, "Cost if wrong"); reports say what each scenario covers.
