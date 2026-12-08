# Performance benchmark for Hytale servers — Design

- **Date:** 2026-12-06
- **Status:** approved by the user on 2026-12-06. Translated to English on 2026-12-07 (decision 0003). Next step: implementation plan.
- **Test machine ready:** Hytale installed on the CachyOS laptop.
- **Project name:** repository `benchmark-hytale`; Java package `io.github.tomichalleng.benchmark` (in this document: "the benchmark").

Decisions marked **[proposal]** were proposals the user accepted and can change. Everything unmarked was decided by the user.

---

## 1. Intent and why

The long-term goal is to build performance mods for the Hytale server, in the spirit of Lithium for Minecraft: pure optimizations, which do not change the game and are backed by data. If they are good enough, Hypixel might adopt them in the base game.

No current performance mod publishes reproducible measurements (see the market analysis). Without a reliable way to measure, you cannot know whether an optimization works, nor convince anyone that it does. That is why the benchmark comes first.

It is an open-source project (MIT license) and also a learning project. The user wants to learn Java and to learn to direct, review and verify code.

## 2. Who it is for and what question it answers

**User of the first version:** the author, as a developer of performance mods.

**Questions it must answer** when comparing two versions of the server (for example, without and with a mod, or yesterday's version and today's):

1. Is there a real improvement, or is the difference noise?
2. Which aspects improved and which got worse?
3. In which game subsystem does each change happen (network, chunk loading, AI, etc.)?

## 3. Goals

### First version (v1)

- Compare two server configurations (A and B) with an identical, reproducible scenario.
- Measure overall and per-subsystem performance.
- Separate real changes from noise with statistics, and state for each metric: improvement, regression, no change or inconclusive.
- Produce a readable report and keep the raw data.
- Save a "snapshot" of the world state in each run, to prepare phase 2. **[proposal]**

### Phase 2

- **Behavior verification:** detect whether a mod changed how the game behaves (creatures, blocks, generated chunks), not just its performance. Requested by the user. Built by comparing the world snapshots of A and B.

### Non-goals (outside v1)

- Measuring client FPS. The client is closed source; it could be added later with external tools such as CapFrameX.
- Answering "how many players can my server handle?" for server administrators.
- External bots connecting over the real network (QUIC). See approach C.

### Anti-goals (things that would make the project fail even if it "works")

- Declaring improvements that are noise. A false verdict is worse than none.
- Being so slow or complicated to launch that it is not used on every change.
- Including Hypixel code or files in the repository. The game's license forbids redistributing them.

## 4. v1 success criteria [proposal]

1. **Noise test:** comparing the server without mods against itself must give "no change" or "inconclusive" on every metric, in both quick and full mode.
2. **Useful quick mode:** each focused scenario finishes in about 5 minutes on the test machine. Quality comes first (user decision, 2026-12-07): if the noise test needs longer runs or more of them, quick mode takes longer; the time target is never a reason to shrink a scenario.
3. **Sensitivity test:** comparing the normal server against one with a known change (for example, the simulation distance halved) must detect the improvement and attribute it to the right subsystem.

## 5. Constraints

- **Hytale server:** Java 25, Early Access. It changes with every update, and anything that depends on its internals can break.
- **Target version:** the latest stable Hytale (Update 7, 0.7.x), approved by the user. In addition, when there is a pre-release, the benchmark is checked against it before it becomes stable, so as not to fall behind. Refixes, for example, publishes a single JAR for 0.7.7 and 0.8.0-pre.6.
- **Test machine:** laptop with an i5-11400H (6 cores, 12 threads), 36 GB RAM, RTX 3060 and CachyOS. Being a laptop, temperature and power management are sources of noise. A second PC with Arch and no GPU could also be used to measure the server.
- **Who runs it:** the user runs the server and the benchmarks on their machine.
- **Hypixel code:** the server code is available under the Shared Source program to anyone with a game license, but it cannot be redistributed. The repository only references it as a dependency obtained locally.
- **License:** MIT.

## 6. Approaches considered

| Approach | Description | Pros | Cons |
| --- | --- | --- | --- |
| A. Everything inside the server | A plugin with `/bench start` that measures and saves a file | Simplest | Each run is launched by hand; the server carries state from earlier runs, which adds noise; the comparison is left out |
| **B. Orchestrator + agent (chosen)** | An external program starts clean servers, alternates A/B several times and does the statistics; an agent inside the server moves fake players and measures | Answers exactly the questions; reproducible; needs no intervention during the test | More pieces to build |
| C. External bots over the real network | Clients that connect like real players | Measures the real network | Requires implementing Hytale's QUIC protocol and authentication; a project in itself |

The user chose **B**.

## 7. Design

### 7.1 Components

1. **Orchestrator:** a command-line program that runs outside the server. **[proposal: in Java, so the user learns a single language]**
   - Reads the scenario definition and the definition of the two configurations (A and B).
   - For each run, creates a clean server directory by copying a reference world and starts a new server process.
   - Interleaves the runs (A, B, A, B, …) so that thermal drift and background processes affect both sides equally.
   - Collects the results of each run, does the statistics and produces the report.
2. **Agent:** loaded inside the server.
   - Creates the fake players and moves them according to the scenario.
   - Measures (see 7.3) and writes the run's results to a file.
   - At the end, saves the world snapshot.
   - Form: a normal plugin if the API allows it. If internal access is needed, an early plugin with Mixin on [Hyinit](https://www.curseforge.com/hytale/bootstrap/hyinit). **[proposal: Hyinit, because it does not have Hyxin's restrictions]** (Decision 0002: plan 1 needs no Mixin.)
3. **Result format:** one JSON per run, with a schema version, so the orchestrator and the agent can evolve separately.

### 7.2 Scenario

The scenario is a configuration file that can be versioned in the repository:

- reference world and seed;
- number of fake players and their routes (list of waypoints and speed);
- warm-up duration, which is discarded because the JVM optimizes the code during the first minutes;
- measurement duration;
- number of runs per configuration.

**Initial scenarios [proposal]:**

1. **Exploration:** players flying in a straight line over ungenerated terrain. Stresses chunk generation and sending.
2. **Return:** the same route back over terrain already generated. Stresses loading from disk and the chunk cache.
3. **Populated area:** players standing still in an area with many creatures. Stresses AI and entities.

### 7.2.1 Modes: quick and full

Decided by the user: two modes.

**Quick mode.** For the daily development loop: you change a few lines and want to know right away whether something changed.

- Runs **a single focused scenario** chosen by the user, for example `bench quick ai`.
- **Target duration: about 5 minutes.** Decided by the user. It is a preference, not a limit: quality comes first (user decision, 2026-12-07), so a scenario's size and the number of runs are chosen by the measured noise, and quick mode takes longer if they need it.
- **Each focused scenario stresses a single subsystem and keeps the rest still.** That means less noise, so fewer and shorter runs are enough. **[proposal]**
  - `chunks-generation`: generate a fixed set of new chunks.
  - `chunks-loading`: load a fixed set of already generated chunks from disk.
  - `ai`: many creatures in an enclosed area, with no players moving.
  - `entities`: many simple entities (dropped items, projectiles).
  - `network`: fake players moving through an already loaded area, to measure what is sent.
- **The list is open.** Decided by the user: if other commonly optimized aspects come up, they are added. Candidates from the market analysis:
  - `saving`: chunk serialization and saving. Refixes measures fewer memory allocations here.
  - `startup`: server startup time. Refixes measures a 4.2% faster startup.
  - `lighting`: light calculation. Catalyst and Update 8 optimize it.
  - `pathfinding`: creature pathfinding, separately from the rest of the AI. Catalyst has settings for this.
  - `map`: world map generation. Refixes reduces GC pauses by 53% by disabling part of this generation; HyFixes fixes a WorldMapTracker crash.
- **Indicative budget [proposal]:** 3 runs per side, each with about 15 s of warm-up and 30-45 s of measurement, plus server startup. The actual startup time is measured in the first quick test; if it does not fit in about 5 minutes, the runs or the duration are adjusted. Superseded on 2026-12-07: the measured noise decides, not the time (see the target duration above).
- **The verdict is more cautious:** "likely improvement" or "likely regression", and more often "inconclusive". Before publishing numbers, full mode is used.

**Full mode.** For confirming and publishing.

- Runs the combined scenarios of section 7.2 and all the focused ones, with more runs.
- Can take around an hour or more. It is launched and left running.
- Its verdict is the one that counts for publishing.

### 7.3 Metrics

| Group | Metrics | Likely source |
| --- | --- | --- |
| Tick | Tick duration: mean, p50, p95, p99 and max; ticks over the 33 ms budget (30 TPS) | Own counters |
| Subsystems | Time per system or subsystem per tick (AI, physics, chunk generation and loading, lighting, network) | Own counters. A fine-grained breakdown may need Mixin on the ECS system loop (decision 0002: the server already keeps per-system timings) |
| Memory | GC pauses (count, total, max), allocation rate, heap after each GC | Java Flight Recorder (JFR). Plan 1 already reports, in a `GC` group, `gc_pause_total_ms`, `gc_pauses` and `gc_full_collections`, read with the standard `GarbageCollectorMXBean`s over the same window as the ticks (user decision, 2026-12-07): a stop-the-world pause that falls between two ticks is part of no tick's duration, so the `Tick` metrics can miss it |
| Chunks | Chunks generated, loaded from disk and sent; generation and loading latency | Own counters |
| Network | Bytes and packets that would be sent per player, by packet type | Simulated connection of the fake players |
| Entities | Number of entities and NPCs over time | Own counters |

Each metric declares whether "higher is better" or "lower is better".

### 7.4 Statistics and verdict

- Unit of comparison: the summary value of each metric in each run (for example, the tick p95 in run 3).
- For each metric, compute the difference of medians between A and B, with a bootstrap confidence interval. **[proposal]**
- **Verdict:**
  - **improvement / regression:** the interval excludes zero and the effect exceeds a configurable minimum threshold;
  - **no change:** the interval is narrow and falls within the threshold;
  - **inconclusive:** the interval is too wide, and more runs are needed.
- The minimum threshold and the number of runs are calibrated with the noise test (section 4).
- **not judged:** a scenario lists the metrics it judges (`judgedMetrics`); every other metric, too noisy or only informative in it, gets no verdict, and the report still shows its medians, difference and interval (user decision, 2026-12-07, Task 13; plan 2, Task 2).
- **no change is an equivalence test.** The whole 95 % interval inside ±threshold is the confidence-interval form of two one-sided tests (TOST), with the threshold as the equivalence margin. The usual TOST at 5 % uses a 90 % interval; ours is stricter, so a false `no change` is rarer and `inconclusive` more common (`docs/research/statistics-for-benchmark-comparisons.md`, section 2.4).
- **Verdicts rest on runs, never on pooled ticks.** Ticks within one run are not independent (warm-up, GC cycles, the same JIT state); pooling them would make intervals far too narrow (pseudoreplication). Each run gives one value per metric, and the comparison has as many values per side as runs.
- **Smallest detectable effect.** For each judged metric the report gives the smallest relative effect the verdict would find with 80 % probability, from a Monte Carlo of the rule itself with that comparison's noise (plan 2, Task 3). It says what a `no change` or an `inconclusive` can and cannot rule out.

### 7.5 Report

- A Markdown file readable on GitHub: the summary at the top (what improved, what regressed, what did not change) and below it one table per metric group.
- The raw JSON of every run.
- **The machine conditions in each run:** Hytale version, Java version, CPU model, CPU governor, frequencies and temperature when available. This makes one report comparable with another.

### 7.6 Noise control

- A guide to prepare the machine: charger plugged in, CPU governor set to "performance", Turbo Boost off (user decision, 2026-12-07, Task 13: the CPU's speed must not change with heat during a comparison), heavy programs closed and the PC not used during the test.
- The orchestrator warns when it detects bad conditions: battery, wrong governor, Turbo Boost on, or throttling (from the CPU's throttle counters, or a sustained frequency drop where there are none and Turbo Boost is not off). Where there are no counters and Turbo Boost is off, or the frequency cannot be read, it cannot see throttling, and it says so in a warning instead of staying silent. If sampling the machine fails during a run, the report says so too.
- Discarded warm-up and interleaved A/B (see 7.1 and 7.2).

### 7.7 World snapshot (preparation for phase 2)

At the end of each run, save: how many entities there are, of which type and where (with a tolerance), a digest (hash) of the blocks of the loaded chunks and the list of generated chunks. In v1 it is only saved, not compared.

## 8. Risks and open questions

1. **Can fake players that load chunks be created with the plugin API?** Not confirmed. First step of the plan: a quick throwaway spike or reading the server code through Shared Source. If the API does not allow it, the fallback is Mixin with Hyinit. (Decision 0002: `PlayerRef` has a public constructor; it looks feasible. Decision 0009: confirmed by a spike, with a fake connection and no Mixin.)
2. **Does the server already expose per-system times?** There are internal commands such as `/npc benchmark`. Before writing our own counters, check what exists. (Decision 0002: yes, `Store.getSystemMetrics()`.)
3. **Authentication:** check whether the local server requires online authentication for fake players, or whether an offline mode exists for testing. (The server accepts `--auth-mode offline`.)
4. **Determinism:** AI and world generation may use randomness not controlled by the seed. This matters little for v1 (the statistics absorb it), but it is central to phase 2.
5. **Hytale updates:** any Mixin can break. The benchmark must detect it quickly and fail with a clear message, never silently measure something different.
6. **Laptop noise:** if the noise test cannot be passed with a reasonable number of runs, the Arch PC will be considered as a dedicated test machine.

## 9. Way of working

Decided by the user, who acts as architect and reviewer:

- **Small pieces:** each delivery can be reviewed in 10-15 minutes.
- **Tests first:** before each piece, the tests that define its behavior are shown.
- **Explanations only on request** (changed by the user on 2026-12-07): each delivery comes with a one-line summary.
- **A growing review checklist**, kept in the repository.
- **Important decisions are made by the user**, from options presented with their pros and cons.
- **The user runs and verifies on their machine.**
- **Understanding checks:** from time to time the user explains in their own words what a part does.

### Documentation

Requested by the user: everything is documented in the repository, so that the work can continue from the repository alone.

- `docs/design/`: this design.
- `docs/decisions/`: a short note per important decision, with date and reason.
- `STATUS.md`: what is done, what is next and what is blocked. Updated at the end of each session.
- `docs/review/checklist.md`: the user's review checklist.

## 10. Left for the implementation plan

- Gradle module structure (orchestrator, agent, shared format).
- Build order. **[proposal]**
  1. Fake-player spike.
  2. Minimal agent that measures tick duration.
  3. Orchestrator that launches N runs.
  4. Statistics and report.
  5. First focused scenario of the quick mode, and the noise test.
  6. Remaining focused scenarios and metrics; full mode.
  7. Sensitivity test.
  8. World snapshot.
- Exact format of the scenario and of the result JSON.
- Project name and GitHub repository.
